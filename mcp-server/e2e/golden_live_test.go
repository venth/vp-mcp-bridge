//go:build live

package e2e_test

import (
	"context"
	"encoding/json"
	"math"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	goldenClassDiagramName = "Golden UML 2.5 — Order Domain"
	goldenSeqDiagramName   = "Golden UML 2.5 — Order Checkout Sequence"
	goldenReqDiagramName   = "Golden SysML — Braking Safety Requirements"
)

func goldenFixturePath(filename string) string {
	return filepath.Join("testdata", "golden", filename)
}

func assertAllThreeOracles(
	t *testing.T,
	ctx context.Context,
	session *mcp.ClientSession,
	client *vpclient.Client,
	diagramID string,
	goldenFile string,
	expectedLabels []string,
) (string, *vpclient.DiagramGraph) {
	t.Helper()

	// Oracle 1: Canonical golden snapshot comparison (strict ModeGolden, 0 wire violations, 0 warnings).
	wire, err := client.GetDiagramSnapshot(ctx, diagramID, vpclient.SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetDiagramSnapshot(%s): %v", diagramID, err)
	}
	if vs := modeldiff.ValidateWire(wire); len(vs) != 0 {
		t.Fatalf("snapshot wire invariant violations (%d) for diagram %s: %+v", len(vs), diagramID, vs)
	}
	canon, err := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize(%s): %v", diagramID, err)
	}
	if len(canon.Warnings) != 0 {
		t.Fatalf("expected 0 canonicalization warnings for %s, got %d: %+v", diagramID, len(canon.Warnings), canon.Warnings)
	}
	e2e.AssertMatchesGoldenSnapshot(t, canon.Snapshot, goldenFixturePath(goldenFile), modeldiff.CompareOptions{
		Mode: modeldiff.ModeGolden,
	})

	// Oracle 2: Pure-Go SVG Geometric Invariants Oracle (vp_export_diagram_image SVG + bounds).
	graph, err := client.GetDiagram(ctx, diagramID, vpclient.GetDiagramOptions{IncludeBounds: true})
	if err != nil {
		t.Fatalf("GetDiagram(includeBounds=true, %s): %v", diagramID, err)
	}
	svgMarkup := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
		"diagram_id": diagramID,
		"format":     "svg",
	})
	e2e.AssertSVGInvariants(t, svgMarkup, e2e.SVGOracleOptions{
		ExpectedLabels: expectedLabels,
		Graph:          graph,
	})

	// Oracle 3: Deterministic diagram linter (0 errors, 0 warnings, 0 infos).
	valRaw := callLiveToolText(t, ctx, session, "vp_validate_diagram", map[string]any{
		"diagram_id": diagramID,
	})
	var valRes vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(valRaw), &valRes); err != nil {
		t.Fatalf("unmarshal vp_validate_diagram(%s): %v", diagramID, err)
	}
	if valRes.Summary.ErrorCount != 0 || valRes.Summary.WarningCount != 0 || valRes.Summary.InfoCount != 0 || len(valRes.Violations) != 0 {
		t.Fatalf(
			"expected 0 errors, 0 warnings, and 0 infos from vp_validate_diagram(%s), got errors=%d warnings=%d infos=%d violations=%+v",
			diagramID, valRes.Summary.ErrorCount, valRes.Summary.WarningCount, valRes.Summary.InfoCount, valRes.Violations,
		)
	}
	return svgMarkup, graph
}

// TestGoldenUML25OrderProcessingLive builds a specification-grade UML 2.5 model
// spanning a ClassDiagram ("Golden UML 2.5 — Order Domain") and a linked
// InteractionDiagram ("Golden UML 2.5 — Order Checkout Sequence"), and verifies
// both diagrams against all three oracles:
//   - strict ModeGolden semantic snapshot match,
//   - pure-Go SVG geometric invariants, and
//   - vp_validate_diagram (0 errors, 0 warnings, 0 infos).
func TestGoldenUML25OrderProcessingLive(t *testing.T) {
	session, client, health, closeSession := connectLiveMCPSession(t)
	t.Cleanup(closeSession)
	requireDiagramCapability(t, health, "ClassDiagram")
	requireDiagramCapability(t, health, "InteractionDiagram")

	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	tracker := newLiveArtifactTracker(t, ctx, session, client)

	// 1. Create ClassDiagram + Package + Interface + Classes + Attributes + Operations + Relationships.
	classOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "class_diag",
			"params": map[string]any{
				"diagram_type":  "ClassDiagram",
				"name":          goldenClassDiagramName,
				"documentation": "Canonical UML 2.5 Order Processing domain model.",
			},
		},
		{
			"op":    "create_element",
			"alias": "pkg_order",
			"params": map[string]any{
				"model_type": "Package",
				"name":       "OrderDomain",
			},
		},
		{
			"op":    "create_element",
			"alias": "iface_payment",
			"params": map[string]any{
				"model_type":  "Class",
				"name":        "PaymentGateway",
				"parent_id":   "$ref:pkg_order",
				"stereotypes": []string{"interface"},
			},
		},
		{
			"op":    "create_element",
			"alias": "op_gw_charge",
			"params": map[string]any{
				"model_type": "Operation",
				"name":       "charge",
				"parent_id":  "$ref:iface_payment",
				"operation": map[string]any{
					"visibility":  "public",
					"return_type": "boolean",
					"is_abstract": true,
					"parameters": []map[string]any{
						{"name": "orderId", "type": "String"},
						{"name": "amount", "type": "double"},
					},
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "cls_stripe",
			"params": map[string]any{
				"model_type": "Class",
				"name":       "StripeGateway",
				"parent_id":  "$ref:pkg_order",
			},
		},
		{
			"op":    "create_element",
			"alias": "op_stripe_charge",
			"params": map[string]any{
				"model_type": "Operation",
				"name":       "charge",
				"parent_id":  "$ref:cls_stripe",
				"operation": map[string]any{
					"visibility":  "public",
					"return_type": "boolean",
					"parameters": []map[string]any{
						{"name": "orderId", "type": "String"},
						{"name": "amount", "type": "double"},
					},
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "cls_base_order",
			"params": map[string]any{
				"model_type": "Class",
				"name":       "BaseOrder",
				"parent_id":  "$ref:pkg_order",
			},
		},
		{
			"op":    "create_element",
			"alias": "attr_order_id",
			"params": map[string]any{
				"model_type": "Attribute",
				"name":       "orderId",
				"parent_id":  "$ref:cls_base_order",
				"attribute": map[string]any{
					"visibility":   "protected",
					"type":         "String",
					"multiplicity": "1",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "cls_online_order",
			"params": map[string]any{
				"model_type": "Class",
				"name":       "OnlineOrder",
				"parent_id":  "$ref:pkg_order",
			},
		},
		{
			"op":    "create_element",
			"alias": "attr_total",
			"params": map[string]any{
				"model_type": "Attribute",
				"name":       "totalAmount",
				"parent_id":  "$ref:cls_online_order",
				"attribute": map[string]any{
					"visibility":   "private",
					"type":         "double",
					"multiplicity": "1",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "cls_order_service",
			"params": map[string]any{
				"model_type":  "Class",
				"name":        "OrderService",
				"parent_id":   "$ref:pkg_order",
				"stereotypes": []string{"service"},
			},
		},
		{
			"op":    "create_element",
			"alias": "attr_retries",
			"params": map[string]any{
				"model_type": "Attribute",
				"name":       "maxRetries",
				"parent_id":  "$ref:cls_order_service",
				"attribute": map[string]any{
					"visibility":    "private",
					"type":          "int",
					"multiplicity":  "1",
					"initial_value": "3",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "op_checkout",
			"params": map[string]any{
				"model_type": "Operation",
				"name":       "checkout",
				"parent_id":  "$ref:cls_order_service",
				"operation": map[string]any{
					"visibility":  "public",
					"return_type": "boolean",
					"parameters": []map[string]any{
						{"name": "orderId", "type": "String"},
						{"name": "amount", "type": "double"},
					},
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "op_validate",
			"params": map[string]any{
				"model_type": "Operation",
				"name":       "validateOrder",
				"parent_id":  "$ref:cls_order_service",
				"operation": map[string]any{
					"visibility":  "private",
					"return_type": "boolean",
					"parameters": []map[string]any{
						{"name": "orderId", "type": "String"},
					},
				},
			},
		},
		// Place shapes cleanly on ClassDiagram with width >= 340px for classes with full operation signatures.
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_order_service",
			"params": map[string]any{
				"diagram_id":       "$ref:class_diag",
				"model_element_id": "$ref:cls_order_service",
				"x":                40,
				"y":                60,
				"width":            340,
				"height":           130,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_payment",
			"params": map[string]any{
				"diagram_id":       "$ref:class_diag",
				"model_element_id": "$ref:iface_payment",
				"x":                460,
				"y":                60,
				"width":            340,
				"height":           110,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_stripe",
			"params": map[string]any{
				"diagram_id":       "$ref:class_diag",
				"model_element_id": "$ref:cls_stripe",
				"x":                460,
				"y":                240,
				"width":            340,
				"height":           100,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_base_order",
			"params": map[string]any{
				"diagram_id":       "$ref:class_diag",
				"model_element_id": "$ref:cls_base_order",
				"x":                40,
				"y":                260,
				"width":            220,
				"height":           90,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_online_order",
			"params": map[string]any{
				"diagram_id":       "$ref:class_diag",
				"model_element_id": "$ref:cls_online_order",
				"x":                40,
				"y":                420,
				"width":            220,
				"height":           90,
			},
		},
		// Relationships: Realization, Generalization (acyclic), Associations.
		{
			"op":    "create_relationship",
			"alias": "rel_realizes",
			"params": map[string]any{
				"relationship_type": "Realization",
				"from_id":           "$ref:cls_stripe",
				"to_id":             "$ref:iface_payment",
				"diagram_id":        "$ref:class_diag",
				"from_shape_id":     "$ref:sh_stripe",
				"to_shape_id":       "$ref:sh_payment",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_generalizes",
			"params": map[string]any{
				"relationship_type": "Generalization",
				"from_id":           "$ref:cls_online_order",
				"to_id":             "$ref:cls_base_order",
				"diagram_id":        "$ref:class_diag",
				"from_shape_id":     "$ref:sh_online_order",
				"to_shape_id":       "$ref:sh_base_order",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_uses_gateway",
			"params": map[string]any{
				"relationship_type": "Association",
				"from_id":           "$ref:cls_order_service",
				"to_id":             "$ref:iface_payment",
				"name":              "gateway",
				"diagram_id":        "$ref:class_diag",
				"from_shape_id":     "$ref:sh_order_service",
				"to_shape_id":       "$ref:sh_payment",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_manages_order",
			"params": map[string]any{
				"relationship_type": "Association",
				"from_id":           "$ref:cls_order_service",
				"to_id":             "$ref:cls_online_order",
				"name":              "orders",
				"diagram_id":        "$ref:class_diag",
				"from_shape_id":     "$ref:sh_order_service",
				"to_shape_id":       "$ref:sh_online_order",
			},
		},
		{
			"op": "layout_diagram",
			"params": map[string]any{
				"diagram_id":  "$ref:class_diag",
				"layout_type": "hierarchical",
				"orientation": "top_to_bottom",
			},
		},
	}

	classBatchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": classOps,
	})
	var classBatch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(classBatchRaw), &classBatch); err != nil {
		t.Fatalf("unmarshal class batch: %v", err)
	}

	classDiagID := classBatch.Aliases["class_diag"]
	tracker.trackDiagram(classDiagID, goldenClassDiagramName, "ClassDiagram")
	tracker.trackElement(classBatch.Aliases["pkg_order"])

	// 2. Create InteractionDiagram bound to ClassDiagram classifiers & operations,
	//    with auto-stacked messages, 4-point self-message, CombinedFragment, and explicit message_y insertion.
	seqOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "seq_diag",
			"params": map[string]any{
				"diagram_type":  "InteractionDiagram",
				"name":          goldenSeqDiagramName,
				"documentation": "Canonical UML 2.5 Order Checkout interaction sequence.",
			},
		},
		{
			"op":    "create_element",
			"alias": "ll_order",
			"params": map[string]any{
				"model_type":         "InteractionLifeLine",
				"name":               "order",
				"base_classifier_id": classBatch.Aliases["cls_online_order"],
			},
		},
		{
			"op":    "create_element",
			"alias": "ll_service",
			"params": map[string]any{
				"model_type":         "InteractionLifeLine",
				"name":               "service",
				"base_classifier_id": classBatch.Aliases["cls_order_service"],
			},
		},
		{
			"op":    "create_element",
			"alias": "ll_gateway",
			"params": map[string]any{
				"model_type":         "InteractionLifeLine",
				"name":               "gateway",
				"base_classifier_id": classBatch.Aliases["cls_stripe"],
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_ll_order",
			"params": map[string]any{
				"diagram_id":       "$ref:seq_diag",
				"model_element_id": "$ref:ll_order",
				"x":                60,
				"y":                40,
				"width":            140,
				"height":           490,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_ll_service",
			"params": map[string]any{
				"diagram_id":       "$ref:seq_diag",
				"model_element_id": "$ref:ll_service",
				"x":                300,
				"y":                40,
				"width":            160,
				"height":           490,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_ll_gateway",
			"params": map[string]any{
				"diagram_id":       "$ref:seq_diag",
				"model_element_id": "$ref:ll_gateway",
				"x":                560,
				"y":                40,
				"width":            160,
				"height":           490,
			},
		},
		// Auto-stacked call message bound to OrderService.checkout (y ~ 120).
		// Omit message "name" when operation_id is bound so VP 18.1 renders the clean
		// operation signature without duplicating the operation name.
		{
			"op":    "create_relationship",
			"alias": "msg_checkout",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_order",
				"to_id":             "$ref:ll_service",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_order",
				"to_shape_id":       "$ref:sh_ll_service",
				"message_kind":      "synch",
				"operation_id":      classBatch.Aliases["op_checkout"],
			},
		},
		// Auto-stacked 4-point self-message bound to OrderService.validateOrder (y ~ 170..200).
		{
			"op":    "create_relationship",
			"alias": "msg_validate",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_service",
				"to_id":             "$ref:ll_service",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_service",
				"to_shape_id":       "$ref:sh_ll_service",
				"message_kind":      "synch",
				"operation_id":      classBatch.Aliases["op_validate"],
			},
		},
		// CombinedFragment (opt) covering service and gateway around the payment charge.
		// Leave >= 70px vertical headroom above the first enclosed message so [amount > 0]
		// never collides with the message caption.
		{
			"op":    "create_combined_fragment",
			"alias": "cf_payment",
			"params": map[string]any{
				"diagram_id":           "$ref:seq_diag",
				"name":                 "ChargePayment",
				"operator":             "opt",
				"x":                    280,
				"y":                    235,
				"width":                460,
				"height":               170,
				"covered_lifeline_ids": []string{"$ref:ll_service", "$ref:ll_gateway"},
				"operands": []map[string]any{
					{"name": "PositiveTotal", "guard": "amount > 0"},
				},
			},
		},
		// Message bound to StripeGateway.charge inside opt fragment (75px below fragment top y=235).
		{
			"op":    "create_relationship",
			"alias": "msg_charge",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_service",
				"to_id":             "$ref:ll_gateway",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_service",
				"to_shape_id":       "$ref:sh_ll_gateway",
				"message_kind":      "synch",
				"operation_id":      classBatch.Aliases["op_stripe_charge"],
				"message_y":         310,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "msg_charge_reply",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_gateway",
				"to_id":             "$ref:ll_service",
				"name":              "paymentConfirmed",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_gateway",
				"to_shape_id":       "$ref:sh_ll_service",
				"message_kind":      "reply",
				"message_y":         370,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "msg_checkout_reply",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_service",
				"to_id":             "$ref:ll_order",
				"name":              "orderConfirmed",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_service",
				"to_shape_id":       "$ref:sh_ll_order",
				"message_kind":      "reply",
				"message_y":         445,
			},
		},
		// Explicit message_y insertion between msg_checkout (120) and msg_validate (170),
		// demonstrating Package 2b deterministic sequence geometry.
		{
			"op":    "create_relationship",
			"alias": "msg_audit_insert",
			"params": map[string]any{
				"relationship_type": "Message",
				"from_id":           "$ref:ll_order",
				"to_id":             "$ref:ll_service",
				"name":              "attachCorrelationId",
				"diagram_id":        "$ref:seq_diag",
				"from_shape_id":     "$ref:sh_ll_order",
				"to_shape_id":       "$ref:sh_ll_service",
				"message_kind":      "asynch",
				"message_y":         145,
			},
		},
	}

	seqBatchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": seqOps,
	})
	var seqBatch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(seqBatchRaw), &seqBatch); err != nil {
		t.Fatalf("unmarshal sequence batch: %v", err)
	}
	seqDiagID := seqBatch.Aliases["seq_diag"]
	tracker.trackDiagram(seqDiagID, goldenSeqDiagramName, "InteractionDiagram")

	// Verify chronological message ordering reflects explicit message_y insertion.
	seqGraph, err := client.GetDiagram(ctx, seqDiagID, vpclient.GetDiagramOptions{IncludeBounds: true})
	if err != nil {
		t.Fatalf("GetDiagram(seq): %v", err)
	}
	wantMsgOrder := []string{
		seqBatch.Aliases["msg_checkout"],
		seqBatch.Aliases["msg_audit_insert"],
		seqBatch.Aliases["msg_validate"],
		seqBatch.Aliases["msg_charge"],
		seqBatch.Aliases["msg_charge_reply"],
		seqBatch.Aliases["msg_checkout_reply"],
	}
	if len(seqGraph.Edges) != len(wantMsgOrder) {
		t.Fatalf("expected %d sequence messages, got %d: %+v", len(wantMsgOrder), len(seqGraph.Edges), seqGraph.Edges)
	}
	for i, wantID := range wantMsgOrder {
		if seqGraph.Edges[i].ModelElementID != wantID {
			t.Fatalf("sequence edge[%d] modelElementId=%q (%q), want %q", i, seqGraph.Edges[i].ModelElementID, seqGraph.Edges[i].Name, wantID)
		}
	}

	// Verify BOTH diagrams against all 3 oracles + targeted visual regression checks (D1, D3, D4, D5).
	t.Run("ClassDiagram_Oracles", func(t *testing.T) {
		svgMarkup, classGraph := assertAllThreeOracles(
			t, ctx, session, client,
			classDiagID,
			"uml25_order_domain_class.json",
			[]string{
				"PaymentGateway",
				"StripeGateway",
				"BaseOrder",
				"OnlineOrder",
				"OrderService",
				"+checkout(orderId : String, amount : double) : boolean",
				"-validateOrder(orderId : String) : boolean",
				"+charge(orderId : String, amount : double) : boolean",
			},
		)
		assertHollowTrianglesPointToSupertypeAndInterface(t, svgMarkup, classGraph)
	})

	t.Run("InteractionDiagram_Oracles", func(t *testing.T) {
		svgMarkup, _ := assertAllThreeOracles(
			t, ctx, session, client,
			seqDiagID,
			"uml25_order_checkout_sequence.json",
			[]string{
				"OnlineOrder",
				"OrderService",
				"StripeGateway",
				"checkout(orderId : String, amount : double) : boolean",
				"attachCorrelationId",
				"validateOrder(orderId : String) : boolean",
				"charge(orderId : String, amount : double) : boolean",
				"amount > 0",
				"paymentConfirmed",
				"orderConfirmed",
			},
		)
		assertSequenceMessageLabelsAndGuardClearance(t, svgMarkup)
	})
}

// assertHollowTrianglesPointToSupertypeAndInterface verifies D1 (docs/vp-18-quirks.md §3):
// hollow UML generalization/realization triangles (<polygon> with 3 vertices) must sit on
// BaseOrder and PaymentGateway (supertype/interface), NOT on OnlineOrder or StripeGateway.
func assertHollowTrianglesPointToSupertypeAndInterface(t *testing.T, svgMarkup string, graph *vpclient.DiagramGraph) {
	t.Helper()
	parsed, err := e2e.ParseSVG(svgMarkup)
	if err != nil {
		t.Fatalf("ParseSVG(class): %v", err)
	}
	var triangles []e2e.SVGPolygon
	for _, p := range parsed.Polygons {
		if len(p.Points) == 3 {
			triangles = append(triangles, p)
		}
	}
	if len(triangles) < 2 {
		t.Fatalf("expected >= 2 triangular UML arrowheads (Generalization + Realization) in SVG, got %d: %+v", len(triangles), triangles)
	}

	rectByName := make(map[string]e2e.SVGRect)
	for _, name := range []string{"BaseOrder", "OnlineOrder", "PaymentGateway", "StripeGateway"} {
		rect, ok := findShapeRectByClassName(parsed, graph, name)
		if !ok {
			t.Fatalf("could not locate SVG <rect> for class %q", name)
		}
		rectByName[name] = rect
	}

	checkPair := func(relName, superName, subName string) {
		superRect := rectByName[superName]
		subRect := rectByName[subName]
		bestSuperDist := math.Inf(1)
		bestSubDist := math.Inf(1)
		for _, tri := range triangles {
			ds := distancePointToRect(tri.CenterX, tri.CenterY, superRect)
			db := distancePointToRect(tri.CenterX, tri.CenterY, subRect)
			if ds < bestSuperDist {
				bestSuperDist = ds
			}
			if db < bestSubDist {
				bestSubDist = db
			}
		}
		if bestSuperDist > 25.0 || bestSuperDist >= bestSubDist {
			t.Fatalf(
				"%s hollow triangle must touch %s (dist=%.1fpx) rather than %s (dist=%.1fpx); superRect=%+v subRect=%+v triangles=%+v",
				relName, superName, bestSuperDist, subName, bestSubDist, superRect, subRect, triangles,
			)
		}
	}

	checkPair("Generalization", "BaseOrder", "OnlineOrder")
	checkPair("Realization", "PaymentGateway", "StripeGateway")
}

func findShapeRectByClassName(parsed e2e.ParsedSVG, graph *vpclient.DiagramGraph, className string) (e2e.SVGRect, bool) {
	var anchor *e2e.SVGText
	for i := range parsed.Texts {
		if strings.TrimSpace(parsed.Texts[i].Text) == className && parsed.Texts[i].HasX && parsed.Texts[i].HasY {
			anchor = &parsed.Texts[i]
			break
		}
	}
	if anchor == nil {
		return e2e.SVGRect{}, false
	}
	var wantW, wantH float64
	if graph != nil {
		for _, n := range graph.Nodes {
			if n.Name == className && n.Bounds != nil {
				wantW = float64(n.Bounds.Width)
				wantH = float64(n.Bounds.Height)
				break
			}
		}
	}
	bestScore := math.MaxFloat64
	var best e2e.SVGRect
	found := false
	for _, r := range parsed.Rects {
		if anchor.X < r.X-4 || anchor.X > r.X+r.Width+4 || anchor.Y < r.Y-4 || anchor.Y > r.Y+r.Height+4 {
			continue
		}
		score := 0.0
		if wantW > 0 && wantH > 0 {
			score = math.Abs(r.Width-wantW) + math.Abs(r.Height-wantH)
		} else {
			score = r.Width * r.Height
		}
		if score < bestScore {
			bestScore = score
			best = r
			found = true
		}
	}
	return best, found
}

func distancePointToRect(px, py float64, r e2e.SVGRect) float64 {
	dx := 0.0
	if px < r.X {
		dx = r.X - px
	} else if px > r.X+r.Width {
		dx = px - (r.X + r.Width)
	}
	dy := 0.0
	if py < r.Y {
		dy = r.Y - py
	} else if py > r.Y+r.Height {
		dy = py - (r.Y + r.Height)
	}
	return math.Hypot(dx, dy)
}

// assertSequenceMessageLabelsAndGuardClearance verifies D3 (no doubled operation names
// on operation-bound messages) and D4 (non-overlapping [amount > 0] guard vs charge(...) caption).
func assertSequenceMessageLabelsAndGuardClearance(t *testing.T, svgMarkup string) {
	t.Helper()
	parsed, err := e2e.ParseSVG(svgMarkup)
	if err != nil {
		t.Fatalf("ParseSVG(sequence): %v", err)
	}
	var guardText, chargeText *e2e.SVGText
	for i := range parsed.Texts {
		tn := parsed.Texts[i]
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		for _, bad := range []string{"checkout checkout", "validateOrder validateOrder", "charge charge"} {
			if strings.Contains(tn.Text, bad) {
				t.Fatalf("D3 regression: doubled operation name %q found in sequence SVG text %q", bad, tn.Text)
			}
		}
		if strings.Contains(tn.Text, "amount > 0") && tn.HasY {
			guardText = &parsed.Texts[i]
		}
		if strings.Contains(tn.Text, "charge(") && tn.HasY {
			chargeText = &parsed.Texts[i]
		}
	}
	if guardText == nil || chargeText == nil {
		t.Fatalf("expected both [amount > 0] guard and charge(...) message captions in SVG, got guard=%v charge=%v", guardText, chargeText)
	}
	clearance := chargeText.Y - guardText.Y
	if clearance < 18.0 {
		t.Fatalf("D4 regression: [amount > 0] guard (y=%.1f) overlaps charge(...) caption (y=%.1f); clearance=%.1fpx < 18px",
			guardText.Y, chargeText.Y, clearance)
	}
	t.Logf("Sequence D3/D4 verified: guard %q y=%.1f, message %q y=%.1f (clearance=%.1fpx)",
		guardText.Text, guardText.Y, chargeText.Text, chargeText.Y, clearance)
}

// TestGoldenSysMLRequirementsLive builds a specification-grade SysML RequirementDiagram
// ("Golden SysML — Braking Safety Requirements") with parent + derived Requirements
// (RequirementDerive), TestCase + Verify, and multi-hop trace + transit traceability,
// verifying all three oracles (including non-clipped Requirement boxes) plus
// vp_get_traceability multi-hop traversal.
func TestGoldenSysMLRequirementsLive(t *testing.T) {
	session, client, health, closeSession := connectLiveMCPSession(t)
	t.Cleanup(closeSession)
	requireDiagramCapability(t, health, "RequirementDiagram")

	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	tracker := newLiveArtifactTracker(t, ctx, session, client)

	reqOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "req_diag",
			"params": map[string]any{
				"diagram_type":  "RequirementDiagram",
				"name":          goldenReqDiagramName,
				"documentation": "Canonical SysML Braking Safety requirements and verification traceability.",
			},
		},
		{
			"op":    "create_element",
			"alias": "pkg_safety",
			"params": map[string]any{
				"model_type": "Package",
				"name":       "BrakingSafety",
			},
		},
		{
			"op":    "create_element",
			"alias": "req_root",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "Emergency Braking Safety",
				"parent_id":  "$ref:pkg_safety",
				"requirement": map[string]any{
					"requirement_id": "REQ-BRK-001",
					"text":           "The braking subsystem shall decelerate the vehicle safely without loss of steering control.",
					"source":         "ISO-26262-ASIL-D",
					"kind":           "Safety",
					"verify_method":  "Test",
					"risk":           "High",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "req_distance",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "Stopping Distance Limit",
				"parent_id":  "$ref:pkg_safety",
				"requirement": map[string]any{
					"requirement_id": "REQ-BRK-002",
					"text":           "Emergency braking from 100 km/h on dry asphalt shall complete within 36 meters.",
					"source":         "VehicleSpec-v2",
					"kind":           "Performance",
					"verify_method":  "Test",
					"risk":           "High",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "req_abs",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "ABS Wheel Lock Prevention",
				"parent_id":  "$ref:pkg_safety",
				"requirement": map[string]any{
					"requirement_id": "REQ-BRK-003",
					"text":           "Wheel slip ratio shall remain below 20 percent during full pedal actuation.",
					"source":         "ChassisSpec-v2",
					"kind":           "Functional",
					"verify_method":  "Demonstration",
					"risk":           "Medium",
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "tc_stopping",
			"params": map[string]any{
				"model_type": "TestCase",
				"name":       "Verify Emergency Stopping Distance",
				"parent_id":  "$ref:pkg_safety",
				"test_case": map[string]any{
					"steps": []map[string]any{
						{
							"name":             "Accelerate to 100 km/h",
							"procedure":        "Stabilize vehicle speed at 100 km/h on dry test track.",
							"expected_results": "Telemetry confirms 100 km/h +/- 1 km/h.",
						},
						{
							"name":             "Apply full emergency brake",
							"procedure":        "Actuate brake pedal to 100 percent until full stop.",
							"expected_results": "Measured stopping distance <= 36 meters with zero wheel lock.",
						},
					},
				},
			},
		},
		{
			"op":    "create_element",
			"alias": "comp_ecu",
			"params": map[string]any{
				"model_type": "Component",
				"name":       "BrakingController",
				"parent_id":  "$ref:pkg_safety",
			},
		},
		// Place Requirement shapes with omitted height so VP/bridge auto-sizes without vertical clipping.
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_req_root",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:req_root",
				"x":                260,
				"y":                40,
				"width":            280,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_req_distance",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:req_distance",
				"x":                40,
				"y":                340,
				"width":            280,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_req_abs",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:req_abs",
				"x":                420,
				"y":                340,
				"width":            280,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_tc_stopping",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:tc_stopping",
				"x":                60,
				"y":                660,
				"width":            240,
				"height":           80,
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "sh_comp_ecu",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:comp_ecu",
				"x":                460,
				"y":                660,
				"width":            200,
				"height":           80,
			},
		},
		// SysML 1.6 RequirementDerive direction: derived Requirement -> source Requirement (<<deriveReqt>>).
		// VP 18.1 Open API creates SysML requirement connectors without default stereotypes, so attach
		// deriveReqt / verify / satisfy explicitly for standard-compliant SVG/GUI connector labels.
		{
			"op":    "create_relationship",
			"alias": "rel_derive_dist",
			"params": map[string]any{
				"relationship_type": "RequirementDerive",
				"from_id":           "$ref:req_distance",
				"to_id":             "$ref:req_root",
				"stereotypes":       []string{"deriveReqt"},
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:sh_req_distance",
				"to_shape_id":       "$ref:sh_req_root",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_derive_abs",
			"params": map[string]any{
				"relationship_type": "RequirementDerive",
				"from_id":           "$ref:req_abs",
				"to_id":             "$ref:req_root",
				"stereotypes":       []string{"deriveReqt"},
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:sh_req_abs",
				"to_shape_id":       "$ref:sh_req_root",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_verify_dist",
			"params": map[string]any{
				"relationship_type": "Verify",
				"from_id":           "$ref:tc_stopping",
				"to_id":             "$ref:req_distance",
				"stereotypes":       []string{"verify"},
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:sh_tc_stopping",
				"to_shape_id":       "$ref:sh_req_distance",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "rel_satisfy_abs",
			"params": map[string]any{
				"relationship_type": "Satisfy",
				"from_id":           "$ref:comp_ecu",
				"to_id":             "$ref:req_abs",
				"stereotypes":       []string{"satisfy"},
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:sh_comp_ecu",
				"to_shape_id":       "$ref:sh_req_abs",
			},
		},
		{
			"op": "layout_diagram",
			"params": map[string]any{
				"diagram_id":  "$ref:req_diag",
				"layout_type": "hierarchical",
				"orientation": "top_to_bottom",
			},
		},
	}

	reqBatchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": reqOps,
	})
	var reqBatch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(reqBatchRaw), &reqBatch); err != nil {
		t.Fatalf("unmarshal requirement batch: %v", err)
	}

	reqDiagID := reqBatch.Aliases["req_diag"]
	reqRootID := reqBatch.Aliases["req_root"]
	reqDistID := reqBatch.Aliases["req_distance"]
	compEcuID := reqBatch.Aliases["comp_ecu"]

	tracker.trackDiagram(reqDiagID, goldenReqDiagramName, "RequirementDiagram")
	tracker.trackElement(reqBatch.Aliases["pkg_safety"])

	// Wire multi-hop traceability across both `transit` and UML `trace`:
	// req_root --(transit)--> req_distance --(trace)--> comp_ecu
	callLiveToolText(t, ctx, session, "vp_create_traceability_link", map[string]any{
		"source_id": reqRootID,
		"target_id": reqDistID,
		"kind":      "transit",
	})
	tracker.trackTraceLink(vpclient.DeleteTraceabilityLinkRequest{
		SourceID: reqRootID,
		TargetID: reqDistID,
		Kind:     "transit",
	})

	traceResRaw := callLiveToolText(t, ctx, session, "vp_create_traceability_link", map[string]any{
		"source_id": reqDistID,
		"target_id": compEcuID,
		"kind":      "trace",
		"name":      "allocatedTo",
	})
	var traceRes vpclient.CreateTraceabilityLinkResult
	if err := json.Unmarshal([]byte(traceResRaw), &traceRes); err != nil {
		t.Fatalf("unmarshal vp_create_traceability_link: %v", err)
	}
	tracker.trackTraceLink(vpclient.DeleteTraceabilityLinkRequest{
		SourceID:       reqDistID,
		TargetID:       compEcuID,
		Kind:           "trace",
		RelationshipID: traceRes.RelationshipID,
	})

	// Verify all 3 oracles (golden snapshot + SVG oracle incl. non-clipped Requirement boxes + linter).
	// Note: VP 18.1 renders auto-numbered userID ("REQ001"..) in the SVG ID compartment while
	// storing requirement_id ("REQ-BRK-001"..) on the model (verified strictly by Oracle 1).
	_, reqGraph := assertAllThreeOracles(
		t, ctx, session, client,
		reqDiagID,
		"sysml_braking_safety_requirements.json",
		[]string{
			"Emergency Braking Safety",
			"ISO-26262-ASIL-D",
			"Safety",
			"Stopping Distance Limit",
			"VehicleSpec-v2",
			"Performance",
			"ABS Wheel Lock Prevention",
			"ChassisSpec-v2",
			"Functional",
			"Verify Emergency Stopping Distance",
			"BrakingController",
			"<<deriveReqt>>",
			"<<verify>>",
			"<<satisfy>>",
		},
	)

	// Guard against docs/vp-18-quirks.md §4 (setRequestResetCaption*(true) breaking
	// DiagramManager.openAndLayoutDiagram on RequirementDiagram and leaving every shape
	// stuck at its pre-layout coordinates). Assert that hierarchical layout actually
	// repositioned the placed shapes without pinning exact VP build pixel coordinates.
	preLayoutPos := map[string][2]int{
		reqBatch.Aliases["sh_req_root"]:     {260, 40},
		reqBatch.Aliases["sh_req_distance"]: {40, 340},
		reqBatch.Aliases["sh_req_abs"]:      {420, 340},
		reqBatch.Aliases["sh_tc_stopping"]:  {60, 660},
		reqBatch.Aliases["sh_comp_ecu"]:     {460, 660},
	}
	seenCount := 0
	movedCount := 0
	for _, n := range reqGraph.Nodes {
		pre, ok := preLayoutPos[n.ID]
		if !ok {
			continue
		}
		seenCount++
		if n.Bounds == nil {
			t.Fatalf("expected post-layout bounds for node %q (%s)", n.Name, n.ID)
		}
		if n.Bounds.X != pre[0] || n.Bounds.Y != pre[1] {
			movedCount++
		}
		t.Logf("Post-layout RequirementDiagram node %q: (%d,%d %dx%d) [pre=(%d,%d)]",
			n.Name, n.Bounds.X, n.Bounds.Y, n.Bounds.Width, n.Bounds.Height, pre[0], pre[1])
	}
	if seenCount != len(preLayoutPos) {
		t.Fatalf("expected %d placed RequirementDiagram nodes in graph, found %d", len(preLayoutPos), seenCount)
	}
	if movedCount < 3 {
		t.Fatalf(
			"RequirementDiagram openAndLayoutDiagram regression: only %d/%d shapes moved from their pre-layout coordinates",
			movedCount, len(preLayoutPos),
		)
	}

	// Verify multi-hop traceability traversal from req_root reaches req_distance (depth 1, transit)
	// and comp_ecu (depth 2, trace).
	traceGraphRaw := callLiveToolText(t, ctx, session, "vp_get_traceability", map[string]any{
		"element_id": reqRootID,
		"direction":  "downstream",
		"max_depth":  3,
	})
	var traceGraph vpclient.TraceabilityGraph
	if err := json.Unmarshal([]byte(traceGraphRaw), &traceGraph); err != nil {
		t.Fatalf("unmarshal vp_get_traceability: %v", err)
	}

	depthByID := make(map[string]int, len(traceGraph.Nodes))
	for _, n := range traceGraph.Nodes {
		depthByID[n.ID] = n.Depth
	}
	if d, ok := depthByID[reqDistID]; !ok || d != 1 {
		t.Fatalf("expected req_distance (%s) at depth 1 in downstream traceability, got nodes=%+v", reqDistID, traceGraph.Nodes)
	}
	if d, ok := depthByID[compEcuID]; !ok || d != 2 {
		t.Fatalf("expected BrakingController (%s) at depth 2 in downstream traceability, got nodes=%+v", compEcuID, traceGraph.Nodes)
	}

	var sawTransit, sawTrace bool
	for _, l := range traceGraph.Links {
		if l.Kind == "transit" && l.SourceID == reqRootID && l.TargetID == reqDistID {
			sawTransit = true
		}
		if l.Kind == "trace" && l.SourceID == reqDistID && l.TargetID == compEcuID {
			sawTrace = true
		}
	}
	if !sawTransit || !sawTrace {
		t.Fatalf("expected both transit (root->dist) and trace (dist->ecu) links, got links=%+v", traceGraph.Links)
	}
}
