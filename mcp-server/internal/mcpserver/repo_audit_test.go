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

func TestRepoAuditToolsAndReadOnlyFiltering(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodGet && r.URL.Path == "/project":
			_, _ = w.Write([]byte(`{"project_name":"Demo","has_project_file":true,"project_file_name":"demo.vpp","dirty":true,"diagram_count":2,"diagram_counts_by_type":{"ClassDiagram":2},"model_element_count":10}`))
		case r.Method == http.MethodGet && r.URL.Path == "/packages":
			_, _ = w.Write([]byte(`{"max_depth":5,"truncated":false,"packages":[{"id":"p-1","name":"Core","model_type":"Package","child_element_count":2,"diagram_view_count":0,"truncated_children":false,"children":[]}]}`))
		case r.Method == http.MethodGet && r.URL.Path == "/model-tree":
			_, _ = w.Write([]byte(`{"max_depth":3,"max_nodes":500,"returned_nodes":1,"truncated":false,"nodes":[{"id":"c-1","name":"Orphan","model_type":"Class","diagram_view_count":0,"child_count":0,"truncated_children":false,"matches_filter":true,"children":[]}]}`))
		case r.Method == http.MethodGet && r.URL.Path == "/orphans":
			_, _ = w.Write([]byte(`{"scanned_count":4,"orphan_count":1,"orphans":[{"id":"c-1","name":"Orphan","model_type":"Class","package_path":"Core"}],"duplicate_groups":[]}`))
		case r.Method == http.MethodPost && r.URL.Path == "/project/save":
			_, _ = w.Write([]byte(`{"saved":true,"was_dirty":true,"dirty":false,"project_name":"Demo"}`))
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

	// 1. Default mode: all 5 tools work (4 read + 1 write).
	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	infoRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_get_project_info"})
	if err != nil || infoRes.IsError {
		t.Fatalf("vp_get_project_info failed: err=%v res=%v", err, infoRes)
	}
	var info vpclient.ProjectInfo
	if err := json.Unmarshal([]byte(extractText(t, infoRes)), &info); err != nil {
		t.Fatalf("unmarshal project info: %v", err)
	}
	if info.ProjectName != "Demo" || info.ProjectFileName != "demo.vpp" || !info.Dirty {
		t.Fatalf("unexpected project info: %+v", info)
	}

	pkgsRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_list_packages",
		Arguments: map[string]any{"max_depth": 5},
	})
	if err != nil || pkgsRes.IsError {
		t.Fatalf("vp_list_packages failed: err=%v res=%v", err, pkgsRes)
	}

	treeRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_model_tree",
		Arguments: map[string]any{"off_diagram_only": true, "types": []string{"Class"}},
	})
	if err != nil || treeRes.IsError {
		t.Fatalf("vp_get_model_tree failed: err=%v res=%v", err, treeRes)
	}

	orphanRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_find_orphan_elements",
		Arguments: map[string]any{"include_duplicates": true, "duplicate_scope": "same_package"},
	})
	if err != nil || orphanRes.IsError {
		t.Fatalf("vp_find_orphan_elements failed: err=%v res=%v", err, orphanRes)
	}

	saveRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_save_project"})
	if err != nil || saveRes.IsError {
		t.Fatalf("vp_save_project failed: err=%v res=%v", err, saveRes)
	}
	var saved vpclient.ProjectSaveResult
	if err := json.Unmarshal([]byte(extractText(t, saveRes)), &saved); err != nil {
		t.Fatalf("unmarshal save result: %v", err)
	}
	if !saved.Saved || !saved.WasDirty || saved.Dirty {
		t.Fatalf("unexpected save result: %+v", saved)
	}

	// 2. Read-only mode: 4 read tools present, vp_save_project excluded.
	roSession, roCleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer roCleanup()

	listRes, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	seen := map[string]bool{}
	for _, tool := range listRes.Tools {
		seen[tool.Name] = true
	}
	for _, readTool := range []string{"vp_get_project_info", "vp_list_packages", "vp_get_model_tree", "vp_find_orphan_elements"} {
		if !seen[readTool] {
			t.Errorf("expected read-only tool %q to be registered in read-only mode", readTool)
		}
	}
	if seen["vp_save_project"] {
		t.Errorf("vp_save_project must NOT be registered in read-only mode")
	}
}
