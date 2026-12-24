//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestWrite_BpmnContainersAndActivitiesRoundTrip(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)

	// Community Edition guard: BusinessProcessDiagram authoring requires Standard Edition or higher.
	createDiagRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_diagram",
		Arguments: map[string]any{
			"diagram_type": "BusinessProcessDiagram",
			"name":         "E2E_BPMN_P4_" + suffix,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_diagram failed: %v", err)
	}
	if createDiagRes.IsError {
		errText := extractToolText(t, createDiagRes)
		if strings.Contains(errText, "BusinessProcessDiagram is not supported") || strings.Contains(errText, "UnsupportedOperationException") {
			t.Skipf("skipping BPMN 2.0 write E2E test on Community Edition: %s", errText)
		}
		t.Fatalf("vp_create_diagram BusinessProcessDiagram failed: %s", errText)
	}
	var mainDiagram vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, createDiagRes)), &mainDiagram); err != nil {
		t.Fatalf("unmarshal create diagram response: %v", err)
	}
	if mainDiagram.Type != "BusinessProcessDiagram" {
		t.Fatalf("mainDiagram.Type = %q, want BusinessProcessDiagram", mainDiagram.Type)
	}

	// Helper to count repository elements of a given VP modelType for orphan checks.
	countByModelType := func(modelType string) int {
		t.Helper()
		res, callErr := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_search_elements",
			Arguments: map[string]any{
				"model_type": modelType,
				"limit":      200,
			},
		})
		if callErr != nil || res.IsError {
			t.Fatalf("vp_search_elements(%s) failed: err=%v res=%v", modelType, callErr, res)
		}
		var out vpclient.ElementSearchResult
		if unmarshalErr := json.Unmarshal([]byte(extractToolText(t, res)), &out); unmarshalErr != nil {
			t.Fatalf("unmarshal vp_search_elements(%s): %v", modelType, unmarshalErr)
		}
		return out.Total
	}

	// -------------------------------------------------------------------------
	// 1. Pools & Black-Box View Control
	// -------------------------------------------------------------------------
	whitePool := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Pool",
		"name":       "OrderOps_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, whitePool.ID) })
	if whitePool.ModelType != "BPPool" {
		t.Fatalf("whitePool.ModelType = %q, want BPPool", whitePool.ModelType)
	}

	blackPool := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "BPPool",
		"name":       "ExternalPartner_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, blackPool.ID) })

	whitePoolShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       mainDiagram.ID,
		"model_element_id": whitePool.ID,
		"x":                40,
		"y":                40,
		"width":            900,
		"height":           420,
		"black_box":        false,
	})
	blackPoolShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       mainDiagram.ID,
		"model_element_id": blackPool.ID,
		"x":                40,
		"y":                500,
		"width":            900,
		"height":           100,
		"black_box":        true,
	})

	graph := callGetDiagramWithOptions(t, ctx, session, mainDiagram.ID, false, false)
	blackPoolNode := mustFindNodeByID(t, graph, blackPoolShape.ID)
	if blackPoolNode.Bpmn == nil || blackPoolNode.Bpmn.BlackBox == nil || !*blackPoolNode.Bpmn.BlackBox {
		t.Fatalf("expected blackPool blackBox=true in vp_get_diagram, got %+v", blackPoolNode.Bpmn)
	}

	// Toggle black_box=false via vp_update_diagram_element (without bounds).
	toggledPool := callUpdateDiagramElement(t, ctx, session, map[string]any{
		"diagram_id":         mainDiagram.ID,
		"diagram_element_id": blackPoolShape.ID,
		"black_box":          false,
	})
	if toggledPool.Bpmn == nil || toggledPool.Bpmn.BlackBox == nil || *toggledPool.Bpmn.BlackBox {
		t.Fatalf("expected blackPool blackBox=false after toggle, got %+v", toggledPool.Bpmn)
	}
	graph = callGetDiagramWithOptions(t, ctx, session, mainDiagram.ID, false, false)
	blackPoolNode = mustFindNodeByID(t, graph, blackPoolShape.ID)
	if blackPoolNode.Bpmn == nil || blackPoolNode.Bpmn.BlackBox == nil || *blackPoolNode.Bpmn.BlackBox {
		t.Fatalf("expected blackPool blackBox=false in vp_get_diagram after toggle, got %+v", blackPoolNode.Bpmn)
	}

	// -------------------------------------------------------------------------
	// 2. Nested Lanes & Direct Container Placement
	// -------------------------------------------------------------------------
	topLane := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Lane",
		"name":       "Operations_" + suffix,
		"parent_id":  whitePool.ID,
	})
	nestedLane := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "BPLane",
		"name":       "Payments_" + suffix,
		"parent_id":  topLane.ID,
	})

	topLaneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          topLane.ID,
		"parent_diagram_element_id": whitePoolShape.ID,
		"x":                         70,
		"y":                         40,
		"width":                     870,
		"height":                    420,
	})
	nestedLaneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          nestedLane.ID,
		"parent_diagram_element_id": topLaneShape.ID,
		"x":                         100,
		"y":                         40,
		"width":                     840,
		"height":                    420,
	})

	nestedLaneDetails := callGetElement(t, ctx, session, nestedLane.ID, nil)
	if nestedLaneDetails.Bpmn == nil || nestedLaneDetails.Bpmn.PoolID != whitePool.ID || nestedLaneDetails.Bpmn.ParentLaneID != topLane.ID {
		t.Fatalf("unexpected nestedLane bpmn ancestry: %+v (want poolId=%s parentLaneId=%s)", nestedLaneDetails.Bpmn, whitePool.ID, topLane.ID)
	}

	// -------------------------------------------------------------------------
	// 3. Typed Tasks + Orphan-Free Updates
	// -------------------------------------------------------------------------
	baseServiceCount := countByModelType("BPServiceTask")
	baseUserCount := countByModelType("BPUserTask")
	baseMiCount := countByModelType("BPLoopMultiInstance")
	baseStdCount := countByModelType("BPLoopStandard")
	baseParCount := countByModelType("BPMIOrderingParallel")

	task := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "ChargeCard_" + suffix,
		"parent_id":  nestedLane.ID,
		"bpmn": map[string]any{
			"task_type":           "service",
			"loop_type":           "mi_parallel",
			"is_for_compensation": true,
		},
	})
	taskShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          task.ID,
		"parent_diagram_element_id": nestedLaneShape.ID,
		"x":                         140,
		"y":                         90,
		"width":                     140,
		"height":                    60,
	})

	graph = callGetDiagramWithOptions(t, ctx, session, mainDiagram.ID, false, false)
	topLaneNode := mustFindNodeByID(t, graph, topLaneShape.ID)
	nestedLaneNode := mustFindNodeByID(t, graph, nestedLaneShape.ID)
	taskNode := mustFindNodeByID(t, graph, taskShape.ID)
	if topLaneNode.ParentID != whitePoolShape.ID {
		t.Errorf("topLane.ParentID = %q, want %q", topLaneNode.ParentID, whitePoolShape.ID)
	}
	if nestedLaneNode.ParentID != topLaneShape.ID {
		t.Errorf("nestedLane.ParentID = %q, want %q", nestedLaneNode.ParentID, topLaneShape.ID)
	}
	if taskNode.ParentID != nestedLaneShape.ID {
		t.Errorf("task.ParentID = %q, want %q", taskNode.ParentID, nestedLaneShape.ID)
	}
	if taskNode.Bpmn == nil || taskNode.Bpmn.TaskType != "service" || taskNode.Bpmn.LoopType != "mi_parallel" || taskNode.Bpmn.IsForCompensation == nil || !*taskNode.Bpmn.IsForCompensation {
		t.Fatalf("unexpected task diagram bpmn summary: %+v", taskNode.Bpmn)
	}

	taskDetails := callGetElement(t, ctx, session, task.ID, nil)
	if taskDetails.Bpmn == nil || taskDetails.Bpmn.TaskType != "service" || taskDetails.Bpmn.LoopType != "mi_parallel" || taskDetails.Bpmn.IsForCompensation == nil || !*taskDetails.Bpmn.IsForCompensation {
		t.Fatalf("unexpected task element bpmn details: %+v", taskDetails.Bpmn)
	}

	// Update Task: service+mi_parallel+comp=true -> user+standard+comp=false
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": task.ID,
		"bpmn": map[string]any{
			"task_type":           "user",
			"loop_type":           "standard",
			"is_for_compensation": false,
		},
	})
	taskDetails = callGetElement(t, ctx, session, task.ID, nil)
	if taskDetails.Bpmn == nil || taskDetails.Bpmn.TaskType != "user" || taskDetails.Bpmn.LoopType != "standard" || taskDetails.Bpmn.IsForCompensation == nil || *taskDetails.Bpmn.IsForCompensation {
		t.Fatalf("unexpected task details after update: %+v", taskDetails.Bpmn)
	}

	// Clear Task: none+none and assert zero orphaned sub-elements.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": task.ID,
		"bpmn": map[string]any{
			"task_type": "none",
			"loop_type": "none",
		},
	})
	taskDetails = callGetElement(t, ctx, session, task.ID, nil)
	if taskDetails.Bpmn == nil || taskDetails.Bpmn.TaskType != "none" || taskDetails.Bpmn.LoopType != "none" {
		t.Fatalf("unexpected task details after clear: %+v", taskDetails.Bpmn)
	}
	if got := countByModelType("BPServiceTask"); got != baseServiceCount {
		t.Errorf("orphan BPServiceTask detected: got %d, baseline %d", got, baseServiceCount)
	}
	if got := countByModelType("BPUserTask"); got != baseUserCount {
		t.Errorf("orphan BPUserTask detected: got %d, baseline %d", got, baseUserCount)
	}
	if got := countByModelType("BPLoopMultiInstance"); got != baseMiCount {
		t.Errorf("orphan BPLoopMultiInstance detected: got %d, baseline %d", got, baseMiCount)
	}
	if got := countByModelType("BPLoopStandard"); got != baseStdCount {
		t.Errorf("orphan BPLoopStandard detected: got %d, baseline %d", got, baseStdCount)
	}
	if got := countByModelType("BPMIOrderingParallel"); got != baseParCount {
		t.Errorf("orphan BPMIOrderingParallel detected: got %d, baseline %d", got, baseParCount)
	}

	// -------------------------------------------------------------------------
	// 4. SubProcess + Collapsed Toggle + Nested Task + Sub-Diagram Drill-Down
	// -------------------------------------------------------------------------
	baseAdHocCount := countByModelType("BPAdHocSubProcess")

	subProcess := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "SubProcess",
		"name":       "FulfillOrder_" + suffix,
		"parent_id":  nestedLane.ID,
		"bpmn": map[string]any{
			"sub_process_type":   "embedded",
			"ad_hoc":             true,
			"triggered_by_event": false,
			"is_transaction":     true,
		},
	})
	subProcessShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          subProcess.ID,
		"parent_diagram_element_id": nestedLaneShape.ID,
		"x":                         340,
		"y":                         80,
		"width":                     340,
		"height":                    220,
		"collapsed":                 false,
	})

	nestedTask := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "BPTask",
		"name":       "PackItem_" + suffix,
		"parent_id":  subProcess.ID,
		"bpmn": map[string]any{
			"task_type": "manual",
		},
	})
	nestedTaskShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          nestedTask.ID,
		"parent_diagram_element_id": subProcessShape.ID,
		"x":                         380,
		"y":                         140,
		"width":                     130,
		"height":                    55,
	})

	graph = callGetDiagramWithOptions(t, ctx, session, mainDiagram.ID, false, false)
	nestedTaskNode := mustFindNodeByID(t, graph, nestedTaskShape.ID)
	if nestedTaskNode.ParentID != subProcessShape.ID {
		t.Errorf("nestedTask.ParentID = %q, want %q", nestedTaskNode.ParentID, subProcessShape.ID)
	}

	// Toggle collapsed=true via vp_update_diagram_element.
	_ = callUpdateDiagramElement(t, ctx, session, map[string]any{
		"diagram_id":         mainDiagram.ID,
		"diagram_element_id": subProcessShape.ID,
		"collapsed":          true,
	})
	graph = callGetDiagramWithOptions(t, ctx, session, mainDiagram.ID, false, false)
	spNode := mustFindNodeByID(t, graph, subProcessShape.ID)
	if spNode.Bpmn == nil || spNode.Bpmn.Collapsed == nil || !*spNode.Bpmn.Collapsed {
		t.Fatalf("expected subProcess collapsed=true in vp_get_diagram, got %+v", spNode.Bpmn)
	}

	// Update SubProcess: clear ad_hoc=false and is_transaction=false.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": subProcess.ID,
		"bpmn": map[string]any{
			"ad_hoc":         false,
			"is_transaction": false,
		},
	})
	spDetails := callGetElement(t, ctx, session, subProcess.ID, nil)
	if spDetails.Bpmn == nil || spDetails.Bpmn.AdHoc == nil || *spDetails.Bpmn.AdHoc || spDetails.Bpmn.IsTransaction == nil || *spDetails.Bpmn.IsTransaction {
		t.Fatalf("expected adHoc=false and isTransaction=false after update, got %+v", spDetails.Bpmn)
	}
	if got := countByModelType("BPAdHocSubProcess"); got != baseAdHocCount {
		t.Errorf("orphan BPAdHocSubProcess detected: got %d, baseline %d", got, baseAdHocCount)
	}

	// Link drill-down sub-diagram to SubProcess.
	subDiagram := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type": "BusinessProcessDiagram",
		"name":         "E2E_BPMN_P4_Sub_" + suffix,
	})
	_ = callLinkSubdiagram(t, ctx, session, map[string]any{
		"element_id": subProcess.ID,
		"diagram_id": subDiagram.ID,
	})
	spDetails = callGetElement(t, ctx, session, subProcess.ID, nil)
	foundSubDiag := false
	for _, sd := range spDetails.SubDiagrams {
		if sd.ID == subDiagram.ID {
			foundSubDiag = true
			break
		}
	}
	if !foundSubDiag {
		t.Fatalf("expected subDiagram %s in subProcess.SubDiagrams, got %+v", subDiagram.ID, spDetails.SubDiagrams)
	}

	// -------------------------------------------------------------------------
	// 5. Negative & Read-Only Checks
	// -------------------------------------------------------------------------
	expectToolError := func(name string, args map[string]any, wantSubstr string) {
		t.Helper()
		res, callErr := session.CallTool(ctx, &mcp.CallToolParams{Name: name, Arguments: args})
		if callErr != nil {
			t.Fatalf("CallTool %s transport error: %v", name, callErr)
		}
		if !res.IsError {
			t.Fatalf("expected tool error for %s(%+v), got success: %s", name, args, extractToolText(t, res))
		}
		errText := extractToolText(t, res)
		if !strings.Contains(errText, wantSubstr) {
			t.Errorf("tool %s error = %q, want substring %q", name, errText, wantSubstr)
		}
	}

	// BPLane without parent_id -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "BPLane",
		"name":       "OrphanLane_" + suffix,
	}, "400")

	// bpmn on BPPool -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "BPPool",
		"name":       "BadPool_" + suffix,
		"bpmn":       map[string]any{"task_type": "service"},
	}, "400")

	// bpmn on UML Class -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "Class",
		"name":       "BadClass_" + suffix,
		"bpmn":       map[string]any{"task_type": "service"},
	}, "400")

	// collapsed on BPTask shape -> 400
	expectToolError("vp_update_diagram_element", map[string]any{
		"diagram_id":         mainDiagram.ID,
		"diagram_element_id": taskShape.ID,
		"collapsed":          true,
	}, "400")

	// black_box on BPTask shape -> 400
	expectToolError("vp_update_diagram_element", map[string]any{
		"diagram_id":         mainDiagram.ID,
		"diagram_element_id": taskShape.ID,
		"black_box":          true,
	}, "400")

	// missing parent_diagram_element_id -> 404
	expectToolError("vp_add_node_to_diagram", map[string]any{
		"diagram_id":                mainDiagram.ID,
		"model_element_id":          task.ID,
		"parent_diagram_element_id": "nonexistent_parent_shape_id",
	}, "404")

	// Read-only session must omit all write tools.
	roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer roCleanup()
	roTools, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools in --read-only failed: %v", err)
	}
	for _, tool := range roTools.Tools {
		switch tool.Name {
		case "vp_create_element", "vp_update_element", "vp_add_node_to_diagram", "vp_update_diagram_element":
			t.Errorf("write tool %q must not be registered in --read-only mode", tool.Name)
		}
	}

	// -------------------------------------------------------------------------
	// 6. Visual Sanity (PNG Export)
	// -------------------------------------------------------------------------
	exportRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": mainDiagram.ID,
			"format":     "png",
		},
	})
	if err != nil || exportRes.IsError {
		t.Fatalf("vp_export_diagram_image failed: err=%v res=%v", err, exportRes)
	}
	var pngData []byte
	for _, content := range exportRes.Content {
		if img, ok := content.(*mcp.ImageContent); ok && img.MIMEType == "image/png" {
			pngData = img.Data
			break
		}
	}
	pngMagic := []byte{0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'}
	if len(pngData) < len(pngMagic) || !bytes.Equal(pngData[:len(pngMagic)], pngMagic) {
		t.Fatalf("exported diagram is not valid PNG (len=%d)", len(pngData))
	}
}

func mustFindNodeByID(t *testing.T, graph *vpclient.DiagramGraph, shapeID string) vpclient.Node {
	t.Helper()
	for _, n := range graph.Nodes {
		if n.ID == shapeID {
			return n
		}
	}
	t.Fatalf("shape %q not found in diagram %s; nodes=%+v", shapeID, graph.ID, graph.Nodes)
	return vpclient.Node{}
}
