//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestRepoAuditAndProjectStateE2E(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// 1. vp_get_project_info on the fixture
	t.Run("vp_get_project_info", func(t *testing.T) {
		info := callGetProjectInfo(t, ctx, session)
		if info.ProjectName == "" {
			t.Errorf("expected non-empty project_name")
		}
		if !info.HasProjectFile {
			t.Errorf("expected has_project_file=true on fixture project")
		}
		if info.ProjectFileName == "" {
			t.Errorf("expected non-empty project_file_name when has_project_file=true")
		}
		if strings.ContainsAny(info.ProjectFileName, `/\`) {
			t.Errorf("project_file_name must be basename only (no path separators), got %q", info.ProjectFileName)
		}
		if info.DiagramCount <= 0 {
			t.Errorf("expected diagram_count > 0, got %d", info.DiagramCount)
		}
		if len(info.DiagramCountsByType) == 0 {
			t.Errorf("expected non-empty diagram_counts_by_type")
		}
		if info.ModelElementCount <= 0 {
			t.Errorf("expected model_element_count > 0, got %d", info.ModelElementCount)
		}
		t.Logf("project_info: name=%q file=%q dirty=%v diagrams=%d byType=%v elements=%d edition=%q",
			info.ProjectName, info.ProjectFileName, info.Dirty, info.DiagramCount,
			info.DiagramCountsByType, info.ModelElementCount, info.VpEdition)
	})

	// 2. Baseline zero-false-positive orphan check on existing UML + BPMN 2.0 diagrams in sample.vpp
	t.Run("baseline_zero_false_positives_on_placed_elements", func(t *testing.T) {
		diagrams := callListDiagramsE2E(t, ctx, session)
		placedModelIDs := make(map[string]string)
		for _, d := range diagrams {
			graph := callGetDiagram(t, ctx, session, d.ID)
			for _, n := range graph.Nodes {
				if n.ModelElementID != "" {
					placedModelIDs[n.ModelElementID] = d.Name + ":" + n.ModelType + ":" + n.Name
				}
			}
		}

		audit := callFindOrphanElements(t, ctx, session, map[string]any{
			"include_duplicates": true,
			"duplicate_scope":    "same_package",
		})
		if audit.ScannedCount <= 0 {
			t.Errorf("expected scanned_count > 0, got %d", audit.ScannedCount)
		}

		for _, orphan := range audit.Orphans {
			if placedWhere, isPlaced := placedModelIDs[orphan.ID]; isPlaced {
				t.Errorf("false positive orphan %q (%s, id=%s): element is placed on diagram (%s)",
					orphan.Name, orphan.ModelType, orphan.ID, placedWhere)
			}
		}
		t.Logf("baseline orphan audit: scanned=%d orphans=%d (details=%+v)",
			audit.ScannedCount, audit.OrphanCount, audit.Orphans)
	})

	// 3. Read-only mode verification: 4 read tools present & working, vp_save_project excluded
	t.Run("read_only_mode_tool_filtering", func(t *testing.T) {
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		seen := make(map[string]bool, len(listRes.Tools))
		for _, tool := range listRes.Tools {
			seen[tool.Name] = true
		}
		for _, name := range []string{"vp_get_project_info", "vp_list_packages", "vp_get_model_tree", "vp_find_orphan_elements"} {
			if !seen[name] {
				t.Errorf("expected read-only tool %q to be registered in --read-only mode", name)
			}
		}
		if seen["vp_save_project"] {
			t.Errorf("vp_save_project must NOT be registered in --read-only mode")
		}

		// Verify all 4 read tools execute cleanly in --read-only mode
		_ = callGetProjectInfo(t, ctx, roSession)
		_ = callListPackages(t, ctx, roSession, map[string]any{"max_depth": 5})
		_ = callGetModelTree(t, ctx, roSession, map[string]any{"max_depth": 2, "max_nodes": 50})
		_ = callFindOrphanElements(t, ctx, roSession, map[string]any{"include_duplicates": false})
	})

	// 4. Write-backed E2E checks: packages, model tree (off_diagram_only), orphan & duplicate detection, view-only delete, and vp_save_project
	t.Run("navigation_orphans_duplicates_and_save", func(t *testing.T) {
		requireWriteAllowed(t)

		// Create a dedicated package hierarchy for deterministic testing
		rootPkg := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Package",
			"name":       "AuditE2ERoot",
		})
		t.Cleanup(func() {
			cleanCtx, cleanCancel := context.WithTimeout(context.Background(), mcpCallTimeout)
			defer cleanCancel()
			_, _ = session.CallTool(cleanCtx, &mcp.CallToolParams{
				Name:      "vp_delete_element",
				Arguments: map[string]any{"element_id": rootPkg.ID, "confirm": true},
			})
		})

		childPkg := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Package",
			"name":       "AuditE2EChild",
			"parent_id":  rootPkg.ID,
		})
		siblingPkg := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Package",
			"name":       "AuditE2ESibling",
			"parent_id":  rootPkg.ID,
		})

		// Verify vp_list_packages with max_depth=1 and root_element_id
		pkgsDepth1 := callListPackages(t, ctx, session, map[string]any{
			"root_element_id": rootPkg.ID,
			"max_depth":       1,
		})
		if pkgsDepth1.RootElementID != rootPkg.ID {
			t.Errorf("expected root_element_id=%q, got %q", rootPkg.ID, pkgsDepth1.RootElementID)
		}
		if len(pkgsDepth1.Packages) != 2 {
			t.Fatalf("expected 2 child packages in vp_list_packages, got %+v", pkgsDepth1.Packages)
		}

		// Create an unplaced orphan class in childPkg and a duplicate-named class in siblingPkg (and another in childPkg)
		orphan1 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "AuditDupClass",
			"parent_id":  childPkg.ID,
		})
		orphan2 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "AuditDupClass",
			"parent_id":  siblingPkg.ID,
		})
		orphanSamePkg := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "AuditDupClass",
			"parent_id":  childPkg.ID,
		})
		t.Logf("created classes: orphan1=%q orphan2=%q orphanSamePkg=%q", orphan1.Name, orphan2.Name, orphanSamePkg.Name)

		// Create a class, place it on Core Domain (or first ClassDiagram), verify not orphan, then remove view-only and verify it becomes an orphan
		diagrams := callListDiagramsE2E(t, ctx, session)
		var classDiagID string
		for _, d := range diagrams {
			if d.Type == "ClassDiagram" {
				classDiagID = d.ID
				break
			}
		}
		if classDiagID == "" {
			t.Fatalf("no ClassDiagram found in project")
		}

		placedThenRemoved := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "AuditViewRemovedClass",
			"parent_id":  childPkg.ID,
		})
		addedNode := callAddNodeToDiagramForAudit(t, ctx, session, classDiagID, placedThenRemoved.ID)

		// Verify vp_get_model_tree with off_diagram_only=true finds orphan1 & orphan2 but NOT placedThenRemoved
		offTree := callGetModelTree(t, ctx, session, map[string]any{
			"root_element_id":  rootPkg.ID,
			"max_depth":        5,
			"types":            []string{"Class"},
			"off_diagram_only": true,
		})
		offIDs := collectTreeNodeIDs(offTree.Nodes)
		if !offIDs[orphan1.ID] || !offIDs[orphan2.ID] {
			t.Errorf("expected off_diagram_only tree to include orphan1 and orphan2; got ids=%v", offIDs)
		}
		if offIDs[placedThenRemoved.ID] {
			t.Errorf("expected off_diagram_only tree to exclude placed element %s", placedThenRemoved.ID)
		}

		// Verify vp_find_orphan_elements scoped to rootPkg detects orphan1 & orphan2 and the AuditDupClass duplicate group,
		// and does NOT report placedThenRemoved while it still has a diagram view.
		auditBefore := callFindOrphanElements(t, ctx, session, map[string]any{
			"root_element_id":    rootPkg.ID,
			"include_duplicates": true,
			"duplicate_scope":    "global",
		})
		orphanIDsBefore := map[string]bool{}
		for _, o := range auditBefore.Orphans {
			orphanIDsBefore[o.ID] = true
		}
		if !orphanIDsBefore[orphan1.ID] || !orphanIDsBefore[orphan2.ID] {
			t.Errorf("expected orphan1 & orphan2 in orphans, got %+v", auditBefore.Orphans)
		}
		if orphanIDsBefore[placedThenRemoved.ID] {
			t.Errorf("placed element %s should not be reported as orphan", placedThenRemoved.ID)
		}
		if auditBefore.DuplicateGroups == nil || len(*auditBefore.DuplicateGroups) != 1 {
			t.Fatalf("expected 1 global duplicate group for AuditDupClass, got %+v", auditBefore.DuplicateGroups)
		}
		dupGroup := (*auditBefore.DuplicateGroups)[0]
		if dupGroup.Name != "AuditDupClass" || dupGroup.ModelType != "Class" || len(dupGroup.Elements) < 2 {
			t.Errorf("unexpected duplicate group: %+v", dupGroup)
		}
		if orphanSamePkg.Name == "AuditDupClass" {
			auditSamePkg := callFindOrphanElements(t, ctx, session, map[string]any{
				"root_element_id":    rootPkg.ID,
				"include_duplicates": true,
				"duplicate_scope":    "same_package",
			})
			if auditSamePkg.DuplicateGroups == nil || len(*auditSamePkg.DuplicateGroups) != 1 {
				t.Errorf("expected 1 same_package duplicate group when VP preserved identical name, got %+v", auditSamePkg.DuplicateGroups)
			}
		}

		// Remove view-only of placedThenRemoved and verify it now surfaces as an orphan
		callRemoveDiagramElementForAudit(t, ctx, session, classDiagID, addedNode.ID)
		auditAfter := callFindOrphanElements(t, ctx, session, map[string]any{
			"root_element_id":    rootPkg.ID,
			"include_duplicates": false,
		})
		orphanIDsAfter := map[string]bool{}
		for _, o := range auditAfter.Orphans {
			orphanIDsAfter[o.ID] = true
		}
		if !orphanIDsAfter[placedThenRemoved.ID] {
			t.Errorf("expected %s to surface as orphan after view-only delete; orphans=%+v",
				placedThenRemoved.ID, auditAfter.Orphans)
		}
		if auditAfter.DuplicateGroups != nil {
			t.Errorf("expected duplicate_groups omitted when include_duplicates=false, got %+v", auditAfter.DuplicateGroups)
		}

		// Test vp_save_project only in headless mode (where harness runs on an isolated temp copy of sample.vpp)
		if testEnv.mode == "headless" {
			infoBeforeSave := callGetProjectInfo(t, ctx, session)
			t.Logf("before vp_save_project: dirty=%v", infoBeforeSave.Dirty)

			saveRes := callSaveProject(t, ctx, session)
			t.Logf("vp_save_project result: %+v", saveRes)
			if !saveRes.Saved {
				t.Errorf("expected vp_save_project saved=true, got %+v", saveRes)
			}
			if saveRes.ProjectName == "" {
				t.Errorf("expected non-empty project_name from vp_save_project")
			}
			if saveRes.Dirty {
				t.Errorf("expected dirty=false after vp_save_project, got %+v", saveRes)
			}
		}
	})
}

func callGetProjectInfo(t *testing.T, ctx context.Context, session *mcp.ClientSession) *vpclient.ProjectInfo {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_get_project_info"})
	if err != nil {
		t.Fatalf("CallTool vp_get_project_info failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_get_project_info returned error: %s", extractToolText(t, res))
	}
	var out vpclient.ProjectInfo
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_get_project_info: %v", err)
	}
	return &out
}

func callListPackages(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.PackageList {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_packages", Arguments: args})
	if err != nil {
		t.Fatalf("CallTool vp_list_packages failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_list_packages returned error: %s", extractToolText(t, res))
	}
	var out vpclient.PackageList
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_list_packages: %v", err)
	}
	return &out
}

func callGetModelTree(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.ModelTree {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_get_model_tree", Arguments: args})
	if err != nil {
		t.Fatalf("CallTool vp_get_model_tree failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_get_model_tree returned error: %s", extractToolText(t, res))
	}
	var out vpclient.ModelTree
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_get_model_tree: %v", err)
	}
	return &out
}

func callFindOrphanElements(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.OrphanAuditResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_find_orphan_elements", Arguments: args})
	if err != nil {
		t.Fatalf("CallTool vp_find_orphan_elements failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_find_orphan_elements returned error: %s", extractToolText(t, res))
	}
	var out vpclient.OrphanAuditResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_find_orphan_elements: %v", err)
	}
	return &out
}

func callSaveProject(t *testing.T, ctx context.Context, session *mcp.ClientSession) *vpclient.ProjectSaveResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_save_project"})
	if err != nil {
		t.Fatalf("CallTool vp_save_project failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_save_project returned error: %s", extractToolText(t, res))
	}
	var out vpclient.ProjectSaveResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_save_project: %v", err)
	}
	return &out
}

func callListDiagramsE2E(t *testing.T, ctx context.Context, session *mcp.ClientSession) []vpclient.DiagramSummary {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
	if err != nil {
		t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_list_diagrams returned error: %s", extractToolText(t, res))
	}
	var out mcpserver.ListDiagramsOutput
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams: %v", err)
	}
	return out.Diagrams
}

func callAddNodeToDiagramForAudit(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID, elementID string) *vpclient.Node {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_add_node_to_diagram",
		Arguments: map[string]any{
			"diagram_id":       diagramID,
			"model_element_id": elementID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_add_node_to_diagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_add_node_to_diagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.Node
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_add_node_to_diagram: %v", err)
	}
	return &out
}

func callRemoveDiagramElementForAudit(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID, shapeID string) {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_remove_diagram_element",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"shape_id":   shapeID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_remove_diagram_element failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_remove_diagram_element returned error: %s", extractToolText(t, res))
	}
}

func collectTreeNodeIDs(nodes []vpclient.ModelTreeNode) map[string]bool {
	ids := map[string]bool{}
	var walk func([]vpclient.ModelTreeNode)
	walk = func(list []vpclient.ModelTreeNode) {
		for _, n := range list {
			ids[n.ID] = true
			walk(n.Children)
		}
	}
	walk(nodes)
	return ids
}
