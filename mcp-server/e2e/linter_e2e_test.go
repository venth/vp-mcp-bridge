//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func callValidateDiagram(
	t *testing.T,
	ctx context.Context,
	session *mcp.ClientSession,
	args map[string]any,
) *vpclient.DiagramValidationResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_validate_diagram",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_validate_diagram(%v) transport error: %v", args, err)
	}
	if res.IsError {
		t.Fatalf("vp_validate_diagram(%v) returned tool error: %s", args, extractToolText(t, res))
	}
	var out vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal DiagramValidationResult: %v", err)
	}
	return &out
}

func assertViolationPresent(
	t *testing.T,
	res *vpclient.DiagramValidationResult,
	wantRuleID string,
	wantSeverity string,
) vpclient.DiagramViolation {
	t.Helper()
	for _, v := range res.Violations {
		if v.RuleID == wantRuleID && (wantSeverity == "" || v.Severity == wantSeverity) {
			if strings.TrimSpace(v.Message) == "" {
				t.Errorf("violation %s missing message: %+v", wantRuleID, v)
			}
			if strings.TrimSpace(v.Rationale) == "" {
				t.Errorf("violation %s missing rationale: %+v", wantRuleID, v)
			}
			if strings.TrimSpace(v.Suggestion) == "" {
				t.Errorf("violation %s missing suggestion: %+v", wantRuleID, v)
			}
			if strings.TrimSpace(v.DiagramElementID) == "" {
				t.Errorf("violation %s missing diagramElementId: %+v", wantRuleID, v)
			}
			return v
		}
	}
	t.Fatalf("expected violation %s (severity=%q) in %+v", wantRuleID, wantSeverity, res.Violations)
	return vpclient.DiagramViolation{}
}

func hasRuleViolation(res *vpclient.DiagramValidationResult, ruleID string) bool {
	for _, v := range res.Violations {
		if v.RuleID == ruleID {
			return true
		}
	}
	return false
}

func TestDiagramLinterE2E(t *testing.T) {
	requireBridgeOnline(t)

	// 1. Verify --read-only mode exposes vp_validate_diagram, updates vp_review_diagram prompt,
	// and preserves zero-mutation (isModified unchanged).
	t.Run("read_only_mode_prompt_and_zero_mutation", func(t *testing.T) {
		if testEnv.mode == "headless" {
			rwSession, rwCleanup := connectStdioSession(t)
			defer rwCleanup()
			rwCtx, rwCancel := context.WithTimeout(context.Background(), mcpCallTimeout)
			defer rwCancel()
			info := callGetProjectInfo(t, rwCtx, rwSession)
			if info.Dirty {
				_ = callSaveProject(t, rwCtx, rwSession)
			}
		}

		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		toolsRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools in --read-only failed: %v", err)
		}
		if len(toolsRes.Tools) != 13 {
			t.Fatalf("expected 13 tools in --read-only mode, got %d", len(toolsRes.Tools))
		}
		foundValidate := false
		for _, tool := range toolsRes.Tools {
			if tool.Name == "vp_validate_diagram" {
				foundValidate = true
				if tool.Annotations == nil || !tool.Annotations.ReadOnlyHint {
					t.Errorf("vp_validate_diagram must advertise ReadOnlyHint=true")
				}
			}
		}
		if !foundValidate {
			t.Fatalf("vp_validate_diagram not registered in --read-only mode")
		}

		diagrams := callListDiagrams(t, ctx, roSession)
		if len(diagrams) == 0 {
			t.Fatalf("expected sample project to have at least 1 diagram")
		}
		targetDiag := diagrams[0]

		beforeInfo := callGetProjectInfo(t, ctx, roSession)
		valRes := callValidateDiagram(t, ctx, roSession, map[string]any{
			"diagram_id": targetDiag.ID,
		})
		afterInfo := callGetProjectInfo(t, ctx, roSession)

		if valRes.DiagramID != targetDiag.ID {
			t.Errorf("diagramId = %q, want %q", valRes.DiagramID, targetDiag.ID)
		}
		if valRes.Summary.RulesEvaluated < 3 {
			t.Errorf("expected at least 3 general rules evaluated, got %d", valRes.Summary.RulesEvaluated)
		}
		if afterInfo.Dirty != beforeInfo.Dirty {
			t.Fatalf("vp_validate_diagram mutated project dirty flag: before=%v after=%v",
				beforeInfo.Dirty, afterInfo.Dirty)
		}

		// Verify vp_review_diagram prompt instructs calling vp_validate_diagram first.
		promptRes, err := roSession.GetPrompt(ctx, &mcp.GetPromptParams{
			Name:      "vp_review_diagram",
			Arguments: map[string]string{"diagram_id": targetDiag.ID},
		})
		if err != nil {
			t.Fatalf("GetPrompt(vp_review_diagram) failed: %v", err)
		}
		if len(promptRes.Messages) == 0 {
			t.Fatalf("GetPrompt(vp_review_diagram) returned 0 messages")
		}
		promptText, ok := promptRes.Messages[0].Content.(*mcp.TextContent)
		if !ok || !strings.Contains(promptText.Text, "vp_validate_diagram") {
			t.Fatalf("expected vp_review_diagram prompt to reference vp_validate_diagram, got: %v", promptRes.Messages[0].Content)
		}
	})

	// Remaining subtests construct valid and intentionally flawed diagrams to verify rule precision.
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), 3*mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)

	// 2. Valid & flawed BPMN 2.0 diagrams (gracefully skipped on Community Edition).
	t.Run("bpmn_valid_and_flawed", func(t *testing.T) {
		requireDiagramTypeSupportedE2E(t, ctx, "BusinessProcessDiagram")

		cleanRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_diagram",
			Arguments: map[string]any{
				"diagram_type": "BusinessProcessDiagram",
				"name":         "E2E_Linter_BPMN_Clean_" + suffix,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_create_diagram(BPMN) failed: %v", err)
		}
		if cleanRes.IsError {
			errText := extractToolText(t, cleanRes)
			if isEditionUnsupportedErrorE2E(errText) {
				t.Skipf("skipping BPMN 2.0 linter E2E subtest on edition without BPMN support: %s", errText)
			}
			t.Fatalf("vp_create_diagram(BPMN) failed: %s", errText)
		}
		var cleanDiag vpclient.DiagramSummary
		if err := json.Unmarshal([]byte(extractToolText(t, cleanRes)), &cleanDiag); err != nil {
			t.Fatalf("unmarshal BPMN diagram summary: %v", err)
		}

		// Clean BPMN diagram: Start -> Task -> End
		startClean := callCreateElement(t, ctx, session, map[string]any{"model_type": "StartEvent", "name": "Start"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, startClean.ID) })
		taskClean := callCreateElement(t, ctx, session, map[string]any{"model_type": "Task", "name": "Process Order"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, taskClean.ID) })
		endClean := callCreateElement(t, ctx, session, map[string]any{"model_type": "EndEvent", "name": "Completed"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, endClean.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": cleanDiag.ID, "model_element_id": startClean.ID, "x": 60, "y": 100, "width": 36, "height": 36})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": cleanDiag.ID, "model_element_id": taskClean.ID, "x": 160, "y": 88, "width": 130, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": cleanDiag.ID, "model_element_id": endClean.ID, "x": 360, "y": 100, "width": 36, "height": 36})

		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": startClean.ID, "to_id": taskClean.ID, "diagram_id": cleanDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": taskClean.ID, "to_id": endClean.ID, "diagram_id": cleanDiag.ID})

		validOut := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": cleanDiag.ID})
		if !validOut.Valid || validOut.Summary.ErrorCount != 0 || len(validOut.Violations) != 0 {
			t.Fatalf("expected clean BPMN diagram to pass with 0 violations, got: %+v", validOut)
		}

		// Flawed BPMN diagram triggering BPMN-001, BPMN-002, BPMN-004, BPMN-005, BPMN-006
		flawedDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "BusinessProcessDiagram",
			"name":         "E2E_Linter_BPMN_Flawed_" + suffix,
		})
		poolA := callCreateElement(t, ctx, session, map[string]any{"model_type": "Pool", "name": "PoolA_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, poolA.ID) })
		poolB := callCreateElement(t, ctx, session, map[string]any{"model_type": "Pool", "name": "PoolB_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, poolB.ID) })

		poolAShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": poolA.ID, "x": 40, "y": 40, "width": 700, "height": 220})
		poolBShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": poolB.ID, "x": 40, "y": 300, "width": 700, "height": 200})

		startA := callCreateElement(t, ctx, session, map[string]any{"model_type": "StartEvent", "name": "StartA", "parent_id": poolA.ID})
		taskA1 := callCreateElement(t, ctx, session, map[string]any{"model_type": "Task", "name": "TaskA1", "parent_id": poolA.ID})
		gwA := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Gateway",
			"name":       "XorSplit",
			"parent_id":  poolA.ID,
			"bpmn":       map[string]any{"gateway_type": "exclusive"},
		})
		endA := callCreateElement(t, ctx, session, map[string]any{"model_type": "EndEvent", "name": "EndA", "parent_id": poolA.ID})

		startB := callCreateElement(t, ctx, session, map[string]any{"model_type": "StartEvent", "name": "StartB", "parent_id": poolB.ID})
		taskB1 := callCreateElement(t, ctx, session, map[string]any{"model_type": "Task", "name": "TaskB1", "parent_id": poolB.ID})
		endB := callCreateElement(t, ctx, session, map[string]any{"model_type": "EndEvent", "name": "EndB", "parent_id": poolB.ID})

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": startA.ID, "parent_diagram_element_id": poolAShape.ID, "x": 90, "y": 110, "width": 36, "height": 36})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": taskA1.ID, "parent_diagram_element_id": poolAShape.ID, "x": 200, "y": 98, "width": 120, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": gwA.ID, "parent_diagram_element_id": poolAShape.ID, "x": 380, "y": 104, "width": 48, "height": 48})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": endA.ID, "parent_diagram_element_id": poolAShape.ID, "x": 520, "y": 110, "width": 36, "height": 36})

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": startB.ID, "parent_diagram_element_id": poolBShape.ID, "x": 90, "y": 370, "width": 36, "height": 36})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": taskB1.ID, "parent_diagram_element_id": poolBShape.ID, "x": 220, "y": 358, "width": 120, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID, "model_element_id": endB.ID, "parent_diagram_element_id": poolBShape.ID, "x": 520, "y": 370, "width": 36, "height": 36})

		// BPMN-001: incoming SequenceFlow to StartEvent
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": taskA1.ID, "to_id": startA.ID, "diagram_id": flawedDiag.ID})
		// BPMN-002: outgoing SequenceFlow from EndEvent
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": endA.ID, "to_id": taskA1.ID, "diagram_id": flawedDiag.ID})
		// BPMN-006: diverging XOR Gateway with 2 unconditioned outgoing flows
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": taskA1.ID, "to_id": gwA.ID, "diagram_id": flawedDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": gwA.ID, "to_id": endA.ID, "diagram_id": flawedDiag.ID})
		// BPMN-004: cross-Pool SequenceFlow (gwA in PoolA -> taskB1 in PoolB)
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": gwA.ID, "to_id": taskB1.ID, "diagram_id": flawedDiag.ID})
		// BPMN-005: same-Pool MessageFlow (create MessageFlow from PoolA to a message StartEvent
		// placed outside PoolA, then reparent that StartEvent shape inside PoolA)
		msgStartIntra := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "StartEvent",
			"name":       "IntraMsgStart",
			"bpmn":       map[string]any{"event_trigger": "message"},
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, msgStartIntra.ID) })
		msgStartIntraShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       flawedDiag.ID,
			"model_element_id": msgStartIntra.ID,
			"x":                620,
			"y":                10,
			"width":            36,
			"height":           36,
		})
		intraMf := callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "MessageFlow",
			"from_id":           poolA.ID,
			"to_id":             msgStartIntra.ID,
			"diagram_id":        flawedDiag.ID,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, intraMf.ID) })
		_ = callUpdateDiagramElement(t, ctx, session, map[string]any{
			"diagram_id":                flawedDiag.ID,
			"diagram_element_id":        msgStartIntraShape.ID,
			"parent_diagram_element_id": poolAShape.ID,
		})

		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": startB.ID, "to_id": taskB1.ID, "diagram_id": flawedDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "SequenceFlow", "from_id": taskB1.ID, "to_id": endB.ID, "diagram_id": flawedDiag.ID})

		flawedOut := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": flawedDiag.ID})
		if flawedOut.Valid {
			t.Fatalf("expected flawed BPMN diagram valid=false, got true")
		}
		assertViolationPresent(t, flawedOut, "BPMN-001", "error")
		assertViolationPresent(t, flawedOut, "BPMN-002", "error")
		assertViolationPresent(t, flawedOut, "BPMN-004", "error")
		assertViolationPresent(t, flawedOut, "BPMN-005", "error")
		assertViolationPresent(t, flawedOut, "BPMN-006", "warning")
	})

	// 3. Activity Diagram: valid vs flawed (UML-ACT-001, UML-ACT-002).
	t.Run("uml_activity_valid_and_flawed", func(t *testing.T) {
		validDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ActivityDiagram",
			"name":         "E2E_Linter_Act_Valid_" + suffix,
		})
		initOk := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, initOk.ID) })
		actOk := callCreateElement(t, ctx, session, map[string]any{"model_type": "Action", "name": "VerifyCart"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, actOk.ID) })
		decOk := callCreateElement(t, ctx, session, map[string]any{"model_type": "DecisionNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, decOk.ID) })
		finOk1 := callCreateElement(t, ctx, session, map[string]any{"model_type": "ActivityFinalNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, finOk1.ID) })
		finOk2 := callCreateElement(t, ctx, session, map[string]any{"model_type": "FlowFinalNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, finOk2.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID, "model_element_id": initOk.ID, "x": 40, "y": 80, "width": 24, "height": 24})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID, "model_element_id": actOk.ID, "x": 120, "y": 68, "width": 120, "height": 48})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID, "model_element_id": decOk.ID, "x": 300, "y": 72, "width": 40, "height": 40})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID, "model_element_id": finOk1.ID, "x": 420, "y": 40, "width": 24, "height": 24})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID, "model_element_id": finOk2.ID, "x": 420, "y": 120, "width": 24, "height": 24})

		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": initOk.ID, "to_id": actOk.ID, "diagram_id": validDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": actOk.ID, "to_id": decOk.ID, "diagram_id": validDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": decOk.ID, "to_id": finOk1.ID, "guard": "nonEmpty", "diagram_id": validDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": decOk.ID, "to_id": finOk2.ID, "guard": "else", "diagram_id": validDiag.ID})

		resOk := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": validDiag.ID})
		if !resOk.Valid || len(resOk.Violations) != 0 {
			t.Fatalf("expected valid ActivityDiagram to have 0 violations, got %+v", resOk)
		}

		badDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ActivityDiagram",
			"name":         "E2E_Linter_Act_Bad_" + suffix,
		})
		initBad := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, initBad.ID) })
		decBad := callCreateElement(t, ctx, session, map[string]any{"model_type": "DecisionNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, decBad.ID) })
		forkBad := callCreateElement(t, ctx, session, map[string]any{"model_type": "ForkNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, forkBad.ID) })
		isoAct := callCreateElement(t, ctx, session, map[string]any{"model_type": "Action", "name": "IsolatedStep"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, isoAct.ID) })
		finBad1 := callCreateElement(t, ctx, session, map[string]any{"model_type": "ActivityFinalNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, finBad1.ID) })
		finBad2 := callCreateElement(t, ctx, session, map[string]any{"model_type": "FlowFinalNode"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, finBad2.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": initBad.ID, "x": 40, "y": 80, "width": 24, "height": 24})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": decBad.ID, "x": 140, "y": 72, "width": 40, "height": 40})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": forkBad.ID, "x": 240, "y": 40, "width": 60, "height": 12})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": isoAct.ID, "x": 240, "y": 180, "width": 120, "height": 50})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": finBad1.ID, "x": 380, "y": 40, "width": 24, "height": 24})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID, "model_element_id": finBad2.ID, "x": 380, "y": 120, "width": 24, "height": 24})

		// Probe UML-ACT-001: VP 18.1 DiagramManager.createConnector blocks incoming ControlFlow to InitialNode
		// with 409 Conflict, while FlowFinalNode/ActivityFinalNode outgoing may either be blocked (409) or placed.
		act001Placed := false
		for _, candidate := range []map[string]string{
			{"from": decBad.ID, "to": initBad.ID},
			{"from": finBad2.ID, "to": decBad.ID},
		} {
			probeRes, probeErr := session.CallTool(ctx, &mcp.CallToolParams{
				Name: "vp_create_relationship",
				Arguments: map[string]any{
					"relationship_type": "ControlFlow",
					"from_id":           candidate["from"],
					"to_id":             candidate["to"],
					"diagram_id":        badDiag.ID,
				},
			})
			if probeErr != nil {
				t.Fatalf("transport error probing UML-ACT-001 ControlFlow: %v", probeErr)
			}
			if !probeRes.IsError {
				act001Placed = true
				break
			}
		}

		// Connect initBad -> decBad, and diverging unguarded flows from decBad -> forkBad / finBad2 (UML-ACT-002),
		// plus single outgoing flow from forkBad -> finBad1 (UML-ACT-003), leaving isoAct isolated (UML-ACT-004).
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": initBad.ID, "to_id": decBad.ID, "diagram_id": badDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": decBad.ID, "to_id": forkBad.ID, "diagram_id": badDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": decBad.ID, "to_id": finBad2.ID, "diagram_id": badDiag.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "ControlFlow", "from_id": forkBad.ID, "to_id": finBad1.ID, "diagram_id": badDiag.ID})

		resBad := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": badDiag.ID})
		if act001Placed {
			if resBad.Valid {
				t.Fatalf("expected ActivityDiagram with UML-ACT-001 to have valid=false")
			}
			assertViolationPresent(t, resBad, "UML-ACT-001", "error")
		}
		assertViolationPresent(t, resBad, "UML-ACT-002", "warning")
		assertViolationPresent(t, resBad, "UML-ACT-003", "warning")
		assertViolationPresent(t, resBad, "UML-ACT-004", "warning")
	})

	// 4. State Machine Diagram: valid vs flawed (UML-SM-001, UML-SM-003).
	t.Run("uml_state_machine_valid_and_flawed", func(t *testing.T) {
		validSM := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "StateMachineDiagram",
			"name":         "E2E_Linter_SM_Valid_" + suffix,
		})
		smInit := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialPseudoState"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, smInit.ID) })
		smIdle := callCreateElement(t, ctx, session, map[string]any{"model_type": "State", "name": "Idle"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, smIdle.ID) })
		smFinal := callCreateElement(t, ctx, session, map[string]any{"model_type": "FinalState"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, smFinal.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validSM.ID, "model_element_id": smInit.ID, "x": 40, "y": 80, "width": 20, "height": 20})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validSM.ID, "model_element_id": smIdle.ID, "x": 140, "y": 60, "width": 120, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validSM.ID, "model_element_id": smFinal.ID, "x": 340, "y": 80, "width": 24, "height": 24})

		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Transition", "from_id": smInit.ID, "to_id": smIdle.ID, "diagram_id": validSM.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Transition", "from_id": smIdle.ID, "to_id": smFinal.ID, "diagram_id": validSM.ID})

		smOkRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": validSM.ID})
		if !smOkRes.Valid || len(smOkRes.Violations) != 0 {
			t.Fatalf("expected valid StateMachineDiagram to have 0 violations, got %+v", smOkRes)
		}

		badSM := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "StateMachineDiagram",
			"name":         "E2E_Linter_SM_Bad_" + suffix,
		})
		badInit := callCreateElement(t, ctx, session, map[string]any{"model_type": "InitialPseudoState"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, badInit.ID) })
		reachSt := callCreateElement(t, ctx, session, map[string]any{"model_type": "State", "name": "Active"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, reachSt.ID) })
		reachSt2 := callCreateElement(t, ctx, session, map[string]any{"model_type": "State", "name": "Standby"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, reachSt2.ID) })
		unreachSt := callCreateElement(t, ctx, session, map[string]any{"model_type": "State", "name": "DeadState"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, unreachSt.ID) })
		badFin := callCreateElement(t, ctx, session, map[string]any{"model_type": "FinalState"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, badFin.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID, "model_element_id": badInit.ID, "x": 40, "y": 80, "width": 20, "height": 20})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID, "model_element_id": reachSt.ID, "x": 140, "y": 40, "width": 120, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID, "model_element_id": reachSt2.ID, "x": 140, "y": 130, "width": 120, "height": 60})
		unreachShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID, "model_element_id": unreachSt.ID, "x": 140, "y": 230, "width": 120, "height": 60})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID, "model_element_id": badFin.ID, "x": 340, "y": 80, "width": 24, "height": 24})

		// UML-SM-001: InitialPseudoState with 2 outgoing transitions (!= 1)
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Transition", "from_id": badInit.ID, "to_id": reachSt.ID, "diagram_id": badSM.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Transition", "from_id": badInit.ID, "to_id": reachSt2.ID, "diagram_id": badSM.ID})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Transition", "from_id": reachSt.ID, "to_id": badFin.ID, "diagram_id": badSM.ID})

		smBadRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": badSM.ID})
		if smBadRes.Valid {
			t.Fatalf("expected flawed StateMachineDiagram valid=false, got true")
		}
		assertViolationPresent(t, smBadRes, "UML-SM-001", "error")
		vSm3 := assertViolationPresent(t, smBadRes, "UML-SM-003", "warning")
		if vSm3.DiagramElementID != unreachShape.ID {
			t.Errorf("UML-SM-003 diagramElementId = %q, want %q", vSm3.DiagramElementID, unreachShape.ID)
		}
	})

	// 5. Class Diagram: valid Class<<Interface>> Realization vs flawed inheritance cycle (UML-CLS-001)
	// and Realization to concrete Class (UML-CLS-002), plus min_severity filtering check.
	t.Run("uml_class_valid_flawed_and_min_severity", func(t *testing.T) {
		validClsDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ClassDiagram",
			"name":         "E2E_Linter_Class_Valid_" + suffix,
		})
		iface := callCreateElement(t, ctx, session, map[string]any{
			"model_type":  "Class",
			"name":        "PaymentPort_" + suffix,
			"stereotypes": []string{"Interface"},
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, iface.ID) })
		impl := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "StripeAdapter_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, impl.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validClsDiag.ID, "model_element_id": iface.ID, "x": 60, "y": 40, "width": 160, "height": 80})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": validClsDiag.ID, "model_element_id": impl.ID, "x": 60, "y": 180, "width": 160, "height": 80})
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Realization", "from_id": impl.ID, "to_id": iface.ID, "diagram_id": validClsDiag.ID})

		clsOkRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": validClsDiag.ID})
		if !clsOkRes.Valid || len(clsOkRes.Violations) != 0 {
			t.Fatalf("expected Class<<Interface>> Realization to pass cleanly, got %+v", clsOkRes)
		}

		flawedClsDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "ClassDiagram",
			"name":         "E2E_Linter_Class_Flawed_" + suffix,
		})
		clsA := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "CycleA_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsA.ID) })
		clsB := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "CycleB_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsB.ID) })
		clsConcrete := callCreateElement(t, ctx, session, map[string]any{"model_type": "Class", "name": "ConcreteTarget_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, clsConcrete.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedClsDiag.ID, "model_element_id": clsA.ID, "x": 40, "y": 60, "width": 140, "height": 70})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedClsDiag.ID, "model_element_id": clsB.ID, "x": 240, "y": 60, "width": 140, "height": 70})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": flawedClsDiag.ID, "model_element_id": clsConcrete.ID, "x": 440, "y": 60, "width": 160, "height": 70})

		// UML-CLS-001: Generalization cycle CycleA <-> CycleB (delete one edge first in LIFO cleanup
		// to avoid VP 18.1's internal StackOverflowError when deleting classes in an active cycle).
		genAB := callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Generalization", "from_id": clsA.ID, "to_id": clsB.ID, "diagram_id": flawedClsDiag.ID})
		genBA := callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Generalization", "from_id": clsB.ID, "to_id": clsA.ID, "diagram_id": flawedClsDiag.ID})
		t.Cleanup(func() {
			bestEffortDeleteElement(t, session, genBA.ID)
			bestEffortDeleteElement(t, session, genAB.ID)
		})
		// UML-CLS-002: Realization targeting concrete Class
		callCreateRelationship(t, ctx, session, map[string]any{"relationship_type": "Realization", "from_id": clsA.ID, "to_id": clsConcrete.ID, "diagram_id": flawedClsDiag.ID})

		fullRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": flawedClsDiag.ID})
		if fullRes.Valid {
			t.Fatalf("expected flawed ClassDiagram valid=false")
		}
		assertViolationPresent(t, fullRes, "UML-CLS-001", "error")
		assertViolationPresent(t, fullRes, "UML-CLS-002", "warning")

		// Severity filtering invariant: min_severity="error" filters warnings out of violations
		// while preserving true summary counts and valid=false.
		errOnlyRes := callValidateDiagram(t, ctx, session, map[string]any{
			"diagram_id":   flawedClsDiag.ID,
			"min_severity": "error",
		})
		if errOnlyRes.Valid {
			t.Fatalf("expected min_severity=error to preserve valid=false")
		}
		if errOnlyRes.Summary.ErrorCount != fullRes.Summary.ErrorCount ||
			errOnlyRes.Summary.WarningCount != fullRes.Summary.WarningCount ||
			errOnlyRes.Summary.TotalCount != fullRes.Summary.TotalCount ||
			errOnlyRes.Summary.FilteredCount != len(errOnlyRes.Violations) {
			t.Fatalf("min_severity=error altered summary counts: got %+v, want %+v", errOnlyRes.Summary, fullRes.Summary)
		}
		for _, v := range errOnlyRes.Violations {
			if v.Severity != "error" {
				t.Fatalf("expected only error violations with min_severity=error, got %+v", v)
			}
		}
		if hasRuleViolation(errOnlyRes, "UML-CLS-002") {
			t.Fatalf("expected warning rule UML-CLS-002 to be filtered out when min_severity=error")
		}
	})

	// 6. Deployment Diagram: deployed Node -> Artifact passes while undeployed Artifact warns (UML-DEP-001).
	t.Run("uml_deployment_deployed_vs_undeployed_artifact", func(t *testing.T) {
		depDiag := callCreateDiagram(t, ctx, session, map[string]any{
			"diagram_type": "DeploymentDiagram",
			"name":         "E2E_Linter_Dep_" + suffix,
		})
		srvNode := callCreateElement(t, ctx, session, map[string]any{"model_type": "Node", "name": "AppHost_" + suffix})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, srvNode.ID) })
		deployedArt := callCreateElement(t, ctx, session, map[string]any{"model_type": "Artifact", "name": "deployed_" + suffix + ".jar"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, deployedArt.ID) })
		orphanArt := callCreateElement(t, ctx, session, map[string]any{"model_type": "Artifact", "name": "undeployed_" + suffix + ".jar"})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, orphanArt.ID) })

		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": depDiag.ID, "model_element_id": srvNode.ID, "x": 40, "y": 60, "width": 180, "height": 110})
		deployedArtShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": depDiag.ID, "model_element_id": deployedArt.ID, "x": 300, "y": 60, "width": 160, "height": 70})
		orphanArtShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": depDiag.ID, "model_element_id": orphanArt.ID, "x": 300, "y": 180, "width": 160, "height": 70})

		// VP 18.1 verified direction: from = Node, to = Artifact
		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Deployment",
			"from_id":           srvNode.ID,
			"to_id":             deployedArt.ID,
			"diagram_id":        depDiag.ID,
		})

		depRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": depDiag.ID})
		if !depRes.Valid {
			t.Fatalf("expected DeploymentDiagram with warnings only to have valid=true, got %+v", depRes)
		}
		vDep := assertViolationPresent(t, depRes, "UML-DEP-001", "warning")
		if vDep.DiagramElementID != orphanArtShape.ID {
			t.Errorf("expected UML-DEP-001 on undeployed artifact %q, got %q", orphanArtShape.ID, vDep.DiagramElementID)
		}
		for _, v := range depRes.Violations {
			if v.RuleID == "UML-DEP-001" && v.DiagramElementID == deployedArtShape.ID {
				t.Fatalf("deployed Artifact %q must NOT trigger UML-DEP-001: %+v", deployedArtShape.ID, v)
			}
		}

		// Filtered min_severity="error" on a warnings-only diagram must report FilteredCount == 0.
		depErrOnly := callValidateDiagram(t, ctx, session, map[string]any{
			"diagram_id":   depDiag.ID,
			"min_severity": "error",
		})
		if !depErrOnly.Valid || depErrOnly.Summary.FilteredCount != 0 || len(depErrOnly.Violations) != 0 {
			t.Fatalf("expected min_severity=error on warnings-only diagram to return valid=true and FilteredCount=0, got %+v", depErrOnly)
		}
		if depErrOnly.Summary.WarningCount != depRes.Summary.WarningCount || depErrOnly.Summary.TotalCount != depRes.Summary.TotalCount {
			t.Fatalf("min_severity=error altered DeploymentDiagram summary counts: got %+v, want %+v", depErrOnly.Summary, depRes.Summary)
		}
	})

	// 7. Requirement Diagram: complete traced Requirement passes while incomplete Requirement triggers UML-REQ-001.
	t.Run("uml_requirement_complete_vs_incomplete", func(t *testing.T) {
		requireDiagramTypeSupportedE2E(t, ctx, "RequirementDiagram")

		reqCreateRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_diagram",
			Arguments: map[string]any{
				"diagram_type": "RequirementDiagram",
				"name":         "E2E_Linter_Req_" + suffix,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_create_diagram(RequirementDiagram) failed: %v", err)
		}
		if reqCreateRes.IsError {
			errText := extractToolText(t, reqCreateRes)
			if isEditionUnsupportedErrorE2E(errText) {
				t.Skipf("skipping RequirementDiagram linter E2E subtest on edition without RequirementDiagram support: %s", errText)
			}
			t.Fatalf("vp_create_diagram(RequirementDiagram) failed: %s", errText)
		}
		var reqDiag vpclient.DiagramSummary
		if err := json.Unmarshal([]byte(extractToolText(t, reqCreateRes)), &reqDiag); err != nil {
			t.Fatalf("unmarshal RequirementDiagram summary: %v", err)
		}
		completeReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "CompleteSecurityReq_" + suffix,
			"requirement": map[string]any{
				"requirement_id": "REQ-LINT-001",
				"text":           "All API traffic shall use TLS 1.3.",
			},
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, completeReq.ID) })
		incompleteReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "IncompleteReq_" + suffix,
			"requirement": map[string]any{
				"requirement_id": "",
				"text":           "",
			},
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, incompleteReq.ID) })
		verifyTC := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "TestCase",
			"name":       "VerifyTls_" + suffix,
		})
		t.Cleanup(func() { bestEffortDeleteElement(t, session, verifyTC.ID) })

		completeShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": reqDiag.ID, "model_element_id": completeReq.ID, "x": 40, "y": 60, "width": 200, "height": 90})
		incompleteShape := callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": reqDiag.ID, "model_element_id": incompleteReq.ID, "x": 40, "y": 200, "width": 200, "height": 90})
		callAddNodeToDiagram(t, ctx, session, map[string]any{"diagram_id": reqDiag.ID, "model_element_id": verifyTC.ID, "x": 320, "y": 60, "width": 160, "height": 70})

		callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Verify",
			"from_id":           verifyTC.ID,
			"to_id":             completeReq.ID,
			"diagram_id":        reqDiag.ID,
		})

		reqRes := callValidateDiagram(t, ctx, session, map[string]any{"diagram_id": reqDiag.ID})
		if !reqRes.Valid {
			t.Fatalf("expected RequirementDiagram with warning/info only to have valid=true, got %+v", reqRes)
		}
		vReq := assertViolationPresent(t, reqRes, "UML-REQ-001", "warning")
		if vReq.DiagramElementID != incompleteShape.ID {
			t.Errorf("expected UML-REQ-001 on incomplete requirement %q, got %q", incompleteShape.ID, vReq.DiagramElementID)
		}
		for _, v := range reqRes.Violations {
			if v.DiagramElementID == completeShape.ID {
				t.Fatalf("complete verified Requirement %q should have 0 violations, got %+v", completeShape.ID, v)
			}
		}
	})
}
