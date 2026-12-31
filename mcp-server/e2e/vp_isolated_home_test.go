package e2e_test

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
)

func TestStageIsolatedVPHome_DarwinStagesPluginAndLinksConfigEntries(t *testing.T) {
	repoRoot := t.TempDir()
	realHome := t.TempDir()
	tempHome := t.TempDir()

	// Create fake repo plugin artifacts.
	if err := os.MkdirAll(filepath.Join(repoRoot, "target"), 0o755); err != nil {
		t.Fatal(err)
	}
	wantXML := "<plugin id=\"io.github.venth.vpmcp\"/>"
	wantJAR := "fresh-e2e-jar-bytes"
	if err := os.WriteFile(filepath.Join(repoRoot, "plugin.xml"), []byte(wantXML), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(repoRoot, "target", "vp-mcp-bridge.jar"), []byte(wantJAR), 0o644); err != nil {
		t.Fatal(err)
	}

	// Create fake real VP user dir with license/config entries and excluded entries.
	realVPDir := filepath.Join(realHome, "Library", "Application Support", "VisualParadigm")
	for _, dir := range []string{
		filepath.Join(realVPDir, "plugins", "vp-mcp-bridge"),
		filepath.Join(realVPDir, "ws"),
		filepath.Join(realVPDir, "tmp"),
		filepath.Join(realVPDir, "browser-logs"),
		filepath.Join(realVPDir, ".vplls"),
	} {
		if err := os.MkdirAll(dir, 0o755); err != nil {
			t.Fatal(err)
		}
	}
	liveJARPath := filepath.Join(realVPDir, "plugins", "vp-mcp-bridge", "vp-mcp-bridge.jar")
	if err := os.WriteFile(liveJARPath, []byte("live-gui-jar-bytes"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(realVPDir, "vp.log"), []byte("gui-log"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(realVPDir, ".license.dat"), []byte("enterprise-license"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(realVPDir, "evaluation.dat"), []byte("eval"), 0o644); err != nil {
		t.Fatal(err)
	}

	staged, err := e2e.StageIsolatedVPHome(e2e.IsolatedVPHomeOptions{
		GOOS:        "darwin",
		TempHome:    tempHome,
		RepoRoot:    repoRoot,
		Getenv:      func(string) string { return "" },
		UserHomeDir: func() (string, error) { return realHome, nil },
	})
	if err != nil {
		t.Fatalf("StageIsolatedVPHome() error = %v", err)
	}

	// Verify staged plugin files match repo artifacts, not live GUI JAR.
	gotXML, err := os.ReadFile(filepath.Join(staged.StagedPluginDir, "plugin.xml"))
	if err != nil {
		t.Fatalf("read staged plugin.xml: %v", err)
	}
	if string(gotXML) != wantXML {
		t.Fatalf("staged plugin.xml = %q, want %q", string(gotXML), wantXML)
	}

	gotJAR, err := os.ReadFile(filepath.Join(staged.StagedPluginDir, "vp-mcp-bridge.jar"))
	if err != nil {
		t.Fatalf("read staged vp-mcp-bridge.jar: %v", err)
	}
	if string(gotJAR) != wantJAR {
		t.Fatalf("staged vp-mcp-bridge.jar = %q, want %q", string(gotJAR), wantJAR)
	}

	// Verify license/config entries are symlinked into tempVPUserDir.
	for _, linked := range []string{".license.dat", "evaluation.dat", ".vplls"} {
		dst := filepath.Join(staged.TempVPUserDir, linked)
		target, err := os.Readlink(dst)
		if err != nil {
			t.Fatalf("expected symlink for %s: %v", linked, err)
		}
		wantTarget := filepath.Join(realVPDir, linked)
		if target != wantTarget {
			t.Fatalf("symlink %s -> %q, want %q", linked, target, wantTarget)
		}
	}

	// Verify excluded entries are NOT symlinked into tempVPUserDir.
	for _, excluded := range []string{"ws", "vp.log", "tmp", "browser-logs"} {
		dst := filepath.Join(staged.TempVPUserDir, excluded)
		if _, err := os.Lstat(dst); !os.IsNotExist(err) {
			t.Fatalf("excluded entry %q should not exist in isolated VP dir (err=%v)", excluded, err)
		}
	}

	// Verify plugins dir is a real directory, not a symlink to realVPDir/plugins.
	pluginsInfo, err := os.Lstat(filepath.Join(staged.TempVPUserDir, "plugins"))
	if err != nil {
		t.Fatalf("lstat staged plugins dir: %v", err)
	}
	if pluginsInfo.Mode()&os.ModeSymlink != 0 {
		t.Fatalf("staged plugins dir must not be a symlink")
	}

	// Verify live GUI JAR is untouched.
	gotLiveJAR, err := os.ReadFile(liveJARPath)
	if err != nil {
		t.Fatalf("read live GUI JAR: %v", err)
	}
	if string(gotLiveJAR) != "live-gui-jar-bytes" {
		t.Fatalf("live GUI JAR was modified: got %q", string(gotLiveJAR))
	}
}

func TestStageIsolatedVPHome_LinuxUsesConfigDirAndSupportsEnvOverride(t *testing.T) {
	repoRoot := t.TempDir()
	realHome := t.TempDir()
	tempHome := t.TempDir()
	customJAR := filepath.Join(t.TempDir(), "custom-bridge.jar")

	if err := os.WriteFile(filepath.Join(repoRoot, "plugin.xml"), []byte("<plugin/>"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(customJAR, []byte("override-jar"), 0o644); err != nil {
		t.Fatal(err)
	}

	realXDG := filepath.Join(realHome, "custom-xdg")
	realVPDir := filepath.Join(realXDG, "VisualParadigm")
	if err := os.MkdirAll(realVPDir, 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(realVPDir, ".license.dat"), []byte("lic"), 0o644); err != nil {
		t.Fatal(err)
	}

	env := map[string]string{
		e2e.EnvPluginJAR:  customJAR,
		"XDG_CONFIG_HOME": realXDG,
	}
	staged, err := e2e.StageIsolatedVPHome(e2e.IsolatedVPHomeOptions{
		GOOS:        "linux",
		TempHome:    tempHome,
		RepoRoot:    repoRoot,
		Getenv:      func(k string) string { return env[k] },
		UserHomeDir: func() (string, error) { return realHome, nil },
	})
	if err != nil {
		t.Fatalf("StageIsolatedVPHome() error = %v", err)
	}

	wantVPDir := filepath.Join(tempHome, ".config", "VisualParadigm")
	if staged.TempVPUserDir != wantVPDir {
		t.Fatalf("TempVPUserDir = %q, want %q", staged.TempVPUserDir, wantVPDir)
	}
	if staged.XDGConfigHome != filepath.Join(tempHome, ".config") {
		t.Fatalf("XDGConfigHome = %q, want %q", staged.XDGConfigHome, filepath.Join(tempHome, ".config"))
	}

	gotJAR, err := os.ReadFile(filepath.Join(staged.StagedPluginDir, "vp-mcp-bridge.jar"))
	if err != nil {
		t.Fatalf("read staged JAR: %v", err)
	}
	if string(gotJAR) != "override-jar" {
		t.Fatalf("staged JAR = %q, want %q", string(gotJAR), "override-jar")
	}

	target, err := os.Readlink(filepath.Join(staged.TempVPUserDir, ".license.dat"))
	if err != nil {
		t.Fatalf("expected symlink for .license.dat: %v", err)
	}
	if target != filepath.Join(realVPDir, ".license.dat") {
		t.Fatalf("symlink target = %q, want %q", target, filepath.Join(realVPDir, ".license.dat"))
	}
}

func TestStageIsolatedVPHome_MissingJARReturnsClearError(t *testing.T) {
	repoRoot := t.TempDir()
	if err := os.WriteFile(filepath.Join(repoRoot, "plugin.xml"), []byte("<plugin/>"), 0o644); err != nil {
		t.Fatal(err)
	}

	_, err := e2e.StageIsolatedVPHome(e2e.IsolatedVPHomeOptions{
		GOOS:        "darwin",
		TempHome:    t.TempDir(),
		RepoRoot:    repoRoot,
		Getenv:      func(string) string { return "" },
		UserHomeDir: func() (string, error) { return t.TempDir(), nil },
	})
	if err == nil {
		t.Fatal("expected error when vp-mcp-bridge.jar is missing")
	}
	if !strings.Contains(err.Error(), "mvnw") {
		t.Fatalf("expected build hint in error, got: %v", err)
	}
}
