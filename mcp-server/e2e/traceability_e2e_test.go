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

func TestTraceabilityE2E(t *testing.T) {
	requireBridgeOnline(t)
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// Create an isolated package for deterministic traceability E2E testing.
	rootPkg := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Package",
		"name":       "TraceabilityE2ERoot",
	})
	t.Cleanup(func() {
		cleanCtx, cleanCancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cleanCancel()
		_, _ = session.CallTool(cleanCtx, &mcp.CallToolParams{
			Name:      "vp_delete_element",
			Arguments: map[string]any{"element_id": rootPkg.ID, "confirm": true},
		})
	})

	// 1. Create elements for cross-notation chain: UseCase -> (BPMN Task or fallback Class) -> UML Class.
	ucElem := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "UseCase",
		"name":       "TraceCheckoutUseCase",
		"parent_id":  rootPkg.ID,
	})

	// Check whether BPMN is supported in the active VP edition/fixture.
	var midElem *vpclient.ElementDetails
	diagrams := callListDiagramsE2E(t, ctx, session)
	hasBpmn := false
	for _, d := range diagrams {
		if d.Type == "BusinessProcessDiagram" {
			hasBpmn = true
			break
		}
	}
	if hasBpmn {
		midElem = tryCreateBpmnTask(t, ctx, session, rootPkg.ID, "TraceValidateOrderTask")
	}
	if midElem == nil {
		// Community Edition fallback: multi-hop UML chain UseCase -> Class A -> Class B.
		midElem = callCreateElement(t, ctx, session, map[string]any{
			"model_type": "Class",
			"name":       "TraceProcessCoordinator",
			"parent_id":  rootPkg.ID,
		})
	}
	clsElem := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       "TraceOrderRepository",
		"parent_id":  rootPkg.ID,
	})
	t.Logf("traceability chain: %s (%s) -> %s (%s) -> %s (%s)",
		ucElem.Name, ucElem.ModelType, midElem.Name, midElem.ModelType, clsElem.Name, clsElem.ModelType)

	// 2. Verify vp_get_element omits "traceability" completely on unlinked elements.
	t.Run("get_element_omits_traceability_when_unlinked", func(t *testing.T) {
		raw := callGetElementRaw(t, ctx, session, ucElem.ID)
		var decoded map[string]any
		if err := json.Unmarshal([]byte(raw), &decoded); err != nil {
			t.Fatalf("unmarshal raw element: %v", err)
		}
		if _, exists := decoded["traceability"]; exists {
			t.Fatalf("expected 'traceability' key omitted on unlinked element, got raw=%s", raw)
		}
	})

	// 3. Create transit link (uc -> mid) and trace link (mid -> cls), check dirty state in headless mode.
	var traceRelID string
	t.Run("create_transit_and_trace_links_with_idempotency_and_validation", func(t *testing.T) {
		if testEnv.mode == "headless" {
			_ = callSaveProject(t, ctx, session)
			beforeTransit := callGetProjectInfo(t, ctx, session)
			t.Logf("dirty before transit create (post-save): %v", beforeTransit.Dirty)
		}

		transit1 := callCreateTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": ucElem.ID,
			"target_id": midElem.ID,
			"kind":      "transit",
		})
		if !transit1.Created || transit1.AlreadyExists || transit1.Kind != "transit" || transit1.RelationshipID != "" {
			t.Fatalf("unexpected transit create result: %+v", transit1)
		}

		if testEnv.mode == "headless" {
			afterTransit := callGetProjectInfo(t, ctx, session)
			t.Logf("dirty after transit create: %v", afterTransit.Dirty)
		}

		// Idempotent second call for transit
		transitDup := callCreateTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": ucElem.ID,
			"target_id": midElem.ID,
			"kind":      "transit",
		})
		if transitDup.Created || !transitDup.AlreadyExists {
			t.Fatalf("expected idempotent already_exists=true for duplicate transit, got %+v", transitDup)
		}

		// Create trace link mid -> cls
		trace1 := callCreateTraceabilityLink(t, ctx, session, map[string]any{
			"source_id":     midElem.ID,
			"target_id":     clsElem.ID,
			"kind":          "trace",
			"name":          "realized_by",
			"documentation": "Traces activity to domain class.",
		})
		if !trace1.Created || trace1.AlreadyExists || trace1.Kind != "trace" || trace1.RelationshipID == "" {
			t.Fatalf("unexpected trace create result: %+v", trace1)
		}
		traceRelID = trace1.RelationshipID

		// Idempotent second call for trace with same name
		traceDup := callCreateTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": midElem.ID,
			"target_id": clsElem.ID,
			"kind":      "trace",
			"name":      "realized_by",
		})
		if traceDup.Created || !traceDup.AlreadyExists || traceDup.RelationshipID != traceRelID {
			t.Fatalf("expected idempotent already_exists=true with relationship_id=%q, got %+v", traceRelID, traceDup)
		}

		// Self-link rejected with 400
		resSelf, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_traceability_link",
			Arguments: map[string]any{
				"source_id": ucElem.ID,
				"target_id": ucElem.ID,
				"kind":      "transit",
			},
		})
		if err != nil {
			t.Fatalf("CallTool self-link failed transport: %v", err)
		}
		if !resSelf.IsError || !strings.Contains(extractToolText(t, resSelf), "400") {
			t.Fatalf("expected HTTP 400 error for self-link, got isError=%v text=%s", resSelf.IsError, extractToolText(t, resSelf))
		}

		// Name on transit rejected with 400
		resName, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_traceability_link",
			Arguments: map[string]any{
				"source_id": ucElem.ID,
				"target_id": clsElem.ID,
				"kind":      "transit",
				"name":      "unsupported",
			},
		})
		if err != nil {
			t.Fatalf("CallTool transit-with-name failed transport: %v", err)
		}
		if !resName.IsError || !strings.Contains(extractToolText(t, resName), "400") {
			t.Fatalf("expected HTTP 400 error for name on transit, got isError=%v text=%s", resName.IsError, extractToolText(t, resName))
		}
	})

	// 4. Verify vp_get_element surfaces accurate 1-hop traceability on linked elements.
	t.Run("get_element_surfaces_direct_traceability", func(t *testing.T) {
		midDetails := callGetElementFull(t, ctx, session, midElem.ID)
		if midDetails.Traceability == nil {
			t.Fatalf("expected mid element to have non-nil traceability summary")
		}
		if len(midDetails.Traceability.Upstream) != 1 {
			t.Fatalf("expected 1 upstream link on mid element, got %+v", midDetails.Traceability.Upstream)
		}
		up := midDetails.Traceability.Upstream[0]
		if up.Kind != "transit" || up.ElementID != ucElem.ID || up.RelationshipID != "" {
			t.Errorf("unexpected upstream link: %+v", up)
		}

		if len(midDetails.Traceability.Downstream) != 1 {
			t.Fatalf("expected 1 downstream link on mid element, got %+v", midDetails.Traceability.Downstream)
		}
		dn := midDetails.Traceability.Downstream[0]
		if dn.Kind != "trace" || dn.ElementID != clsElem.ID || dn.RelationshipID != traceRelID {
			t.Errorf("unexpected downstream link: %+v", dn)
		}
	})

	// 5. Verify vp_get_traceability directions, depths, link_kinds filtering, and cycle safety.
	t.Run("get_traceability_directions_depths_kinds_and_cycles", func(t *testing.T) {
		// Downstream max_depth=1 from ucElem -> uc + mid, truncated=true
		dn1 := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": ucElem.ID,
			"direction":  "downstream",
			"max_depth":  1,
		})
		if dn1.RootElementID != ucElem.ID || dn1.Direction != "downstream" || dn1.MaxDepth != 1 {
			t.Errorf("unexpected metadata: %+v", dn1)
		}
		if !dn1.Truncated {
			t.Errorf("expected truncated=true at max_depth=1 when clsElem lies at depth 2")
		}
		if len(dn1.Nodes) != 2 || len(dn1.Links) != 1 {
			t.Fatalf("expected 2 nodes and 1 link at depth 1, got nodes=%+v links=%+v", dn1.Nodes, dn1.Links)
		}

		// Downstream max_depth=2 from ucElem -> uc (0) -> mid (1) -> cls (2), truncated=false
		dn2 := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": ucElem.ID,
			"direction":  "downstream",
			"max_depth":  2,
		})
		if dn2.Truncated {
			t.Errorf("expected truncated=false at max_depth=2")
		}
		if len(dn2.Nodes) != 3 || len(dn2.Links) != 2 {
			t.Fatalf("expected 3 nodes and 2 links at depth 2, got nodes=%+v links=%+v", dn2.Nodes, dn2.Links)
		}

		// Upstream max_depth=2 from clsElem -> cls (0) <- mid (1) <- uc (2)
		up2 := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": clsElem.ID,
			"direction":  "upstream",
			"max_depth":  2,
		})
		if up2.Truncated || len(up2.Nodes) != 3 || len(up2.Links) != 2 {
			t.Fatalf("unexpected upstream depth=2 graph: %+v", up2)
		}

		// Direction=both from midElem with link_kinds=["transit"] -> only ucElem
		transitOnly := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": midElem.ID,
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"transit"},
		})
		if len(transitOnly.Nodes) != 2 || len(transitOnly.Links) != 1 || transitOnly.Links[0].Kind != "transit" {
			t.Fatalf("unexpected transit-only graph: %+v", transitOnly)
		}

		// Direction=both from midElem with link_kinds=["trace"] -> only clsElem
		traceOnly := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": midElem.ID,
			"direction":  "both",
			"max_depth":  2,
			"link_kinds": []string{"trace"},
		})
		if len(traceOnly.Nodes) != 2 || len(traceOnly.Links) != 1 || traceOnly.Links[0].Kind != "trace" ||
			traceOnly.Links[0].RelationshipID != traceRelID || traceOnly.Links[0].Stereotype != "trace" {
			t.Fatalf("unexpected trace-only graph: %+v", traceOnly)
		}

		// Cycle safety: create reverse link clsElem -> ucElem (transit) forming 3-node cycle uc -> mid -> cls -> uc
		_ = callCreateTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": clsElem.ID,
			"target_id": ucElem.ID,
			"kind":      "transit",
		})
		cycleGraph := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": ucElem.ID,
			"direction":  "downstream",
			"max_depth":  5,
		})
		if len(cycleGraph.Nodes) != 3 || len(cycleGraph.Links) != 3 {
			t.Fatalf("expected bounded 3-node 3-link cycle graph, got %+v", cycleGraph)
		}
		// Remove temporary cycle edge
		_ = callDeleteTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": clsElem.ID,
			"target_id": ucElem.ID,
			"kind":      "transit",
		})
	})

	// 6. Verify vp_find_orphan_elements does NOT report created trace relationships as orphans.
	t.Run("orphan_audit_excludes_trace_relationships", func(t *testing.T) {
		audit := callFindOrphanElements(t, ctx, session, map[string]any{
			"include_duplicates": false,
		})
		for _, o := range audit.Orphans {
			if o.ID == traceRelID {
				t.Fatalf("trace relationship %s was falsely reported as an orphan: %+v", traceRelID, o)
			}
		}
	})

	// 7. Verify --read-only mode exposes vp_get_traceability & vp_get_element(traceability) and excludes write tools.
	t.Run("read_only_mode_traceability_filtering", func(t *testing.T) {
		roSession, roCleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer roCleanup()

		listRes, err := roSession.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools(--read-only) failed: %v", err)
		}
		seen := make(map[string]bool, len(listRes.Tools))
		for _, tool := range listRes.Tools {
			seen[tool.Name] = true
		}
		if !seen["vp_get_traceability"] {
			t.Errorf("vp_get_traceability must be registered in --read-only mode")
		}
		if seen["vp_create_traceability_link"] || seen["vp_delete_traceability_link"] {
			t.Errorf("traceability write tools must NOT be registered in --read-only mode")
		}

		// Execute both read tools in --read-only mode
		roGraph := callGetTraceability(t, ctx, roSession, map[string]any{
			"element_id": ucElem.ID,
			"direction":  "downstream",
			"max_depth":  2,
		})
		if len(roGraph.Nodes) != 3 {
			t.Errorf("expected 3 nodes from vp_get_traceability in --read-only mode, got %+v", roGraph)
		}
		roMid := callGetElementFull(t, ctx, roSession, midElem.ID)
		if roMid.Traceability == nil || len(roMid.Traceability.Upstream) != 1 || len(roMid.Traceability.Downstream) != 1 {
			t.Errorf("expected 1-hop traceability from vp_get_element in --read-only mode, got %+v", roMid.Traceability)
		}
	})

	// 8. Verify vp_delete_traceability_link removes both transit and trace cleanly while preserving endpoints.
	t.Run("delete_transit_and_trace_preserving_endpoints", func(t *testing.T) {
		delTransit := callDeleteTraceabilityLink(t, ctx, session, map[string]any{
			"source_id": ucElem.ID,
			"target_id": midElem.ID,
			"kind":      "transit",
		})
		if !delTransit.Deleted || delTransit.Kind != "transit" || delTransit.RelationshipID != "" {
			t.Fatalf("unexpected transit delete result: %+v", delTransit)
		}

		delTrace := callDeleteTraceabilityLink(t, ctx, session, map[string]any{
			"source_id":       midElem.ID,
			"target_id":       clsElem.ID,
			"kind":            "trace",
			"relationship_id": traceRelID,
		})
		if !delTrace.Deleted || delTrace.Kind != "trace" || delTrace.RelationshipID != traceRelID {
			t.Fatalf("unexpected trace delete result: %+v", delTrace)
		}

		// All 3 endpoint elements must still exist and now have zero traceability links (omitted from vp_get_element).
		for _, id := range []string{ucElem.ID, midElem.ID, clsElem.ID} {
			raw := callGetElementRaw(t, ctx, session, id)
			var decoded map[string]any
			if err := json.Unmarshal([]byte(raw), &decoded); err != nil {
				t.Fatalf("unmarshal element %s after delete: %v", id, err)
			}
			if _, exists := decoded["traceability"]; exists {
				t.Errorf("expected 'traceability' omitted on %s after deleting links, got %s", id, raw)
			}
		}

		// Graph from ucElem now has only root node and 0 links
		afterGraph := callGetTraceability(t, ctx, session, map[string]any{
			"element_id": ucElem.ID,
			"direction":  "both",
			"max_depth":  2,
		})
		if len(afterGraph.Nodes) != 1 || len(afterGraph.Links) != 0 {
			t.Fatalf("expected only root node and 0 links after deletions, got %+v", afterGraph)
		}
	})
}

func tryCreateBpmnTask(t *testing.T, ctx context.Context, session *mcp.ClientSession, parentID, name string) *vpclient.ElementDetails {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "BPTask",
			"name":       name,
			"parent_id":  parentID,
		},
	})
	if err != nil || res.IsError {
		t.Logf("BPTask creation unavailable on this edition, falling back to UML Class: err=%v res=%v", err, res)
		return nil
	}
	var out vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal BPTask: %v", err)
	}
	return &out
}

func callGetElementRaw(t *testing.T, ctx context.Context, session *mcp.ClientSession, elementID string) string {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: map[string]any{"element_id": elementID},
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_element(%q) failed: %v", elementID, err)
	}
	if res.IsError {
		t.Fatalf("vp_get_element(%q) returned error: %s", elementID, extractToolText(t, res))
	}
	return extractToolText(t, res)
}

func callGetTraceability(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.TraceabilityGraph {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_traceability",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_traceability failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_get_traceability returned error: %s", extractToolText(t, res))
	}
	var out vpclient.TraceabilityGraph
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_get_traceability: %v", err)
	}
	return &out
}

func callCreateTraceabilityLink(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.CreateTraceabilityLinkResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_create_traceability_link",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_traceability_link failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_create_traceability_link returned error: %s", extractToolText(t, res))
	}
	var out vpclient.CreateTraceabilityLinkResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_create_traceability_link: %v", err)
	}
	return &out
}

func callDeleteTraceabilityLink(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) *vpclient.DeleteTraceabilityLinkResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_delete_traceability_link",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_delete_traceability_link failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_delete_traceability_link returned error: %s", extractToolText(t, res))
	}
	var out vpclient.DeleteTraceabilityLinkResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_delete_traceability_link: %v", err)
	}
	return &out
}
