//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestBpmnReadContract(t *testing.T) {
	requireBridgeOnline(t)

	// Run the entire BPMN read verification in strict --read-only mode.
	session, cleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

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

	orderBpmn, hasOrderBpmn := diagramsByName["Order Fulfillment (BPMN)"]
	paymentSubBpmn, hasPaymentSub := diagramsByName["Payment Sub-Process (BPMN)"]
	if !hasOrderBpmn || !hasPaymentSub {
		t.Skip(`skipping BPMN 2.0 read contract test: "Order Fulfillment (BPMN)" diagram not present in active project (requires VP Standard Edition or higher to generate)`)
	}

	if orderBpmn.Type != "BusinessProcessDiagram" {
		t.Fatalf("Order Fulfillment (BPMN) type = %q, want BusinessProcessDiagram", orderBpmn.Type)
	}

	graph := callGetDiagramWithOptions(t, ctx, session, orderBpmn.ID, false, false)

	nodesByName := make(map[string]vpclient.Node, len(graph.Nodes))
	for _, n := range graph.Nodes {
		if n.Name != "" {
			nodesByName[n.Name] = n
		}
	}

	t.Run("diagram_nodes_bpmn_summaries", func(t *testing.T) {
		requireNode := func(name string) vpclient.Node {
			t.Helper()
			n, ok := nodesByName[name]
			if !ok {
				t.Fatalf("missing BPMN node %q in diagram; nodes=%+v", name, graph.Nodes)
			}
			if n.Bpmn == nil {
				t.Fatalf("expected bpmn summary on node %q, got nil", name)
			}
			return n
		}

		// Pools
		customerPool := requireNode("Customer")
		if customerPool.Bpmn.ElementKind != "pool" || customerPool.Bpmn.BlackBox == nil || !*customerPool.Bpmn.BlackBox {
			t.Errorf("Customer pool bpmn = %+v, want blackBox=true", customerPool.Bpmn)
		}
		orderPool := requireNode("Order Fulfillment")
		if orderPool.Bpmn.ElementKind != "pool" || orderPool.Bpmn.BlackBox == nil || *orderPool.Bpmn.BlackBox {
			t.Errorf("Order Fulfillment pool bpmn = %+v, want blackBox=false", orderPool.Bpmn)
		}

		// Nested Lanes
		opsLane := requireNode("Operations")
		if opsLane.ParentID != orderPool.ID {
			t.Errorf("Operations lane parentId = %q, want %q", opsLane.ParentID, orderPool.ID)
		}
		whLane := requireNode("Warehouse")
		if whLane.ParentID != opsLane.ID {
			t.Errorf("Warehouse lane parentId = %q, want %q", whLane.ParentID, opsLane.ID)
		}

		// Tasks
		validateOrder := requireNode("Validate Order")
		if validateOrder.Bpmn.TaskType != "service" || validateOrder.Bpmn.LoopType != "mi_parallel" {
			t.Errorf("Validate Order bpmn = %+v, want service/mi_parallel", validateOrder.Bpmn)
		}
		approveManually := requireNode("Approve Manually")
		if approveManually.Bpmn.TaskType != "user" || approveManually.Bpmn.LoopType != "standard" {
			t.Errorf("Approve Manually bpmn = %+v, want user/standard", approveManually.Bpmn)
		}
		refundPayment := requireNode("Refund Payment")
		if refundPayment.Bpmn.TaskType != "manual" || refundPayment.Bpmn.IsForCompensation == nil || !*refundPayment.Bpmn.IsForCompensation {
			t.Errorf("Refund Payment bpmn = %+v, want manual/isForCompensation=true", refundPayment.Bpmn)
		}

		// SubProcesses (expanded vs collapsed+adHoc)
		fulfillItems := requireNode("Fulfill Items")
		if fulfillItems.Bpmn.ElementKind != "sub_process" || fulfillItems.Bpmn.Collapsed == nil || *fulfillItems.Bpmn.Collapsed {
			t.Errorf("Fulfill Items bpmn = %+v, want collapsed=false", fulfillItems.Bpmn)
		}
		packParcel := requireNode("Pack Parcel")
		if packParcel.ParentID != fulfillItems.ID {
			t.Errorf("Pack Parcel parentId = %q, want %q", packParcel.ParentID, fulfillItems.ID)
		}
		processPayment := requireNode("Process Payment")
		if processPayment.Bpmn.Collapsed == nil || !*processPayment.Bpmn.Collapsed || processPayment.Bpmn.AdHoc == nil || !*processPayment.Bpmn.AdHoc {
			t.Errorf("Process Payment bpmn = %+v, want collapsed=true, adHoc=true", processPayment.Bpmn)
		}

		// Call Activity
		runAudit := requireNode("Run External Audit")
		if runAudit.Bpmn.ElementKind != "call_activity" || runAudit.Bpmn.CalledElementID != processPayment.ModelElementID {
			t.Errorf("Run External Audit bpmn = %+v, want calledElementId=%q", runAudit.Bpmn, processPayment.ModelElementID)
		}

		// Events
		orderReceived := requireNode("Order Received")
		if orderReceived.Bpmn.EventPosition != "start" || orderReceived.Bpmn.EventTrigger != "message" {
			t.Errorf("Order Received bpmn = %+v, want start/message", orderReceived.Bpmn)
		}
		slaTimeout := requireNode("SLA Timeout")
		if slaTimeout.Bpmn.EventPosition != "intermediate" || slaTimeout.Bpmn.EventTrigger != "timer" ||
			slaTimeout.Bpmn.AttachedToID != approveManually.ModelElementID ||
			slaTimeout.Bpmn.Interrupting == nil || *slaTimeout.Bpmn.Interrupting {
			t.Errorf("SLA Timeout bpmn = %+v, want non-interrupting timer attached to %q", slaTimeout.Bpmn, approveManually.ModelElementID)
		}
		stockReplenished := requireNode("Stock Replenished")
		if stockReplenished.Bpmn.EventTrigger != "conditional" {
			t.Errorf("Stock Replenished bpmn = %+v, want eventTrigger=conditional", stockReplenished.Bpmn)
		}
		orderCompleted := requireNode("Order Completed")
		if orderCompleted.Bpmn.EventPosition != "end" || orderCompleted.Bpmn.EventTrigger != "none" {
			t.Errorf("Order Completed bpmn = %+v, want end/none", orderCompleted.Bpmn)
		}
		orderAborted := requireNode("Order Aborted")
		if orderAborted.Bpmn.EventPosition != "end" || orderAborted.Bpmn.EventTrigger != "terminate" {
			t.Errorf("Order Aborted bpmn = %+v, want end/terminate", orderAborted.Bpmn)
		}

		// Gateways
		inStockGw := requireNode("In Stock?")
		if inStockGw.Bpmn.GatewayType != "exclusive" {
			t.Errorf("In Stock? bpmn = %+v, want exclusive", inStockGw.Bpmn)
		}
		splitGw := requireNode("Split Fulfillment")
		if splitGw.Bpmn.GatewayType != "parallel" {
			t.Errorf("Split Fulfillment bpmn = %+v, want parallel", splitGw.Bpmn)
		}
	})

	t.Run("diagram_edges_bpmn_summaries", func(t *testing.T) {
		var sawExpr, sawDefault, sawMessage bool
		for _, e := range graph.Edges {
			if e.Bpmn == nil {
				continue
			}
			if e.Bpmn.ElementKind == "sequence_flow" && e.Bpmn.ConditionType == "expression" && e.Bpmn.ConditionExpression == "inStock == true" {
				sawExpr = true
			}
			if e.Bpmn.ElementKind == "sequence_flow" && e.Bpmn.ConditionType == "default" && e.Bpmn.IsDefault != nil && *e.Bpmn.IsDefault {
				sawDefault = true
			}
			if e.Bpmn.ElementKind == "message_flow" && e.Bpmn.MessageName == "Order Request" {
				sawMessage = true
			}
		}
		if !sawExpr || !sawDefault || !sawMessage {
			t.Errorf("missing expected BPMN edges (expr=%v default=%v msg=%v); edges=%+v", sawExpr, sawDefault, sawMessage, graph.Edges)
		}
	})

	t.Run("vp_get_element_deep_bpmn_inspection", func(t *testing.T) {
		customerPool := nodesByName["Customer"]
		customerDetails := callGetElement(t, ctx, session, customerPool.ModelElementID, nil)
		if customerDetails.Bpmn == nil || customerDetails.Bpmn.ElementKind != "pool" ||
			customerDetails.Bpmn.BlackBox == nil || !*customerDetails.Bpmn.BlackBox {
			t.Errorf("Customer pool details = %+v, want pool with blackBox=true", customerDetails.Bpmn)
		}

		whLane := nodesByName["Warehouse"]
		opsLane := nodesByName["Operations"]
		orderPool := nodesByName["Order Fulfillment"]

		whDetails := callGetElement(t, ctx, session, whLane.ModelElementID, nil)
		if whDetails.Bpmn == nil || whDetails.Bpmn.ElementKind != "lane" ||
			whDetails.Bpmn.PoolID != orderPool.ModelElementID ||
			whDetails.Bpmn.ParentLaneID != opsLane.ModelElementID {
			t.Errorf("Warehouse lane details = %+v, want poolId=%q parentLaneId=%q", whDetails.Bpmn, orderPool.ModelElementID, opsLane.ModelElementID)
		}

		// Deeply nested task lookup via findModelElementById
		packParcel := nodesByName["Pack Parcel"]
		packDetails := callGetElement(t, ctx, session, packParcel.ModelElementID, nil)
		if packDetails.Bpmn == nil || packDetails.Bpmn.ElementKind != "task" {
			t.Errorf("Pack Parcel details = %+v, want task", packDetails.Bpmn)
		}

		// Collapsed SubProcess linked sub-diagram
		processPayment := nodesByName["Process Payment"]
		ppDetails := callGetElement(t, ctx, session, processPayment.ModelElementID, nil)
		foundSub := false
		for _, sd := range ppDetails.SubDiagrams {
			if sd.ID == paymentSubBpmn.ID {
				foundSub = true
				break
			}
		}
		if !foundSub {
			t.Errorf("Process Payment subDiagrams = %+v, want to contain %q", ppDetails.SubDiagrams, paymentSubBpmn.ID)
		}
	})

	t.Run("export_bpmn_diagram_png", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": orderBpmn.ID,
				"format":     "png",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_export_diagram_image failed: err=%v res=%v", err, res)
		}
		var pngBytes []byte
		for _, c := range res.Content {
			if ic, ok := c.(*mcp.ImageContent); ok {
				if len(ic.Data) > 0 {
					pngBytes = ic.Data
				}
			}
		}
		if len(pngBytes) == 0 {
			// Fallback if encoded in text JSON
			var exp vpclient.DiagramImageExport
			if err := json.Unmarshal([]byte(extractToolText(t, res)), &exp); err == nil && exp.DataBase64 != "" {
				pngBytes, _ = base64.StdEncoding.DecodeString(exp.DataBase64)
			}
		}
		if len(pngBytes) < 8 || !bytes.Equal(pngBytes[:8], pngMagicBytes) {
			t.Fatalf("exported BPMN diagram image did not start with PNG magic bytes (len=%d)", len(pngBytes))
		}
	})
}

func TestUmlDiagramsHaveNoBpmnNoise(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	listRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
	if err != nil || listRes.IsError {
		t.Fatalf("vp_list_diagrams failed: err=%v res=%v", err, listRes)
	}
	var listOut mcpserver.ListDiagramsOutput
	if err := json.Unmarshal([]byte(extractToolText(t, listRes)), &listOut); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams: %v", err)
	}
	for _, d := range listOut.Diagrams {
		if d.Name != "Core Domain" {
			continue
		}
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_get_diagram",
			Arguments: map[string]any{"diagram_id": d.ID},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_get_diagram Core Domain failed: err=%v res=%v", err, res)
		}
		raw := extractToolText(t, res)
		if strings.Contains(raw, `"bpmn"`) {
			t.Fatalf("UML diagram Core Domain response must not contain bpmn key: %s", raw)
		}
		return
	}
	t.Skip("Core Domain diagram not found")
}

func TestBpmnXmlExportEndpointE2E(t *testing.T) {
	requireBridgeOnline(t)

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf("Health: %v", err)
	}
	diagrams, err := client.ListDiagrams(ctx)
	if err != nil {
		t.Fatalf("ListDiagrams: %v", err)
	}
	byName := make(map[string]vpclient.DiagramSummary, len(diagrams))
	for _, d := range diagrams {
		byName[d.Name] = d
	}

	// 1. 404 Not Found on unknown diagram ID.
	t.Run("404_unknown_diagram", func(t *testing.T) {
		_, err := client.ExportBpmnXML(ctx, "nonexistent-bpmn-xml-id", false)
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusNotFound {
			t.Fatalf("expected 404 APIError, got %v", err)
		}
	})

	// 2. 422 Unprocessable Entity on non-BPMN diagram (ClassDiagram).
	t.Run("422_non_bpmn_diagram", func(t *testing.T) {
		classDiag, ok := byName["Core Domain"]
		if !ok {
			t.Skip("Core Domain ClassDiagram not found in active project")
		}
		_, err := client.ExportBpmnXML(ctx, classDiag.ID, false)
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusUnprocessableEntity {
			t.Fatalf("expected 422 APIError for ClassDiagram, got %v", err)
		}
		if !strings.Contains(apiErr.Message, "ClassDiagram") || !strings.Contains(apiErr.Message, "BusinessProcessDiagram") {
			t.Fatalf("expected actionable 422 message mentioning ClassDiagram and BusinessProcessDiagram, got %q", apiErr.Message)
		}
	})

	// 3. 400 Bad Request on invalid includeVpExtensions parameter.
	t.Run("400_invalid_includeVpExtensions", func(t *testing.T) {
		targetID := "any-valid-id"
		if classDiag, ok := byName["Core Domain"]; ok {
			targetID = classDiag.ID
		}
		req, err := http.NewRequestWithContext(
			ctx,
			http.MethodGet,
			testEnv.baseURL+"/diagrams/"+targetID+"/bpmn-xml?includeVpExtensions=invalid",
			nil,
		)
		if err != nil {
			t.Fatalf("NewRequest: %v", err)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatalf("GET invalid includeVpExtensions: %v", err)
		}
		defer resp.Body.Close()
		body, _ := io.ReadAll(resp.Body)
		if resp.StatusCode != http.StatusBadRequest {
			t.Fatalf("expected 400 Bad Request, got %d: %s", resp.StatusCode, string(body))
		}
		if !strings.Contains(string(body), "true") || !strings.Contains(string(body), "false") {
			t.Fatalf("expected 400 body to state valid values true/false, got: %s", string(body))
		}
	})

	// 4. 200 OK on BusinessProcessDiagram when edition supports BPMN XML export.
	t.Run("200_bpmn_diagram", func(t *testing.T) {
		if health.Capabilities != nil &&
			(!health.Capabilities.SupportsDiagramType("BusinessProcessDiagram") ||
				!health.Capabilities.SupportsExportFormat("bpmn_xml")) {
			t.Skipf("active VP edition (tier=%s) does not advertise BusinessProcessDiagram + bpmn_xml", health.Capabilities.EditionTier)
		}
		bpmnDiag, ok := byName["Order Fulfillment (BPMN)"]
		if !ok {
			t.Skip(`"Order Fulfillment (BPMN)" not present in active project`)
		}
		exported, err := client.ExportBpmnXML(ctx, bpmnDiag.ID, false)
		if err != nil {
			t.Fatalf("ExportBpmnXML(%s): %v", bpmnDiag.ID, err)
		}
		if exported.DiagramID != bpmnDiag.ID ||
			exported.Format != "bpmn_xml" ||
			exported.MimeType != "application/xml" ||
			exported.IncludeVpExtensions {
			t.Fatalf("unexpected BpmnXmlExport metadata: %+v", exported)
		}
		if !strings.Contains(exported.XML, "<definitions") || !strings.Contains(exported.XML, "<participant") {
			t.Fatalf("expected BPMN 2.0 XML with <definitions and <participant, got len=%d", len(exported.XML))
		}
	})
}
