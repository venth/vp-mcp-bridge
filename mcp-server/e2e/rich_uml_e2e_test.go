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

func TestWrite_RichUMLClassAndSequenceRoundTrip(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)

	// -------------------------------------------------------------------------
	// 1. Class Contract Round-Trip
	// -------------------------------------------------------------------------
	classDiagram := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type": "ClassDiagram",
		"name":         "E2E_RichUML_Class_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteDiagram(t, session, classDiagram.ID) })

	moneyCls := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       "Money_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, moneyCls.ID) })

	paymentServiceCls := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       "PaymentService_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, paymentServiceCls.ID) })

	_ = callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       classDiagram.ID,
		"model_element_id": moneyCls.ID,
		"x":                40,
		"y":                40,
		"width":            180,
		"height":           100,
	})
	_ = callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       classDiagram.ID,
		"model_element_id": paymentServiceCls.ID,
		"x":                280,
		"y":                40,
		"width":            260,
		"height":           140,
	})

	// Create structured Attribute with classifier type_id.
	balanceAttr := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Attribute",
		"name":       "balance",
		"parent_id":  paymentServiceCls.ID,
		"attribute": map[string]any{
			"visibility":    "private",
			"type_id":       moneyCls.ID,
			"multiplicity":  "1",
			"initial_value": "0",
			"is_static":     true,
		},
	})
	if balanceAttr.Attribute == nil {
		t.Fatalf("expected attribute details in create response: %+v", balanceAttr)
	}

	readAttr := callGetElement(t, ctx, session, balanceAttr.ID, nil)
	if readAttr.Attribute == nil {
		t.Fatalf("expected attribute details in vp_get_element: %+v", readAttr)
	}
	if readAttr.Attribute.Visibility != "private" {
		t.Fatalf("attribute visibility = %q, want private", readAttr.Attribute.Visibility)
	}
	if readAttr.Attribute.TypeElementID != moneyCls.ID {
		t.Fatalf("attribute typeElementId = %q, want %q", readAttr.Attribute.TypeElementID, moneyCls.ID)
	}
	if readAttr.Attribute.Multiplicity != "1" {
		t.Fatalf("attribute multiplicity = %q, want 1", readAttr.Attribute.Multiplicity)
	}
	if readAttr.Attribute.InitialValue != "0" {
		t.Fatalf("attribute initialValue = %q, want 0", readAttr.Attribute.InitialValue)
	}
	if !readAttr.Attribute.IsStatic {
		t.Fatalf("attribute isStatic = false, want true")
	}

	// Update structured Attribute: change visibility, clear initial_value, unset static.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": balanceAttr.ID,
		"attribute": map[string]any{
			"visibility":    "protected",
			"initial_value": "",
			"is_static":     false,
		},
	})
	updatedAttr := callGetElement(t, ctx, session, balanceAttr.ID, nil)
	if updatedAttr.Attribute == nil {
		t.Fatalf("expected updated attribute details")
	}
	if updatedAttr.Attribute.Visibility != "protected" {
		t.Fatalf("updated attribute visibility = %q, want protected", updatedAttr.Attribute.Visibility)
	}
	if updatedAttr.Attribute.InitialValue != "" {
		t.Fatalf("updated attribute initialValue = %q, want empty", updatedAttr.Attribute.InitialValue)
	}
	if updatedAttr.Attribute.IsStatic {
		t.Fatalf("updated attribute isStatic = true, want false")
	}
	if updatedAttr.Attribute.TypeElementID != moneyCls.ID {
		t.Fatalf("partial attribute update lost typeElementId: got %q, want %q", updatedAttr.Attribute.TypeElementID, moneyCls.ID)
	}

	// Create structured Operation with classifier return_type_id and mixed parameters.
	oldParamName := "orderId_" + suffix
	chargeOp := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Operation",
		"name":       "charge",
		"parent_id":  paymentServiceCls.ID,
		"operation": map[string]any{
			"visibility":     "public",
			"return_type_id": moneyCls.ID,
			"is_static":      false,
			"is_abstract":    false,
			"parameters": []map[string]any{
				{
					"name":         oldParamName,
					"type":         "String",
					"direction":    "in",
					"multiplicity": "1",
				},
				{
					"name":         "amount",
					"type_id":      moneyCls.ID,
					"direction":    "in",
					"multiplicity": "1",
				},
			},
		},
	})

	readOp := callGetElement(t, ctx, session, chargeOp.ID, nil)
	if readOp.Operation == nil {
		t.Fatalf("expected operation details in vp_get_element: %+v", readOp)
	}
	if readOp.Operation.Visibility != "public" {
		t.Fatalf("operation visibility = %q, want public", readOp.Operation.Visibility)
	}
	if readOp.Operation.ReturnTypeElementID != moneyCls.ID {
		t.Fatalf("operation returnTypeElementId = %q, want %q", readOp.Operation.ReturnTypeElementID, moneyCls.ID)
	}
	if len(readOp.Operation.Parameters) != 2 {
		t.Fatalf("operation parameters len = %d, want 2: %+v", len(readOp.Operation.Parameters), readOp.Operation.Parameters)
	}
	if readOp.Operation.Parameters[0].Name != oldParamName || readOp.Operation.Parameters[0].Type != "String" || readOp.Operation.Parameters[0].Direction != "in" {
		t.Fatalf("unexpected param[0]: %+v", readOp.Operation.Parameters[0])
	}
	if readOp.Operation.Parameters[1].Name != "amount" || readOp.Operation.Parameters[1].TypeElementID != moneyCls.ID {
		t.Fatalf("unexpected param[1]: %+v", readOp.Operation.Parameters[1])
	}

	// Update Operation: change visibility, set is_abstract, replace parameters list.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id": chargeOp.ID,
		"operation": map[string]any{
			"visibility":  "package",
			"is_abstract": true,
			"parameters": []map[string]any{
				{
					"name":         "txId",
					"type":         "String",
					"direction":    "inout",
					"multiplicity": "0..1",
				},
			},
		},
	})

	updatedOp := callGetElement(t, ctx, session, chargeOp.ID, nil)
	if updatedOp.Operation == nil {
		t.Fatalf("expected updated operation details")
	}
	if updatedOp.Operation.Visibility != "package" {
		t.Fatalf("updated operation visibility = %q, want package", updatedOp.Operation.Visibility)
	}
	if !updatedOp.Operation.IsAbstract {
		t.Fatalf("updated operation isAbstract = false, want true")
	}
	if len(updatedOp.Operation.Parameters) != 1 || updatedOp.Operation.Parameters[0].Name != "txId" || updatedOp.Operation.Parameters[0].Direction != "inout" {
		t.Fatalf("unexpected replaced parameters: %+v", updatedOp.Operation.Parameters)
	}

	// Verify removed parameter is not left orphaned in the project repository.
	searchParamRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_search_elements",
		Arguments: map[string]any{
			"q":          oldParamName,
			"model_type": "Parameter",
		},
	})
	if err != nil {
		t.Fatalf("vp_search_elements for removed parameter failed: %v", err)
	}
	if searchParamRes.IsError {
		t.Fatalf("vp_search_elements error: %s", extractToolText(t, searchParamRes))
	}
	var paramSearch vpclient.ElementSearchResult
	if err := json.Unmarshal([]byte(extractToolText(t, searchParamRes)), &paramSearch); err != nil {
		t.Fatalf("unmarshal param search: %v", err)
	}
	if paramSearch.Total != 0 {
		t.Fatalf("expected removed parameter %q to be deleted from repository, found %d orphan(s): %+v",
			oldParamName, paramSearch.Total, paramSearch.Items)
	}

	// -------------------------------------------------------------------------
	// 2. Sequence Diagram, Lifelines & Base Classifier Bind / Detach / Re-bind
	// -------------------------------------------------------------------------
	seqDiagram := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type": "SequenceDiagram",
		"name":         "E2E_RichUML_Seq_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteDiagram(t, session, seqDiagram.ID) })

	callerLL := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "InteractionLifeLine",
		"name":       "caller",
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, callerLL.ID) })

	paymentLL := callCreateElement(t, ctx, session, map[string]any{
		"model_type":         "InteractionLifeLine",
		"name":               "payment",
		"base_classifier_id": paymentServiceCls.ID,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, paymentLL.ID) })

	callerShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       seqDiagram.ID,
		"model_element_id": callerLL.ID,
		"x":                80,
		"y":                40,
		"width":            120,
		"height":           360,
	})
	paymentShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       seqDiagram.ID,
		"model_element_id": paymentLL.ID,
		"x":                320,
		"y":                40,
		"width":            180,
		"height":           360,
	})

	// Verify classifierId and formatted label via vp_get_element and vp_get_diagram.
	readPaymentLL := callGetElement(t, ctx, session, paymentLL.ID, nil)
	if readPaymentLL.ClassifierID != paymentServiceCls.ID {
		t.Fatalf("lifeline classifierId = %q, want %q", readPaymentLL.ClassifierID, paymentServiceCls.ID)
	}
	if !strings.Contains(readPaymentLL.Name, paymentServiceCls.Name) {
		t.Fatalf("lifeline formatted label = %q, expected to contain %q", readPaymentLL.Name, paymentServiceCls.Name)
	}

	seqGraphBefore := callGetDiagramWithBounds(t, ctx, session, seqDiagram.ID, false)
	paymentNode := findNodeByID(seqGraphBefore.Nodes, paymentShape.ID)
	if paymentNode == nil {
		t.Fatalf("payment lifeline shape %q not found on sequence diagram", paymentShape.ID)
	}
	if paymentNode.ClassifierID != paymentServiceCls.ID {
		t.Fatalf("diagram node classifierId = %q, want %q", paymentNode.ClassifierID, paymentServiceCls.ID)
	}

	// Detach base classifier using empty string "" and verify.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id":         paymentLL.ID,
		"base_classifier_id": "",
	})
	detachedLL := callGetElement(t, ctx, session, paymentLL.ID, nil)
	if detachedLL.ClassifierID != "" {
		t.Fatalf("expected detached lifeline classifierId to be empty, got %q", detachedLL.ClassifierID)
	}

	// Re-bind base classifier and verify.
	_ = callUpdateElement(t, ctx, session, map[string]any{
		"element_id":         paymentLL.ID,
		"base_classifier_id": paymentServiceCls.ID,
	})
	reboundLL := callGetElement(t, ctx, session, paymentLL.ID, nil)
	if reboundLL.ClassifierID != paymentServiceCls.ID {
		t.Fatalf("rebound lifeline classifierId = %q, want %q", reboundLL.ClassifierID, paymentServiceCls.ID)
	}

	// -------------------------------------------------------------------------
	// 3. CombinedFragment Round-Trip
	// -------------------------------------------------------------------------
	cfCreated := callCreateCombinedFragment(t, ctx, session, map[string]any{
		"diagram_id": seqDiagram.ID,
		"name":       "Payment Check",
		"operator":   "alt",
		"operands": []map[string]any{
			{"name": "Approved", "guard": "amount > 0"},
			{"name": "Declined", "guard": "else"},
		},
		"x":                    60,
		"y":                    150,
		"width":                460,
		"height":               180,
		"covered_lifeline_ids": []string{callerLL.ID, paymentLL.ID},
		"documentation":        "Checks payment validity",
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, cfCreated.ElementID) })

	if cfCreated.Operator != "alt" {
		t.Fatalf("created combined fragment operator = %q, want alt", cfCreated.Operator)
	}
	if len(cfCreated.Operands) != 2 {
		t.Fatalf("created combined fragment operands len = %d, want 2: %+v", len(cfCreated.Operands), cfCreated.Operands)
	}
	if cfCreated.Operands[0].Guard != "amount > 0" || cfCreated.Operands[1].Guard != "else" {
		t.Fatalf("unexpected created operands: %+v", cfCreated.Operands)
	}

	// Verify CombinedFragment in vp_get_element (no stray default operand).
	readCF := callGetElement(t, ctx, session, cfCreated.ElementID, nil)
	if readCF.CombinedFragment == nil {
		t.Fatalf("expected combinedFragment details in vp_get_element: %+v", readCF)
	}
	if readCF.CombinedFragment.Operator != "alt" {
		t.Fatalf("vp_get_element combinedFragment operator = %q, want alt", readCF.CombinedFragment.Operator)
	}
	if len(readCF.CombinedFragment.Operands) != 2 {
		t.Fatalf("vp_get_element combinedFragment operands len = %d, want 2 (no stray blank operand): %+v",
			len(readCF.CombinedFragment.Operands), readCF.CombinedFragment.Operands)
	}
	if readCF.CombinedFragment.Operands[0].Guard != "amount > 0" || readCF.CombinedFragment.Operands[1].Guard != "else" {
		t.Fatalf("vp_get_element combinedFragment operands mismatch: %+v", readCF.CombinedFragment.Operands)
	}

	// -------------------------------------------------------------------------
	// 4. Rich IMessage & IOperation Binding
	// -------------------------------------------------------------------------
	synchMsg := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           callerLL.ID,
		"to_id":             paymentLL.ID,
		"name":              "charge",
		"diagram_id":        seqDiagram.ID,
		"from_shape_id":     callerShape.ID,
		"to_shape_id":       paymentShape.ID,
		"message_kind":      "synch",
		"operation_id":      chargeOp.ID,
		"guard":             "authorized",
	})
	if synchMsg.Message == nil {
		t.Fatalf("expected message details on created Message relationship: %+v", synchMsg)
	}
	if synchMsg.Message.MessageKind != "synch" || synchMsg.Message.OperationID != chargeOp.ID || synchMsg.Message.Guard != "authorized" {
		t.Fatalf("unexpected synch message details: %+v", synchMsg.Message)
	}

	replyMsg := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           paymentLL.ID,
		"to_id":             callerLL.ID,
		"name":              "receipt",
		"diagram_id":        seqDiagram.ID,
		"from_shape_id":     paymentShape.ID,
		"to_shape_id":       callerShape.ID,
		"message_kind":      "reply",
	})
	if replyMsg.Message == nil || replyMsg.Message.MessageKind != "reply" {
		t.Fatalf("unexpected reply message details: %+v", replyMsg.Message)
	}

	// Verify CombinedFragment + Messages in vp_get_diagram and vp_get_element.
	seqGraph := callGetDiagramWithBounds(t, ctx, session, seqDiagram.ID, false)
	cfNode := findNodeByID(seqGraph.Nodes, cfCreated.ShapeID)
	if cfNode == nil {
		t.Fatalf("CombinedFragment shape %q not found in vp_get_diagram", cfCreated.ShapeID)
	}
	if cfNode.Operator == nil || *cfNode.Operator != "alt" {
		t.Fatalf("CombinedFragment node operator = %v, want alt", cfNode.Operator)
	}

	foundGuards := make(map[string]bool)
	for _, n := range seqGraph.Nodes {
		if n.ModelType == "InteractionOperand" && n.Guard != nil {
			foundGuards[*n.Guard] = true
		}
	}
	if !foundGuards["amount > 0"] || !foundGuards["else"] {
		t.Fatalf("expected operand guards 'amount > 0' and 'else' in vp_get_diagram, got %v", foundGuards)
	}

	foundSynchEdge := false
	foundReplyEdge := false
	for _, e := range seqGraph.Edges {
		if e.ModelElementID == synchMsg.ID && e.Message != nil {
			if e.Message.MessageKind != "synch" || e.Message.OperationID != chargeOp.ID || e.Message.Guard != "authorized" {
				t.Fatalf("vp_get_diagram synch edge message mismatch: %+v", e.Message)
			}
			foundSynchEdge = true
		}
		if e.ModelElementID == replyMsg.ID && e.Message != nil {
			if e.Message.MessageKind != "reply" {
				t.Fatalf("vp_get_diagram reply edge message mismatch: %+v", e.Message)
			}
			foundReplyEdge = true
		}
	}
	if !foundSynchEdge || !foundReplyEdge {
		t.Fatalf("expected both synch and reply edges on sequence diagram (synch=%v reply=%v)", foundSynchEdge, foundReplyEdge)
	}

	readSynchMsg := callGetElement(t, ctx, session, synchMsg.ID, nil)
	if readSynchMsg.Message == nil || readSynchMsg.Message.OperationID != chargeOp.ID || readSynchMsg.Message.Guard != "authorized" {
		t.Fatalf("vp_get_element synch message mismatch: %+v", readSynchMsg.Message)
	}

	// -------------------------------------------------------------------------
	// 5. Negative Validation Checks (400 / 404)
	// -------------------------------------------------------------------------
	assertToolErrorContains(t, ctx, session, "vp_create_element", map[string]any{
		"model_type": "Class",
		"name":       "BadClass_" + suffix,
		"attribute":  map[string]any{"visibility": "private"},
	}, "400")

	assertToolErrorContains(t, ctx, session, "vp_create_relationship", map[string]any{
		"relationship_type": "Message",
		"from_id":           callerLL.ID,
		"to_id":             paymentLL.ID,
		"message_kind":      "reply",
		"operation_id":      chargeOp.ID,
	}, "400")

	assertToolErrorContains(t, ctx, session, "vp_create_relationship", map[string]any{
		"relationship_type": "Message",
		"from_id":           callerLL.ID,
		"to_id":             paymentLL.ID,
		"message_kind":      "synch",
		"operation_id":      "nonexistent_op_id_404",
	}, "404")

	assertToolErrorContains(t, ctx, session, "vp_create_element", map[string]any{
		"model_type":         "InteractionLifeLine",
		"name":               "badLL",
		"base_classifier_id": "nonexistent_cls_id_404",
	}, "404")

	// -------------------------------------------------------------------------
	// 6. Visual Sanity Export (PNG)
	// -------------------------------------------------------------------------
	pngRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": seqDiagram.ID,
			"format":     "png",
		},
	})
	if err != nil {
		t.Fatalf("vp_export_diagram_image failed: %v", err)
	}
	if pngRes.IsError {
		t.Fatalf("vp_export_diagram_image error: %s", extractToolText(t, pngRes))
	}
	var imgContent *mcp.ImageContent
	for _, c := range pngRes.Content {
		if ic, ok := c.(*mcp.ImageContent); ok {
			imgContent = ic
			break
		}
	}
	if imgContent == nil || imgContent.MIMEType != "image/png" || !bytes.HasPrefix(imgContent.Data, pngMagicBytes) {
		t.Fatalf("expected valid PNG ImageContent for sequence diagram, got %#v", pngRes.Content)
	}
}

func callCreateCombinedFragment(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) vpclient.CreatedCombinedFragment {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_create_combined_fragment",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_combined_fragment failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_create_combined_fragment returned error: %s", extractToolText(t, res))
	}
	var out vpclient.CreatedCombinedFragment
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_create_combined_fragment response: %v", err)
	}
	return out
}

func assertToolErrorContains(t *testing.T, ctx context.Context, session *mcp.ClientSession, toolName string, args map[string]any, substr string) {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      toolName,
		Arguments: args,
	})
	if err != nil {
		if !strings.Contains(err.Error(), substr) {
			t.Fatalf("%s error = %q, want substring %q", toolName, err.Error(), substr)
		}
		return
	}
	if !res.IsError {
		t.Fatalf("%s succeeded unexpectedly, expected error containing %q", toolName, substr)
	}
	msg := extractToolText(t, res)
	if !strings.Contains(msg, substr) {
		t.Fatalf("%s error text = %q, want substring %q", toolName, msg, substr)
	}
}
