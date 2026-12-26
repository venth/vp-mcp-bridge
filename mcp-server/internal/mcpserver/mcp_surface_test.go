package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestServerRegistersResourcesAndTemplates(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	for _, readOnly := range []bool{false, true} {
		mode := "default"
		if readOnly {
			mode = "read-only"
		}
		t.Run(mode, func(t *testing.T) {
			session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: readOnly})
			defer cleanup()

			resList, err := session.ListResources(context.Background(), nil)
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
					t.Errorf("unexpected static resource URI %q", r.URI)
					continue
				}
				seenStatic[r.URI] = true
				if r.MIMEType != wantMIME {
					t.Errorf("resource %q MIMEType=%q, want %q", r.URI, r.MIMEType, wantMIME)
				}
				if strings.TrimSpace(r.Description) == "" {
					t.Errorf("resource %q must have a non-empty description", r.URI)
				}
			}
			for uri := range wantStatic {
				if !seenStatic[uri] {
					t.Errorf("expected static resource %q to be registered", uri)
				}
			}

			tmplList, err := session.ListResourceTemplates(context.Background(), nil)
			if err != nil {
				t.Fatalf("ListResourceTemplates failed: %v", err)
			}

			wantTemplates := map[string]bool{
				"vp://diagrams/{id}": false,
				"vp://elements/{id}": false,
			}
			for _, tmpl := range tmplList.ResourceTemplates {
				if _, ok := wantTemplates[tmpl.URITemplate]; !ok {
					t.Errorf("unexpected resource template %q", tmpl.URITemplate)
					continue
				}
				wantTemplates[tmpl.URITemplate] = true
				if tmpl.MIMEType != "application/json" {
					t.Errorf("resource template %q MIMEType=%q, want application/json", tmpl.URITemplate, tmpl.MIMEType)
				}
				if strings.TrimSpace(tmpl.Description) == "" {
					t.Errorf("resource template %q must have a non-empty description", tmpl.URITemplate)
				}
			}
			for uri, seen := range wantTemplates {
				if !seen {
					t.Errorf("expected resource template %q to be registered", uri)
				}
			}
		})
	}
}

func TestReadStaticAndTemplateResources(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodGet && r.URL.Path == "/project":
			_, _ = w.Write([]byte(`{"project_name":"OrderApp","has_project_file":true,"project_file_name":"order.vpp","dirty":false,"diagram_count":2,"diagram_counts_by_type":{"ClassDiagram":1,"BusinessProcessDiagram":1},"model_element_count":42,"vp_edition":"Visual Paradigm Enterprise"}`))
		case r.Method == http.MethodGet && r.URL.Path == "/diagrams":
			_, _ = w.Write([]byte(`[{"id":"diag-1","name":"Domain Model","type":"ClassDiagram"},{"id":"diag-2","name":"Order Process","type":"BusinessProcessDiagram"}]`))
		case r.Method == http.MethodGet && r.URL.Path == "/diagrams/active":
			_, _ = w.Write([]byte(`{"id":"diag-1","name":"Domain Model","type":"ClassDiagram","nodes":[{"id":"sh-1","modelElementId":"el-1","name":"Order","modelType":"Class"}],"edges":[]}`))
		case r.Method == http.MethodGet && r.URL.Path == "/packages":
			_, _ = w.Write([]byte(`{"root_element_id":"","max_depth":5,"truncated":false,"packages":[{"id":"pkg-1","name":"Domain","model_type":"Package","child_element_count":3,"children":[]}]}`))
		case r.Method == http.MethodGet && r.URL.Path == "/diagrams/diag-1":
			_, _ = w.Write([]byte(`{"id":"diag-1","name":"Domain Model","type":"ClassDiagram","nodes":[{"id":"sh-1","modelElementId":"el-1","name":"Order","modelType":"Class"}],"edges":[]}`))
		case r.Method == http.MethodGet && r.URL.Path == "/elements/el-1":
			q := r.URL.Query()
			if q.Get("includeChildren") != "true" || q.Get("includeRelationships") != "true" || q.Get("includeDiagrams") != "true" || q.Get("includeTaggedValues") != "true" || q.Get("includeScenarios") != "true" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"error":"Bad Request","message":"expected all include flags true"}`))
				return
			}
			_, _ = w.Write([]byte(`{"id":"el-1","name":"Order","modelType":"Class","diagrams":[{"id":"diag-1","name":"Domain Model","type":"ClassDiagram"}],"subDiagrams":[{"id":"diag-2","name":"Order Process","type":"BusinessProcessDiagram"}],"traceability":{"upstream":[{"kind":"transit","element_id":"uc-1","element_name":"Place Order","element_type":"UseCase"}],"downstream":[{"kind":"trace","element_id":"task-1","element_name":"Validate Order","element_type":"BPTask"}]}}`))
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"unexpected path ` + r.URL.Path + `"}`))
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()

	readJSON := func(uri string) string {
		t.Helper()
		res, err := session.ReadResource(context.Background(), &mcp.ReadResourceParams{URI: uri})
		if err != nil {
			t.Fatalf("ReadResource(%q) failed: %v", uri, err)
		}
		if len(res.Contents) != 1 {
			t.Fatalf("ReadResource(%q) returned %d contents, want 1", uri, len(res.Contents))
		}
		c := res.Contents[0]
		if c.URI != uri {
			t.Errorf("ReadResource(%q) content URI=%q, want %q", uri, c.URI, uri)
		}
		if c.MIMEType != "application/json" {
			t.Errorf("ReadResource(%q) MIMEType=%q, want application/json", uri, c.MIMEType)
		}
		if !json.Valid([]byte(c.Text)) {
			t.Fatalf("ReadResource(%q) returned invalid JSON: %s", uri, c.Text)
		}
		return c.Text
	}

	t.Run("vp://project", func(t *testing.T) {
		var info vpclient.ProjectInfo
		if err := json.Unmarshal([]byte(readJSON("vp://project")), &info); err != nil {
			t.Fatalf("unmarshal project info: %v", err)
		}
		if info.ProjectName != "OrderApp" || info.DiagramCount != 2 || info.ModelElementCount != 42 {
			t.Fatalf("unexpected project info: %+v", info)
		}
	})

	t.Run("vp://diagrams", func(t *testing.T) {
		var out mcpserver.ListDiagramsOutput
		if err := json.Unmarshal([]byte(readJSON("vp://diagrams")), &out); err != nil {
			t.Fatalf("unmarshal diagrams: %v", err)
		}
		if len(out.Diagrams) != 2 || out.Diagrams[0].ID != "diag-1" {
			t.Fatalf("unexpected diagrams: %+v", out.Diagrams)
		}
	})

	t.Run("vp://active-diagram", func(t *testing.T) {
		var graph vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(readJSON("vp://active-diagram")), &graph); err != nil {
			t.Fatalf("unmarshal active diagram: %v", err)
		}
		if graph.ID != "diag-1" || len(graph.Nodes) != 1 {
			t.Fatalf("unexpected active diagram: %+v", graph)
		}
	})

	t.Run("vp://packages", func(t *testing.T) {
		var pkgs vpclient.PackageList
		if err := json.Unmarshal([]byte(readJSON("vp://packages")), &pkgs); err != nil {
			t.Fatalf("unmarshal packages: %v", err)
		}
		if len(pkgs.Packages) != 1 || pkgs.Packages[0].ID != "pkg-1" {
			t.Fatalf("unexpected packages: %+v", pkgs)
		}
	})

	t.Run("vp://diagrams/{id}", func(t *testing.T) {
		var graph vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(readJSON("vp://diagrams/diag-1")), &graph); err != nil {
			t.Fatalf("unmarshal diagram by id: %v", err)
		}
		if graph.ID != "diag-1" || graph.Name != "Domain Model" {
			t.Fatalf("unexpected diagram: %+v", graph)
		}
	})

	t.Run("vp://elements/{id}", func(t *testing.T) {
		var elem vpclient.ElementDetails
		if err := json.Unmarshal([]byte(readJSON("vp://elements/el-1")), &elem); err != nil {
			t.Fatalf("unmarshal element by id: %v", err)
		}
		if elem.ID != "el-1" || len(elem.Diagrams) != 1 || len(elem.SubDiagrams) != 1 || elem.Traceability == nil {
			t.Fatalf("unexpected element details: %+v", elem)
		}
		if len(elem.Traceability.Upstream) != 1 || len(elem.Traceability.Downstream) != 1 {
			t.Fatalf("unexpected traceability summary: %+v", elem.Traceability)
		}
	})
}

func TestReadResourceErrorsAndInvalidTemplateIDs(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/diagrams/active":
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"No active diagram is open"}`))
		case "/diagrams/conflict-id":
			w.WriteHeader(http.StatusConflict)
			_, _ = w.Write([]byte(`{"error":"Conflict","message":"Diagram is locked"}`))
		case "/elements/boom-id":
			w.WriteHeader(http.StatusInternalServerError)
			_, _ = w.Write([]byte(`{"error":"Internal Server Error","message":"EDT failure"}`))
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"Resource not found"}`))
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	tests := []struct {
		name        string
		uri         string
		wantSubstr  string
		allowAnyErr bool
	}{
		{
			name:       "active diagram 404 propagates cleanly",
			uri:        "vp://active-diagram",
			wantSubstr: "404",
		},
		{
			name:       "diagram 409 propagates cleanly",
			uri:        "vp://diagrams/conflict-id",
			wantSubstr: "409",
		},
		{
			name:       "element 500 propagates cleanly",
			uri:        "vp://elements/boom-id",
			wantSubstr: "500",
		},
		{
			name:        "empty diagram id rejected",
			uri:         "vp://diagrams/",
			allowAnyErr: true,
		},
		{
			name:       "blank diagram id rejected",
			uri:        "vp://diagrams/%20%20",
			wantSubstr: "must not be empty",
		},
		{
			name:        "empty element id rejected",
			uri:         "vp://elements/",
			allowAnyErr: true,
		},
		{
			name:       "blank element id rejected",
			uri:        "vp://elements/%20",
			wantSubstr: "must not be empty",
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			_, err := session.ReadResource(context.Background(), &mcp.ReadResourceParams{URI: tc.uri})
			if err == nil {
				t.Fatalf("ReadResource(%q) expected error, got nil", tc.uri)
			}
			if !tc.allowAnyErr && !strings.Contains(err.Error(), tc.wantSubstr) {
				t.Fatalf("ReadResource(%q) error = %q, want substring %q", tc.uri, err.Error(), tc.wantSubstr)
			}
		})
	}
}

func TestServerRegistersAndRendersPrompts(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	for _, readOnly := range []bool{false, true} {
		mode := "default"
		if readOnly {
			mode = "read-only"
		}
		t.Run(mode, func(t *testing.T) {
			session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: readOnly})
			defer cleanup()

			listRes, err := session.ListPrompts(context.Background(), nil)
			if err != nil {
				t.Fatalf("ListPrompts failed: %v", err)
			}

			wantPrompts := map[string]string{
				"vp_review_diagram":           "diagram_id",
				"vp_bpmn_to_spec":             "diagram_id",
				"vp_domain_consistency_check": "root_element_id",
			}
			seen := make(map[string]bool, len(wantPrompts))
			for _, p := range listRes.Prompts {
				wantArg, ok := wantPrompts[p.Name]
				if !ok {
					t.Errorf("unexpected prompt registered: %q", p.Name)
					continue
				}
				seen[p.Name] = true
				if strings.TrimSpace(p.Description) == "" {
					t.Errorf("prompt %q must have non-empty description", p.Name)
				}
				if len(p.Arguments) != 1 || p.Arguments[0].Name != wantArg || p.Arguments[0].Required {
					t.Errorf("prompt %q arguments = %+v, want single optional arg %q", p.Name, p.Arguments, wantArg)
				}
			}
			for name := range wantPrompts {
				if !seen[name] {
					t.Errorf("expected prompt %q to be registered", name)
				}
			}

			assertPrompt := func(name string, args map[string]string, mustContain []string) {
				t.Helper()
				res, err := session.GetPrompt(context.Background(), &mcp.GetPromptParams{
					Name:      name,
					Arguments: args,
				})
				if err != nil {
					t.Fatalf("GetPrompt(%q, %v) failed: %v", name, args, err)
				}
				if len(res.Messages) == 0 {
					t.Fatalf("GetPrompt(%q, %v) returned no messages", name, args)
				}
				tc, ok := res.Messages[0].Content.(*mcp.TextContent)
				if !ok || strings.TrimSpace(tc.Text) == "" {
					t.Fatalf("GetPrompt(%q, %v) expected non-empty TextContent, got %T", name, args, res.Messages[0].Content)
				}
				for _, substr := range mustContain {
					if !strings.Contains(tc.Text, substr) {
						t.Errorf("GetPrompt(%q, %v) text missing %q:\n%s", name, args, substr, tc.Text)
					}
				}
				// Ensure prompts never suggest write tools.
				for _, forbidden := range []string{"vp_create_", "vp_update_", "vp_delete_", "vp_batch_mutate", "vp_save_project", "vp_layout_diagram"} {
					if strings.Contains(tc.Text, forbidden) {
						t.Errorf("GetPrompt(%q, %v) must stay read-only, found %q", name, args, forbidden)
					}
				}
			}

			assertPrompt("vp_review_diagram", nil, []string{"vp_get_active_diagram", "vp_validate_diagram", "vp_get_element", "vp_export_diagram_image", "Why It Violates"})
			assertPrompt("vp_review_diagram", map[string]string{"diagram_id": "diag-123"}, []string{"vp_validate_diagram", "vp_get_diagram", "diag-123", "vp_get_element", "vp_export_diagram_image"})

			assertPrompt("vp_bpmn_to_spec", nil, []string{"vp_get_active_diagram", "vp_get_element", "vp_get_traceability", "Pools", "Gateways", "Message Flows"})
			assertPrompt("vp_bpmn_to_spec", map[string]string{"diagram_id": "bpmn-42"}, []string{"vp_get_diagram", "bpmn-42", "vp_get_traceability"})

			assertPrompt("vp_domain_consistency_check", nil, []string{"vp_get_project_info", "vp_list_packages", "vp_get_model_tree", "vp_find_orphan_elements", "vp_get_traceability"})
			assertPrompt("vp_domain_consistency_check", map[string]string{"root_element_id": "pkg-root"}, []string{"pkg-root", "vp_get_project_info", "vp_list_packages", "vp_get_model_tree", "vp_find_orphan_elements", "vp_get_traceability"})
		})
	}
}

func TestReadStaticGuideResourcesWithoutHTTPCalls(t *testing.T) {
	var httpCalls atomic.Int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		httpCalls.Add(1)
		t.Errorf("unexpected HTTP request %s %s", r.Method, r.URL.Path)
		http.Error(w, "unexpected call", http.StatusInternalServerError)
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	guides := []struct {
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

	for _, readOnly := range []bool{false, true} {
		mode := "default"
		if readOnly {
			mode = "read-only"
		}
		t.Run(mode, func(t *testing.T) {
			session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: readOnly})
			defer cleanup()

			for _, g := range guides {
				res, err := session.ReadResource(context.Background(), &mcp.ReadResourceParams{URI: g.uri})
				if err != nil {
					t.Fatalf("ReadResource(%q) failed: %v", g.uri, err)
				}
				if len(res.Contents) != 1 {
					t.Fatalf("ReadResource(%q) returned %d contents, want 1", g.uri, len(res.Contents))
				}
				c := res.Contents[0]
				if c.URI != g.uri {
					t.Errorf("ReadResource(%q) content URI=%q, want %q", g.uri, c.URI, g.uri)
				}
				if c.MIMEType != "text/markdown" {
					t.Errorf("ReadResource(%q) MIMEType=%q, want text/markdown", g.uri, c.MIMEType)
				}
				if strings.TrimSpace(c.Text) == "" {
					t.Fatalf("ReadResource(%q) returned empty markdown", g.uri)
				}
				for _, anchor := range g.anchors {
					if !strings.Contains(c.Text, anchor) {
						t.Errorf("guide %q missing expected anchor %q", g.uri, anchor)
					}
				}
			}
		})
	}

	if got := httpCalls.Load(); got != 0 {
		t.Fatalf("expected 0 HTTP calls when reading vp://guides/* resources, got %d", got)
	}
}

func TestReadOnlyModePreservesResourcesPromptsAndReadToolsOnly(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()

	tools, err := session.ListTools(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	if len(tools.Tools) != 13 {
		t.Fatalf("read-only mode exposed %d tools, want 13", len(tools.Tools))
	}

	resources, err := session.ListResources(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListResources failed: %v", err)
	}
	if len(resources.Resources) != 8 {
		t.Fatalf("read-only mode exposed %d static resources, want 8", len(resources.Resources))
	}

	for _, uri := range []string{"vp://guides/bpmn", "vp://guides/uml", "vp://guides/requirements", "vp://guides/batch-and-layout"} {
		res, err := session.ReadResource(context.Background(), &mcp.ReadResourceParams{URI: uri})
		if err != nil {
			t.Fatalf("read-only ReadResource(%q) failed: %v", uri, err)
		}
		if len(res.Contents) != 1 || res.Contents[0].MIMEType != "text/markdown" {
			t.Fatalf("read-only ReadResource(%q) returned unexpected contents: %+v", uri, res.Contents)
		}
	}

	templates, err := session.ListResourceTemplates(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListResourceTemplates failed: %v", err)
	}
	if len(templates.ResourceTemplates) != 2 {
		t.Fatalf("read-only mode exposed %d resource templates, want 2", len(templates.ResourceTemplates))
	}

	prompts, err := session.ListPrompts(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListPrompts failed: %v", err)
	}
	if len(prompts.Prompts) != 3 {
		t.Fatalf("read-only mode exposed %d prompts, want 3", len(prompts.Prompts))
	}
}

func TestUMLGuideAndSchemaMatchValidationRules(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	t.Run("vp://guides/uml matches Java visibility and type clearing rules", func(t *testing.T) {
		res, err := session.ReadResource(context.Background(), &mcp.ReadResourceParams{URI: "vp://guides/uml"})
		if err != nil {
			t.Fatalf("ReadResource(vp://guides/uml) failed: %v", err)
		}
		if len(res.Contents) != 1 {
			t.Fatalf("expected 1 content item, got %d", len(res.Contents))
		}
		text := res.Contents[0].Text

		if strings.Contains(text, "`unspecified`") {
			t.Errorf("vp://guides/uml must not list `unspecified` as a valid visibility enum value")
		}
		if !strings.Contains(text, "`type: \"\"`") {
			t.Errorf("vp://guides/uml must explicitly document clearing Attribute type via `type: \"\"`")
		}
		if !strings.Contains(text, "`return_type: \"\"`") {
			t.Errorf("vp://guides/uml must explicitly document clearing Operation return type via `return_type: \"\"`")
		}
		if strings.Contains(text, "`type` / `type_id` (mutually exclusive): textual type name or classifier element ID; `\"\"` clears on update") {
			t.Errorf("vp://guides/uml must not imply `type_id: \"\"` clears Attribute type")
		}
		if strings.Contains(text, "`return_type` / `return_type_id` (mutually exclusive); `\"\"` clears on update") {
			t.Errorf("vp://guides/uml must not imply `return_type_id: \"\"` clears Operation return type")
		}
	})

	t.Run("tools/list schema descriptions do not claim type_id or return_type_id clears with empty string", func(t *testing.T) {
		list, err := session.ListTools(context.Background(), nil)
		if err != nil {
			t.Fatalf("ListTools failed: %v", err)
		}

		checkedTools := map[string]bool{
			"vp_create_element": false,
			"vp_update_element": false,
		}

		for _, tool := range list.Tools {
			if _, ok := checkedTools[tool.Name]; !ok {
				continue
			}
			checkedTools[tool.Name] = true

			raw, err := json.Marshal(tool.InputSchema)
			if err != nil {
				t.Fatalf("marshal InputSchema for %s: %v", tool.Name, err)
			}
			var schema map[string]any
			if err := json.Unmarshal(raw, &schema); err != nil {
				t.Fatalf("unmarshal InputSchema for %s: %v", tool.Name, err)
			}

			propDesc := func(subObj, field string) string {
				t.Helper()
				props, ok := schema["properties"].(map[string]any)
				if !ok {
					t.Fatalf("%s schema missing properties", tool.Name)
				}
				sub, ok := props[subObj].(map[string]any)
				if !ok {
					t.Fatalf("%s schema missing %q sub-object", tool.Name, subObj)
				}
				subProps, ok := sub["properties"].(map[string]any)
				if !ok {
					t.Fatalf("%s schema %q missing properties", tool.Name, subObj)
				}
				f, ok := subProps[field].(map[string]any)
				if !ok {
					t.Fatalf("%s schema %q missing field %q", tool.Name, subObj, field)
				}
				desc, _ := f["description"].(string)
				return desc
			}

			if desc := propDesc("attribute", "type_id"); strings.Contains(desc, `"" clears`) {
				t.Errorf("%s attribute.type_id description must not claim `\"\" clears`, got %q", tool.Name, desc)
			}
			if desc := propDesc("attribute", "type"); !strings.Contains(desc, `"" clears`) {
				t.Errorf("%s attribute.type description should retain `\"\" clears`, got %q", tool.Name, desc)
			}
			if desc := propDesc("operation", "return_type_id"); strings.Contains(desc, `"" clears`) {
				t.Errorf("%s operation.return_type_id description must not claim `\"\" clears`, got %q", tool.Name, desc)
			}
			if desc := propDesc("operation", "return_type"); !strings.Contains(desc, `"" clears`) {
				t.Errorf("%s operation.return_type description should retain `\"\" clears`, got %q", tool.Name, desc)
			}
		}

		for name, seen := range checkedTools {
			if !seen {
				t.Errorf("expected tool %q to be present in tools/list", name)
			}
		}
	})
}
