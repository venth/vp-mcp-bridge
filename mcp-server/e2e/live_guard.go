package e2e

import (
	"errors"
	"fmt"
	"os"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	// EnvLiveAllowAnyProject overrides the sandbox metadata guard for live tests.
	EnvLiveAllowAnyProject = "VP_LIVE_ALLOW_ANY_PROJECT"
	// EnvLiveKeep skips destructive cleanup after live tests so diagrams remain
	// open in Visual Paradigm Desktop for human visual inspection.
	EnvLiveKeep = "VP_LIVE_KEEP"
	// EnvLiveBridgeURL optionally overrides the target bridge URL for live tests
	// (takes precedence over VP_BRIDGE_URL when set).
	EnvLiveBridgeURL = "VP_MCP_URL"
)

// ResolveLiveBaseURL returns VP_MCP_URL if set, otherwise VP_BRIDGE_URL or
// vpclient.DefaultBaseURL.
func ResolveLiveBaseURL(getenv func(string) string) string {
	if getenv == nil {
		getenv = os.Getenv
	}
	if raw := strings.TrimSpace(getenv(EnvLiveBridgeURL)); raw != "" {
		return strings.TrimRight(raw, "/")
	}
	if raw := strings.TrimSpace(getenv(vpclient.EnvBridgeURL)); raw != "" {
		return strings.TrimRight(raw, "/")
	}
	return vpclient.DefaultBaseURL
}

// IsTruthyEnv reports whether raw represents an enabled boolean env flag.
func IsTruthyEnv(raw string) bool {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "1", "true", "yes", "on":
		return true
	default:
		return false
	}
}

// CheckLiveSandbox enforces the fail-closed live sandbox safety guard against
// health returned by GET /health. It returns nil iff a project is loaded and
// either health.Sandbox is true or allowAnyProject is true.
func CheckLiveSandbox(health *vpclient.HealthStatus, allowAnyProject bool) error {
	if health == nil {
		return errors.New("GET /health returned nil status; refusing to run live write tests")
	}
	if !health.ProjectLoaded {
		return errors.New(
			"Visual Paradigm bridge has no open project; refusing to run live write tests. " +
				"Run `./scripts/init-sandbox-vpp.sh` and open `.cache/sandbox.vpp` in Visual Paradigm Desktop.",
		)
	}
	if health.Sandbox || allowAnyProject {
		return nil
	}

	projectLabel := strings.TrimSpace(health.ProjectFileName)
	if projectLabel == "" {
		if name := strings.TrimSpace(health.ProjectName); name != "" {
			projectLabel = fmt.Sprintf("%q (unsaved project)", name)
		} else {
			projectLabel = "(unsaved project)"
		}
	}

	return fmt.Errorf(
		"refusing to run live write tests against non-sandbox project %s "+
			"(GET /health reported sandbox=false; project description does not contain the `vp-mcp-bridge:sandbox` marker). "+
			"To protect real working models, run `./scripts/init-sandbox-vpp.sh` and open `.cache/sandbox.vpp` "+
			"in Visual Paradigm Desktop, or explicitly override with `%s=1`",
		projectLabel,
		EnvLiveAllowAnyProject,
	)
}

// CheckDiagramCapability returns a non-empty skip reason if health.Capabilities
// reports that diagramType is not supported by the active Visual Paradigm edition.
func CheckDiagramCapability(health *vpclient.HealthStatus, diagramType string) (skipReason string, supported bool) {
	if health == nil || health.Capabilities == nil {
		return "", true
	}
	if health.Capabilities.SupportsDiagramType(diagramType) {
		return "", true
	}
	return fmt.Sprintf(
		"skipping test: active Visual Paradigm edition (tier=%s) does not support %s (supported: %v)",
		health.Capabilities.EditionTier,
		diagramType,
		health.Capabilities.DiagramTypes,
	), false
}
