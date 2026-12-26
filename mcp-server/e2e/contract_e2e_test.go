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

func TestSampleFixtureContract(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// Discover diagrams and skip cleanly if running against a non-fixture project.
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

	diagramsByName := make(map[string]vpclient.DiagramSummary, len(listOut.Diagrams))
	for _, d := range listOut.Diagrams {
		diagramsByName[d.Name] = d
	}

	coreDomainSummary, hasCore := diagramsByName["Core Domain"]
	checkoutFlowSummary, hasCheckout := diagramsByName["Order Checkout Flow"]
	useCasesSummary, hasUseCases := diagramsByName["System Use Cases"]
	if !hasCore || !hasCheckout || !hasUseCases {
		t.Skip("skipping sample fixture contract test: sample diagrams not found")
	}

	var orderServiceID, notifierID, emailNotifierID, placeOrderOpID, customerSeqClassifierID string

	// 1. Diagram 1: Core Domain (Class Diagram)
	t.Run("core_domain_class_diagram", func(t *testing.T) {
		graph := callGetDiagramWithOptions(t, ctx, session, coreDomainSummary.ID, false, true)

		nodesByName := make(map[string]vpclient.Node)
		nodesByID := make(map[string]vpclient.Node)
		var noteNodes []vpclient.Node
		for _, n := range graph.Nodes {
			nodesByID[n.ID] = n
			if n.ModelType == "NOTE" {
				noteNodes = append(noteNodes, n)
			}
			if n.Name != "" {
				nodesByName[n.Name] = n
			}
		}

		notifierNode, ok := nodesByName["Notifier"]
		if !ok {
			t.Fatalf("Core Domain missing node Notifier; nodes=%+v", graph.Nodes)
		}
		orderServiceNode, ok := nodesByName["OrderService"]
		if !ok {
			t.Fatalf("Core Domain missing node OrderService; nodes=%+v", graph.Nodes)
		}
		emailNotifierNode, ok := nodesByName["EmailNotifier"]
		if !ok {
			t.Fatalf("Core Domain missing node EmailNotifier; nodes=%+v", graph.Nodes)
		}

		notifierID = notifierNode.ModelElementID
		orderServiceID = orderServiceNode.ModelElementID
		emailNotifierID = emailNotifierNode.ModelElementID

		// Verify unnamed NOTE containing "Sample fixture note"
		if len(noteNodes) == 0 {
			t.Fatalf("Core Domain missing NOTE node; nodes=%+v", graph.Nodes)
		}
		foundSampleNote := false
		for _, noteNode := range noteNodes {
			docText := ""
			if noteNode.Documentation != nil {
				docText = *noteNode.Documentation
			}
			if strings.Contains(noteNode.Name, "Sample fixture note") || strings.Contains(docText, "Sample fixture note") {
				foundSampleNote = true
				break
			}
			if noteNode.ModelElementID != "" {
				noteElem := callGetElementFull(t, ctx, session, noteNode.ModelElementID)
				if strings.Contains(noteElem.Documentation, "Sample fixture note") || strings.Contains(noteElem.Name, "Sample fixture note") {
					foundSampleNote = true
					break
				}
			}
		}
		if !foundSampleNote {
			t.Errorf("Core Domain NOTE node did not contain %q; noteNodes=%+v", "Sample fixture note", noteNodes)
		}

		// Verify edges: Realization (EmailNotifier -> Notifier) and Association "notifier" (OrderService -> Notifier)
		foundRealization := false
		foundNotifierAssoc := false
		for _, e := range graph.Edges {
			src := nodesByID[e.SourceID]
			dst := nodesByID[e.TargetID]
			if e.ModelType == "Realization" && src.ID == emailNotifierNode.ID && dst.ID == notifierNode.ID {
				foundRealization = true
			}
			if e.ModelType == "Association" && e.Name == "notifier" && src.ID == orderServiceNode.ID && dst.ID == notifierNode.ID {
				foundNotifierAssoc = true
			}
		}
		if !foundRealization {
			t.Errorf("Core Domain missing Realization edge EmailNotifier -> Notifier; edges=%+v", graph.Edges)
		}
		if !foundNotifierAssoc {
			t.Errorf("Core Domain missing Association edge 'notifier' OrderService -> Notifier; edges=%+v", graph.Edges)
		}

		// Inspect OrderService via vp_get_element
		orderService := callGetElementFull(t, ctx, session, orderServiceID)
		if orderService.Documentation != "Coordinates order placement." {
			t.Errorf("OrderService documentation = %q, want %q", orderService.Documentation, "Coordinates order placement.")
		}
		if !slices.Contains(orderService.Stereotypes, "service") {
			t.Errorf("OrderService stereotypes = %v, want to contain %q", orderService.Stereotypes, "service")
		}

		tvMap := make(map[string]string, len(orderService.TaggedValues))
		for _, tv := range orderService.TaggedValues {
			tvMap[tv.Name] = tv.Value
		}
		if tvMap["owner"] != "platform" || tvMap["tier"] != "critical" {
			t.Errorf("OrderService taggedValues = %+v, want owner=platform and tier=critical", orderService.TaggedValues)
		}

		var maxRetriesSummary *vpclient.ElementChildSummary
		var placeOrderSummary *vpclient.ElementChildSummary
		for i := range orderService.Children {
			ch := &orderService.Children[i]
			if ch.Name == "maxRetries" || strings.HasPrefix(ch.Name, "maxRetries ") || strings.HasPrefix(ch.Name, "maxRetries:") {
				maxRetriesSummary = ch
			}
			if ch.Name == "placeOrder" || strings.HasPrefix(ch.Name, "placeOrder(") {
				placeOrderSummary = ch
			}
		}

		if maxRetriesSummary == nil {
			t.Fatalf("OrderService missing child maxRetries; children=%+v", orderService.Children)
		}
		maxRetries := callGetElementFull(t, ctx, session, maxRetriesSummary.ID)
		if maxRetries.Attribute == nil {
			t.Fatalf("maxRetries missing attribute details: %+v", maxRetries)
		}
		if maxRetries.Attribute.Visibility != "private" ||
			maxRetries.Attribute.Type != "int" ||
			maxRetries.Attribute.InitialValue != "3" ||
			maxRetries.Attribute.Multiplicity != "1" {
			t.Errorf("maxRetries attribute = %+v, want private int = 3 [1]", maxRetries.Attribute)
		}

		if placeOrderSummary == nil {
			t.Fatalf("OrderService missing child placeOrder; children=%+v", orderService.Children)
		}
		placeOrderOpID = placeOrderSummary.ID
		placeOrderOp := callGetElementFull(t, ctx, session, placeOrderOpID)
		if placeOrderOp.Operation == nil {
			t.Fatalf("placeOrder missing operation details: %+v", placeOrderOp)
		}
		if placeOrderOp.Operation.Visibility != "public" || placeOrderOp.Operation.ReturnType != "boolean" {
			t.Errorf("placeOrder operation = %+v, want visibility=public, returnType=boolean", placeOrderOp.Operation)
		}
		if len(placeOrderOp.Operation.Parameters) != 2 ||
			placeOrderOp.Operation.Parameters[0].Name != "orderId" || placeOrderOp.Operation.Parameters[0].Type != "String" ||
			placeOrderOp.Operation.Parameters[1].Name != "amount" || placeOrderOp.Operation.Parameters[1].Type != "double" {
			t.Errorf("placeOrder parameters = %+v, want [orderId: String, amount: double]", placeOrderOp.Operation.Parameters)
		}

		foundOrderServiceAssoc := false
		for _, rel := range orderService.Relationships {
			if rel.ModelType == "Association" && rel.Name == "notifier" && rel.OtherEndID == notifierID {
				foundOrderServiceAssoc = true
				break
			}
		}
		if !foundOrderServiceAssoc {
			t.Errorf("OrderService relationships missing Association 'notifier' to Notifier (%s); got %+v", notifierID, orderService.Relationships)
		}

		// Inspect EmailNotifier via vp_get_element
		emailNotifier := callGetElementFull(t, ctx, session, emailNotifierID)
		foundEmailRealization := false
		for _, rel := range emailNotifier.Relationships {
			if rel.ModelType == "Realization" && rel.OtherEndID == notifierID {
				foundEmailRealization = true
				break
			}
		}
		if !foundEmailRealization {
			t.Errorf("EmailNotifier relationships missing Realization to Notifier (%s); got %+v", notifierID, emailNotifier.Relationships)
		}
	})

	// 2. Diagram 2: Order Checkout Flow (Sequence Diagram)
	t.Run("order_checkout_flow_sequence_diagram", func(t *testing.T) {
		graph := callGetDiagram(t, ctx, session, checkoutFlowSummary.ID)

		var customerNode, orderServiceLifeline, notifierLifeline *vpclient.Node
		var altFragment *vpclient.Node
		var operandGuards []string

		for i := range graph.Nodes {
			n := &graph.Nodes[i]
			switch n.Name {
			case "Customer":
				customerNode = n
			case ": OrderService":
				orderServiceLifeline = n
			case "notifier : EmailNotifier":
				notifierLifeline = n
			}
			if n.ModelType == "CombinedFragment" {
				altFragment = n
			}
			if n.ModelType == "InteractionOperand" && n.Guard != nil {
				operandGuards = append(operandGuards, strings.TrimSpace(*n.Guard))
			}
		}

		if customerNode == nil {
			t.Fatalf("Order Checkout Flow missing resolved label 'Customer'; nodes=%+v", graph.Nodes)
		}
		if orderServiceLifeline == nil {
			t.Fatalf("Order Checkout Flow missing resolved label ': OrderService'; nodes=%+v", graph.Nodes)
		}
		if notifierLifeline == nil {
			t.Fatalf("Order Checkout Flow missing resolved label 'notifier : EmailNotifier'; nodes=%+v", graph.Nodes)
		}

		if customerNode.ClassifierID == "" {
			t.Errorf("Customer lifeline/actor missing classifierId: %+v", customerNode)
		}
		customerSeqClassifierID = customerNode.ClassifierID
		if orderServiceLifeline.ClassifierID != orderServiceID {
			t.Errorf(": OrderService classifierId = %q, want %q", orderServiceLifeline.ClassifierID, orderServiceID)
		}
		if notifierLifeline.ClassifierID != emailNotifierID {
			t.Errorf("notifier : EmailNotifier classifierId = %q, want %q", notifierLifeline.ClassifierID, emailNotifierID)
		}

		if altFragment == nil {
			t.Fatalf("Order Checkout Flow missing CombinedFragment; nodes=%+v", graph.Nodes)
		}
		if altFragment.Operator == nil || *altFragment.Operator != "alt" {
			t.Errorf("CombinedFragment operator = %v, want 'alt'", altFragment.Operator)
		}
		if !slices.Contains(operandGuards, "amount > 0") {
			t.Errorf("CombinedFragment operand guards = %v, want to contain 'amount > 0'", operandGuards)
		}
		if !slices.Contains(operandGuards, "else") {
			t.Errorf("CombinedFragment operand guards = %v, want to contain 'else'", operandGuards)
		}

		// Messages must be in chronological order: placeOrder, sendNotification, confirmed
		var msgEdges []vpclient.Edge
		for _, e := range graph.Edges {
			if e.ModelType == "Message" {
				msgEdges = append(msgEdges, e)
			}
		}
		if len(msgEdges) < 3 {
			t.Fatalf("expected at least 3 Message edges in Order Checkout Flow, got %d: %+v", len(msgEdges), msgEdges)
		}

		var gotNames []string
		for _, m := range msgEdges {
			gotNames = append(gotNames, m.Name)
		}
		wantOrder := []string{"placeOrder", "sendNotification", "confirmed"}
		if !slices.Equal(gotNames[:3], wantOrder) {
			t.Errorf("message chronological order = %v, want %v", gotNames, wantOrder)
		}

		// placeOrder: synch + operation placeOrder
		if msgEdges[0].Message == nil {
			t.Fatalf("placeOrder edge missing message semantic details: %+v", msgEdges[0])
		}
		if msgEdges[0].Message.MessageKind != "synch" {
			t.Errorf("placeOrder messageKind = %q, want %q", msgEdges[0].Message.MessageKind, "synch")
		}
		if msgEdges[0].Message.OperationName != "placeOrder" {
			t.Errorf("placeOrder operationName = %q, want %q", msgEdges[0].Message.OperationName, "placeOrder")
		}
		if placeOrderOpID != "" && msgEdges[0].Message.OperationID != placeOrderOpID {
			t.Errorf("placeOrder operationId = %q, want %q", msgEdges[0].Message.OperationID, placeOrderOpID)
		}

		// sendNotification: asynch
		if msgEdges[1].Message == nil {
			t.Fatalf("sendNotification edge missing message semantic details: %+v", msgEdges[1])
		}
		if msgEdges[1].Message.MessageKind != "asynch" {
			t.Errorf("sendNotification messageKind = %q, want %q", msgEdges[1].Message.MessageKind, "asynch")
		}

		// confirmed: reply
		if msgEdges[2].Message == nil {
			t.Fatalf("confirmed edge missing message semantic details: %+v", msgEdges[2])
		}
		if msgEdges[2].Message.MessageKind != "reply" {
			t.Errorf("confirmed messageKind = %q, want %q", msgEdges[2].Message.MessageKind, "reply")
		}

		// Verify Activation parentId resolution on real VP 18.1 InteractionDiagram
		nodesByID := make(map[string]*vpclient.Node, len(graph.Nodes))
		var activationNodes []*vpclient.Node
		for i := range graph.Nodes {
			n := &graph.Nodes[i]
			nodesByID[n.ID] = n
			if n.ModelType == "Activation" || n.ShapeType == "Activation" {
				activationNodes = append(activationNodes, n)
			}
		}
		if len(activationNodes) < 4 {
			t.Fatalf("expected at least 4 Activation nodes in Order Checkout Flow, got %d; nodes=%+v", len(activationNodes), graph.Nodes)
		}

		hasOrderServiceAct := false
		hasNestedOrderServiceAct := false
		hasNotifierAct := false
		hasCustomerAct := false
		for _, act := range activationNodes {
			t.Logf("Activation node: id=%s modelElementId=%s shapeType=%s modelType=%s parentId=%q",
				act.ID, act.ModelElementID, act.ShapeType, act.ModelType, act.ParentID)
			if act.ParentID == "" {
				t.Errorf("Activation %s has empty parentId: %+v", act.ID, act)
				continue
			}
			parent, ok := nodesByID[act.ParentID]
			if !ok {
				t.Errorf("Activation %s parentId %q does not match any node on diagram", act.ID, act.ParentID)
				continue
			}
			switch act.ParentID {
			case orderServiceLifeline.ID:
				hasOrderServiceAct = true
			case notifierLifeline.ID:
				hasNotifierAct = true
			case customerNode.ID:
				hasCustomerAct = true
			default:
				if (parent.ModelType == "Activation" || parent.ShapeType == "Activation") &&
					parent.ParentID == orderServiceLifeline.ID {
					hasNestedOrderServiceAct = true
				}
			}
		}
		if !hasOrderServiceAct {
			t.Errorf("expected Activation with parentId=%q (: OrderService)", orderServiceLifeline.ID)
		}
		if !hasNestedOrderServiceAct {
			t.Errorf("expected nested Activation whose parent Activation has parentId=%q (: OrderService)", orderServiceLifeline.ID)
		}
		if !hasNotifierAct {
			t.Errorf("expected Activation with parentId=%q (notifier : EmailNotifier)", notifierLifeline.ID)
		}
		if !hasCustomerAct {
			t.Errorf("expected Activation with parentId=%q (Customer InteractionActor via IMessage fallback)", customerNode.ID)
		}

		// Verify vp_validate_diagram produces no false-positive UML-SEQ-001 when messages attach to Activations
		valRes := callValidateDiagram(t, ctx, session, map[string]any{
			"diagram_id": checkoutFlowSummary.ID,
		})
		if hasRuleViolation(valRes, "UML-SEQ-001") {
			t.Errorf("unexpected false-positive UML-SEQ-001 violation on Order Checkout Flow: %+v", valRes.Violations)
		}
	})

	// 3. Diagram 3: System Use Cases (Use Case Diagram)
	t.Run("system_use_cases_diagram", func(t *testing.T) {
		graph := callGetDiagram(t, ctx, session, useCasesSummary.ID)

		var customerNode, placeOrderNode *vpclient.Node
		for i := range graph.Nodes {
			n := &graph.Nodes[i]
			switch n.Name {
			case "Customer":
				customerNode = n
			case "Place Order":
				placeOrderNode = n
			}
		}
		if customerNode == nil || placeOrderNode == nil {
			t.Fatalf("System Use Cases missing Customer or Place Order; nodes=%+v", graph.Nodes)
		}

		foundAssoc := false
		for _, e := range graph.Edges {
			if e.ModelType == "Association" &&
				((e.SourceID == customerNode.ID && e.TargetID == placeOrderNode.ID) ||
					(e.SourceID == placeOrderNode.ID && e.TargetID == customerNode.ID)) {
				foundAssoc = true
				break
			}
		}
		if !foundAssoc {
			t.Errorf("System Use Cases missing Association between Customer and Place Order; edges=%+v", graph.Edges)
		}

		// Check Customer where-used diagrams and cross-diagram classifierId link from Order Checkout Flow.
		// Note: In VP 18.1, IInteractionActor on InteractionDiagram is a separate model element referencing IActor
		// via referencedActor (exposed as classifierId), so IActor.getDiagramElements() reports direct IActor views.
		customerElem := callGetElementFull(t, ctx, session, customerNode.ModelElementID)
		foundUcDiagram := false
		for _, d := range customerElem.Diagrams {
			if d.ID == useCasesSummary.ID {
				foundUcDiagram = true
			}
		}
		if !foundUcDiagram {
			t.Errorf("Customer diagrams missing System Use Cases (%s); got %+v", useCasesSummary.ID, customerElem.Diagrams)
		}
		if customerSeqClassifierID != customerNode.ModelElementID {
			t.Errorf("Order Checkout Flow Customer classifierId = %q, want IActor modelElementId %q",
				customerSeqClassifierID, customerNode.ModelElementID)
		}

		// Check Place Order sub-diagram and Flow of Events
		if !slices.Contains(placeOrderNode.SubDiagramIDs, checkoutFlowSummary.ID) {
			t.Errorf("Place Order node subDiagramIds = %v, want to contain %q", placeOrderNode.SubDiagramIDs, checkoutFlowSummary.ID)
		}

		placeOrderElem := callGetElementFull(t, ctx, session, placeOrderNode.ModelElementID)
		foundSubDiagram := false
		for _, sd := range placeOrderElem.SubDiagrams {
			if sd.ID == checkoutFlowSummary.ID {
				foundSubDiagram = true
				break
			}
		}
		if !foundSubDiagram {
			t.Errorf("Place Order subDiagrams = %+v, want to contain Order Checkout Flow (%s)", placeOrderElem.SubDiagrams, checkoutFlowSummary.ID)
		}

		if placeOrderElem.UseCase == nil {
			t.Fatalf("Place Order missing useCase details: %+v", placeOrderElem)
		}
		if placeOrderElem.UseCase.PreConditions == "" || placeOrderElem.UseCase.PostConditions == "" {
			t.Errorf("Place Order expected non-empty pre/post conditions, got pre=%q post=%q",
				placeOrderElem.UseCase.PreConditions, placeOrderElem.UseCase.PostConditions)
		}
		if len(placeOrderElem.UseCase.Scenarios) == 0 {
			t.Errorf("Place Order expected non-empty scenarios, got %+v", placeOrderElem.UseCase)
		} else if len(placeOrderElem.UseCase.Scenarios[0].Steps) != 3 {
			t.Errorf("Place Order main scenario steps = %d, want 3: %+v",
				len(placeOrderElem.UseCase.Scenarios[0].Steps), placeOrderElem.UseCase.Scenarios[0].Steps)
		}
		if len(placeOrderElem.UseCase.Flows) == 0 {
			t.Errorf("Place Order expected non-empty tabular flows of events, got %+v", placeOrderElem.UseCase)
		} else if len(placeOrderElem.UseCase.Flows[0].Items) != 3 {
			t.Errorf("Place Order main flow items = %d, want 3: %+v",
				len(placeOrderElem.UseCase.Flows[0].Items), placeOrderElem.UseCase.Flows[0].Items)
		}
	})

	// 4. Repository search (vp_search_elements)
	t.Run("vp_search_elements_contract", func(t *testing.T) {
		// q=Order
		orderSearch := callSearchElements(t, ctx, session, map[string]any{"q": "Order", "limit": 50})
		orderNames := make([]string, 0, len(orderSearch.Items))
		for _, item := range orderSearch.Items {
			orderNames = append(orderNames, item.Name)
		}
		if !slices.Contains(orderNames, "OrderService") || !slices.Contains(orderNames, "Place Order") {
			t.Errorf("vp_search_elements(q=Order) items=%v, want to contain OrderService and Place Order", orderNames)
		}

		// model_type=UseCase
		ucSearch := callSearchElements(t, ctx, session, map[string]any{"model_type": "UseCase", "limit": 50})
		foundPlaceOrder := false
		for _, item := range ucSearch.Items {
			if item.ModelType != "UseCase" {
				t.Errorf("vp_search_elements(model_type=UseCase) returned unexpected modelType %q", item.ModelType)
			}
			if item.Name == "Place Order" {
				foundPlaceOrder = true
			}
		}
		if !foundPlaceOrder {
			t.Errorf("vp_search_elements(model_type=UseCase) did not find Place Order; items=%+v", ucSearch.Items)
		}

		// stereotype=service
		serviceSearch := callSearchElements(t, ctx, session, map[string]any{"stereotype": "service", "limit": 50})
		foundOrderService := false
		for _, item := range serviceSearch.Items {
			if !slices.Contains(item.Stereotypes, "service") {
				t.Errorf("vp_search_elements(stereotype=service) returned element without 'service' stereotype: %+v", item)
			}
			if item.Name == "OrderService" {
				foundOrderService = true
			}
		}
		if !foundOrderService {
			t.Errorf("vp_search_elements(stereotype=service) did not find OrderService; items=%+v", serviceSearch.Items)
		}
	})
}

func callGetDiagramWithOptions(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID string, includeBounds, includeDocs bool) *vpclient.DiagramGraph {
	t.Helper()

	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_diagram",
		Arguments: map[string]any{
			"diagram_id":     diagramID,
			"include_bounds": includeBounds,
			"include_docs":   includeDocs,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_diagram(%q) failed: %v", diagramID, err)
	}
	if res.IsError {
		t.Fatalf("vp_get_diagram(%q) returned error: %s", diagramID, extractToolText(t, res))
	}

	var graph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &graph); err != nil {
		t.Fatalf("unmarshal vp_get_diagram(%q) response: %v", diagramID, err)
	}
	return &graph
}

func callGetElementFull(t *testing.T, ctx context.Context, session *mcp.ClientSession, elementID string) *vpclient.ElementDetails {
	t.Helper()

	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_element",
		Arguments: map[string]any{
			"element_id":            elementID,
			"include_children":      true,
			"include_relationships": true,
			"include_diagrams":      true,
			"include_tagged_values": true,
			"include_scenarios":     true,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_element(%q) failed: %v", elementID, err)
	}
	if res.IsError {
		t.Fatalf("vp_get_element(%q) returned error: %s", elementID, extractToolText(t, res))
	}

	var elem vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &elem); err != nil {
		t.Fatalf("unmarshal vp_get_element(%q) response: %v", elementID, err)
	}
	return &elem
}

func callSearchElements(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.ElementSearchResult {
	t.Helper()

	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_search_elements",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_search_elements(%+v) failed: %v", args, err)
	}
	if res.IsError {
		t.Fatalf("vp_search_elements(%+v) returned error: %s", args, extractToolText(t, res))
	}

	var out vpclient.ElementSearchResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_search_elements(%+v) response: %v", args, err)
	}
	return &out
}
