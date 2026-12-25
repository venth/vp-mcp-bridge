package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestRequirementsAndTestCasesToolWiringAndReadOnlyExposure(t *testing.T) {
	var capturedCreateElement map[string]any
	var capturedUpdateElement map[string]any
	var capturedCreateRel map[string]any
	var capturedTraceQuery string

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
			"id":            "req-1",
			"name":          "AuthReq",
			"modelType":     "Requirement",
			"parentId":      "",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"requirement": map[string]any{
				"requirementId": "REQ-001",
				"text":          "Users must authenticate with MFA",
				"source":        "Security",
				"kind":          "Functional",
				"verifyMethod":  "Test",
				"risk":          "High",
			},
		})
	})
	mux.HandleFunc("/elements/tc-1", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.Method == http.MethodPatch {
			if err := json.NewDecoder(r.Body).Decode(&capturedUpdateElement); err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "tc-1",
			"name":          "LoginTest",
			"modelType":     "TestCase",
			"parentId":      "",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"testCase": map[string]any{
				"modelId":   "req-1",
				"modelName": "AuthReq",
				"steps": []map[string]any{
					{
						"name":            "Step 1",
						"procedure":       "Enter password",
						"expectedResults": "MFA challenge",
						"steps": []map[string]any{
							{
								"name":            "Sub 1.1",
								"procedure":       "Enter TOTP",
								"expectedResults": "Session started",
							},
						},
					},
				},
			},
		})
	})
	mux.HandleFunc("/elements/req-1/traceability", func(w http.ResponseWriter, r *http.Request) {
		capturedTraceQuery = r.URL.RawQuery
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"root_element_id": "req-1",
			"direction":       "both",
			"max_depth":       2,
			"truncated":       false,
			"nodes": []map[string]any{
				{"id": "req-1", "name": "AuthReq", "model_type": "Requirement", "package_path": "", "depth": 0},
				{"id": "tc-1", "name": "LoginTest", "model_type": "TestCase", "package_path": "", "depth": 1},
			},
			"links": []map[string]any{
				{
					"kind":              "requirement",
					"source_id":         "req-1",
					"target_id":         "tc-1",
					"relationship_type": "TestCaseModel",
				},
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
			"id":          "rel-1",
			"modelType":   "Satisfy",
			"name":        "",
			"fromId":      "cmp-1",
			"toId":        "req-1",
			"stereotypes": []string{},
		})
	})
	mux.HandleFunc("/diagrams/d-req", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "d-req",
			"name":          "Security Requirements",
			"type":          "RequirementDiagram",
			"documentation": "",
			"nodes": []map[string]any{
				{
					"id":             "sh-req",
					"modelElementId": "req-1",
					"name":           "AuthReq",
					"shapeType":      "Requirement",
					"modelType":      "Requirement",
					"parentId":       "",
					"stereotypes":    []string{},
					"requirement": map[string]any{
						"requirementId": "REQ-001",
						"text":          "Users must authenticate with MFA",
						"kind":          "Functional",
						"verifyMethod":  "Test",
						"risk":          "High",
					},
				},
				{
					"id":             "sh-tc",
					"modelElementId": "tc-1",
					"name":           "LoginTest",
					"shapeType":      "TestCase",
					"modelType":      "TestCase",
					"parentId":       "",
					"stereotypes":    []string{},
					"testCase": map[string]any{
						"modelId":   "req-1",
						"stepCount": 2,
					},
				},
			},
			"edges": []map[string]any{},
		})
	})

	ts := httptest.NewServer(mux)
	defer ts.Close()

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

	// Verify tool descriptions mention Requirement, TestCase, RequirementDerive, and link_kinds 'requirement'.
	for _, tool := range tools.Tools {
		switch tool.Name {
		case "vp_create_element":
			if !strings.Contains(tool.Description, "Requirement") || !strings.Contains(tool.Description, "TestCase") || !strings.Contains(tool.Description, "Verify") {
				t.Errorf("vp_create_element description must document Requirement, TestCase, and Verify: %s", tool.Description)
			}
			if strings.Contains(tool.Description, "model_id") {
				t.Errorf("vp_create_element description must not mention test_case.model_id: %s", tool.Description)
			}
		case "vp_update_element":
			if strings.Contains(tool.Description, "model_id") {
				t.Errorf("vp_update_element description must not mention test_case.model_id: %s", tool.Description)
			}
		case "vp_create_relationship":
			if !strings.Contains(tool.Description, "RequirementDerive") || !strings.Contains(tool.Description, "Satisfy") || !strings.Contains(tool.Description, "Verify (TestCase -> Requirement)") || !strings.Contains(tool.Description, "RQTrace (Class -> Requirement") {
				t.Errorf("vp_create_relationship description must document verified requirement relationship directions: %s", tool.Description)
			}
		case "vp_get_traceability":
			if !strings.Contains(tool.Description, "requirement") {
				t.Errorf("vp_get_traceability description must document 'requirement' link kind: %s", tool.Description)
			}
		}
	}

	// vp_create_element with requirement payload (snake_case -> camelCase)
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "Requirement",
			"name":       "AuthReq",
			"requirement": map[string]any{
				"requirement_id": "REQ-001",
				"text":           "Users must authenticate with MFA",
				"source":         "Security",
				"kind":           "Functional",
				"verify_method":  "Test",
				"risk":           "High",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_element failed: err=%v res=%+v", err, res)
	}
	reqSent, ok := capturedCreateElement["requirement"].(map[string]any)
	if !ok || reqSent["requirementId"] != "REQ-001" || reqSent["verifyMethod"] != "Test" {
		t.Fatalf("unexpected requirement JSON sent to bridge: %+v", capturedCreateElement)
	}

	// vp_update_element with test_case payload including recursive steps (snake_case -> camelCase; steps only)
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "tc-1",
			"test_case": map[string]any{
				"steps": []map[string]any{
					{
						"name":             "Step 1",
						"procedure":        "Enter password",
						"expected_results": "MFA challenge",
						"steps": []map[string]any{
							{
								"name":             "Sub 1.1",
								"procedure":        "Enter TOTP",
								"expected_results": "Session started",
							},
						},
					},
				},
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_update_element failed: err=%v res=%+v", err, res)
	}
	tcSent, ok := capturedUpdateElement["testCase"].(map[string]any)
	if !ok {
		t.Fatalf("unexpected testCase JSON sent to bridge: %+v", capturedUpdateElement)
	}
	if _, hasModelID := tcSent["modelId"]; hasModelID {
		t.Fatalf("write testCase JSON must not include modelId: %+v", tcSent)
	}
	stepsSent, ok := tcSent["steps"].([]any)
	if !ok || len(stepsSent) != 1 {
		t.Fatalf("expected 1 top-level step sent, got %+v", tcSent["steps"])
	}
	firstStep := stepsSent[0].(map[string]any)
	if firstStep["expectedResults"] != "MFA challenge" {
		t.Fatalf("expected camelCase expectedResults, got %+v", firstStep)
	}

	// vp_create_relationship with Satisfy
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "Satisfy",
			"from_id":           "cmp-1",
			"to_id":             "req-1",
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_relationship failed: err=%v res=%+v", err, res)
	}
	if capturedCreateRel["relationshipType"] != "Satisfy" {
		t.Fatalf("unexpected relationship JSON: %+v", capturedCreateRel)
	}

	// Read-only mode: verify 13 tools, requirement/testCase projections, and link_kinds=["requirement"].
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
		Arguments: map[string]any{"diagram_id": "d-req"},
	})
	if err != nil || diagRes.IsError {
		t.Fatalf("ro vp_get_diagram failed: err=%v res=%+v", err, diagRes)
	}
	var diagGraph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(extractText(t, diagRes)), &diagGraph); err != nil {
		t.Fatalf("unmarshal diagram: %v", err)
	}
	if len(diagGraph.Nodes) != 2 || diagGraph.Nodes[0].Requirement == nil || diagGraph.Nodes[1].TestCase == nil {
		t.Fatalf("expected requirement and testCase node summaries, got %+v", diagGraph.Nodes)
	}

	traceRes, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_traceability",
		Arguments: map[string]any{
			"element_id": "req-1",
			"link_kinds": []string{"requirement"},
		},
	})
	if err != nil || traceRes.IsError {
		t.Fatalf("ro vp_get_traceability failed: err=%v res=%+v", err, traceRes)
	}
	if !strings.Contains(capturedTraceQuery, "linkKinds=requirement") {
		t.Errorf("expected linkKinds=requirement query param, got %q", capturedTraceQuery)
	}
	var traceGraph vpclient.TraceabilityGraph
	if err := json.Unmarshal([]byte(extractText(t, traceRes)), &traceGraph); err != nil {
		t.Fatalf("unmarshal traceability: %v", err)
	}
	if len(traceGraph.Links) != 1 || traceGraph.Links[0].RelationshipType != "TestCaseModel" {
		t.Fatalf("expected TestCaseModel relationship_type, got %+v", traceGraph.Links)
	}
}
