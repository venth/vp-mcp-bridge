package e2e_test

import (
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestCheckLiveSandbox(t *testing.T) {
	t.Run("allows project with sandbox=true", func(t *testing.T) {
		err := e2e.CheckLiveSandbox(&vpclient.HealthStatus{
			Status:          "ok",
			ProjectLoaded:   true,
			ProjectName:     "vp-mcp-sandbox",
			ProjectFileName: "sandbox.vpp",
			Sandbox:         true,
		}, false)
		if err != nil {
			t.Fatalf("expected sandbox=true to pass, got error: %v", err)
		}
	})

	t.Run("refuses non-sandbox project with actionable error message", func(t *testing.T) {
		err := e2e.CheckLiveSandbox(&vpclient.HealthStatus{
			Status:          "ok",
			ProjectLoaded:   true,
			ProjectName:     "ProductionArch",
			ProjectFileName: "prod-architecture.vpp",
			Sandbox:         false,
		}, false)
		if err == nil {
			t.Fatal("expected non-sandbox project to be refused")
		}
		msg := err.Error()
		for _, want := range []string{
			"prod-architecture.vpp",
			"vp-mcp-bridge:sandbox",
			"./scripts/init-sandbox-vpp.sh",
			".cache/sandbox.vpp",
			e2e.EnvLiveAllowAnyProject + "=1",
		} {
			if !strings.Contains(msg, want) {
				t.Errorf("guard error missing %q; got: %s", want, msg)
			}
		}
	})

	t.Run("allows non-sandbox project when explicitly overridden", func(t *testing.T) {
		err := e2e.CheckLiveSandbox(&vpclient.HealthStatus{
			Status:          "ok",
			ProjectLoaded:   true,
			ProjectName:     "ProductionArch",
			ProjectFileName: "prod.vpp",
			Sandbox:         false,
		}, true)
		if err != nil {
			t.Fatalf("expected override to allow non-sandbox project, got: %v", err)
		}
	})

	t.Run("refuses unloaded project even with override", func(t *testing.T) {
		err := e2e.CheckLiveSandbox(&vpclient.HealthStatus{
			Status:        "ok",
			ProjectLoaded: false,
		}, true)
		if err == nil {
			t.Fatal("expected unloaded project to be refused")
		}
	})
}

func TestCheckDiagramCapability(t *testing.T) {
	community := &vpclient.HealthStatus{
		Capabilities: &vpclient.Capabilities{
			EditionTier:  "community",
			DiagramTypes: []string{"ClassDiagram", "InteractionDiagram"},
		},
	}
	if reason, ok := e2e.CheckDiagramCapability(community, "ClassDiagram"); !ok || reason != "" {
		t.Fatalf("expected ClassDiagram supported, got ok=%v reason=%q", ok, reason)
	}
	if reason, ok := e2e.CheckDiagramCapability(community, "RequirementDiagram"); ok || !strings.Contains(reason, "RequirementDiagram") || !strings.Contains(reason, "community") {
		t.Fatalf("expected RequirementDiagram skipped on community, got ok=%v reason=%q", ok, reason)
	}
}

func TestResolveLiveBaseURL(t *testing.T) {
	env := map[string]string{
		"VP_MCP_URL":    "http://127.0.0.1:41234/",
		"VP_BRIDGE_URL": "http://127.0.0.1:29999/",
	}
	if got := e2e.ResolveLiveBaseURL(func(k string) string { return env[k] }); got != "http://127.0.0.1:41234" {
		t.Fatalf("expected VP_MCP_URL precedence, got %q", got)
	}
	delete(env, "VP_MCP_URL")
	if got := e2e.ResolveLiveBaseURL(func(k string) string { return env[k] }); got != "http://127.0.0.1:29999" {
		t.Fatalf("expected VP_BRIDGE_URL fallback, got %q", got)
	}
	delete(env, "VP_BRIDGE_URL")
	if got := e2e.ResolveLiveBaseURL(func(k string) string { return env[k] }); got != vpclient.DefaultBaseURL {
		t.Fatalf("expected default URL %q, got %q", vpclient.DefaultBaseURL, got)
	}
}
