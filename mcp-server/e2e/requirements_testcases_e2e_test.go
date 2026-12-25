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

func TestRequirementsAndTestCasesE2E(t *testing.T) {
	requireBridgeOnline(t)
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	var reqDiagID string
	var parentReqID string
	var childReqID string
	var derivedReqID string
	var compID string
	var clsID string
	var placedTCID string
	var attachedOffDiagTCID string

	// Try creating RequirementDiagram first; gracefully skip only if VP edition throws UnsupportedOperationException.
	diagRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_diagram",
		Arguments: map[string]any{
			"diagram_type":  "RequirementDiagram",
			"name":          "E2E Security Requirements",
			"documentation": "Headless E2E Requirement Diagram",
		},
	})
	if err != nil {
		t.Fatalf("vp_create_diagram(RequirementDiagram) transport error: %v", err)
	}
	if diagRes.IsError {
		errText := extractToolText(t, diagRes)
		if strings.Contains(errText, "UnsupportedOperationException") || strings.Contains(errText, "is not supported") {
			t.Skipf("RequirementDiagram is not supported by this Visual Paradigm edition: %s", errText)
		}
		t.Fatalf("vp_create_diagram(RequirementDiagram) failed: %s", errText)
	}
	var createdDiag vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, diagRes)), &createdDiag); err != nil {
		t.Fatalf("unmarshal RequirementDiagram summary: %v", err)
	}
	if createdDiag.Type != "RequirementDiagram" {
		t.Fatalf("expected RequirementDiagram type, got %q", createdDiag.Type)
	}
	reqDiagID = createdDiag.ID

	// 1. Requirements & 6 Relationships round-trip (including runtime endpoint direction verification).
	t.Run("requirements_and_relationships_round_trip", func(t *testing.T) {
		parentReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "AuthenticationSecurity",
			"requirement": map[string]any{
				"requirement_id": "REQ-SEC-001",
				"text":           "All users must authenticate using multi-factor authentication.",
				"source":         "SecurityPolicy",
				"kind":           "Security",
				"verify_method":  "Test",
				"risk":           "High",
			},
		})
		if parentReq.Requirement == nil ||
			parentReq.Requirement.RequirementID != "REQ-SEC-001" ||
			parentReq.Requirement.Text != "All users must authenticate using multi-factor authentication." ||
			parentReq.Requirement.Source != "SecurityPolicy" ||
			parentReq.Requirement.Kind != "Security" ||
			parentReq.Requirement.VerifyMethod != "Test" ||
			parentReq.Requirement.Risk != "High" {
			t.Fatalf("unexpected parent Requirement details: %+v", parentReq.Requirement)
		}
		parentReqID = parentReq.ID

		// Nested child Requirement via parent_id (IRequirement.addRequirement).
		childReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "TotpTokenValidation",
			"parent_id":  parentReq.ID,
			"requirement": map[string]any{
				"requirement_id": "REQ-SEC-001.1",
				"text":           "TOTP codes must expire after 30 seconds.",
				"kind":           "Functional",
				"verify_method":  "Test",
				"risk":           "Medium",
			},
		})
		if childReq.ParentID != parentReq.ID {
			t.Errorf("expected child Requirement parentId=%q, got %q", parentReq.ID, childReq.ParentID)
		}
		if childReq.Requirement == nil || childReq.Requirement.ParentRequirementID != parentReq.ID {
			t.Errorf("expected child Requirement parentRequirementId=%q, got %+v", parentReq.ID, childReq.Requirement)
		}
		childReqID = childReq.ID

		derivedReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "SessionTimeoutReq",
			"requirement": map[string]any{
				"requirement_id": "REQ-SEC-002",
				"text":           "Idle sessions must expire after 15 minutes.",
				"kind":           "Security",
				"verify_method":  "Demonstration",
				"risk":           "Medium",
			},
		})
		derivedReqID = derivedReq.ID

		copiedReq := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Requirement",
			"name":       "SessionTimeoutCopy",
			"requirement": map[string]any{
				"requirement_id": "REQ-SEC-002-COPY",
				"text":           "Copy of session timeout requirement.",
			},
		})

		authComp := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Component",
			"name":       "AuthGatewayComponent",
		})
		compID = authComp.ID

		auditCls := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "AuthAuditLog",
		})
		clsID = auditCls.ID

		loginUC := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "UseCase",
			"name":       "AuthenticateUser",
		})

		// Reject nesting a Requirement inside a UseCase (VP 18.1 addRequirement is non-owning; must use RQRefine).
		ucParentRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "Requirement",
				"name":       "RejectedUseCaseChildReq",
				"parent_id":  loginUC.ID,
			},
		})
		if err != nil {
			t.Fatalf("vp_create_element(Requirement under UseCase) transport error: %v", err)
		}
		if !ucParentRes.IsError || !strings.Contains(extractToolText(t, ucParentRes), "RQRefine") {
			t.Fatalf("expected UseCase parent_id on Requirement to be rejected with RQRefine guidance, got isError=%v text=%s",
				ucParentRes.IsError, extractToolText(t, ucParentRes))
		}

		// Place shapes on RequirementDiagram.
		parentShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": parentReq.ID,
			"x":                40,
			"y":                40,
			"width":            240,
			"height":           140,
		})
		childShape := callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":                reqDiagID,
			"model_element_id":          childReq.ID,
			"x":                         60,
			"y":                         100,
			"width":                     180,
			"height":                    60,
			"parent_diagram_element_id": parentShape.ID,
		})
		_ = childShape
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": derivedReq.ID,
			"x":                340,
			"y":                40,
			"width":            220,
			"height":           90,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": copiedReq.ID,
			"x":                620,
			"y":                40,
			"width":            200,
			"height":           80,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": authComp.ID,
			"x":                340,
			"y":                200,
			"width":            180,
			"height":           80,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": auditCls.ID,
			"x":                40,
			"y":                220,
			"width":            160,
			"height":           70,
		})
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": loginUC.ID,
			"x":                620,
			"y":                200,
			"width":            160,
			"height":           70,
		})

		// Create placed TestCase now so we can wire Verify on the same RequirementDiagram.
		placedTC := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "TestCase",
			"name":       "VerifySessionTimeoutTC",
			"test_case": map[string]any{
				"steps": []map[string]any{
					{
						"name":             "Step 1",
						"procedure":        "Sign in with valid credentials",
						"expected_results": "Active session created",
						"steps": []map[string]any{
							{
								"name":             "Sub 1.1",
								"procedure":        "Confirm session cookie is HttpOnly",
								"expected_results": "Cookie has HttpOnly and Secure flags",
							},
						},
					},
					{
						"name":             "Step 2",
						"procedure":        "Wait 16 minutes without activity",
						"expected_results": "Next request returns 401 Unauthorized",
					},
				},
			},
		})
		placedTCID = placedTC.ID
		callAddNodeToDiagram(t, ctx, session, map[string]any{
			"diagram_id":       reqDiagID,
			"model_element_id": placedTC.ID,
			"x":                340,
			"y":                340,
			"width":            200,
			"height":           80,
		})

		// Wire all 6 requirement relationships using verified VP 18.1 endpoint directions.
		mustCreateReqRel := func(relType, fromID, toID, label string) *vpclient.CreatedRelationship {
			res, err := session.CallTool(ctx, &mcp.CallToolParams{
				Name: "vp_create_relationship",
				Arguments: map[string]any{
					"relationship_type": relType,
					"from_id":           fromID,
					"to_id":             toID,
					"name":              label,
					"diagram_id":        reqDiagID,
				},
			})
			if err != nil {
				t.Fatalf("vp_create_relationship(%s) transport error: %v", relType, err)
			}
			if res.IsError {
				t.Fatalf("vp_create_relationship(%s: %s -> %s) failed: %s", relType, fromID, toID, extractToolText(t, res))
			}
			var rel vpclient.CreatedRelationship
			if err := json.Unmarshal([]byte(extractToolText(t, res)), &rel); err != nil {
				t.Fatalf("unmarshal %s: %v", relType, err)
			}
			return &rel
		}

		// Negative 409 check: reversed RQTrace (Requirement -> Class) must fail with 409 Conflict in VP 18.1.
		revTraceRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "RQTrace",
				"from_id":           parentReq.ID,
				"to_id":             auditCls.ID,
				"diagram_id":        reqDiagID,
			},
		})
		if err != nil {
			t.Fatalf("vp_create_relationship(reversed RQTrace) transport error: %v", err)
		}
		if !revTraceRes.IsError || !strings.Contains(extractToolText(t, revTraceRes), "409") {
			t.Fatalf("expected reversed RQTrace (Requirement -> Class) to fail with 409 Conflict, got isError=%v text=%s",
				revTraceRes.IsError, extractToolText(t, revTraceRes))
		}

		// RequirementDerive: Requirement -> Requirement
		relDerive := mustCreateReqRel("RequirementDerive", parentReq.ID, derivedReq.ID, "derives")
		// RQRefine: UseCase -> Requirement
		relRefine := mustCreateReqRel("RQRefine", loginUC.ID, derivedReq.ID, "refines")
		// RQTrace: Class -> Requirement
		relTrace := mustCreateReqRel("RQTrace", auditCls.ID, parentReq.ID, "traces")
		// Satisfy: Component -> Requirement
		relSatisfy := mustCreateReqRel("Satisfy", authComp.ID, derivedReq.ID, "satisfies")
		// Verify: TestCase -> Requirement
		relVerify := mustCreateReqRel("Verify", placedTC.ID, derivedReq.ID, "verifies")
		// SysMLCopy: Requirement -> Requirement
		relCopy := mustCreateReqRel("SysMLCopy", copiedReq.ID, derivedReq.ID, "copies")

		for _, r := range []*vpclient.CreatedRelationship{relDerive, relRefine, relTrace, relSatisfy, relVerify, relCopy} {
			if r.ID == "" {
				t.Errorf("expected non-empty relationship ID for %+v", r)
			}
		}

		// Update & clear fields on copiedReq.
		updatedCopy := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": copiedReq.ID,
			"requirement": map[string]any{
				"requirement_id": "REQ-SEC-002-C2",
				"text":           "",
				"source":         "UpdatedSource",
				"risk":           "Low",
			},
		})
		if updatedCopy.Requirement == nil ||
			updatedCopy.Requirement.RequirementID != "REQ-SEC-002-C2" ||
			updatedCopy.Requirement.Text != "" ||
			updatedCopy.Requirement.Source != "UpdatedSource" ||
			updatedCopy.Requirement.Risk != "Low" {
			t.Errorf("unexpected updated Requirement fields: %+v", updatedCopy.Requirement)
		}

		// Layout & export image on RequirementDiagram.
		layoutRes := callLayoutDiagram(t, ctx, session, map[string]any{
			"diagram_id": reqDiagID,
		})
		if layoutRes.DiagramID != reqDiagID {
			t.Errorf("unexpected layout result: %+v", layoutRes)
		}
		assertExportDiagramPngSucceeds(t, ctx, session, reqDiagID)

		// Verify vp_get_diagram read projection on RequirementDiagram.
		graph := callGetDiagram(t, ctx, session, reqDiagID)
		foundParentNode := false
		foundChildNode := false
		foundTCNode := false
		for _, n := range graph.Nodes {
			if n.ModelElementID == parentReq.ID && n.Requirement != nil &&
				n.Requirement.RequirementID == "REQ-SEC-001" && n.Requirement.Risk == "High" {
				foundParentNode = true
			}
			if n.ModelElementID == childReq.ID && n.Requirement != nil &&
				n.Requirement.ParentID == parentReq.ID && n.Requirement.RequirementID == "REQ-SEC-001.1" {
				foundChildNode = true
			}
			if n.ModelElementID == placedTC.ID && n.TestCase != nil &&
				n.TestCase.StepCount != nil && *n.TestCase.StepCount == 3 {
				foundTCNode = true
			}
		}
		if !foundParentNode || !foundChildNode || !foundTCNode {
			t.Errorf("missing expected RequirementDiagram node summaries: parent=%v child=%v tc=%v",
				foundParentNode, foundChildNode, foundTCNode)
		}
		edgeTypes := map[string]bool{}
		for _, e := range graph.Edges {
			edgeTypes[e.ModelType] = true
		}
		t.Logf("RequirementDiagram edge modelTypes observed: %+v", edgeTypes)
	})

	// 2. TestCase & Steps round-trip + Orphan Audit verification.
	t.Run("testcase_steps_and_orphan_audit", func(t *testing.T) {
		// Verify full nested step tree via vp_get_element.
		placedElem := callGetElementFull(t, ctx, session, placedTCID)
		if placedElem.TestCase == nil ||
			len(placedElem.TestCase.Steps) != 2 ||
			len(placedElem.TestCase.Steps[0].Steps) != 1 ||
			placedElem.TestCase.Steps[0].Steps[0].ExpectedResults != "Cookie has HttpOnly and Secure flags" {
			t.Fatalf("unexpected placed TestCase details: %+v", placedElem.TestCase)
		}

		// Off-diagram TestCase linked via Verify (TestCase -> Requirement) must NOT trigger orphan false positive.
		attachedOffDiag := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "TestCase",
			"name":       "OffDiagramVerifyLinkedTC",
			"test_case": map[string]any{
				"steps": []map[string]any{
					{
						"name":             "Initial Step",
						"procedure":        "Open login page",
						"expected_results": "Form visible",
						"steps": []map[string]any{
							{
								"name":             "Sub Check",
								"procedure":        "Inspect TLS cert",
								"expected_results": "Valid cert",
							},
						},
					},
				},
			},
		})
		attachedOffDiagTCID = attachedOffDiag.ID
		_ = callCreateRelationship(t, ctx, session, map[string]any{
			"relationship_type": "Verify",
			"from_id":           attachedOffDiag.ID,
			"to_id":             parentReqID,
		})

		// Update omitting steps -> preserves existing steps.
		preserved := callUpdateElement(t, ctx, session, map[string]any{
			"element_id":    attachedOffDiag.ID,
			"documentation": "Preserves existing steps on metadata update",
		})
		if preserved.TestCase == nil || len(preserved.TestCase.Steps) != 1 || len(preserved.TestCase.Steps[0].Steps) != 1 {
			t.Fatalf("omitting steps on update should preserve existing steps, got %+v", preserved.TestCase)
		}

		// Replace steps atomically -> old 2 steps deleted, 1 new step exists, zero leaked TestCaseStep entries in repository search.
		replaced := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": attachedOffDiag.ID,
			"test_case": map[string]any{
				"steps": []map[string]any{
					{
						"name":             "Replaced Step",
						"procedure":        "POST /auth/login",
						"expected_results": "200 OK",
					},
				},
			},
		})
		if replaced.TestCase == nil || len(replaced.TestCase.Steps) != 1 || replaced.TestCase.Steps[0].Name != "Replaced Step" {
			t.Fatalf("unexpected replaced TestCase steps: %+v", replaced.TestCase)
		}
		if leaked := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCaseStep"}).Total; leaked != 0 {
			t.Errorf("expected zero leaked TestCaseStep elements in repository after replacing steps, got %d", leaked)
		}

		// Clear steps with [] -> remaining step deleted, testCase omitted when empty, zero leaked TestCaseStep entries.
		cleared := callUpdateElement(t, ctx, session, map[string]any{
			"element_id": attachedOffDiag.ID,
			"test_case": map[string]any{
				"steps": []map[string]any{},
			},
		})
		if cleared.TestCase != nil && len(cleared.TestCase.Steps) != 0 {
			t.Fatalf("expected steps cleared, got %+v", cleared.TestCase)
		}
		if leaked := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCaseStep"}).Total; leaked != 0 {
			t.Errorf("expected zero leaked TestCaseStep elements in repository after clearing steps, got %d", leaked)
		}

		// Create an unattached off-diagram TestCase -> MUST be flagged by vp_find_orphan_elements.
		unattachedTC := callCreateElement(t, ctx, session, map[string]any{
			"model_type": "TestCase",
			"name":       "UnattachedOrphanTC",
		})
		orphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		foundAttachedAsOrphan := false
		foundUnattachedAsOrphan := false
		for _, o := range orphans.Orphans {
			if o.ID == attachedOffDiag.ID {
				foundAttachedAsOrphan = true
			}
			if o.ID == unattachedTC.ID {
				foundUnattachedAsOrphan = true
			}
			if o.ModelType == "TestCaseStep" ||
				o.ModelType == "RequirementDerive" ||
				o.ModelType == "RQRefine" ||
				o.ModelType == "Satisfy" ||
				o.ModelType == "Verify" ||
				o.ModelType == "SysMLCopy" {
				t.Errorf("excluded modelType %q appeared in orphan audit: %+v", o.ModelType, o)
			}
		}
		if foundAttachedAsOrphan {
			t.Errorf("attached off-diagram TestCase %s must NOT be reported as an orphan", attachedOffDiag.ID)
		}
		if !foundUnattachedAsOrphan {
			t.Errorf("unattached off-diagram TestCase %s MUST be reported as an orphan", unattachedTC.ID)
		}

		// Clean up the unattached test case.
		callDeleteElement(t, ctx, session, unattachedTC.ID)
	})

	// 3. End-to-end Traceability (kind="requirement", link_kinds=["trace"] isolation, deleteTraceabilityLink safety).
	t.Run("end_to_end_requirement_traceability", func(t *testing.T) {
		// Default traversal from parentReq with depth 2, direction=both reaches derivedReq, authComp, auditCls, placedTC.
		fullGraph := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": parentReqID,
			"direction":  "both",
			"max_depth":  2,
		})
		nodeIDs := map[string]bool{}
		for _, n := range fullGraph.Nodes {
			nodeIDs[n.ID] = true
		}
		for _, expectedID := range []string{parentReqID, derivedReqID, compID, clsID, placedTCID} {
			if !nodeIDs[expectedID] {
				t.Errorf("expected node %s in full traceability graph from parentReq, got nodes=%+v links=%+v",
					expectedID, fullGraph.Nodes, fullGraph.Links)
			}
		}

		// Filter link_kinds=["requirement"] reaches RequirementDerive, Satisfy, Verify, TestCaseModel and excludes RQTrace (clsID).
		reqOnly := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": parentReqID,
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"requirement"},
		})
		reqNodeIDs := map[string]bool{}
		for _, n := range reqOnly.Nodes {
			reqNodeIDs[n.ID] = true
		}
		if !reqNodeIDs[derivedReqID] || !reqNodeIDs[compID] || !reqNodeIDs[placedTCID] {
			t.Errorf("expected requirement traceability to reach derivedReq, comp, and placedTC; got nodes=%+v links=%+v",
				reqOnly.Nodes, reqOnly.Links)
		}
		if reqNodeIDs[clsID] {
			t.Errorf("expected link_kinds=[\"requirement\"] to exclude RQTrace target %s", clsID)
		}
		relTypesSeen := map[string]bool{}
		for _, l := range reqOnly.Links {
			if l.Kind != "requirement" {
				t.Errorf("expected only kind=requirement links, got %+v", l)
			}
			relTypesSeen[l.RelationshipType] = true
		}
		for _, expectedRelType := range []string{"RequirementDerive", "Satisfy", "Verify"} {
			if !relTypesSeen[expectedRelType] {
				t.Errorf("expected relationship_type %q in requirement links, got %+v", expectedRelType, reqOnly.Links)
			}
		}

		// Filter link_kinds=["trace"] keeps IRQTrace (clsID) and excludes RequirementDerive/Satisfy/Verify.
		traceOnly := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": parentReqID,
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"trace"},
		})
		traceNodeIDs := map[string]bool{}
		for _, n := range traceOnly.Nodes {
			traceNodeIDs[n.ID] = true
		}
		if !traceNodeIDs[clsID] {
			t.Errorf("expected link_kinds=[\"trace\"] to include RQTrace neighbor %s, got %+v", clsID, traceOnly)
		}
		if traceNodeIDs[derivedReqID] || traceNodeIDs[compID] || traceNodeIDs[placedTCID] {
			t.Errorf("expected link_kinds=[\"trace\"] to exclude requirement links, got %+v", traceOnly)
		}

		// Verify 1-hop traceability summary on vp_get_element for derivedReq includes requirement links.
		derivedElem := callGetElementFull(t, ctx, session, derivedReqID)
		if derivedElem.Traceability == nil {
			t.Fatalf("expected 1-hop traceability on derivedReq")
		}
		foundReqLinkInSummary := false
		for _, l := range append(derivedElem.Traceability.Upstream, derivedElem.Traceability.Downstream...) {
			if l.Kind == "requirement" {
				foundReqLinkInSummary = true
				break
			}
		}
		if !foundReqLinkInSummary {
			t.Errorf("expected kind=requirement link in vp_get_element traceability summary, got %+v", derivedElem.Traceability)
		}

		// Verify vp_delete_traceability_link(kind="trace") does NOT delete RequirementDerive/Satisfy/Verify.
		// Check both endpoints of RQTrace (whichever direction VP 18.1 used) to find and verify safety.
		traceSource := traceOnly.Links[0].SourceID
		traceTarget := traceOnly.Links[0].TargetID
		delTrace := callDeleteTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": traceSource,
			"target_id": traceTarget,
			"kind":      "trace",
		})
		if !delTrace.Deleted {
			t.Errorf("expected RQTrace link deletion to succeed, got %+v", delTrace)
		}

		// Calling delete(kind="trace") on a RequirementDerive pair must NOT delete RequirementDerive.
		delNonTraceRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_delete_traceability_link",
			Arguments: map[string]any{
				"source_id": parentReqID,
				"target_id": derivedReqID,
				"kind":      "trace",
			},
		})
		if err != nil {
			t.Fatalf("vp_delete_traceability_link transport error: %v", err)
		}
		if !delNonTraceRes.IsError {
			var res vpclient.DeleteTraceabilityLinkResult
			if err := json.Unmarshal([]byte(extractToolText(t, delNonTraceRes)), &res); err == nil && res.Deleted {
				t.Errorf("vp_delete_traceability_link(kind=\"trace\") must NEVER delete RequirementDerive!")
			}
		}
		afterTraceDel := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": parentReqID,
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"requirement"},
		})
		if len(afterTraceDel.Links) < 3 {
			t.Errorf("expected all requirement links preserved after trace deletion, got %+v", afterTraceDel.Links)
		}
	})

	// 4. vp_batch_mutate: dry_run (isModified == false), $ref chaining, and rollback with zero leaked TestCaseSteps.
	t.Run("batch_mutate_dry_run_and_rollback", func(t *testing.T) {
		if testEnv.mode == "headless" {
			_ = callSaveProject(t, ctx, session)
		}
		beforeDry := callGetProjectInfo(t, ctx, session)

		batchOps := []map[string]any{
			{
				"op":    "create_diagram",
				"alias": "b_req_d",
				"params": map[string]any{
					"diagram_type": "RequirementDiagram",
					"name":         "Batch Requirement Diagram",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_req1",
				"params": map[string]any{
					"model_type": "Requirement",
					"name":       "BatchTopReq",
					"requirement": map[string]any{
						"requirement_id": "REQ-B-1",
						"text":           "Batch top requirement",
						"risk":           "Low",
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_req2",
				"params": map[string]any{
					"model_type": "Requirement",
					"name":       "BatchSubReq",
					"parent_id":  "$ref:b_req1",
					"requirement": map[string]any{
						"requirement_id": "REQ-B-1.1",
						"text":           "Batch nested requirement",
					},
				},
			},
			{
				"op":    "create_element",
				"alias": "b_comp",
				"params": map[string]any{
					"model_type": "Component",
					"name":       "BatchImplComponent",
				},
			},
			{
				"op":    "create_element",
				"alias": "b_tc",
				"params": map[string]any{
					"model_type": "TestCase",
					"name":       "BatchVerifyTC",
					"test_case": map[string]any{
						"steps": []map[string]any{
							{
								"name":             "Batch Step 1",
								"procedure":        "Run check",
								"expected_results": "Passes",
								"steps": []map[string]any{
									{
										"name":             "Batch Sub 1.1",
										"procedure":        "Inspect log",
										"expected_results": "No errors",
									},
								},
							},
						},
					},
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_req1_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_req_d",
					"model_element_id": "$ref:b_req1",
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_req2_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_req_d",
					"model_element_id": "$ref:b_req2",
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_comp_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_req_d",
					"model_element_id": "$ref:b_comp",
				},
			},
			{
				"op":    "add_node_to_diagram",
				"alias": "b_tc_sh",
				"params": map[string]any{
					"diagram_id":       "$ref:b_req_d",
					"model_element_id": "$ref:b_tc",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_derive",
				"params": map[string]any{
					"relationship_type": "RequirementDerive",
					"from_id":           "$ref:b_req1",
					"to_id":             "$ref:b_req2",
					"diagram_id":        "$ref:b_req_d",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_satisfy",
				"params": map[string]any{
					"relationship_type": "Satisfy",
					"from_id":           "$ref:b_comp",
					"to_id":             "$ref:b_req2",
					"diagram_id":        "$ref:b_req_d",
				},
			},
			{
				"op":    "create_relationship",
				"alias": "b_verify",
				"params": map[string]any{
					"relationship_type": "Verify",
					"from_id":           "$ref:b_tc",
					"to_id":             "$ref:b_req2",
					"diagram_id":        "$ref:b_req_d",
				},
			},
		}

		// 4a: dry_run=true validates without mutating project (isModified == false).
		dryRes := callBatchMutate(t, ctx, session, map[string]any{
			"dry_run":    true,
			"operations": batchOps,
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

		// 4b: live batch succeeds and resolves $ref on parent_id and Verify/Satisfy/RequirementDerive.
		batchRes := callBatchMutate(t, ctx, session, map[string]any{
			"operations": batchOps,
		})
		if batchRes.ExecutedCount != len(batchOps) {
			t.Fatalf("expected %d executed ops, got %d", len(batchOps), batchRes.ExecutedCount)
		}
		batchTC := callGetElementFull(t, ctx, session, batchRes.Aliases["b_tc"])
		if batchTC.TestCase == nil ||
			len(batchTC.TestCase.Steps) != 1 ||
			len(batchTC.TestCase.Steps[0].Steps) != 1 {
			t.Errorf("expected batch TestCase nested steps resolved, got %+v", batchTC.TestCase)
		}

		// 4c: forced mid-batch failure rolls back diagram, Requirements, TestCase, and recursive TestCaseSteps.
		beforeRbInfo := callGetProjectInfo(t, ctx, session)
		beforeRbOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		beforeRbSteps := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCaseStep"}).Total
		beforeRbTCs := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCase"}).Total

		failRes, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_batch_mutate",
			Arguments: map[string]any{
				"operations": []map[string]any{
					{
						"op":    "create_diagram",
						"alias": "rb_d",
						"params": map[string]any{
							"diagram_type": "RequirementDiagram",
							"name":         "RollbackReqDiagram",
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_req",
						"params": map[string]any{
							"model_type": "Requirement",
							"name":       "RollbackReq",
							"requirement": map[string]any{
								"requirement_id": "REQ-RB-1",
								"text":           "Will roll back",
							},
						},
					},
					{
						"op":    "create_element",
						"alias": "rb_tc",
						"params": map[string]any{
							"model_type": "TestCase",
							"name":       "RollbackTC",
							"test_case": map[string]any{
								"steps": []map[string]any{
									{
										"name":             "RB Step 1",
										"procedure":        "Do A",
										"expected_results": "See B",
										"steps": []map[string]any{
											{
												"name":             "RB Sub 1.1",
												"procedure":        "Do C",
												"expected_results": "See D",
											},
										},
									},
								},
							},
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_v1",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_d",
							"model_element_id": "$ref:rb_req",
						},
					},
					{
						"op":    "add_node_to_diagram",
						"alias": "rb_v2",
						"params": map[string]any{
							"diagram_id":       "$ref:rb_d",
							"model_element_id": "$ref:rb_req",
						},
					},
					{
						// Deterministic Phase 2 409 Conflict: rb_req has 2 views on rb_d without explicit shape IDs.
						"op": "create_relationship",
						"params": map[string]any{
							"relationship_type": "Dependency",
							"from_id":           "$ref:rb_req",
							"to_id":             "$ref:rb_req",
							"diagram_id":        "$ref:rb_d",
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

		afterRbInfo := callGetProjectInfo(t, ctx, session)
		if afterRbInfo.DiagramCount != beforeRbInfo.DiagramCount {
			t.Errorf("diagram count leaked after rollback: before=%d after=%d", beforeRbInfo.DiagramCount, afterRbInfo.DiagramCount)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"q": "RollbackReq"}).Total; got != 0 {
			t.Errorf("expected RollbackReq deleted after rollback, found %d", got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCase"}).Total; got != beforeRbTCs {
			t.Errorf("TestCase count leaked after rollback: before=%d after=%d", beforeRbTCs, got)
		}
		if got := callSearchElements(t, ctx, session, map[string]any{"model_type": "TestCaseStep"}).Total; got != beforeRbSteps {
			t.Errorf("TestCaseStep count leaked after rollback: before=%d after=%d", beforeRbSteps, got)
		}
		afterRbOrphans := callFindOrphanElements(t, ctx, session, map[string]any{"include_duplicates": false})
		if afterRbOrphans.OrphanCount != beforeRbOrphans.OrphanCount {
			t.Errorf("orphan count changed after rollback: before=%d after=%d orphans=%+v",
				beforeRbOrphans.OrphanCount, afterRbOrphans.OrphanCount, afterRbOrphans.Orphans)
		}
	})

	// 5. Zero-noise isolation on non-Requirement diagrams/elements + --read-only verification.
	t.Run("zero_noise_isolation_and_read_only_mode", func(t *testing.T) {
		diagrams := callListDiagrams(t, ctx, session)
		checkedClass := false
		for _, d := range diagrams {
			if d.Type == "ClassDiagram" ||
				d.Type == "BusinessProcessDiagram" ||
				d.Type == "ActivityDiagram" ||
				d.Type == "StateDiagram" ||
				d.Type == "ComponentDiagram" ||
				d.Type == "DeploymentDiagram" {
				rawRes, err := session.CallTool(ctx, &mcp.CallToolParams{
					Name:      "vp_get_diagram",
					Arguments: map[string]any{"diagram_id": d.ID},
				})
				if err != nil || rawRes.IsError {
					t.Fatalf("vp_get_diagram(%s) failed: err=%v res=%v", d.ID, err, rawRes)
				}
				rawJSON := extractToolText(t, rawRes)
				if strings.Contains(rawJSON, `"requirement"`) || strings.Contains(rawJSON, `"testCase"`) {
					t.Errorf("unexpected requirement/testCase noise on %s diagram %s: %s", d.Type, d.ID, rawJSON)
				}
				graph := callGetDiagram(t, ctx, session, d.ID)
				if len(graph.Nodes) > 0 && graph.Nodes[0].ModelElementID != "" {
					elemRaw := callGetElementRaw(t, ctx, session, graph.Nodes[0].ModelElementID)
					if strings.Contains(elemRaw, `"requirement"`) || strings.Contains(elemRaw, `"testCase"`) {
						t.Errorf("unexpected requirement/testCase noise on %s element %s: %s",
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

		// Verify --read-only exposes 12 tools and returns requirement/testCase projections & requirement traceability.
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		if len(listRes.Tools) != 12 {
			t.Fatalf("expected 12 read-only tools, got %d", len(listRes.Tools))
		}

		roGraph := callGetDiagram(t, ctx, roSession, reqDiagID)
		if len(roGraph.Nodes) == 0 {
			t.Fatalf("expected nodes in RequirementDiagram in --read-only mode")
		}
		roReqElem := callGetElementFull(t, ctx, roSession, childReqID)
		if roReqElem.Requirement == nil || roReqElem.Requirement.ParentRequirementID != parentReqID {
			t.Errorf("expected Requirement parentRequirementId in --read-only mode, got %+v", roReqElem.Requirement)
		}
		roTCElem := callGetElementFull(t, ctx, roSession, placedTCID)
		if roTCElem.TestCase == nil || len(roTCElem.TestCase.Steps) != 2 {
			t.Errorf("expected TestCase steps in --read-only mode, got %+v", roTCElem.TestCase)
		}
		roOffDiagTC := callGetElementFull(t, ctx, roSession, attachedOffDiagTCID)
		if roOffDiagTC.Traceability == nil || len(roOffDiagTC.Traceability.Downstream) == 0 {
			t.Errorf("expected Verify-linked off-diagram TestCase traceability in --read-only mode, got %+v", roOffDiagTC.Traceability)
		}
		roTrace := callGetTraceability(t, ctx, roSession, map[string]any{
			"element_id": derivedReqID,
			"direction":  "both",
			"max_depth":  1,
			"link_kinds": []string{"requirement"},
		})
		if len(roTrace.Links) < 3 {
			t.Errorf("expected requirement traceability links in --read-only mode, got %+v", roTrace.Links)
		}
	})
}
