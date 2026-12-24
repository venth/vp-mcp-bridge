package main

import "testing"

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
	if version != "0.2.0" {
		t.Fatalf("got version %q, want %q", version, "0.2.0")
	}
}
