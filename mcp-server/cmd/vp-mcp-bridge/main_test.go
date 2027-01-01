package main

import (
	"bytes"
	"context"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/cli"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestParseConfigReadOnly(t *testing.T) {
	tests := []struct {
		name        string
		args        []string
		env         map[string]string
		wantRO      bool
		wantVersion bool
		wantHelp    bool
		wantErr     bool
	}{
		{
			name:   "defaults to false when env unset and no flags",
			wantRO: false,
		},
		{
			name:   "env true enables read-only",
			env:    map[string]string{envReadOnly: "true"},
			wantRO: true,
		},
		{
			name:   "env TRUE case-insensitive enables read-only",
			env:    map[string]string{envReadOnly: "  TRUE  "},
			wantRO: true,
		},
		{
			name:   "env 1 enables read-only",
			env:    map[string]string{envReadOnly: "1"},
			wantRO: true,
		},
		{
			name:   "env false keeps read-only disabled",
			env:    map[string]string{envReadOnly: "false"},
			wantRO: false,
		},
		{
			name:   "env 0 keeps read-only disabled",
			env:    map[string]string{envReadOnly: "0"},
			wantRO: false,
		},
		{
			name:   "flag --read-only enables read-only",
			args:   []string{"--read-only"},
			wantRO: true,
		},
		{
			name:   "flag --read-only=true enables read-only",
			args:   []string{"--read-only=true"},
			wantRO: true,
		},
		{
			name:   "flag --read-only=false overrides env true",
			args:   []string{"--read-only=false"},
			env:    map[string]string{envReadOnly: "true"},
			wantRO: false,
		},
		{
			name:        "flag --version sets ShowVersion",
			args:        []string{"--version"},
			wantVersion: true,
		},
		{
			name:        "flag -v sets ShowVersion",
			args:        []string{"-v"},
			wantVersion: true,
		},
		{
			name:     "flag --help sets ShowHelp",
			args:     []string{"--help"},
			wantHelp: true,
		},
		{
			name:    "unknown flag returns error",
			args:    []string{"--unknown-flag"},
			wantErr: true,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			getenv := func(k string) string {
				return tc.env[k]
			}
			cfg, err := parseConfig(tc.args, getenv)
			if tc.wantErr {
				if err == nil {
					t.Fatalf("expected error, got nil")
				}
				return
			}
			if err != nil {
				t.Fatalf("parseConfig failed: %v", err)
			}
			if cfg.ReadOnly != tc.wantRO {
				t.Fatalf("got ReadOnly=%v, want %v", cfg.ReadOnly, tc.wantRO)
			}
			if cfg.ShowVersion != tc.wantVersion {
				t.Fatalf("got ShowVersion=%v, want %v", cfg.ShowVersion, tc.wantVersion)
			}
			if cfg.ShowHelp != tc.wantHelp {
				t.Fatalf("got ShowHelp=%v, want %v", cfg.ShowHelp, tc.wantHelp)
			}
		})
	}
}

func TestDispatchSubcommand(t *testing.T) {
	t.Run("no args stays in stdio server mode", func(t *testing.T) {
		handled, code := dispatchSubcommand(nil, cli.DefaultEnv())
		if handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want false, 0", handled, code)
		}
	})

	t.Run("flag args stay in stdio server mode", func(t *testing.T) {
		handled, code := dispatchSubcommand([]string{"--read-only"}, cli.DefaultEnv())
		if handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want false, 0", handled, code)
		}
	})

	t.Run("version subcommand prints version and exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"version"}, env)
		if !handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want true, 0", handled, code)
		}
		if got := strings.TrimSpace(stdout.String()); got != "vp-mcp-bridge "+version {
			t.Fatalf("stdout = %q, want %q", got, "vp-mcp-bridge "+version)
		}
		if stderr.Len() != 0 {
			t.Fatalf("expected empty stderr, got %q", stderr.String())
		}
	})

	t.Run("configure-client help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"configure-client", "--help"}, env)
		if !handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want true, 0", handled, code)
		}
		if !strings.Contains(stdout.String(), "configure-client") {
			t.Fatalf("expected usage in stdout, got %q", stdout.String())
		}
	})

	t.Run("configure-client missing --client exits 2", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"configure-client"}, env)
		if !handled || code != 2 {
			t.Fatalf("got handled=%v code=%d, want true, 2", handled, code)
		}
		if !strings.Contains(stderr.String(), "--client is required") {
			t.Fatalf("unexpected stderr: %q", stderr.String())
		}
	})

	t.Run("snapshot help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"snapshot", "--help"}, env)
		if !handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want true, 0", handled, code)
		}
		if !strings.Contains(stdout.String(), "vp-mcp-bridge snapshot") {
			t.Fatalf("expected snapshot usage in stdout, got %q", stdout.String())
		}
	})

	t.Run("diff help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"diff", "--help"}, env)
		if !handled || code != 0 {
			t.Fatalf("got handled=%v code=%d, want true, 0", handled, code)
		}
		if !strings.Contains(stdout.String(), "vp-mcp-bridge diff") {
			t.Fatalf("expected diff usage in stdout, got %q", stdout.String())
		}
	})

	t.Run("unknown subcommand exits 2", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		env := &cli.Env{Stdout: &stdout, Stderr: &stderr}
		handled, code := dispatchSubcommand([]string{"bogus"}, env)
		if !handled || code != 2 {
			t.Fatalf("got handled=%v code=%d, want true, 2", handled, code)
		}
		if !strings.Contains(stderr.String(), `unknown subcommand "bogus"`) {
			t.Fatalf("unexpected stderr: %q", stderr.String())
		}
	})
}

func TestServerVersion(t *testing.T) {
	if version != "0.5.0" {
		t.Fatalf("got version %q, want %q", version, "0.5.0")
	}

	client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	srv := mcpserver.New(client, version)
	serverTransport, clientTransport := mcp.NewInMemoryTransports()

	ctx := context.Background()
	serverSession, err := srv.Connect(ctx, serverTransport, nil)
	if err != nil {
		t.Fatalf("server Connect failed: %v", err)
	}
	defer serverSession.Close()

	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "test-client", Version: "1.0.0"}, nil)
	clientSession, err := mcpClient.Connect(ctx, clientTransport, nil)
	if err != nil {
		t.Fatalf("client Connect failed: %v", err)
	}
	defer clientSession.Close()

	initRes := clientSession.InitializeResult()
	if initRes == nil || initRes.ServerInfo == nil {
		t.Fatalf("InitializeResult or ServerInfo is nil")
	}
	if initRes.ServerInfo.Version != "0.5.0" {
		t.Fatalf("InitializeResult.ServerInfo.Version = %q, want %q", initRes.ServerInfo.Version, "0.5.0")
	}
}
