//go:build live

package e2e_test

import (
	"context"
	"encoding/json"
	"encoding/xml"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	goldenBpmnDiagramName  = "Golden OMG BPMN 2.0 — Pizza Collaboration"
	goldenBpmnSnapshotFile = "omg_bpmn20_pizza_collaboration.snapshot.json"
)

// TestGoldenOmgBpmn20PizzaCollaborationLive authors the canonical OMG
// "BPMN 2.0 by Example" (Section 3.3 / Figure 10 — Pizza Collaboration)
// collaboration diagram via atomic vp_batch_mutate + vp_layout_diagram and
// verifies it against all 4 mandatory oracles:
//  1. Built-in linter (vp_validate_diagram: 0 errors, 0 warnings),
//  2. Semantic snapshot (modeldiff ModeGolden: 0 diff, 0 wire violations),
//  3. Pure-Go SVG geometric invariants (AssertSVGInvariants), and
//  4. Official OMG BPMN 2.0 XSD offline validation (xmllint --nonet --noout --schema BPMN20.xsd)
//     plus explicit <participant name="..."> and <lane name="..."> assertions.
func TestGoldenOmgBpmn20PizzaCollaborationLive(t *testing.T) {
	session, client, health, closeSession := connectLiveMCPSession(t)
	t.Cleanup(closeSession)

	if health.Capabilities != nil &&
		(!health.Capabilities.SupportsDiagramType("BusinessProcessDiagram") ||
			!health.Capabilities.SupportsExportFormat("bpmn_xml")) {
		t.Skipf(
			"skipping BPMN 2.0 golden live test: active VP edition (tier=%s) does not support BusinessProcessDiagram + bpmn_xml",
			health.Capabilities.EditionTier,
		)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	// Enforce unique (diagramType, name) across the sandbox project.
	existingDiagrams, err := client.ListDiagrams(ctx)
	if err != nil {
		t.Fatalf("ListDiagrams before creation: %v", err)
	}
	for _, d := range existingDiagrams {
		if d.Type == "BusinessProcessDiagram" && d.Name == goldenBpmnDiagramName {
			t.Fatalf(
				"duplicate (diagramType, name) detected before creation: (%q, %q) already exists with id=%s",
				d.Type, d.Name, d.ID,
			)
		}
	}

	tracker := newLiveArtifactTracker(t, ctx, session, client)

	batchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": pizzaCollaborationBatchOps(),
	})
	var batch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(batchRaw), &batch); err != nil {
		t.Fatalf("unmarshal Pizza Collaboration batch: %v", err)
	}

	diagID := batch.Aliases["bpmn_diag"]
	tracker.trackDiagram(diagID, goldenBpmnDiagramName, "BusinessProcessDiagram")
	tracker.trackElement(batch.Aliases["pool_customer"])
	tracker.trackElement(batch.Aliases["pool_vendor"])

	// Confirm uniqueness of (diagramType, name) post-creation.
	postDiagrams, err := client.ListDiagrams(ctx)
	if err != nil {
		t.Fatalf("ListDiagrams after creation: %v", err)
	}
	matchCount := 0
	for _, d := range postDiagrams {
		if d.Type == "BusinessProcessDiagram" && d.Name == goldenBpmnDiagramName {
			matchCount++
		}
	}
	if matchCount != 1 {
		t.Fatalf("expected exactly 1 diagram matching (BusinessProcessDiagram, %q), found %d", goldenBpmnDiagramName, matchCount)
	}

	// Oracle 1: Built-in Linter (0 errors, 0 warnings).
	t.Run("Oracle1_Linter", func(t *testing.T) {
		valRaw := callLiveToolText(t, ctx, session, "vp_validate_diagram", map[string]any{
			"diagram_id": diagID,
		})
		var valRes vpclient.DiagramValidationResult
		if err := json.Unmarshal([]byte(valRaw), &valRes); err != nil {
			t.Fatalf("unmarshal vp_validate_diagram(%s): %v", diagID, err)
		}
		if valRes.Summary.ErrorCount != 0 || valRes.Summary.WarningCount != 0 {
			t.Fatalf(
				"expected 0 errors and 0 warnings from vp_validate_diagram(%s), got errors=%d warnings=%d violations=%+v",
				diagID, valRes.Summary.ErrorCount, valRes.Summary.WarningCount, valRes.Violations,
			)
		}
	})

	// Oracle 2: Semantic Snapshot (modeldiff ModeGolden: 0 diff, 0 ValidateWire violations).
	t.Run("Oracle2_SemanticSnapshot", func(t *testing.T) {
		wire, err := client.GetDiagramSnapshot(ctx, diagID, vpclient.SnapshotOptions{})
		if err != nil {
			t.Fatalf("GetDiagramSnapshot(%s): %v", diagID, err)
		}
		if vs := modeldiff.ValidateWire(wire); len(vs) != 0 {
			t.Fatalf("snapshot wire invariant violations (%d): %+v", len(vs), vs)
		}
		canon, err := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{})
		if err != nil {
			t.Fatalf("Canonicalize(%s): %v", diagID, err)
		}
		if len(canon.Warnings) != 0 {
			t.Fatalf("expected 0 canonicalization warnings, got %d: %+v", len(canon.Warnings), canon.Warnings)
		}
		e2e.AssertMatchesGoldenSnapshot(t, canon.Snapshot, goldenFixturePath(goldenBpmnSnapshotFile), modeldiff.CompareOptions{
			Mode: modeldiff.ModeGolden,
		})
	})

	// Oracle 3: SVG Geometric Oracle + Pool/Lane Graph verification.
	// Per docs/vp-18-quirks.md §6, VP 18.1 headless Batik SVG omits <text> nodes for
	// BPPool/BPLane vertical headers (CaptionResetHelper intentionally skips them to
	// preserve VP Desktop GUI layout). Verify Pool/Lane names via vp_get_diagram +
	// modeldiff + BPMN 2.0 XML while asserting all non-container labels in SVG.
	t.Run("Oracle3_SVGGeometricInvariants", func(t *testing.T) {
		graph, err := client.GetDiagram(ctx, diagID, vpclient.GetDiagramOptions{IncludeBounds: true})
		if err != nil {
			t.Fatalf("GetDiagram(includeBounds=true, %s): %v", diagID, err)
		}
		assertGraphHasNamedNodes(t, graph, []string{
			"Customer", "Pizza Vendor", "Clerk", "Kitchen", "Delivery",
		})

		svgMarkup := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
			"diagram_id": diagramIDOrFail(t, diagID),
			"format":     "svg",
		})
		e2e.AssertSVGInvariants(t, svgMarkup, e2e.SVGOracleOptions{
			Graph: graph,
			ExpectedLabels: []string{
				"Hungry for Pizza",
				"Select Pizza",
				"Order Pizza",
				"Wait for Pizza",
				"Pizza Received",
				"60 Minutes",
				"Ask for Pizza",
				"Pay for Pizza",
				"Eat Pizza",
				"Hunger Satisfied",
				"Order Received",
				"Validate Order",
				"Order Valid?",
				"Yes",
				"No",
				"Order Cancelled",
				"Prepare Pizza",
				"Start Baking",
				"Bake Pizza",
				"Pizza Ready",
				"Oven Delay",
				"Notify Delay",
				"Delay Notified",
				"Deliver Pizza",
				"Receive Payment",
				"Order Delivered",
				"Pizza Order",
				"Pizza Delivery",
				"Payment",
			},
		})
	})

	// Oracle 4: OMG BPMN 2.0 XSD Oracle (includeVpExtensions=false).
	t.Run("Oracle4_OmgBpmn20Xsd", func(t *testing.T) {
		exported, err := client.ExportBpmnXML(ctx, diagID, false)
		if err != nil {
			t.Fatalf("ExportBpmnXML(%s, false): %v", diagID, err)
		}
		if exported.DiagramID != diagID || exported.Format != "bpmn_xml" || exported.MimeType != "application/xml" || exported.IncludeVpExtensions {
			t.Fatalf("unexpected BpmnXmlExport metadata: %+v", exported)
		}
		assertBpmnXMLParticipantsAndLanes(
			t,
			exported.XML,
			[]string{"Customer", "Pizza Vendor"},
			[]string{"Clerk", "Kitchen", "Delivery"},
		)
		e2e.AssertValidBpmnXML(t, exported.XML)
	})
}

func diagramIDOrFail(t *testing.T, id string) string {
	t.Helper()
	if strings.TrimSpace(id) == "" {
		t.Fatal("empty diagram ID")
	}
	return id
}

func assertGraphHasNamedNodes(t *testing.T, graph *vpclient.DiagramGraph, wantNames []string) {
	t.Helper()
	found := make(map[string]bool, len(graph.Nodes))
	for _, n := range graph.Nodes {
		found[n.Name] = true
	}
	for _, name := range wantNames {
		if !found[name] {
			t.Fatalf("diagram graph missing expected container node %q", name)
		}
	}
}

func assertBpmnXMLParticipantsAndLanes(t *testing.T, xmlContent string, wantParticipants, wantLanes []string) {
	t.Helper()
	dec := xml.NewDecoder(strings.NewReader(xmlContent))
	participants := make(map[string]bool)
	lanes := make(map[string]bool)
	for {
		tok, err := dec.Token()
		if err != nil {
			break
		}
		start, ok := tok.(xml.StartElement)
		if !ok {
			continue
		}
		var name string
		for _, a := range start.Attr {
			if a.Name.Local == "name" {
				name = strings.TrimSpace(a.Value)
				break
			}
		}
		switch start.Name.Local {
		case "participant":
			if name != "" {
				participants[name] = true
			}
		case "lane":
			if name != "" {
				lanes[name] = true
			}
		}
	}
	for _, p := range wantParticipants {
		if !participants[p] {
			t.Fatalf("exported BPMN 2.0 XML missing <participant name=%q>; found participants=%v", p, participants)
		}
	}
	for _, l := range wantLanes {
		if !lanes[l] {
			t.Fatalf("exported BPMN 2.0 XML missing <lane name=%q>; found lanes=%v", l, lanes)
		}
	}
}

func pizzaCollaborationBatchOps() []map[string]any {
	opElem := func(alias, modelType, name, parentRef string, bpmn map[string]any) map[string]any {
		params := map[string]any{"model_type": modelType, "name": name}
		if parentRef != "" {
			params["parent_id"] = parentRef
		}
		if bpmn != nil {
			params["bpmn"] = bpmn
		}
		return map[string]any{"op": "create_element", "alias": alias, "params": params}
	}
	opNode := func(alias, elemRef, parentShapeRef string, x, y, w, h int, collapsed *bool) map[string]any {
		params := map[string]any{
			"diagram_id":       "$ref:bpmn_diag",
			"model_element_id": elemRef,
			"x":                x,
			"y":                y,
			"width":            w,
			"height":           h,
		}
		if parentShapeRef != "" {
			params["parent_diagram_element_id"] = parentShapeRef
		}
		if collapsed != nil {
			params["collapsed"] = *collapsed
		}
		return map[string]any{"op": "add_node_to_diagram", "alias": alias, "params": params}
	}
	opFlow := func(alias, relType, fromRef, toRef, fromShRef, toShRef, name string, bpmn map[string]any) map[string]any {
		params := map[string]any{
			"relationship_type": relType,
			"from_id":           fromRef,
			"to_id":             toRef,
			"diagram_id":        "$ref:bpmn_diag",
			"from_shape_id":     fromShRef,
			"to_shape_id":       toShRef,
		}
		if name != "" {
			params["name"] = name
		}
		if bpmn != nil {
			params["bpmn"] = bpmn
		}
		return map[string]any{"op": "create_relationship", "alias": alias, "params": params}
	}

	expanded := false

	return []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "bpmn_diag",
			"params": map[string]any{
				"diagram_type":  "BusinessProcessDiagram",
				"name":          goldenBpmnDiagramName,
				"documentation": "OMG BPMN 2.0 by Example (Section 3.3 / Figure 10) — Pizza Collaboration.",
			},
		},

		// --- Customer Pool ---
		opElem("pool_customer", "BPPool", "Customer", "", nil),
		opNode("sh_pool_customer", "$ref:pool_customer", "", 40, 40, 1180, 230, nil),

		opElem("ev_hungry", "BPStartEvent", "Hungry for Pizza", "$ref:pool_customer", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_hungry", "$ref:ev_hungry", "$ref:sh_pool_customer", 100, 130, 36, 36, nil),

		opElem("tsk_select", "BPTask", "Select Pizza", "$ref:pool_customer", map[string]any{"task_type": "user"}),
		opNode("sh_tsk_select", "$ref:tsk_select", "$ref:sh_pool_customer", 180, 116, 130, 64, nil),

		opElem("tsk_order", "BPTask", "Order Pizza", "$ref:pool_customer", map[string]any{"task_type": "send"}),
		opNode("sh_tsk_order", "$ref:tsk_order", "$ref:sh_pool_customer", 350, 116, 130, 64, nil),

		opElem("gw_wait", "BPGateway", "Wait for Pizza", "$ref:pool_customer", map[string]any{"gateway_type": "event_based"}),
		opNode("sh_gw_wait", "$ref:gw_wait", "$ref:sh_pool_customer", 520, 125, 46, 46, nil),

		opElem("ev_pizza_rx", "BPIntermediateEvent", "Pizza Received", "$ref:pool_customer", map[string]any{"event_trigger": "message", "throwing": false}),
		opNode("sh_ev_pizza_rx", "$ref:ev_pizza_rx", "$ref:sh_pool_customer", 630, 74, 36, 36, nil),

		opElem("tsk_pay", "BPTask", "Pay for Pizza", "$ref:pool_customer", map[string]any{"task_type": "manual"}),
		opNode("sh_tsk_pay", "$ref:tsk_pay", "$ref:sh_pool_customer", 720, 60, 130, 64, nil),

		opElem("tsk_eat", "BPTask", "Eat Pizza", "$ref:pool_customer", map[string]any{"task_type": "manual"}),
		opNode("sh_tsk_eat", "$ref:tsk_eat", "$ref:sh_pool_customer", 900, 60, 130, 64, nil),

		opElem("ev_satisfied", "BPEndEvent", "Hunger Satisfied", "$ref:pool_customer", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_satisfied", "$ref:ev_satisfied", "$ref:sh_pool_customer", 1100, 74, 36, 36, nil),

		opElem("ev_60min", "BPIntermediateEvent", "60 Minutes", "$ref:pool_customer", map[string]any{"event_trigger": "timer"}),
		opNode("sh_ev_60min", "$ref:ev_60min", "$ref:sh_pool_customer", 630, 184, 36, 36, nil),

		opElem("tsk_ask", "BPTask", "Ask for Pizza", "$ref:pool_customer", map[string]any{"task_type": "send"}),
		opNode("sh_tsk_ask", "$ref:tsk_ask", "$ref:sh_pool_customer", 720, 170, 130, 64, nil),

		// --- Pizza Vendor Pool + 3 Lanes ---
		opElem("pool_vendor", "BPPool", "Pizza Vendor", "", nil),
		opNode("sh_pool_vendor", "$ref:pool_vendor", "", 40, 320, 1180, 560, nil),

		opElem("lane_clerk", "BPLane", "Clerk", "$ref:pool_vendor", nil),
		opNode("sh_lane_clerk", "$ref:lane_clerk", "$ref:sh_pool_vendor", 70, 320, 1150, 160, nil),

		opElem("lane_kitchen", "BPLane", "Kitchen", "$ref:pool_vendor", nil),
		opNode("sh_lane_kitchen", "$ref:lane_kitchen", "$ref:sh_pool_vendor", 70, 480, 1150, 240, nil),

		opElem("lane_delivery", "BPLane", "Delivery", "$ref:pool_vendor", nil),
		opNode("sh_lane_delivery", "$ref:lane_delivery", "$ref:sh_pool_vendor", 70, 720, 1150, 160, nil),

		// Clerk Lane flow nodes
		opElem("ev_order_rx", "BPStartEvent", "Order Received", "$ref:lane_clerk", map[string]any{"event_trigger": "message"}),
		opNode("sh_ev_order_rx", "$ref:ev_order_rx", "$ref:sh_lane_clerk", 130, 382, 36, 36, nil),

		opElem("tsk_validate", "BPTask", "Validate Order", "$ref:lane_clerk", map[string]any{"task_type": "service"}),
		opNode("sh_tsk_validate", "$ref:tsk_validate", "$ref:sh_lane_clerk", 220, 368, 130, 64, nil),

		opElem("gw_valid", "BPGateway", "Order Valid?", "$ref:lane_clerk", map[string]any{"gateway_type": "exclusive"}),
		opNode("sh_gw_valid", "$ref:gw_valid", "$ref:sh_lane_clerk", 410, 377, 46, 46, nil),

		opElem("ev_cancelled", "BPEndEvent", "Order Cancelled", "$ref:lane_clerk", map[string]any{"event_trigger": "message"}),
		opNode("sh_ev_cancelled", "$ref:ev_cancelled", "$ref:sh_lane_clerk", 560, 382, 36, 36, nil),

		// Kitchen Lane: Embedded SubProcess + internal flow + Non-Interrupting Boundary Timer
		opElem("sub_prepare", "BPSubProcess", "Prepare Pizza", "$ref:lane_kitchen", map[string]any{"sub_process_type": "embedded"}),
		opNode("sh_sub_prepare", "$ref:sub_prepare", "$ref:sh_lane_kitchen", 180, 500, 420, 160, &expanded),

		opElem("ev_bake_start", "BPStartEvent", "Start Baking", "$ref:sub_prepare", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_bake_start", "$ref:ev_bake_start", "$ref:sh_sub_prepare", 215, 562, 36, 36, nil),

		opElem("tsk_bake", "BPTask", "Bake Pizza", "$ref:sub_prepare", map[string]any{"task_type": "manual"}),
		opNode("sh_tsk_bake", "$ref:tsk_bake", "$ref:sh_sub_prepare", 310, 548, 130, 64, nil),

		opElem("ev_bake_end", "BPEndEvent", "Pizza Ready", "$ref:sub_prepare", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_bake_end", "$ref:ev_bake_end", "$ref:sh_sub_prepare", 510, 562, 36, 36, nil),

		opElem("ev_oven_delay", "BPIntermediateEvent", "Oven Delay", "", map[string]any{
			"event_trigger":  "timer",
			"interrupting":   false,
			"attached_to_id": "$ref:sub_prepare",
		}),
		opNode("sh_ev_oven_delay", "$ref:ev_oven_delay", "$ref:sh_sub_prepare", 530, 642, 36, 36, nil),

		opElem("tsk_notify_delay", "BPTask", "Notify Delay", "$ref:lane_kitchen", map[string]any{"task_type": "send"}),
		opNode("sh_tsk_notify_delay", "$ref:tsk_notify_delay", "$ref:sh_lane_kitchen", 690, 570, 140, 64, nil),

		opElem("ev_delay_notified", "BPEndEvent", "Delay Notified", "$ref:lane_kitchen", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_delay_notified", "$ref:ev_delay_notified", "$ref:sh_lane_kitchen", 900, 584, 36, 36, nil),

		// Delivery Lane flow nodes
		opElem("tsk_deliver", "BPTask", "Deliver Pizza", "$ref:lane_delivery", map[string]any{"task_type": "manual"}),
		opNode("sh_tsk_deliver", "$ref:tsk_deliver", "$ref:sh_lane_delivery", 540, 768, 140, 64, nil),

		opElem("tsk_rx_payment", "BPTask", "Receive Payment", "$ref:lane_delivery", map[string]any{"task_type": "user"}),
		opNode("sh_tsk_rx_payment", "$ref:tsk_rx_payment", "$ref:sh_lane_delivery", 760, 768, 140, 64, nil),

		opElem("ev_delivered", "BPEndEvent", "Order Delivered", "$ref:lane_delivery", map[string]any{"event_trigger": "none"}),
		opNode("sh_ev_delivered", "$ref:ev_delivered", "$ref:sh_lane_delivery", 990, 782, 36, 36, nil),

		// --- Customer SequenceFlows ---
		opFlow("sf_c1", "BPSequenceFlow", "$ref:ev_hungry", "$ref:tsk_select", "$ref:sh_ev_hungry", "$ref:sh_tsk_select", "", nil),
		opFlow("sf_c2", "BPSequenceFlow", "$ref:tsk_select", "$ref:tsk_order", "$ref:sh_tsk_select", "$ref:sh_tsk_order", "", nil),
		opFlow("sf_c3", "BPSequenceFlow", "$ref:tsk_order", "$ref:gw_wait", "$ref:sh_tsk_order", "$ref:sh_gw_wait", "", nil),
		opFlow("sf_c4", "BPSequenceFlow", "$ref:gw_wait", "$ref:ev_pizza_rx", "$ref:sh_gw_wait", "$ref:sh_ev_pizza_rx", "", nil),
		opFlow("sf_c5", "BPSequenceFlow", "$ref:ev_pizza_rx", "$ref:tsk_pay", "$ref:sh_ev_pizza_rx", "$ref:sh_tsk_pay", "", nil),
		opFlow("sf_c6", "BPSequenceFlow", "$ref:tsk_pay", "$ref:tsk_eat", "$ref:sh_tsk_pay", "$ref:sh_tsk_eat", "", nil),
		opFlow("sf_c7", "BPSequenceFlow", "$ref:tsk_eat", "$ref:ev_satisfied", "$ref:sh_tsk_eat", "$ref:sh_ev_satisfied", "", nil),
		opFlow("sf_c8", "BPSequenceFlow", "$ref:gw_wait", "$ref:ev_60min", "$ref:sh_gw_wait", "$ref:sh_ev_60min", "", nil),
		opFlow("sf_c9", "BPSequenceFlow", "$ref:ev_60min", "$ref:tsk_ask", "$ref:sh_ev_60min", "$ref:sh_tsk_ask", "", nil),
		opFlow("sf_c10", "BPSequenceFlow", "$ref:tsk_ask", "$ref:gw_wait", "$ref:sh_tsk_ask", "$ref:sh_gw_wait", "", nil),

		// --- Pizza Vendor SequenceFlows ---
		opFlow("sf_v1", "BPSequenceFlow", "$ref:ev_order_rx", "$ref:tsk_validate", "$ref:sh_ev_order_rx", "$ref:sh_tsk_validate", "", nil),
		opFlow("sf_v2", "BPSequenceFlow", "$ref:tsk_validate", "$ref:gw_valid", "$ref:sh_tsk_validate", "$ref:sh_gw_valid", "", nil),
		opFlow("sf_v_yes", "BPSequenceFlow", "$ref:gw_valid", "$ref:sub_prepare", "$ref:sh_gw_valid", "$ref:sh_sub_prepare", "Yes", map[string]any{
			"condition_type":       "expression",
			"condition_expression": "valid == true",
		}),
		opFlow("sf_v_no", "BPSequenceFlow", "$ref:gw_valid", "$ref:ev_cancelled", "$ref:sh_gw_valid", "$ref:sh_ev_cancelled", "No", map[string]any{
			"is_default": true,
		}),
		opFlow("sf_sub1", "BPSequenceFlow", "$ref:ev_bake_start", "$ref:tsk_bake", "$ref:sh_ev_bake_start", "$ref:sh_tsk_bake", "", nil),
		opFlow("sf_sub2", "BPSequenceFlow", "$ref:tsk_bake", "$ref:ev_bake_end", "$ref:sh_tsk_bake", "$ref:sh_ev_bake_end", "", nil),
		opFlow("sf_delay1", "BPSequenceFlow", "$ref:ev_oven_delay", "$ref:tsk_notify_delay", "$ref:sh_ev_oven_delay", "$ref:sh_tsk_notify_delay", "", nil),
		opFlow("sf_delay2", "BPSequenceFlow", "$ref:tsk_notify_delay", "$ref:ev_delay_notified", "$ref:sh_tsk_notify_delay", "$ref:sh_ev_delay_notified", "", nil),
		opFlow("sf_v3", "BPSequenceFlow", "$ref:sub_prepare", "$ref:tsk_deliver", "$ref:sh_sub_prepare", "$ref:sh_tsk_deliver", "", nil),
		opFlow("sf_v4", "BPSequenceFlow", "$ref:tsk_deliver", "$ref:tsk_rx_payment", "$ref:sh_tsk_deliver", "$ref:sh_tsk_rx_payment", "", nil),
		opFlow("sf_v5", "BPSequenceFlow", "$ref:tsk_rx_payment", "$ref:ev_delivered", "$ref:sh_tsk_rx_payment", "$ref:sh_ev_delivered", "", nil),

		// --- Cross-Pool MessageFlows ---
		opFlow("mf_order", "BPMessageFlow", "$ref:tsk_order", "$ref:ev_order_rx", "$ref:sh_tsk_order", "$ref:sh_ev_order_rx", "Pizza Order", map[string]any{"message_name": "Pizza Order"}),
		opFlow("mf_delivery", "BPMessageFlow", "$ref:tsk_deliver", "$ref:ev_pizza_rx", "$ref:sh_tsk_deliver", "$ref:sh_ev_pizza_rx", "Pizza Delivery", map[string]any{"message_name": "Pizza Delivery"}),
		opFlow("mf_payment", "BPMessageFlow", "$ref:tsk_pay", "$ref:tsk_rx_payment", "$ref:sh_tsk_pay", "$ref:sh_tsk_rx_payment", "Payment", map[string]any{"message_name": "Payment"}),

		// --- Auto-Layout ---
		{
			"op": "layout_diagram",
			"params": map[string]any{
				"diagram_id": "$ref:bpmn_diag",
			},
		},
	}
}
