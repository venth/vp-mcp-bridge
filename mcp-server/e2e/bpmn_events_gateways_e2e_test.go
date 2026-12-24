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

func TestWrite_BpmnEventsAndGatewaysRoundTrip(t *testing.T) {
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
			"name":         "E2E_BPMN_P5_" + suffix,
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
	var diagram vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, createDiagRes)), &diagram); err != nil {
		t.Fatalf("unmarshal create diagram response: %v", err)
	}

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

	// Set up Pool & Lane container
	pool := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Pool",
		"name":       "OrderFlow_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, pool.ID) })

	lane := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Lane",
		"name":       "Fulfillment_" + suffix,
		"parent_id":  pool.ID,
	})

	poolShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       diagram.ID,
		"model_element_id": pool.ID,
		"x":                40,
		"y":                40,
		"width":            920,
		"height":           360,
	})
	laneShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          lane.ID,
		"parent_diagram_element_id": poolShape.ID,
		"x":                         70,
		"y":                         40,
		"width":                     890,
		"height":                    360,
	})

	// -------------------------------------------------------------------------
	// 1. StartEvent Round-Trip & Orphan-Free Trigger Swap
	// -------------------------------------------------------------------------
	baseMsgTrigger := countByModelType("BPMessageTrigger")
	baseRuleTrigger := countByModelType("BPRuleTrigger")

	startEvent := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "StartEvent",
		"name":       "OrderReceived_" + suffix,
		"parent_id":  lane.ID,
		"bpmn": map[string]any{
			"event_trigger": "message",
			"interrupting":  false,
		},
	})
	if startEvent.ModelType != "BPStartEvent" {
		t.Fatalf("startEvent.ModelType = %q, want BPStartEvent", startEvent.ModelType)
	}
	startShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          startEvent.ID,
		"parent_diagram_element_id": laneShape.ID,
		"x":                         110,
		"y":                         140,
		"width":                     32,
		"height":                    32,
	})

	graph := callGetDiagramWithOptions(t, ctx, session, diagram.ID, false, false)
	startNode := mustFindNodeByID(t, graph, startShape.ID)
	if startNode.Bpmn == nil || startNode.Bpmn.EventPosition != "start" || startNode.Bpmn.EventTrigger != "message" || startNode.Bpmn.Interrupting == nil || *startNode.Bpmn.Interrupting {
		t.Fatalf("unexpected startEvent diagram summary: %+v", startNode.Bpmn)
	}
	startDetails := callGetElement(t, ctx, session, startEvent.ID, nil)
	if startDetails.Bpmn == nil || startDetails.Bpmn.EventTrigger != "message" || startDetails.Bpmn.Interrupting == nil || *startDetails.Bpmn.Interrupting {
		t.Fatalf("unexpected startEvent details: %+v", startDetails.Bpmn)
	}

	// Update interrupting=true in-place without passing event_trigger
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": startEvent.ID,
		"bpmn": map[string]any{
			"interrupting": true,
		},
	})
	startDetails = callGetElement(t, ctx, session, startEvent.ID, nil)
	if startDetails.Bpmn == nil || startDetails.Bpmn.EventTrigger != "message" || startDetails.Bpmn.Interrupting == nil || !*startDetails.Bpmn.Interrupting {
		t.Fatalf("expected interrupting=true after in-place update, got %+v", startDetails.Bpmn)
	}

	// Swap trigger to conditional (IBPRuleTrigger), then clear to none
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": startEvent.ID,
		"bpmn": map[string]any{
			"event_trigger": "conditional",
		},
	})
	startDetails = callGetElement(t, ctx, session, startEvent.ID, nil)
	if startDetails.Bpmn == nil || startDetails.Bpmn.EventTrigger != "conditional" {
		t.Fatalf("expected eventTrigger=conditional, got %+v", startDetails.Bpmn)
	}

	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": startEvent.ID,
		"bpmn": map[string]any{
			"event_trigger": "none",
		},
	})
	startDetails = callGetElement(t, ctx, session, startEvent.ID, nil)
	if startDetails.Bpmn == nil || startDetails.Bpmn.EventTrigger != "none" {
		t.Fatalf("expected eventTrigger=none after clear, got %+v", startDetails.Bpmn)
	}
	if got := countByModelType("BPMessageTrigger"); got != baseMsgTrigger {
		t.Errorf("orphan BPMessageTrigger detected: got %d, baseline %d", got, baseMsgTrigger)
	}
	if got := countByModelType("BPRuleTrigger"); got != baseRuleTrigger {
		t.Errorf("orphan BPRuleTrigger detected: got %d, baseline %d", got, baseRuleTrigger)
	}

	// -------------------------------------------------------------------------
	// 2. IntermediateEvent (Catching/Throwing) & Boundary Event Lifecycle
	// -------------------------------------------------------------------------
	standaloneEv := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "BroadcastSignal_" + suffix,
		"parent_id":  lane.ID,
		"bpmn": map[string]any{
			"event_trigger": "signal",
			"throwing":      true,
		},
	})
	standaloneEvShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          standaloneEv.ID,
		"parent_diagram_element_id": laneShape.ID,
		"x":                         200,
		"y":                         140,
		"width":                     32,
		"height":                    32,
	})
	graph = callGetDiagramWithOptions(t, ctx, session, diagram.ID, false, false)
	standaloneNode := mustFindNodeByID(t, graph, standaloneEvShape.ID)
	if standaloneNode.Bpmn == nil || standaloneNode.Bpmn.EventTrigger != "signal" || standaloneNode.Bpmn.Throwing == nil || !*standaloneNode.Bpmn.Throwing {
		t.Fatalf("expected standalone signal throwing=true, got %+v", standaloneNode.Bpmn)
	}

	// Flip throwing=false in-place
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": standaloneEv.ID,
		"bpmn": map[string]any{
			"throwing": false,
		},
	})
	standaloneDetails := callGetElement(t, ctx, session, standaloneEv.ID, nil)
	if standaloneDetails.Bpmn == nil || standaloneDetails.Bpmn.Throwing == nil || *standaloneDetails.Bpmn.Throwing {
		t.Fatalf("expected standalone signal throwing=false after flip, got %+v", standaloneDetails.Bpmn)
	}

	// Create Task and attach Boundary Timer IntermediateEvent
	task := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Task",
		"name":       "ProcessPayment_" + suffix,
		"parent_id":  lane.ID,
		"bpmn": map[string]any{
			"task_type": "service",
		},
	})
	taskShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          task.ID,
		"parent_diagram_element_id": laneShape.ID,
		"x":                         300,
		"y":                         120,
		"width":                     140,
		"height":                    70,
	})

	boundaryEv := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "SLATimeout_" + suffix,
		"bpmn": map[string]any{
			"event_trigger":  "timer",
			"interrupting":   false,
			"attached_to_id": task.ID,
		},
	})
	boundaryShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          boundaryEv.ID,
		"parent_diagram_element_id": taskShape.ID,
		"x":                         410,
		"y":                         175,
		"width":                     28,
		"height":                    28,
	})

	graph = callGetDiagramWithOptions(t, ctx, session, diagram.ID, false, false)
	boundaryNode := mustFindNodeByID(t, graph, boundaryShape.ID)
	if boundaryNode.ParentID != taskShape.ID {
		t.Errorf("boundaryNode.ParentID = %q, want %q", boundaryNode.ParentID, taskShape.ID)
	}
	if boundaryNode.Bpmn == nil || boundaryNode.Bpmn.AttachedToID != task.ID || boundaryNode.Bpmn.EventTrigger != "timer" || boundaryNode.Bpmn.Interrupting == nil || *boundaryNode.Bpmn.Interrupting {
		t.Fatalf("unexpected boundaryNode bpmn summary: %+v", boundaryNode.Bpmn)
	}
	boundaryDetails := callGetElement(t, ctx, session, boundaryEv.ID, nil)
	if boundaryDetails.Bpmn == nil || boundaryDetails.Bpmn.AttachedToID != task.ID || boundaryDetails.Bpmn.EventTrigger != "timer" || boundaryDetails.Bpmn.Interrupting == nil || *boundaryDetails.Bpmn.Interrupting {
		t.Fatalf("unexpected boundaryDetails bpmn: %+v", boundaryDetails.Bpmn)
	}

	// Detach Boundary Event with attached_to_id: "" and verify it stays intact & readable
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": boundaryEv.ID,
		"bpmn": map[string]any{
			"attached_to_id": "",
		},
	})
	detachedDetails := callGetElement(t, ctx, session, boundaryEv.ID, nil)
	if detachedDetails.ID != boundaryEv.ID {
		t.Fatalf("detached event ID mismatch: got %q, want %q", detachedDetails.ID, boundaryEv.ID)
	}
	if detachedDetails.Bpmn == nil || detachedDetails.Bpmn.AttachedToID != "" {
		t.Fatalf("expected empty attachedToId after detach, got %+v", detachedDetails.Bpmn)
	}

	// -------------------------------------------------------------------------
	// 3. EndEvent Round-Trip & Orphan-Free Result Swap
	// -------------------------------------------------------------------------
	baseTermResult := countByModelType("BPTerminateResult")
	baseErrResult := countByModelType("BPErrorResult")

	endEvent := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "EndEvent",
		"name":       "OrderAborted_" + suffix,
		"parent_id":  lane.ID,
		"bpmn": map[string]any{
			"event_trigger": "terminate",
		},
	})
	_ = callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          endEvent.ID,
		"parent_diagram_element_id": laneShape.ID,
		"x":                         760,
		"y":                         140,
		"width":                     32,
		"height":                    32,
	})
	endDetails := callGetElement(t, ctx, session, endEvent.ID, nil)
	if endDetails.Bpmn == nil || endDetails.Bpmn.EventPosition != "end" || endDetails.Bpmn.EventTrigger != "terminate" || endDetails.Bpmn.Throwing == nil || !*endDetails.Bpmn.Throwing {
		t.Fatalf("unexpected endEvent details: %+v", endDetails.Bpmn)
	}

	// Swap terminate -> error -> none
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": endEvent.ID,
		"bpmn": map[string]any{
			"event_trigger": "error",
		},
	})
	endDetails = callGetElement(t, ctx, session, endEvent.ID, nil)
	if endDetails.Bpmn == nil || endDetails.Bpmn.EventTrigger != "error" {
		t.Fatalf("expected endEvent error result, got %+v", endDetails.Bpmn)
	}

	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": endEvent.ID,
		"bpmn": map[string]any{
			"event_trigger": "none",
		},
	})
	endDetails = callGetElement(t, ctx, session, endEvent.ID, nil)
	if endDetails.Bpmn == nil || endDetails.Bpmn.EventTrigger != "none" {
		t.Fatalf("expected endEvent none result after clear, got %+v", endDetails.Bpmn)
	}
	if got := countByModelType("BPTerminateResult"); got != baseTermResult {
		t.Errorf("orphan BPTerminateResult detected: got %d, baseline %d", got, baseTermResult)
	}
	if got := countByModelType("BPErrorResult"); got != baseErrResult {
		t.Errorf("orphan BPErrorResult detected: got %d, baseline %d", got, baseErrResult)
	}

	// -------------------------------------------------------------------------
	// 4. Gateway Round-Trip & Orphan-Free Type Swap
	// -------------------------------------------------------------------------
	baseXorGw := countByModelType("BPGatewayDataBasedXOR")
	baseAndGw := countByModelType("BPGatewayAND")
	baseEbGw := countByModelType("BPGatewayEventBasedXOR")

	gw := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Gateway",
		"name":       "PaymentDecision_" + suffix,
		"parent_id":  lane.ID,
		"bpmn": map[string]any{
			"gateway_type":      "exclusive",
			"gateway_direction": "diverging",
		},
	})
	gwShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":                diagram.ID,
		"model_element_id":          gw.ID,
		"parent_diagram_element_id": laneShape.ID,
		"x":                         560,
		"y":                         135,
		"width":                     44,
		"height":                    44,
	})

	graph = callGetDiagramWithOptions(t, ctx, session, diagram.ID, false, false)
	gwNode := mustFindNodeByID(t, graph, gwShape.ID)
	if gwNode.Bpmn == nil || gwNode.Bpmn.GatewayType != "exclusive" {
		t.Fatalf("unexpected gwNode bpmn summary: %+v", gwNode.Bpmn)
	}
	gwDetails := callGetElement(t, ctx, session, gw.ID, nil)
	if gwDetails.Bpmn == nil || gwDetails.Bpmn.GatewayType != "exclusive" || gwDetails.Bpmn.GatewayDirection != "diverging" {
		t.Fatalf("unexpected gwDetails: %+v", gwDetails.Bpmn)
	}

	// exclusive+diverging -> parallel+converging -> event_based -> none
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": gw.ID,
		"bpmn": map[string]any{
			"gateway_type":      "parallel",
			"gateway_direction": "converging",
		},
	})
	gwDetails = callGetElement(t, ctx, session, gw.ID, nil)
	if gwDetails.Bpmn == nil || gwDetails.Bpmn.GatewayType != "parallel" || gwDetails.Bpmn.GatewayDirection != "converging" {
		t.Fatalf("expected parallel+converging, got %+v", gwDetails.Bpmn)
	}

	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": gw.ID,
		"bpmn": map[string]any{
			"gateway_type": "event_based",
		},
	})
	gwDetails = callGetElement(t, ctx, session, gw.ID, nil)
	if gwDetails.Bpmn == nil || gwDetails.Bpmn.GatewayType != "event_based" {
		t.Fatalf("expected event_based, got %+v", gwDetails.Bpmn)
	}

	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": gw.ID,
		"bpmn": map[string]any{
			"gateway_type": "none",
		},
	})
	gwDetails = callGetElement(t, ctx, session, gw.ID, nil)
	if gwDetails.Bpmn == nil || gwDetails.Bpmn.GatewayType != "none" {
		t.Fatalf("expected gatewayType=none, got %+v", gwDetails.Bpmn)
	}
	if got := countByModelType("BPGatewayDataBasedXOR"); got != baseXorGw {
		t.Errorf("orphan BPGatewayDataBasedXOR detected: got %d, baseline %d", got, baseXorGw)
	}
	if got := countByModelType("BPGatewayAND"); got != baseAndGw {
		t.Errorf("orphan BPGatewayAND detected: got %d, baseline %d", got, baseAndGw)
	}
	if got := countByModelType("BPGatewayEventBasedXOR"); got != baseEbGw {
		t.Errorf("orphan BPGatewayEventBasedXOR detected: got %d, baseline %d", got, baseEbGw)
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

	// terminate on StartEvent -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "StartEvent",
		"name":       "BadStart_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "terminate"},
	}, "400")

	// interrupting on EndEvent -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "EndEvent",
		"name":       "BadEnd_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "error", "interrupting": false},
	}, "400")

	// throwing on StartEvent -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "StartEvent",
		"name":       "BadStartThrow_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "message", "throwing": true},
	}, "400")

	// throwing on IntermediateEvent with timer -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "BadTimerThrow_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "timer", "throwing": true},
	}, "400")

	// attached_to_id on StartEvent -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "StartEvent",
		"name":       "BadStartAttach_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "message", "attached_to_id": task.ID},
	}, "400")

	// attached_to_id pointing to missing ID -> 404
	expectToolError("vp_create_element", map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "MissingHost_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "timer", "attached_to_id": "nonexistent_host_id"},
	}, "404")

	// attached_to_id pointing to BPLane -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "LaneHost_" + suffix,
		"bpmn":       map[string]any{"event_trigger": "timer", "attached_to_id": lane.ID},
	}, "400")

	// conflicting parent_id + attached_to_id -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "IntermediateEvent",
		"name":       "ConflictParent_" + suffix,
		"parent_id":  lane.ID,
		"bpmn":       map[string]any{"event_trigger": "timer", "attached_to_id": task.ID},
	}, "400")

	// gateway_type on BPTask -> 400
	expectToolError("vp_create_element", map[string]any{
		"model_type": "BPTask",
		"name":       "BadTaskGw_" + suffix,
		"bpmn":       map[string]any{"gateway_type": "exclusive"},
	}, "400")

	// Read-only exclusion check
	roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer roCleanup()
	roTools, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools in --read-only failed: %v", err)
	}
	for _, tool := range roTools.Tools {
		if tool.Name == "vp_create_element" || tool.Name == "vp_update_element" {
			t.Errorf("write tool %q must not be registered in --read-only mode", tool.Name)
		}
	}

	// -------------------------------------------------------------------------
	// 6. Visual Sanity (PNG Export)
	// -------------------------------------------------------------------------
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
