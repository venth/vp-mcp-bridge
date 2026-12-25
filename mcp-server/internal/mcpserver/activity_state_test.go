package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestActivityAndStateMachineToolWiringAndReadOnlyExposure(t *testing.T) {
	var capturedCreateElement map[string]any
	var capturedUpdateElement map[string]any
	var capturedCreateRel map[string]any

	mux := http.NewServeMux()
	mux.HandleFunc("/elements", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		if err := json.NewDecoder(r.Body).Decode(&capturedCreateElement); err != nil {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusCreated)
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "st-1",
			"name":          "Active",
			"modelType":     "State2",
			"parentId":      "",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"stateMachine": map[string]any{
				"entry":       "init()",
				"doActivity":  "poll()",
				"exit":        "cleanup()",
				"isComposite": false,
			},
		})
	})
	mux.HandleFunc("/elements/tr-1", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.Method == http.MethodPatch {
			if err := json.NewDecoder(r.Body).Decode(&capturedUpdateElement); err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]any{
				"id":            "tr-1",
				"name":          "",
				"modelType":     "Transition2",
				"parentId":      "",
				"childIds":      []string{},
				"stereotypes":   []string{},
				"documentation": "",
				"stateMachine": map[string]any{
					"trigger": "go",
					"guard":   "ok",
					"effect":  "run()",
					"kind":    "local",
				},
			})
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "tr-1",
			"name":          "",
			"modelType":     "Transition2",
			"parentId":      "",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"stateMachine": map[string]any{
				"trigger": "go",
				"guard":   "ok",
				"effect":  "run()",
				"kind":    "local",
			},
		})
	})
	mux.HandleFunc("/relationships", func(w http.ResponseWriter, r *http.Request) {
		if err := json.NewDecoder(r.Body).Decode(&capturedCreateRel); err != nil {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusCreated)
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":          "of-1",
			"modelType":   "ObjectFlow",
			"name":        "",
			"fromId":      "a-1",
			"toId":        "o-1",
			"stereotypes": []string{},
			"activity": map[string]any{
				"guard": "valid",
			},
		})
	})
	mux.HandleFunc("/diagrams/d-sm", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "d-sm",
			"name":          "Order Lifecycle",
			"type":          "StateDiagram",
			"documentation": "",
			"nodes": []map[string]any{
				{
					"id":             "sh-1",
					"modelElementId": "st-1",
					"name":           "Active",
					"shapeType":      "State2",
					"modelType":      "State2",
					"parentId":       "",
					"stereotypes":    []string{},
					"stateMachine": map[string]any{
						"entry":       "init()",
						"isComposite": true,
					},
				},
			},
			"edges": []map[string]any{
				{
					"id":             "conn-1",
					"modelElementId": "tr-1",
					"name":           "",
					"shapeType":      "Transition2",
					"modelType":      "Transition2",
					"sourceId":       "sh-1",
					"targetId":       "sh-1",
					"stateMachine": map[string]any{
						"trigger": "go",
						"guard":   "ok",
						"effect":  "run()",
						"kind":    "local",
					},
				},
			},
		})
	})

	ts := httptest.NewServer(mux)
	defer ts.Close()

	// Default write-enabled server: verify tool count stays 28 and payloads map snake_case -> camelCase.
	client, err := vpclient.NewClient(ts.URL, ts.Client())
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}
	srv := mcpserver.New(client, "0.4.0-test")

	ctx := context.Background()
	t1, t2 := mcp.NewInMemoryTransports()
	if _, err := srv.Connect(ctx, t1, nil); err != nil {
		t.Fatalf("server connect: %v", err)
	}
	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "test", Version: "1.0.0"}, nil)
	session, err := mcpClient.Connect(ctx, t2, nil)
	if err != nil {
		t.Fatalf("client connect: %v", err)
	}
	defer session.Close()

	tools, err := session.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("ListTools: %v", err)
	}
	if len(tools.Tools) != 28 {
		t.Fatalf("expected 28 tools, got %d", len(tools.Tools))
	}

	// vp_create_element with state_machine payload
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "State",
			"name":       "Active",
			"state_machine": map[string]any{
				"entry":       "init()",
				"do_activity": "poll()",
				"exit":        "cleanup()",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_element failed: err=%v res=%+v", err, res)
	}
	smSent, ok := capturedCreateElement["stateMachine"].(map[string]any)
	if !ok || smSent["entry"] != "init()" || smSent["doActivity"] != "poll()" || smSent["exit"] != "cleanup()" {
		t.Fatalf("unexpected stateMachine JSON sent to bridge: %+v", capturedCreateElement)
	}

	// vp_update_element with activity & state_machine payloads
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "tr-1",
			"activity": map[string]any{
				"guard": "x > 0",
			},
			"state_machine": map[string]any{
				"trigger": "go",
				"guard":   "ok",
				"effect":  "run()",
				"kind":    "local",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_update_element failed: err=%v res=%+v", err, res)
	}
	if capturedUpdateElement["activity"].(map[string]any)["guard"] != "x > 0" {
		t.Fatalf("unexpected activity update JSON: %+v", capturedUpdateElement)
	}
	if capturedUpdateElement["stateMachine"].(map[string]any)["kind"] != "local" {
		t.Fatalf("unexpected stateMachine update JSON: %+v", capturedUpdateElement)
	}

	// vp_create_relationship with activity payload
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "ObjectFlow",
			"from_id":           "a-1",
			"to_id":             "o-1",
			"activity": map[string]any{
				"guard": "valid",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_relationship failed: err=%v res=%+v", err, res)
	}
	if capturedCreateRel["activity"].(map[string]any)["guard"] != "valid" {
		t.Fatalf("unexpected relationship activity JSON: %+v", capturedCreateRel)
	}

	// Read-only server: verify 13 tools and stateMachine fields are exposed on vp_get_diagram.
	roSrv := mcpserver.New(client, "0.4.0-test", mcpserver.Options{ReadOnly: true})
	rt1, rt2 := mcp.NewInMemoryTransports()
	if _, err := roSrv.Connect(ctx, rt1, nil); err != nil {
		t.Fatalf("ro server connect: %v", err)
	}
	roClient := mcp.NewClient(&mcp.Implementation{Name: "test-ro", Version: "1.0.0"}, nil)
	roSession, err := roClient.Connect(ctx, rt2, nil)
	if err != nil {
		t.Fatalf("ro client connect: %v", err)
	}
	defer roSession.Close()

	roTools, err := roSession.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("ro ListTools: %v", err)
	}
	if len(roTools.Tools) != 13 {
		t.Fatalf("expected 13 read-only tools, got %d", len(roTools.Tools))
	}

	diagRes, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_diagram",
		Arguments: map[string]any{"diagram_id": "d-sm"},
	})
	if err != nil || diagRes.IsError {
		t.Fatalf("ro vp_get_diagram failed: err=%v res=%+v", err, diagRes)
	}
	var graph vpclient.DiagramGraph
	text := diagRes.Content[0].(*mcp.TextContent).Text
	if err := json.Unmarshal([]byte(text), &graph); err != nil {
		t.Fatalf("unmarshal diagram: %v", err)
	}
	if len(graph.Nodes) != 1 || graph.Nodes[0].StateMachine == nil || graph.Nodes[0].StateMachine.Entry != "init()" {
		t.Fatalf("expected stateMachine node summary in read-only mode, got %+v", graph.Nodes)
	}
	if len(graph.Edges) != 1 || graph.Edges[0].StateMachine == nil || graph.Edges[0].StateMachine.Kind != "local" {
		t.Fatalf("expected stateMachine edge summary in read-only mode, got %+v", graph.Edges)
	}
}
