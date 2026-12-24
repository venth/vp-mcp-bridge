package e2e_test

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
)

func envLookup(values map[string]string) func(string) string {
	return func(key string) string {
		return values[key]
	}
}

func mustMkdirAll(t *testing.T, path string) {
	t.Helper()
	if err := os.MkdirAll(path, 0o755); err != nil {
		t.Fatalf("mkdir %q: %v", path, err)
	}
}

func mustTouchFile(t *testing.T, path string) {
	t.Helper()
	mustMkdirAll(t, filepath.Dir(path))
	if err := os.WriteFile(path, []byte("#!/bin/sh\n"), 0o755); err != nil {
		t.Fatalf("write file %q: %v", path, err)
	}
}

func TestResolveVPLayout_MacOSBundle(t *testing.T) {
	root := t.TempDir()
	appDir := filepath.Join(root, "Visual Paradigm 18.1.app")
	binDir := filepath.Join(appDir, "Contents", "Resources", "app", "bin")
	javaBin := filepath.Join(appDir, "Contents", "Resources", "jre.bundle", "Contents", "Home", "bin", "java")

	mustMkdirAll(t, binDir)
	mustTouchFile(t, javaBin)

	layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
		GOOS:   "darwin",
		Getenv: envLookup(map[string]string{"VP_HOME": appDir}),
	})
	if err != nil {
		t.Fatalf("ResolveVPLayout returned unexpected error: %v", err)
	}

	if layout.HomeDir != appDir {
		t.Errorf("HomeDir = %q, want %q", layout.HomeDir, appDir)
	}
	if layout.BinDir != binDir {
		t.Errorf("BinDir = %q, want %q", layout.BinDir, binDir)
	}
	if layout.JavaBin != javaBin {
		t.Errorf("JavaBin = %q, want %q", layout.JavaBin, javaBin)
	}
}

func TestResolveVPLayout_MacOSJavaFallbacks(t *testing.T) {
	cases := []struct {
		name         string
		relativeJava string
	}{
		{
			name:         "jre_bundle_home_jre",
			relativeJava: filepath.Join("Contents", "Resources", "jre.bundle", "Contents", "Home", "jre", "bin", "java"),
		},
		{
			name:         "resources_jre",
			relativeJava: filepath.Join("Contents", "Resources", "jre", "bin", "java"),
		},
		{
			name:         "resources_app_jre",
			relativeJava: filepath.Join("Contents", "Resources", "app", "jre", "bin", "java"),
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			root := t.TempDir()
			appDir := filepath.Join(root, "Visual Paradigm.app")
			binDir := filepath.Join(appDir, "Contents", "Resources", "app", "bin")
			javaBin := filepath.Join(appDir, tc.relativeJava)

			mustMkdirAll(t, binDir)
			mustTouchFile(t, javaBin)

			layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
				GOOS:   "darwin",
				Getenv: envLookup(map[string]string{"VP_HOME": appDir}),
			})
			if err != nil {
				t.Fatalf("ResolveVPLayout returned unexpected error: %v", err)
			}
			if layout.JavaBin != javaBin {
				t.Errorf("JavaBin = %q, want %q", layout.JavaBin, javaBin)
			}
		})
	}
}

func TestResolveVPLayout_LinuxLayouts(t *testing.T) {
	cases := []struct {
		name        string
		relativeBin string
		relativeJRE string
	}{
		{
			name:        "direct_bin_and_jre",
			relativeBin: "bin",
			relativeJRE: filepath.Join("jre", "bin", "java"),
		},
		{
			name:        "application_subdir",
			relativeBin: filepath.Join("Application", "bin"),
			relativeJRE: filepath.Join("Application", "jre", "bin", "java"),
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			root := t.TempDir()
			vpHome := filepath.Join(root, "Visual_Paradigm_18.1")
			binDir := filepath.Join(vpHome, tc.relativeBin)
			javaBin := filepath.Join(vpHome, tc.relativeJRE)

			mustMkdirAll(t, binDir)
			mustTouchFile(t, javaBin)

			layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
				GOOS:   "linux",
				Getenv: envLookup(map[string]string{"VP_HOME": vpHome}),
			})
			if err != nil {
				t.Fatalf("ResolveVPLayout returned unexpected error: %v", err)
			}
			if layout.HomeDir != vpHome {
				t.Errorf("HomeDir = %q, want %q", layout.HomeDir, vpHome)
			}
			if layout.BinDir != binDir {
				t.Errorf("BinDir = %q, want %q", layout.BinDir, binDir)
			}
			if layout.JavaBin != javaBin {
				t.Errorf("JavaBin = %q, want %q", layout.JavaBin, javaBin)
			}
		})
	}
}

func TestResolveVPLayout_EnvPrecedence(t *testing.T) {
	root := t.TempDir()

	makeLinuxVP := func(name string) (string, string, string) {
		home := filepath.Join(root, name)
		bin := filepath.Join(home, "bin")
		java := filepath.Join(home, "jre", "bin", "java")
		mustMkdirAll(t, bin)
		mustTouchFile(t, java)
		return home, bin, java
	}

	vpHome, vpHomeBin, vpHomeJava := makeLinuxVP("vp_home")
	vpE2EApp, _, _ := makeLinuxVP("vp_e2e_app")
	vpAppDir, vpAppDirBin, vpAppDirJava := makeLinuxVP("vp_app_dir")

	customJava := filepath.Join(root, "custom-jdk", "bin", "java")
	legacyJava := filepath.Join(root, "legacy-jdk", "bin", "java")
	mustTouchFile(t, customJava)
	mustTouchFile(t, legacyJava)

	t.Run("VP_HOME_overrides_fallbacks", func(t *testing.T) {
		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_HOME":       vpHome,
				"VP_E2E_VP_APP": vpE2EApp,
				"VP_APP_DIR":    vpAppDir,
			}),
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.HomeDir != vpHome || layout.BinDir != vpHomeBin || layout.JavaBin != vpHomeJava {
			t.Errorf("got %+v, want HomeDir=%q BinDir=%q JavaBin=%q", layout, vpHome, vpHomeBin, vpHomeJava)
		}
	})

	t.Run("VP_E2E_VP_APP_fallback", func(t *testing.T) {
		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_E2E_VP_APP": vpE2EApp,
				"VP_APP_DIR":    vpAppDir,
			}),
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.HomeDir != vpE2EApp {
			t.Errorf("HomeDir = %q, want %q", layout.HomeDir, vpE2EApp)
		}
	})

	t.Run("VP_APP_DIR_fallback", func(t *testing.T) {
		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_APP_DIR": vpAppDir,
			}),
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.HomeDir != vpAppDir || layout.BinDir != vpAppDirBin || layout.JavaBin != vpAppDirJava {
			t.Errorf("got %+v, want HomeDir=%q", layout, vpAppDir)
		}
	})

	t.Run("VP_JAVA_BIN_overrides_VP_E2E_JAVA_BIN_and_bundled", func(t *testing.T) {
		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_HOME":         vpHome,
				"VP_JAVA_BIN":     customJava,
				"VP_E2E_JAVA_BIN": legacyJava,
			}),
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.JavaBin != customJava {
			t.Errorf("JavaBin = %q, want %q", layout.JavaBin, customJava)
		}
	})

	t.Run("VP_E2E_JAVA_BIN_fallback", func(t *testing.T) {
		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_HOME":         vpHome,
				"VP_E2E_JAVA_BIN": legacyJava,
			}),
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.JavaBin != legacyJava {
			t.Errorf("JavaBin = %q, want %q", layout.JavaBin, legacyJava)
		}
	})
}

func TestResolveVPLayout_AutoDiscovery(t *testing.T) {
	t.Run("darwin_search_glob", func(t *testing.T) {
		root := t.TempDir()
		appDir := filepath.Join(root, "Visual Paradigm 18.1.app")
		binDir := filepath.Join(appDir, "Contents", "Resources", "app", "bin")
		javaBin := filepath.Join(appDir, "Contents", "Resources", "jre.bundle", "Contents", "Home", "bin", "java")
		mustMkdirAll(t, binDir)
		mustTouchFile(t, javaBin)

		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS:        "darwin",
			Getenv:      envLookup(nil),
			SearchGlobs: []string{filepath.Join(root, "Visual Paradigm*.app")},
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.HomeDir != appDir || layout.BinDir != binDir || layout.JavaBin != javaBin {
			t.Errorf("unexpected layout: %+v", layout)
		}
	})

	t.Run("linux_search_glob", func(t *testing.T) {
		root := t.TempDir()
		vpHome := filepath.Join(root, "Visual_Paradigm_18.1")
		binDir := filepath.Join(vpHome, "Application", "bin")
		javaBin := filepath.Join(vpHome, "Application", "jre", "bin", "java")
		mustMkdirAll(t, binDir)
		mustTouchFile(t, javaBin)

		layout, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS:        "linux",
			Getenv:      envLookup(nil),
			SearchGlobs: []string{filepath.Join(root, "Visual_Paradigm*")},
		})
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if layout.HomeDir != vpHome || layout.BinDir != binDir || layout.JavaBin != javaBin {
			t.Errorf("unexpected layout: %+v", layout)
		}
	})
}

func TestResolveVPLayout_ClearErrors(t *testing.T) {
	t.Run("missing_installation_mentions_VP_HOME", func(t *testing.T) {
		root := t.TempDir()
		_, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS:        "linux",
			Getenv:      envLookup(nil),
			SearchGlobs: []string{filepath.Join(root, "Visual_Paradigm*")},
		})
		if err == nil {
			t.Fatal("expected error, got nil")
		}
		if !strings.Contains(err.Error(), "VP_HOME") {
			t.Errorf("error %q should mention VP_HOME", err.Error())
		}
	})

	t.Run("missing_bin_dir_mentions_VP_HOME", func(t *testing.T) {
		vpHome := t.TempDir()
		_, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS:   "linux",
			Getenv: envLookup(map[string]string{"VP_HOME": vpHome}),
		})
		if err == nil {
			t.Fatal("expected error, got nil")
		}
		if !strings.Contains(err.Error(), "VP_HOME") {
			t.Errorf("error %q should mention VP_HOME", err.Error())
		}
	})

	t.Run("missing_java_mentions_VP_JAVA_BIN", func(t *testing.T) {
		vpHome := t.TempDir()
		mustMkdirAll(t, filepath.Join(vpHome, "bin"))

		_, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS:   "linux",
			Getenv: envLookup(map[string]string{"VP_HOME": vpHome}),
		})
		if err == nil {
			t.Fatal("expected error, got nil")
		}
		if !strings.Contains(err.Error(), "VP_JAVA_BIN") {
			t.Errorf("error %q should mention VP_JAVA_BIN", err.Error())
		}
	})

	t.Run("invalid_VP_JAVA_BIN_mentions_VP_JAVA_BIN", func(t *testing.T) {
		vpHome := t.TempDir()
		mustMkdirAll(t, filepath.Join(vpHome, "bin"))

		_, err := e2e.ResolveVPLayout(e2e.VPLayoutOptions{
			GOOS: "linux",
			Getenv: envLookup(map[string]string{
				"VP_HOME":     vpHome,
				"VP_JAVA_BIN": filepath.Join(vpHome, "does-not-exist", "java"),
			}),
		})
		if err == nil {
			t.Fatal("expected error, got nil")
		}
		if !strings.Contains(err.Error(), "VP_JAVA_BIN") {
			t.Errorf("error %q should mention VP_JAVA_BIN", err.Error())
		}
	})
}
