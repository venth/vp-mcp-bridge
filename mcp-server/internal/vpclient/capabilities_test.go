package vpclient_test

import (
	"context"
	"net/http"
	"net/http/httptest"
	"reflect"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestCapabilitiesDecodeAcrossHealthAndProjectAndHelpers(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			_, _ = w.Write([]byte(`{
				"status": "ok",
				"projectLoaded": true,
				"projectName": "Sandbox",
				"projectFileName": "sandbox.vpp",
				"sandbox": true,
				"pluginVersion": "0.5.0",
				"vpVersion": "18.1",
				"capabilities": {
					"edition_tier": "enterprise",
					"diagram_types": ["ActivityDiagram", "BusinessProcessDiagram", "ClassDiagram", "RequirementDiagram"],
					"export_formats": ["bpmn_xml", "png", "svg"],
					"resolution_source": "product_info"
				}
			}`))
		case "/project":
			_, _ = w.Write([]byte(`{
				"project_name": "Sandbox",
				"has_project_file": true,
				"project_file_name": "sandbox.vpp",
				"dirty": false,
				"diagram_count": 2,
				"diagram_counts_by_type": {"ClassDiagram": 2},
				"model_element_count": 12,
				"vp_edition": "Visual Paradigm Enterprise",
				"capabilities": {
					"edition_tier": "enterprise",
					"diagram_types": ["ActivityDiagram", "BusinessProcessDiagram", "ClassDiagram", "RequirementDiagram"],
					"export_formats": ["bpmn_xml", "png", "svg"],
					"resolution_source": "product_info"
				}
			}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf("Health failed: %v", err)
	}
	if health.ProjectFileName != "sandbox.vpp" {
		t.Fatalf("health.ProjectFileName = %q, want %q", health.ProjectFileName, "sandbox.vpp")
	}
	if !health.Sandbox {
		t.Fatalf("health.Sandbox = false, want true")
	}
	if health.Capabilities == nil {
		t.Fatal("expected health.Capabilities to be populated")
	}

	proj, err := client.GetProjectInfo(ctx)
	if err != nil {
		t.Fatalf("GetProjectInfo failed: %v", err)
	}
	if proj.Capabilities == nil {
		t.Fatal("expected proj.Capabilities to be populated")
	}
	if !reflect.DeepEqual(health.Capabilities, proj.Capabilities) {
		t.Fatalf("health and project capabilities differ:\nhealth=%+v\nproject=%+v", health.Capabilities, proj.Capabilities)
	}

	caps := health.Capabilities
	if caps.EditionTier != "enterprise" || caps.ResolutionSource != "product_info" {
		t.Fatalf("unexpected capabilities metadata: %+v", caps)
	}
	if !caps.SupportsDiagramType("BusinessProcessDiagram") || !caps.SupportsDiagramType("  ClassDiagram  ") {
		t.Fatalf("expected diagram types to match: %+v", caps.DiagramTypes)
	}
	if caps.SupportsDiagramType("DTBDecisionTableEditorDiagram") || caps.SupportsDiagramType("") {
		t.Fatalf("unexpected diagram type support in %+v", caps.DiagramTypes)
	}
	if !caps.SupportsExportFormat("bpmn_xml") || !caps.SupportsExportFormat("svg") {
		t.Fatalf("expected export formats to match: %+v", caps.ExportFormats)
	}
	if caps.SupportsExportFormat("xmi") || caps.SupportsExportFormat(" ") {
		t.Fatalf("unexpected export format support in %+v", caps.ExportFormats)
	}

	var nilCaps *vpclient.Capabilities
	if nilCaps.SupportsDiagramType("ClassDiagram") || nilCaps.SupportsExportFormat("png") {
		t.Fatal("nil Capabilities must return false for helper predicates")
	}
}
