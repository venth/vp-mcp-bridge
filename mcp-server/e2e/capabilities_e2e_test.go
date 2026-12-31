//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"os/exec"
	"reflect"
	"sort"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func fetchBridgeHealthE2E(t *testing.T, ctx context.Context) *vpclient.HealthStatus {
	t.Helper()
	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("vpclient.NewClient(%q): %v", testEnv.baseURL, err)
	}
	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf("GET /health failed: %v", err)
	}
	return health
}

func requireDiagramTypeSupportedE2E(t *testing.T, ctx context.Context, diagramType string) {
	t.Helper()
	health := fetchBridgeHealthE2E(t, ctx)
	if health.Capabilities != nil && !health.Capabilities.SupportsDiagramType(diagramType) {
		t.Skipf(
			"skipping E2E test: active VP edition (tier=%s) does not support %s (supported: %v)",
			health.Capabilities.EditionTier,
			diagramType,
			health.Capabilities.DiagramTypes,
		)
	}
}

func bridgeSupportsDiagramTypeE2E(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramType string) bool {
	t.Helper()
	health := fetchBridgeHealthE2E(t, ctx)
	if health.Capabilities != nil {
		return health.Capabilities.SupportsDiagramType(diagramType)
	}
	for _, d := range callListDiagramsE2E(t, ctx, session) {
		if d.Type == diagramType {
			return true
		}
	}
	return false
}

func isEditionUnsupportedErrorE2E(errText string) bool {
	return strings.Contains(errText, "is not supported") ||
		strings.Contains(errText, "UnsupportedOperationException") ||
		(strings.Contains(errText, "HTTP 422") && strings.Contains(errText, "unprocessable_entity"))
}

func TestRuntimeCapabilitiesAndDoctorE2E(t *testing.T) {
	requireBridgeOnline(t)

	ctx, cancel := context.WithTimeout(context.Background(), 2*mcpCallTimeout)
	defer cancel()

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("vpclient.NewClient: %v", err)
	}

	// 1. Verify GET /health returns basename-only projectFileName and structured capabilities.
	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf("GET /health failed: %v", err)
	}
	if health.Status != "ok" || !health.ProjectLoaded {
		t.Fatalf("expected loaded healthy bridge, got %+v", health)
	}
	if strings.TrimSpace(health.ProjectFileName) == "" {
		t.Fatalf("expected non-empty projectFileName on GET /health, got %+v", health)
	}
	if strings.ContainsAny(health.ProjectFileName, `/\`) {
		t.Fatalf("projectFileName must be basename-only (no path separators), got %q", health.ProjectFileName)
	}
	if !strings.HasSuffix(strings.ToLower(health.ProjectFileName), ".vpp") {
		t.Fatalf("expected .vpp basename in projectFileName, got %q", health.ProjectFileName)
	}
	// Verify raw /health JSON explicitly reports "sandbox": false on sample.vpp.
	if testEnv.mode == "headless" && strings.EqualFold(health.ProjectFileName, "sample.vpp") {
		if health.Sandbox {
			t.Fatalf("expected vpclient HealthStatus.Sandbox=false on sample.vpp, got true")
		}
		rawResp, err := http.Get(testEnv.baseURL + "/health")
		if err != nil {
			t.Fatalf("raw GET /health failed: %v", err)
		}
		defer rawResp.Body.Close()
		var rawHealth map[string]any
		if err := json.NewDecoder(rawResp.Body).Decode(&rawHealth); err != nil {
			t.Fatalf("decode raw /health: %v", err)
		}
		sandboxVal, exists := rawHealth["sandbox"]
		if !exists {
			t.Fatalf("expected explicit 'sandbox' boolean field on GET /health, got keys: %+v", rawHealth)
		}
		if b, ok := sandboxVal.(bool); !ok || b {
			t.Fatalf("expected GET /health sandbox=false on sample.vpp, got %#v", sandboxVal)
		}
	}

	caps := health.Capabilities
	if caps == nil {
		t.Fatal("expected capabilities object on GET /health")
	}
	switch caps.EditionTier {
	case "community", "modeler", "standard", "professional", "enterprise", "unknown":
	default:
		t.Fatalf("unexpected edition_tier %q", caps.EditionTier)
	}
	if caps.ResolutionSource != "product_info" {
		t.Fatalf("resolution_source = %q, want %q", caps.ResolutionSource, "product_info")
	}
	if !sort.StringsAreSorted(caps.DiagramTypes) {
		t.Fatalf("diagram_types must be deterministically sorted, got %v", caps.DiagramTypes)
	}
	if !sort.StringsAreSorted(caps.ExportFormats) {
		t.Fatalf("export_formats must be deterministically sorted, got %v", caps.ExportFormats)
	}
	for _, coreUml := range []string{
		"ActivityDiagram",
		"ClassDiagram",
		"ComponentDiagram",
		"DeploymentDiagram",
		"InteractionDiagram",
		"StateDiagram",
		"UseCaseDiagram",
	} {
		if !caps.SupportsDiagramType(coreUml) {
			t.Errorf("capabilities missing core UML diagram type %q: %v", coreUml, caps.DiagramTypes)
		}
	}
	if caps.SupportsDiagramType("DTBDecisionTableEditorDiagram") {
		t.Errorf("capabilities must not advertise unimplemented DTBDecisionTableEditorDiagram yet: %v", caps.DiagramTypes)
	}
	if !caps.SupportsExportFormat("png") || !caps.SupportsExportFormat("svg") {
		t.Errorf("capabilities missing png/svg export formats: %v", caps.ExportFormats)
	}
	if caps.SupportsExportFormat("xmi") {
		t.Errorf("capabilities must omit headless-incompatible xmi format: %v", caps.ExportFormats)
	}

	// 2. Verify GET /project, vp_get_project_info, and vp://project expose identical capabilities.
	httpProj, err := client.GetProjectInfo(ctx)
	if err != nil {
		t.Fatalf("GET /project failed: %v", err)
	}
	if !reflect.DeepEqual(httpProj.Capabilities, caps) {
		t.Fatalf("GET /project capabilities differ from GET /health:\nproject=%+v\nhealth=%+v", httpProj.Capabilities, caps)
	}
	if httpProj.ProjectFileName != health.ProjectFileName {
		t.Fatalf("projectFileName mismatch: /health=%q vs /project=%q", health.ProjectFileName, httpProj.ProjectFileName)
	}

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	toolRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_project_info",
		Arguments: map[string]any{},
	})
	if err != nil || toolRes.IsError {
		t.Fatalf("vp_get_project_info failed: err=%v res=%+v", err, toolRes)
	}
	var toolProj vpclient.ProjectInfo
	if err := json.Unmarshal([]byte(extractToolText(t, toolRes)), &toolProj); err != nil {
		t.Fatalf("unmarshal vp_get_project_info: %v", err)
	}
	if !reflect.DeepEqual(toolProj.Capabilities, caps) {
		t.Fatalf("vp_get_project_info capabilities differ from /health:\ntool=%+v\nhealth=%+v", toolProj.Capabilities, caps)
	}

	resOut, err := session.ReadResource(ctx, &mcp.ReadResourceParams{URI: "vp://project"})
	if err != nil || len(resOut.Contents) == 0 {
		t.Fatalf("ReadResource(vp://project) failed: err=%v res=%+v", err, resOut)
	}
	var resourceProj vpclient.ProjectInfo
	if err := json.Unmarshal([]byte(resOut.Contents[0].Text), &resourceProj); err != nil {
		t.Fatalf("unmarshal vp://project: %v", err)
	}
	if !reflect.DeepEqual(resourceProj.Capabilities, caps) {
		t.Fatalf("vp://project capabilities differ from /health:\nresource=%+v\nhealth=%+v", resourceProj.Capabilities, caps)
	}

	// 3. Verify querying /health and /project does not mutate IProject.isModified().
	if httpProj.Dirty && testEnv.mode == "headless" {
		if _, err := client.SaveProject(ctx); err != nil {
			t.Fatalf("SaveProject to establish clean baseline failed: %v", err)
		}
		httpProj, err = client.GetProjectInfo(ctx)
		if err != nil {
			t.Fatalf("GetProjectInfo after save failed: %v", err)
		}
	}
	if !httpProj.Dirty {
		if _, err := client.Health(ctx); err != nil {
			t.Fatalf("repeat GET /health failed: %v", err)
		}
		afterProj, err := client.GetProjectInfo(ctx)
		if err != nil {
			t.Fatalf("repeat GET /project failed: %v", err)
		}
		if afterProj.Dirty {
			t.Fatalf("querying /health and /project mutated project dirty state (isModified=true)")
		}
	}

	// 4. Verify `vp-mcp-bridge doctor` displays capability diagnostics against the live headless bridge.
	cmd := exec.CommandContext(ctx, testEnv.binPath, "doctor", "--bridge-url", testEnv.baseURL)
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr
	_ = cmd.Run() // Exit code may be 1 if host plugins dir differs; stdout still reports live bridge capabilities.

	doctorOut := stdout.String()
	wantCapLine := "[OK]   Capabilities: edition_tier=" + caps.EditionTier +
		", diagram_types=[" + strings.Join(caps.DiagramTypes, ", ") +
		"], export_formats=[" + strings.Join(caps.ExportFormats, ", ") + "]"
	if !strings.Contains(doctorOut, wantCapLine) {
		t.Fatalf("vp-mcp-bridge doctor output missing %q\nstdout:\n%s\nstderr:\n%s", wantCapLine, doctorOut, stderr.String())
	}
}
