//go:build e2e

package e2e_test

import (
	"context"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestSequenceDiagramGeometryAndLayout422E2E(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)

	// -------------------------------------------------------------------------
	// 1. Default lifeline height/spacing, auto-stacked messages + 4-point
	//    self-message + explicit message_y, lifeline auto-extension, SVG & lint.
	// -------------------------------------------------------------------------
	seqDiag := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type": "SequenceDiagram",
		"name":         "E2E_SeqGeometry_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteDiagram(t, session, seqDiag.ID) })

	actorEl := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "InteractionLifeLine",
		"name":       "Client_" + suffix,
	})
	apiEl := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "InteractionLifeLine",
		"name":       "Gateway_" + suffix,
	})
	dbEl := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "InteractionLifeLine",
		"name":       "Store_" + suffix,
	})

	// Place without explicit x/y/width/height to verify sensible sequence defaults.
	actorShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       seqDiag.ID,
		"model_element_id": actorEl.ID,
	})
	apiShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       seqDiag.ID,
		"model_element_id": apiEl.ID,
	})
	dbShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       seqDiag.ID,
		"model_element_id": dbEl.ID,
	})

	if actorShape.Bounds == nil || apiShape.Bounds == nil || dbShape.Bounds == nil {
		t.Fatalf("expected bounds on placed sequence shapes: actor=%+v api=%+v db=%+v", actorShape, apiShape, dbShape)
	}
	if actorShape.Bounds.Height < 300 || apiShape.Bounds.Height < 300 || dbShape.Bounds.Height < 300 {
		t.Fatalf("expected default participant height >= 300, got actor=%d api=%d db=%d",
			actorShape.Bounds.Height, apiShape.Bounds.Height, dbShape.Bounds.Height)
	}
	gap1 := apiShape.Bounds.X - (actorShape.Bounds.X + actorShape.Bounds.Width)
	gap2 := dbShape.Bounds.X - (apiShape.Bounds.X + apiShape.Bounds.Width)
	if gap1 < 100 || gap2 < 100 {
		t.Fatalf("expected horizontal auto-place gap >= 100 between lifelines, got gap1=%d gap2=%d (actor=%+v api=%+v db=%+v)",
			gap1, gap2, actorShape.Bounds, apiShape.Bounds, dbShape.Bounds)
	}

	// Auto-stacked sequence: 3 regular messages + 1 self-message in the middle.
	msg1 := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           actorEl.ID,
		"to_id":             apiEl.ID,
		"name":              "submitRequest",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "synch",
	})
	msg2 := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           apiEl.ID,
		"to_id":             dbEl.ID,
		"name":              "queryRecord",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "synch",
	})
	selfMsg := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           apiEl.ID,
		"to_id":             apiEl.ID,
		"name":              "validatePayload",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "synch",
	})
	msg3 := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           dbEl.ID,
		"to_id":             apiEl.ID,
		"name":              "recordResult",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "reply",
	})
	// Explicit deep message_y forcing lifeline height extension well past initial 300px.
	explicitDeep := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           apiEl.ID,
		"to_id":             actorEl.ID,
		"name":              "finalResponse",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "reply",
		"message_y":         460,
	})
	// Explicit inserted message_y placed strictly between msg1 (~120) and msg2 (~170).
	explicitInserted := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           actorEl.ID,
		"to_id":             apiEl.ID,
		"name":              "attachTraceHeader",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "asynch",
		"message_y":         145,
	})
	// Explicit probe at y=280: sits strictly between selfMsg's 4-point loop bottom (~250)
	// and msg3 (~300). If VP collapsed selfMsg to a flat 220 segment, msg3 would have landed
	// at 270 and sorted ABOVE this y=280 message.
	afterSelfLoop := callCreateRelationship(t, ctx, session, map[string]any{
		"relationship_type": "Message",
		"from_id":           apiEl.ID,
		"to_id":             dbEl.ID,
		"name":              "postSelfProbe",
		"diagram_id":        seqDiag.ID,
		"message_kind":      "asynch",
		"message_y":         280,
	})

	graph := callGetDiagramWithBounds(t, ctx, session, seqDiag.ID, true)

	// Verify chronological top-to-bottom edge ordering reflects exact Y coordinates.
	wantOrder := []string{
		msg1.ID,
		explicitInserted.ID,
		msg2.ID,
		selfMsg.ID,
		afterSelfLoop.ID,
		msg3.ID,
		explicitDeep.ID,
	}
	if len(graph.Edges) != len(wantOrder) {
		t.Fatalf("expected %d message edges, got %d: %+v", len(wantOrder), len(graph.Edges), graph.Edges)
	}
	for i, wantModelID := range wantOrder {
		if graph.Edges[i].ModelElementID != wantModelID {
			gotOrder := make([]string, len(graph.Edges))
			for j, e := range graph.Edges {
				gotOrder[j] = e.Name + "(" + e.ModelElementID + ")"
			}
			t.Fatalf("edge[%d] modelElementId = %q (%q), want %q; full order = %v",
				i, graph.Edges[i].ModelElementID, graph.Edges[i].Name, wantModelID, gotOrder)
		}
	}

	// Verify self-message endpoints match apiShape -> apiShape.
	if graph.Edges[3].SourceID != apiShape.ID || graph.Edges[3].TargetID != apiShape.ID {
		t.Fatalf("expected self-message source=target=%q, got %q -> %q",
			apiShape.ID, graph.Edges[3].SourceID, graph.Edges[3].TargetID)
	}

	// Verify all 3 participant shapes auto-extended to at least 460 + 60 = 520 bottom
	// without shifting x, y, or width.
	for _, want := range []struct {
		label string
		orig  *vpclient.Node
	}{
		{"actor", actorShape},
		{"api", apiShape},
		{"db", dbShape},
	} {
		node := findNodeByID(graph.Nodes, want.orig.ID)
		if node == nil || node.Bounds == nil {
			t.Fatalf("missing bounds for %s shape %q", want.label, want.orig.ID)
		}
		bottom := node.Bounds.Y + node.Bounds.Height
		if bottom < 520 {
			t.Errorf("expected %s lifeline bottom >= 520 after message_y=460, got %d (bounds=%+v)",
				want.label, bottom, node.Bounds)
		}
		if node.Bounds.X != want.orig.Bounds.X || node.Bounds.Y != want.orig.Bounds.Y || node.Bounds.Width != want.orig.Bounds.Width {
			t.Errorf("expected %s x/y/width unchanged on auto-extension: before=%+v after=%+v",
				want.label, want.orig.Bounds, node.Bounds)
		}
	}

	// Verify SVG export renders all messages & lifelines cleanly.
	svgRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": seqDiag.ID,
			"format":     "svg",
		},
	})
	if err != nil {
		t.Fatalf("vp_export_diagram_image(svg) transport error: %v", err)
	}
	if svgRes.IsError {
		t.Fatalf("vp_export_diagram_image(svg) error: %s", extractToolText(t, svgRes))
	}
	svgText := extractToolText(t, svgRes)
	if !strings.Contains(svgText, "<svg") {
		t.Fatalf("expected SVG markup from vp_export_diagram_image, got prefix: %.120s", svgText)
	}
	for _, label := range []string{
		"submitRequest",
		"attachTraceHeader",
		"queryRecord",
		"validatePayload",
		"postSelfProbe",
		"recordResult",
		"finalResponse",
	} {
		if !strings.Contains(svgText, label) {
			t.Errorf("expected SVG export to contain message label %q", label)
		}
	}

	// Verify 0 vp_validate_diagram errors on the generated sequence diagram.
	valRes := callValidateDiagram(t, ctx, session, map[string]any{
		"diagram_id":   seqDiag.ID,
		"min_severity": "error",
	})
	if valRes.Summary.ErrorCount != 0 || len(valRes.Violations) != 0 {
		t.Fatalf("expected 0 validation errors on sequence diagram, got errors=%d violations=%+v",
			valRes.Summary.ErrorCount, valRes.Violations)
	}

	// -------------------------------------------------------------------------
	// 2. vp_layout_diagram on InteractionDiagram returns 422 with remediation.
	// -------------------------------------------------------------------------
	t.Run("layout_diagram_rejects_interaction_diagram_422", func(t *testing.T) {
		layoutRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_layout_diagram",
			Arguments: map[string]any{
				"diagram_id":  seqDiag.ID,
				"layout_type": "auto",
			},
		})
		errText := assertControlledToolError(t, layoutRes, err, "vp_layout_diagram on InteractionDiagram")
		for _, substr := range []string{"422", "InteractionDiagram", "sequence-safe", "message_y", "vp_update_diagram_element"} {
			if !strings.Contains(errText, substr) {
				t.Errorf("expected 422 layout error to contain %q, got:\n%s", substr, errText)
			}
		}

		// Confirm lifeline X positions were not disturbed.
		afterGraph := callGetDiagramWithBounds(t, ctx, session, seqDiag.ID, true)
		afterApi := findNodeByID(afterGraph.Nodes, apiShape.ID)
		if afterApi == nil || afterApi.Bounds == nil || afterApi.Bounds.X != apiShape.Bounds.X {
			t.Fatalf("expected api lifeline X unchanged after rejected layout: got %+v", afterApi)
		}
	})

	// -------------------------------------------------------------------------
	// 3. Single-endpoint 400 validation for invalid message_y inputs.
	// -------------------------------------------------------------------------
	t.Run("single_create_relationship_message_y_validation", func(t *testing.T) {
		assertToolErrorContains(t, ctx, session, "vp_create_relationship", map[string]any{
			"relationship_type": "Message",
			"from_id":           actorEl.ID,
			"to_id":             apiEl.ID,
			"diagram_id":        seqDiag.ID,
			"message_y":         -10,
		}, "400")

		assertToolErrorContains(t, ctx, session, "vp_create_relationship", map[string]any{
			"relationship_type": "Dependency",
			"from_id":           actorEl.ID,
			"to_id":             apiEl.ID,
			"diagram_id":        seqDiag.ID,
			"message_y":         180,
		}, "400")

		assertToolErrorContains(t, ctx, session, "vp_create_relationship", map[string]any{
			"relationship_type": "Message",
			"from_id":           actorEl.ID,
			"to_id":             apiEl.ID,
			"message_y":         180,
		}, "400")
	})

	// -------------------------------------------------------------------------
	// 4. vp_batch_mutate: dry_run validation, real message_y execution, and
	//    rollback restoring pre-existing lifeline height.
	// -------------------------------------------------------------------------
	t.Run("batch_mutate_message_y_dry_run_execute_and_rollback", func(t *testing.T) {
		// 4a. dry_run=true rejects negative message_y (400) and InteractionDiagram layout (422).
		dryNegRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"dry_run": true,
				"operations": []map[string]any{
					{
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Message",
							"from_id":           actorEl.ID,
							"to_id":             apiEl.ID,
							"diagram_id":        seqDiag.ID,
							"message_y":         -1,
						},
					},
				},
			},
		})
		dryNegText := assertControlledToolError(t, dryNegRes, err, "batch dry_run negative message_y")
		if !strings.Contains(dryNegText, "400") {
			t.Errorf("expected 400 for negative message_y in dry_run, got: %s", dryNegText)
		}

		dryLayoutRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"dry_run": true,
				"operations": []map[string]any{
					{
						"op": "layout_diagram",
						"params": map[string]any{
							"diagram_id":  seqDiag.ID,
							"layout_type": "auto",
						},
					},
				},
			},
		})
		dryLayoutText := assertControlledToolError(t, dryLayoutRes, err, "batch dry_run layout on InteractionDiagram")
		if !strings.Contains(dryLayoutText, "422") {
			t.Errorf("expected 422 for layout_diagram on InteractionDiagram in dry_run, got: %s", dryLayoutText)
		}

		// 4b. Create a separate SequenceDiagram via vp_batch_mutate with explicit message_y
		//     (lifelines at height=300, message_y=200 so height remains 300).
		batchRes := callBatchMutate(t, ctx, session, map[string]any{
			"dry_run": false,
			"operations": []map[string]any{
				{
					"op":    "create_diagram",
					"alias": "bseq",
					"params": map[string]any{
						"diagram_type": "SequenceDiagram",
						"name":         "E2E_BatchSeqGeom_" + suffix,
					},
				},
				{
					"op":    "create_element",
					"alias": "bll1",
					"params": map[string]any{
						"model_type": "InteractionLifeLine",
						"name":       "Caller_" + suffix,
					},
				},
				{
					"op":    "create_element",
					"alias": "bll2",
					"params": map[string]any{
						"model_type": "InteractionLifeLine",
						"name":       "Worker_" + suffix,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "bsh1",
					"params": map[string]any{
						"diagram_id":       "$ref:bseq",
						"model_element_id": "$ref:bll1",
						"x":                40,
						"y":                40,
						"width":            120,
						"height":           300,
					},
				},
				{
					"op":    "add_node_to_diagram",
					"alias": "bsh2",
					"params": map[string]any{
						"diagram_id":       "$ref:bseq",
						"model_element_id": "$ref:bll2",
						"x":                260,
						"y":                40,
						"width":            120,
						"height":           300,
					},
				},
				{
					"op":    "create_relationship",
					"alias": "bmsg1",
					"params": map[string]any{
						"relationship_type": "Message",
						"from_id":           "$ref:bll1",
						"to_id":             "$ref:bll2",
						"name":              "dispatch",
						"diagram_id":        "$ref:bseq",
						"from_shape_id":     "$ref:bsh1",
						"to_shape_id":       "$ref:bsh2",
						"message_y":         200,
					},
				},
			},
		})
		batchDiagID := batchRes.Aliases["bseq"]
		bll1ID := batchRes.Aliases["bll1"]
		bll2ID := batchRes.Aliases["bll2"]
		bsh1ID := batchRes.Aliases["bsh1"]
		bsh2ID := batchRes.Aliases["bsh2"]
		t.Cleanup(func() { bestEffortDeleteDiagram(t, session, batchDiagID) })

		beforeRbGraph := callGetDiagramWithBounds(t, ctx, session, batchDiagID, true)
		origH1 := findNodeByID(beforeRbGraph.Nodes, bsh1ID).Bounds.Height
		origH2 := findNodeByID(beforeRbGraph.Nodes, bsh2ID).Bounds.Height
		if origH1 != 300 || origH2 != 300 {
			t.Fatalf("expected initial batch lifelines height=300, got h1=%d h2=%d", origH1, origH2)
		}

		// 4c. Batch adds a deep message_y=560 (extending pre-existing lifelines to 580)
		//     followed by a Phase 2 409 failure (duplicate shape without from_shape_id).
		//     Rollback must remove the deep message AND restore both lifeline heights to 300.
		rbRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"dry_run": false,
				"operations": []map[string]any{
					{
						"op":    "create_relationship",
						"alias": "deep_rb_msg",
						"params": map[string]any{
							"relationship_type": "Message",
							"from_id":           bll1ID,
							"to_id":             bll2ID,
							"name":              "deepWillRollback",
							"diagram_id":        batchDiagID,
							"from_shape_id":     bsh1ID,
							"to_shape_id":       bsh2ID,
							"message_y":         560,
						},
					},
					{
						"op":    "create_diagram",
						"alias": "rb_tmp_diag",
						"params": map[string]any{
							"diagram_type": "ClassDiagram",
							"name":         "E2E_RbTmp_" + suffix,
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_c1",
						"params": map[string]any{
							"model_type": "Class",
							"name":       "RbDup_" + suffix,
						},
					},
					{
						"op": "add_node_to_diagram",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_tmp_diag",
							"model_element_id": "$ref:rb_c1",
							"x":                40,
							"y":                40,
						},
					},
					{
						"op": "add_node_to_diagram",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_tmp_diag",
							"model_element_id": "$ref:rb_c1",
							"x":                220,
							"y":                40,
						},
					},
					{
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Dependency",
							"from_id":           "$ref:rb_c1",
							"to_id":             "$ref:rb_c1",
							"diagram_id":        "$ref:rb_tmp_diag",
						},
					},
				},
			},
		})
		rbErrText := assertControlledToolError(t, rbRes, err, "batch rollback after lifeline height extension")
		if !strings.Contains(rbErrText, "409") || !strings.Contains(rbErrText, "rolled_back=true") {
			t.Fatalf("expected 409 with rolled_back=true, got:\n%s", rbErrText)
		}

		afterRbGraph := callGetDiagramWithBounds(t, ctx, session, batchDiagID, true)
		if len(afterRbGraph.Edges) != 1 {
			t.Fatalf("expected only 1 original message after rollback, got %d: %+v",
				len(afterRbGraph.Edges), afterRbGraph.Edges)
		}
		afterH1 := findNodeByID(afterRbGraph.Nodes, bsh1ID).Bounds.Height
		afterH2 := findNodeByID(afterRbGraph.Nodes, bsh2ID).Bounds.Height
		if afterH1 != origH1 || afterH2 != origH2 {
			t.Fatalf("expected pre-existing lifeline heights restored on rollback: want (%d, %d), got (%d, %d)",
				origH1, origH2, afterH1, afterH2)
		}
	})
}
