package vpclient_test

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestClientRepoAuditAndProjectState(t *testing.T) {
	var lastMethod, lastPath, lastQuery string
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		lastMethod = r.Method
		lastPath = r.URL.Path
		lastQuery = r.URL.RawQuery
		w.Header().Set("Content-Type", "application/json")

		switch {
		case r.Method == http.MethodGet && r.URL.Path == "/project":
			_, _ = w.Write([]byte(`{
				"project_name": "Sample",
				"has_project_file": true,
				"project_file_name": "sample.vpp",
				"dirty": true,
				"diagram_count": 3,
				"diagram_counts_by_type": {"ClassDiagram": 2, "BusinessProcessDiagram": 1},
				"model_element_count": 42,
				"vp_edition": "Visual Paradigm"
			}`))
		case r.Method == http.MethodGet && r.URL.Path == "/packages":
			_, _ = w.Write([]byte(`{
				"root_element_id": "p-root",
				"max_depth": 4,
				"truncated": false,
				"packages": [{
					"id": "p-1",
					"name": "Core",
					"model_type": "Package",
					"parent_id": "p-root",
					"child_element_count": 3,
					"diagram_view_count": 0,
					"truncated_children": false,
					"children": []
				}]
			}`))
		case r.Method == http.MethodGet && r.URL.Path == "/model-tree":
			_, _ = w.Write([]byte(`{
				"max_depth": 3,
				"max_nodes": 100,
				"returned_nodes": 1,
				"truncated": false,
				"nodes": [{
					"id": "c-1",
					"name": "Order",
					"model_type": "Class",
					"diagram_view_count": 0,
					"child_count": 0,
					"truncated_children": false,
					"matches_filter": true,
					"children": []
				}]
			}`))
		case r.Method == http.MethodGet && r.URL.Path == "/orphans":
			_, _ = w.Write([]byte(`{
				"scanned_count": 5,
				"orphan_count": 1,
				"orphans": [{
					"id": "c-1",
					"name": "OrphanClass",
					"model_type": "Class",
					"parent_id": "p-1",
					"parent_name": "Core",
					"package_path": "Core"
				}],
				"duplicate_groups": [{
					"name": "Order",
					"model_type": "Class",
					"scope_key": "Core",
					"elements": [
						{"id": "c-1", "name": "Order", "model_type": "Class", "package_path": "Core", "diagram_view_count": 0},
						{"id": "c-2", "name": "Order", "model_type": "Class", "package_path": "Core", "diagram_view_count": 1}
					]
				}]
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/project/save":
			_, _ = w.Write([]byte(`{
				"saved": true,
				"was_dirty": true,
				"dirty": false,
				"project_name": "Sample"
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

	info, err := client.GetProjectInfo(ctx)
	if err != nil {
		t.Fatalf("GetProjectInfo failed: %v", err)
	}
	if lastMethod != http.MethodGet || lastPath != "/project" {
		t.Fatalf("unexpected request: %s %s", lastMethod, lastPath)
	}
	if info.ProjectName != "Sample" || !info.HasProjectFile || info.ProjectFileName != "sample.vpp" || info.DiagramCount != 3 || info.ModelElementCount != 42 {
		t.Fatalf("unexpected project info: %+v", info)
	}

	pkgs, err := client.ListPackages(ctx, vpclient.ListPackagesOptions{RootElementID: "p-root", MaxDepth: 4})
	if err != nil {
		t.Fatalf("ListPackages failed: %v", err)
	}
	if lastPath != "/packages" || lastQuery != "maxDepth=4&rootElementId=p-root" {
		t.Fatalf("unexpected packages request: %s?%s", lastPath, lastQuery)
	}
	if len(pkgs.Packages) != 1 || pkgs.Packages[0].ID != "p-1" {
		t.Fatalf("unexpected packages: %+v", pkgs)
	}

	tree, err := client.GetModelTree(ctx, vpclient.GetModelTreeOptions{
		MaxDepth:       3,
		Types:          []string{"Class", "Interface"},
		OffDiagramOnly: true,
		MaxNodes:       100,
	})
	if err != nil {
		t.Fatalf("GetModelTree failed: %v", err)
	}
	if lastPath != "/model-tree" || tree.ReturnedNodes != 1 || len(tree.Nodes) != 1 {
		t.Fatalf("unexpected model tree: %+v (query=%s)", tree, lastQuery)
	}

	includeDups := true
	orphans, err := client.FindOrphanElements(ctx, vpclient.FindOrphanElementsOptions{
		RootElementID:     "p-1",
		Types:             []string{"Class"},
		IncludeDuplicates: &includeDups,
		DuplicateScope:    "global",
	})
	if err != nil {
		t.Fatalf("FindOrphanElements failed: %v", err)
	}
	if lastPath != "/orphans" || orphans.OrphanCount != 1 || orphans.DuplicateGroups == nil || len(*orphans.DuplicateGroups) != 1 {
		t.Fatalf("unexpected orphan result: %+v (query=%s)", orphans, lastQuery)
	}

	saveRes, err := client.SaveProject(ctx)
	if err != nil {
		t.Fatalf("SaveProject failed: %v", err)
	}
	if lastMethod != http.MethodPost || lastPath != "/project/save" {
		t.Fatalf("unexpected save request: %s %s", lastMethod, lastPath)
	}
	if !saveRes.Saved || !saveRes.WasDirty || saveRes.Dirty || saveRes.ProjectName != "Sample" {
		t.Fatalf("unexpected save result: %+v", saveRes)
	}
}
