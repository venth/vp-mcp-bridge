package clientconfig_test

import (
	"bytes"
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/clientconfig"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestResolveConfigPath(t *testing.T) {
	tests := []struct {
		name         string
		client       string
		overridePath string
		env          clientconfig.PathEnv
		want         string
		wantErr      string
	}{
		// antigravity
		{
			name:   "antigravity darwin",
			client: "antigravity",
			env:    clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:   "/mock-macos/alice/.gemini/config/mcp_config.json",
		},
		{
			name:   "antigravity linux",
			client: "antigravity",
			env:    clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice"},
			want:   "/mock-linux/alice/.gemini/config/mcp_config.json",
		},
		{
			name:   "antigravity windows",
			client: "antigravity",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:   `C:\Users\alice\.gemini\config\mcp_config.json`,
		},
		// claude-desktop
		{
			name:   "claude-desktop darwin",
			client: "claude-desktop",
			env:    clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:   "/mock-macos/alice/Library/Application Support/Claude/claude_desktop_config.json",
		},
		{
			name:   "claude-desktop linux",
			client: "claude-desktop",
			env:    clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice"},
			want:   "/mock-linux/alice/.config/Claude/claude_desktop_config.json",
		},
		{
			name:   "claude-desktop windows",
			client: "claude-desktop",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`, AppData: `C:\Users\alice\AppData\Roaming`},
			want:   `C:\Users\alice\AppData\Roaming\Claude\claude_desktop_config.json`,
		},
		{
			name:    "claude-desktop windows missing APPDATA",
			client:  "claude-desktop",
			env:     clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			wantErr: "APPDATA",
		},
		{
			name:    "claude-desktop unsupported OS",
			client:  "claude-desktop",
			env:     clientconfig.PathEnv{GOOS: "freebsd", HomeDir: "/mock-linux/alice"},
			wantErr: "--config-path",
		},
		// claude-code
		{
			name:   "claude-code darwin default",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:   "/mock-macos/alice/.claude.json",
		},
		{
			name:   "claude-code linux default",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice"},
			want:   "/mock-linux/alice/.claude.json",
		},
		{
			name:   "claude-code windows default",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:   `C:\Users\alice\.claude.json`,
		},
		{
			name:   "claude-code CLAUDE_CONFIG_DIR override",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice", ClaudeConfigDir: "/opt/claude-cfg"},
			want:   "/opt/claude-cfg/.claude.json",
		},
		{
			name:   "claude-code CLAUDE_CONFIG_DIR with tilde",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice", ClaudeConfigDir: "~/.claude-work"},
			want:   "/mock-linux/alice/.claude-work/.claude.json",
		},
		{
			name:   "claude-code windows CLAUDE_CONFIG_DIR override",
			client: "claude-code",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`, ClaudeConfigDir: `D:\claude-cfg`},
			want:   `D:\claude-cfg\.claude.json`,
		},
		// cursor
		{
			name:   "cursor darwin",
			client: "cursor",
			env:    clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:   "/mock-macos/alice/.cursor/mcp.json",
		},
		{
			name:   "cursor linux",
			client: "cursor",
			env:    clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice"},
			want:   "/mock-linux/alice/.cursor/mcp.json",
		},
		{
			name:   "cursor windows",
			client: "cursor",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:   `C:\Users\alice\.cursor\mcp.json`,
		},
		// --config-path overrides
		{
			name:         "override absolute path",
			client:       "cursor",
			overridePath: "/tmp/custom/mcp.json",
			env:          clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:         "/tmp/custom/mcp.json",
		},
		{
			name:         "override tilde path unix",
			client:       "antigravity",
			overridePath: "~/custom/mcp_config.json",
			env:          clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			want:         "/mock-macos/alice/custom/mcp_config.json",
		},
		{
			name:         "override tilde backslash path windows",
			client:       "antigravity",
			overridePath: `~\custom\mcp_config.json`,
			env:          clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:         `C:\Users\alice\custom\mcp_config.json`,
		},
		{
			name:         "override windows UNC path preserved",
			client:       "cursor",
			overridePath: `\\server\share\dir\mcp.json`,
			env:          clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:         `\\server\share\dir\mcp.json`,
		},
		{
			name:         "override windows UNC path cleaned preserves prefix",
			client:       "cursor",
			overridePath: `\\server\share\dir\..\out\mcp.json`,
			env:          clientconfig.PathEnv{GOOS: "windows", HomeDir: `C:\Users\alice`},
			want:         `\\server\share\out\mcp.json`,
		},
		{
			name:   "windows UNC HomeDir preserves prefix",
			client: "cursor",
			env:    clientconfig.PathEnv{GOOS: "windows", HomeDir: `\\server\share\alice`},
			want:   `\\server\share\alice\.cursor\mcp.json`,
		},
		{
			name:         "override relative path resolved against WorkDir",
			client:       "cursor",
			overridePath: "configs/../out/mcp.json",
			env:          clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice", WorkDir: "/work/repo"},
			want:         "/work/repo/out/mcp.json",
		},
		{
			name:         "posix path joins with forward slash regardless of host OS",
			client:       "antigravity",
			overridePath: "sub/dir/../mcp_config.json",
			env:          clientconfig.PathEnv{GOOS: "linux", HomeDir: "/mock-linux/alice", WorkDir: "/work/repo"},
			want:         "/work/repo/sub/mcp_config.json",
		},
		{
			name:         "override tilde missing HomeDir",
			client:       "cursor",
			overridePath: "~/mcp.json",
			env:          clientconfig.PathEnv{GOOS: "linux"},
			wantErr:      "home directory",
		},
		// validation errors
		{
			name:    "empty client",
			client:  "",
			env:     clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			wantErr: "unsupported client",
		},
		{
			name:    "unknown client",
			client:  "vscode",
			env:     clientconfig.PathEnv{GOOS: "darwin", HomeDir: "/mock-macos/alice"},
			wantErr: "unsupported client",
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got, err := clientconfig.ResolveConfigPath(tc.client, tc.overridePath, tc.env)
			if tc.wantErr != "" {
				if err == nil {
					t.Fatalf("expected error containing %q, got nil (path=%q)", tc.wantErr, got)
				}
				if !strings.Contains(strings.ToLower(err.Error()), strings.ToLower(tc.wantErr)) {
					t.Fatalf("error %q does not contain %q", err.Error(), tc.wantErr)
				}
				return
			}
			if err != nil {
				t.Fatalf("unexpected error: %v", err)
			}
			if got != tc.want {
				t.Fatalf("got %q, want %q", got, tc.want)
			}
		})
	}
}

func TestResolveExecutablePathPreservesSymlink(t *testing.T) {
	tmp := t.TempDir()
	realBin := filepath.Join(tmp, "Cellar", "vp-mcp-bridge", "0.4.1", "bin", "vp-mcp-bridge")
	if err := os.MkdirAll(filepath.Dir(realBin), 0o755); err != nil {
		t.Fatalf("mkdir real bin dir: %v", err)
	}
	if err := os.WriteFile(realBin, []byte("#!/bin/sh\n"), 0o755); err != nil {
		t.Fatalf("write real bin: %v", err)
	}

	linkDir := filepath.Join(tmp, "bin")
	if err := os.MkdirAll(linkDir, 0o755); err != nil {
		t.Fatalf("mkdir link dir: %v", err)
	}
	linkPath := filepath.Join(linkDir, "vp-mcp-bridge")
	if err := os.Symlink(realBin, linkPath); err != nil {
		t.Fatalf("create symlink: %v", err)
	}

	got, err := clientconfig.ResolveExecutablePath(func() (string, error) {
		return linkPath, nil
	})
	if err != nil {
		t.Fatalf("ResolveExecutablePath failed: %v", err)
	}
	want := filepath.Clean(linkPath)
	if got != want {
		t.Fatalf("got %q, want symlink path %q (must not follow symlink to %q)", got, want, realBin)
	}

	if _, err := clientconfig.ResolveExecutablePath(func() (string, error) { return "   ", nil }); err == nil {
		t.Fatalf("expected error for blank executable path")
	}
}

func TestValidateBridgeURL(t *testing.T) {
	tests := []struct {
		name    string
		raw     string
		want    string
		wantErr bool
	}{
		{"default http", "http://127.0.0.1:19876", "http://127.0.0.1:19876", false},
		{"https with trailing slash", "https://localhost:29876/", "https://localhost:29876", false},
		{"trimmed whitespace", "  http://127.0.0.1:19876///  ", "http://127.0.0.1:19876", false},
		{"uppercase scheme", "HTTP://127.0.0.1:19876", "HTTP://127.0.0.1:19876", false},
		{"empty", "", "", true},
		{"whitespace only", "   ", "", true},
		{"ftp scheme", "ftp://127.0.0.1:19876", "", true},
		{"missing host", "http://", "", true},
		{"port without host", "http://:19876", "", true},
		{"no scheme", "127.0.0.1:19876", "", true},
		{"garbage", "://bad", "", true},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got, err := clientconfig.ValidateBridgeURL(tc.raw)
			if tc.wantErr {
				if err == nil {
					t.Fatalf("expected error for %q, got %q", tc.raw, got)
				}
				return
			}
			if err != nil {
				t.Fatalf("unexpected error for %q: %v", tc.raw, err)
			}
			if got != tc.want {
				t.Fatalf("got %q, want %q", got, tc.want)
			}
		})
	}
}

func TestBuildServerEntry(t *testing.T) {
	entry, err := clientconfig.BuildServerEntry("/opt/homebrew/bin/vp-mcp-bridge", vpclient.DefaultBaseURL, false)
	if err != nil {
		t.Fatalf("BuildServerEntry failed: %v", err)
	}
	if entry.Args != nil {
		t.Fatalf("expected nil Args when readOnly=false, got %v", entry.Args)
	}
	if entry.Env[vpclient.EnvBridgeURL] != vpclient.DefaultBaseURL {
		t.Fatalf("unexpected env: %+v", entry.Env)
	}

	roEntry, err := clientconfig.BuildServerEntry("/opt/homebrew/bin/vp-mcp-bridge", "http://127.0.0.1:29876/", true)
	if err != nil {
		t.Fatalf("BuildServerEntry readOnly failed: %v", err)
	}
	if len(roEntry.Args) != 1 || roEntry.Args[0] != "--read-only" {
		t.Fatalf("unexpected Args: %v", roEntry.Args)
	}
	if roEntry.Env[vpclient.EnvBridgeURL] != "http://127.0.0.1:29876" {
		t.Fatalf("expected trimmed URL, got %+v", roEntry.Env)
	}

	snippet, err := clientconfig.FormatSnippet(entry)
	if err != nil {
		t.Fatalf("FormatSnippet failed: %v", err)
	}
	if strings.Contains(string(snippet), `"args"`) {
		t.Fatalf("expected args to be omitted when readOnly=false:\n%s", snippet)
	}
	if !bytes.HasSuffix(snippet, []byte("\n")) {
		t.Fatalf("expected trailing newline in snippet")
	}
}

func TestMergeServerConfig(t *testing.T) {
	baseEntry, err := clientconfig.BuildServerEntry("/opt/homebrew/bin/vp-mcp-bridge", "http://127.0.0.1:19876", false)
	if err != nil {
		t.Fatalf("BuildServerEntry: %v", err)
	}
	roEntry, err := clientconfig.BuildServerEntry("/opt/homebrew/bin/vp-mcp-bridge", "http://127.0.0.1:29876", true)
	if err != nil {
		t.Fatalf("BuildServerEntry ro: %v", err)
	}

	t.Run("missing file creates config without args", func(t *testing.T) {
		res, err := clientconfig.MergeServerConfig(nil, false, baseEntry)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if res.Status != clientconfig.StatusCreate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusCreate)
		}
		if !bytes.HasSuffix(res.JSON, []byte("\n")) {
			t.Fatalf("missing trailing newline")
		}
		want := "{\n  \"mcpServers\": {\n    \"vp-mcp-bridge\": {\n      \"command\": \"/opt/homebrew/bin/vp-mcp-bridge\",\n      \"env\": {\n        \"VP_BRIDGE_URL\": \"http://127.0.0.1:19876\"\n      }\n    }\n  }\n}\n"
		if string(res.JSON) != want {
			t.Fatalf("got:\n%s\nwant:\n%s", res.JSON, want)
		}
	})

	t.Run("preserves unrelated top-level keys, HTML chars, and sibling servers", func(t *testing.T) {
		existing := `{
  "numStartups": 42,
  "projects": {
    "/repo": {
      "allowedTools": ["read", "write"],
      "note": "a&b < c > d"
    }
  },
  "mcpServers": {
    "other-server": {
      "command": "npx",
      "args": ["-y", "other@1.0.0"],
      "env": {
        "API_URL": "https://example.com/?a=1&b=2"
      }
    }
  }
}`
		res, err := clientconfig.MergeServerConfig([]byte(existing), true, baseEntry)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if res.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUpdate)
		}
		outStr := string(res.JSON)
		if strings.Contains(outStr, `\u0026`) || strings.Contains(outStr, `\u003c`) {
			t.Fatalf("expected unescaped HTML characters in JSON:\n%s", outStr)
		}
		if !strings.Contains(outStr, `"note": "a&b < c > d"`) {
			t.Fatalf("lost note field:\n%s", outStr)
		}
		if !strings.Contains(outStr, `"API_URL": "https://example.com/?a=1&b=2"`) {
			t.Fatalf("lost sibling server env:\n%s", outStr)
		}
		var parsed map[string]any
		if err := json.Unmarshal(res.JSON, &parsed); err != nil {
			t.Fatalf("invalid output JSON: %v", err)
		}
		if parsed["numStartups"].(float64) != 42 {
			t.Fatalf("numStartups altered: %+v", parsed["numStartups"])
		}
		servers := parsed["mcpServers"].(map[string]any)
		if _, ok := servers["other-server"]; !ok {
			t.Fatalf("missing sibling server other-server")
		}
		if _, ok := servers["vp-mcp-bridge"]; !ok {
			t.Fatalf("missing vp-mcp-bridge")
		}
	})

	t.Run("updates existing entry toggling read-only and bridge URL", func(t *testing.T) {
		existing := `{
  "mcpServers": {
    "vp-mcp-bridge": {
      "command": "/opt/homebrew/bin/vp-mcp-bridge",
      "env": {
        "VP_BRIDGE_URL": "http://127.0.0.1:19876"
      }
    }
  }
}
`
		res, err := clientconfig.MergeServerConfig([]byte(existing), true, roEntry)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if res.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUpdate)
		}
		if !strings.Contains(string(res.JSON), `"args": [`) || !strings.Contains(string(res.JSON), `"--read-only"`) {
			t.Fatalf("expected --read-only arg:\n%s", res.JSON)
		}
		if !strings.Contains(string(res.JSON), `"VP_BRIDGE_URL": "http://127.0.0.1:29876"`) {
			t.Fatalf("expected updated bridge URL:\n%s", res.JSON)
		}

		// Toggle back off
		res2, err := clientconfig.MergeServerConfig(res.JSON, true, baseEntry)
		if err != nil {
			t.Fatalf("unexpected error toggling off: %v", err)
		}
		if res2.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res2.Status, clientconfig.StatusUpdate)
		}
		if strings.Contains(string(res2.JSON), `"args"`) {
			t.Fatalf("expected args removed after toggling off:\n%s", res2.JSON)
		}
	})

	t.Run("idempotent unchanged byte-identical", func(t *testing.T) {
		first, err := clientconfig.MergeServerConfig(nil, false, baseEntry)
		if err != nil {
			t.Fatalf("first merge: %v", err)
		}
		second, err := clientconfig.MergeServerConfig(first.JSON, true, baseEntry)
		if err != nil {
			t.Fatalf("second merge: %v", err)
		}
		if second.Status != clientconfig.StatusUnchanged {
			t.Fatalf("status = %q, want %q", second.Status, clientconfig.StatusUnchanged)
		}
	})

	t.Run("idempotent unchanged semantically identical with different formatting", func(t *testing.T) {
		existing := `{"mcpServers":{"vp-mcp-bridge":{"env":{"VP_BRIDGE_URL":"http://127.0.0.1:19876"},"command":"/opt/homebrew/bin/vp-mcp-bridge"}}}`
		res, err := clientconfig.MergeServerConfig([]byte(existing), true, baseEntry)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if res.Status != clientconfig.StatusUnchanged {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUnchanged)
		}
	})

	t.Run("null mcpServers treated as empty object", func(t *testing.T) {
		existing := `{"keep": true, "mcpServers": null}`
		res, err := clientconfig.MergeServerConfig([]byte(existing), true, baseEntry)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if res.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUpdate)
		}
		var parsed map[string]any
		if err := json.Unmarshal(res.JSON, &parsed); err != nil {
			t.Fatalf("unmarshal: %v", err)
		}
		if parsed["keep"] != true {
			t.Fatalf("lost keep key")
		}
		servers := parsed["mcpServers"].(map[string]any)
		if _, ok := servers["vp-mcp-bridge"]; !ok {
			t.Fatalf("missing vp-mcp-bridge")
		}
	})

	errorCases := []struct {
		name     string
		existing string
	}{
		{"malformed JSON", `{not valid json`},
		{"trailing garbage", `{}{}`},
		{"empty file", ``},
		{"whitespace only", "   \n\t  "},
		{"null root", `null`},
		{"array root", `[]`},
		{"string root", `"hello"`},
		{"number root", `123`},
		{"array mcpServers", `{"mcpServers": []}`},
		{"string mcpServers", `{"mcpServers": "bad"}`},
		{"number mcpServers", `{"mcpServers": 42}`},
		{"bool mcpServers", `{"mcpServers": true}`},
	}

	for _, tc := range errorCases {
		t.Run("rejects "+tc.name, func(t *testing.T) {
			if _, err := clientconfig.MergeServerConfig([]byte(tc.existing), true, baseEntry); err == nil {
				t.Fatalf("expected error for %s (%q), got nil", tc.name, tc.existing)
			}
		})
	}
}

func TestApplyFilesystemIntegration(t *testing.T) {
	entry, err := clientconfig.BuildServerEntry("/opt/homebrew/bin/vp-mcp-bridge", vpclient.DefaultBaseURL, false)
	if err != nil {
		t.Fatalf("BuildServerEntry: %v", err)
	}

	t.Run("dry-run performs zero disk mutations", func(t *testing.T) {
		tmp := t.TempDir()
		cfgPath := filepath.Join(tmp, "nested", "dir", "mcp_config.json")

		res, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientAntigravity,
			ConfigPath: cfgPath,
			Entry:      entry,
			DryRun:     true,
		})
		if err != nil {
			t.Fatalf("Apply dry-run failed: %v", err)
		}
		if res.Status != clientconfig.StatusCreate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusCreate)
		}
		if _, err := os.Stat(filepath.Join(tmp, "nested")); !os.IsNotExist(err) {
			t.Fatalf("dry-run must not create directories or files")
		}
	})

	t.Run("creates nested dirs with 0755 and new file with 0600, idempotent skips rewrite", func(t *testing.T) {
		tmp := t.TempDir()
		nestedDir := filepath.Join(tmp, "a", "b")
		cfgPath := filepath.Join(nestedDir, "mcp_config.json")

		res, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientAntigravity,
			ConfigPath: cfgPath,
			Entry:      entry,
		})
		if err != nil {
			t.Fatalf("Apply create failed: %v", err)
		}
		if res.Status != clientconfig.StatusCreate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusCreate)
		}

		info, err := os.Stat(cfgPath)
		if err != nil {
			t.Fatalf("stat created file: %v", err)
		}
		if perm := info.Mode().Perm(); perm != 0o600 {
			t.Fatalf("new file mode = %o, want 0600", perm)
		}

		// Set an older mtime to confirm unchanged skips rewriting the file.
		oldTime := time.Date(2024, 1, 2, 3, 4, 5, 0, time.UTC)
		if err := os.Chtimes(cfgPath, oldTime, oldTime); err != nil {
			t.Fatalf("chtimes: %v", err)
		}

		res2, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientAntigravity,
			ConfigPath: cfgPath,
			Entry:      entry,
		})
		if err != nil {
			t.Fatalf("Apply unchanged failed: %v", err)
		}
		if res2.Status != clientconfig.StatusUnchanged {
			t.Fatalf("status = %q, want %q", res2.Status, clientconfig.StatusUnchanged)
		}
		info2, err := os.Stat(cfgPath)
		if err != nil {
			t.Fatalf("stat after unchanged: %v", err)
		}
		if !info2.ModTime().Equal(oldTime) {
			t.Fatalf("unchanged Apply rewrote file: mtime %v != %v", info2.ModTime(), oldTime)
		}

		// Ensure no leftover temp files.
		entries, err := os.ReadDir(nestedDir)
		if err != nil {
			t.Fatalf("readdir: %v", err)
		}
		if len(entries) != 1 || entries[0].Name() != "mcp_config.json" {
			t.Fatalf("unexpected files in dir: %+v", entries)
		}
	})

	t.Run("preserves existing file permissions on update", func(t *testing.T) {
		tmp := t.TempDir()
		cfgPath := filepath.Join(tmp, "mcp.json")
		initial := `{"other": true}`
		if err := os.WriteFile(cfgPath, []byte(initial), 0o640); err != nil {
			t.Fatalf("write initial: %v", err)
		}
		if err := os.Chmod(cfgPath, 0o640); err != nil {
			t.Fatalf("chmod initial: %v", err)
		}

		res, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientCursor,
			ConfigPath: cfgPath,
			Entry:      entry,
		})
		if err != nil {
			t.Fatalf("Apply update failed: %v", err)
		}
		if res.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUpdate)
		}
		info, err := os.Stat(cfgPath)
		if err != nil {
			t.Fatalf("stat updated: %v", err)
		}
		if perm := info.Mode().Perm(); perm != 0o640 {
			t.Fatalf("updated file mode = %o, want 0640", perm)
		}
	})

	t.Run("malformed existing file left untouched on error", func(t *testing.T) {
		tmp := t.TempDir()
		cfgPath := filepath.Join(tmp, "mcp.json")
		corrupt := `{broken`
		if err := os.WriteFile(cfgPath, []byte(corrupt), 0o644); err != nil {
			t.Fatalf("write corrupt: %v", err)
		}

		if _, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientCursor,
			ConfigPath: cfgPath,
			Entry:      entry,
		}); err == nil {
			t.Fatalf("expected error for malformed file")
		}
		got, err := os.ReadFile(cfgPath)
		if err != nil {
			t.Fatalf("read corrupt: %v", err)
		}
		if string(got) != corrupt {
			t.Fatalf("malformed file was modified: got %q, want %q", string(got), corrupt)
		}
	})

	t.Run("preserves symlink to existing config file", func(t *testing.T) {
		tmp := t.TempDir()
		targetDir := filepath.Join(tmp, "dotfiles")
		if err := os.MkdirAll(targetDir, 0o755); err != nil {
			t.Fatalf("mkdir targetDir: %v", err)
		}
		targetPath := filepath.Join(targetDir, "mcp.json")
		if err := os.WriteFile(targetPath, []byte(`{}`), 0o600); err != nil {
			t.Fatalf("write target: %v", err)
		}
		cfgPath := filepath.Join(tmp, "mcp.json")
		if err := os.Symlink(targetPath, cfgPath); err != nil {
			t.Fatalf("symlink: %v", err)
		}

		res, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientCursor,
			ConfigPath: cfgPath,
			Entry:      entry,
		})
		if err != nil {
			t.Fatalf("Apply symlink update failed: %v", err)
		}
		if res.Status != clientconfig.StatusUpdate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusUpdate)
		}

		linfo, err := os.Lstat(cfgPath)
		if err != nil {
			t.Fatalf("lstat cfgPath: %v", err)
		}
		if linfo.Mode()&os.ModeSymlink == 0 {
			t.Fatalf("expected %s to remain a symlink, got mode %v", cfgPath, linfo.Mode())
		}

		targetBytes, err := os.ReadFile(targetPath)
		if err != nil {
			t.Fatalf("read targetPath: %v", err)
		}
		if !strings.Contains(string(targetBytes), `"vp-mcp-bridge"`) {
			t.Fatalf("targetPath was not updated:\n%s", string(targetBytes))
		}
	})

	t.Run("preserves dangling symlink by writing to its resolved target", func(t *testing.T) {
		tmp := t.TempDir()
		linkDir := filepath.Join(tmp, "client")
		if err := os.MkdirAll(linkDir, 0o755); err != nil {
			t.Fatalf("mkdir linkDir: %v", err)
		}
		relTarget := filepath.Join("..", "dotfiles", "mcp.json")
		absTarget := filepath.Join(tmp, "dotfiles", "mcp.json")
		cfgPath := filepath.Join(linkDir, "mcp.json")
		if err := os.Symlink(relTarget, cfgPath); err != nil {
			t.Fatalf("symlink: %v", err)
		}

		res, err := clientconfig.Apply(clientconfig.ApplyOptions{
			Client:     clientconfig.ClientCursor,
			ConfigPath: cfgPath,
			Entry:      entry,
		})
		if err != nil {
			t.Fatalf("Apply dangling symlink failed: %v", err)
		}
		if res.Status != clientconfig.StatusCreate {
			t.Fatalf("status = %q, want %q", res.Status, clientconfig.StatusCreate)
		}

		linfo, err := os.Lstat(cfgPath)
		if err != nil {
			t.Fatalf("lstat cfgPath: %v", err)
		}
		if linfo.Mode()&os.ModeSymlink == 0 {
			t.Fatalf("expected %s to remain a symlink, got mode %v", cfgPath, linfo.Mode())
		}

		targetBytes, err := os.ReadFile(absTarget)
		if err != nil {
			t.Fatalf("read absTarget: %v", err)
		}
		if !strings.Contains(string(targetBytes), `"vp-mcp-bridge"`) {
			t.Fatalf("dangling symlink target was not created with config:\n%s", string(targetBytes))
		}
	})
}
