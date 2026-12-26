//go:build e2e

package e2e_test

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestE2EStdioLifecycleAndReadOnlyWorkflow(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSession(t)
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	// 1. Handshake & Discovery (ListTools)
	registeredTools := make(map[string]*mcp.Tool)
	t.Run("handshake_and_list_tools", func(t *testing.T) {
		listRes, err := session.ListTools(ctx, nil)
		if err != nil {
			t.Fatalf("ListTools failed: %v", err)
		}
		for _, tool := range listRes.Tools {
			registeredTools[tool.Name] = tool
			if tool.Annotations == nil {
				t.Errorf("tool %q must declare Annotations", tool.Name)
			}
		}

		required := []string{
			"vp_health",
			"vp_list_diagrams",
			"vp_get_diagram",
			"vp_get_active_diagram",
			"vp_get_element",
		}
		for _, name := range required {
			tool, ok := registeredTools[name]
			if !ok {
				t.Errorf("required tool %q is not registered in ListTools", name)
				continue
			}
			if tool.Annotations == nil || !tool.Annotations.ReadOnlyHint {
				t.Errorf("read-only tool %q must declare ReadOnlyHint=true", name)
			}
		}
		if searchTool, ok := registeredTools["vp_search_elements"]; ok {
			if searchTool.Annotations == nil || !searchTool.Annotations.ReadOnlyHint {
				t.Errorf("read-only tool %q must declare ReadOnlyHint=true", searchTool.Name)
			}
		}
	})

	// Verify vp_health over stdio
	t.Run("vp_health", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
		if err != nil {
			t.Fatalf("CallTool vp_health failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("vp_health returned error: %s", extractToolText(t, res))
		}
		var health vpclient.HealthStatus
		if err := json.Unmarshal([]byte(extractToolText(t, res)), &health); err != nil {
			t.Fatalf("unmarshal vp_health response: %v", err)
		}
		if health.Status != "ok" {
			t.Fatalf("expected status=ok, got %q", health.Status)
		}
		if !health.ProjectLoaded {
			t.Fatalf("expected a loaded Visual Paradigm project for E2E tests, got projectLoaded=false")
		}
		if health.PluginVersion != "0.4.1" {
			t.Fatalf("expected pluginVersion=%q, got %q", "0.4.1", health.PluginVersion)
		}
		t.Logf("vp_health reported pluginVersion=%q vpVersion=%q", health.PluginVersion, health.VpVersion)
	})

	// 2. Diagram listing (vp_list_diagrams)
	var diagrams []vpclient.DiagramSummary
	t.Run("vp_list_diagrams", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
		if err != nil {
			t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("vp_list_diagrams returned error: %s", extractToolText(t, res))
		}
		var out mcpserver.ListDiagramsOutput
		if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal vp_list_diagrams response: %v", err)
		}
		if len(out.Diagrams) == 0 {
			t.Fatalf("expected at least 1 diagram in the open project, got 0")
		}
		for i, d := range out.Diagrams {
			if strings.TrimSpace(d.ID) == "" || strings.TrimSpace(d.Name) == "" || strings.TrimSpace(d.Type) == "" {
				t.Errorf("diagram[%d] has empty id/name/type: %+v", i, d)
			}
		}
		diagrams = out.Diagrams
	})

	if len(diagrams) == 0 {
		t.Fatal("cannot continue E2E workflow without diagrams")
	}

	// 3. Fetch diagram graph (vp_get_diagram)
	var chosenDiagram *vpclient.DiagramGraph
	var chosenModelElementID string
	var chosenElementName string
	var chosenElementModelType string

	t.Run("vp_get_diagram", func(t *testing.T) {
		for _, summary := range diagrams {
			graph := callGetDiagram(t, ctx, session, summary.ID)
			if graph.ID != summary.ID {
				t.Fatalf("requested diagram %q, got %q", summary.ID, graph.ID)
			}
			if len(graph.Nodes) > 0 && chosenDiagram == nil {
				for _, node := range graph.Nodes {
					if strings.TrimSpace(node.ID) == "" {
						t.Errorf("diagram %q contains node with empty id", graph.ID)
					}
					if chosenModelElementID == "" && strings.TrimSpace(node.ModelElementID) != "" {
						chosenDiagram = graph
						chosenModelElementID = node.ModelElementID
						chosenElementName = node.Name
						chosenElementModelType = node.ModelType
					}
				}
				if chosenDiagram != nil {
					break
				}
			}
		}

		if chosenDiagram == nil {
			t.Fatalf("none of the %d diagrams in the project had a node with a non-empty modelElementId", len(diagrams))
		}

		// If the project contains an InteractionDiagram, verify node/edge referential integrity.
		for _, summary := range diagrams {
			if summary.Type != "InteractionDiagram" {
				continue
			}
			seqGraph := callGetDiagram(t, ctx, session, summary.ID)
			nodeIDs := make(map[string]struct{}, len(seqGraph.Nodes))
			for _, n := range seqGraph.Nodes {
				if strings.TrimSpace(n.ID) == "" {
					t.Errorf("InteractionDiagram %q has node with empty id", seqGraph.ID)
					continue
				}
				nodeIDs[n.ID] = struct{}{}
			}
			for _, edge := range seqGraph.Edges {
				if strings.TrimSpace(edge.ID) == "" {
					t.Errorf("InteractionDiagram %q has edge with empty id", seqGraph.ID)
				}
				if edge.SourceID != "" {
					if _, ok := nodeIDs[edge.SourceID]; !ok {
						t.Errorf("InteractionDiagram %q edge %q references unknown sourceId %q", seqGraph.ID, edge.ID, edge.SourceID)
					}
				}
				if edge.TargetID != "" {
					if _, ok := nodeIDs[edge.TargetID]; !ok {
						t.Errorf("InteractionDiagram %q edge %q references unknown targetId %q", seqGraph.ID, edge.ID, edge.TargetID)
					}
				}
			}
			break
		}
	})

	// 4. Where-used consistency (vp_get_element)
	var fetchedElement *vpclient.ElementDetails
	t.Run("vp_get_element_where_used_consistency", func(t *testing.T) {
		if chosenModelElementID == "" || chosenDiagram == nil {
			t.Skip("no diagram node with modelElementId found")
		}

		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_element",
			Arguments: map[string]any{
				"element_id":            chosenModelElementID,
				"include_children":      true,
				"include_relationships": true,
				"include_diagrams":      true,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_element failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("vp_get_element(%q) returned error: %s", chosenModelElementID, extractToolText(t, res))
		}

		var elem vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractToolText(t, res)), &elem); err != nil {
			t.Fatalf("unmarshal vp_get_element response: %v", err)
		}
		if elem.ID != chosenModelElementID {
			t.Fatalf("vp_get_element returned id=%q, want %q", elem.ID, chosenModelElementID)
		}

		foundDiagram := false
		for _, dRef := range elem.Diagrams {
			if dRef.ID == chosenDiagram.ID {
				foundDiagram = true
				break
			}
		}
		if !foundDiagram {
			t.Errorf("where-used diagrams for element %q (%q) did not include source diagram %q (%q); got %+v",
				elem.ID, elem.Name, chosenDiagram.ID, chosenDiagram.Name, elem.Diagrams)
		}
		fetchedElement = &elem
	})

	// 5. Active diagram (live mode only)
	t.Run("vp_get_active_diagram_live_only", func(t *testing.T) {
		if testEnv.mode != "live" {
			t.Skip("vp_get_active_diagram check is only applicable in live GUI mode")
		}

		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_active_diagram",
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_active_diagram returned protocol error: %v", err)
		}

		raw := extractToolText(t, res)
		if res.IsError {
			if strings.Contains(raw, "500") || strings.Contains(strings.ToLower(raw), "internal server error") {
				t.Fatalf("vp_get_active_diagram must not return HTTP 500, got: %s", raw)
			}
			if !strings.Contains(strings.ToLower(raw), "no active diagram") && !strings.Contains(raw, "404") {
				t.Fatalf("expected structured no-active-diagram error, got: %s", raw)
			}
			return
		}

		var active vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(raw), &active); err != nil {
			t.Fatalf("unmarshal vp_get_active_diagram response: %v", err)
		}
		if strings.TrimSpace(active.ID) == "" {
			t.Fatalf("active diagram returned empty id: %+v", active)
		}
	})

	// 6. Error path & stdio session resilience
	t.Run("error_path_and_session_resilience", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_element",
			Arguments: map[string]any{
				"element_id": "nonexistent-e2e-id-000",
			},
		})
		if err != nil {
			t.Fatalf("expected controlled MCP tool error, got protocol error: %v", err)
		}
		if !res.IsError {
			t.Fatalf("expected IsError=true for nonexistent element, got: %s", extractToolText(t, res))
		}

		// Verify the same stdio session still works cleanly after an error.
		healthRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
		if err != nil {
			t.Fatalf("subsequent vp_health call failed after error: %v", err)
		}
		if healthRes.IsError {
			t.Fatalf("subsequent vp_health returned tool error: %s", extractToolText(t, healthRes))
		}
	})

	// 7. Repository search (conditional on vp_search_elements registration)
	t.Run("vp_search_elements_if_registered", func(t *testing.T) {
		if _, ok := registeredTools["vp_search_elements"]; !ok {
			t.Skip("vp_search_elements is not registered")
		}
		if fetchedElement == nil {
			t.Skip("no element fetched in previous step")
		}

		searchName := strings.TrimSpace(fetchedElement.Name)
		if searchName == "" {
			searchName = strings.TrimSpace(chosenElementName)
		}
		searchModelType := strings.TrimSpace(fetchedElement.ModelType)
		if searchModelType == "" {
			searchModelType = strings.TrimSpace(chosenElementModelType)
		}

		args := map[string]any{"limit": 200}
		if searchName != "" {
			args["q"] = searchName
		}
		if searchModelType != "" {
			args["model_type"] = searchModelType
		}

		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_search_elements",
			Arguments: args,
		})
		if err != nil {
			t.Fatalf("CallTool vp_search_elements failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("vp_search_elements returned error: %s", extractToolText(t, res))
		}

		var out vpclient.ElementSearchResult
		if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal vp_search_elements response: %v", err)
		}

		found := false
		for _, item := range out.Items {
			if item.ID == fetchedElement.ID {
				found = true
				break
			}
		}
		if !found {
			t.Errorf("vp_search_elements(q=%q, model_type=%q) did not return element %q in %d items (total=%d)",
				searchName, searchModelType, fetchedElement.ID, len(out.Items), out.Total)
		}
	})
}

func callGetDiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID string) *vpclient.DiagramGraph {
	t.Helper()

	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_diagram",
		Arguments: map[string]any{
			"diagram_id": diagramID,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_diagram(%q) failed: %v", diagramID, err)
	}
	if res.IsError {
		t.Fatalf("vp_get_diagram(%q) returned error: %s", diagramID, extractToolText(t, res))
	}

	var graph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &graph); err != nil {
		t.Fatalf("unmarshal vp_get_diagram(%q) response: %v", diagramID, err)
	}
	return &graph
}
