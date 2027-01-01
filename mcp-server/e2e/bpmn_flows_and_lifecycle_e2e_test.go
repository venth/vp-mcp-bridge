//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"encoding/xml"
	"math"
	"strconv"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestWrite_BpmnFlowsAndFullLifecycle(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)

	requireDiagramTypeSupportedE2E(t, ctx, "BusinessProcessDiagram")

	// Community Edition guard: BusinessProcessDiagram authoring requires Modeler/Standard Edition or higher.
	createDiagRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_diagram",
		Arguments: map[string]any{
			"diagram_type": "BusinessProcessDiagram",
			"name":         "E2E_BPMN_P6_Lifecycle_" + suffix,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_diagram failed: %v", err)
	}
	if createDiagRes.IsError {
		errText := extractToolText(t, createDiagRes)
		if isEditionUnsupportedErrorE2E(errText) {
			t.Skipf("skipping BPMN 2.0 write E2E test on Community Edition: %s", errText)
		}
		t.Fatalf("vp_create_diagram BusinessProcessDiagram failed: %s", errText)
	}
	var diagram vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, createDiagRes)), &diagram); err != nil {
		t.Fatalf("unmarshal create diagram response: %v", err)
	}

	countByModelType := func(modelType string) int {
		t.Helper()
		out := callSearchElements(t, ctx, session, map[string]any{
			"model_type": modelType,
			"limit":      200,
		})
		return out.Total
	}

	// -------------------------------------------------------------------------
	// 1. Populate Pools (white-box with nested Lanes + black-box Customer)
	// -------------------------------------------------------------------------
	orderPool := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Pool",
		"name":       "Order Processing " + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, orderPool.ID) })

	salesLane := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Lane",
		"name":       "Sales " + suffix,
		"parent_id":  orderPool.ID,
	})
	fulfillmentLane := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Lane",
		"name":       "Fulfillment " + suffix,
		"parent_id":  salesLane.ID,
	})

	customerPool := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Pool",
		"name":       "Customer " + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, customerPool.ID) })

	customerPoolShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       diagram.ID,
		"model_element_id": customerPool.ID,
		"x":                40,
		"y":                20,
		"width":            1040,
		"height":           100,
		"black_box":        true,
	})
	if customerPoolShape.Bpmn == nil || customerPoolShape.Bpmn.BlackBox == nil || !*customerPoolShape.Bpmn.BlackBox {
		t.Fatalf("expected black-box Customer pool shape, got: %+v", customerPoolShape.Bpmn)
	}

	orderPoolShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       diagram.ID,
		"model_element_id": orderPool.ID,
		"x":                40,
		"y":                160,
		"width":            1040,
		"height":           420,
	})
	salesLaneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          salesLane.ID,
		"parent_diagram_element_id": orderPoolShape.ID,
		"x":                         70,
		"y":                         160,
		"width":                     1010,
		"height":                    420,
	})
	fulfillmentLaneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          fulfillmentLane.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         100,
		"y":                         340,
		"width":                     980,
		"height":                    240,
	})

	// -------------------------------------------------------------------------
	// 2. Populate Events, Tasks, SubProcess, Boundary Event, Gateway, EndEvents
	// -------------------------------------------------------------------------
	startEv := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "StartEvent",
		"name":       "Order Received",
		"parent_id":  salesLane.ID,
		"bpmn": map[string]any{
			"event_trigger": "message",
		},
	})
	validateTask := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "Validate Order",
		"parent_id":  salesLane.ID,
		"bpmn": map[string]any{
			"task_type": "service",
		},
	})
	reviewTask := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "Manual Review",
		"parent_id":  salesLane.ID,
		"bpmn": map[string]any{
			"task_type": "user",
		},
	})
	slaBoundary := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "SLA Reminder",
		"bpmn": map[string]any{
			"event_trigger":  "timer",
			"interrupting":   false,
			"attached_to_id": validateTask.ID,
		},
	})
	approvalGw := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Gateway",
		"name":       "Approved?",
		"parent_id":  salesLane.ID,
		"bpmn": map[string]any{
			"gateway_type":      "exclusive",
			"gateway_direction": "diverging",
		},
	})
	fulfillSub := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "SubProcess",
		"name":       "Fulfill Order",
		"parent_id":  fulfillmentLane.ID,
		"bpmn": map[string]any{
			"sub_process_type": "embedded",
		},
	})
	doneEnd := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "EndEvent",
		"name":       "Order Completed",
		"parent_id":  fulfillmentLane.ID,
		"bpmn": map[string]any{
			"event_trigger": "none",
		},
	})
	abortEnd := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "EndEvent",
		"name":       "Order Aborted",
		"parent_id":  salesLane.ID,
		"bpmn": map[string]any{
			"event_trigger": "terminate",
		},
	})

	startShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          startEv.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         140, "y": 210, "width": 36, "height": 36,
	})
	validateShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          validateTask.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         240, "y": 195, "width": 140, "height": 64,
	})
	slaBoundaryShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          slaBoundary.ID,
		"parent_diagram_element_id": validateShape.ID,
		"x":                         350, "y": 245, "width": 30, "height": 30,
	})
	gwShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          approvalGw.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         450, "y": 205, "width": 44, "height": 44,
	})
	reviewShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          reviewTask.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         570, "y": 195, "width": 140, "height": 64,
	})
	fulfillShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          fulfillSub.ID,
		"parent_diagram_element_id": fulfillmentLaneShape.ID,
		"x":                         570, "y": 400, "width": 160, "height": 80,
		"collapsed": true,
	})
	doneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          doneEnd.ID,
		"parent_diagram_element_id": fulfillmentLaneShape.ID,
		"x":                         820, "y": 420, "width": 36, "height": 36,
	})
	abortShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          abortEnd.ID,
		"parent_diagram_element_id": salesLaneShape.ID,
		"x":                         820, "y": 210, "width": 36, "height": 36,
	})
	_ = slaBoundaryShape
	_ = reviewShape
	_ = fulfillShape
	_ = doneShape
	_ = abortShape

	// -------------------------------------------------------------------------
	// 3. Connect Process with SequenceFlows & Cross-Pool MessageFlow
	// -------------------------------------------------------------------------
	baseMessageCount := countByModelType("BPMessage")

	// Plain SequenceFlow
	sfPlain := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           startEv.ID,
		"to_id":             validateTask.ID,
		"diagram_id":        diagram.ID,
		"from_shape_id":     startShape.ID,
		"to_shape_id":       validateShape.ID,
	})
	if sfPlain.ModelType != "BPSequenceFlow" || sfPlain.ConnectorID == "" {
		t.Fatalf("unexpected plain SequenceFlow: %+v", sfPlain)
	}
	if sfPlain.Bpmn == nil || sfPlain.Bpmn.ConditionType != "none" || sfPlain.Bpmn.IsDefault == nil || *sfPlain.Bpmn.IsDefault {
		t.Fatalf("unexpected plain SequenceFlow bpmn: %+v", sfPlain.Bpmn)
	}

	_ = callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           validateTask.ID,
		"to_id":             approvalGw.ID,
		"diagram_id":        diagram.ID,
	})

	// Conditional SequenceFlow (inferred condition_type="expression")
	sfCond := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           approvalGw.ID,
		"to_id":             fulfillSub.ID,
		"name":              "approved",
		"diagram_id":        diagram.ID,
		"from_shape_id":     gwShape.ID,
		"bpmn": map[string]any{
			"condition_expression": "approved == true",
		},
	})
	if sfCond.Bpmn == nil || sfCond.Bpmn.ConditionType != "expression" || sfCond.Bpmn.ConditionExpression != "approved == true" {
		t.Fatalf("unexpected conditional SequenceFlow bpmn: %+v", sfCond.Bpmn)
	}

	// Default SequenceFlow
	sfDefault := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           approvalGw.ID,
		"to_id":             reviewTask.ID,
		"name":              "needs review",
		"diagram_id":        diagram.ID,
		"bpmn": map[string]any{
			"is_default": true,
		},
	})
	if sfDefault.Bpmn == nil || sfDefault.Bpmn.ConditionType != "default" || sfDefault.Bpmn.IsDefault == nil || !*sfDefault.Bpmn.IsDefault {
		t.Fatalf("unexpected default SequenceFlow bpmn: %+v", sfDefault.Bpmn)
	}

	// Remaining flow edges to complete the process graph
	_ = callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           fulfillSub.ID,
		"to_id":             doneEnd.ID,
		"diagram_id":        diagram.ID,
	})
	_ = callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           reviewTask.ID,
		"to_id":             abortEnd.ID,
		"diagram_id":        diagram.ID,
	})
	_ = callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           slaBoundary.ID,
		"to_id":             abortEnd.ID,
		"diagram_id":        diagram.ID,
	})

	// Cross-pool MessageFlow with IBPMessage
	mf := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "MessageFlow",
		"from_id":           customerPool.ID,
		"to_id":             startEv.ID,
		"name":              "Submit Order",
		"diagram_id":        diagram.ID,
		"from_shape_id":     customerPoolShape.ID,
		"to_shape_id":       startShape.ID,
		"bpmn": map[string]any{
			"message_name": "Order Request",
		},
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, mf.ID) })
	if mf.ModelType != "BPMessageFlow" || mf.ConnectorID == "" {
		t.Fatalf("unexpected MessageFlow: %+v", mf)
	}
	if mf.Bpmn == nil || mf.Bpmn.MessageName != "Order Request" || mf.Bpmn.MessageID == "" {
		t.Fatalf("unexpected MessageFlow bpmn: %+v", mf.Bpmn)
	}
	if got := countByModelType("BPMessage"); got != baseMessageCount+1 {
		t.Fatalf("BPMessage count after create = %d, want %d", got, baseMessageCount+1)
	}

	// -------------------------------------------------------------------------
	// 4. Mutate SequenceFlow & MessageFlow via vp_update_element (Orphan-Free)
	// -------------------------------------------------------------------------
	// Toggle conditional SequenceFlow -> is_default=true (clears expression)
	sfAsDefault := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": sfCond.ID,
		"bpmn": map[string]any{
			"is_default": true,
		},
	})
	if sfAsDefault.Bpmn == nil || sfAsDefault.Bpmn.ConditionType != "default" || sfAsDefault.Bpmn.ConditionExpression != "" || sfAsDefault.Bpmn.IsDefault == nil || !*sfAsDefault.Bpmn.IsDefault {
		t.Fatalf("expected sfCond switched to default with cleared expression, got: %+v", sfAsDefault.Bpmn)
	}

	// Back to condition_expression="priority == 1"
	sfPriority := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": sfCond.ID,
		"bpmn": map[string]any{
			"condition_expression": "priority == 1",
		},
	})
	if sfPriority.Bpmn == nil || sfPriority.Bpmn.ConditionType != "expression" || sfPriority.Bpmn.ConditionExpression != "priority == 1" || sfPriority.Bpmn.IsDefault == nil || *sfPriority.Bpmn.IsDefault {
		t.Fatalf("expected sfCond switched back to expression, got: %+v", sfPriority.Bpmn)
	}

	// Clear via condition_type="none"
	sfCleared := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": sfCond.ID,
		"bpmn": map[string]any{
			"condition_type": "none",
		},
	})
	if sfCleared.Bpmn == nil || sfCleared.Bpmn.ConditionType != "none" || sfCleared.Bpmn.ConditionExpression != "" {
		t.Fatalf("expected sfCond cleared to none, got: %+v", sfCleared.Bpmn)
	}

	// Restore expression for final read-back
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": sfCond.ID,
		"bpmn": map[string]any{
			"condition_expression": "approved == true",
		},
	})

	// Update MessageFlow message_name -> "Updated Request" (no orphan BPMessage)
	mfRenamed := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": mf.ID,
		"bpmn": map[string]any{
			"message_name": "Updated Request",
		},
	})
	if mfRenamed.Bpmn == nil || mfRenamed.Bpmn.MessageName != "Updated Request" {
		t.Fatalf("expected MessageFlow renamed to Updated Request, got: %+v", mfRenamed.Bpmn)
	}
	if got := countByModelType("BPMessage"); got != baseMessageCount+1 {
		t.Fatalf("BPMessage count after rename = %d, want %d (no orphans)", got, baseMessageCount+1)
	}

	// Clear MessageFlow message_name="" -> detach & delete IBPMessage (zero orphans!)
	mfCleared := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": mf.ID,
		"bpmn": map[string]any{
			"message_name": "",
		},
	})
	if mfCleared.Bpmn == nil || mfCleared.Bpmn.MessageName != "" || mfCleared.Bpmn.MessageID != "" {
		t.Fatalf("expected MessageFlow message cleared, got: %+v", mfCleared.Bpmn)
	}
	if got := countByModelType("BPMessage"); got != baseMessageCount {
		t.Fatalf("orphaned BPMessage detected after clear: got %d, want %d", got, baseMessageCount)
	}

	// Re-attach message_name for final read-back
	mfReattached := callUpdateElement(t, ctx, session, map[string]any{
		"element_id": mf.ID,
		"bpmn": map[string]any{
			"message_name": "Order Request",
		},
	})
	if mfReattached.Bpmn == nil || mfReattached.Bpmn.MessageName != "Order Request" {
		t.Fatalf("expected MessageFlow re-attached, got: %+v", mfReattached.Bpmn)
	}

	// -------------------------------------------------------------------------
	// 5. Layout, Full Read-Back, and PNG Export
	// -------------------------------------------------------------------------
	layoutRes := callLayoutDiagram(t, ctx, session, map[string]any{
		"diagram_id": diagram.ID,
	})
	if layoutRes.DiagramID != diagram.ID || layoutRes.ElementCount < 10 {
		t.Fatalf("unexpected layout result: %+v", layoutRes)
	}

	graph := callGetDiagram(t, ctx, session, diagram.ID)
	if len(graph.Nodes) < 12 {
		t.Fatalf("expected >= 12 nodes on BusinessProcessDiagram, got %d", len(graph.Nodes))
	}
	if len(graph.Edges) < 8 {
		t.Fatalf("expected >= 8 edges on BusinessProcessDiagram, got %d", len(graph.Edges))
	}

	var foundCondEdge, foundDefaultEdge, foundMsgEdge bool
	for _, edge := range graph.Edges {
		if edge.Bpmn == nil {
			continue
		}
		if edge.ModelElementID == sfCond.ID && edge.Bpmn.ConditionType == "expression" && edge.Bpmn.ConditionExpression == "approved == true" {
			foundCondEdge = true
		}
		if edge.ModelElementID == sfDefault.ID && edge.Bpmn.ConditionType == "default" && edge.Bpmn.IsDefault != nil && *edge.Bpmn.IsDefault {
			foundDefaultEdge = true
		}
		if edge.ModelElementID == mf.ID && edge.Bpmn.MessageName == "Order Request" {
			foundMsgEdge = true
		}
	}
	if !foundCondEdge || !foundDefaultEdge || !foundMsgEdge {
		t.Fatalf("missing expected BPMN edge summaries in vp_get_diagram: cond=%v default=%v msg=%v", foundCondEdge, foundDefaultEdge, foundMsgEdge)
	}

	sfReadBack := callGetElementFull(t, ctx, session, sfCond.ID)
	if sfReadBack.Bpmn == nil || sfReadBack.Bpmn.ConditionExpression != "approved == true" {
		t.Fatalf("unexpected sfCond vp_get_element read-back: %+v", sfReadBack.Bpmn)
	}
	mfReadBack := callGetElementFull(t, ctx, session, mf.ID)
	if mfReadBack.Bpmn == nil || mfReadBack.Bpmn.MessageName != "Order Request" {
		t.Fatalf("unexpected mf vp_get_element read-back: %+v", mfReadBack.Bpmn)
	}

	// Export PNG and verify valid PNG magic bytes
	exportRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": diagram.ID,
			"format":     "png",
		},
	})
	if err != nil || exportRes.IsError {
		t.Fatalf("vp_export_diagram_image failed: err=%v res=%v", err, exportRes)
	}
	var pngData []byte
	for _, c := range exportRes.Content {
		if img, ok := c.(*mcp.ImageContent); ok {
			pngData = img.Data
		}
	}
	pngMagic := []byte{0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}
	if len(pngData) < 8 || !bytes.HasPrefix(pngData, pngMagic) {
		t.Fatalf("expected valid PNG magic bytes, got %d bytes", len(pngData))
	}

	// -------------------------------------------------------------------------
	// 6. Negative Validations (400) & Read-Only Exclusion
	// -------------------------------------------------------------------------
	assertToolErr400 := func(name string, toolName string, args map[string]any) {
		t.Helper()
		res, callErr := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      toolName,
			Arguments: args,
		})
		if callErr != nil {
			t.Fatalf("%s: unexpected protocol error: %v", name, callErr)
		}
		if !res.IsError {
			t.Fatalf("%s: expected 400 tool error, got success: %s", name, extractToolText(t, res))
		}
		if !strings.Contains(extractToolText(t, res), "400") {
			t.Fatalf("%s: expected 400 in error text, got: %s", name, extractToolText(t, res))
		}
	}

	// SequenceFlow with Pool or Lane endpoint -> 400
	assertToolErr400("SequenceFlow with Pool", "vp_create_relationship", map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           orderPool.ID,
		"to_id":             validateTask.ID,
	})
	assertToolErr400("SequenceFlow with Lane", "vp_create_relationship", map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           validateTask.ID,
		"to_id":             salesLane.ID,
	})

	// MessageFlow with Gateway or Lane endpoint -> 400
	assertToolErr400("MessageFlow with Gateway", "vp_create_relationship", map[string]any{
		"relationship_type": "MessageFlow",
		"from_id":           approvalGw.ID,
		"to_id":             validateTask.ID,
	})
	assertToolErr400("MessageFlow with Lane", "vp_create_relationship", map[string]any{
		"relationship_type": "MessageFlow",
		"from_id":           customerPool.ID,
		"to_id":             salesLane.ID,
	})

	// Conflicting SequenceFlow condition/default -> 400
	assertToolErr400("SequenceFlow is_default + condition_expression", "vp_create_relationship", map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           approvalGw.ID,
		"to_id":             validateTask.ID,
		"bpmn": map[string]any{
			"is_default":           true,
			"condition_expression": "x",
		},
	})
	assertToolErr400("SequenceFlow expression with empty expression", "vp_create_relationship", map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           approvalGw.ID,
		"to_id":             validateTask.ID,
		"bpmn": map[string]any{
			"condition_type":       "expression",
			"condition_expression": "",
		},
	})

	// bpmn flow fields on UML Association -> 400
	clsA := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "E2E_FlowNegA_" + suffix})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, clsA.ID) })
	clsB := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "E2E_FlowNegB_" + suffix})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, clsB.ID) })
	assertToolErr400("UML Association with bpmn", "vp_create_relationship", map[string]any{
		"relationship_type": "Association",
		"from_id":           clsA.ID,
		"to_id":             clsB.ID,
		"bpmn": map[string]any{
			"is_default": true,
		},
	})

	// Read-only mode omits write tools
	roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
	t.Cleanup(roCleanup)
	roTools, err := roSession.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("read-only ListTools failed: %v", err)
	}
	for _, tool := range roTools.Tools {
		if tool.Name == "vp_create_relationship" || tool.Name == "vp_update_element" {
			t.Fatalf("write tool %q must not be registered in --read-only mode", tool.Name)
		}
	}
}

func TestWrite_BpmnAutoLayoutRefreshesStaleWaypoints(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	requireDiagramTypeSupportedE2E(t, ctx, "BusinessProcessDiagram")

	suffix := mustUniqueSuffix(t)
	createDiagRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_diagram",
		Arguments: map[string]any{
			"diagram_type": "BusinessProcessDiagram",
			"name":         "E2E_BPMN_AutoLayout_Waypoints_" + suffix,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_diagram failed: %v", err)
	}
	if createDiagRes.IsError {
		errText := extractToolText(t, createDiagRes)
		if isEditionUnsupportedErrorE2E(errText) {
			t.Skipf("skipping BPMN autoLayout waypoint E2E on unsupported edition: %s", errText)
		}
		t.Fatalf("vp_create_diagram BusinessProcessDiagram failed: %s", errText)
	}
	var diagram vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, createDiagRes)), &diagram); err != nil {
		t.Fatalf("unmarshal create diagram response: %v", err)
	}

	taskA := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "Stacked A " + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, taskA.ID) })
	taskB := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "Stacked B " + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, taskB.ID) })

	// Place both tasks stacked at identical (40, 40) pre-layout coordinates.
	shapeA := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       diagram.ID,
		"model_element_id": taskA.ID,
		"x":                40,
		"y":                40,
		"width":            120,
		"height":           60,
	})
	shapeB := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       diagram.ID,
		"model_element_id": taskB.ID,
		"x":                40,
		"y":                40,
		"width":            120,
		"height":           60,
	})

	callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "SequenceFlow",
		"from_id":           taskA.ID,
		"to_id":             taskB.ID,
		"diagram_id":        diagram.ID,
		"from_shape_id":     shapeA.ID,
		"to_shape_id":       shapeB.ID,
		"name":              "Flow A to B",
	})

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}

	beforeXml, err := client.ExportBpmnXML(ctx, diagram.ID, false)
	if err != nil {
		t.Fatalf("ExportBpmnXML before layout: %v", err)
	}
	beforeWaypoints := extractBpmnEdgeWaypoints(t, beforeXml.XML)
	t.Logf("Pre-layout BPMN edge waypoints: %+v", beforeWaypoints)

	// 1. Move Task B away from stacked (40, 40) via vp_update_diagram_element (which leaves
	// pre-existing waypoints stale at the old coordinates), then run vp_layout_diagram(auto).
	// BpmnConnectorGeometrySupport.ensureConnectorWaypoints must detect the detached endpoint
	// and recompute clean border-to-border waypoints matching the current bounds.
	updRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_diagram_element",
		Arguments: map[string]any{
			"diagram_id":         diagram.ID,
			"diagram_element_id": shapeB.ID,
			"x":                  340,
			"y":                  180,
		},
	})
	if err != nil || updRes.IsError {
		t.Fatalf("vp_update_diagram_element failed: err=%v res=%s", err, extractToolText(t, updRes))
	}

	autoRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_layout_diagram",
		Arguments: map[string]any{
			"diagram_id":  diagram.ID,
			"layout_type": "auto",
		},
	})
	if err != nil || autoRes.IsError {
		t.Fatalf("vp_layout_diagram(auto) failed: err=%v res=%s", err, extractToolText(t, autoRes))
	}

	assertWaypointsAligned := func(stage string) {
		t.Helper()
		graph, err := client.GetDiagram(ctx, diagram.ID, vpclient.GetDiagramOptions{IncludeBounds: true})
		if err != nil {
			t.Fatalf("%s: GetDiagram(includeBounds=true): %v", stage, err)
		}
		var boundsA, boundsB *vpclient.Bounds
		for i := range graph.Nodes {
			n := &graph.Nodes[i]
			if n.ID == shapeA.ID {
				boundsA = n.Bounds
			} else if n.ID == shapeB.ID {
				boundsB = n.Bounds
			}
		}
		if boundsA == nil || boundsB == nil {
			t.Fatalf("%s: missing bounds: A=%+v B=%+v", stage, boundsA, boundsB)
		}
		if boundsA.X == boundsB.X && boundsA.Y == boundsB.Y {
			t.Fatalf("%s: expected separated tasks, both still at (%d,%d)", stage, boundsA.X, boundsA.Y)
		}

		afterXml, err := client.ExportBpmnXML(ctx, diagram.ID, false)
		if err != nil {
			t.Fatalf("%s: ExportBpmnXML: %v", stage, err)
		}
		afterEdges := extractBpmnEdgeWaypoints(t, afterXml.XML)
		t.Logf("%s: A=%+v B=%+v waypoints=%+v", stage, *boundsA, *boundsB, afterEdges)
		if len(afterEdges) != 1 || len(afterEdges[0]) < 2 {
			t.Fatalf("%s: expected 1 BPMNEdge with >= 2 waypoints, got %+v", stage, afterEdges)
		}
		wps := afterEdges[0]
		const tol = 3.0
		first, last := wps[0], wps[len(wps)-1]
		if !pointNearShapeBorder(first[0], first[1], boundsA, tol) {
			t.Fatalf("%s: first waypoint (%.1f, %.1f) detached from Task A %+v (waypoints=%+v)",
				stage, first[0], first[1], *boundsA, wps)
		}
		if !pointNearShapeBorder(last[0], last[1], boundsB, tol) {
			t.Fatalf("%s: last waypoint (%.1f, %.1f) detached from Task B %+v (waypoints=%+v)",
				stage, last[0], last[1], *boundsB, wps)
		}
	}

	assertWaypointsAligned("after_move_and_auto_layout")

	// 2. Run openAndLayoutDiagram (hierarchical left_to_right) followed by auto layout so VP
	// relocates both shapes and re-routes the connector; confirm post-layout waypoints stay
	// aligned with the relocated shape bounds (not stale at (40, 40)).
	for _, tc := range []struct {
		stage string
		args  map[string]any
	}{
		{"after_hierarchical_ltr", map[string]any{"diagram_id": diagram.ID, "layout_type": "hierarchical", "orientation": "left_to_right"}},
		{"after_post_open_auto", map[string]any{"diagram_id": diagram.ID, "layout_type": "auto"}},
	} {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_layout_diagram",
			Arguments: tc.args,
		})
		if err != nil || res.IsError {
			t.Fatalf("%s: vp_layout_diagram failed: err=%v res=%s", tc.stage, err, extractToolText(t, res))
		}
		assertWaypointsAligned(tc.stage)
	}
}

func extractBpmnEdgeWaypoints(t *testing.T, xmlMarkup string) [][][2]float64 {
	t.Helper()
	dec := xml.NewDecoder(strings.NewReader(xmlMarkup))
	var edges [][][2]float64
	inEdge := false
	var current [][2]float64
	for {
		tok, err := dec.Token()
		if err != nil {
			break
		}
		switch el := tok.(type) {
		case xml.StartElement:
			switch el.Name.Local {
			case "BPMNEdge":
				inEdge = true
				current = nil
			case "waypoint":
				if inEdge {
					var x, y float64
					for _, a := range el.Attr {
						if a.Name.Local == "x" {
							x, _ = strconv.ParseFloat(a.Value, 64)
						} else if a.Name.Local == "y" {
							y, _ = strconv.ParseFloat(a.Value, 64)
						}
					}
					current = append(current, [2]float64{x, y})
				}
			}
		case xml.EndElement:
			if el.Name.Local == "BPMNEdge" && inEdge {
				edges = append(edges, current)
				inEdge = false
			}
		}
	}
	return edges
}

func pointNearShapeBorder(x, y float64, b *vpclient.Bounds, tol float64) bool {
	left := float64(b.X)
	top := float64(b.Y)
	right := float64(b.X + b.Width)
	bottom := float64(b.Y + b.Height)
	if x < left-tol || x > right+tol || y < top-tol || y > bottom+tol {
		return false
	}
	nearVertical := math.Abs(x-left) <= tol || math.Abs(x-right) <= tol
	nearHorizontal := math.Abs(y-top) <= tol || math.Abs(y-bottom) <= tol
	return nearVertical || nearHorizontal
}
