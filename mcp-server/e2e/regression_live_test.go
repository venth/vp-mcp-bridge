//go:build live

package e2e_test

import (
	"context"
	"encoding/json"
	"fmt"
	"math"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// liveRegressionDiagramPrefix identifies temporary diagrams created by the opt-in
// live regression suite (1 quirk in docs/vp-18-quirks.md -> 1 self-cleaning test).
const liveRegressionDiagramPrefix = "[MCP-REG] "

// TestRegression_BpmnCaptions verifies docs/vp-18-quirks.md §4 (uninitialized 0x0
// ICaptionUIModel on API-created BPMN shapes and connectors):
// creates a BPMN diagram via vp_batch_mutate, validates 0 errors/warnings via
// vp_validate_diagram, exports SVG via vp_export_diagram_image, and asserts that
// captions render for StartEvent, Task, Gateway, EndEvents, and Yes/No SequenceFlows
// with valid non-negative coordinates.
func TestRegression_BpmnCaptions(t *testing.T) {
	session, client, health, cleanup := connectLiveMCPSession(t)
	t.Cleanup(cleanup)
	requireDiagramCapability(t, health, "BusinessProcessDiagram")

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	suffix := fmt.Sprintf("%d", time.Now().UnixNano()%1_000_000)

	bpmnOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "bpmn_diag",
			"params": map[string]any{
				"diagram_type": "BusinessProcessDiagram",
				"name":         liveRegressionDiagramPrefix + "BPMN Captions " + suffix,
			},
		},
		{
			"op":    "create_element",
			"alias": "pool",
			"params": map[string]any{
				"model_type": "BPPool",
				"name":       "Order Fulfillment",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "pool_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:bpmn_diag",
				"model_element_id": "$ref:pool",
				"x":                40,
				"y":                40,
				"width":            920,
				"height":           360,
			},
		},
		{
			"op":    "create_element",
			"alias": "lane_a",
			"params": map[string]any{
				"model_type": "BPLane",
				"name":       "Sales",
				"parent_id":  "$ref:pool",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "lane_a_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:lane_a",
				"parent_diagram_element_id": "$ref:pool_shape",
				"x":                         70,
				"y":                         40,
				"width":                     890,
				"height":                    180,
			},
		},
		{
			"op":    "create_element",
			"alias": "lane_b",
			"params": map[string]any{
				"model_type": "BPLane",
				"name":       "Operations",
				"parent_id":  "$ref:pool",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "lane_b_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:lane_b",
				"parent_diagram_element_id": "$ref:pool_shape",
				"x":                         70,
				"y":                         220,
				"width":                     890,
				"height":                    180,
			},
		},
		{
			"op":    "create_element",
			"alias": "start_ev",
			"params": map[string]any{
				"model_type": "BPStartEvent",
				"name":       "Order Received",
				"parent_id":  "$ref:lane_a",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "start_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:start_ev",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         130,
				"y":                         105,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_element",
			"alias": "review_task",
			"params": map[string]any{
				"model_type": "BPTask",
				"name":       "Review Order",
				"parent_id":  "$ref:lane_a",
				"bpmn": map[string]any{
					"task_type": "user",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "task_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:review_task",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         240,
				"y":                         90,
				"width":                     140,
				"height":                    66,
			},
		},
		{
			"op":    "create_element",
			"alias": "gw",
			"params": map[string]any{
				"model_type": "BPGateway",
				"name":       "Approved?",
				"parent_id":  "$ref:lane_a",
				"bpmn": map[string]any{
					"gateway_type": "exclusive",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "gw_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:gw",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         460,
				"y":                         100,
				"width":                     46,
				"height":                    46,
			},
		},
		{
			"op":    "create_element",
			"alias": "end_yes",
			"params": map[string]any{
				"model_type": "BPEndEvent",
				"name":       "Order Approved",
				"parent_id":  "$ref:lane_a",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "end_yes_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:end_yes",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         660,
				"y":                         105,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_element",
			"alias": "end_no",
			"params": map[string]any{
				"model_type": "BPEndEvent",
				"name":       "Order Rejected",
				"parent_id":  "$ref:lane_b",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "end_no_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:end_no",
				"parent_diagram_element_id": "$ref:lane_b_shape",
				"x":                         660,
				"y":                         285,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_1",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:start_ev",
				"to_id":             "$ref:review_task",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:start_shape",
				"to_shape_id":       "$ref:task_shape",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_2",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:review_task",
				"to_id":             "$ref:gw",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:task_shape",
				"to_shape_id":       "$ref:gw_shape",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_yes",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:gw",
				"to_id":             "$ref:end_yes",
				"name":              "Yes",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:gw_shape",
				"to_shape_id":       "$ref:end_yes_shape",
				"bpmn": map[string]any{
					"condition_type":       "expression",
					"condition_expression": "approved == true",
				},
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_no",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:gw",
				"to_id":             "$ref:end_no",
				"name":              "No",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:gw_shape",
				"to_shape_id":       "$ref:end_no_shape",
				"bpmn": map[string]any{
					"condition_type": "default",
				},
			},
		},
	}

	batchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": bpmnOps,
	})
	var batch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(batchRaw), &batch); err != nil {
		t.Fatalf("unmarshal BPMN batch result: %v", err)
	}
	t.Cleanup(func() {
		if isLiveKeepEnabled() {
			t.Logf("%s=1: keeping BPMN regression diagram %s", e2e.EnvLiveKeep, batch.Aliases["bpmn_diag"])
			return
		}
		cleanCtx, cleanCancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cleanCancel()
		if diagID := batch.Aliases["bpmn_diag"]; diagID != "" {
			if _, err := client.DeleteDiagram(cleanCtx, diagID, true); err != nil {
				t.Logf("cleanup DeleteDiagram(%s) failed: %v", diagID, err)
			}
		}
		for _, alias := range []string{"flow_1", "flow_2", "flow_yes", "flow_no", "pool"} {
			if id, ok := batch.Aliases[alias]; ok && id != "" {
				if _, err := client.DeleteElement(cleanCtx, id, true); err != nil {
					t.Logf("cleanup DeleteElement(%s=%s) failed: %v", alias, id, err)
				}
			}
		}
	})

	diagID := batch.Aliases["bpmn_diag"]

	// 1. Validate BPMN diagram has 0 errors and 0 warnings.
	valRaw := callLiveToolText(t, ctx, session, "vp_validate_diagram", map[string]any{
		"diagram_id": diagID,
	})
	var valRes vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(valRaw), &valRes); err != nil {
		t.Fatalf("unmarshal vp_validate_diagram result: %v", err)
	}
	if valRes.Summary.ErrorCount != 0 || valRes.Summary.WarningCount != 0 {
		t.Errorf("expected 0 errors and 0 warnings from vp_validate_diagram, got errors=%d warnings=%d violations=%+v",
			valRes.Summary.ErrorCount, valRes.Summary.WarningCount, valRes.Violations)
	}

	// 2. Export SVG and verify expected labels render with valid non-negative coordinates.
	svgMarkup := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
		"diagram_id": diagID,
		"format":     "svg",
	})
	parsed, err := e2e.ParseSVG(svgMarkup)
	if err != nil {
		t.Fatalf("parse BPMN SVG: %v", err)
	}

	var nonWatermark []e2e.SVGText
	var allTexts []string
	for _, tn := range parsed.Texts {
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		nonWatermark = append(nonWatermark, tn)
		allTexts = append(allTexts, tn.Text)
	}
	joinedTexts := strings.Join(allTexts, " ")
	t.Logf("BPMN SVG non-watermark <text> nodes (%d): %q", len(allTexts), allTexts)

	for _, wantLabel := range []string{
		"Order Received",
		"Review Order",
		"Approved?",
		"Order Approved",
		"Order Rejected",
		"Yes",
		"No",
	} {
		// VP may wrap multi-word captions across multiple <text> nodes.
		if !strings.Contains(joinedTexts, wantLabel) {
			t.Errorf("BPMN SVG missing expected rendered label %q (all <text>: %q)", wantLabel, allTexts)
			continue
		}
		// Verify every <text> node carrying words from this label has valid non-negative coordinates.
		words := strings.Fields(wantLabel)
		for _, tn := range nonWatermark {
			for _, w := range words {
				if strings.Contains(tn.Text, w) {
					if (tn.HasX && tn.X < 0) || (tn.HasY && tn.Y < 0) {
						t.Errorf("BPMN SVG label %q (<text>=%q) has negative coordinates (x=%.1f, y=%.1f)",
							wantLabel, tn.Text, tn.X, tn.Y)
					}
					break
				}
			}
		}
	}
}

// TestRegression_RequirementBounds verifies docs/vp-18-quirks.md §12 (Requirement
// shape vertical clipping vs macOS font metrics):
// creates a Requirement diagram via vp_batch_mutate with a parent Requirement
// (Text, ID, source, kind, risk, verifyMethod, omitted height), a derived child
// Requirement, and a TestCase connected via Verify, exports SVG, and asserts that
// the bottom attribute (kind) renders inside the parent Requirement shape bounds.
func TestRegression_RequirementBounds(t *testing.T) {
	session, client, health, cleanup := connectLiveMCPSession(t)
	t.Cleanup(cleanup)
	requireDiagramCapability(t, health, "RequirementDiagram")

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	suffix := fmt.Sprintf("%d", time.Now().UnixNano()%1_000_000)

	reqOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "req_diag",
			"params": map[string]any{
				"diagram_type": "RequirementDiagram",
				"name":         liveRegressionDiagramPrefix + "Requirement Bounds " + suffix,
			},
		},
		{
			"op":    "create_element",
			"alias": "parent_req",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "Hardware MFA Authentication",
				"requirement": map[string]any{
					"requirement_id": "REQ-REG-001",
					"text":           "All administrative accounts must authenticate using hardware-backed multi-factor credentials.",
					"source":         "Security Policy",
					"kind":           "Functional",
					"verify_method":  "Test",
					"risk":           "High",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "parent_req_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:parent_req",
				"x":                60,
				"y":                60,
				"width":            260,
			},
		},
		{
			"op":    "create_element",
			"alias": "child_req",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "FIDO2 Hardware Token",
				"requirement": map[string]any{
					"requirement_id": "REQ-REG-002",
					"text":           "Tokens must comply with FIDO2 WebAuthn Level 2.",
					"kind":           "Security",
					"verify_method":  "Inspection",
					"risk":           "Medium",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "child_req_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:child_req",
				"x":                400,
				"y":                60,
				"width":            260,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "derive_rel",
			"params": map[string]any{
				"relationship_type": "RequirementDerive",
				"from_id":           "$ref:child_req",
				"to_id":             "$ref:parent_req",
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:child_req_shape",
				"to_shape_id":       "$ref:parent_req_shape",
			},
		},
		{
			"op":    "create_element",
			"alias": "test_case",
			"params": map[string]any{
				"model_type": "TestCase",
				"name":       "Verify Hardware MFA Login",
				"test_case": map[string]any{
					"steps": []map[string]any{
						{
							"name":             "Authenticate with FIDO2 key",
							"procedure":        "Sign in as admin with hardware key attached",
							"expected_results": "Session established",
						},
					},
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "test_case_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:test_case",
				"x":                60,
				"y":                360,
				"width":            200,
				"height":           80,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "verify_rel",
			"params": map[string]any{
				"relationship_type": "Verify",
				"from_id":           "$ref:test_case",
				"to_id":             "$ref:parent_req",
				"diagram_id":        "$ref:req_diag",
				"from_shape_id":     "$ref:test_case_shape",
				"to_shape_id":       "$ref:parent_req_shape",
			},
		},
	}

	batchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": reqOps,
	})
	var batch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(batchRaw), &batch); err != nil {
		t.Fatalf("unmarshal Requirement batch result: %v", err)
	}
	t.Cleanup(func() {
		if isLiveKeepEnabled() {
			t.Logf("%s=1: keeping Requirement regression diagram %s", e2e.EnvLiveKeep, batch.Aliases["req_diag"])
			return
		}
		cleanCtx, cleanCancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cleanCancel()
		if diagID := batch.Aliases["req_diag"]; diagID != "" {
			if _, err := client.DeleteDiagram(cleanCtx, diagID, true); err != nil {
				t.Logf("cleanup DeleteDiagram(%s) failed: %v", diagID, err)
			}
		}
		for _, alias := range []string{"verify_rel", "derive_rel", "test_case", "child_req", "parent_req"} {
			if id, ok := batch.Aliases[alias]; ok && id != "" {
				if _, err := client.DeleteElement(cleanCtx, id, true); err != nil {
					t.Logf("cleanup DeleteElement(%s=%s) failed: %v", alias, id, err)
				}
			}
		}
	})

	diagID := batch.Aliases["req_diag"]
	parentShapeID := batch.Aliases["parent_req_shape"]
	graph, err := client.GetDiagram(ctx, diagID, vpclient.GetDiagramOptions{IncludeBounds: true})
	if err != nil {
		t.Fatalf("GetDiagram(req): %v", err)
	}
	var reqBounds *vpclient.Bounds
	for _, n := range graph.Nodes {
		if n.ID == parentShapeID {
			reqBounds = n.Bounds
			break
		}
	}
	if reqBounds == nil {
		t.Fatalf("expected parent Requirement node %q with bounds, got nodes: %+v", parentShapeID, graph.Nodes)
	}
	t.Logf("Parent Requirement node bounds: x=%d y=%d width=%d height=%d",
		reqBounds.X, reqBounds.Y, reqBounds.Width, reqBounds.Height)
	if reqBounds.Height < 240 {
		t.Errorf("expected parent Requirement node height >= 240, got %d", reqBounds.Height)
	}

	svgMarkup := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
		"diagram_id": diagID,
		"format":     "svg",
	})
	parsed, err := e2e.ParseSVG(svgMarkup)
	if err != nil {
		t.Fatalf("parse Requirement SVG: %v", err)
	}

	var allTexts []string
	var kindText *e2e.SVGText
	for i := range parsed.Texts {
		tn := parsed.Texts[i]
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		allTexts = append(allTexts, fmt.Sprintf("%q@(%.1f,%.1f)", tn.Text, tn.X, tn.Y))
		if strings.Contains(tn.Text, "Functional") && kindText == nil {
			kindText = &parsed.Texts[i]
		}
	}
	t.Logf("Requirement SVG non-watermark <text> nodes (%d): %s", len(allTexts), strings.Join(allTexts, ", "))

	if kindText == nil {
		t.Fatalf("Requirement SVG missing rendered kind attribute 'Functional' (texts: %s)", strings.Join(allTexts, ", "))
	}

	// Find the <rect> matching the parent Requirement shape dimensions and horizontally containing kindText.
	var shapeRect *e2e.SVGRect
	bestScore := math.MaxFloat64
	for i := range parsed.Rects {
		r := parsed.Rects[i]
		dw := math.Abs(r.Width - float64(reqBounds.Width))
		dh := math.Abs(r.Height - float64(reqBounds.Height))
		if dw > 20 || dh > 20 {
			continue
		}
		// Prefer a rect whose horizontal range contains the kind text.
		xPenalty := 0.0
		if kindText.HasX && (kindText.X < r.X || kindText.X > r.X+r.Width) {
			xPenalty = 1000.0
		}
		score := dw + dh + xPenalty
		if score < bestScore {
			bestScore = score
			shapeRect = &parsed.Rects[i]
		}
	}
	if shapeRect == nil {
		t.Fatalf("could not locate Requirement shape <rect> matching bounds %+v in SVG rects %+v", reqBounds, parsed.Rects)
	}
	t.Logf("Matched parent Requirement shape <rect>: %+v", *shapeRect)

	if !kindText.HasY {
		t.Fatalf("Requirement kind text %q has no Y coordinate in SVG; cannot verify vertical bounds", kindText.Text)
	}
	rectTop := shapeRect.Y
	rectBottom := shapeRect.Y + shapeRect.Height
	if kindText.Y < rectTop || kindText.Y > rectBottom {
		t.Errorf("Requirement kind text %q at y=%.1f is outside shape vertical bounds [%.1f, %.1f]",
			kindText.Text, kindText.Y, rectTop, rectBottom)
	}
}

// TestRegression_SequenceActivations verifies docs/vp-18-quirks.md §5 (IActivation
// ownership & model-less IInteractionActor activations on InteractionDiagram):
// inspects InteractionDiagrams in the open project that contain Activation nodes,
// asserts vp_get_diagram exposes non-empty Activation.parentId resolving to a
// Lifeline/Actor diagram node ID, and asserts vp_validate_diagram produces zero
// UML-SEQ-001 false positives for lifelines/actors with activation-attached messages.
func TestRegression_SequenceActivations(t *testing.T) {
	session, _, _, cleanup := connectLiveMCPSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	listRaw := callLiveToolText(t, ctx, session, "vp_list_diagrams", map[string]any{})
	var listRes struct {
		Diagrams []vpclient.DiagramSummary `json:"diagrams"`
	}
	if err := json.Unmarshal([]byte(listRaw), &listRes); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams: %v", err)
	}
	diagrams := listRes.Diagrams

	checked := 0
	for _, d := range diagrams {
		if d.Type != "InteractionDiagram" {
			continue
		}
		graphRaw := callLiveToolText(t, ctx, session, "vp_get_diagram", map[string]any{
			"diagram_id": d.ID,
		})
		var graph vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(graphRaw), &graph); err != nil {
			t.Fatalf("unmarshal vp_get_diagram(%s): %v", d.ID, err)
		}

		nodesByID := make(map[string]vpclient.Node, len(graph.Nodes))
		var activations []vpclient.Node
		for _, n := range graph.Nodes {
			nodesByID[n.ID] = n
			if n.ShapeType == "Activation" {
				activations = append(activations, n)
			}
		}
		if len(activations) == 0 {
			continue
		}
		checked++
		t.Logf("Checking InteractionDiagram %q (%s): %d nodes, %d activations, %d edges",
			d.Name, d.ID, len(graph.Nodes), len(activations), len(graph.Edges))

		// Resolve each Activation's owning Lifeline/Actor via ParentID chain.
		activationOwner := make(map[string]string, len(activations))
		for _, act := range activations {
			if act.ParentID == "" {
				t.Errorf("diagram %q: Activation %q has empty parentId", d.Name, act.ID)
				continue
			}
			curID := act.ParentID
			visited := map[string]bool{act.ID: true}
			resolvedOwner := ""
			for curID != "" {
				if visited[curID] {
					t.Errorf("diagram %q: Activation %q has cyclic parentId chain at %q", d.Name, act.ID, curID)
					break
				}
				visited[curID] = true
				parent, ok := nodesByID[curID]
				if !ok {
					t.Errorf("diagram %q: Activation %q parentId %q not found among diagram nodes", d.Name, act.ID, curID)
					break
				}
				if parent.ShapeType == "InteractionLifeLine" || parent.ShapeType == "InteractionActor" {
					resolvedOwner = parent.ID
					break
				}
				curID = parent.ParentID
			}
			if resolvedOwner == "" {
				t.Errorf("diagram %q: Activation %q parentId %q does not resolve to an InteractionLifeLine or InteractionActor",
					d.Name, act.ID, act.ParentID)
			} else {
				activationOwner[act.ID] = resolvedOwner
			}
		}

		// Collect all lifelines/actors that participate in at least one non-reply/create/destroy Message
		// (matching SequenceLintRules UML-SEQ-001 semantics) directly or via an Activation.
		activeLifelines := make(map[string]bool)
		for _, edge := range graph.Edges {
			if edge.ModelType != "Message" && edge.ShapeType != "Message" {
				continue
			}
			if edge.Message != nil {
				kind := strings.ToLower(strings.TrimSpace(edge.Message.MessageKind))
				if kind == "reply" || kind == "create" || kind == "destroy" {
					continue
				}
			}
			for _, endpoint := range []string{edge.SourceID, edge.TargetID} {
				if owner, ok := activationOwner[endpoint]; ok {
					activeLifelines[owner] = true
				} else if n, ok := nodesByID[endpoint]; ok && (n.ShapeType == "InteractionLifeLine" || n.ShapeType == "InteractionActor") {
					activeLifelines[n.ID] = true
				}
			}
		}

		// Run vp_validate_diagram and assert zero UML-SEQ-001 false positives for active lifelines.
		valRaw := callLiveToolText(t, ctx, session, "vp_validate_diagram", map[string]any{
			"diagram_id": d.ID,
		})
		var valRes vpclient.DiagramValidationResult
		if err := json.Unmarshal([]byte(valRaw), &valRes); err != nil {
			t.Fatalf("unmarshal vp_validate_diagram(%s): %v", d.ID, err)
		}
		for _, v := range valRes.Violations {
			if v.RuleID == "UML-SEQ-001" && activeLifelines[v.DiagramElementID] {
				t.Errorf("diagram %q: false-positive UML-SEQ-001 on active lifeline/actor %q (%s): %s",
					d.Name, v.DiagramElementID, v.ElementName, v.Message)
			}
		}
	}

	if checked == 0 {
		t.Skip("no InteractionDiagram with Activation nodes found in the open project; open a project containing a sequence diagram with activations to run this check")
	}
}
