package main

import (
	"context"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestParseConfigReadOnly(t *testing.T) {
	tests := []struct {
		name    string
		args    []string
		env     map[string]string
		want    bool
		wantErr bool
	}{
		{
			name: "defaults to false when env unset and no flags",
			want: false,
		},
		{
			name: "env true enables read-only",
			env:  map[string]string{envReadOnly: "true"},
			want: true,
		},
		{
			name: "env TRUE case-insensitive enables read-only",
			env:  map[string]string{envReadOnly: "  TRUE  "},
			want: true,
		},
		{
			name: "env 1 enables read-only",
			env:  map[string]string{envReadOnly: "1"},
			want: true,
		},
		{
			name: "env false keeps read-only disabled",
			env:  map[string]string{envReadOnly: "false"},
			want: false,
		},
		{
			name: "env 0 keeps read-only disabled",
			env:  map[string]string{envReadOnly: "0"},
			want: false,
		},
		{
			name: "flag --read-only enables read-only",
			args: []string{"--read-only"},
			want: true,
		},
		{
			name: "flag --read-only=true enables read-only",
			args: []string{"--read-only=true"},
			want: true,
		},
		{
			name: "flag --read-only=false overrides env true",
			args: []string{"--read-only=false"},
			env:  map[string]string{envReadOnly: "true"},
			want: false,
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
			if cfg.ReadOnly != tc.want {
				t.Fatalf("got ReadOnly=%v, want %v", cfg.ReadOnly, tc.want)
			}
		})
	}
}

func TestServerVersion(t *testing.T) {
	if version != "0.3.0" {
		t.Fatalf("got version %q, want %q", version, "0.3.0")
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
	if initRes.ServerInfo.Version != "0.3.0" {
		t.Fatalf("InitializeResult.ServerInfo.Version = %q, want %q", initRes.ServerInfo.Version, "0.3.0")
	}
}
