package cli_test

import (
	"archive/tar"
	"bytes"
	"compress/gzip"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/cli"
)

const samplePluginXML040 = `<?xml version="1.0" encoding="UTF-8"?>
<plugin id="io.github.venth.vpmcp" name="VP MCP Bridge" version="0.4.0" class="io.github.venth.vpmcp.adapter.VpBridgePlugin"/>
`

const samplePluginXML030 = `<?xml version="1.0" encoding="UTF-8"?>
<plugin id="io.github.venth.vpmcp" name="VP MCP Bridge" version="0.3.0" class="io.github.venth.vpmcp.adapter.VpBridgePlugin"/>
`

func createMacVPApp(t *testing.T, root, version string) string {
	t.Helper()
	appDir := filepath.Join(root, "Visual Paradigm.app")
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
	raw := strings.TrimSpace(output[idx:])
	var parsed map[string]any
	if err := json.Unmarshal([]byte(raw), &parsed); err != nil {
		t.Fatalf("invalid JSON snippet (%v):\n%s", err, raw)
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
	} {
		if !strings.Contains(out, want) {
			t.Errorf("doctor output missing %q:\n%s", want, out)
		}
	}
	if strings.Contains(out, "Stale running plugin") {
		t.Errorf("unexpected stale plugin warning:\n%s", out)
	}

	snippet := extractJSONSnippet(t, out)
	servers, ok := snippet["mcpServers"].(map[string]any)
	if !ok {
		t.Fatalf("mcpServers missing in snippet: %+v", snippet)
	}
	entry, ok := servers["vp-mcp-bridge"].(map[string]any)
	if !ok || entry["command"] != "vp-mcp-bridge" {
		t.Fatalf("unexpected mcpServers.vp-mcp-bridge entry: %+v", servers)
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
