//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func callFindOrphans(
	t *testing.T,
	ctx context.Context,
	session *mcp.ClientSession,
	args map[string]any,
) *vpclient.OrphanAuditResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_find_orphan_elements",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_find_orphan_elements failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_find_orphan_elements returned error: %s", extractToolText(t, res))
	}
	var out vpclient.OrphanAuditResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal OrphanAuditResult: %v", err)
	}
	return &out
}

func assertGeneralizationCycle409Message(t *testing.T, errMsg string, expectedCycleSubstr string) {
	t.Helper()
	for _, want := range []string{
		"409",
		expectedCycleSubstr,
		"StackOverflowError",
		"vp_get_element",
		"Association",
		"Dependency",
	} {
		if !strings.Contains(errMsg, want) {
			t.Errorf("expected cyclic Generalization 409 error to contain %q, got:\n%s", want, errMsg)
		}
	}
}

func TestSafeDeletionAndCycleGuardE2E(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), 3*mcpCallTimeout)
	defer cancel()

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	suffix := mustUniqueSuffix(t)

	// 1. vp_delete_diagram on a ClassDiagram: confirm guard, 404, preserves model elements (visible as orphans).
	t.Run("delete_class_diagram_preserves_models_as_orphans", func(t *testing.T) {
		clsDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ClassDiagram",
			"name":         "E2E_DeleteClassDiag_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteDiagram(t, session, clsDiag.ID) })

		cls1 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "SurvivingA_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, cls1.ID) })

		cls2 := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "SurvivingB_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, cls2.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       clsDiag.ID,
			"model_element_id": cls1.ID,
			"x":                40,
			"y":                40,
			"width":            140,
			"height":           70,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       clsDiag.ID,
			"model_element_id": cls2.ID,
			"x":                260,
			"y":                40,
			"width":            140,
			"height":           70,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Association",
			"from_id":           cls1.ID,
			"to_id":             cls2.ID,
			"name":              "links",
			"diagram_id":        clsDiag.ID,
		})

		// Missing confirm -> 400 with impact summary
		assertToolErrorContains(t, ctx, session, "vp_delete_diagram", map[string]any{
			"diagram_id": clsDiag.ID,
		}, "confirm=true")

		// Unknown diagram -> 404
		assertToolErrorContains(t, ctx, session, "vp_delete_diagram", map[string]any{
			"diagram_id": "nonexistent_diag_" + suffix,
			"confirm":    true,
		}, "404")

		// Confirmed delete -> 200 with accurate shape/connector counts
		delRes := callDeleteDiagram(t, ctx, session, clsDiag.ID)
		if !delRes.Deleted || delRes.ID != clsDiag.ID || delRes.DiagramType != "ClassDiagram" {
			t.Fatalf("unexpected DiagramDeletion result: %+v", delRes)
		}
		if delRes.RemovedShapeCount < 2 || delRes.RemovedConnectorCount < 1 {
			t.Fatalf("expected >=2 shapes and >=1 connector removed, got %+v", delRes)
		}

		// Diagram must no longer exist in vp_list_diagrams
		for _, d := range callListDiagrams(t, ctx, session) {
			if d.ID == clsDiag.ID {
				t.Fatalf("deleted ClassDiagram %q still appears in vp_list_diagrams", clsDiag.ID)
			}
		}

		// Underlying model elements remain in repository and are now visible in vp_find_orphan_elements
		orphans := callFindOrphans(t, ctx, session, map[string]any{
			"types":              []string{"Class"},
			"include_duplicates": false,
		})
		orphanIDs := make(map[string]bool, len(orphans.Orphans))
		for _, o := range orphans.Orphans {
			orphanIDs[o.ID] = true
		}
		if !orphanIDs[cls1.ID] || !orphanIDs[cls2.ID] {
			t.Fatalf("expected preserved Class elements (%s, %s) in vp_find_orphan_elements after deleting ClassDiagram; found=%v",
				cls1.ID, cls2.ID, orphanIDs)
		}
	})

	// 2. vp_delete_diagram on a populated InteractionDiagram: cascade-deletes local sequence elements, 0 new orphans.
	t.Run("delete_interaction_diagram_cascades_local_elements", func(t *testing.T) {
		baseCls := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "SeqBaseClassifier_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, baseCls.ID) })

		seqDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "SequenceDiagram",
			"name":         "E2E_DeleteSeqDiag_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteDiagram(t, session, seqDiag.ID) })

		llA := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "InteractionLifeLine",
			"name":       "caller_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, llA.ID) })

		llB := callCreateElement(t, ctx, session, map[string]any{
			"model_type":         "InteractionLifeLine",
			"name":               "service_" + suffix,
			"base_classifier_id": baseCls.ID,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, llB.ID) })

		llAShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       seqDiag.ID,
			"model_element_id": llA.ID,
			"x":                80,
			"y":                40,
			"width":            120,
			"height":           300,
		})
		llBShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       seqDiag.ID,
			"model_element_id": llB.ID,
			"x":                320,
			"y":                40,
			"width":            160,
			"height":           300,
		})
		cf := callCreateCombinedFragment(t, ctx, session, map[string]any{
			"diagram_id": seqDiag.ID,
			"name":       "OptBlock_" + suffix,
			"operator":   "opt",
			"operands":   []map[string]any{{"name": "WhenValid", "guard": "ok"}},
			"x":          60,
			"y":          140,
			"width":      440,
			"height":     120,
		})
		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Message",
			"from_id":           llA.ID,
			"to_id":             llB.ID,
			"name":              "ping",
			"diagram_id":        seqDiag.ID,
			"from_shape_id":     llAShape.ID,
			"to_shape_id":       llBShape.ID,
			"message_kind":      "synch",
		})

		delRes := callDeleteDiagram(t, ctx, session, seqDiag.ID)
		if !delRes.Deleted || delRes.DiagramType != "InteractionDiagram" {
			t.Fatalf("unexpected sequence DiagramDeletion result: %+v", delRes)
		}

		// Local sequence elements (lifelines, combined fragment) must not appear as orphans
		orphansAfter := callFindOrphans(t, ctx, session, map[string]any{
			"types":              []string{"InteractionLifeLine", "CombinedFragment"},
			"include_duplicates": false,
		})
		for _, o := range orphansAfter.Orphans {
			if o.ID == llA.ID || o.ID == llB.ID || o.ID == cf.ElementID {
				t.Fatalf("expected InteractionDiagram.delete() to cascade-delete local element %s (%s), but found as orphan",
					o.ID, o.ModelType)
			}
		}

		// Referenced base classifier must still exist
		gotBase := callGetElement(t, ctx, session, baseCls.ID, nil)
		if gotBase.ID != baseCls.ID {
			t.Fatalf("base classifier %q should be preserved after deleting InteractionDiagram", baseCls.ID)
		}
	})

	// 3. vp_delete_diagram on a diagram linked via vp_link_subdiagram: 0 dangling subDiagramIds in GET /snapshot.
	t.Run("delete_linked_subdiagram_cleans_subdiagram_refs_in_snapshot", func(t *testing.T) {
		ownerUC := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "UseCase",
			"name":       "LinkedOwnerUC_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, ownerUC.ID) })

		subDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ActivityDiagram",
			"name":         "E2E_LinkedSubDiag_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteDiagram(t, session, subDiag.ID) })

		linkRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_link_subdiagram",
			Arguments: map[string]any{
				"element_id": ownerUC.ID,
				"diagram_id": subDiag.ID,
			},
		})
		if err != nil || linkRes.IsError {
			t.Fatalf("vp_link_subdiagram failed: err=%v res=%v", err, linkRes)
		}

		_ = callDeleteDiagram(t, ctx, session, subDiag.ID)

		snapCtx, snapCancel := context.WithTimeout(context.Background(), 60*time.Second)
		defer snapCancel()
		snap, err := client.GetProjectSnapshot(snapCtx, vpclient.SnapshotOptions{})
		if err != nil {
			t.Fatalf("GetProjectSnapshot after deleting linked sub-diagram failed: %v", err)
		}
		if vs := modeldiff.ValidateWire(snap); len(vs) != 0 {
			t.Fatalf("expected 0 ValidateWire violations after deleting linked sub-diagram, got %d: %v", len(vs), vs)
		}
		for _, el := range snap.Elements {
			if el.ID == ownerUC.ID {
				for _, sdID := range el.SubDiagramIDs {
					if sdID == subDiag.ID {
						t.Fatalf("owner %q still has dangling subDiagramId %q after vp_delete_diagram", ownerUC.ID, subDiag.ID)
					}
				}
			}
		}
	})

	// 4. vp_create_relationship & vp_batch_mutate reject 1-cycle, 2-cycle, and 3-cycle Generalization with 409 Conflict.
	t.Run("generalization_cycle_guard_409_single_and_batch", func(t *testing.T) {
		clsA := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "CycGuardA_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsA.ID) })
		clsB := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "CycGuardB_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsB.ID) })
		clsC := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "CycGuardC_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsC.ID) })

		// 1-cycle (self-loop): A -> A
		res1, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Generalization",
				"from_id":           clsA.ID,
				"to_id":             clsA.ID,
			},
		})
		if err != nil {
			t.Fatalf("transport error on 1-cycle Generalization: %v", err)
		}
		if !res1.IsError {
			t.Fatalf("expected 409 error for 1-cycle Generalization, got success: %s", extractToolText(t, res1))
		}
		assertGeneralizationCycle409Message(t, extractToolText(t, res1), clsA.Name+" ("+clsA.ID+") -> "+clsA.Name+" ("+clsA.ID+")")

		// Valid A -> B
		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Generalization",
			"from_id":           clsA.ID,
			"to_id":             clsB.ID,
		})

		// 2-cycle: B -> A
		res2, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Generalization",
				"from_id":           clsB.ID,
				"to_id":             clsA.ID,
			},
		})
		if err != nil {
			t.Fatalf("transport error on 2-cycle Generalization: %v", err)
		}
		if !res2.IsError {
			t.Fatalf("expected 409 error for 2-cycle Generalization, got success: %s", extractToolText(t, res2))
		}
		assertGeneralizationCycle409Message(t, extractToolText(t, res2),
			clsB.Name+" ("+clsB.ID+") -> "+clsA.Name+" ("+clsA.ID+") -> "+clsB.Name+" ("+clsB.ID+")")

		// Valid B -> C
		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Generalization",
			"from_id":           clsB.ID,
			"to_id":             clsC.ID,
		})

		// 3-cycle: C -> A
		res3, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Generalization",
				"from_id":           clsC.ID,
				"to_id":             clsA.ID,
			},
		})
		if err != nil {
			t.Fatalf("transport error on 3-cycle Generalization: %v", err)
		}
		if !res3.IsError {
			t.Fatalf("expected 409 error for 3-cycle Generalization, got success: %s", extractToolText(t, res3))
		}
		assertGeneralizationCycle409Message(t, extractToolText(t, res3),
			clsC.Name+" ("+clsC.ID+") -> "+clsA.Name+" ("+clsA.ID+") -> "+clsB.Name+" ("+clsB.ID+") -> "+clsC.Name+" ("+clsC.ID+")")

		// Batch mutate creating a 2-cycle must fail with 409 Conflict and roll back all prior steps cleanly
		batchNameA := "BatchCycA_" + suffix
		batchNameB := "BatchCycB_" + suffix
		batchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_element",
						"alias": "ba",
						"params": map[string]any{
							"model_type": "Class",
							"name":       batchNameA,
						},
					},
					{
						"op":    "create_element",
						"alias": "bb",
						"params": map[string]any{
							"model_type": "Class",
							"name":       batchNameB,
						},
					},
					{
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Generalization",
							"from_id":           "$ref:ba",
							"to_id":             "$ref:bb",
						},
					},
					{
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Generalization",
							"from_id":           "$ref:bb",
							"to_id":             "$ref:ba",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("transport error on cyclic vp_batch_mutate: %v", err)
		}
		if !batchRes.IsError {
			t.Fatalf("expected 409 error on cyclic vp_batch_mutate, got success: %s", extractToolText(t, batchRes))
		}
		batchErrMsg := extractToolText(t, batchRes)
		assertGeneralizationCycle409Message(t, batchErrMsg, batchNameB)
		if !strings.Contains(batchErrMsg, batchNameA) {
			t.Errorf("expected batch cycle error to mention %q, got:\n%s", batchNameA, batchErrMsg)
		}

		// Verify full rollback: neither BatchCycA nor BatchCycB remains in repository
		for _, rolledBackName := range []string{batchNameA, batchNameB} {
			searchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
				Name: "vp_search_elements",
				Arguments: map[string]any{
					"q":          rolledBackName,
					"model_type": "Class",
				},
			})
			if err != nil || searchRes.IsError {
				t.Fatalf("vp_search_elements(%q) failed: err=%v res=%v", rolledBackName, err, searchRes)
			}
			var sr vpclient.ElementSearchResult
			if err := json.Unmarshal([]byte(extractToolText(t, searchRes)), &sr); err != nil {
				t.Fatalf("unmarshal search result: %v", err)
			}
			if sr.Total != 0 {
				t.Fatalf("expected %q to be rolled back after batch 409, found %d element(s)", rolledBackName, sr.Total)
			}
		}
	})

	// 5. vp_delete_element returns affectedDiagramCount + removedDiagramViewCount and leaves 0 dangling relationships.
	t.Run("delete_element_reports_affected_diagram_count_and_cleans_relationships", func(t *testing.T) {
		diag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ClassDiagram",
			"name":         "E2E_DeleteElemSafe_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteDiagram(t, session, diag.ID) })

		target := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "DelTarget_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, target.ID) })

		peer := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "DelPeer_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, peer.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": target.ID,
			"x":                40,
			"y":                40,
			"width":            140,
			"height":           70,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": peer.ID,
			"x":                260,
			"y":                40,
			"width":            140,
			"height":           70,
		})

		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Dependency",
			"from_id":           target.ID,
			"to_id":             peer.ID,
			"name":              "depToPeer",
			"diagram_id":        diag.ID,
		})
		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Association",
			"from_id":           peer.ID,
			"to_id":             target.ID,
			"name":              "assocToTarget",
			"diagram_id":        diag.ID,
		})

		rawRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_delete_element",
			Arguments: map[string]any{
				"element_id": target.ID,
				"confirm":    true,
			},
		})
		if err != nil || rawRes.IsError {
			t.Fatalf("vp_delete_element failed: err=%v res=%v", err, rawRes)
		}
		rawJSON := extractToolText(t, rawRes)
		if strings.Contains(rawJSON, "removedDiagramCount") {
			t.Fatalf("expected legacy field removedDiagramCount to be removed, got JSON: %s", rawJSON)
		}
		var delOut vpclient.ElementDeletion
		if err := json.Unmarshal([]byte(rawJSON), &delOut); err != nil {
			t.Fatalf("unmarshal ElementDeletion: %v", err)
		}
		if !delOut.Deleted || delOut.AffectedDiagramCount != 1 || delOut.RemovedDiagramViewCount != 1 {
			t.Fatalf("expected deleted=true affectedDiagramCount=1 removedDiagramViewCount=1, got %+v", delOut)
		}

		snapCtx, snapCancel := context.WithTimeout(context.Background(), 60*time.Second)
		defer snapCancel()
		snap, err := client.GetProjectSnapshot(snapCtx, vpclient.SnapshotOptions{})
		if err != nil {
			t.Fatalf("GetProjectSnapshot after vp_delete_element failed: %v", err)
		}
		if vs := modeldiff.ValidateWire(snap); len(vs) != 0 {
			t.Fatalf("expected 0 ValidateWire violations (no dangling relationships) after vp_delete_element, got %d: %v", len(vs), vs)
		}
	})

	// 6. Rolled-back [create_diagram(InteractionDiagram), add_node_to_diagram(pre-existing unparented lifeline), <failing step>]
	//    must detach the lifeline from rootFrame before diagram.delete(), preserving the lifeline with 0 leaked diagrams and 0 dangling refs.
	t.Run("batch_rollback_interaction_diagram_preserves_preexisting_unparented_lifeline", func(t *testing.T) {
		preLL := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "InteractionLifeLine",
			"name":       "PreExistingLL_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, preLL.ID) })

		beforeLL := callGetElement(t, ctx, session, preLL.ID, nil)
		if beforeLL.ParentID != "" {
			t.Fatalf("expected pre-existing lifeline %q to start unparented, got parentId=%q", preLL.ID, beforeLL.ParentID)
		}

		rolledBackDiagName := "E2E_RollbackSeqDiag_" + suffix
		tempDupName := "TempDupLL_" + suffix
		batchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "seq",
						"params": map[string]any{
							"diagram_type": "SequenceDiagram",
							"name":         rolledBackDiagName,
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "s_pre",
						"params": map[string]any{
							"diagram_id":       "$ref:seq",
							"model_element_id": preLL.ID,
							"x":                80,
							"y":                40,
							"width":            120,
							"height":           300,
						},
					},
					{
						"op":    "create_element",
						"alias": "dup",
						"params": map[string]any{
							"model_type": "InteractionLifeLine",
							"name":       tempDupName,
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "s_dup1",
						"params": map[string]any{
							"diagram_id":       "$ref:seq",
							"model_element_id": "$ref:dup",
							"x":                260,
							"y":                40,
							"width":            120,
							"height":           300,
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "s_dup2",
						"params": map[string]any{
							"diagram_id":       "$ref:seq",
							"model_element_id": "$ref:dup",
							"x":                420,
							"y":                40,
							"width":            120,
							"height":           300,
						},
					},
					{
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Message",
							"from_id":           "$ref:dup",
							"to_id":             preLL.ID,
							"name":              "ambiguousMsg",
							"diagram_id":        "$ref:seq",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("transport error on InteractionDiagram rollback batch: %v", err)
		}
		if !batchRes.IsError {
			t.Fatalf("expected Phase 2 409 error on ambiguous Message step, got success: %s", extractToolText(t, batchRes))
		}
		errMsg := extractToolText(t, batchRes)
		if !strings.Contains(errMsg, "409") {
			t.Fatalf("expected 409 Conflict from ambiguous Message step, got:\n%s", errMsg)
		}

		// 0 leaked diagrams
		for _, d := range callListDiagrams(t, ctx, session) {
			if d.Name == rolledBackDiagName {
				t.Fatalf("rolled-back SequenceDiagram %q (%s) leaked into vp_list_diagrams", d.Name, d.ID)
			}
		}

		// Pre-existing unparented lifeline MUST survive rollback and return to project root (parentId == "")
		afterLL := callGetElement(t, ctx, session, preLL.ID, nil)
		if afterLL.ID != preLL.ID || afterLL.Name != preLL.Name {
			t.Fatalf("pre-existing lifeline mismatch after rollback: got %+v", afterLL)
		}
		if afterLL.ParentID != "" {
			t.Fatalf("expected pre-existing lifeline %q to be detached back to project root (parentId==\"\") after rollback, got parentId=%q",
				preLL.ID, afterLL.ParentID)
		}

		// Temporary batch-created lifeline must be rolled back
		searchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_search_elements",
			Arguments: map[string]any{
				"q":          tempDupName,
				"model_type": "InteractionLifeLine",
			},
		})
		if err != nil || searchRes.IsError {
			t.Fatalf("vp_search_elements(%q) failed: err=%v res=%v", tempDupName, err, searchRes)
		}
		var sr vpclient.ElementSearchResult
		if err := json.Unmarshal([]byte(extractToolText(t, searchRes)), &sr); err != nil {
			t.Fatalf("unmarshal search result: %v", err)
		}
		if sr.Total != 0 {
			t.Fatalf("expected temporary lifeline %q to be rolled back, found %d element(s)", tempDupName, sr.Total)
		}

		// Snapshot must have 0 ValidateWire violations (0 dangling refs) and still contain preLL unparented
		snapCtx, snapCancel := context.WithTimeout(context.Background(), 60*time.Second)
		defer snapCancel()
		snap, err := client.GetProjectSnapshot(snapCtx, vpclient.SnapshotOptions{})
		if err != nil {
			t.Fatalf("GetProjectSnapshot after InteractionDiagram batch rollback failed: %v", err)
		}
		if vs := modeldiff.ValidateWire(snap); len(vs) != 0 {
			t.Fatalf("expected 0 ValidateWire violations after InteractionDiagram batch rollback, got %d: %v", len(vs), vs)
		}
		foundPreLL := false
		for _, el := range snap.Elements {
			if el.ID == preLL.ID {
				foundPreLL = true
				if el.ParentID != "" {
					t.Fatalf("expected pre-existing lifeline %q in snapshot to have empty parentId, got %q", preLL.ID, el.ParentID)
				}
			}
		}
		if !foundPreLL {
			t.Fatalf("pre-existing lifeline %q missing from snapshot after InteractionDiagram batch rollback", preLL.ID)
		}
	})
}
