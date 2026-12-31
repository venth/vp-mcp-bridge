//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"slices"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

var writeToolNames = []string{
	"vp_update_element",
	"vp_create_element",
	"vp_add_node_to_diagram",
	"vp_create_relationship",
	"vp_remove_diagram_element",
	"vp_delete_element",
	"vp_delete_diagram",
	"vp_create_diagram",
	"vp_link_subdiagram",
	"vp_update_diagram_element",
	"vp_layout_diagram",
	"vp_create_combined_fragment",
}

func TestWrite_ReadOnlyModeHidesWriteTools(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	listRes, err := session.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed in --read-only mode: %v", err)
	}

	registered := make(map[string]*mcp.Tool, len(listRes.Tools))
	for _, tool := range listRes.Tools {
		registered[tool.Name] = tool
		if tool.Annotations == nil || !tool.Annotations.ReadOnlyHint {
			t.Errorf("tool %q exposed in --read-only mode must declare ReadOnlyHint=true", tool.Name)
		}
	}

	for _, writeTool := range writeToolNames {
		if _, found := registered[writeTool]; found {
			t.Errorf("write tool %q must not be registered in --read-only mode", writeTool)
		}
	}

	if _, found := registered["vp_health"]; !found {
		t.Fatalf("expected vp_health to remain registered in --read-only mode")
	}
	if _, found := registered["vp_export_diagram_image"]; !found {
		t.Fatalf("expected vp_export_diagram_image to remain registered in --read-only mode")
	}

	healthRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
	if err != nil {
		t.Fatalf("CallTool vp_health failed in --read-only mode: %v", err)
	}
	if healthRes.IsError {
		t.Fatalf("vp_health returned error in --read-only mode: %s", extractToolText(t, healthRes))
	}

	var health vpclient.HealthStatus
	if err := json.Unmarshal([]byte(extractToolText(t, healthRes)), &health); err != nil {
		t.Fatalf("unmarshal vp_health response: %v", err)
	}
	if health.Status != "ok" || !health.ProjectLoaded {
		t.Fatalf("expected healthy loaded project in --read-only mode, got %+v", health)
	}
}

func TestWrite_ElementCRUDAndUpdateLifecycle(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)
	className := "E2E_Write_" + suffix
	initialDoc := "Initial E2E documentation " + suffix

	// 1. Create a top-level Class element.
	createdClass := callCreateElement(t, ctx, session, map[string]any{
		"model_type":    "Class",
		"name":          className,
		"documentation": initialDoc,
	})
	if strings.TrimSpace(createdClass.ID) == "" {
		t.Fatalf("vp_create_element returned empty ID: %+v", createdClass)
	}
	if createdClass.Name != className {
		t.Fatalf("created class name = %q, want %q", createdClass.Name, className)
	}
	if createdClass.ModelType != "Class" {
		t.Fatalf("created class modelType = %q, want %q", createdClass.ModelType, "Class")
	}

	classDeleted := false
	t.Cleanup(func() {
		if !classDeleted {
			bestEffortDeleteElement(t, session, createdClass.ID)
		}
	})

	// Verify read via vp_get_element.
	fetched := callGetElement(t, ctx, session, createdClass.ID, map[string]any{
		"include_children":      true,
		"include_tagged_values": true,
	})
	if fetched.ID != createdClass.ID || fetched.Name != className {
		t.Fatalf("vp_get_element mismatch: got id=%q name=%q, want id=%q name=%q",
			fetched.ID, fetched.Name, createdClass.ID, className)
	}

	// Verify discovery via vp_search_elements.
	searchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_search_elements",
		Arguments: map[string]any{
			"q":          className,
			"model_type": "Class",
			"limit":      50,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_search_elements failed: %v", err)
	}
	if searchRes.IsError {
		t.Fatalf("vp_search_elements returned error: %s", extractToolText(t, searchRes))
	}
	var searchOut vpclient.ElementSearchResult
	if err := json.Unmarshal([]byte(extractToolText(t, searchRes)), &searchOut); err != nil {
		t.Fatalf("unmarshal vp_search_elements response: %v", err)
	}
	foundInSearch := false
	for _, item := range searchOut.Items {
		if item.ID == createdClass.ID {
			foundInSearch = true
			break
		}
	}
	if !foundInSearch {
		t.Fatalf("created class %q (%q) not found in vp_search_elements results (%d items)",
			createdClass.ID, className, len(searchOut.Items))
	}

	// 2. Create a child Operation under the Class.
	opName := "e2eOp_" + suffix
	createdOp := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Operation",
		"name":       opName,
		"parent_id":  createdClass.ID,
	})
	if strings.TrimSpace(createdOp.ID) == "" {
		t.Fatalf("vp_create_element(Operation) returned empty ID: %+v", createdOp)
	}
	if createdOp.ParentID != createdClass.ID {
		t.Fatalf("created Operation parentId = %q, want %q", createdOp.ParentID, createdClass.ID)
	}

	parentAfterChild := callGetElement(t, ctx, session, createdClass.ID, map[string]any{
		"include_children": true,
	})
	if !slices.Contains(parentAfterChild.ChildIDs, createdOp.ID) {
		t.Fatalf("parent class %q childIds %v does not contain created child %q",
			createdClass.ID, parentAfterChild.ChildIDs, createdOp.ID)
	}

	// 3. Update name, documentation, stereotypes (add then remove), and tagged values.
	updatedName := "E2E_Write_Updated_" + suffix
	updatedDoc := "Updated E2E documentation " + suffix
	stereoKeep := "e2e-keep-" + suffix
	stereoDrop := "e2e-drop-" + suffix

	callUpdateElement(t, ctx, session, map[string]any{
		"element_id":      createdClass.ID,
		"name":            updatedName,
		"documentation":   updatedDoc,
		"add_stereotypes": []string{stereoKeep, stereoDrop},
		"set_tagged_values": map[string]string{
			"e2e_owner": "e2e-suite",
			"e2e_run":   suffix,
		},
	})

	callUpdateElement(t, ctx, session, map[string]any{
		"element_id":         createdClass.ID,
		"remove_stereotypes": []string{stereoDrop},
	})

	updated := callGetElement(t, ctx, session, createdClass.ID, map[string]any{
		"include_tagged_values": true,
	})
	if updated.Name != updatedName {
		t.Errorf("updated name = %q, want %q", updated.Name, updatedName)
	}
	if updated.Documentation != updatedDoc {
		t.Errorf("updated documentation = %q, want %q", updated.Documentation, updatedDoc)
	}
	if !slices.Contains(updated.Stereotypes, stereoKeep) {
		t.Errorf("expected stereotype %q to be present in %v", stereoKeep, updated.Stereotypes)
	}
	if slices.Contains(updated.Stereotypes, stereoDrop) {
		t.Errorf("expected stereotype %q to be removed from %v", stereoDrop, updated.Stereotypes)
	}
	tagged := make(map[string]string, len(updated.TaggedValues))
	for _, tv := range updated.TaggedValues {
		tagged[tv.Name] = tv.Value
	}
	if tagged["e2e_owner"] != "e2e-suite" {
		t.Errorf("tagged value e2e_owner = %q, want %q (all=%+v)", tagged["e2e_owner"], "e2e-suite", updated.TaggedValues)
	}
	if tagged["e2e_run"] != suffix {
		t.Errorf("tagged value e2e_run = %q, want %q (all=%+v)", tagged["e2e_run"], suffix, updated.TaggedValues)
	}

	// 4. Verify vp_delete_element without confirm=true is rejected with impact summary.
	rejectRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_element",
		Arguments: map[string]any{
			"element_id": createdClass.ID,
		},
	})
	if err != nil {
		t.Fatalf("expected controlled MCP tool error for unconfirmed delete, got protocol error: %v", err)
	}
	if !rejectRes.IsError {
		t.Fatalf("expected IsError=true when confirm is omitted, got: %s", extractToolText(t, rejectRes))
	}
	rejectMsg := extractToolText(t, rejectRes)
	if !strings.Contains(rejectMsg, "confirm=true") {
		t.Errorf("expected unconfirmed delete error to mention confirm=true, got: %s", rejectMsg)
	}
	if !strings.Contains(rejectMsg, "child element") || !strings.Contains(rejectMsg, "diagram") {
		t.Errorf("expected unconfirmed delete error to include child/diagram impact summary, got: %s", rejectMsg)
	}

	// 5. Delete with confirm=true and verify element is gone.
	delOut := callDeleteElement(t, ctx, session, createdClass.ID)
	classDeleted = true
	if !delOut.Deleted || delOut.ID != createdClass.ID {
		t.Fatalf("unexpected deletion response: %+v", delOut)
	}
	if delOut.RemovedChildCount < 1 {
		t.Errorf("expected RemovedChildCount >= 1, got %d", delOut.RemovedChildCount)
	}

	afterDelRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_element",
		Arguments: map[string]any{
			"element_id": createdClass.ID,
		},
	})
	if err != nil {
		t.Fatalf("expected controlled MCP tool error for deleted element, got protocol error: %v", err)
	}
	if !afterDelRes.IsError {
		t.Fatalf("expected deleted element %q to return error on vp_get_element, got: %s",
			createdClass.ID, extractToolText(t, afterDelRes))
	}
}

func TestWrite_DiagramNodeRelationshipAndRemoveLifecycle(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// 1. Pick a diagram compatible with Class nodes.
	listRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
	if err != nil {
		t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
	}
	if listRes.IsError {
		t.Fatalf("vp_list_diagrams returned error: %s", extractToolText(t, listRes))
	}
	var listOut mcpserver.ListDiagramsOutput
	if err := json.Unmarshal([]byte(extractToolText(t, listRes)), &listOut); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams response: %v", err)
	}

	targetDiagram, ok := pickClassCompatibleDiagram(listOut.Diagrams)
	if !ok {
		t.Skip("no ClassDiagram, PackageDiagram, or ComponentDiagram found in project; skipping diagram write E2E test")
	}

	suffix := mustUniqueSuffix(t)
	srcName := "E2E_Src_" + suffix
	dstName := "E2E_Dst_" + suffix

	// 2. Create two Class elements.
	srcClass := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       srcName,
	})
	srcDeleted := false
	t.Cleanup(func() {
		if !srcDeleted {
			bestEffortDeleteElement(t, session, srcClass.ID)
		}
	})

	dstClass := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       dstName,
	})
	dstDeleted := false
	t.Cleanup(func() {
		if !dstDeleted {
			bestEffortDeleteElement(t, session, dstClass.ID)
		}
	})

	// 3. Add both classes to the diagram.
	srcNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       targetDiagram.ID,
		"model_element_id": srcClass.ID,
		"x":                60,
		"y":                60,
		"width":            140,
		"height":           60,
	})
	if strings.TrimSpace(srcNode.ID) == "" || srcNode.ModelElementID != srcClass.ID {
		t.Fatalf("unexpected srcNode: %+v", srcNode)
	}

	dstNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       targetDiagram.ID,
		"model_element_id": dstClass.ID,
		"x":                320,
		"y":                60,
		"width":            140,
		"height":           60,
	})
	if strings.TrimSpace(dstNode.ID) == "" || dstNode.ModelElementID != dstClass.ID {
		t.Fatalf("unexpected dstNode: %+v", dstNode)
	}

	// 4. Connect them via Dependency with diagram_id and without from_shape_id/to_shape_id
	// to exercise unambiguous shape auto-resolution.
	relName := "e2eDep_" + suffix
	relRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "Dependency",
			"from_id":           srcClass.ID,
			"to_id":             dstClass.ID,
			"name":              relName,
			"diagram_id":        targetDiagram.ID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_relationship failed: %v", err)
	}
	if relRes.IsError {
		t.Fatalf("vp_create_relationship returned error: %s", extractToolText(t, relRes))
	}
	var createdRel vpclient.CreatedRelationship
	if err := json.Unmarshal([]byte(extractToolText(t, relRes)), &createdRel); err != nil {
		t.Fatalf("unmarshal vp_create_relationship response: %v", err)
	}
	if strings.TrimSpace(createdRel.ID) == "" {
		t.Fatalf("vp_create_relationship returned empty ID: %+v", createdRel)
	}
	if strings.TrimSpace(createdRel.ConnectorID) == "" {
		t.Fatalf("expected non-empty connectorId when diagram_id is provided: %+v", createdRel)
	}

	relDeleted := false
	t.Cleanup(func() {
		if !relDeleted {
			bestEffortDeleteElement(t, session, createdRel.ID)
		}
	})

	// 5. Verify both nodes and the edge appear in vp_get_diagram.
	graph := callGetDiagram(t, ctx, session, targetDiagram.ID)
	hasSrcNode := false
	hasDstNode := false
	for _, n := range graph.Nodes {
		if n.ID == srcNode.ID {
			hasSrcNode = true
		}
		if n.ID == dstNode.ID {
			hasDstNode = true
		}
	}
	if !hasSrcNode || !hasDstNode {
		t.Fatalf("expected both nodes (%q, %q) in diagram %q, found src=%v dst=%v",
			srcNode.ID, dstNode.ID, targetDiagram.ID, hasSrcNode, hasDstNode)
	}

	hasEdge := false
	for _, e := range graph.Edges {
		if e.ID == createdRel.ConnectorID || e.ModelElementID == createdRel.ID {
			hasEdge = true
			break
		}
	}
	if !hasEdge {
		t.Fatalf("expected edge (connectorId=%q, modelElementId=%q) in diagram %q edges (%d edges)",
			createdRel.ConnectorID, createdRel.ID, targetDiagram.ID, len(graph.Edges))
	}

	// 6. Verify relationships & where-used in vp_get_element.
	srcDetails := callGetElement(t, ctx, session, srcClass.ID, map[string]any{
		"include_relationships": true,
		"include_diagrams":      true,
	})
	foundRel := false
	for _, r := range srcDetails.Relationships {
		if r.ID == createdRel.ID || r.OtherEndID == dstClass.ID {
			foundRel = true
			break
		}
	}
	if !foundRel {
		t.Errorf("expected vp_get_element(%q) relationships to reference %q (rel %q); got %+v",
			srcClass.ID, dstClass.ID, createdRel.ID, srcDetails.Relationships)
	}

	foundWhereUsed := false
	for _, d := range srcDetails.Diagrams {
		if d.ID == targetDiagram.ID {
			foundWhereUsed = true
			break
		}
	}
	if !foundWhereUsed {
		t.Errorf("expected vp_get_element(%q) where-used diagrams to include %q; got %+v",
			srcClass.ID, targetDiagram.ID, srcDetails.Diagrams)
	}

	// 7. Remove one shape via vp_remove_diagram_element and verify view removal preserves model element.
	rmRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_remove_diagram_element",
		Arguments: map[string]any{
			"diagram_id": targetDiagram.ID,
			"shape_id":   dstNode.ID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_remove_diagram_element failed: %v", err)
	}
	if rmRes.IsError {
		t.Fatalf("vp_remove_diagram_element returned error: %s", extractToolText(t, rmRes))
	}
	var rmOut vpclient.DiagramElementRemoval
	if err := json.Unmarshal([]byte(extractToolText(t, rmRes)), &rmOut); err != nil {
		t.Fatalf("unmarshal vp_remove_diagram_element response: %v", err)
	}
	if !rmOut.Removed || !rmOut.ModelPreserved {
		t.Fatalf("expected removed=true and modelPreserved=true, got %+v", rmOut)
	}

	graphAfterRemove := callGetDiagram(t, ctx, session, targetDiagram.ID)
	for _, n := range graphAfterRemove.Nodes {
		if n.ID == dstNode.ID {
			t.Fatalf("shape %q still present in diagram %q after vp_remove_diagram_element",
				dstNode.ID, targetDiagram.ID)
		}
	}

	dstAfterRemove := callGetElement(t, ctx, session, dstClass.ID, nil)
	if dstAfterRemove.ID != dstClass.ID {
		t.Fatalf("expected underlying model element %q to survive shape removal, got %+v",
			dstClass.ID, dstAfterRemove)
	}

	// 8. Clean up relationship and both classes via vp_delete_element(confirm=true).
	bestEffortDeleteElement(t, session, createdRel.ID)
	relDeleted = true
	_ = callDeleteElement(t, ctx, session, srcClass.ID)
	srcDeleted = true
	_ = callDeleteElement(t, ctx, session, dstClass.ID)
	dstDeleted = true
}

func TestWrite_ExtendedLifecycleAndValidation(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	t.Run("where_used_updated_after_remove_diagram_element", func(t *testing.T) {
		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		diagrams := callListDiagrams(t, ctx, session)
		targetDiagram, ok := pickClassCompatibleDiagram(diagrams)
		if !ok {
			t.Skip("no ClassDiagram, PackageDiagram, or ComponentDiagram found in project; skipping where-used removal test")
		}

		suffix := mustUniqueSuffix(t)
		cls := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_WhereUsed_" + suffix,
		})
		clsDeleted := false
		t.Cleanup(func() {
			if !clsDeleted {
				bestEffortDeleteElement(t, session, cls.ID)
			}
		})

		node := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       targetDiagram.ID,
			"model_element_id": cls.ID,
			"x":                80,
			"y":                80,
			"width":            140,
			"height":           60,
		})
		if strings.TrimSpace(node.ID) == "" {
			t.Fatalf("vp_add_node_to_diagram returned empty shape ID: %+v", node)
		}

		// Verify where-used includes the target diagram before view removal.
		beforeRemove := callGetElement(t, ctx, session, cls.ID, map[string]any{
			"include_diagrams": true,
		})
		if !hasDiagramRef(beforeRemove.Diagrams, targetDiagram.ID) {
			t.Fatalf("expected vp_get_element(%q) diagrams to include %q before removal; got %+v",
				cls.ID, targetDiagram.ID, beforeRemove.Diagrams)
		}

		// Remove the visual shape from the diagram.
		rmOut := callRemoveDiagramElement(t, ctx, session, targetDiagram.ID, node.ID)
		if !rmOut.Removed || !rmOut.ModelPreserved {
			t.Fatalf("expected removed=true and modelPreserved=true, got %+v", rmOut)
		}

		// Verify diagram no longer contains the shapeId.
		graphAfter := callGetDiagram(t, ctx, session, targetDiagram.ID)
		for _, n := range graphAfter.Nodes {
			if n.ID == node.ID {
				t.Fatalf("shape %q still present in diagram %q after vp_remove_diagram_element",
					node.ID, targetDiagram.ID)
			}
		}

		// Verify model element still exists and where-used no longer lists the diagram.
		afterRemove := callGetElement(t, ctx, session, cls.ID, map[string]any{
			"include_diagrams": true,
		})
		if afterRemove.ID != cls.ID {
			t.Fatalf("expected model element %q to remain in repository, got %+v", cls.ID, afterRemove)
		}
		if hasDiagramRef(afterRemove.Diagrams, targetDiagram.ID) {
			t.Fatalf("expected vp_get_element(%q) diagrams to no longer list %q after shape removal; got %+v",
				cls.ID, targetDiagram.ID, afterRemove.Diagrams)
		}

		_ = callDeleteElement(t, ctx, session, cls.ID)
		clsDeleted = true
	})

	t.Run("remove_connector_only_preserves_shapes_and_model_relationship", func(t *testing.T) {
		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		diagrams := callListDiagrams(t, ctx, session)
		targetDiagram, ok := pickClassCompatibleDiagram(diagrams)
		if !ok {
			t.Skip("no ClassDiagram, PackageDiagram, or ComponentDiagram found in project; skipping connector-only removal test")
		}

		suffix := mustUniqueSuffix(t)
		srcClass := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_ConnSrc_" + suffix,
		})
		srcDeleted := false
		t.Cleanup(func() {
			if !srcDeleted {
				bestEffortDeleteElement(t, session, srcClass.ID)
			}
		})

		dstClass := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_ConnDst_" + suffix,
		})
		dstDeleted := false
		t.Cleanup(func() {
			if !dstDeleted {
				bestEffortDeleteElement(t, session, dstClass.ID)
			}
		})

		srcNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       targetDiagram.ID,
			"model_element_id": srcClass.ID,
			"x":                80,
			"y":                160,
			"width":            140,
			"height":           60,
		})
		dstNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       targetDiagram.ID,
			"model_element_id": dstClass.ID,
			"x":                340,
			"y":                160,
			"width":            140,
			"height":           60,
		})

		createdRel := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Dependency",
			"from_id":           srcClass.ID,
			"to_id":             dstClass.ID,
			"name":              "e2eConnDep_" + suffix,
			"diagram_id":        targetDiagram.ID,
		})
		if strings.TrimSpace(createdRel.ID) == "" || strings.TrimSpace(createdRel.ConnectorID) == "" {
			t.Fatalf("expected non-empty relationship ID and connectorId, got %+v", createdRel)
		}
		relDeleted := false
		t.Cleanup(func() {
			if !relDeleted {
				bestEffortDeleteElement(t, session, createdRel.ID)
			}
		})

		// Remove ONLY the connector from the diagram.
		rmOut := callRemoveDiagramElement(t, ctx, session, targetDiagram.ID, createdRel.ConnectorID)
		if !rmOut.Removed || !rmOut.ModelPreserved {
			t.Fatalf("expected removed=true and modelPreserved=true for connector removal, got %+v", rmOut)
		}

		// Verify connector is gone from edges, while both class shapes remain in nodes.
		graphAfter := callGetDiagram(t, ctx, session, targetDiagram.ID)
		for _, e := range graphAfter.Edges {
			if e.ID == createdRel.ConnectorID || e.ModelElementID == createdRel.ID {
				t.Fatalf("connector %q (rel %q) still present in diagram %q edges after removal",
					createdRel.ConnectorID, createdRel.ID, targetDiagram.ID)
			}
		}

		hasSrcNode := false
		hasDstNode := false
		for _, n := range graphAfter.Nodes {
			if n.ID == srcNode.ID {
				hasSrcNode = true
			}
			if n.ID == dstNode.ID {
				hasDstNode = true
			}
		}
		if !hasSrcNode || !hasDstNode {
			t.Fatalf("expected both class shapes (%q, %q) to remain after connector removal; found src=%v dst=%v",
				srcNode.ID, dstNode.ID, hasSrcNode, hasDstNode)
		}

		// Verify underlying model relationship still exists.
		srcDetails := callGetElement(t, ctx, session, srcClass.ID, map[string]any{
			"include_relationships": true,
		})
		if !hasRelationship(srcDetails.Relationships, createdRel.ID) {
			t.Fatalf("expected underlying relationship %q to remain on %q after connector removal; got %+v",
				createdRel.ID, srcClass.ID, srcDetails.Relationships)
		}

		// Clean up.
		bestEffortDeleteElement(t, session, createdRel.ID)
		relDeleted = true
		_ = callDeleteElement(t, ctx, session, srcClass.ID)
		srcDeleted = true
		_ = callDeleteElement(t, ctx, session, dstClass.ID)
		dstDeleted = true
	})

	t.Run("association_end_relationship_and_generalization_lifecycle", func(t *testing.T) {
		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		diagrams := callListDiagrams(t, ctx, session)
		classDiagram, ok := pickDiagramByType(diagrams, "ClassDiagram")
		if !ok {
			t.Skip("no ClassDiagram found in project; skipping Association/Generalization lifecycle test")
		}

		suffix := mustUniqueSuffix(t)
		baseClass := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_Base_" + suffix,
		})
		baseDeleted := false
		t.Cleanup(func() {
			if !baseDeleted {
				bestEffortDeleteElement(t, session, baseClass.ID)
			}
		})

		subClass := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_Sub_" + suffix,
		})
		subDeleted := false
		t.Cleanup(func() {
			if !subDeleted {
				bestEffortDeleteElement(t, session, subClass.ID)
			}
		})

		peerClass := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "E2E_Peer_" + suffix,
		})
		peerDeleted := false
		t.Cleanup(func() {
			if !peerDeleted {
				bestEffortDeleteElement(t, session, peerClass.ID)
			}
		})

		baseNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       classDiagram.ID,
			"model_element_id": baseClass.ID,
			"x":                200,
			"y":                60,
			"width":            140,
			"height":           60,
		})
		subNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       classDiagram.ID,
			"model_element_id": subClass.ID,
			"x":                80,
			"y":                200,
			"width":            140,
			"height":           60,
		})
		peerNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       classDiagram.ID,
			"model_element_id": peerClass.ID,
			"x":                360,
			"y":                200,
			"width":            140,
			"height":           60,
		})

		// Create Association (IEndRelationship) with diagram connector.
		assoc := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Association",
			"from_id":           peerClass.ID,
			"to_id":             baseClass.ID,
			"name":              "e2eAssoc_" + suffix,
			"diagram_id":        classDiagram.ID,
		})
		if strings.TrimSpace(assoc.ID) == "" || strings.TrimSpace(assoc.ConnectorID) == "" {
			t.Fatalf("expected non-empty Association ID and connectorId, got %+v", assoc)
		}
		if assoc.ModelType != "Association" {
			t.Errorf("Association modelType = %q, want %q", assoc.ModelType, "Association")
		}
		assocDeleted := false
		t.Cleanup(func() {
			if !assocDeleted {
				bestEffortDeleteElement(t, session, assoc.ID)
			}
		})

		// Create Generalization (ISimpleRelationship) with diagram connector.
		gen := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Generalization",
			"from_id":           subClass.ID,
			"to_id":             baseClass.ID,
			"name":              "e2eGen_" + suffix,
			"diagram_id":        classDiagram.ID,
		})
		if strings.TrimSpace(gen.ID) == "" || strings.TrimSpace(gen.ConnectorID) == "" {
			t.Fatalf("expected non-empty Generalization ID and connectorId, got %+v", gen)
		}
		if gen.ModelType != "Generalization" {
			t.Errorf("Generalization modelType = %q, want %q", gen.ModelType, "Generalization")
		}
		genDeleted := false
		t.Cleanup(func() {
			if !genDeleted {
				bestEffortDeleteElement(t, session, gen.ID)
			}
		})

		// Verify both relationships appear in vp_get_element(include_relationships=true).
		peerDetails := callGetElement(t, ctx, session, peerClass.ID, map[string]any{
			"include_relationships": true,
		})
		if !hasRelationship(peerDetails.Relationships, assoc.ID) {
			t.Errorf("expected Association %q in peerClass %q relationships; got %+v",
				assoc.ID, peerClass.ID, peerDetails.Relationships)
		}

		subDetails := callGetElement(t, ctx, session, subClass.ID, map[string]any{
			"include_relationships": true,
		})
		if !hasRelationship(subDetails.Relationships, gen.ID) {
			t.Errorf("expected Generalization %q in subClass %q relationships; got %+v",
				gen.ID, subClass.ID, subDetails.Relationships)
		}

		baseDetails := callGetElement(t, ctx, session, baseClass.ID, map[string]any{
			"include_relationships": true,
		})
		if !hasRelationship(baseDetails.Relationships, assoc.ID) {
			t.Errorf("expected Association %q in baseClass %q relationships; got %+v",
				assoc.ID, baseClass.ID, baseDetails.Relationships)
		}
		if !hasRelationship(baseDetails.Relationships, gen.ID) {
			t.Errorf("expected Generalization %q in baseClass %q relationships; got %+v",
				gen.ID, baseClass.ID, baseDetails.Relationships)
		}

		// Verify both connectors appear in vp_get_diagram edges.
		graph := callGetDiagram(t, ctx, session, classDiagram.ID)
		hasAssocEdge := false
		hasGenEdge := false
		for _, e := range graph.Edges {
			if e.ID == assoc.ConnectorID || e.ModelElementID == assoc.ID {
				hasAssocEdge = true
			}
			if e.ID == gen.ConnectorID || e.ModelElementID == gen.ID {
				hasGenEdge = true
			}
		}
		if !hasAssocEdge {
			t.Errorf("expected Association edge (connectorId=%q, relId=%q) in ClassDiagram %q",
				assoc.ConnectorID, assoc.ID, classDiagram.ID)
		}
		if !hasGenEdge {
			t.Errorf("expected Generalization edge (connectorId=%q, relId=%q) in ClassDiagram %q",
				gen.ConnectorID, gen.ID, classDiagram.ID)
		}

		// Clean up all relationships and classes via vp_delete_element(confirm=true).
		bestEffortDeleteElement(t, session, assoc.ID)
		assocDeleted = true
		bestEffortDeleteElement(t, session, gen.ID)
		genDeleted = true

		_ = callDeleteElement(t, ctx, session, peerClass.ID)
		peerDeleted = true
		_ = callDeleteElement(t, ctx, session, subClass.ID)
		subDeleted = true
		_ = callDeleteElement(t, ctx, session, baseClass.ID)
		baseDeleted = true

		// Verify cleanup in both repository and diagram.
		for _, deletedID := range []string{peerClass.ID, subClass.ID, baseClass.ID} {
			res, err := session.CallTool(ctx, &mcp.CallToolParams{
				Name: "vp_get_element",
				Arguments: map[string]any{
					"element_id": deletedID,
				},
			})
			assertControlledToolError(t, res, err, "vp_get_element after deleting "+deletedID)
		}

		graphAfterCleanup := callGetDiagram(t, ctx, session, classDiagram.ID)
		for _, n := range graphAfterCleanup.Nodes {
			if n.ID == baseNode.ID || n.ID == subNode.ID || n.ID == peerNode.ID {
				t.Errorf("temporary node %q still present in ClassDiagram %q after cleanup", n.ID, classDiagram.ID)
			}
		}
		for _, e := range graphAfterCleanup.Edges {
			if e.ID == assoc.ConnectorID || e.ModelElementID == assoc.ID ||
				e.ID == gen.ConnectorID || e.ModelElementID == gen.ID {
				t.Errorf("temporary edge %q (model %q) still present in ClassDiagram %q after cleanup",
					e.ID, e.ModelElementID, classDiagram.ID)
			}
		}
	})

	t.Run("write_validation_errors_and_semantic_roundtrip", func(t *testing.T) {
		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		suffix := mustUniqueSuffix(t)

		// 1. Validation error: unsupported model_type in vp_create_element.
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "UnsupportedWidgetType",
				"name":       "E2E_InvalidType_" + suffix,
			},
		})
		assertControlledToolError(t, res, err, "vp_create_element with unsupported model_type")

		// 2a. Validation error: Attribute with omitted parent_id.
		res, err = session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "Attribute",
				"name":       "e2eOrphanAttr_" + suffix,
			},
		})
		assertControlledToolError(t, res, err, "vp_create_element(Attribute) without parent_id")

		// 2b. Validation error: Attribute with non-existent parent_id.
		res, err = session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "Attribute",
				"name":       "e2eMissingParentAttr_" + suffix,
				"parent_id":  "nonexistent-parent-e2e-" + suffix,
			},
		})
		assertControlledToolError(t, res, err, "vp_create_element(Attribute) with non-existent parent_id")

		// 3. Validation error: non-existent shape_id in vp_remove_diagram_element.
		diagrams := callListDiagrams(t, ctx, session)
		if len(diagrams) > 0 {
			res, err = session.CallTool(ctx, &mcp.CallToolParams{
				Name: "vp_remove_diagram_element",
				Arguments: map[string]any{
					"diagram_id": diagrams[0].ID,
					"shape_id":   "nonexistent-shape-e2e-" + suffix,
				},
			})
			assertControlledToolError(t, res, err, "vp_remove_diagram_element with non-existent shape_id")
		}

		// Verify stdio session remains alive after validation errors.
		assertHealthOK(t, ctx, session)

		// 4. Package 2 semantic round-trip: Class with documentation, stereotypes,
		// Tagged Values, an Attribute, and an Operation.
		className := "E2E_Semantic_" + suffix
		classDoc := "Semantic round-trip class documentation " + suffix
		stereo1 := "e2e-entity-" + suffix
		stereo2 := "e2e-audited-" + suffix
		tagDomain := "e2e-roundtrip"

		cls := callCreateElement(t, ctx, session, map[string]any{
			"model_type":    "Class",
			"name":          className,
			"documentation": classDoc,
			"stereotypes":   []string{stereo1, stereo2},
		})
		clsDeleted := false
		t.Cleanup(func() {
			if !clsDeleted {
				bestEffortDeleteElement(t, session, cls.ID)
			}
		})

		callUpdateElement(t, ctx, session, map[string]any{
			"element_id": cls.ID,
			"set_tagged_values": map[string]string{
				"e2e_domain": tagDomain,
				"e2e_token":  suffix,
			},
		})

		attrName := "e2eAttr_" + suffix
		attrDoc := "Attribute documentation " + suffix
		createdAttr := callCreateElement(t, ctx, session, map[string]any{
			"model_type":    "Attribute",
			"name":          attrName,
			"parent_id":     cls.ID,
			"documentation": attrDoc,
		})
		if createdAttr.ParentID != cls.ID {
			t.Errorf("created Attribute parentId = %q, want %q", createdAttr.ParentID, cls.ID)
		}

		opName := "e2eOp_" + suffix
		opDoc := "Operation documentation " + suffix
		createdOp := callCreateElement(t, ctx, session, map[string]any{
			"model_type":    "Operation",
			"name":          opName,
			"parent_id":     cls.ID,
			"documentation": opDoc,
		})
		if createdOp.ParentID != cls.ID {
			t.Errorf("created Operation parentId = %q, want %q", createdOp.ParentID, cls.ID)
		}

		// Read back via vp_get_element with include_children=true and include_tagged_values=true.
		fetched := callGetElement(t, ctx, session, cls.ID, map[string]any{
			"include_children":      true,
			"include_tagged_values": true,
		})
		if fetched.Name != className {
			t.Errorf("fetched name = %q, want %q", fetched.Name, className)
		}
		if fetched.ModelType != "Class" {
			t.Errorf("fetched modelType = %q, want %q", fetched.ModelType, "Class")
		}
		if fetched.Documentation != classDoc {
			t.Errorf("fetched documentation = %q, want %q", fetched.Documentation, classDoc)
		}
		if !slices.Contains(fetched.Stereotypes, stereo1) || !slices.Contains(fetched.Stereotypes, stereo2) {
			t.Errorf("expected stereotypes %q and %q in %v", stereo1, stereo2, fetched.Stereotypes)
		}

		tagged := make(map[string]string, len(fetched.TaggedValues))
		for _, tv := range fetched.TaggedValues {
			tagged[tv.Name] = tv.Value
		}
		if tagged["e2e_domain"] != tagDomain {
			t.Errorf("tagged value e2e_domain = %q, want %q (all=%+v)", tagged["e2e_domain"], tagDomain, fetched.TaggedValues)
		}
		if tagged["e2e_token"] != suffix {
			t.Errorf("tagged value e2e_token = %q, want %q (all=%+v)", tagged["e2e_token"], suffix, fetched.TaggedValues)
		}

		if !slices.Contains(fetched.ChildIDs, createdAttr.ID) {
			t.Errorf("fetched childIds %v does not contain Attribute %q", fetched.ChildIDs, createdAttr.ID)
		}
		if !slices.Contains(fetched.ChildIDs, createdOp.ID) {
			t.Errorf("fetched childIds %v does not contain Operation %q", fetched.ChildIDs, createdOp.ID)
		}

		foundAttrChild := false
		foundOpChild := false
		for _, child := range fetched.Children {
			if child.ID == createdAttr.ID && child.Name == attrName && child.ModelType == "Attribute" {
				foundAttrChild = true
			}
			if child.ID == createdOp.ID && child.Name == opName && child.ModelType == "Operation" {
				foundOpChild = true
			}
		}
		if !foundAttrChild {
			t.Errorf("expected Attribute child (%q, %q) in fetched.Children %+v", createdAttr.ID, attrName, fetched.Children)
		}
		if !foundOpChild {
			t.Errorf("expected Operation child (%q, %q) in fetched.Children %+v", createdOp.ID, opName, fetched.Children)
		}

		// 5. Validation error: vp_delete_element with confirm=false must be rejected safely.
		res, err = session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_delete_element",
			Arguments: map[string]any{
				"element_id": cls.ID,
				"confirm":    false,
			},
		})
		delRejectMsg := assertControlledToolError(t, res, err, "vp_delete_element with confirm=false")
		if !strings.Contains(delRejectMsg, "confirm=true") {
			t.Errorf("expected confirm=false rejection to mention confirm=true, got: %s", delRejectMsg)
		}

		// Verify stdio session stays alive after unconfirmed delete error.
		assertHealthOK(t, ctx, session)

		// Delete temporary test element with confirm=true.
		delOut := callDeleteElement(t, ctx, session, cls.ID)
		clsDeleted = true
		if !delOut.Deleted || delOut.ID != cls.ID {
			t.Fatalf("unexpected deletion response: %+v", delOut)
		}
		if delOut.RemovedChildCount < 2 {
			t.Errorf("expected RemovedChildCount >= 2 (Attribute + Operation), got %d", delOut.RemovedChildCount)
		}
	})
}

func pickDiagramByType(diagrams []vpclient.DiagramSummary, diagramType string) (vpclient.DiagramSummary, bool) {
	for _, d := range diagrams {
		if d.Type == diagramType {
			return d, true
		}
	}
	return vpclient.DiagramSummary{}, false
}

func hasDiagramRef(refs []vpclient.DiagramRef, diagramID string) bool {
	for _, ref := range refs {
		if ref.ID == diagramID {
			return true
		}
	}
	return false
}

func hasRelationship(rels []vpclient.ModelRelationship, relID string) bool {
	for _, r := range rels {
		if r.ID == relID {
			return true
		}
	}
	return false
}

func callListDiagrams(t *testing.T, ctx context.Context, session *mcp.ClientSession) []vpclient.DiagramSummary {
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
		t.Fatalf("unmarshal vp_list_diagrams response: %v", err)
	}
	return out.Diagrams
}

func callCreateRelationship(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.CreatedRelationship {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_create_relationship",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_relationship failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_create_relationship returned error: %s", extractToolText(t, res))
	}
	var out vpclient.CreatedRelationship
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_create_relationship response: %v", err)
	}
	return &out
}

func callRemoveDiagramElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID, shapeID string) *vpclient.DiagramElementRemoval {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_remove_diagram_element",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"shape_id":   shapeID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_remove_diagram_element(%q, %q) failed: %v", diagramID, shapeID, err)
	}
	if res.IsError {
		t.Fatalf("vp_remove_diagram_element(%q, %q) returned error: %s", diagramID, shapeID, extractToolText(t, res))
	}
	var out vpclient.DiagramElementRemoval
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_remove_diagram_element(%q, %q) response: %v", diagramID, shapeID, err)
	}
	return &out
}

func assertControlledToolError(t *testing.T, res *mcp.CallToolResult, err error, desc string) string {
	t.Helper()
	if err != nil {
		t.Fatalf("%s: expected controlled MCP tool error, got protocol error: %v", desc, err)
	}
	if !res.IsError {
		t.Fatalf("%s: expected IsError=true, got success: %s", desc, extractToolText(t, res))
	}
	msg := extractToolText(t, res)
	if strings.TrimSpace(msg) == "" {
		t.Fatalf("%s: expected non-empty error message", desc)
	}
	lower := strings.ToLower(msg)
	if strings.Contains(msg, "500") || strings.Contains(lower, "internal server error") {
		t.Fatalf("%s: expected controlled validation/client error, not HTTP 500: %s", desc, msg)
	}
	return msg
}

func assertHealthOK(t *testing.T, ctx context.Context, session *mcp.ClientSession) {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
	if err != nil {
		t.Fatalf("vp_health failed (session may be broken): %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_health returned error: %s", extractToolText(t, res))
	}
	var health vpclient.HealthStatus
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &health); err != nil {
		t.Fatalf("unmarshal vp_health response: %v", err)
	}
	if health.Status != "ok" || !health.ProjectLoaded {
		t.Fatalf("expected healthy loaded project, got %+v", health)
	}
}

func pickClassCompatibleDiagram(diagrams []vpclient.DiagramSummary) (vpclient.DiagramSummary, bool) {
	for _, d := range diagrams {
		if d.Type == "ClassDiagram" {
			return d, true
		}
	}
	for _, d := range diagrams {
		if d.Type == "PackageDiagram" || d.Type == "ComponentDiagram" {
			return d, true
		}
	}
	return vpclient.DiagramSummary{}, false
}

func mustUniqueSuffix(t *testing.T) string {
	t.Helper()
	tok, err := randomHexToken(4)
	if err != nil {
		t.Fatalf("generate unique suffix: %v", err)
	}
	return tok
}

func callCreateElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.ElementDetails {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_create_element",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_element failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_create_element returned error: %s", extractToolText(t, res))
	}
	var out vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_create_element response: %v", err)
	}
	return &out
}

func callUpdateElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.ElementDetails {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_update_element",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_update_element failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_update_element returned error: %s", extractToolText(t, res))
	}
	var out vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_update_element response: %v", err)
	}
	return &out
}

func callGetElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, elementID string, extra map[string]any) *vpclient.ElementDetails {
	t.Helper()
	args := map[string]any{"element_id": elementID}
	for k, v := range extra {
		args[k] = v
	}
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_element(%q) failed: %v", elementID, err)
	}
	if res.IsError {
		t.Fatalf("vp_get_element(%q) returned error: %s", elementID, extractToolText(t, res))
	}
	var out vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_get_element(%q) response: %v", elementID, err)
	}
	return &out
}

func callAddNodeToDiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.Node {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_add_node_to_diagram",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_add_node_to_diagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_add_node_to_diagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.Node
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_add_node_to_diagram response: %v", err)
	}
	return &out
}

func callDeleteElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, elementID string) *vpclient.ElementDeletion {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_element",
		Arguments: map[string]any{
			"element_id": elementID,
			"confirm":    true,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_delete_element(%q) failed: %v", elementID, err)
	}
	if res.IsError {
		t.Fatalf("vp_delete_element(%q) returned error: %s", elementID, extractToolText(t, res))
	}
	var out vpclient.ElementDeletion
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_delete_element(%q) response: %v", elementID, err)
	}
	return &out
}

func bestEffortDeleteElement(t *testing.T, session *mcp.ClientSession, elementID string) {
	t.Helper()
	if strings.TrimSpace(elementID) == "" {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()
	_, _ = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_element",
		Arguments: map[string]any{
			"element_id": elementID,
			"confirm":    true,
		},
	})
}

func callDeleteDiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID string) *vpclient.DiagramDeletion {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_diagram",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"confirm":    true,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_delete_diagram(%q) failed: %v", diagramID, err)
	}
	if res.IsError {
		t.Fatalf("vp_delete_diagram(%q) returned error: %s", diagramID, extractToolText(t, res))
	}
	var out vpclient.DiagramDeletion
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_delete_diagram(%q) response: %v", diagramID, err)
	}
	return &out
}

func bestEffortDeleteDiagram(t *testing.T, session *mcp.ClientSession, diagramID string) {
	t.Helper()
	if strings.TrimSpace(diagramID) == "" {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()
	_, _ = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_delete_diagram",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"confirm":    true,
		},
	})
}
