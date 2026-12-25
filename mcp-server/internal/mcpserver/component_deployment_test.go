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

func TestComponentAndDeploymentToolWiringAndReadOnlyExposure(t *testing.T) {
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
			"id":            "port-1",
			"name":          "apiIn",
			"modelType":     "Port",
			"parentId":      "cmp-1",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"component": map[string]any{
				"isService":    true,
				"isBehavior":   true,
				"isConjugated": false,
				"typeId":       "if-1",
				"typeName":     "PaymentAPI",
				"ownerId":      "cmp-1",
				"multiplicity": "1",
				"visibility":   "public",
			},
		})
	})
	mux.HandleFunc("/elements/ds-1", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.Method == http.MethodPatch {
			if err := json.NewDecoder(r.Body).Decode(&capturedUpdateElement); err != nil {
				http.Error(w, err.Error(), http.StatusBadRequest)
				return
			}
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "ds-1",
			"name":          "ProdDeploy",
			"modelType":     "DeploymentSpecification",
			"parentId":      "art-1",
			"childIds":      []string{},
			"stereotypes":   []string{},
			"documentation": "",
			"deployment": map[string]any{
				"fileName":           "deploy.yaml",
				"deploymentLocation": "/etc/app",
				"executionLocation":  "/opt/app",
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
			"id":          "man-1",
			"modelType":   "Dependency",
			"name":        "manifests",
			"fromId":      "art-1",
			"toId":        "cmp-1",
			"stereotypes": []string{"manifest"},
			"deployment": map[string]any{
				"isManifestation": true,
			},
		})
	})
	mux.HandleFunc("/diagrams/d-comp", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "d-comp",
			"name":          "Checkout Components",
			"type":          "ComponentDiagram",
			"documentation": "",
			"nodes": []map[string]any{
				{
					"id":             "sh-port",
					"modelElementId": "port-1",
					"name":           "apiIn",
					"shapeType":      "Port",
					"modelType":      "Port",
					"parentId":       "sh-cmp",
					"stereotypes":    []string{},
					"component": map[string]any{
						"parentId":     "cmp-1",
						"isService":    true,
						"isBehavior":   true,
						"isConjugated": false,
						"typeName":     "PaymentAPI",
						"multiplicity": "1",
					},
				},
			},
			"edges": []map[string]any{
				{
					"id":             "conn-1",
					"modelElementId": "c-1",
					"name":           "wire",
					"shapeType":      "Connector",
					"modelType":      "Connector",
					"sourceId":       "sh-port",
					"targetId":       "sh-port-2",
					"component": map[string]any{
						"kind": "connector",
					},
				},
			},
		})
	})
	mux.HandleFunc("/diagrams/d-dep", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"id":            "d-dep",
			"name":          "Prod Topology",
			"type":          "DeploymentDiagram",
			"documentation": "",
			"nodes": []map[string]any{
				{
					"id":             "sh-node",
					"modelElementId": "n-1",
					"name":           "AppHost",
					"shapeType":      "Node",
					"modelType":      "Node",
					"parentId":       "",
					"stereotypes":    []string{"device"},
					"deployment": map[string]any{
						"isActive": true,
					},
				},
			},
			"edges": []map[string]any{
				{
					"id":             "conn-m",
					"modelElementId": "man-1",
					"name":           "manifests",
					"shapeType":      "Dependency",
					"modelType":      "Dependency",
					"sourceId":       "sh-art",
					"targetId":       "sh-cmp",
					"deployment": map[string]any{
						"isManifestation": true,
					},
				},
			},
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

	// Verify tool descriptions document stereotypes for device/executionEnvironment & Association communication paths.
	foundCreateElemDoc := false
	foundCreateRelDoc := false
	for _, tool := range tools.Tools {
		if tool.Name == "vp_create_element" {
			if !strings.Contains(tool.Description, "device") || !strings.Contains(tool.Description, "executionEnvironment") {
				t.Errorf("vp_create_element description must document device/executionEnvironment stereotypes: %s", tool.Description)
			}
			foundCreateElemDoc = true
		}
		if tool.Name == "vp_create_relationship" {
			if !strings.Contains(tool.Description, "communication paths") || !strings.Contains(tool.Description, "Manifestation") {
				t.Errorf("vp_create_relationship description must document Association communication paths & Manifestation: %s", tool.Description)
			}
			foundCreateRelDoc = true
		}
	}
	if !foundCreateElemDoc || !foundCreateRelDoc {
		t.Fatalf("missing expected tools in ListTools")
	}

	// vp_create_element with component payload (snake_case -> camelCase)
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_element",
		Arguments: map[string]any{
			"model_type": "Port",
			"name":       "apiIn",
			"parent_id":  "cmp-1",
			"component": map[string]any{
				"type_id":       "if-1",
				"is_service":    true,
				"is_behavior":   true,
				"is_conjugated": false,
				"multiplicity":  "1",
				"visibility":    "public",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_element failed: err=%v res=%+v", err, res)
	}
	compSent, ok := capturedCreateElement["component"].(map[string]any)
	if !ok || compSent["typeId"] != "if-1" || compSent["isService"] != true || compSent["isBehavior"] != true {
		t.Fatalf("unexpected component JSON sent to bridge: %+v", capturedCreateElement)
	}

	// vp_update_element with deployment payload
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_update_element",
		Arguments: map[string]any{
			"element_id": "ds-1",
			"deployment": map[string]any{
				"file_name":           "deploy.yaml",
				"deployment_location": "/etc/app",
				"execution_location":  "/opt/app",
			},
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_update_element failed: err=%v res=%+v", err, res)
	}
	depSent, ok := capturedUpdateElement["deployment"].(map[string]any)
	if !ok || depSent["fileName"] != "deploy.yaml" || depSent["deploymentLocation"] != "/etc/app" || depSent["executionLocation"] != "/opt/app" {
		t.Fatalf("unexpected deployment update JSON: %+v", capturedUpdateElement)
	}

	// vp_create_relationship with Manifestation
	res, err = session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_create_relationship",
		Arguments: map[string]any{
			"relationship_type": "Manifestation",
			"from_id":           "art-1",
			"to_id":             "cmp-1",
			"name":              "manifests",
		},
	})
	if err != nil || res.IsError {
		t.Fatalf("vp_create_relationship failed: err=%v res=%+v", err, res)
	}
	if capturedCreateRel["relationshipType"] != "Manifestation" {
		t.Fatalf("unexpected relationship JSON: %+v", capturedCreateRel)
	}

	// Read-only mode: verify 13 tools and component/deployment projections on vp_get_diagram and vp_get_element.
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

	compDiagRes, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_diagram",
		Arguments: map[string]any{"diagram_id": "d-comp"},
	})
	if err != nil || compDiagRes.IsError {
		t.Fatalf("ro vp_get_diagram(d-comp) failed: err=%v res=%+v", err, compDiagRes)
	}
	var compGraph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(compDiagRes.Content[0].(*mcp.TextContent).Text), &compGraph); err != nil {
		t.Fatalf("unmarshal comp diagram: %v", err)
	}
	if len(compGraph.Nodes) != 1 || compGraph.Nodes[0].Component == nil || compGraph.Nodes[0].Component.TypeName != "PaymentAPI" {
		t.Fatalf("expected component node summary in read-only mode, got %+v", compGraph.Nodes)
	}
	if len(compGraph.Edges) != 1 || compGraph.Edges[0].Component == nil || compGraph.Edges[0].Component.Kind != "connector" {
		t.Fatalf("expected component edge summary in read-only mode, got %+v", compGraph.Edges)
	}

	depDiagRes, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_diagram",
		Arguments: map[string]any{"diagram_id": "d-dep"},
	})
	if err != nil || depDiagRes.IsError {
		t.Fatalf("ro vp_get_diagram(d-dep) failed: err=%v res=%+v", err, depDiagRes)
	}
	var depGraph vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(depDiagRes.Content[0].(*mcp.TextContent).Text), &depGraph); err != nil {
		t.Fatalf("unmarshal dep diagram: %v", err)
	}
	if len(depGraph.Nodes) != 1 || depGraph.Nodes[0].Deployment == nil || depGraph.Nodes[0].Deployment.IsActive == nil || !*depGraph.Nodes[0].Deployment.IsActive {
		t.Fatalf("expected deployment node summary in read-only mode, got %+v", depGraph.Nodes)
	}
	if len(depGraph.Edges) != 1 || depGraph.Edges[0].Deployment == nil || depGraph.Edges[0].Deployment.IsManifestation == nil || !*depGraph.Edges[0].Deployment.IsManifestation {
		t.Fatalf("expected deployment edge summary in read-only mode, got %+v", depGraph.Edges)
	}

	elemRes, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_get_element",
		Arguments: map[string]any{"element_id": "ds-1"},
	})
	if err != nil || elemRes.IsError {
		t.Fatalf("ro vp_get_element(ds-1) failed: err=%v res=%+v", err, elemRes)
	}
	var dsElem vpclient.ElementDetails
	if err := json.Unmarshal([]byte(elemRes.Content[0].(*mcp.TextContent).Text), &dsElem); err != nil {
		t.Fatalf("unmarshal element: %v", err)
	}
	if dsElem.Deployment == nil || dsElem.Deployment.DeploymentLocation != "/etc/app" {
		t.Fatalf("expected deployment details in read-only mode, got %+v", dsElem.Deployment)
	}
}
