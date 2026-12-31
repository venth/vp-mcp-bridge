package mcpserver_test

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func connectInMemoryWithOptions(t *testing.T, client *vpclient.Client, opts mcpserver.Options) (*mcp.ClientSession, func()) {
	t.Helper()
	ctx := context.Background()

	srv := mcpserver.New(client, "test", opts)
	serverTransport, clientTransport := mcp.NewInMemoryTransports()

	serverSession, err := srv.Connect(ctx, serverTransport, nil)
	if err != nil {
		t.Fatalf("server Connect failed: %v", err)
	}

	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "test-client", Version: "1.0.0"}, nil)
	clientSession, err := mcpClient.Connect(ctx, clientTransport, nil)
	if err != nil {
		_ = serverSession.Close()
		t.Fatalf("client Connect failed: %v", err)
	}

	cleanup := func() {
		_ = clientSession.Close()
		_ = serverSession.Close()
	}
	return clientSession, cleanup
}

func connectInMemory(t *testing.T, client *vpclient.Client) (*mcp.ClientSession, func()) {
	t.Helper()
	return connectInMemoryWithOptions(t, client, mcpserver.Options{})
}

func extractText(t *testing.T, res *mcp.CallToolResult) string {
	t.Helper()
	if len(res.Content) == 0 {
		t.Fatalf("expected non-empty CallToolResult.Content")
	}
	tc, ok := res.Content[0].(*mcp.TextContent)
	if !ok {
		t.Fatalf("expected *mcp.TextContent, got %T", res.Content[0])
	}
	return tc.Text
}

func TestServerRegistersReadOnlyTools(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()

	listRes, err := session.ListTools(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}

	expected := map[string]bool{
		"vp_health":               false,
		"vp_get_project_info":     false,
		"vp_list_packages":        false,
		"vp_get_model_tree":       false,
		"vp_find_orphan_elements": false,
		"vp_get_traceability":     false,
		"vp_list_diagrams":        false,
		"vp_get_active_diagram":   false,
		"vp_get_diagram":          false,
		"vp_get_element":          false,
		"vp_search_elements":      false,
		"vp_export_diagram_image": false,
		"vp_validate_diagram":     false,
	}

	descriptions := make(map[string]string, len(expected))
	for _, tool := range listRes.Tools {
		if _, ok := expected[tool.Name]; !ok {
			t.Errorf("unexpected tool registered in read-only mode: %q", tool.Name)
			continue
		}
		expected[tool.Name] = true
		descriptions[tool.Name] = tool.Description
		if tool.Annotations == nil || !tool.Annotations.ReadOnlyHint {
			t.Errorf("tool %q must set ReadOnlyHint=true", tool.Name)
		}
		if strings.TrimSpace(tool.Description) == "" {
			t.Errorf("tool %q must have a non-empty description", tool.Name)
		}
	}

	for name, seen := range expected {
		if !seen {
			t.Errorf("expected tool %q to be registered", name)
		}
	}

	if desc := descriptions["vp_get_diagram"]; !strings.Contains(desc, "InteractionDiagram") {
		t.Errorf("vp_get_diagram description should mention InteractionDiagram chronological ordering, got: %q", desc)
	}
	if desc := strings.ToLower(descriptions["vp_get_active_diagram"]); !strings.Contains(desc, "active") && !strings.Contains(desc, "current") {
		t.Errorf("vp_get_active_diagram description should guide using it for the current/active diagram, got: %q", descriptions["vp_get_active_diagram"])
	}
	if desc := strings.ToLower(descriptions["vp_get_element"]); !strings.Contains(desc, "impact") || !strings.Contains(desc, "sub-diagram") {
		t.Errorf("vp_get_element description should mention impact analysis and sub-diagrams, got: %q", descriptions["vp_get_element"])
	}
	if desc := strings.ToLower(descriptions["vp_search_elements"]); !strings.Contains(desc, "repository") || !strings.Contains(desc, "search") {
		t.Errorf("vp_search_elements description should mention searching the repository, got: %q", descriptions["vp_search_elements"])
	}
}

func TestServerRegistersWriteToolsByDefault(t *testing.T) {
	vpClient, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	listRes, err := session.ListTools(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}

	type wantWriteMeta struct {
		destructive bool
		idempotent  bool
	}
	expectedWrite := map[string]wantWriteMeta{
		"vp_update_element":           {destructive: false, idempotent: true},
		"vp_create_element":           {destructive: false, idempotent: false},
		"vp_add_node_to_diagram":      {destructive: false, idempotent: false},
		"vp_create_relationship":      {destructive: false, idempotent: false},
		"vp_create_combined_fragment": {destructive: false, idempotent: false},
		"vp_remove_diagram_element":   {destructive: false, idempotent: true},
		"vp_delete_element":           {destructive: true, idempotent: true},
		"vp_delete_diagram":           {destructive: true, idempotent: true},
		"vp_create_diagram":           {destructive: false, idempotent: false},
		"vp_link_subdiagram":          {destructive: false, idempotent: true},
		"vp_update_diagram_element":   {destructive: false, idempotent: true},
		"vp_layout_diagram":           {destructive: false, idempotent: true},
		"vp_save_project":             {destructive: false, idempotent: true},
		"vp_create_traceability_link": {destructive: false, idempotent: true},
		"vp_delete_traceability_link": {destructive: false, idempotent: true},
		"vp_batch_mutate":             {destructive: false, idempotent: false},
	}

	seenWrite := make(map[string]bool, len(expectedWrite))
	for _, tool := range listRes.Tools {
		meta, isWrite := expectedWrite[tool.Name]
		if !isWrite {
			continue
		}
		seenWrite[tool.Name] = true
		if tool.Annotations == nil {
			t.Errorf("write tool %q must set Annotations", tool.Name)
			continue
		}
		if tool.Annotations.ReadOnlyHint {
			t.Errorf("write tool %q must set ReadOnlyHint=false", tool.Name)
		}
		if tool.Annotations.DestructiveHint == nil || *tool.Annotations.DestructiveHint != meta.destructive {
			t.Errorf("write tool %q DestructiveHint=%v, want %v", tool.Name, tool.Annotations.DestructiveHint, meta.destructive)
		}
		if tool.Annotations.IdempotentHint != meta.idempotent {
			t.Errorf("write tool %q IdempotentHint=%v, want %v", tool.Name, tool.Annotations.IdempotentHint, meta.idempotent)
		}
		if strings.TrimSpace(tool.Description) == "" {
			t.Errorf("write tool %q must have a non-empty description", tool.Name)
		}
	}

	for name := range expectedWrite {
		if !seenWrite[name] {
			t.Errorf("expected write tool %q to be registered", name)
		}
	}
	if len(listRes.Tools) != 29 {
		t.Errorf("got %d total tools, want 29 (13 read + 16 write)", len(listRes.Tools))
	}
}

func TestServerReadOnlyModeBlocksWriteToolsAndAllowsReadTools(t *testing.T) {
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.URL.Path == "/health" {
			_, _ = w.Write([]byte(`{"status":"ok","projectLoaded":true,"projectName":"Core"}`))
			return
		}
		w.WriteHeader(http.StatusInternalServerError)
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()
	ctx := context.Background()

	listRes, err := session.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	writeTools := map[string]bool{
		"vp_update_element":           true,
		"vp_create_element":           true,
		"vp_add_node_to_diagram":      true,
		"vp_create_relationship":      true,
		"vp_create_combined_fragment": true,
		"vp_remove_diagram_element":   true,
		"vp_delete_element":           true,
		"vp_delete_diagram":           true,
		"vp_create_diagram":           true,
		"vp_link_subdiagram":          true,
		"vp_update_diagram_element":   true,
		"vp_layout_diagram":           true,
		"vp_save_project":             true,
		"vp_create_traceability_link": true,
		"vp_delete_traceability_link": true,
		"vp_batch_mutate":             true,
	}
	sawExport := false
	for _, tool := range listRes.Tools {
		if writeTools[tool.Name] {
			t.Fatalf("write tool %q must not be registered in read-only mode", tool.Name)
		}
		if tool.Name == "vp_export_diagram_image" {
			sawExport = true
		}
	}
	if !sawExport {
		t.Fatalf("read-only tool vp_export_diagram_image must be registered in read-only mode")
	}

	// Read tool vp_health still works.
	res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
	if err != nil || res.IsError {
		t.Fatalf("vp_health failed in read-only mode: err=%v isError=%v", err, res.IsError)
	}

	// Calling a write tool must fail since it is not registered.
	_, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_delete_element",
		Arguments: map[string]any{"element_id": "elem-1", "confirm": true},
	})
	if err == nil {
		t.Fatalf("expected error calling unregistered write tool in read-only mode, got nil")
	}
	_, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_delete_diagram",
		Arguments: map[string]any{"diagram_id": "diag-1", "confirm": true},
	})
	if err == nil {
		t.Fatalf("expected error calling unregistered vp_delete_diagram in read-only mode, got nil")
	}
	_, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_combined_fragment",
		Arguments: map[string]any{
			"diagram_id": "seq-1",
			"operator":   "alt",
			"operands":   []map[string]any{{"guard": "[ok]"}},
		},
	})
	if err == nil {
		t.Fatalf("expected error calling unregistered vp_create_combined_fragment in read-only mode, got nil")
	}
}

func TestServerToolCallsEndToEnd(t *testing.T) {
	var lastDiagramQuery string
	var lastActiveDiagramQuery string
	var lastElementQuery string
	var lastSearchQuery string
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/health":
			_, _ = w.Write([]byte(`{"status":"ok","projectLoaded":true,"projectName":"Core"}`))
		case "/diagrams":
			_, _ = w.Write([]byte(`[{"id":"d1","name":"Overview","type":"ClassDiagram"}]`))
		case "/diagrams/active":
			lastActiveDiagramQuery = r.URL.RawQuery
			if r.URL.Query().Get("includeBounds") == "true" && r.URL.Query().Get("includeDocs") == "true" {
				_, _ = w.Write([]byte(`{
					"id":"d-active","name":"Checkout","type":"InteractionDiagram","documentation":"Active doc",
					"nodes":[{"id":"n1","modelElementId":"m1","name":"alt","shapeType":"CombinedFragment","modelType":"CombinedFragment","parentId":"","stereotypes":[],"documentation":"Fragment doc","bounds":{"x":1,"y":2,"width":100,"height":50},"operator":"alt","guard":"[ok]"}],
					"edges":[]
				}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"d-active","name":"Checkout","type":"InteractionDiagram","documentation":"",
				"nodes":[{"id":"n1","modelElementId":"m1","name":"alt","shapeType":"CombinedFragment","modelType":"CombinedFragment","parentId":"","stereotypes":[],"operator":"alt","guard":"[ok]"}],
				"edges":[]
			}`))
		case "/diagrams/d1":
			lastDiagramQuery = r.URL.RawQuery
			if r.URL.Query().Get("includeBounds") == "true" && r.URL.Query().Get("includeDocs") == "true" {
				_, _ = w.Write([]byte(`{
					"id":"d1","name":"Overview","type":"ClassDiagram","documentation":"Doc",
					"nodes":[{"id":"n1","modelElementId":"m1","name":"User","shapeType":"Class","modelType":"Class","parentId":"","stereotypes":[],"documentation":"User doc","bounds":{"x":1,"y":2,"width":100,"height":50}}],
					"edges":[]
				}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"d1","name":"Overview","type":"ClassDiagram","documentation":"",
				"nodes":[{"id":"n1","modelElementId":"m1","name":"User","shapeType":"Class","modelType":"Class","parentId":"","stereotypes":[],"classifierId":"cls-user","subDiagramIds":["sub-1"]}],
				"edges":[]
			}`))
		case "/elements/search":
			lastSearchQuery = r.URL.RawQuery
			_, _ = w.Write([]byte(`{
				"items":[{"id":"m1","name":"User","modelType":"Class","parentId":"pkg1","stereotypes":["entity"]}],
				"total":1,"offset":0,"limit":20,"hasMore":false
			}`))
		case "/elements/m1":
			lastElementQuery = r.URL.RawQuery
			resp := map[string]any{
				"id":            "m1",
				"name":          "User",
				"modelType":     "Class",
				"parentId":      "pkg1",
				"childIds":      []string{"attr1"},
				"stereotypes":   []string{"entity"},
				"documentation": "User model",
				"classifierId":  "cls-user",
			}
			if r.URL.Query().Get("includeChildren") == "true" {
				resp["children"] = []map[string]any{
					{"id": "attr1", "name": "email : String", "modelType": "Attribute", "stereotypes": []string{"id"}, "classifierId": "cls-string"},
				}
				resp["childrenTruncated"] = true
			}
			if r.URL.Query().Get("includeRelationships") == "true" {
				resp["relationships"] = []map[string]any{
					{"id": "rel-1", "modelType": "Dependency", "name": "uses", "direction": "OUTGOING", "otherEndId": "m2", "otherEndName": "AuthService", "otherEndModelType": "Class"},
				}
				resp["relationshipsTruncated"] = false
			}
			if r.URL.Query().Get("includeDiagrams") == "true" {
				resp["diagrams"] = []map[string]any{
					{"id": "d1", "name": "Overview", "type": "ClassDiagram"},
				}
				resp["subDiagrams"] = []map[string]any{
					{"id": "sub-1", "name": "User Flow", "type": "ActivityDiagram"},
				}
			}
			if r.URL.Query().Get("includeTaggedValues") == "true" {
				resp["taggedValues"] = []map[string]any{
					{"name": "owner", "value": "identity", "type": "string"},
				}
				resp["taggedValuesTruncated"] = true
			}
			if r.URL.Query().Get("includeScenarios") == "true" {
				resp["useCase"] = map[string]any{
					"preConditions": "Logged in",
					"scenarios": []map[string]any{
						{"id": "sc-1", "name": "Main", "steps": []map[string]any{{"id": "st-1", "text": "Step 1", "type": "NORMAL"}}},
					},
				}
			}
			_ = json.NewEncoder(w).Encode(resp)
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Not found"}`))
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	t.Run("vp_health", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
		if err != nil {
			t.Fatalf("CallTool vp_health failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		var out vpclient.HealthStatus
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal health failed: %v", err)
		}
		if out.Status != "ok" || !out.ProjectLoaded || out.ProjectName != "Core" {
			t.Fatalf("unexpected health output: %+v", out)
		}
	})

	t.Run("vp_list_diagrams", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
		if err != nil {
			t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		var out mcpserver.ListDiagramsOutput
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal list diagrams failed: %v", err)
		}
		if len(out.Diagrams) != 1 || out.Diagrams[0].ID != "d1" {
			t.Fatalf("unexpected diagrams output: %+v", out)
		}
	})

	t.Run("vp_get_diagram defaults", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_get_diagram",
			Arguments: map[string]any{"diagram_id": "d1"},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_diagram failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastDiagramQuery != "includeBounds=false&includeDocs=false" {
			t.Fatalf("got query %q, want %q", lastDiagramQuery, "includeBounds=false&includeDocs=false")
		}
		var out vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal diagram failed: %v", err)
		}
		if out.ID != "d1" || len(out.Nodes) != 1 || out.Nodes[0].Bounds != nil || out.Nodes[0].ClassifierID != "cls-user" || len(out.Nodes[0].SubDiagramIDs) != 1 || out.Nodes[0].SubDiagramIDs[0] != "sub-1" {
			t.Fatalf("unexpected diagram output: %+v", out)
		}
	})

	t.Run("vp_get_diagram with optional flags true", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_diagram",
			Arguments: map[string]any{
				"diagram_id":     "d1",
				"include_bounds": true,
				"include_docs":   true,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_diagram failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastDiagramQuery != "includeBounds=true&includeDocs=true" {
			t.Fatalf("got query %q, want %q", lastDiagramQuery, "includeBounds=true&includeDocs=true")
		}
		var out vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal diagram failed: %v", err)
		}
		if out.Nodes[0].Bounds == nil || out.Nodes[0].Documentation == nil {
			t.Fatalf("expected bounds and documentation when flags true, got: %+v", out.Nodes[0])
		}
	})

	t.Run("vp_get_active_diagram defaults", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_active_diagram",
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_active_diagram failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastActiveDiagramQuery != "includeBounds=false&includeDocs=false" {
			t.Fatalf("got query %q, want %q", lastActiveDiagramQuery, "includeBounds=false&includeDocs=false")
		}
		rawText := extractText(t, res)
		if strings.Contains(rawText, `"classifierId"`) {
			t.Fatalf("expected classifierId to be omitted when empty, got: %s", rawText)
		}
		var out vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(rawText), &out); err != nil {
			t.Fatalf("unmarshal active diagram failed: %v", err)
		}
		if out.ID != "d-active" || len(out.Nodes) != 1 || out.Nodes[0].Bounds != nil {
			t.Fatalf("unexpected active diagram output: %+v", out)
		}
		if out.Nodes[0].Operator == nil || *out.Nodes[0].Operator != "alt" {
			t.Fatalf("expected operator=alt, got: %+v", out.Nodes[0].Operator)
		}
		if out.Nodes[0].Guard == nil || *out.Nodes[0].Guard != "[ok]" {
			t.Fatalf("expected guard=[ok], got: %+v", out.Nodes[0].Guard)
		}
	})

	t.Run("vp_get_active_diagram with optional flags true", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_active_diagram",
			Arguments: map[string]any{
				"include_bounds": true,
				"include_docs":   true,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_active_diagram failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastActiveDiagramQuery != "includeBounds=true&includeDocs=true" {
			t.Fatalf("got query %q, want %q", lastActiveDiagramQuery, "includeBounds=true&includeDocs=true")
		}
		rawText := extractText(t, res)
		if strings.Contains(rawText, `"classifierId"`) {
			t.Fatalf("expected classifierId to be omitted when empty, got: %s", rawText)
		}
		var out vpclient.DiagramGraph
		if err := json.Unmarshal([]byte(rawText), &out); err != nil {
			t.Fatalf("unmarshal active diagram failed: %v", err)
		}
		if out.Nodes[0].Bounds == nil || out.Nodes[0].Documentation == nil {
			t.Fatalf("expected bounds and documentation when flags true, got: %+v", out.Nodes[0])
		}
	})

	t.Run("vp_get_element defaults all include flags to true", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_get_element",
			Arguments: map[string]any{"element_id": "m1"},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_element failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastElementQuery != "includeChildren=true&includeDiagrams=true&includeRelationships=true&includeScenarios=true&includeTaggedValues=true" {
			t.Fatalf("got query %q, want %q", lastElementQuery, "includeChildren=true&includeDiagrams=true&includeRelationships=true&includeScenarios=true&includeTaggedValues=true")
		}
		var out vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal element failed: %v", err)
		}
		if out.ID != "m1" || out.Documentation != "User model" || out.ClassifierID != "cls-user" {
			t.Fatalf("unexpected element output: %+v", out)
		}
		if len(out.Children) != 1 || out.Children[0].ID != "attr1" || out.Children[0].ClassifierID != "cls-string" || !out.ChildrenTruncated {
			t.Fatalf("expected children with classifierId and childrenTruncated=true, got: %+v", out)
		}
		if len(out.Relationships) != 1 || out.Relationships[0].ID != "rel-1" || out.Relationships[0].OtherEndName != "AuthService" {
			t.Fatalf("expected relationships, got: %+v", out.Relationships)
		}
		if len(out.Diagrams) != 1 || out.Diagrams[0].ID != "d1" {
			t.Fatalf("expected where-used diagrams, got: %+v", out.Diagrams)
		}
		if len(out.SubDiagrams) != 1 || out.SubDiagrams[0].ID != "sub-1" {
			t.Fatalf("expected subDiagrams, got: %+v", out.SubDiagrams)
		}
		if len(out.TaggedValues) != 1 || out.TaggedValues[0].Name != "owner" || !out.TaggedValuesTruncated {
			t.Fatalf("expected taggedValues and taggedValuesTruncated=true, got: %+v", out)
		}
		if out.UseCase == nil || out.UseCase.PreConditions != "Logged in" || len(out.UseCase.Scenarios) != 1 {
			t.Fatalf("expected useCase details, got: %+v", out.UseCase)
		}
	})

	t.Run("vp_get_element with optional flags false", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_get_element",
			Arguments: map[string]any{
				"element_id":            "m1",
				"include_children":      false,
				"include_relationships": false,
				"include_diagrams":      false,
				"include_tagged_values": false,
				"include_scenarios":     false,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_get_element failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastElementQuery != "" {
			t.Fatalf("got query %q, want empty", lastElementQuery)
		}
		var out vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal element failed: %v", err)
		}
		if out.Children != nil || out.ChildrenTruncated || out.Relationships != nil || out.Diagrams != nil || out.SubDiagrams != nil || out.TaggedValues != nil || out.TaggedValuesTruncated || out.UseCase != nil {
			t.Fatalf("expected optional fields omitted when flags false, got: %+v", out)
		}
	})

	t.Run("vp_search_elements with filters and pagination", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_search_elements",
			Arguments: map[string]any{
				"q":          "User",
				"model_type": "Class",
				"stereotype": "entity",
				"limit":      20,
				"offset":     0,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_search_elements failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %s", extractText(t, res))
		}
		if lastSearchQuery != "limit=20&modelType=Class&q=User&stereotype=entity" {
			t.Fatalf("got search query %q, want %q", lastSearchQuery, "limit=20&modelType=Class&q=User&stereotype=entity")
		}
		var out vpclient.ElementSearchResult
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal search result failed: %v", err)
		}
		if out.Total != 1 || out.Limit != 20 || len(out.Items) != 1 || out.Items[0].ID != "m1" {
			t.Fatalf("unexpected search output: %+v", out)
		}
	})
}

func TestServerToolErrorsDoNotCrashSession(t *testing.T) {
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/diagrams/active":
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"No active diagram is open"}`))
		case "/diagrams/missing":
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Diagram not found: missing"}`))
		case "/elements/search":
			w.WriteHeader(http.StatusBadRequest)
			_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"Query parameter 'limit' must be between 1 and 200"}`))
		case "/elements/busy":
			w.WriteHeader(http.StatusServiceUnavailable)
			_, _ = w.Write([]byte(`{"status":503,"error":"Service Unavailable","message":"Visual Paradigm EDT is unavailable"}`))
		case "/health":
			_, _ = w.Write([]byte(`{"status":"ok","projectLoaded":true,"projectName":"Core"}`))
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	resNoActive, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_active_diagram",
	})
	if err != nil {
		t.Fatalf("expected tool error result, not protocol error: %v", err)
	}
	if !resNoActive.IsError || !strings.Contains(extractText(t, resNoActive), "No active diagram is open") {
		t.Fatalf("unexpected active diagram 404 result: IsError=%v text=%q", resNoActive.IsError, extractText(t, resNoActive))
	}

	res404, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_diagram",
		Arguments: map[string]any{"diagram_id": "missing"},
	})
	if err != nil {
		t.Fatalf("expected tool error result, not protocol error: %v", err)
	}
	if !res404.IsError || !strings.Contains(extractText(t, res404), "Diagram not found: missing") {
		t.Fatalf("unexpected 404 tool result: IsError=%v text=%q", res404.IsError, extractText(t, res404))
	}

	res503, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: map[string]any{"element_id": "busy"},
	})
	if err != nil {
		t.Fatalf("expected tool error result, not protocol error: %v", err)
	}
	if !res503.IsError || !strings.Contains(extractText(t, res503), "Visual Paradigm EDT is unavailable") {
		t.Fatalf("unexpected 503 tool result: IsError=%v text=%q", res503.IsError, extractText(t, res503))
	}

	resSearch400, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_search_elements",
		Arguments: map[string]any{"limit": 999},
	})
	if err != nil {
		t.Fatalf("expected tool error result, not protocol error: %v", err)
	}
	if !resSearch400.IsError || !strings.Contains(extractText(t, resSearch400), "between 1 and 200") {
		t.Fatalf("unexpected search 400 tool result: IsError=%v text=%q", resSearch400.IsError, extractText(t, resSearch400))
	}

	// Verify the session is still healthy after errors.
	resOK, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_health"})
	if err != nil || resOK.IsError {
		t.Fatalf("expected subsequent call to succeed, got err=%v isError=%v", err, resOK.IsError)
	}
}

func TestServerToolErrorWhenPluginUnreachable(t *testing.T) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("failed to allocate unused port: %v", err)
	}
	addr := ln.Addr().String()
	_ = ln.Close()

	vpClient, err := vpclient.NewClient("http://"+addr, &http.Client{Timeout: 2 * time.Second})
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	res, err := session.CallTool(context.Background(), &mcp.CallToolParams{Name: "vp_health"})
	if err != nil {
		t.Fatalf("expected tool error result, not protocol error: %v", err)
	}
	text := extractText(t, res)
	if !res.IsError || !strings.Contains(text, "Visual Paradigm") || !strings.Contains(text, "vp-mcp-bridge") {
		t.Fatalf("unexpected unreachable tool result: IsError=%v text=%q", res.IsError, text)
	}
}

func TestServerWriteToolsEndToEnd(t *testing.T) {
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/elem-1":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["name"] != "OrderService" || body["documentation"] != "" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected patch body"}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"elem-1","name":"OrderService","modelType":"Class","parentId":"pkg-1",
				"childIds":[],"stereotypes":["service"],"documentation":""
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["modelType"] != "Class" || body["name"] != "PaymentGateway" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected create body"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id":"elem-2","name":"PaymentGateway","modelType":"Class","parentId":"pkg-1",
				"childIds":[],"stereotypes":["service"],"documentation":"Gateway"
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/diagrams/diag-1/nodes":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["modelElementId"] != "elem-2" || body["x"] != float64(100) {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected node body"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id":"shape-2","modelElementId":"elem-2","name":"PaymentGateway",
				"shapeType":"Class","modelType":"Class","parentId":"","stereotypes":["service"],
				"bounds":{"x":100,"y":120,"width":160,"height":80}
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/relationships":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["relationshipType"] != "Dependency" || body["fromId"] != "elem-1" || body["toId"] != "elem-2" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected rel body"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id":"rel-1","modelType":"Dependency","name":"uses","fromId":"elem-1","toId":"elem-2",
				"stereotypes":["call"],"documentation":"Calls gateway","diagramId":"diag-1","connectorId":"conn-1"
			}`))
		case r.Method == http.MethodDelete && r.URL.Path == "/diagrams/diag-1/elements/shape-2":
			_, _ = w.Write([]byte(`{
				"diagramId":"diag-1","diagramElementId":"shape-2","shapeType":"Class",
				"modelElementId":"elem-2","removed":true,"modelPreserved":true
			}`))
		case r.Method == http.MethodDelete && r.URL.Path == "/elements/elem-2":
			if r.URL.Query().Get("confirm") != "true" {
				w.WriteHeader(http.StatusConflict)
				_, _ = w.Write([]byte(`{"status":409,"error":"Conflict","message":"Pass confirm=true to delete"}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"elem-2","name":"PaymentGateway","modelType":"Class","deleted":true,
				"removedChildCount":0,"affectedDiagramCount":1,"removedDiagramViewCount":1
			}`))
		case r.Method == http.MethodDelete && r.URL.Path == "/diagrams/diag-2":
			if r.URL.Query().Get("confirm") != "true" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"Deletion requires confirm=true"}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"diag-2","name":"Checkout Flow","diagramType":"InteractionDiagram",
				"deleted":true,"removedShapeCount":3,"removedConnectorCount":2
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/diagrams":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["diagramType"] != "SequenceDiagram" || body["name"] != "Checkout Flow" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected create diagram body"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"diag-2","name":"Checkout Flow","type":"SequenceDiagram"}`))
		case r.Method == http.MethodPost && r.URL.Path == "/elements/elem-1/subdiagrams":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["diagramId"] != "diag-2" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected link subdiagram body"}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"elementId":"elem-1","diagramId":"diag-2","diagramName":"Checkout Flow",
				"diagramType":"SequenceDiagram","alreadyLinked":false
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/diagrams/diag-1/elements/shape-2":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			parentID := ""
			if v, ok := body["parentDiagramElementId"]; ok {
				if s, ok := v.(string); ok {
					parentID = s
				}
			}
			_ = json.NewEncoder(w).Encode(map[string]any{
				"id":             "shape-2",
				"modelElementId": "elem-2",
				"name":           "PaymentGateway",
				"shapeType":      "Class",
				"modelType":      "Class",
				"parentId":       parentID,
				"stereotypes":    []string{},
				"bounds":         map[string]any{"x": 200, "y": 240, "width": 180, "height": 90},
			})
		case r.Method == http.MethodPost && r.URL.Path == "/diagrams/diag-1/layout":
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["layoutType"] != "hierarchical" || body["orientation"] != "leftToRight" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected layout body"}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"diagramId":"diag-1","layoutType":"hierarchical","orientation":"leftToRight","elementCount":6
			}`))
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Not found"}`))
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	t.Run("vp_update_element", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_element",
			Arguments: map[string]any{
				"element_id":           "elem-1",
				"name":                 "OrderService",
				"documentation":        "",
				"add_stereotypes":      []string{"service"},
				"remove_stereotypes":   []string{"legacy"},
				"set_tagged_values":    map[string]any{"owner": "billing"},
				"remove_tagged_values": []string{"deprecatedTag"},
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_update_element failed: err=%v res=%v", err, res)
		}
		var out vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "elem-1" || out.Name != "OrderService" {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_create_element", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type":    "Class",
				"name":          "PaymentGateway",
				"parent_id":     "pkg-1",
				"documentation": "Gateway",
				"stereotypes":   []string{"service"},
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_element failed: err=%v res=%v", err, res)
		}
		var out vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "elem-2" || out.Name != "PaymentGateway" {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_add_node_to_diagram", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_add_node_to_diagram",
			Arguments: map[string]any{
				"diagram_id":       "diag-1",
				"model_element_id": "elem-2",
				"x":                100,
				"y":                120,
				"width":            160,
				"height":           80,
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_add_node_to_diagram failed: err=%v res=%v", err, res)
		}
		var out vpclient.Node
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "shape-2" || out.Bounds == nil || out.Bounds.Width != 160 {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_create_relationship", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Dependency",
				"from_id":           "elem-1",
				"to_id":             "elem-2",
				"name":              "uses",
				"documentation":     "Calls gateway",
				"stereotypes":       []string{"call"},
				"diagram_id":        "diag-1",
				"from_shape_id":     "shape-1",
				"to_shape_id":       "shape-2",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_relationship failed: err=%v res=%v", err, res)
		}
		var out vpclient.CreatedRelationship
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "rel-1" || out.ConnectorID != "conn-1" {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_remove_diagram_element", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_remove_diagram_element",
			Arguments: map[string]any{
				"diagram_id": "diag-1",
				"shape_id":   "shape-2",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_remove_diagram_element failed: err=%v res=%v", err, res)
		}
		var out vpclient.DiagramElementRemoval
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if !out.Removed || !out.ModelPreserved || out.DiagramElementID != "shape-2" {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_delete_element without confirm surfaces 409 tool error", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_delete_element",
			Arguments: map[string]any{"element_id": "elem-2"},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !res.IsError || !strings.Contains(extractText(t, res), "confirm=true") {
			t.Fatalf("expected 409 confirm error, got IsError=%v text=%q", res.IsError, extractText(t, res))
		}
	})

	t.Run("vp_delete_element with confirm true", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_delete_element",
			Arguments: map[string]any{
				"element_id": "elem-2",
				"confirm":    true,
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_delete_element failed: err=%v res=%v", err, res)
		}
		var out vpclient.ElementDeletion
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if !out.Deleted || out.AffectedDiagramCount != 1 {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_delete_diagram without confirm surfaces 400 tool error", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_delete_diagram",
			Arguments: map[string]any{"diagram_id": "diag-2"},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !res.IsError || !strings.Contains(extractText(t, res), "confirm=true") {
			t.Fatalf("expected 400 confirm error, got IsError=%v text=%q", res.IsError, extractText(t, res))
		}
	})

	t.Run("vp_delete_diagram with confirm true", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_delete_diagram",
			Arguments: map[string]any{
				"diagram_id": "diag-2",
				"confirm":    true,
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_delete_diagram failed: err=%v res=%v", err, res)
		}
		var out vpclient.DiagramDeletion
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if !out.Deleted || out.ID != "diag-2" || out.RemovedShapeCount != 3 || out.RemovedConnectorCount != 2 {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_create_diagram", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_diagram",
			Arguments: map[string]any{
				"diagram_type":  "SequenceDiagram",
				"name":          "Checkout Flow",
				"documentation": "Checkout sequence",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_diagram failed: err=%v res=%v", err, res)
		}
		var out vpclient.DiagramSummary
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "diag-2" || out.Name != "Checkout Flow" || out.Type != "SequenceDiagram" {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_link_subdiagram", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_link_subdiagram",
			Arguments: map[string]any{
				"element_id": "elem-1",
				"diagram_id": "diag-2",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_link_subdiagram failed: err=%v res=%v", err, res)
		}
		var out vpclient.SubdiagramLink
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ElementID != "elem-1" || out.DiagramID != "diag-2" || out.DiagramName != "Checkout Flow" || out.AlreadyLinked {
			t.Fatalf("unexpected output: %+v", out)
		}
	})

	t.Run("vp_update_diagram_element reparent and detach", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_diagram_element",
			Arguments: map[string]any{
				"diagram_id":                "diag-1",
				"diagram_element_id":        "shape-2",
				"x":                         200,
				"y":                         240,
				"width":                     180,
				"height":                    90,
				"parent_diagram_element_id": "pkg-shape-1",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_update_diagram_element reparent failed: err=%v res=%v", err, res)
		}
		var out vpclient.Node
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ID != "shape-2" || out.ParentID != "pkg-shape-1" || out.Bounds == nil || out.Bounds.X != 200 {
			t.Fatalf("unexpected reparent output: %+v", out)
		}

		resDetach, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_diagram_element",
			Arguments: map[string]any{
				"diagram_id":                "diag-1",
				"diagram_element_id":        "shape-2",
				"parent_diagram_element_id": "",
			},
		})
		if err != nil || resDetach.IsError {
			t.Fatalf("vp_update_diagram_element detach failed: err=%v res=%v", err, resDetach)
		}
		var detached vpclient.Node
		if err := json.Unmarshal([]byte(extractText(t, resDetach)), &detached); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if detached.ParentID != "" {
			t.Fatalf("expected empty parentId after detach, got %q", detached.ParentID)
		}
	})

	t.Run("vp_layout_diagram", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_layout_diagram",
			Arguments: map[string]any{
				"diagram_id":  "diag-1",
				"layout_type": "hierarchical",
				"orientation": "leftToRight",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_layout_diagram failed: err=%v res=%v", err, res)
		}
		var out vpclient.DiagramLayoutResult
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.DiagramID != "diag-1" || out.LayoutType != "hierarchical" || out.Orientation != "leftToRight" || out.ElementCount != 6 {
			t.Fatalf("unexpected output: %+v", out)
		}
	})
}

func TestServerExportDiagramImageEndToEnd(t *testing.T) {
	pngMagic := []byte{0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0x00, 0x00, 0x00, 0x0d}
	pngBase64 := base64.StdEncoding.EncodeToString(pngMagic)

	var lastExportQuery string
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		lastExportQuery = r.URL.RawQuery
		switch r.URL.Path {
		case "/diagrams/d1/export":
			switch r.URL.Query().Get("format") {
			case "svg":
				_, _ = w.Write([]byte(`{
					"diagramId": "d1",
					"format": "svg",
					"mimeType": "image/svg+xml",
					"svg": "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"50\"></svg>"
				}`))
			default:
				_ = json.NewEncoder(w).Encode(map[string]any{
					"diagramId":  "d1",
					"format":     "png",
					"mimeType":   "image/png",
					"width":      800,
					"height":     600,
					"dataBase64": pngBase64,
				})
			}
		case "/diagrams/d-nodims/export":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"diagramId":  "d-nodims",
				"format":     "png",
				"mimeType":   "image/png",
				"dataBase64": pngBase64,
			})
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Diagram not found"}`))
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	// Verify export works in read-only mode as well.
	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()
	ctx := context.Background()

	t.Run("PNG export returns ImageContent with raw PNG bytes and TextContent summary", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": "d1",
				"scale":      1.5,
			},
		})
		if err != nil {
			t.Fatalf("CallTool vp_export_diagram_image failed: %v", err)
		}
		if res.IsError {
			t.Fatalf("unexpected tool error: %+v", res.Content)
		}
		if lastExportQuery != "format=png&scale=1.5" {
			t.Fatalf("got query %q, want %q", lastExportQuery, "format=png&scale=1.5")
		}
		if len(res.Content) != 2 {
			t.Fatalf("got %d content items, want 2 (ImageContent + TextContent)", len(res.Content))
		}
		img, ok := res.Content[0].(*mcp.ImageContent)
		if !ok {
			t.Fatalf("expected Content[0] to be *mcp.ImageContent, got %T", res.Content[0])
		}
		if img.MIMEType != "image/png" {
			t.Fatalf("got MIMEType %q, want %q", img.MIMEType, "image/png")
		}
		if !bytes.Equal(img.Data, pngMagic) {
			t.Fatalf("decoded image bytes %x do not match expected PNG magic bytes %x", img.Data, pngMagic)
		}
		txt, ok := res.Content[1].(*mcp.TextContent)
		if !ok {
			t.Fatalf("expected Content[1] to be *mcp.TextContent, got %T", res.Content[1])
		}
		if txt.Text != "Exported diagram d1 as PNG (800x600)" {
			t.Fatalf("got text summary %q, want %q", txt.Text, "Exported diagram d1 as PNG (800x600)")
		}
	})

	t.Run("PNG export handles nil width and height gracefully", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_export_diagram_image",
			Arguments: map[string]any{"diagram_id": "d-nodims"},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_export_diagram_image failed: err=%v res=%v", err, res)
		}
		if len(res.Content) != 2 {
			t.Fatalf("got %d content items, want 2", len(res.Content))
		}
		txt, ok := res.Content[1].(*mcp.TextContent)
		if !ok {
			t.Fatalf("expected *mcp.TextContent, got %T", res.Content[1])
		}
		if txt.Text != "Exported diagram d-nodims as PNG" {
			t.Fatalf("got text summary %q, want %q", txt.Text, "Exported diagram d-nodims as PNG")
		}
	})

	t.Run("SVG export returns TextContent with SVG markup", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": "d1",
				"format":     "svg",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_export_diagram_image svg failed: err=%v res=%v", err, res)
		}
		if lastExportQuery != "format=svg" {
			t.Fatalf("got query %q, want %q", lastExportQuery, "format=svg")
		}
		if len(res.Content) != 1 {
			t.Fatalf("got %d content items, want 1", len(res.Content))
		}
		svgText := extractText(t, res)
		if !strings.Contains(svgText, "<svg") {
			t.Fatalf("expected SVG markup, got %q", svgText)
		}
	})

	t.Run("rejects unsupported format and out-of-range scale", func(t *testing.T) {
		resBadFmt, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": "d1",
				"format":     "jpeg",
			},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !resBadFmt.IsError || !strings.Contains(extractText(t, resBadFmt), "unsupported export format") {
			t.Fatalf("expected unsupported format error, got IsError=%v text=%q", resBadFmt.IsError, extractText(t, resBadFmt))
		}

		resBadScale, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_export_diagram_image",
			Arguments: map[string]any{
				"diagram_id": "d1",
				"scale":      5.0,
			},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !resBadScale.IsError || !strings.Contains(extractText(t, resBadScale), "scale must be between") {
			t.Fatalf("expected scale range error, got IsError=%v text=%q", resBadScale.IsError, extractText(t, resBadScale))
		}
	})
}

func TestServerRichUMLModelingEndToEnd(t *testing.T) {
	var lastBody map[string]any
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		lastBody = nil
		if r.Body != nil && r.Method != http.MethodGet {
			_ = json.NewDecoder(r.Body).Decode(&lastBody)
		}
		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			switch lastBody["modelType"] {
			case "Attribute":
				w.WriteHeader(http.StatusCreated)
				_, _ = w.Write([]byte(`{
					"id":"attr-1","name":"amount","modelType":"Attribute","parentId":"cls-1",
					"childIds":[],"stereotypes":[],"documentation":"",
					"attribute":{"visibility":"private","type":"Money","typeElementId":"cls-money","multiplicity":"1","initialValue":"0","isStatic":true}
				}`))
			case "Operation":
				w.WriteHeader(http.StatusCreated)
				_, _ = w.Write([]byte(`{
					"id":"op-1","name":"charge","modelType":"Operation","parentId":"cls-1",
					"childIds":[],"stereotypes":[],"documentation":"",
					"operation":{"visibility":"public","returnType":"boolean","isStatic":false,"isAbstract":true,"parameters":[{"name":"amount","type":"Money","typeElementId":"cls-money","direction":"in"}]}
				}`))
			case "InteractionLifeLine":
				w.WriteHeader(http.StatusCreated)
				_, _ = w.Write([]byte(`{
					"id":"ll-1","name":"payment","modelType":"InteractionLifeLine","parentId":"",
					"childIds":[],"stereotypes":[],"documentation":"","classifierId":"cls-payment"
				}`))
			default:
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"unexpected modelType"}`))
			}
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/op-1":
			_, _ = w.Write([]byte(`{
				"id":"op-1","name":"charge","modelType":"Operation","parentId":"cls-1",
				"childIds":[],"stereotypes":[],"documentation":""
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/ll-1":
			_, _ = w.Write([]byte(`{
				"id":"ll-1","name":"payment","modelType":"InteractionLifeLine","parentId":"",
				"childIds":[],"stereotypes":[],"documentation":""
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/relationships":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id":"msg-1","modelType":"Message","name":"charge","fromId":"ll-1","toId":"ll-2",
				"stereotypes":[],"diagramId":"seq-1","connectorId":"conn-1",
				"message":{"messageKind":"synch","sequenceNumber":"1","guard":"[amount > 0]","operationId":"op-1","operationName":"charge"}
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/combined-fragments":
			if lastBody["diagramId"] == "missing" {
				w.WriteHeader(http.StatusNotFound)
				_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Diagram not found: missing"}`))
				return
			}
			if lastBody["operator"] == "invalid" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"Unsupported operator: invalid"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"diagramId":"seq-1","elementId":"cf-1","shapeId":"cf-shape-1","name":"PaymentBranch","operator":"alt",
				"operands":[{"id":"opd-1","name":"ok","guard":"[amount > 0]"},{"id":"opd-2","name":"fallback","guard":"else"}],
				"coveredLifelineIds":["ll-1","ll-2"]
			}`))
		case r.Method == http.MethodGet && r.URL.Path == "/elements/cf-1":
			_, _ = w.Write([]byte(`{
				"id":"cf-1","name":"PaymentBranch","modelType":"CombinedFragment","parentId":"",
				"childIds":["opd-1","opd-2"],"stereotypes":[],"documentation":"",
				"combinedFragment":{"operator":"alt","operands":[{"id":"opd-1","name":"ok","guard":"[amount > 0]"}],"coveredLifelineIds":["ll-1"]}
			}`))
		default:
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Not found"}`))
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	t.Run("vp_create_element Attribute maps snake_case to camelCase", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "Attribute",
				"name":       "amount",
				"parent_id":  "cls-1",
				"attribute": map[string]any{
					"visibility":    "private",
					"type_id":       "cls-money",
					"multiplicity":  "1",
					"initial_value": "0",
					"is_static":     true,
				},
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_element Attribute failed: err=%v res=%v", err, res)
		}
		attrBody := lastBody["attribute"].(map[string]any)
		if attrBody["typeId"] != "cls-money" || attrBody["initialValue"] != "0" || attrBody["isStatic"] != true {
			t.Fatalf("unexpected attribute HTTP body: %v", attrBody)
		}
	})

	t.Run("vp_create_element Operation maps snake_case to camelCase", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type": "Operation",
				"name":       "charge",
				"parent_id":  "cls-1",
				"operation": map[string]any{
					"visibility":  "public",
					"return_type": "boolean",
					"is_static":   false,
					"is_abstract": true,
					"parameters": []map[string]any{
						{
							"name":          "amount",
							"type_id":       "cls-money",
							"direction":     "in",
							"multiplicity":  "1",
							"default_value": "0",
						},
					},
				},
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_element Operation failed: err=%v res=%v", err, res)
		}
		opBody := lastBody["operation"].(map[string]any)
		if opBody["returnType"] != "boolean" || opBody["isAbstract"] != true {
			t.Fatalf("unexpected operation HTTP body: %v", opBody)
		}
		p0 := opBody["parameters"].([]any)[0].(map[string]any)
		if p0["typeId"] != "cls-money" || p0["defaultValue"] != "0" {
			t.Fatalf("unexpected parameter[0] HTTP body: %v", p0)
		}
	})

	t.Run("vp_create_element InteractionLifeLine maps base_classifier_id", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_element",
			Arguments: map[string]any{
				"model_type":         "InteractionLifeLine",
				"name":               "payment",
				"base_classifier_id": "cls-payment",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_element InteractionLifeLine failed: err=%v res=%v", err, res)
		}
		if lastBody["baseClassifierId"] != "cls-payment" {
			t.Fatalf("expected baseClassifierId=cls-payment, got %v", lastBody)
		}
	})

	t.Run("vp_update_element Operation parameters omitted vs empty array", func(t *testing.T) {
		resOmit, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_element",
			Arguments: map[string]any{
				"element_id": "op-1",
				"operation": map[string]any{
					"visibility": "protected",
				},
			},
		})
		if err != nil || resOmit.IsError {
			t.Fatalf("vp_update_element omit params failed: err=%v res=%v", err, resOmit)
		}
		opBody := lastBody["operation"].(map[string]any)
		if _, hasParams := opBody["parameters"]; hasParams {
			t.Fatalf("expected omitted parameters to stay absent in HTTP JSON, got %v", opBody)
		}

		resClear, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_element",
			Arguments: map[string]any{
				"element_id": "op-1",
				"operation": map[string]any{
					"parameters": []any{},
				},
			},
		})
		if err != nil || resClear.IsError {
			t.Fatalf("vp_update_element clear params failed: err=%v res=%v", err, resClear)
		}
		opBodyClear := lastBody["operation"].(map[string]any)
		paramsVal, hasParams := opBodyClear["parameters"]
		if !hasParams {
			t.Fatalf("expected empty parameters array to be serialized in HTTP JSON, got %v", opBodyClear)
		}
		if s, ok := paramsVal.([]any); !ok || len(s) != 0 {
			t.Fatalf("expected parameters=[], got %#v", paramsVal)
		}
	})

	t.Run("vp_update_element InteractionLifeLine detaches base_classifier_id with empty string", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_update_element",
			Arguments: map[string]any{
				"element_id":         "ll-1",
				"base_classifier_id": "",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_update_element detach failed: err=%v res=%v", err, res)
		}
		val, present := lastBody["baseClassifierId"]
		if !present || val != "" {
			t.Fatalf("expected baseClassifierId=\"\" in HTTP JSON, got present=%v val=%v", present, val)
		}
	})

	t.Run("vp_create_relationship rich Message", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_relationship",
			Arguments: map[string]any{
				"relationship_type": "Message",
				"from_id":           "ll-1",
				"to_id":             "ll-2",
				"name":              "charge",
				"diagram_id":        "seq-1",
				"message_kind":      "synch",
				"operation_id":      "op-1",
				"guard":             "[amount > 0]",
				"message_y":         240,
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_relationship Message failed: err=%v res=%v", err, res)
		}
		if lastBody["messageKind"] != "synch" || lastBody["operationId"] != "op-1" || lastBody["guard"] != "[amount > 0]" || lastBody["messageY"] != float64(240) {
			t.Fatalf("unexpected message HTTP body: %v", lastBody)
		}
		var out vpclient.CreatedRelationship
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.Message == nil || out.Message.MessageKind != "synch" || out.Message.OperationID != "op-1" {
			t.Fatalf("unexpected message output: %+v", out.Message)
		}
	})

	t.Run("vp_create_combined_fragment success and error propagation", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_combined_fragment",
			Arguments: map[string]any{
				"diagram_id": "seq-1",
				"name":       "PaymentBranch",
				"operator":   "alt",
				"operands": []map[string]any{
					{"name": "ok", "guard": "[amount > 0]"},
					{"name": "fallback", "guard": "else"},
				},
				"x":                    50,
				"y":                    150,
				"width":                400,
				"height":               220,
				"covered_lifeline_ids": []string{"ll-1", "ll-2"},
				"documentation":        "Handles payment branches",
			},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_create_combined_fragment failed: err=%v res=%v", err, res)
		}
		if lastBody["diagramId"] != "seq-1" || lastBody["operator"] != "alt" {
			t.Fatalf("unexpected combined fragment HTTP body: %v", lastBody)
		}
		var out vpclient.CreatedCombinedFragment
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.ElementID != "cf-1" || out.ShapeID != "cf-shape-1" || len(out.Operands) != 2 {
			t.Fatalf("unexpected combined fragment output: %+v", out)
		}

		res404, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_combined_fragment",
			Arguments: map[string]any{
				"diagram_id": "missing",
				"operator":   "alt",
				"operands":   []map[string]any{{"guard": "[ok]"}},
			},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !res404.IsError || !strings.Contains(extractText(t, res404), "Diagram not found: missing") {
			t.Fatalf("expected 404 tool error, got IsError=%v text=%q", res404.IsError, extractText(t, res404))
		}

		res400, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name: "vp_create_combined_fragment",
			Arguments: map[string]any{
				"diagram_id": "seq-1",
				"operator":   "invalid",
				"operands":   []map[string]any{{"guard": "[ok]"}},
			},
		})
		if err != nil {
			t.Fatalf("expected tool error, not protocol error: %v", err)
		}
		if !res400.IsError || !strings.Contains(extractText(t, res400), "Unsupported operator") {
			t.Fatalf("expected 400 tool error, got IsError=%v text=%q", res400.IsError, extractText(t, res400))
		}
	})

	t.Run("vp_get_element decodes combinedFragment", func(t *testing.T) {
		res, err := session.CallTool(ctx, &mcp.CallToolParams{
			Name:      "vp_get_element",
			Arguments: map[string]any{"element_id": "cf-1"},
		})
		if err != nil || res.IsError {
			t.Fatalf("vp_get_element cf-1 failed: err=%v res=%v", err, res)
		}
		var out vpclient.ElementDetails
		if err := json.Unmarshal([]byte(extractText(t, res)), &out); err != nil {
			t.Fatalf("unmarshal failed: %v", err)
		}
		if out.CombinedFragment == nil || out.CombinedFragment.Operator != "alt" || len(out.CombinedFragment.Operands) != 1 {
			t.Fatalf("unexpected combinedFragment details: %+v", out.CombinedFragment)
		}
	})
}

func TestServerBpmnReadPassThrough(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/diagrams/bpmn-1":
			_, _ = w.Write([]byte(`{
				"id": "bpmn-1",
				"name": "Order Fulfillment (BPMN)",
				"type": "BusinessProcessDiagram",
				"documentation": "",
				"nodes": [
					{
						"id": "s-task",
						"modelElementId": "m-task",
						"name": "Validate Order",
						"shapeType": "BPTask",
						"modelType": "BPTask",
						"parentId": "s-lane",
						"stereotypes": [],
						"bpmn": {
							"elementKind": "task",
							"taskType": "service",
							"loopType": "mi_parallel",
							"isForCompensation": false
						}
					},
					{
						"id": "s-bnd",
						"modelElementId": "m-bnd",
						"name": "SLA Timeout",
						"shapeType": "BPIntermediateEvent",
						"modelType": "BPIntermediateEvent",
						"parentId": "s-task",
						"stereotypes": [],
						"bpmn": {
							"elementKind": "event",
							"eventPosition": "intermediate",
							"eventTrigger": "timer",
							"interrupting": false,
							"throwing": false,
							"attachedToId": "m-task"
						}
					}
				],
				"edges": [
					{
						"id": "c-1",
						"modelElementId": "m-sf",
						"name": "",
						"shapeType": "BPSequenceFlow",
						"modelType": "BPSequenceFlow",
						"sourceId": "s-task",
						"targetId": "s-end",
						"bpmn": {
							"elementKind": "sequence_flow",
							"conditionType": "default",
							"isDefault": true
						}
					}
				]
			}`))
		case "/elements/m-call":
			_, _ = w.Write([]byte(`{
				"id": "m-call",
				"name": "Run External Audit",
				"modelType": "BPCallActivity",
				"parentId": "m-lane",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"bpmn": {
					"elementKind": "call_activity",
					"calledElementId": "m-sp",
					"calledElementName": "Process Payment"
				}
			}`))
		case "/elements/m-class":
			_, _ = w.Write([]byte(`{
				"id": "m-class",
				"name": "OrderService",
				"modelType": "Class",
				"parentId": "",
				"childIds": [],
				"stereotypes": [],
				"documentation": ""
			}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer cleanup()

	ctx := context.Background()

	// Verify tool descriptions mention BPMN 2.0 metadata.
	listRes, err := session.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	for _, tool := range listRes.Tools {
		switch tool.Name {
		case "vp_get_diagram", "vp_get_active_diagram", "vp_get_element":
			if !strings.Contains(tool.Description, "BPMN") {
				t.Errorf("tool %q description should mention BPMN, got: %q", tool.Name, tool.Description)
			}
		}
	}

	// Verify vp_get_diagram preserves BPMN node and edge summaries in read-only mode.
	diagRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_diagram",
		Arguments: map[string]any{"diagram_id": "bpmn-1"},
	})
	if err != nil || diagRes.IsError {
		t.Fatalf("vp_get_diagram failed: err=%v res=%v", err, diagRes)
	}
	var graph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(extractText(t, diagRes)), &graph); err != nil {
		t.Fatalf("unmarshal DiagramGraph failed: %v", err)
	}
	if len(graph.Nodes) != 2 || graph.Nodes[0].Bpmn == nil || graph.Nodes[0].Bpmn.TaskType != "service" || graph.Nodes[0].Bpmn.LoopType != "mi_parallel" {
		t.Fatalf("unexpected BPMN task node: %+v", graph.Nodes)
	}
	if graph.Nodes[1].Bpmn == nil || graph.Nodes[1].Bpmn.AttachedToID != "m-task" {
		t.Fatalf("unexpected BPMN boundary event node: %+v", graph.Nodes[1].Bpmn)
	}
	if len(graph.Edges) != 1 || graph.Edges[0].Bpmn == nil || graph.Edges[0].Bpmn.IsDefault == nil || !*graph.Edges[0].Bpmn.IsDefault {
		t.Fatalf("unexpected BPMN default edge: %+v", graph.Edges)
	}

	// Verify vp_get_element preserves BPMN details and omits bpmn on UML elements.
	callRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: map[string]any{"element_id": "m-call"},
	})
	if err != nil || callRes.IsError {
		t.Fatalf("vp_get_element m-call failed: err=%v res=%v", err, callRes)
	}
	var callElem vpclient.ElementDetails
	if err := json.Unmarshal([]byte(extractText(t, callRes)), &callElem); err != nil {
		t.Fatalf("unmarshal callElem failed: %v", err)
	}
	if callElem.Bpmn == nil || callElem.Bpmn.CalledElementID != "m-sp" || callElem.Bpmn.CalledElementName != "Process Payment" {
		t.Fatalf("unexpected callActivity bpmn details: %+v", callElem.Bpmn)
	}

	umlRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: map[string]any{"element_id": "m-class"},
	})
	if err != nil || umlRes.IsError {
		t.Fatalf("vp_get_element m-class failed: err=%v res=%v", err, umlRes)
	}
	if strings.Contains(extractText(t, umlRes), `"bpmn"`) {
		t.Fatalf("UML vp_get_element payload must not contain bpmn key: %s", extractText(t, umlRes))
	}
}

func TestServerP4BpmnWriteToolsAndErrorPropagation(t *testing.T) {
	var lastMethod, lastPath string
	var lastBody map[string]any

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		lastMethod = r.Method
		lastPath = r.URL.Path
		lastBody = nil
		_ = json.NewDecoder(r.Body).Decode(&lastBody)
		w.Header().Set("Content-Type", "application/json")

		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			if lastBody["modelType"] == "BPPool" && lastBody["bpmn"] != nil {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"bpmn payload is not supported for BPPool"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"m-task","name":"Process","modelType":"BPTask","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"task","taskType":"service","loopType":"mi_parallel","isForCompensation":true}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-sp":
			_, _ = w.Write([]byte(`{"id":"m-sp","name":"Sub","modelType":"BPSubProcess","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"sub_process","subProcessType":"embedded","loopType":"standard","adHoc":true,"triggeredByEvent":false,"isTransaction":true,"isForCompensation":false}}`))
		case r.Method == http.MethodPost && r.URL.Path == "/diagrams/d-bpmn/nodes":
			if lastBody["parentDiagramElementId"] == "missing-parent" {
				w.WriteHeader(http.StatusNotFound)
				_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Parent diagram element not found"}`))
				return
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"s-sp","modelElementId":"m-sp","name":"Sub","shapeType":"BPSubProcess","modelType":"BPSubProcess","parentId":"s-lane","stereotypes":[],"bpmn":{"elementKind":"sub_process","collapsed":true}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/diagrams/d-bpmn/elements/s-pool":
			if lastBody["parentDiagramElementId"] == "cycle-parent" {
				w.WriteHeader(http.StatusConflict)
				_, _ = w.Write([]byte(`{"status":409,"error":"Conflict","message":"Cannot reparent diagram element into its own descendant"}`))
				return
			}
			_, _ = w.Write([]byte(`{"id":"s-pool","modelElementId":"m-pool","name":"External","shapeType":"BPPool","modelType":"BPPool","parentId":"","stereotypes":[],"bpmn":{"elementKind":"pool","blackBox":true}}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	// 1. vp_create_element with snake_case bpmn -> camelCase HTTP DTO.
	createRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "Task",
			"name":       "Process",
			"parent_id":  "m-lane",
			"bpmn": map[string]any{
				"task_type":           "service",
				"loop_type":           "mi_parallel",
				"is_for_compensation": true,
			},
		},
	})
	if err != nil || createRes.IsError {
		t.Fatalf("vp_create_element failed: err=%v res=%v", err, createRes)
	}
	if lastMethod != http.MethodPost || lastPath != "/elements" {
		t.Fatalf("unexpected request: %s %s", lastMethod, lastPath)
	}
	bpmnBody := lastBody["bpmn"].(map[string]any)
	if bpmnBody["taskType"] != "service" || bpmnBody["loopType"] != "mi_parallel" || bpmnBody["isForCompensation"] != true {
		t.Fatalf("unexpected camelCase bpmn payload: %+v", bpmnBody)
	}

	// 2. vp_update_element partial BPMN SubProcess update.
	updateRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "m-sp",
			"bpmn": map[string]any{
				"sub_process_type":   "embedded",
				"loop_type":          "standard",
				"ad_hoc":             true,
				"triggered_by_event": false,
				"is_transaction":     true,
			},
		},
	})
	if err != nil || updateRes.IsError {
		t.Fatalf("vp_update_element failed: err=%v res=%v", err, updateRes)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if bpmnBody["subProcessType"] != "embedded" || bpmnBody["adHoc"] != true || bpmnBody["triggeredByEvent"] != false || bpmnBody["isTransaction"] != true {
		t.Fatalf("unexpected updateElement bpmn payload: %+v", bpmnBody)
	}

	// 3. vp_add_node_to_diagram with parent_diagram_element_id and collapsed.
	addRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_add_node_to_diagram",
		Arguments: map[string]any{
			"diagram_id":                "d-bpmn",
			"model_element_id":          "m-sp",
			"parent_diagram_element_id": "s-lane",
			"collapsed":                 true,
		},
	})
	if err != nil || addRes.IsError {
		t.Fatalf("vp_add_node_to_diagram failed: err=%v res=%v", err, addRes)
	}
	if lastBody["parentDiagramElementId"] != "s-lane" || lastBody["collapsed"] != true {
		t.Fatalf("unexpected add_node_to_diagram payload: %+v", lastBody)
	}

	// 4. vp_update_diagram_element with black_box only.
	updShapeRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_diagram_element",
		Arguments: map[string]any{
			"diagram_id":         "d-bpmn",
			"diagram_element_id": "s-pool",
			"black_box":          true,
		},
	})
	if err != nil || updShapeRes.IsError {
		t.Fatalf("vp_update_diagram_element failed: err=%v res=%v", err, updShapeRes)
	}
	if lastBody["blackBox"] != true {
		t.Fatalf("unexpected update_diagram_element payload: %+v", lastBody)
	}

	// 5. Error propagation: 400, 404, 409.
	err400, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "BPPool",
			"bpmn":       map[string]any{"task_type": "service"},
		},
	})
	if err != nil || !err400.IsError || !strings.Contains(extractText(t, err400), "400") {
		t.Fatalf("expected 400 tool error, got err=%v res=%v", err, err400)
	}

	err404, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_add_node_to_diagram",
		Arguments: map[string]any{
			"diagram_id":                "d-bpmn",
			"model_element_id":          "m-sp",
			"parent_diagram_element_id": "missing-parent",
		},
	})
	if err != nil || !err404.IsError || !strings.Contains(extractText(t, err404), "404") {
		t.Fatalf("expected 404 tool error, got err=%v res=%v", err, err404)
	}

	err409, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_diagram_element",
		Arguments: map[string]any{
			"diagram_id":                "d-bpmn",
			"diagram_element_id":        "s-pool",
			"parent_diagram_element_id": "cycle-parent",
		},
	})
	if err != nil || !err409.IsError || !strings.Contains(extractText(t, err409), "409") {
		t.Fatalf("expected 409 tool error, got err=%v res=%v", err, err409)
	}
}

func TestServerP5BpmnEventsAndGatewaysMarshalingAndErrors(t *testing.T) {
	var lastMethod, lastPath string
	var lastBody map[string]any

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		lastMethod = r.Method
		lastPath = r.URL.Path
		lastBody = nil
		_ = json.NewDecoder(r.Body).Decode(&lastBody)
		w.Header().Set("Content-Type", "application/json")

		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			if bpmn, ok := lastBody["bpmn"].(map[string]any); ok {
				if bpmn["eventTrigger"] == "terminate" && lastBody["modelType"] == "StartEvent" {
					w.WriteHeader(http.StatusBadRequest)
					_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"Unsupported eventTrigger for BPStartEvent: terminate"}`))
					return
				}
				if bpmn["attachedToId"] == "missing-host" {
					w.WriteHeader(http.StatusNotFound)
					_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Attached host element not found: missing-host"}`))
					return
				}
			}
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"m-ev","name":"SLA Timer","modelType":"BPIntermediateEvent","parentId":"m-task","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"event","eventPosition":"intermediate","eventTrigger":"timer","interrupting":false,"attachedToId":"m-task"}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-ev":
			_, _ = w.Write([]byte(`{"id":"m-ev","name":"SLA Timer","modelType":"BPIntermediateEvent","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"event","eventPosition":"intermediate","eventTrigger":"signal","throwing":false}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-gw":
			_, _ = w.Write([]byte(`{"id":"m-gw","name":"Split","modelType":"BPGateway","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"gateway","gatewayType":"parallel","gatewayDirection":"diverging"}}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	// 1. Create Boundary IntermediateEvent with interrupting: false and attached_to_id.
	createRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "IntermediateEvent",
			"name":       "SLA Timer",
			"bpmn": map[string]any{
				"event_trigger":  "timer",
				"interrupting":   false,
				"attached_to_id": "m-task",
			},
		},
	})
	if err != nil || createRes.IsError {
		t.Fatalf("vp_create_element boundary event failed: err=%v res=%v", err, createRes)
	}
	if lastMethod != http.MethodPost || lastPath != "/elements" {
		t.Fatalf("unexpected request: %s %s", lastMethod, lastPath)
	}
	bpmnBody := lastBody["bpmn"].(map[string]any)
	if bpmnBody["eventTrigger"] != "timer" || bpmnBody["interrupting"] != false || bpmnBody["attachedToId"] != "m-task" {
		t.Fatalf("unexpected camelCase boundary event payload: %+v", bpmnBody)
	}

	// 2. Update IntermediateEvent with throwing: false and attached_to_id: "" (detach).
	updateRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "m-ev",
			"bpmn": map[string]any{
				"event_trigger":  "signal",
				"throwing":       false,
				"attached_to_id": "",
			},
		},
	})
	if err != nil || updateRes.IsError {
		t.Fatalf("vp_update_element detach failed: err=%v res=%v", err, updateRes)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if bpmnBody["eventTrigger"] != "signal" || bpmnBody["throwing"] != false {
		t.Fatalf("unexpected updateEvent payload: %+v", bpmnBody)
	}
	if attached, ok := bpmnBody["attachedToId"]; !ok || attached != "" {
		t.Fatalf("expected explicit empty attachedToId, got ok=%v val=%#v", ok, attached)
	}

	// 3. Update Gateway with gateway_type and gateway_direction.
	gwRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "m-gw",
			"bpmn": map[string]any{
				"gateway_type":      "parallel",
				"gateway_direction": "diverging",
			},
		},
	})
	if err != nil || gwRes.IsError {
		t.Fatalf("vp_update_element gateway failed: err=%v res=%v", err, gwRes)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if bpmnBody["gatewayType"] != "parallel" || bpmnBody["gatewayDirection"] != "diverging" {
		t.Fatalf("unexpected gateway payload: %+v", bpmnBody)
	}

	// 4. Error propagation: 400 and 404.
	err400, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "StartEvent",
			"bpmn":       map[string]any{"event_trigger": "terminate"},
		},
	})
	if err != nil || !err400.IsError || !strings.Contains(extractText(t, err400), "400") {
		t.Fatalf("expected 400 tool error, got err=%v res=%v", err, err400)
	}

	err404, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "IntermediateEvent",
			"bpmn":       map[string]any{"attached_to_id": "missing-host"},
		},
	})
	if err != nil || !err404.IsError || !strings.Contains(extractText(t, err404), "404") {
		t.Fatalf("expected 404 tool error, got err=%v res=%v", err, err404)
	}

	// 5. Read-only mode must exclude vp_create_element and vp_update_element.
	roSession, roCleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer roCleanup()
	tools, err := roSession.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	for _, tool := range tools.Tools {
		if tool.Name == "vp_create_element" || tool.Name == "vp_update_element" {
			t.Fatalf("write tool %q must not be registered in read-only mode", tool.Name)
		}
	}
}

func TestServerBpmnFlowsWriteEndToEnd(t *testing.T) {
	var lastBody map[string]any
	httpSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		lastBody = nil
		if err := json.NewDecoder(r.Body).Decode(&lastBody); err != nil {
			t.Fatalf("decode body: %v", err)
		}
		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/relationships":
			if lastBody["fromId"] == "missing" {
				w.WriteHeader(http.StatusNotFound)
				_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Source element not found: missing"}`))
				return
			}
			if bpmn, ok := lastBody["bpmn"].(map[string]any); ok {
				if isDef, hasDef := bpmn["isDefault"].(bool); hasDef && isDef && bpmn["conditionExpression"] != nil {
					w.WriteHeader(http.StatusBadRequest)
					_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"isDefault cannot be combined with conditionExpression"}`))
					return
				}
			}
			w.WriteHeader(http.StatusCreated)
			if lastBody["relationshipType"] == "MessageFlow" {
				_, _ = w.Write([]byte(`{
					"id":"mf-1","modelType":"BPMessageFlow","name":"Order","fromId":"p-1","toId":"ev-1",
					"stereotypes":[],"diagramId":"d-1","connectorId":"c-2",
					"bpmn":{"elementKind":"message_flow","messageId":"msg-1","messageName":"Order Request"}
				}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"sf-1","modelType":"BPSequenceFlow","name":"approved","fromId":"gw-1","toId":"t-1",
				"stereotypes":[],"diagramId":"d-1","connectorId":"c-1",
				"bpmn":{"elementKind":"sequence_flow","conditionType":"expression","conditionExpression":"approved == true","isDefault":false}
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/sf-1":
			_, _ = w.Write([]byte(`{
				"id":"sf-1","name":"approved","modelType":"BPSequenceFlow","parentId":"","childIds":[],"stereotypes":[],"documentation":"",
				"bpmn":{"elementKind":"sequence_flow","conditionType":"none","isDefault":false}
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/mf-1":
			_, _ = w.Write([]byte(`{
				"id":"mf-1","name":"Order","modelType":"BPMessageFlow","parentId":"","childIds":[],"stereotypes":[],"documentation":"",
				"bpmn":{"elementKind":"message_flow"}
			}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer httpSrv.Close()

	vpClient, err := vpclient.NewClient(httpSrv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()
	ctx := context.Background()

	// 1. Create conditional SequenceFlow.
	sfRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "SequenceFlow",
			"from_id":           "gw-1",
			"to_id":             "t-1",
			"name":              "approved",
			"diagram_id":        "d-1",
			"bpmn": map[string]any{
				"condition_type":       "expression",
				"condition_expression": "approved == true",
				"is_default":           false,
			},
		},
	})
	if err != nil || sfRes.IsError {
		t.Fatalf("vp_create_relationship SequenceFlow failed: err=%v res=%v", err, sfRes)
	}
	bpmnBody := lastBody["bpmn"].(map[string]any)
	if bpmnBody["conditionType"] != "expression" || bpmnBody["conditionExpression"] != "approved == true" || bpmnBody["isDefault"] != false {
		t.Fatalf("unexpected SequenceFlow HTTP payload: %+v", bpmnBody)
	}
	var createdSF vpclient.CreatedRelationship
	if err := json.Unmarshal([]byte(extractText(t, sfRes)), &createdSF); err != nil {
		t.Fatalf("unmarshal CreatedRelationship failed: %v", err)
	}
	if createdSF.Bpmn == nil || createdSF.Bpmn.ConditionType != "expression" || createdSF.Bpmn.ConditionExpression != "approved == true" {
		t.Fatalf("unexpected CreatedRelationship.Bpmn: %+v", createdSF.Bpmn)
	}

	// 2. Create MessageFlow with message_name.
	mfRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "MessageFlow",
			"from_id":           "p-1",
			"to_id":             "ev-1",
			"name":              "Order",
			"diagram_id":        "d-1",
			"bpmn": map[string]any{
				"message_name": "Order Request",
			},
		},
	})
	if err != nil || mfRes.IsError {
		t.Fatalf("vp_create_relationship MessageFlow failed: err=%v res=%v", err, mfRes)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if bpmnBody["messageName"] != "Order Request" {
		t.Fatalf("unexpected MessageFlow HTTP payload: %+v", bpmnBody)
	}
	var createdMF vpclient.CreatedRelationship
	if err := json.Unmarshal([]byte(extractText(t, mfRes)), &createdMF); err != nil {
		t.Fatalf("unmarshal CreatedRelationship failed: %v", err)
	}
	if createdMF.Bpmn == nil || createdMF.Bpmn.MessageName != "Order Request" {
		t.Fatalf("unexpected MessageFlow CreatedRelationship.Bpmn: %+v", createdMF.Bpmn)
	}

	// 3. Update SequenceFlow clearing condition_expression="" and is_default=false.
	updSF, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "sf-1",
			"bpmn": map[string]any{
				"condition_expression": "",
				"is_default":           false,
			},
		},
	})
	if err != nil || updSF.IsError {
		t.Fatalf("vp_update_element sf-1 failed: err=%v res=%v", err, updSF)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if val, ok := bpmnBody["conditionExpression"]; !ok || val != "" {
		t.Fatalf("expected explicit empty conditionExpression, got ok=%v val=%#v", ok, val)
	}
	if val, ok := bpmnBody["isDefault"]; !ok || val != false {
		t.Fatalf("expected explicit false isDefault, got ok=%v val=%#v", ok, val)
	}

	// 4. Update MessageFlow clearing message_name="".
	updMF, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "mf-1",
			"bpmn": map[string]any{
				"message_name": "",
			},
		},
	})
	if err != nil || updMF.IsError {
		t.Fatalf("vp_update_element mf-1 failed: err=%v res=%v", err, updMF)
	}
	bpmnBody = lastBody["bpmn"].(map[string]any)
	if val, ok := bpmnBody["messageName"]; !ok || val != "" {
		t.Fatalf("expected explicit empty messageName, got ok=%v val=%#v", ok, val)
	}

	// 5. Error propagation: 400 and 404.
	err400, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "SequenceFlow",
			"from_id":           "gw-1",
			"to_id":             "t-1",
			"bpmn": map[string]any{
				"is_default":           true,
				"condition_expression": "x > 0",
			},
		},
	})
	if err != nil || !err400.IsError || !strings.Contains(extractText(t, err400), "400") {
		t.Fatalf("expected 400 tool error, got err=%v res=%v", err, err400)
	}

	err404, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "SequenceFlow",
			"from_id":           "missing",
			"to_id":             "t-1",
		},
	})
	if err != nil || !err404.IsError || !strings.Contains(extractText(t, err404), "404") {
		t.Fatalf("expected 404 tool error, got err=%v res=%v", err, err404)
	}

	// 6. Read-only mode must exclude vp_create_relationship and vp_update_element.
	roSession, roCleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer roCleanup()
	tools, err := roSession.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	for _, tool := range tools.Tools {
		if tool.Name == "vp_create_relationship" || tool.Name == "vp_update_element" {
			t.Fatalf("write tool %q must not be registered in read-only mode", tool.Name)
		}
	}
}
