//go:build e2e

package e2e_test

import (
	"context"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"
)

func TestActivityAndStateMachineE2E(t *testing.T) {
	requireBridgeOnline(t)
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	var createdActivityDiagID string
	var createdActionID string
	var createdStateDiagID string
	var createdCompositeStateID string
	var createdTransitionID string

	// 1. Activity Diagram full round-trip.
	t.Run("activity_diagram_round_trip", func(t *testing.T) {
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})

		diag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type":  "ActivityDiagram",
			"name":          "E2E Order Fulfillment Activity",
			"documentation": "Headless E2E Activity Diagram",
		})
		if diag.Type != "ActivityDiagram" {
			t.Fatalf("expected ActivityDiagram type, got %q", diag.Type)
		}
		createdActivityDiagID = diag.ID

		// 2 ActivityPartitions placed on diagram.
		partCustomer := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "ActivityPartition",
			"name":       "Customer",
		})
		partSystem := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "ActivityPartition",
			"name":       "FulfillmentSystem",
		})
		partCustShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": partCustomer.ID,
			"x":                20,
			"y":                20,
			"width":            320,
			"height":           520,
		})
		partSysShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       diag.ID,
			"model_element_id": partSystem.ID,
			"x":                360,
			"y":                20,
			"width":            420,
			"height":           520,
		})

		// Create all Activity node types.
		initNode := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialNode", "name": "Start"})
		actPlace := callCreateElement(t, ctx, session, map[string]any{"model_type": "Action", "name": "Place Order"})
		createdActionID = actPlace.ID
		decValid := callCreateElement(t, ctx, session, map[string]any{"model_type": "DecisionNode", "name": "Valid?"})
		forkNode := callCreateElement(t, ctx, session, map[string]any{"model_type": "ForkNode"})
		actCharge := callCreateElement(t, ctx, session, map[string]any{"model_type": "Action", "name": "Charge Card"})
		actReserve := callCreateElement(t, ctx, session, map[string]any{"model_type": "Action", "name": "Reserve Stock"})
		joinNode := callCreateElement(t, ctx, session, map[string]any{"model_type": "JoinNode"})
		mergeNode := callCreateElement(t, ctx, session, map[string]any{"model_type": "MergeNode"})
		objOrder := callCreateElement(t, ctx, session, map[string]any{"model_type": "ObjectNode", "name": "OrderPayload"})
		flowFinal := callCreateElement(t, ctx, session, map[string]any{"model_type": "FlowFinalNode"})
		actFinal := callCreateElement(t, ctx, session, map[string]any{"model_type": "ActivityFinalNode"})

		// Place nodes inside partitions via parent_diagram_element_id.
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          initNode.ID,
			"x":                         80,
			"y":                         60,
			"width":                     24,
			"height":                    24,
			"parent_diagram_element_id": partCustShape.ID,
		})
		placeShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          actPlace.ID,
			"x":                         60,
			"y":                         120,
			"width":                     140,
			"height":                    50,
			"parent_diagram_element_id": partCustShape.ID,
		})
		if placeShape.ParentID != partCustShape.ID {
			t.Errorf("expected Action shape parentId=%q, got %q", partCustShape.ID, placeShape.ParentID)
		}
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          decValid.ID,
			"x":                         420,
			"y":                         80,
			"width":                     40,
			"height":                    40,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          forkNode.ID,
			"x":                         420,
			"y":                         160,
			"width":                     80,
			"height":                    10,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          actCharge.ID,
			"x":                         380,
			"y":                         210,
			"width":                     120,
			"height":                    45,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          actReserve.ID,
			"x":                         530,
			"y":                         210,
			"width":                     120,
			"height":                    45,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          joinNode.ID,
			"x":                         440,
			"y":                         290,
			"width":                     80,
			"height":                    10,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          mergeNode.ID,
			"x":                         460,
			"y":                         340,
			"width":                     40,
			"height":                    40,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          objOrder.ID,
			"x":                         80,
			"y":                         220,
			"width":                     120,
			"height":                    45,
			"parent_diagram_element_id": partCustShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          flowFinal.ID,
			"x":                         620,
			"y":                         100,
			"width":                     24,
			"height":                    24,
			"parent_diagram_element_id": partSysShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                diag.ID,
			"model_element_id":          actFinal.ID,
			"x":                         470,
			"y":                         430,
			"width":                     28,
			"height":                    28,
			"parent_diagram_element_id": partSysShape.ID,
		})

		// Wire ControlFlows (including guard) and ObjectFlow (with guard backed by IGuard).
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           initNode.ID,
			"to_id":             actPlace.ID,
			"diagram_id":        diag.ID,
		})
		cfGuarded := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           decValid.ID,
			"to_id":             forkNode.ID,
			"diagram_id":        diag.ID,
			"guard":             "order.total > 0",
		})
		if cfGuarded.Activity == nil || cfGuarded.Activity.Guard != "order.total > 0" {
			t.Fatalf("expected ControlFlow guard 'order.total > 0', got %+v", cfGuarded.Activity)
		}
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           decValid.ID,
			"to_id":             flowFinal.ID,
			"diagram_id":        diag.ID,
			"guard":             "else",
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           forkNode.ID,
			"to_id":             actCharge.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           forkNode.ID,
			"to_id":             actReserve.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           actCharge.ID,
			"to_id":             joinNode.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           actReserve.ID,
			"to_id":             joinNode.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           joinNode.ID,
			"to_id":             mergeNode.ID,
			"diagram_id":        diag.ID,
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ControlFlow",
			"from_id":           mergeNode.ID,
			"to_id":             actFinal.ID,
			"diagram_id":        diag.ID,
		})

		objFlow := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "ObjectFlow",
			"from_id":           actPlace.ID,
			"to_id":             objOrder.ID,
			"diagram_id":        diag.ID,
			"activity": map[string]any{
				"guard": "payload != null",
			},
		})
		if objFlow.Activity == nil || objFlow.Activity.Guard != "payload != null" {
			t.Fatalf("expected ObjectFlow guard 'payload != null', got %+v", objFlow.Activity)
		}

		// Update ObjectFlow guard -> verify updated guard reads back cleanly.
		updatedOF := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": objFlow.ID,
			"activity": map[string]any{
				"guard": "payload.validated",
			},
		})
		if updatedOF.Activity == nil || updatedOF.Activity.Guard != "payload.validated" {
			t.Fatalf("expected updated ObjectFlow guard 'payload.validated', got %+v", updatedOF.Activity)
		}

		// Clear ObjectFlow guard ("") -> verify activity omitted and zero orphans created.
		clearedOF := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": objFlow.ID,
			"activity": map[string]any{
				"guard": "",
			},
		})
		if clearedOF.Activity != nil {
			t.Errorf("expected cleared ObjectFlow activity to be omitted, got %+v", clearedOF.Activity)
		}
		afterActOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterActOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Errorf("expected zero new orphans after ActivityDiagram round-trip (before=%d, after=%d, orphans=%+v)",
				beforeOrphans.OrphanCount, afterActOrphans.OrphanCount, afterActOrphans.Orphans)
		}

		// Layout & export PNG.
		layoutRes := callLayoutDiagram(t, ctx, session, map[string]any{
			"diagram_id":  diag.ID,
			"layout_type": "auto",
		})
		if layoutRes.ElementCount == 0 {
			t.Errorf("expected positive elementCount after layout, got %+v", layoutRes)
		}
		assertExportDiagramPngSucceeds(t, ctx, session, diag.ID)

		// Read verification via vp_get_diagram & vp_get_element.
		graph := callGetDiagram(t, ctx, session, diag.ID)
		foundActionNode := false
		for _, n := range graph.Nodes {
			if n.ModelElementID == actPlace.ID {
				foundActionNode = true
				if n.ParentID != partCustShape.ID {
					t.Errorf("expected diagram node parentId=%q, got %q", partCustShape.ID, n.ParentID)
				}
				if n.Activity == nil || n.Activity.NodeKind != "action" {
					t.Errorf("expected activity.nodeKind='action', got %+v", n.Activity)
				}
				if n.StateMachine != nil {
					t.Errorf("expected zero stateMachine noise on ActivityDiagram node, got %+v", n.StateMachine)
				}
			}
		}
		if !foundActionNode {
			t.Fatalf("Place Order Action node not found in ActivityDiagram graph")
		}

		foundGuardedEdge := false
		for _, e := range graph.Edges {
			if e.ModelElementID == cfGuarded.ID {
				foundGuardedEdge = true
				if e.Activity == nil || e.Activity.Guard != "order.total > 0" {
					t.Errorf("expected ControlFlow edge activity.guard='order.total > 0', got %+v", e.Activity)
				}
				if e.StateMachine != nil {
					t.Errorf("expected zero stateMachine noise on ActivityDiagram edge, got %+v", e.StateMachine)
				}
			}
		}
		if !foundGuardedEdge {
			t.Fatalf("Guarded ControlFlow edge not found in ActivityDiagram graph")
		}

		actElem := callGetElementFull(t, ctx, session, actPlace.ID)
		if actElem.Activity == nil || actElem.Activity.PartitionID != partCustomer.ID {
			t.Errorf("expected Action vp_get_element activity.partitionId=%q, got %+v", partCustomer.ID, actElem.Activity)
		}
		if actElem.StateMachine != nil {
			t.Errorf("expected zero stateMachine noise on Action element, got %+v", actElem.StateMachine)
		}
	})

	// 2. State Machine Diagram full round-trip + orphan-free sub-element lifecycle.
	t.Run("state_machine_round_trip_and_orphan_free_updates", func(t *testing.T) {
		beforeOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		beforeActivities := callSearchElements(t, ctx, session, map[string]any{"model_type": "Activity"}).Total
		beforeTriggers := callSearchElements(t, ctx, session, map[string]any{"model_type": "Trigger"}).Total
		beforeConstraints := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConstraintElement"}).Total

		diag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "StateMachineDiagram",
			"name":         "E2E Order State Machine",
		})
		if diag.Type != "StateDiagram" {
			t.Fatalf("expected canonical StateDiagram type, got %q", diag.Type)
		}
		createdStateDiagID = diag.ID

		initPseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialPseudoState"})
		compositeState := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "State",
			"name":       "Processing",
			"state_machine": map[string]any{
				"entry":       "lockInventory()",
				"do_activity": "monitorPayment()",
				"exit":        "releaseLock()",
			},
		})
		createdCompositeStateID = compositeState.ID
		if compositeState.StateMachine == nil ||
			compositeState.StateMachine.Entry != "lockInventory()" ||
			compositeState.StateMachine.DoActivity != "monitorPayment()" ||
			compositeState.StateMachine.Exit != "releaseLock()" {
			t.Fatalf("unexpected created composite state details: %+v", compositeState.StateMachine)
		}

		subA := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "State",
			"name":       "Authorizing",
			"parent_id":  compositeState.ID,
		})
		subB := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "State",
			"name":       "Capturing",
			"parent_id":  compositeState.ID,
		})
		choicePseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "ChoicePseudoState"})
		junctionPseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "JunctionPseudoState"})
		shallowHist := callCreateElement(t, ctx, session, map[string]any{"model_type": "ShallowHistoryPseudoState"})
		deepHist := callCreateElement(t, ctx, session, map[string]any{"model_type": "DeepHistoryPseudoState"})
		forkPseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "ForkPseudoState"})
		joinPseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "JoinPseudoState"})
		termPseudo := callCreateElement(t, ctx, session, map[string]any{"model_type": "TerminatePseudoState"})
		finalState := callCreateElement(t, ctx, session, map[string]any{"model_type": "FinalState", "name": "Completed"})

		// Place shapes (nesting substates inside composite State via parent_diagram_element_id).
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": initPseudo.ID, "x": 40, "y": 140, "width": 24, "height": 24,
		})
		compShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": compositeState.ID, "x": 120, "y": 40, "width": 380, "height": 260,
		})
		subAShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": subA.ID, "x": 150, "y": 110, "width": 120, "height": 60,
			"parent_diagram_element_id": compShape.ID,
		})
		if subAShape.ParentID != compShape.ID {
			t.Errorf("expected substate shape parentId=%q, got %q", compShape.ID, subAShape.ParentID)
		}
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": subB.ID, "x": 320, "y": 110, "width": 120, "height": 60,
			"parent_diagram_element_id": compShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": choicePseudo.ID, "x": 560, "y": 140, "width": 36, "height": 36,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": junctionPseudo.ID, "x": 560, "y": 240, "width": 20, "height": 20,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": shallowHist.ID, "x": 150, "y": 210, "width": 24, "height": 24,
			"parent_diagram_element_id": compShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": deepHist.ID, "x": 200, "y": 210, "width": 24, "height": 24,
			"parent_diagram_element_id": compShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": forkPseudo.ID, "x": 320, "y": 210, "width": 60, "height": 10,
			"parent_diagram_element_id": compShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": joinPseudo.ID, "x": 400, "y": 210, "width": 60, "height": 10,
			"parent_diagram_element_id": compShape.ID,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": termPseudo.ID, "x": 660, "y": 230, "width": 28, "height": 28,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id": diag.ID, "model_element_id": finalState.ID, "x": 660, "y": 140, "width": 28, "height": 28,
		})

		// Create transitions.
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Transition",
			"from_id":           initPseudo.ID,
			"to_id":             compositeState.ID,
			"diagram_id":        diag.ID,
		})
		trSub := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Transition",
			"from_id":           subA.ID,
			"to_id":             subB.ID,
			"diagram_id":        diag.ID,
			"state_machine": map[string]any{
				"trigger": "authorized",
				"guard":   "amount <= limit",
				"effect":  "captureFunds()",
				"kind":    "local",
			},
		})
		createdTransitionID = trSub.ID
		if trSub.StateMachine == nil ||
			trSub.StateMachine.Trigger != "authorized" ||
			trSub.StateMachine.Guard != "amount <= limit" ||
			trSub.StateMachine.Effect != "captureFunds()" ||
			trSub.StateMachine.Kind != "local" {
			t.Fatalf("unexpected created Transition details: %+v", trSub.StateMachine)
		}

		trToChoice := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Transition",
			"from_id":           compositeState.ID,
			"to_id":             choicePseudo.ID,
			"diagram_id":        diag.ID,
			"state_machine": map[string]any{
				"trigger": "e2e_settled_trigger",
				"guard":   "paid == true",
				"effect":  "emitReceipt()",
				"kind":    "external",
			},
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Transition",
			"from_id":           choicePseudo.ID,
			"to_id":             finalState.ID,
			"diagram_id":        diag.ID,
			"guard":             "approved",
		})
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Transition",
			"from_id":           choicePseudo.ID,
			"to_id":             termPseudo.ID,
			"diagram_id":        diag.ID,
			"guard":             "fraudDetected",
		})

		// Update & clear State.entry ("") -> 1 IActivity deleted, do_activity & exit preserved.
		updatedState := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": compositeState.ID,
			"state_machine": map[string]any{
				"entry": "",
			},
		})
		if updatedState.StateMachine == nil ||
			updatedState.StateMachine.Entry != "" ||
			updatedState.StateMachine.DoActivity != "monitorPayment()" ||
			updatedState.StateMachine.Exit != "releaseLock()" {
			t.Fatalf("unexpected updated composite state details after clearing entry: %+v", updatedState.StateMachine)
		}
		if updatedState.StateMachine.IsComposite == nil || !*updatedState.StateMachine.IsComposite {
			t.Errorf("expected composite state isComposite=true, got %+v", updatedState.StateMachine.IsComposite)
		}

		// Update & clear trToChoice trigger, guard, effect ("") -> old sub-elements deleted cleanly.
		clearedTr := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": trToChoice.ID,
			"state_machine": map[string]any{
				"trigger": "",
				"guard":   "",
				"effect":  "",
			},
		})
		if clearedTr.StateMachine == nil ||
			clearedTr.StateMachine.Trigger != "" ||
			clearedTr.StateMachine.Guard != "" ||
			clearedTr.StateMachine.Effect != "" {
			t.Fatalf("expected cleared transition fields, got %+v", clearedTr.StateMachine)
		}

		// Verify exact live sub-element counts (zero leaks!).
		// Live Activities: do_activity (1) + exit (1) + trSub.effect (1) = +3.
		afterActivities := callSearchElements(t, ctx, session, map[string]any{"model_type": "Activity"}).Total
		if afterActivities != beforeActivities+3 {
			t.Errorf("Activity count mismatch (expected +3 live, zero leaked): before=%d after=%d", beforeActivities, afterActivities)
		}
		// Live Triggers: VP 18.1 stores attached ITrigger entries inside ITransition2.triggers2
		// (not indexed in project.allLevelModelElementIterator()), so verify zero leaked Trigger
		// elements and that the cleared "e2e_settled_trigger" is absent from repository search.
		afterTriggers := callSearchElements(t, ctx, session, map[string]any{"model_type": "Trigger"}).Total
		if afterTriggers > beforeTriggers {
			t.Errorf("leaked detached Trigger elements detected: before=%d after=%d", beforeTriggers, afterTriggers)
		}
		if clearedTrigSearch := callSearchElements(t, ctx, session, map[string]any{"q": "e2e_settled_trigger"}); clearedTrigSearch.Total != 0 {
			t.Errorf("expected cleared trigger 'e2e_settled_trigger' to be deleted, found %d: %+v", clearedTrigSearch.Total, clearedTrigSearch.Items)
		}
		// Live ConstraintElements: trSub.guard (1) + choice->final (1) + choice->term (1) = +3.
		afterConstraints := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConstraintElement"}).Total
		if afterConstraints != beforeConstraints+3 {
			t.Errorf("ConstraintElement count mismatch (expected +3 live, zero leaked): before=%d after=%d", beforeConstraints, afterConstraints)
		}

		// Verify vp_find_orphan_elements reports ZERO new orphans (and zero false positives for attached sub-elements!).
		afterOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterOrphans.OrphanCount != beforeOrphans.OrphanCount {
			t.Errorf("expected zero new orphans (and zero false positives), before=%d after=%d orphans=%+v",
				beforeOrphans.OrphanCount, afterOrphans.OrphanCount, afterOrphans.Orphans)
		}

		// Verify vp_get_diagram lightweight StateMachine summaries.
		graph := callGetDiagram(t, ctx, session, diag.ID)
		foundComposite := false
		for _, n := range graph.Nodes {
			if n.ModelElementID == compositeState.ID {
				foundComposite = true
				if n.StateMachine == nil ||
					n.StateMachine.Entry != "" ||
					n.StateMachine.DoActivity != "monitorPayment()" ||
					n.StateMachine.Exit != "releaseLock()" ||
					n.StateMachine.IsComposite == nil || !*n.StateMachine.IsComposite {
					t.Errorf("unexpected composite state node summary: %+v", n.StateMachine)
				}
				if n.Activity != nil {
					t.Errorf("expected zero activity noise on StateDiagram node, got %+v", n.Activity)
				}
			}
		}
		if !foundComposite {
			t.Fatalf("composite state not found in StateDiagram graph")
		}

		foundLocalEdge := false
		for _, e := range graph.Edges {
			if e.ModelElementID == trSub.ID {
				foundLocalEdge = true
				if e.StateMachine == nil ||
					e.StateMachine.Trigger != "authorized" ||
					e.StateMachine.Guard != "amount <= limit" ||
					e.StateMachine.Effect != "captureFunds()" ||
					e.StateMachine.Kind != "local" {
					t.Errorf("unexpected Transition edge summary: %+v", e.StateMachine)
				}
				if e.Activity != nil {
					t.Errorf("expected zero activity noise on StateDiagram edge, got %+v", e.Activity)
				}
			}
		}
		if !foundLocalEdge {
			t.Fatalf("local Transition edge not found in StateDiagram graph")
		}

		// Export PNG.
		assertExportDiagramPngSucceeds(t, ctx, session, diag.ID)
	})

	// 3. vp_batch_mutate: dry_run, multi-step $ref state machine creation, and forced mid-batch rollback.
	t.Run("batch_mutate_dry_run_chain_and_rollback", func(t *testing.T) {
		if testEnv.mode == "headless" {
			_ = callSaveProject(t, ctx, session)
		}
		beforeDry := callGetProjectInfo(t, ctx, session)

		smBatchOps := []map[string]any{
			{
				"op":    "create_diagram",
				"alias": "sm_d",
				"params": map[string]any{
					"diagram_type": "StateMachineDiagram",
					"name":         "E2E Batch StateMachine",
				},
			},
			{
				"op":    "create_element",
				"alias": "sm_init",
				"params": map[string]any{
					"model_type": "InitialPseudoState",
				},
			},
			{
				"op":    "create_element",
				"alias": "sm_active",
				"params": map[string]any{
					"model_type": "State",
					"name":       "BatchActive",
					"state_machine": map[string]any{
						"entry":       "batchEnter()",
						"do_activity": "batchRun()",
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "sm_done",
				"params": map[string]any{
					"model_type": "FinalState",
					"name":       "BatchDone",
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "sh_init",
				"params": map[string]any{
					"diagram_id":       "$ref:sm_d",
					"model_element_id": "$ref:sm_init",
					"x":                40,
					"y":                80,
					"width":            24,
					"height":           24,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "sh_active",
				"params": map[string]any{
					"diagram_id":       "$ref:sm_d",
					"model_element_id": "$ref:sm_active",
					"x":                140,
					"y":                60,
					"width":            160,
					"height":           80,
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "sh_done",
				"params": map[string]any{
					"diagram_id":       "$ref:sm_d",
					"model_element_id": "$ref:sm_done",
					"x":                380,
					"y":                80,
					"width":            28,
					"height":           28,
				},
			},
			{
				"op":    "create_relationship",
				"alias": "tr_start",
				"params": map[string]any{
					"relationship_type": "Transition",
					"from_id":           "$ref:sm_init",
					"to_id":             "$ref:sm_active",
					"diagram_id":        "$ref:sm_d",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "tr_finish",
				"params": map[string]any{
					"relationship_type": "Transition",
					"from_id":           "$ref:sm_active",
					"to_id":             "$ref:sm_done",
					"diagram_id":        "$ref:sm_d",
					"state_machine": map[string]any{
						"trigger": "complete",
						"guard":   "isValid",
						"effect":  "notify()",
					},
				},
			},
		}

		// 3a: dry_run=true leaves project clean (isModified == false).
		dryRes := callBatchMutate(t, ctx, session, map[string]any{
			"dry_run":    true,
			"operations": smBatchOps,
		})
		if !dryRes.DryRun || !dryRes.Validated || dryRes.ExecutedCount != 0 {
			t.Fatalf("unexpected dry_run result: %+v", dryRes)
		}
		afterDry := callGetProjectInfo(t, ctx, session)
		if afterDry.DiagramCount != beforeDry.DiagramCount || afterDry.ModelElementCount != beforeDry.ModelElementCount {
			t.Fatalf("dry_run mutated project counts: before=%+v after=%+v", beforeDry, afterDry)
		}
		if testEnv.mode == "headless" && afterDry.Dirty {
			t.Errorf("expected isModified == false after dry_run, got Dirty=true")
		}

		// 3b: execute real batch.
		batchRes := callBatchMutate(t, ctx, session, map[string]any{
			"operations": smBatchOps,
		})
		if batchRes.ExecutedCount != len(smBatchOps) {
			t.Fatalf("expected %d executed steps, got %d", len(smBatchOps), batchRes.ExecutedCount)
		}
		smGraph := callGetDiagram(t, ctx, session, batchRes.Aliases["sm_d"])
		if len(smGraph.Nodes) != 3 || len(smGraph.Edges) != 2 {
			t.Fatalf("expected 3 nodes and 2 edges in batch state machine, got nodes=%d edges=%d", len(smGraph.Nodes), len(smGraph.Edges))
		}

		// 3c: forced mid-batch failure rolls back diagram, states, transitions, and all sub-elements cleanly!
		beforeRollbackInfo := callGetProjectInfo(t, ctx, session)
		beforeRollbackOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		beforeRollbackActivities := callSearchElements(t, ctx, session, map[string]any{"model_type": "Activity"}).Total
		beforeRollbackTriggers := callSearchElements(t, ctx, session, map[string]any{"model_type": "Trigger"}).Total
		beforeRollbackConstraints := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConstraintElement"}).Total

		failRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "rb_sm_d",
						"params": map[string]any{
							"diagram_type": "StateMachineDiagram",
							"name":         "RollbackSMDiagram",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_s1",
						"params": map[string]any{
							"model_type": "State",
							"name":       "RollbackState1",
							"state_machine": map[string]any{
								"entry":       "rbEnter()",
								"do_activity": "rbDo()",
								"exit":        "rbExit()",
							},
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_s2",
						"params": map[string]any{
							"model_type": "FinalState",
							"name":       "RollbackDone",
						},
					},
					{
						"op":    "create_relationship",
						"alias": "rb_tr_model",
						"params": map[string]any{
							"relationship_type": "Transition",
							"from_id":           "$ref:rb_s1",
							"to_id":             "$ref:rb_s2",
							"state_machine": map[string]any{
								"trigger": "rbEvent",
								"guard":   "rbGuard",
								"effect":  "rbEffect()",
							},
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_s1_v1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_sm_d",
							"model_element_id": "$ref:rb_s1",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_s1_v2",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_sm_d",
							"model_element_id": "$ref:rb_s1",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_s2_v1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_sm_d",
							"model_element_id": "$ref:rb_s2",
						},
					},
					{
						// Deterministic Phase 2 409 Conflict: rb_s1 has 2 shapes on rb_sm_d and from_shape_id is omitted.
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Transition",
							"from_id":           "$ref:rb_s1",
							"to_id":             "$ref:rb_s2",
							"diagram_id":        "$ref:rb_sm_d",
						},
					},
				},
			},
		})
		if err != nil {
			t.Fatalf("CallTool transport error: %v", err)
		}
		failText := extractToolText(t, failRes)
		if !failRes.IsError || !strings.Contains(failText, "409") || !strings.Contains(failText, "rolled_back=true") {
			t.Fatalf("expected 409 with rolled_back=true, got isError=%v text=%s", failRes.IsError, failText)
		}

		afterRollbackInfo := callGetProjectInfo(t, ctx, session)
		if afterRollbackInfo.DiagramCount != beforeRollbackInfo.DiagramCount {
			t.Errorf("diagram count changed after rollback: before=%d after=%d", beforeRollbackInfo.DiagramCount, afterRollbackInfo.DiagramCount)
		}
		if callSearchElements(t, ctx, session, map[string]any{"q": "RollbackState1"}).Total != 0 {
			t.Errorf("expected RollbackState1 to be deleted after rollback")
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "Activity"}).Total; got != beforeRollbackActivities {
			t.Errorf("Activity count leaked after rollback: before=%d after=%d", beforeRollbackActivities, got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "Trigger"}).Total; got != beforeRollbackTriggers {
			t.Errorf("Trigger count leaked after rollback: before=%d after=%d", beforeRollbackTriggers, got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "ConstraintElement"}).Total; got != beforeRollbackConstraints {
			t.Errorf("ConstraintElement count leaked after rollback: before=%d after=%d", beforeRollbackConstraints, got)
		}
		afterRollbackOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterRollbackOrphans.OrphanCount != beforeRollbackOrphans.OrphanCount {
			t.Errorf("orphan count changed after rollback: before=%d after=%d orphans=%+v",
				beforeRollbackOrphans.OrphanCount, afterRollbackOrphans.OrphanCount, afterRollbackOrphans.Orphans)
		}
	})

	// 4. Zero-noise isolation on Class & BPMN diagrams/elements + --read-only verification.
	t.Run("zero_noise_isolation_and_read_only_mode", func(t *testing.T) {
		diagrams := callListDiagrams(t, ctx, session)
		checkedClass := false
		for _, d := range diagrams {
			if d.Type == "ClassDiagram" || d.Type == "BusinessProcessDiagram" {
				rawRes, err := session.CallTool(ctx, &mcp.CallToolParams{
					Name:      "vp_get_diagram",
					Arguments: map[string]any{"diagram_id": d.ID},
				})
				if err != nil || rawRes.IsError {
					t.Fatalf("vp_get_diagram(%s) failed: err=%v res=%v", d.ID, err, rawRes)
				}
				rawJSON := extractToolText(t, rawRes)
				if strings.Contains(rawJSON, `"activity"`) || strings.Contains(rawJSON, `"stateMachine"`) {
					t.Errorf("unexpected activity/stateMachine noise on %s diagram %s: %s", d.Type, d.ID, rawJSON)
				}
				graph := callGetDiagram(t, ctx, session, d.ID)
				if len(graph.Nodes) > 0 && graph.Nodes[0].ModelElementID != "" {
					elemRaw := callGetElementRaw(t, ctx, session, graph.Nodes[0].ModelElementID)
					if strings.Contains(elemRaw, `"activity"`) || strings.Contains(elemRaw, `"stateMachine"`) {
						t.Errorf("unexpected activity/stateMachine noise on %s element %s: %s",
							d.Type, graph.Nodes[0].ModelElementID, elemRaw)
					}
				}
				if d.Type == "ClassDiagram" {
					checkedClass = true
				}
			}
		}
		if !checkedClass {
			t.Errorf("expected at least one ClassDiagram in fixture to verify zero-noise isolation")
		}

		// Verify --read-only exposes 12 tools and returns Activity & State Machine read fields cleanly.
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		if len(listRes.Tools) != 12 {
			t.Fatalf("expected 12 read-only tools, got %d", len(listRes.Tools))
		}

		roActGraph := callGetDiagram(t, ctx, roSession, createdActivityDiagID)
		if len(roActGraph.Nodes) == 0 {
			t.Fatalf("expected nodes in ActivityDiagram in --read-only mode")
		}
		roActElem := callGetElementFull(t, ctx, roSession, createdActionID)
		if roActElem.Activity == nil || roActElem.Activity.PartitionID == "" {
			t.Errorf("expected activity.partitionId in --read-only mode, got %+v", roActElem.Activity)
		}

		roSmGraph := callGetDiagram(t, ctx, roSession, createdStateDiagID)
		if len(roSmGraph.Nodes) == 0 {
			t.Fatalf("expected nodes in StateDiagram in --read-only mode")
		}
		roStateElem := callGetElementFull(t, ctx, roSession, createdCompositeStateID)
		if roStateElem.StateMachine == nil || roStateElem.StateMachine.DoActivity != "monitorPayment()" {
			t.Errorf("expected stateMachine.doActivity in --read-only mode, got %+v", roStateElem.StateMachine)
		}
		roTrElem := callGetElementFull(t, ctx, roSession, createdTransitionID)
		if roTrElem.StateMachine == nil || roTrElem.StateMachine.Trigger != "authorized" {
			t.Errorf("expected Transition stateMachine.trigger in --read-only mode, got %+v", roTrElem.StateMachine)
		}
	})
}

func assertExportDiagramPngSucceeds(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID string) {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"format":     "png",
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_export_diagram_image(%s) failed: err=%v res=%v", diagramID, err, res)
	}
	for _, c := range res.Content {
		if img, ok := c.(*mcp.ImageContent); ok && len(img.Data) > 0 {
			return
		}
	}
	t.Fatalf("expected non-empty PNG ImageContent for diagram %s", diagramID)
}
