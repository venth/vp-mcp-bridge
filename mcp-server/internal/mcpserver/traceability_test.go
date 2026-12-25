package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestTraceabilityToolsSchemasAndReadOnlyFiltering(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodGet && r.URL.Path == "/elements/uc-1/traceability":
			_, _ = w.Write([]byte(`{"root_element_id":"uc-1","direction":"both","max_depth":2,"truncated":false,"nodes":[{"id":"uc-1","name":"Checkout","model_type":"UseCase","package_path":"Domain","depth":0},{"id":"task-1","name":"Charge","model_type":"BPTask","package_path":"Process","depth":1}],"links":[{"kind":"transit","source_id":"uc-1","target_id":"task-1"}]}`))
		case r.Method == http.MethodPost && r.URL.Path == "/traceability-links":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"created":true,"already_exists":false,"kind":"trace","source_id":"uc-1","target_id":"cls-1","relationship_id":"dep-1"}`))
		case r.Method == http.MethodDelete && r.URL.Path == "/traceability-links":
			_, _ = w.Write([]byte(`{"deleted":true,"kind":"trace","source_id":"uc-1","target_id":"cls-1","relationship_id":"dep-1"}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	// 1. Default mode: all 3 tools have typed output schemas and work end-to-end.
	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	listRes, err := session.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	toolsByName := make(map[string]*mcp.Tool, len(listRes.Tools))
	for _, tool := range listRes.Tools {
		toolsByName[tool.Name] = tool
	}
	for _, name := range []string{"vp_get_traceability", "vp_create_traceability_link", "vp_delete_traceability_link"} {
		tool, ok := toolsByName[name]
		if !ok {
			t.Fatalf("expected tool %q to be registered", name)
		}
		if tool.OutputSchema == nil {
			t.Errorf("expected tool %q to expose typed OutputSchema", name)
		}
	}

	getRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_traceability",
		Arguments: map[string]any{
			"element_id": "uc-1",
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"transit", "trace"},
			"max_nodes":  200,
		},
	})
	if err != nil || getRes.IsError {
		t.Fatalf("vp_get_traceability failed: err=%v res=%v", err, getRes)
	}
	var graph vpclient.TraceabilityGraph
	if err := json.Unmarshal([]byte(extractText(t, getRes)), &graph); err != nil {
		t.Fatalf("unmarshal traceability graph: %v", err)
	}
	if graph.RootElementID != "uc-1" || len(graph.Nodes) != 2 || len(graph.Links) != 1 {
		t.Fatalf("unexpected graph: %+v", graph)
	}

	createRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_traceability_link",
		Arguments: map[string]any{
			"source_id": "uc-1",
			"target_id": "cls-1",
			"kind":      "trace",
			"name":      "realizes",
		},
	})
	if err != nil || createRes.IsError {
		t.Fatalf("vp_create_traceability_link failed: err=%v res=%v", err, createRes)
	}
	var created vpclient.CreateTraceabilityLinkResult
	if err := json.Unmarshal([]byte(extractText(t, createRes)), &created); err != nil {
		t.Fatalf("unmarshal create result: %v", err)
	}
	if !created.Created || created.AlreadyExists || created.RelationshipID != "dep-1" {
		t.Fatalf("unexpected create result: %+v", created)
	}

	delRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_traceability_link",
		Arguments: map[string]any{
			"source_id":       "uc-1",
			"target_id":       "cls-1",
			"kind":            "trace",
			"relationship_id": "dep-1",
		},
	})
	if err != nil || delRes.IsError {
		t.Fatalf("vp_delete_traceability_link failed: err=%v res=%v", err, delRes)
	}
	var deleted vpclient.DeleteTraceabilityLinkResult
	if err := json.Unmarshal([]byte(extractText(t, delRes)), &deleted); err != nil {
		t.Fatalf("unmarshal delete result: %v", err)
	}
	if !deleted.Deleted || deleted.RelationshipID != "dep-1" {
		t.Fatalf("unexpected delete result: %+v", deleted)
	}

	// 2. Read-only mode: vp_get_traceability present (13 total), create/delete excluded.
	roSession, roCleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer roCleanup()

	roList, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools(--read-only) failed: %v", err)
	}
	if len(roList.Tools) != 13 {
		t.Errorf("got %d read-only tools, want 13", len(roList.Tools))
	}
	roSeen := make(map[string]bool, len(roList.Tools))
	for _, tool := range roList.Tools {
		roSeen[tool.Name] = true
	}
	if !roSeen["vp_get_traceability"] {
		t.Errorf("vp_get_traceability must be registered in read-only mode")
	}
	if roSeen["vp_create_traceability_link"] || roSeen["vp_delete_traceability_link"] {
		t.Errorf("traceability write tools must NOT be registered in read-only mode")
	}
}
