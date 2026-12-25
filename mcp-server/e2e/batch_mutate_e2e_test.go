//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestBatchMutateE2E(t *testing.T) {
	requireBridgeOnline(t)
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// 1. dry_run: true validates a multi-step UML plan with zero mutations.
	t.Run("dry_run_validates_without_mutating", func(t *testing.T) {
		if testEnv.mode == "headless" {
			_ = callSaveProject(t, ctx, session)
		}
		before := callGetProjectInfo(t, ctx, session)

		res := callBatchMutate(t, ctx, session, map[string]any{
			"dry_run": true,
			"operations": []map[string]any{
				{
					"op":    "create_diagram",
					"alias": "d_dry",
					"params": map[string]any{
						"diagram_type": "ClassDiagram",
						"name":         "BatchDryRunDiagram",
					},
				},
				{
					"op":    "create_element",
					"alias": "c_dry",
					"params": map[string]any{
						"model_type": "Class",
						"name":       "BatchDryRunClass",
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_dry",
					"params": map[string]any{
						"diagram_id":       "$ref:d_dry",
						"model_element_id": "$ref:c_dry",
					},
				},
				{
					"op": "layout_diagram",
					"params": map[string]any{
						"diagram_id":  "$ref:d_dry",
						"layout_type": "auto",
					},
				},
			},
		})

		if !res.DryRun || !res.Validated || res.OperationCount != 4 || res.ExecutedCount != 0 {
			t.Fatalf("unexpected dry_run result: %+v", res)
		}
		if len(res.Aliases) != 0 || len(res.Results) != 0 {
			t.Fatalf("expected empty aliases and results on dry_run, got %+v", res)
		}

		after := callGetProjectInfo(t, ctx, session)
		if after.DiagramCount != before.DiagramCount || after.ModelElementCount != before.ModelElementCount {
			t.Fatalf("dry_run mutated project counts: before=%+v after=%+v", before, after)
		}
		if testEnv.mode == "headless" && after.Dirty {
			t.Errorf("expected project to remain clean after dry_run, got dirty=true")
		}
	})

	// 2. Validation-first zero-mutation check (invalid $ref and disallowed op at step 3).
	t.Run("validation_failure_at_step_3_leaves_zero_mutations", func(t *testing.T) {
		beforeInfo := callGetProjectInfo(t, ctx, session)
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})

		// 2a: invalid $ref at step 3
		resRef, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "d_fail",
						"params": map[string]any{
							"diagram_type": "ClassDiagram",
							"name":         "BatchInvalidRefDiag",
						},
					},
					{
						"op":    "create_element",
						"alias": "c_fail",
						"params": map[string]any{
							"model_type": "Class",
							"name":       "BatchInvalidRefClass",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "s_fail",
						"params": map[string]any{
							"diagram_id":       "$ref:d_fail",
							"model_element_id": "$ref:c_fail",
						},
					},
					{
						"op": "add_node_to_diagram",
						"params": map[string]any{
							"diagram_id":       "$ref:d_fail",
							"model_element_id": "$ref:nonexistent_alias",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("CallTool transport error: %v", err)
		}
		errText := extractToolText(t, resRef)
		if !resRef.IsError || !strings.Contains(errText, "400") || !strings.Contains(errText, "step_index=3") {
			t.Fatalf("expected 400 error referencing step_index=3, got isError=%v text=%s", resRef.IsError, errText)
		}

		// 2b: disallowed destructive op at step 3
		resDisallowed, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "d_fail2",
						"params": map[string]any{
							"diagram_type": "ClassDiagram",
							"name":         "BatchDisallowedDiag",
						},
					},
					{
						"op":    "create_element",
						"alias": "c_fail2",
						"params": map[string]any{
							"model_type": "Class",
							"name":       "BatchDisallowedClass",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "s_fail2",
						"params": map[string]any{
							"diagram_id":       "$ref:d_fail2",
							"model_element_id": "$ref:c_fail2",
						},
					},
					{
						"op": "delete_element",
						"params": map[string]any{
							"element_id": "$ref:c_fail2",
							"confirm":    true,
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("CallTool transport error: %v", err)
		}
		disallowedText := extractToolText(t, resDisallowed)
		if !resDisallowed.IsError || !strings.Contains(disallowedText, "400") || !strings.Contains(disallowedText, "step_index=3") {
			t.Fatalf("expected 400 error referencing step_index=3 for disallowed op, got isError=%v text=%s", resDisallowed.IsError, disallowedText)
		}

		afterInfo := callGetProjectInfo(t, ctx, session)
		afterOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterInfo.DiagramCount != beforeInfo.DiagramCount || afterInfo.ModelElementCount != beforeInfo.ModelElementCount {
			t.Fatalf("Phase 1 validation failure mutated project: before=%+v after=%+v", beforeInfo, afterInfo)
		}
		if afterOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Fatalf("Phase 1 validation failure created orphans: before=%d after=%d", beforeOrphans.OrphanCount, afterOrphans.OrphanCount)
		}
	})

	// 3. Full one-shot UML workflow in a single vp_batch_mutate call.
	t.Run("one_shot_uml_workflow", func(t *testing.T) {
		res := callBatchMutate(t, ctx, session, map[string]any{
			"operations": []map[string]any{
				{
					"op":    "create_diagram",
					"alias": "uml_diag",
					"params": map[string]any{
						"diagram_type": "ClassDiagram",
						"name":         "BatchUmlOrdersDiagram",
					},
				},
				{
					"op":    "create_element",
					"alias": "pkg",
					"params": map[string]any{
						"model_type": "Package",
						"name":       "BatchUmlOrdersPkg",
					},
				},
				{
					"op":    "create_element",
					"alias": "cls_order",
					"params": map[string]any{
						"model_type": "Class",
						"name":       "BatchOrder",
						"parent_id":  "$ref:pkg",
					},
				},
				{
					"op":    "create_element",
					"alias": "cls_money",
					"params": map[string]any{
						"model_type": "Class",
						"name":       "BatchMoney",
						"parent_id":  "$ref:pkg",
					},
				},
				{
					"op":    "create_element",
					"alias": "attr_amount",
					"params": map[string]any{
						"model_type": "Attribute",
						"name":       "totalAmount",
						"parent_id":  "$ref:cls_order",
						"attribute": map[string]any{
							"visibility": "private",
							"type_id":    "$ref:cls_money",
						},
					},
				},
				{
					"op":    "create_element",
					"alias": "op_calc",
					"params": map[string]any{
						"model_type": "Operation",
						"name":       "calculateTotal",
						"parent_id":  "$ref:cls_order",
						"operation": map[string]any{
							"visibility":     "public",
							"return_type_id": "$ref:cls_money",
						},
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "shape_pkg",
					"params": map[string]any{
						"diagram_id":       "$ref:uml_diag",
						"model_element_id": "$ref:pkg",
						"x":                40,
						"y":                40,
						"width":            560,
						"height":           320,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "shape_order",
					"params": map[string]any{
						"diagram_id":                "$ref:uml_diag",
						"model_element_id":          "$ref:cls_order",
						"parent_diagram_element_id": "$ref:shape_pkg",
						"x":                         80,
						"y":                         100,
						"width":                     180,
						"height":                    100,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "shape_money",
					"params": map[string]any{
						"diagram_id":                "$ref:uml_diag",
						"model_element_id":          "$ref:cls_money",
						"parent_diagram_element_id": "$ref:shape_pkg",
						"x":                         340,
						"y":                         100,
						"width":                     180,
						"height":                    100,
					},
				},
				{
					"op":    "create_relationship",
					"alias": "rel_assoc",
					"params": map[string]any{
						"relationship_type": "Association",
						"from_id":           "$ref:cls_order",
						"to_id":             "$ref:cls_money",
						"name":              "pricedIn",
						"diagram_id":        "$ref:uml_diag",
						"from_shape_id":     "$ref:shape_order",
						"to_shape_id":       "$ref:shape_money",
					},
				},
				{
					"op":    "create_traceability_link",
					"alias": "trace_link",
					"params": map[string]any{
						"source_id": "$ref:cls_order",
						"target_id": "$ref:cls_money",
						"kind":      "trace",
						"name":      "currency_trace",
					},
				},
				{
					"op": "layout_diagram",
					"params": map[string]any{
						"diagram_id":  "$ref:uml_diag",
						"layout_type": "auto",
					},
				},
			},
		})

		if res.DryRun || !res.Validated || res.OperationCount != 12 || res.ExecutedCount != 12 {
			t.Fatalf("unexpected UML batch result: %+v", res)
		}
		for _, expectedAlias := range []string{"uml_diag", "pkg", "cls_order", "cls_money", "attr_amount", "op_calc", "shape_pkg", "shape_order", "shape_money", "rel_assoc", "trace_link"} {
			if strings.TrimSpace(res.Aliases[expectedAlias]) == "" {
				t.Fatalf("missing alias %q in result aliases: %+v", expectedAlias, res.Aliases)
			}
		}

		// Verify diagram structure via vp_get_diagram
		graph := callGetDiagram(t, ctx, session, res.Aliases["uml_diag"])
		if len(graph.Nodes) < 3 {
			t.Fatalf("expected >= 3 nodes on UML diagram, got %d: %+v", len(graph.Nodes), graph.Nodes)
		}
		orderNode := mustFindNodeByID(t, graph, res.Aliases["shape_order"])
		if orderNode.ParentID != res.Aliases["shape_pkg"] {
			t.Errorf("expected shape_order parent=%s, got %s", res.Aliases["shape_pkg"], orderNode.ParentID)
		}
		if len(graph.Edges) < 1 {
			t.Fatalf("expected >= 1 Association edge on UML diagram, got %+v", graph.Edges)
		}

		// Verify traceability link via vp_get_traceability
		traceGraph := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": res.Aliases["cls_order"],
			"direction":  "downstream",
			"max_depth":  1,
		})
		if len(traceGraph.Links) != 1 || traceGraph.Links[0].Kind != "trace" || traceGraph.Links[0].RelationshipID != res.Aliases["trace_link"] {
			t.Fatalf("unexpected traceability graph after UML batch: %+v", traceGraph)
		}

		// Verify zero false-positive orphans for any element created in the UML batch
		audit := callFindOrphanElements(t, ctx, session, map[string]any{
			"root_element_id":    res.Aliases["pkg"],
			"include_duplicates": false,
		})
		if audit.OrphanCount != 0 {
			t.Fatalf("expected 0 orphans in UML batch package, got %d: %+v", audit.OrphanCount, audit.Orphans)
		}
	})

	// 4. Full one-shot BPMN 2.0 workflow (with Community Edition guard).
	t.Run("one_shot_bpmn_workflow", func(t *testing.T) {
		diagrams := callListDiagramsE2E(t, ctx, session)
		hasBpmn := false
		for _, d := range diagrams {
			if d.Type == "BusinessProcessDiagram" {
				hasBpmn = true
				break
			}
		}
		if !hasBpmn {
			t.Skip("skipping BPMN batch E2E: active VP edition/fixture does not support BusinessProcessDiagram")
		}

		res := callBatchMutate(t, ctx, session, map[string]any{
			"operations": []map[string]any{
				{
					"op":    "create_diagram",
					"alias": "bpmn_diag",
					"params": map[string]any{
						"diagram_type": "BusinessProcessDiagram",
						"name":         "BatchBpmnFulfillment",
					},
				},
				{
					"op":    "create_element",
					"alias": "pool",
					"params": map[string]any{
						"model_type": "Pool",
						"name":       "FulfillmentPool",
					},
				},
				{
					"op":    "create_element",
					"alias": "lane",
					"params": map[string]any{
						"model_type": "Lane",
						"name":       "WarehouseLane",
						"parent_id":  "$ref:pool",
					},
				},
				{
					"op":    "create_element",
					"alias": "ev_start",
					"params": map[string]any{
						"model_type": "StartEvent",
						"name":       "OrderReceived",
						"parent_id":  "$ref:lane",
					},
				},
				{
					"op":    "create_element",
					"alias": "task_pack",
					"params": map[string]any{
						"model_type": "Task",
						"name":       "PackItems",
						"parent_id":  "$ref:lane",
						"bpmn": map[string]any{
							"task_type": "user",
						},
					},
				},
				{
					"op":    "create_element",
					"alias": "ev_end",
					"params": map[string]any{
						"model_type": "EndEvent",
						"name":       "OrderShipped",
						"parent_id":  "$ref:lane",
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_pool",
					"params": map[string]any{
						"diagram_id":       "$ref:bpmn_diag",
						"model_element_id": "$ref:pool",
						"x":                40,
						"y":                40,
						"width":            720,
						"height":           240,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_lane",
					"params": map[string]any{
						"diagram_id":                "$ref:bpmn_diag",
						"model_element_id":          "$ref:lane",
						"parent_diagram_element_id": "$ref:s_pool",
						"x":                         70,
						"y":                         40,
						"width":                     690,
						"height":                    240,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_start",
					"params": map[string]any{
						"diagram_id":                "$ref:bpmn_diag",
						"model_element_id":          "$ref:ev_start",
						"parent_diagram_element_id": "$ref:s_lane",
						"x":                         110,
						"y":                         130,
						"width":                     36,
						"height":                    36,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_task",
					"params": map[string]any{
						"diagram_id":                "$ref:bpmn_diag",
						"model_element_id":          "$ref:task_pack",
						"parent_diagram_element_id": "$ref:s_lane",
						"x":                         240,
						"y":                         116,
						"width":                     140,
						"height":                    64,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "s_end",
					"params": map[string]any{
						"diagram_id":                "$ref:bpmn_diag",
						"model_element_id":          "$ref:ev_end",
						"parent_diagram_element_id": "$ref:s_lane",
						"x":                         480,
						"y":                         130,
						"width":                     36,
						"height":                    36,
					},
				},
				{
					"op":    "create_relationship",
					"alias": "sf1",
					"params": map[string]any{
						"relationship_type": "SequenceFlow",
						"from_id":           "$ref:ev_start",
						"to_id":             "$ref:task_pack",
						"diagram_id":        "$ref:bpmn_diag",
						"from_shape_id":     "$ref:s_start",
						"to_shape_id":       "$ref:s_task",
					},
				},
				{
					"op":    "create_relationship",
					"alias": "sf2",
					"params": map[string]any{
						"relationship_type": "SequenceFlow",
						"from_id":           "$ref:task_pack",
						"to_id":             "$ref:ev_end",
						"diagram_id":        "$ref:bpmn_diag",
						"from_shape_id":     "$ref:s_task",
						"to_shape_id":       "$ref:s_end",
					},
				},
				{
					"op": "layout_diagram",
					"params": map[string]any{
						"diagram_id":  "$ref:bpmn_diag",
						"layout_type": "auto",
					},
				},
			},
		})

		if res.ExecutedCount != 14 {
			t.Fatalf("expected 14 executed BPMN steps, got %+v", res)
		}

		// Verify BPMN diagram graph and PNG export
		graph := callGetDiagram(t, ctx, session, res.Aliases["bpmn_diag"])
		if len(graph.Nodes) < 5 || len(graph.Edges) < 2 {
			t.Fatalf("expected >= 5 nodes and >= 2 SequenceFlow edges on BPMN diagram, got nodes=%d edges=%d", len(graph.Nodes), len(graph.Edges))
		}
		taskNode := mustFindNodeByID(t, graph, res.Aliases["s_task"])
		if taskNode.Bpmn == nil || taskNode.Bpmn.TaskType != "user" {
			t.Errorf("expected task_pack BPMN taskType='user', got %+v", taskNode.Bpmn)
		}

		exportRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": res.Aliases["bpmn_diag"],
				"format":     "png",
			},
		})
		if err != nil || exportRes.IsError {
			t.Fatalf("vp_export_diagram_image failed for BPMN batch diagram: err=%v res=%v", err, exportRes)
		}
		hasImage := false
		for _, c := range exportRes.Content {
			if img, ok := c.(*mcp.ImageContent); ok && len(img.Data) > 0 {
				hasImage = true
			}
		}
		if !hasImage {
			t.Fatalf("expected non-empty PNG ImageContent from vp_export_diagram_image")
		}
	})

	// 5. Mid-batch runtime failure + reverse compensation check (ambiguous shape triggers 409 Conflict at step 6).
	t.Run("mid_batch_runtime_failure_rolls_back_cleanly", func(t *testing.T) {
		beforeInfo := callGetProjectInfo(t, ctx, session)
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})

		resFail, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "rb_diag",
						"params": map[string]any{
							"diagram_type": "ClassDiagram",
							"name":         "BatchRollbackTempDiag",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_a",
						"params": map[string]any{
							"model_type": "Class",
							"name":       "BatchRollbackClsA",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_b",
						"params": map[string]any{
							"model_type": "Class",
							"name":       "BatchRollbackClsB",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_a_view1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_diag",
							"model_element_id": "$ref:rb_a",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_a_view2",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_diag",
							"model_element_id": "$ref:rb_a",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_b_view1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_diag",
							"model_element_id": "$ref:rb_b",
						},
					},
					{
						// Deterministic Phase 2 conflict: rb_a has 2 shapes on rb_diag and from_shape_id is omitted.
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Association",
							"from_id":           "$ref:rb_a",
							"to_id":             "$ref:rb_b",
							"diagram_id":        "$ref:rb_diag",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("CallTool transport error: %v", err)
		}
		errText := extractToolText(t, resFail)
		if !resFail.IsError || !strings.Contains(errText, "409") || !strings.Contains(errText, "step_index=6") || !strings.Contains(errText, "rolled_back=true") {
			t.Fatalf("expected HTTP 409 at step_index=6 with rolled_back=true, got isError=%v text=%s", resFail.IsError, errText)
		}

		// Verify all created views, elements, and diagram were compensated cleanly.
		afterInfo := callGetProjectInfo(t, ctx, session)
		if afterInfo.DiagramCount != beforeInfo.DiagramCount {
			t.Errorf("diagram count changed after rollback: before=%d after=%d", beforeInfo.DiagramCount, afterInfo.DiagramCount)
		}
		searchA := callSearchElements(t, ctx, session, map[string]any{"q": "BatchRollbackClsA"})
		searchB := callSearchElements(t, ctx, session, map[string]any{"q": "BatchRollbackClsB"})
		if searchA.Total != 0 || searchB.Total != 0 {
			t.Errorf("expected rolled-back classes to be deleted, got A=%d B=%d", searchA.Total, searchB.Total)
		}
		afterOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Errorf("orphan count changed after rollback: before=%d after=%d orphans=%+v", beforeOrphans.OrphanCount, afterOrphans.OrphanCount, afterOrphans.Orphans)
		}
	})

	// 6. --read-only mode excludes vp_batch_mutate.
	t.Run("read_only_mode_excludes_batch_mutate", func(t *testing.T) {
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		if len(listRes.Tools) != 13 {
			t.Errorf("got %d tools in --read-only mode, want 13", len(listRes.Tools))
		}
		for _, tool := range listRes.Tools {
			if tool.Name == "vp_batch_mutate" {
				t.Errorf("vp_batch_mutate must NOT be registered in --read-only mode")
			}
		}
	})
}

func callBatchMutate(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.BatchMutateResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_batch_mutate",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_batch_mutate failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_batch_mutate returned error: %s", extractToolText(t, res))
	}
	var out vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_batch_mutate: %v", err)
	}
	return &out
}
