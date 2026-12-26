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

func TestMCPSurfaceResourcesAndPromptsE2E(t *testing.T) {
	requireBridgeOnline(t)

	verifySurface := func(t *testing.T, session *mcp.ClientSession, expectReadOnly bool) {
		t.Helper()
		ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
		defer cancel()

		// Verify server version reported during MCP Initialize.
		initRes := session.InitializeResult()
		if initRes == nil || initRes.ServerInfo == nil {
			t.Fatalf("InitializeResult or ServerInfo is nil")
		}
		if initRes.ServerInfo.Version != "0.4.1" {
			t.Fatalf("ServerInfo.Version = %q, want %q", initRes.ServerInfo.Version, "0.4.1")
		}

		if expectReadOnly {
			toolsRes, err := session.ListTools(ctx, nil)
			if err != nil {
				t.Fatalf("ListTools failed: %v", err)
			}
			if len(toolsRes.Tools) != 13 {
				t.Fatalf("read-only mode exposed %d tools, want 13", len(toolsRes.Tools))
			}
		}

		// 1. ListResources (8 static resources: 4 live JSON + 4 embedded markdown guides) & ListResourceTemplates (2 templates).
		resList, err := session.ListResources(ctx, nil)
		if err != nil {
			t.Fatalf("ListResources failed: %v", err)
		}
		wantStatic := map[string]string{
			"vp://project":                 "application/json",
			"vp://diagrams":                "application/json",
			"vp://active-diagram":          "application/json",
			"vp://packages":                "application/json",
			"vp://guides/bpmn":             "text/markdown",
			"vp://guides/uml":              "text/markdown",
			"vp://guides/requirements":     "text/markdown",
			"vp://guides/batch-and-layout": "text/markdown",
		}
		seenStatic := make(map[string]bool, len(wantStatic))
		for _, r := range resList.Resources {
			wantMIME, ok := wantStatic[r.URI]
			if !ok {
				continue
			}
			seenStatic[r.URI] = true
			if r.MIMEType != wantMIME {
				t.Fatalf("static resource %q MIMEType=%q, want %q", r.URI, r.MIMEType, wantMIME)
			}
		}
		for uri := range wantStatic {
			if !seenStatic[uri] {
				t.Fatalf("missing static resource %q", uri)
			}
		}

		// Read all 4 static vp://guides/* markdown resources and verify anchors.
		guideChecks := []struct {
			uri     string
			anchors []string
		}{
			{
				uri:     "vp://guides/bpmn",
				anchors: []string{"BPTask", "BPSubProcess", "event_trigger", "attached_to_id", "parent_diagram_element_id", "collapsed", "black_box", "SequenceFlow", "MessageFlow"},
			},
			{
				uri:     "vp://guides/uml",
				anchors: []string{"Attribute", "Operation", "InteractionLifeLine", "CombinedFragment", "ActivityPartition", "State", "Transition", "Port", "DeploymentSpecification", "Manifestation"},
			},
			{
				uri:     "vp://guides/requirements",
				anchors: []string{"Requirement", "TestCase", "test_case.steps", "RequirementDerive", "RQRefine", "RQTrace", "Satisfy", "Verify", "SysMLCopy", "link_kinds"},
			},
			{
				uri:     "vp://guides/batch-and-layout",
				anchors: []string{"vp_batch_mutate", "$ref:", "dry_run", "parent_diagram_element_id", "vp_layout_diagram"},
			},
		}
		for _, g := range guideChecks {
			res, err := session.ReadResource(ctx, &mcp.ReadResourceParams{URI: g.uri})
			if err != nil {
				t.Fatalf("ReadResource(%q) failed: %v", g.uri, err)
			}
			if len(res.Contents) != 1 {
				t.Fatalf("ReadResource(%q) returned %d contents, want 1", g.uri, len(res.Contents))
			}
			c := res.Contents[0]
			if c.MIMEType != "text/markdown" {
				t.Fatalf("ReadResource(%q) MIMEType=%q, want text/markdown", g.uri, c.MIMEType)
			}
			if strings.TrimSpace(c.Text) == "" {
				t.Fatalf("ReadResource(%q) returned empty markdown", g.uri)
			}
			for _, anchor := range g.anchors {
				if !strings.Contains(c.Text, anchor) {
					t.Fatalf("ReadResource(%q) missing expected anchor %q", g.uri, anchor)
				}
			}
		}

		tmplList, err := session.ListResourceTemplates(ctx, nil)
		if err != nil {
			t.Fatalf("ListResourceTemplates failed: %v", err)
		}
		wantTemplates := map[string]bool{
			"vp://diagrams/{id}": false,
			"vp://elements/{id}": false,
		}
		for _, tmpl := range tmplList.ResourceTemplates {
			if _, ok := wantTemplates[tmpl.URITemplate]; ok {
				wantTemplates[tmpl.URITemplate] = true
			}
		}
		for uri, seen := range wantTemplates {
			if !seen {
				t.Fatalf("missing resource template %q", uri)
			}
		}

		// 2. ReadResource for vp://project, vp://diagrams, vp://packages.
		readResourceJSON := func(uri string) string {
			t.Helper()
			res, err := session.ReadResource(ctx, &mcp.ReadResourceParams{URI: uri})
			if err != nil {
				t.Fatalf("ReadResource(%q) failed: %v", uri, err)
			}
			if len(res.Contents) != 1 {
				t.Fatalf("ReadResource(%q) returned %d contents, want 1", uri, len(res.Contents))
			}
			if res.Contents[0].MIMEType != "application/json" {
				t.Fatalf("ReadResource(%q) MIMEType=%q, want application/json", uri, res.Contents[0].MIMEType)
			}
			if !json.Valid([]byte(res.Contents[0].Text)) {
				t.Fatalf("ReadResource(%q) returned invalid JSON: %s", uri, res.Contents[0].Text)
			}
			return res.Contents[0].Text
		}

		var projectInfo vpclient.ProjectInfo
		if err := json.Unmarshal([]byte(readResourceJSON("vp://project")), &projectInfo); err != nil {
			t.Fatalf("unmarshal vp://project: %v", err)
		}
		if strings.TrimSpace(projectInfo.ProjectName) == "" || projectInfo.DiagramCount < 1 {
			t.Fatalf("unexpected vp://project payload: %+v", projectInfo)
		}

		var diagramsOut mcpserver.ListDiagramsOutput
		if err := json.Unmarshal([]byte(readResourceJSON("vp://diagrams")), &diagramsOut); err != nil {
			t.Fatalf("unmarshal vp://diagrams: %v", err)
		}
		if len(diagramsOut.Diagrams) < 1 {
			t.Fatalf("expected at least 1 diagram in vp://diagrams")
		}

		var packagesOut vpclient.PackageList
		if err := json.Unmarshal([]byte(readResourceJSON("vp://packages")), &packagesOut); err != nil {
			t.Fatalf("unmarshal vp://packages: %v", err)
		}
		if packagesOut.Packages == nil {
			t.Fatalf("expected non-nil packages slice in vp://packages")
		}

		// ReadResource for vp://diagrams/{id} using a real diagram ID from the fixture.
		targetDiagramID := diagramsOut.Diagrams[0].ID
		var diagramGraph vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(readResourceJSON("vp://diagrams/"+targetDiagramID)), &diagramGraph); err != nil {
			t.Fatalf("unmarshal vp://diagrams/%s: %v", targetDiagramID, err)
		}
		if diagramGraph.ID != targetDiagramID {
			t.Fatalf("vp://diagrams/%s returned ID=%q", targetDiagramID, diagramGraph.ID)
		}

		// Find a real model element ID from the diagram nodes (or search if needed) and read vp://elements/{id}.
		var targetElementID string
		for _, node := range diagramGraph.Nodes {
			if strings.TrimSpace(node.ModelElementID) != "" {
				targetElementID = node.ModelElementID
				break
			}
		}
		if targetElementID == "" {
			searchRes, err := session.CallTool(ctx, &mcp.CallToolParams{
				Name:      "vp_search_elements",
				Arguments: map[string]any{"limit": 1},
			})
			if err != nil {
				t.Fatalf("vp_search_elements failed: %v", err)
			}
			var searchOut vpclient.ElementSearchResult
			if err := json.Unmarshal([]byte(extractToolText(t, searchRes)), &searchOut); err != nil {
				t.Fatalf("unmarshal search result: %v", err)
			}
			if len(searchOut.Items) == 0 {
				t.Fatalf("fixture project has no searchable elements")
			}
			targetElementID = searchOut.Items[0].ID
		}

		var elemDetails vpclient.ElementDetails
		if err := json.Unmarshal([]byte(readResourceJSON("vp://elements/"+targetElementID)), &elemDetails); err != nil {
			t.Fatalf("unmarshal vp://elements/%s: %v", targetElementID, err)
		}
		if elemDetails.ID != targetElementID {
			t.Fatalf("vp://elements/%s returned ID=%q", targetElementID, elemDetails.ID)
		}

		// ReadResource for vp://active-diagram: valid diagram JSON if active, or clean MCP error in headless mode.
		activeRes, activeErr := session.ReadResource(ctx, &mcp.ReadResourceParams{URI: "vp://active-diagram"})
		if activeErr != nil {
			if strings.TrimSpace(activeErr.Error()) == "" {
				t.Fatalf("vp://active-diagram returned empty error message")
			}
			t.Logf("vp://active-diagram returned clean error (expected when no active diagram is open in headless mode): %v", activeErr)
		} else {
			if len(activeRes.Contents) != 1 || !json.Valid([]byte(activeRes.Contents[0].Text)) {
				t.Fatalf("vp://active-diagram returned invalid contents: %+v", activeRes.Contents)
			}
			var activeGraph vpclient.DiagramGraph
			if err := json.Unmarshal([]byte(activeRes.Contents[0].Text), &activeGraph); err != nil {
				t.Fatalf("unmarshal vp://active-diagram: %v", err)
			}
			if strings.TrimSpace(activeGraph.ID) == "" {
				t.Fatalf("vp://active-diagram returned empty diagram ID: %+v", activeGraph)
			}
		}

		// 3. ListPrompts (all 3 prompts) and GetPrompt (default & explicit arguments).
		promptList, err := session.ListPrompts(ctx, nil)
		if err != nil {
			t.Fatalf("ListPrompts failed: %v", err)
		}
		wantPrompts := map[string]bool{
			"vp_review_diagram":           false,
			"vp_bpmn_to_spec":             false,
			"vp_domain_consistency_check": false,
		}
		for _, p := range promptList.Prompts {
			if _, ok := wantPrompts[p.Name]; ok {
				wantPrompts[p.Name] = true
			}
		}
		for name, seen := range wantPrompts {
			if !seen {
				t.Fatalf("missing prompt %q", name)
			}
		}

		promptCases := []struct {
			name       string
			args       map[string]string
			wantSubstr string
		}{
			{name: "vp_review_diagram", args: nil, wantSubstr: "vp_get_active_diagram"},
			{name: "vp_review_diagram", args: map[string]string{"diagram_id": targetDiagramID}, wantSubstr: targetDiagramID},
			{name: "vp_bpmn_to_spec", args: nil, wantSubstr: "vp_get_traceability"},
			{name: "vp_bpmn_to_spec", args: map[string]string{"diagram_id": targetDiagramID}, wantSubstr: targetDiagramID},
			{name: "vp_domain_consistency_check", args: nil, wantSubstr: "vp_find_orphan_elements"},
			{name: "vp_domain_consistency_check", args: map[string]string{"root_element_id": targetElementID}, wantSubstr: targetElementID},
		}

		for _, tc := range promptCases {
			res, err := session.GetPrompt(ctx, &mcp.GetPromptParams{
				Name:      tc.name,
				Arguments: tc.args,
			})
			if err != nil {
				t.Fatalf("GetPrompt(%q, %v) failed: %v", tc.name, tc.args, err)
			}
			if len(res.Messages) == 0 {
				t.Fatalf("GetPrompt(%q, %v) returned 0 messages", tc.name, tc.args)
			}
			txt, ok := res.Messages[0].Content.(*mcp.TextContent)
			if !ok || strings.TrimSpace(txt.Text) == "" {
				t.Fatalf("GetPrompt(%q, %v) returned empty content", tc.name, tc.args)
			}
			if !strings.Contains(txt.Text, tc.wantSubstr) {
				t.Fatalf("GetPrompt(%q, %v) missing %q", tc.name, tc.args, tc.wantSubstr)
			}
		}
	}

	t.Run("default_mode", func(t *testing.T) {
		session, cleanup := connectStdioSession(t)
		defer cleanup()
		verifySurface(t, session, false)
	})

	t.Run("read_only_mode", func(t *testing.T) {
		session, cleanup := connectStdioSessionWithArgs(t, "--read-only")
		defer cleanup()
		verifySurface(t, session, true)
	})
}
