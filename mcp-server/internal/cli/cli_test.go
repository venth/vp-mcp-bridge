package cli_test

import (
	"archive/tar"
	"bytes"
	"compress/gzip"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/cli"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const samplePluginXML040 = `<?xml version="1.0" encoding="UTF-8"?>
<plugin id="io.github.venth.vpmcp" name="VP MCP Bridge" version="0.4.0" class="io.github.venth.vpmcp.adapter.VpBridgePlugin"/>
`

const samplePluginXML030 = `<?xml version="1.0" encoding="UTF-8"?>
<plugin id="io.github.venth.vpmcp" name="VP MCP Bridge" version="0.3.0" class="io.github.venth.vpmcp.adapter.VpBridgePlugin"/>
`

func createMacVPAppNamed(t *testing.T, root, appName, version string) string {
	t.Helper()
	appDir := filepath.Join(root, appName)
	contentsDir := filepath.Join(appDir, "Contents")
	if err := os.MkdirAll(contentsDir, 0o755); err != nil {
		t.Fatalf("mkdir Contents: %v", err)
	}
	plist := `<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>CFBundleName</key>
	<string>Visual Paradigm</string>
	<key>CFBundleShortVersionString</key>
	<string>` + version + `</string>
</dict>
</plist>
`
	if err := os.WriteFile(filepath.Join(contentsDir, "Info.plist"), []byte(plist), 0o644); err != nil {
		t.Fatalf("write Info.plist: %v", err)
	}
	return appDir
}

func createMacVPApp(t *testing.T, root, version string) string {
	t.Helper()
	return createMacVPAppNamed(t, root, "Visual Paradigm.app", version)
}

type rawTarEntry struct {
	name     string
	content  []byte
	typeflag byte
	linkname string
}

func createOrderedPluginTarGz(t *testing.T, destPath string, entries []rawTarEntry) {
	t.Helper()
	f, err := os.Create(destPath)
	if err != nil {
		t.Fatalf("create archive: %v", err)
	}
	defer f.Close()

	gz := gzip.NewWriter(f)
	tw := tar.NewWriter(gz)
	for _, entry := range entries {
		tf := entry.typeflag
		if tf == 0 {
			tf = tar.TypeReg
		}
		hdr := &tar.Header{
			Name:     entry.name,
			Mode:     0o644,
			Size:     int64(len(entry.content)),
			Typeflag: tf,
			Linkname: entry.linkname,
		}
		if tf != tar.TypeReg {
			hdr.Size = 0
		}
		if err := tw.WriteHeader(hdr); err != nil {
			t.Fatalf("write tar header %s: %v", entry.name, err)
		}
		if tf == tar.TypeReg && len(entry.content) > 0 {
			if _, err := tw.Write(entry.content); err != nil {
				t.Fatalf("write tar body %s: %v", entry.name, err)
			}
		}
	}
	if err := tw.Close(); err != nil {
		t.Fatalf("close tar: %v", err)
	}
	if err := gz.Close(); err != nil {
		t.Fatalf("close gzip: %v", err)
	}
}

func createPluginTarGz(t *testing.T, destPath string, entries map[string][]byte) {
	t.Helper()
	f, err := os.Create(destPath)
	if err != nil {
		t.Fatalf("create archive: %v", err)
	}
	defer f.Close()

	gz := gzip.NewWriter(f)
	tw := tar.NewWriter(gz)
	for name, content := range entries {
		hdr := &tar.Header{
			Name:     name,
			Mode:     0o644,
			Size:     int64(len(content)),
			Typeflag: tar.TypeReg,
		}
		if err := tw.WriteHeader(hdr); err != nil {
			t.Fatalf("write tar header %s: %v", name, err)
		}
		if _, err := tw.Write(content); err != nil {
			t.Fatalf("write tar body %s: %v", name, err)
		}
	}
	if err := tw.Close(); err != nil {
		t.Fatalf("close tar: %v", err)
	}
	if err := gz.Close(); err != nil {
		t.Fatalf("close gzip: %v", err)
	}
}

func newTestEnv(t *testing.T, stdout, stderr *bytes.Buffer) *cli.Env {
	t.Helper()
	home := t.TempDir()
	return &cli.Env{
		GOOS:        "darwin",
		Executable:  func() (string, error) { return filepath.Join(home, "bin", "vp-mcp-bridge"), nil },
		UserHomeDir: func() (string, error) { return home, nil },
		Getenv:      func(string) string { return "" },
		Glob:        func(string) ([]string, error) { return nil, nil },
		Stdout:      stdout,
		Stderr:      stderr,
	}
}

func TestIsSupportedVPVersion(t *testing.T) {
	cases := []struct {
		ver     string
		wantOK  bool
		wantErr bool
	}{
		{"18.1", true, false},
		{"18.1.2", true, false},
		{"18.2", true, false},
		{"19.0", true, false},
		{"18.0", false, false},
		{"18.0.9", false, false},
		{"17.2", false, false},
		{"not-a-version", false, true},
	}
	for _, tc := range cases {
		ok, err := cli.IsSupportedVPVersion(tc.ver)
		if tc.wantErr {
			if err == nil {
				t.Errorf("IsSupportedVPVersion(%q): expected error, got nil", tc.ver)
			}
			continue
		}
		if err != nil {
			t.Errorf("IsSupportedVPVersion(%q): unexpected error: %v", tc.ver, err)
			continue
		}
		if ok != tc.wantOK {
			t.Errorf("IsSupportedVPVersion(%q) = %v, want %v", tc.ver, ok, tc.wantOK)
		}
	}
}

func TestInstallPluginDryRun(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	archivePath := filepath.Join(tmp, "vp-mcp-bridge-plugin-0.4.0.tar.gz")
	createPluginTarGz(t, archivePath, map[string][]byte{
		"plugin.xml":        []byte(samplePluginXML040),
		"vp-mcp-bridge.jar": []byte("fake-jar-bytes"),
	})
	pluginsRoot := filepath.Join(tmp, "vp-plugins")

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunInstallPlugin([]string{
		"--dry-run",
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--plugin-archive", archivePath,
	}, env)

	if code != 0 {
		t.Fatalf("dry-run exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
	}
	if _, err := os.Stat(filepath.Join(pluginsRoot, "vp-mcp-bridge")); !os.IsNotExist(err) {
		t.Fatalf("dry-run should not create target directory")
	}
	out := stdout.String()
	for _, want := range []string{"[OK]", "18.1", "[DRY]", archivePath, "vp-mcp-bridge.jar", "restart Visual Paradigm"} {
		if !strings.Contains(out, want) {
			t.Errorf("dry-run output missing %q:\n%s", want, out)
		}
	}
}

func TestInstallPluginTarGzAndAtomicReplacement(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	targetDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")

	// Pre-populate older plugin files to verify atomic replacement and clean directory state.
	if err := os.MkdirAll(targetDir, 0o755); err != nil {
		t.Fatalf("mkdir targetDir: %v", err)
	}
	if err := os.WriteFile(filepath.Join(targetDir, "plugin.xml"), []byte(samplePluginXML030), 0o644); err != nil {
		t.Fatalf("seed plugin.xml: %v", err)
	}
	if err := os.WriteFile(filepath.Join(targetDir, "vp-mcp-bridge.jar"), []byte("old-jar"), 0o644); err != nil {
		t.Fatalf("seed jar: %v", err)
	}

	archivePath := filepath.Join(tmp, "vp-mcp-bridge-plugin-0.4.0.tar.gz")
	newJarBytes := []byte("PK\x03\x04new-shaded-jar-payload")
	createPluginTarGz(t, archivePath, map[string][]byte{
		"vp-mcp-bridge/plugin.xml":         []byte(samplePluginXML040),
		"vp-mcp-bridge/vp-mcp-bridge.jar":  newJarBytes,
		"vp-mcp-bridge/compatibility.json": []byte(`{"min_vp_version":"18.1"}`),
	})

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunInstallPlugin([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--plugin-archive", archivePath,
	}, env)
	if code != 0 {
		t.Fatalf("install-plugin exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
	}

	gotXML, err := os.ReadFile(filepath.Join(targetDir, "plugin.xml"))
	if err != nil {
		t.Fatalf("read installed plugin.xml: %v", err)
	}
	if string(gotXML) != samplePluginXML040 {
		t.Fatalf("plugin.xml mismatch: got %q", string(gotXML))
	}

	gotJar, err := os.ReadFile(filepath.Join(targetDir, "vp-mcp-bridge.jar"))
	if err != nil {
		t.Fatalf("read installed jar: %v", err)
	}
	if !bytes.Equal(gotJar, newJarBytes) {
		t.Fatalf("jar mismatch: got %q, want %q", gotJar, newJarBytes)
	}

	info, err := os.Stat(filepath.Join(targetDir, "vp-mcp-bridge.jar"))
	if err != nil {
		t.Fatalf("stat jar: %v", err)
	}
	if perm := info.Mode().Perm(); perm != 0o644 {
		t.Fatalf("jar permissions = %o, want 0644", perm)
	}

	// Ensure no leftover temp files remain in targetDir.
	entries, err := os.ReadDir(targetDir)
	if err != nil {
		t.Fatalf("readdir targetDir: %v", err)
	}
	if len(entries) != 2 {
		var names []string
		for _, e := range entries {
			names = append(names, e.Name())
		}
		t.Fatalf("expected exactly 2 files in %s, got %v", targetDir, names)
	}

	if !strings.Contains(stdout.String(), "Restart Visual Paradigm") {
		t.Fatalf("expected restart reminder in stdout:\n%s", stdout.String())
	}
}

func TestInstallPluginRejectsPathTraversalInArchive(t *testing.T) {
	tmp := t.TempDir()
	archivePath := filepath.Join(tmp, "bad-plugin.tar.gz")
	createPluginTarGz(t, archivePath, map[string][]byte{
		"../plugin.xml":     []byte(samplePluginXML040),
		"vp-mcp-bridge.jar": []byte("jar"),
	})

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)
	code := cli.RunInstallPlugin([]string{
		"--plugins-dir", filepath.Join(tmp, "plugins"),
		"--plugin-archive", archivePath,
	}, env)
	if code == 0 {
		t.Fatalf("expected non-zero exit for path traversal archive")
	}
	if !strings.Contains(stderr.String(), "unsafe path") {
		t.Fatalf("expected unsafe path error, got: %s", stderr.String())
	}
}

func TestInstallPluginRejectsUnsupportedVPVersion(t *testing.T) {
	tmp := t.TempDir()
	oldVP := createMacVPApp(t, tmp, "18.0")
	unpackedDir := filepath.Join(tmp, "bundle")
	if err := os.MkdirAll(unpackedDir, 0o755); err != nil {
		t.Fatalf("mkdir bundle: %v", err)
	}
	_ = os.WriteFile(filepath.Join(unpackedDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(unpackedDir, "vp-mcp-bridge.jar"), []byte("jar"), 0o644)

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	pluginsRoot := filepath.Join(tmp, "plugins")
	code := cli.RunInstallPlugin([]string{
		"--vp-dir", oldVP,
		"--plugins-dir", pluginsRoot,
		"--plugin-archive", unpackedDir,
	}, env)
	if code != 1 {
		t.Fatalf("expected exit 1 for VP 18.0, got %d (stderr=%s)", code, stderr.String())
	}
	if !strings.Contains(stderr.String(), "18.0") || !strings.Contains(stderr.String(), "18.1") {
		t.Fatalf("expected actionable VP 18.1+ error, got: %s", stderr.String())
	}
	if _, err := os.Stat(pluginsRoot); !os.IsNotExist(err) {
		t.Fatalf("should not install when VP version < 18.1")
	}
}

func TestInstallPluginResolvesRelativeShareDirectory(t *testing.T) {
	tmp := t.TempDir()
	binDir := filepath.Join(tmp, "opt", "bin")
	shareDir := filepath.Join(tmp, "opt", "share", "vp-mcp-bridge")
	if err := os.MkdirAll(binDir, 0o755); err != nil {
		t.Fatalf("mkdir binDir: %v", err)
	}
	if err := os.MkdirAll(shareDir, 0o755); err != nil {
		t.Fatalf("mkdir shareDir: %v", err)
	}
	exePath := filepath.Join(binDir, "vp-mcp-bridge")
	_ = os.WriteFile(exePath, []byte("bin"), 0o755)
	_ = os.WriteFile(filepath.Join(shareDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(shareDir, "vp-mcp-bridge.jar"), []byte("jar-from-share"), 0o644)

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)
	env.Executable = func() (string, error) { return exePath, nil }

	pluginsRoot := filepath.Join(tmp, "plugins")
	code := cli.RunInstallPlugin([]string{"--plugins-dir", pluginsRoot}, env)
	if code != 0 {
		t.Fatalf("install-plugin exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
	}
	// Auto-detect failed -> should warn, yet still install cleanly.
	if !strings.Contains(stdout.String(), "[WARN]") {
		t.Fatalf("expected warning when VP is not auto-detected:\n%s", stdout.String())
	}
	gotJar, err := os.ReadFile(filepath.Join(pluginsRoot, "vp-mcp-bridge", "vp-mcp-bridge.jar"))
	if err != nil || string(gotJar) != "jar-from-share" {
		t.Fatalf("expected installed jar from share dir, got %q (err=%v)", string(gotJar), err)
	}
}

func extractJSONSnippet(t *testing.T, output string) map[string]any {
	t.Helper()
	idx := strings.Index(output, "{\n")
	if idx < 0 {
		t.Fatalf("JSON snippet not found in output:\n%s", output)
	}
	var parsed map[string]any
	dec := json.NewDecoder(strings.NewReader(output[idx:]))
	if err := dec.Decode(&parsed); err != nil {
		t.Fatalf("invalid JSON snippet (%v):\n%s", err, output[idx:])
	}
	return parsed
}

func TestDoctorHealthyMatch(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": true,
				"projectName":   "CheckoutArchitecture",
				"pluginVersion": "0.4.0",
				"vpVersion":     "18.1",
			})
		case "/project":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"project_name":        "CheckoutArchitecture",
				"has_project_file":    true,
				"diagram_count":       4,
				"model_element_count": 42,
				"vp_edition":          "Visual Paradigm Standard",
			})
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)
	wantExe := filepath.Join(tmp, "bin", "vp-mcp-bridge")
	env.Executable = func() (string, error) { return wantExe, nil }

	code := cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", srv.URL,
	}, env, "0.4.0")

	if code != 0 {
		t.Fatalf("doctor exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
	}
	out := stdout.String()
	for _, want := range []string{
		"[OK]   CLI version: vp-mcp-bridge 0.4.0",
		"[OK]   Visual Paradigm installation: version 18.1",
		"[OK]   Installed plugin files: version 0.4.0",
		"pluginVersion=0.4.0",
		"vpVersion=18.1",
		"vp_edition=Visual Paradigm Standard",
		"CheckoutArchitecture",
		"vp-mcp-bridge configure-client --client <antigravity|claude-desktop|claude-code|cursor>",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("doctor output missing %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Stale running plugin") {
		t.Errorf("unexpected stale plugin warning:\n%s", out)
	}
	if strings.Contains(out, "[OK]   Capabilities:") {
		t.Errorf("did not expect Capabilities line when bridge omits capabilities:\n%s", out)
	}

	snippet := extractJSONSnippet(t, out)
	servers, ok := snippet["mcpServers"].(map[string]any)
	if !ok {
		t.Fatalf("mcpServers missing in snippet: %+v", snippet)
	}
	entry, ok := servers["vp-mcp-bridge"].(map[string]any)
	if !ok || entry["command"] != wantExe {
		t.Fatalf("unexpected mcpServers.vp-mcp-bridge entry (want command=%q): %+v", wantExe, servers)
	}
	envMap, ok := entry["env"].(map[string]any)
	if !ok || envMap["VP_BRIDGE_URL"] != srv.URL {
		t.Fatalf("expected env.VP_BRIDGE_URL=%q, got: %+v", srv.URL, entry)
	}
}

func TestDoctorDisplaysCapabilitiesFromHealthOrProject(t *testing.T) {
	cases := []struct {
		name      string
		inHealth  bool
		inProject bool
		tier      string
	}{
		{name: "from_health", inHealth: true, inProject: true, tier: "enterprise"},
		{name: "fallback_from_project", inHealth: false, inProject: true, tier: "community"},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			tmp := t.TempDir()
			vpApp := createMacVPApp(t, tmp, "18.1")
			pluginsRoot := filepath.Join(tmp, "plugins")
			pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
			_ = os.MkdirAll(pluginDir, 0o755)
			_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
			_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

			capsPayload := map[string]any{
				"edition_tier":      tc.tier,
				"diagram_types":     []string{"ActivityDiagram", "ClassDiagram"},
				"export_formats":    []string{"png", "svg"},
				"resolution_source": "product_info",
			}

			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				w.Header().Set("Content-Type", "application/json")
				switch r.URL.Path {
				case "/health":
					body := map[string]any{
						"status":          "ok",
						"projectLoaded":   true,
						"projectName":     "Sandbox",
						"projectFileName": "sandbox.vpp",
						"pluginVersion":   "0.4.0",
						"vpVersion":       "18.1",
					}
					if tc.inHealth {
						body["capabilities"] = capsPayload
					}
					_ = json.NewEncoder(w).Encode(body)
				case "/project":
					body := map[string]any{
						"project_name":        "Sandbox",
						"has_project_file":    true,
						"project_file_name":   "sandbox.vpp",
						"diagram_count":       2,
						"model_element_count": 10,
						"vp_edition":          "Visual Paradigm",
					}
					if tc.inProject {
						body["capabilities"] = capsPayload
					}
					_ = json.NewEncoder(w).Encode(body)
				default:
					http.NotFound(w, r)
				}
			}))
			defer srv.Close()

			var stdout, stderr bytes.Buffer
			env := newTestEnv(t, &stdout, &stderr)

			code := cli.RunDoctor([]string{
				"--vp-dir", vpApp,
				"--plugins-dir", pluginsRoot,
				"--bridge-url", srv.URL,
			}, env, "0.4.0")
			if code != 0 {
				t.Fatalf("doctor exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
			}
			out := stdout.String()
			wantLine := "[OK]   Capabilities: edition_tier=" + tc.tier + ", diagram_types=[ActivityDiagram, ClassDiagram], export_formats=[png, svg]"
			if !strings.Contains(out, wantLine) {
				t.Errorf("doctor output missing %q:\n%s", wantLine, out)
			}
		})
	}
}

func TestDoctorStalePluginMismatch(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": false,
				"projectName":   "",
				"pluginVersion": "0.3.0",
			})
		case "/project":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"project_name": "",
				"vp_edition":   "Visual Paradigm Enterprise",
			})
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", srv.URL,
	}, env, "0.4.0")

	if code != 0 {
		t.Fatalf("doctor stale warning should exit 0, got %d:\n%s", code, stdout.String())
	}
	out := stdout.String()
	if !strings.Contains(out, "[WARN] Stale running plugin detected") ||
		!strings.Contains(out, "restart Visual Paradigm") {
		t.Fatalf("expected stale plugin restart warning:\n%s", out)
	}
	extractJSONSnippet(t, out)
}

func TestDoctorBridgeOfflinePrintsWarningAndSnippet(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

	// Start and immediately close a server to get a guaranteed-offline loopback URL.
	srv := httptest.NewServer(http.NotFoundHandler())
	offlineURL := srv.URL
	srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", offlineURL,
	}, env, "0.4.0")

	if code != 0 {
		t.Fatalf("doctor offline bridge should exit 0 (warning only), got %d:\n%s", code, stdout.String())
	}
	out := stdout.String()
	if !strings.Contains(out, "[WARN] Loopback bridge offline") {
		t.Fatalf("expected offline bridge warning:\n%s", out)
	}
	extractJSONSnippet(t, out)
}

func TestDoctorHardFailuresExitNonZeroAndStillPrintSnippet(t *testing.T) {
	tmp := t.TempDir()
	oldVP := createMacVPApp(t, tmp, "18.0")
	missingPlugins := filepath.Join(tmp, "empty-plugins")

	srv := httptest.NewServer(http.NotFoundHandler())
	offlineURL := srv.URL
	srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunDoctor([]string{
		"--vp-dir", oldVP,
		"--plugins-dir", missingPlugins,
		"--bridge-url", offlineURL,
	}, env, "0.4.0")

	if code != 1 {
		t.Fatalf("expected exit 1 on hard failure, got %d:\n%s", code, stdout.String())
	}
	out := stdout.String()
	if !strings.Contains(out, "[FAIL] Visual Paradigm installation: version 18.0") {
		t.Fatalf("expected VP < 18.1 failure:\n%s", out)
	}
	if !strings.Contains(out, "[FAIL] Installed plugin files") {
		t.Fatalf("expected missing plugin failure:\n%s", out)
	}
	extractJSONSnippet(t, out)
}

func TestDoctorFlagsPre040BridgeMissingPluginVersionAsStale(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": false,
				"projectName":   "",
			})
		case "/project":
			_ = json.NewEncoder(w).Encode(map[string]any{"project_name": ""})
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", srv.URL,
	}, env, "0.4.0")

	if code != 0 {
		t.Fatalf("expected exit 0, got %d:\n%s", code, stdout.String())
	}
	if !strings.Contains(stdout.String(), "Stale running plugin detected") ||
		!strings.Contains(stdout.String(), "pre-0.4.0") {
		t.Fatalf("expected stale pre-0.4.0 warning:\n%s", stdout.String())
	}
}

func TestInstallPluginLinuxDetectionAndBundleResolutionOrder(t *testing.T) {
	tmp := t.TempDir()
	linuxVP := filepath.Join(tmp, "Visual_Paradigm_18.1")
	_ = os.MkdirAll(filepath.Join(linuxVP, ".install4j"), 0o755)
	_ = os.WriteFile(
		filepath.Join(linuxVP, ".install4j", "i4jparams.conf"),
		[]byte(`<config><variable name="sys.version" value="18.1" /></config>`),
		0o644,
	)

	binDir := filepath.Join(tmp, "prefix", "bin")
	libexecDir := filepath.Join(tmp, "prefix", "libexec")
	_ = os.MkdirAll(binDir, 0o755)
	_ = os.MkdirAll(libexecDir, 0o755)
	exePath := filepath.Join(binDir, "vp-mcp-bridge")
	_ = os.WriteFile(exePath, []byte("bin"), 0o755)
	_ = os.WriteFile(filepath.Join(libexecDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(libexecDir, "vp-mcp-bridge.jar"), []byte("jar-from-libexec"), 0o644)

	xdgConfig := filepath.Join(tmp, "xdg")
	var stdout, stderr bytes.Buffer
	env := &cli.Env{
		GOOS:        "linux",
		Executable:  func() (string, error) { return exePath, nil },
		UserHomeDir: func() (string, error) { return tmp, nil },
		Getenv: func(k string) string {
			if k == "XDG_CONFIG_HOME" {
				return xdgConfig
			}
			return ""
		},
		Glob:   func(string) ([]string, error) { return []string{linuxVP}, nil },
		Stdout: &stdout,
		Stderr: &stderr,
	}

	code := cli.RunInstallPlugin(nil, env)
	if code != 0 {
		t.Fatalf("linux install-plugin exit=%d, stderr=%s, stdout=%s", code, stderr.String(), stdout.String())
	}

	expectedJar := filepath.Join(xdgConfig, "VisualParadigm", "plugins", "vp-mcp-bridge", "vp-mcp-bridge.jar")
	got, err := os.ReadFile(expectedJar)
	if err != nil || string(got) != "jar-from-libexec" {
		t.Fatalf("expected jar at %s from libexec, got %q (err=%v)", expectedJar, string(got), err)
	}
}

func TestDetectVPSideBySidePrefersCompatibleAndHighestSemver(t *testing.T) {
	t.Run("side-by-side 18.0 and 18.1 prefers compatible 18.1", func(t *testing.T) {
		tmp := t.TempDir()
		vp180 := createMacVPAppNamed(t, tmp, "Visual Paradigm.app", "18.0")
		vp181 := createMacVPAppNamed(t, tmp, "Visual Paradigm 18.1.app", "18.1")

		var stdout, stderr bytes.Buffer
		env := newTestEnv(t, &stdout, &stderr)
		env.Glob = func(pat string) ([]string, error) {
			if pat == "/Applications/Visual Paradigm.app" {
				return []string{vp180}, nil
			}
			if pat == "/Applications/Visual Paradigm*.app" {
				return []string{vp180, vp181}, nil
			}
			return nil, nil
		}

		info, err := cli.DetectVP(env, "")
		if err != nil {
			t.Fatalf("DetectVP error: %v", err)
		}
		if !info.Detected || !info.Compatible || info.Version != "18.1" || info.Path != vp181 {
			t.Fatalf("expected compatible VP 18.1 (%s), got %+v", vp181, info)
		}
	})

	t.Run("multi-digit minor 18.10 beats 18.2 regardless of discovery order", func(t *testing.T) {
		tmp := t.TempDir()
		vp182 := createMacVPAppNamed(t, tmp, "Visual Paradigm.app", "18.2")
		vp1810 := createMacVPAppNamed(t, tmp, "Visual Paradigm Next.app", "18.10")

		var stdout, stderr bytes.Buffer
		env := newTestEnv(t, &stdout, &stderr)
		env.Glob = func(pat string) ([]string, error) {
			if pat == "/Applications/Visual Paradigm.app" {
				return []string{vp182}, nil
			}
			if pat == "/Applications/Visual Paradigm*.app" {
				return []string{vp182, vp1810}, nil
			}
			return nil, nil
		}

		info, err := cli.DetectVP(env, "")
		if err != nil {
			t.Fatalf("DetectVP error: %v", err)
		}
		if !info.Detected || !info.Compatible || info.Version != "18.10" || info.Path != vp1810 {
			t.Fatalf("expected VP 18.10 (%s) over 18.2, got %+v", vp1810, info)
		}
	})
}

func TestUnparseableVPVersionWarnsInsteadOfHardFailing(t *testing.T) {
	for _, rawVer := range []string{"custom-build", "19"} {
		t.Run(rawVer, func(t *testing.T) {
			tmp := t.TempDir()
			vpApp := createMacVPApp(t, tmp, rawVer)
			bundleDir := filepath.Join(tmp, "bundle")
			_ = os.MkdirAll(bundleDir, 0o755)
			_ = os.WriteFile(filepath.Join(bundleDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
			_ = os.WriteFile(filepath.Join(bundleDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

			pluginsRoot := filepath.Join(tmp, "plugins")
			var installOut, installErr bytes.Buffer
			env := newTestEnv(t, &installOut, &installErr)

			installCode := cli.RunInstallPlugin([]string{
				"--vp-dir", vpApp,
				"--plugins-dir", pluginsRoot,
				"--plugin-archive", bundleDir,
			}, env)
			if installCode != 0 {
				t.Fatalf("install-plugin with version %q exited %d (want 0); stderr=%s stdout=%s",
					rawVer, installCode, installErr.String(), installOut.String())
			}
			if !strings.Contains(installOut.String(), "[WARN]") {
				t.Fatalf("expected [WARN] in install-plugin output for version %q, got:\n%s", rawVer, installOut.String())
			}

			srv := httptest.NewServer(http.NotFoundHandler())
			offlineURL := srv.URL
			srv.Close()

			var docOut, docErr bytes.Buffer
			docEnv := newTestEnv(t, &docOut, &docErr)
			docCode := cli.RunDoctor([]string{
				"--vp-dir", vpApp,
				"--plugins-dir", pluginsRoot,
				"--bridge-url", offlineURL,
			}, docEnv, "0.4.0")
			if docCode != 0 {
				t.Fatalf("doctor with version %q exited %d (want 0); stderr=%s stdout=%s",
					rawVer, docCode, docErr.String(), docOut.String())
			}
			if !strings.Contains(docOut.String(), "[WARN] Visual Paradigm installation:") {
				t.Fatalf("expected [WARN] Visual Paradigm installation for %q, got:\n%s", rawVer, docOut.String())
			}
		})
	}
}

func TestInstallBundleAtomicOrderKeepsOldPluginXMLOnJARWriteFailure(t *testing.T) {
	for _, isArchive := range []bool{false, true} {
		name := "dir"
		if isArchive {
			name = "targz"
		}
		t.Run(name, func(t *testing.T) {
			tmp := t.TempDir()
			targetDir := filepath.Join(tmp, "target", "vp-mcp-bridge")
			if err := os.MkdirAll(targetDir, 0o755); err != nil {
				t.Fatalf("mkdir targetDir: %v", err)
			}
			// Seed existing 0.3.0 plugin.xml and make vp-mcp-bridge.jar a non-empty directory
			// so atomic rename of the JAR fails deterministically.
			xmlTarget := filepath.Join(targetDir, "plugin.xml")
			if err := os.WriteFile(xmlTarget, []byte(samplePluginXML030), 0o644); err != nil {
				t.Fatalf("seed plugin.xml: %v", err)
			}
			jarBlockingDir := filepath.Join(targetDir, "vp-mcp-bridge.jar")
			if err := os.MkdirAll(jarBlockingDir, 0o755); err != nil {
				t.Fatalf("mkdir blocking jar dir: %v", err)
			}
			if err := os.WriteFile(filepath.Join(jarBlockingDir, "blocker"), []byte("x"), 0o644); err != nil {
				t.Fatalf("write blocker: %v", err)
			}

			var bundle cli.PluginBundle
			if isArchive {
				archivePath := filepath.Join(tmp, "vp-mcp-bridge-plugin-0.4.0.tar.gz")
				createPluginTarGz(t, archivePath, map[string][]byte{
					"plugin.xml":        []byte(samplePluginXML040),
					"vp-mcp-bridge.jar": []byte("new-jar-bytes"),
				})
				bundle = cli.PluginBundle{Path: archivePath, IsArchive: true}
			} else {
				srcDir := filepath.Join(tmp, "src")
				_ = os.MkdirAll(srcDir, 0o755)
				_ = os.WriteFile(filepath.Join(srcDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
				_ = os.WriteFile(filepath.Join(srcDir, "vp-mcp-bridge.jar"), []byte("new-jar-bytes"), 0o644)
				bundle = cli.PluginBundle{Path: srcDir, IsArchive: false}
			}

			if _, err := cli.InstallBundleFiles(bundle, targetDir); err == nil {
				t.Fatalf("expected InstallBundleFiles to fail when JAR destination is a directory")
			}

			gotXML, err := os.ReadFile(xmlTarget)
			if err != nil {
				t.Fatalf("read plugin.xml after failed JAR commit: %v", err)
			}
			if string(gotXML) != samplePluginXML030 {
				t.Fatalf("plugin.xml was overwritten despite JAR write failure! got:\n%s", string(gotXML))
			}
		})
	}
}

func TestInstallBundleRejectsJarSHA256Mismatch(t *testing.T) {
	badCompat := `{"plugin_version":"0.4.0","min_vp_version":"18.1","jar_sha256":"0000000000000000000000000000000000000000000000000000000000000000"}`

	for _, isArchive := range []bool{false, true} {
		name := "dir"
		if isArchive {
			name = "targz"
		}
		t.Run(name, func(t *testing.T) {
			tmp := t.TempDir()
			targetDir := filepath.Join(tmp, "target", "vp-mcp-bridge")

			var bundle cli.PluginBundle
			if isArchive {
				archivePath := filepath.Join(tmp, "vp-mcp-bridge-plugin-0.4.0.tar.gz")
				createPluginTarGz(t, archivePath, map[string][]byte{
					"plugin.xml":         []byte(samplePluginXML040),
					"vp-mcp-bridge.jar":  []byte("actual-jar-content"),
					"compatibility.json": []byte(badCompat),
				})
				bundle = cli.PluginBundle{Path: archivePath, IsArchive: true}
			} else {
				srcDir := filepath.Join(tmp, "src")
				_ = os.MkdirAll(srcDir, 0o755)
				_ = os.WriteFile(filepath.Join(srcDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
				_ = os.WriteFile(filepath.Join(srcDir, "vp-mcp-bridge.jar"), []byte("actual-jar-content"), 0o644)
				_ = os.WriteFile(filepath.Join(srcDir, "compatibility.json"), []byte(badCompat), 0o644)
				bundle = cli.PluginBundle{Path: srcDir, IsArchive: false}
			}

			_, err := cli.InstallBundleFiles(bundle, targetDir)
			if err == nil {
				t.Fatalf("expected jar_sha256 mismatch error, got nil")
			}
			if !strings.Contains(strings.ToLower(err.Error()), "sha256") {
				t.Fatalf("expected sha256 error message, got: %v", err)
			}
			if _, statErr := os.Stat(filepath.Join(targetDir, "plugin.xml")); !os.IsNotExist(statErr) {
				t.Fatalf("plugin.xml must not be written when jar_sha256 fails")
			}
			if _, statErr := os.Stat(filepath.Join(targetDir, "vp-mcp-bridge.jar")); !os.IsNotExist(statErr) {
				t.Fatalf("vp-mcp-bridge.jar must not be written when jar_sha256 fails")
			}
		})
	}

	t.Run("matching jar_sha256 succeeds", func(t *testing.T) {
		tmp := t.TempDir()
		jarPayload := []byte("verified-jar-payload")
		sum := sha256.Sum256(jarPayload)
		goodCompat := `{"plugin_version":"0.4.0","min_vp_version":"18.1","jar_sha256":"` + hex.EncodeToString(sum[:]) + `"}`
		archivePath := filepath.Join(tmp, "vp-mcp-bridge-plugin-0.4.0.tar.gz")
		createPluginTarGz(t, archivePath, map[string][]byte{
			"plugin.xml":         []byte(samplePluginXML040),
			"vp-mcp-bridge.jar":  jarPayload,
			"compatibility.json": []byte(goodCompat),
		})
		targetDir := filepath.Join(tmp, "ok-target")
		xmlInfo, err := cli.InstallBundleFiles(cli.PluginBundle{Path: archivePath, IsArchive: true}, targetDir)
		if err != nil {
			t.Fatalf("expected matching jar_sha256 to succeed, got: %v", err)
		}
		if xmlInfo.Version != "0.4.0" {
			t.Fatalf("expected version 0.4.0, got %q", xmlInfo.Version)
		}
	})
}

func TestInstallBundleRejectsDuplicateAndSymlinkTarEntries(t *testing.T) {
	t.Run("duplicate plugin.xml", func(t *testing.T) {
		tmp := t.TempDir()
		archivePath := filepath.Join(tmp, "dup-xml.tar.gz")
		createOrderedPluginTarGz(t, archivePath, []rawTarEntry{
			{name: "plugin.xml", content: []byte(samplePluginXML030)},
			{name: "vp-mcp-bridge.jar", content: []byte("jar")},
			{name: "sub/plugin.xml", content: []byte(samplePluginXML040)},
		})
		_, err := cli.InstallBundleFiles(cli.PluginBundle{Path: archivePath, IsArchive: true}, filepath.Join(tmp, "out"))
		if err == nil || !strings.Contains(strings.ToLower(err.Error()), "duplicate") {
			t.Fatalf("expected duplicate plugin.xml error, got: %v", err)
		}
	})

	t.Run("duplicate vp-mcp-bridge.jar", func(t *testing.T) {
		tmp := t.TempDir()
		archivePath := filepath.Join(tmp, "dup-jar.tar.gz")
		createOrderedPluginTarGz(t, archivePath, []rawTarEntry{
			{name: "plugin.xml", content: []byte(samplePluginXML040)},
			{name: "vp-mcp-bridge.jar", content: []byte("jar-1")},
			{name: "sub/vp-mcp-bridge.jar", content: []byte("jar-2")},
		})
		_, err := cli.InstallBundleFiles(cli.PluginBundle{Path: archivePath, IsArchive: true}, filepath.Join(tmp, "out"))
		if err == nil || !strings.Contains(strings.ToLower(err.Error()), "duplicate") {
			t.Fatalf("expected duplicate vp-mcp-bridge.jar error, got: %v", err)
		}
	})

	t.Run("symlink entry rejected", func(t *testing.T) {
		tmp := t.TempDir()
		archivePath := filepath.Join(tmp, "symlink.tar.gz")
		createOrderedPluginTarGz(t, archivePath, []rawTarEntry{
			{name: "plugin.xml", typeflag: tar.TypeSymlink, linkname: "/etc/passwd"},
			{name: "vp-mcp-bridge.jar", content: []byte("jar")},
		})
		_, err := cli.InstallBundleFiles(cli.PluginBundle{Path: archivePath, IsArchive: true}, filepath.Join(tmp, "out"))
		if err == nil || !strings.Contains(err.Error(), "regular file") {
			t.Fatalf("expected non-regular file rejection, got: %v", err)
		}
	})
}

func TestDoctorMCPConfigSnippetMatchesConfigureClientFormat(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML040), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("shaded-jar"), 0o644)

	srv := httptest.NewServer(http.NotFoundHandler())
	customURL := srv.URL
	srv.Close()

	exePath := filepath.Join(tmp, "opt", "bin", "vp-mcp-bridge")

	// 1. Custom --bridge-url -> doctor snippet matches configure-client --dry-run JSON exactly.
	var customOut, customErr bytes.Buffer
	env := newTestEnv(t, &customOut, &customErr)
	env.Executable = func() (string, error) { return exePath, nil }
	_ = cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", customURL,
	}, env, "0.4.0")

	var cfgOut, cfgErr bytes.Buffer
	cfgEnv := newTestEnv(t, &cfgOut, &cfgErr)
	cfgEnv.Executable = func() (string, error) { return exePath, nil }
	cfgCode := cli.RunConfigureClient([]string{
		"--client", "cursor",
		"--config-path", filepath.Join(tmp, "does-not-exist", "mcp.json"),
		"--bridge-url", customURL,
		"--dry-run",
	}, cfgEnv)
	if cfgCode != 0 {
		t.Fatalf("configure-client dry-run failed: %d stderr=%s", cfgCode, cfgErr.String())
	}

	customSnippet := extractJSONSnippet(t, customOut.String())
	cfgSnippet := extractJSONSnippet(t, cfgOut.String())
	docJSON, _ := json.Marshal(customSnippet)
	cfgJSON, _ := json.Marshal(cfgSnippet)
	if string(docJSON) != string(cfgJSON) {
		t.Fatalf("doctor snippet does not match configure-client snippet:\ndoctor: %s\ncfg:    %s", docJSON, cfgJSON)
	}

	// 2. Default bridge URL -> snippet still includes absolute command and env.VP_BRIDGE_URL.
	var defaultOut, defaultErr bytes.Buffer
	defaultEnv := newTestEnv(t, &defaultOut, &defaultErr)
	defaultEnv.Executable = func() (string, error) { return exePath, nil }
	_ = cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", "http://127.0.0.1:19876",
	}, defaultEnv, "0.4.0")

	defaultSnippet := extractJSONSnippet(t, defaultOut.String())
	defaultEntry := defaultSnippet["mcpServers"].(map[string]any)["vp-mcp-bridge"].(map[string]any)
	if defaultEntry["command"] != exePath {
		t.Fatalf("expected absolute command %q, got %+v", exePath, defaultEntry["command"])
	}
	envMap, ok := defaultEntry["env"].(map[string]any)
	if !ok || envMap["VP_BRIDGE_URL"] != "http://127.0.0.1:19876" {
		t.Fatalf("expected env.VP_BRIDGE_URL=%q, got: %+v", vpclient.DefaultBaseURL, defaultEntry)
	}

	// 3. Direct MCPClientConfigJSON unit assertions
	if !strings.Contains(cli.MCPClientConfigJSON(vpclient.DefaultBaseURL), `"VP_BRIDGE_URL": "http://127.0.0.1:19876"`) {
		t.Fatalf("MCPClientConfigJSON(DefaultBaseURL) missing VP_BRIDGE_URL:\n%s", cli.MCPClientConfigJSON(vpclient.DefaultBaseURL))
	}
	if !strings.Contains(cli.MCPClientConfigJSON("http://127.0.0.1:29876"), `"VP_BRIDGE_URL": "http://127.0.0.1:29876"`) {
		t.Fatalf("MCPClientConfigJSON(custom) missing VP_BRIDGE_URL:\n%s", cli.MCPClientConfigJSON("http://127.0.0.1:29876"))
	}
}

func TestRunConfigureClient(t *testing.T) {
	t.Run("flag validation errors return exit code 2", func(t *testing.T) {
		cases := []struct {
			name string
			args []string
		}{
			{"missing client", nil},
			{"empty client", []string{"--client", ""}},
			{"unknown client", []string{"--client", "emacs"}},
			{"invalid bridge url scheme", []string{"--client", "cursor", "--bridge-url", "ftp://127.0.0.1:19876"}},
			{"invalid bridge url empty host", []string{"--client", "cursor", "--bridge-url", "http://:19876"}},
			{"unknown flag", []string{"--client", "cursor", "--nope"}},
			{"unexpected positional arg", []string{"--client", "cursor", "extra"}},
		}
		for _, tc := range cases {
			t.Run(tc.name, func(t *testing.T) {
				var stdout, stderr bytes.Buffer
				env := newTestEnv(t, &stdout, &stderr)
				if code := cli.RunConfigureClient(tc.args, env); code != 2 {
					t.Fatalf("expected exit 2, got %d (stdout=%q stderr=%q)", code, stdout.String(), stderr.String())
				}
			})
		}
	})

	t.Run("help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := newTestEnv(t, &stdout, &stderr)
		if code := cli.RunConfigureClient([]string{"--help"}, env); code != 0 {
			t.Fatalf("expected exit 0, got %d", code)
		}
		if !strings.Contains(stdout.String(), "configure-client") {
			t.Fatalf("expected usage in stdout: %q", stdout.String())
		}
	})

	t.Run("dry-run, create, unchanged, update read-only, malformed error", func(t *testing.T) {
		tmp := t.TempDir()
		cfgPath := filepath.Join(tmp, "sub", "mcp_config.json")
		exePath := filepath.Join(tmp, "bin", "vp-mcp-bridge")

		run := func(args ...string) (int, string, string) {
			var out, errBuf bytes.Buffer
			env := newTestEnv(t, &out, &errBuf)
			env.Executable = func() (string, error) { return exePath, nil }
			code := cli.RunConfigureClient(args, env)
			return code, out.String(), errBuf.String()
		}

		// dry-run
		code, out, errStr := run("--client", "antigravity", "--config-path", cfgPath, "--dry-run")
		if code != 0 {
			t.Fatalf("dry-run exit=%d stderr=%s", code, errStr)
		}
		if !strings.Contains(out, "Planned status: create") {
			t.Fatalf("missing planned status create:\n%s", out)
		}
		if _, err := os.Stat(cfgPath); !os.IsNotExist(err) {
			t.Fatalf("dry-run created config file")
		}

		// create
		code, out, errStr = run("--client", "antigravity", "--config-path", cfgPath)
		if code != 0 {
			t.Fatalf("create exit=%d stderr=%s", code, errStr)
		}
		if !strings.Contains(out, "Status: create") || !strings.Contains(out, "restart or reload antigravity") {
			t.Fatalf("unexpected create output:\n%s", out)
		}

		// unchanged
		code, out, errStr = run("--client", "antigravity", "--config-path", cfgPath)
		if code != 0 {
			t.Fatalf("unchanged exit=%d stderr=%s", code, errStr)
		}
		if !strings.Contains(out, "Status: unchanged") {
			t.Fatalf("unexpected unchanged output:\n%s", out)
		}

		// update with --read-only and custom --bridge-url
		code, out, errStr = run("--client", "antigravity", "--config-path", cfgPath, "--read-only", "--bridge-url", "http://127.0.0.1:29876")
		if code != 0 {
			t.Fatalf("update exit=%d stderr=%s", code, errStr)
		}
		if !strings.Contains(out, "Status: update") {
			t.Fatalf("unexpected update output:\n%s", out)
		}
		data, err := os.ReadFile(cfgPath)
		if err != nil {
			t.Fatalf("read updated config: %v", err)
		}
		if !strings.Contains(string(data), `"--read-only"`) || !strings.Contains(string(data), `"http://127.0.0.1:29876"`) {
			t.Fatalf("unexpected config content:\n%s", data)
		}

		// malformed existing file returns exit 1 and does not modify file
		corruptPath := filepath.Join(tmp, "bad.json")
		_ = os.WriteFile(corruptPath, []byte("{bad"), 0o644)
		code, _, errStr = run("--client", "cursor", "--config-path", corruptPath)
		if code != 1 {
			t.Fatalf("expected exit 1 on malformed JSON, got %d (stderr=%s)", code, errStr)
		}
		gotBad, _ := os.ReadFile(corruptPath)
		if string(gotBad) != "{bad" {
			t.Fatalf("malformed file modified: %q", string(gotBad))
		}
	})
}

func TestDoctorDoesNotEmitStaleRestartWarningWhenOnDiskPluginIsAlsoPre040(t *testing.T) {
	tmp := t.TempDir()
	vpApp := createMacVPApp(t, tmp, "18.1")
	pluginsRoot := filepath.Join(tmp, "plugins")
	pluginDir := filepath.Join(pluginsRoot, "vp-mcp-bridge")
	_ = os.MkdirAll(pluginDir, 0o755)
	_ = os.WriteFile(filepath.Join(pluginDir, "plugin.xml"), []byte(samplePluginXML030), 0o644)
	_ = os.WriteFile(filepath.Join(pluginDir, "vp-mcp-bridge.jar"), []byte("old-shaded-jar"), 0o644)

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			// Pre-0.4.0 running plugin omits pluginVersion
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": false,
				"projectName":   "",
			})
		case "/project":
			_ = json.NewEncoder(w).Encode(map[string]any{"project_name": ""})
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	var stdout, stderr bytes.Buffer
	env := newTestEnv(t, &stdout, &stderr)

	code := cli.RunDoctor([]string{
		"--vp-dir", vpApp,
		"--plugins-dir", pluginsRoot,
		"--bridge-url", srv.URL,
	}, env, "0.4.0")

	if code != 0 {
		t.Fatalf("expected exit 0, got %d:\n%s", code, stdout.String())
	}
	out := stdout.String()
	if !strings.Contains(out, "[OK]   Loopback bridge reachable") {
		t.Fatalf("expected reachable loopback bridge in output:\n%s", out)
	}
	if !strings.Contains(out, "differs from CLI version") {
		t.Fatalf("expected CLI-vs-disk mismatch warning:\n%s", out)
	}
	if strings.Contains(out, "Stale running plugin detected") {
		t.Fatalf("must NOT tell user to restart VP when on-disk plugin is 0.3.0 and running bridge is pre-0.4.0:\n%s", out)
	}
}
