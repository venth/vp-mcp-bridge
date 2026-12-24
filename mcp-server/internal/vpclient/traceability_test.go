package vpclient_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestClientTraceabilityEndpointsAndElementSummary(t *testing.T) {
	var lastMethod, lastPath, lastQuery string
	var lastBody map[string]any

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		lastMethod = r.Method
		lastPath = r.URL.Path
		lastQuery = r.URL.RawQuery
		lastBody = nil
		if r.Body != nil && r.Method == http.MethodPost {
			_ = json.NewDecoder(r.Body).Decode(&lastBody)
		}
		w.Header().Set("Content-Type", "application/json")

		switch {
		case r.Method == http.MethodGet && r.URL.Path == "/elements/uc-1/traceability":
			_, _ = w.Write([]byte(`{
				"root_element_id": "uc-1",
				"direction": "downstream",
				"max_depth": 2,
				"truncated": false,
				"nodes": [
					{"id": "uc-1", "name": "Place Order", "model_type": "UseCase", "package_path": "Domain", "depth": 0},
					{"id": "task-1", "name": "Validate Order", "model_type": "BPTask", "package_path": "Process", "depth": 1}
				],
				"links": [
					{"kind": "transit", "source_id": "uc-1", "target_id": "task-1"}
				]
			}`))
		case r.Method == http.MethodPost && r.URL.Path == "/traceability-links":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"created": true,
				"already_exists": false,
				"kind": "trace",
				"source_id": "uc-1",
				"target_id": "cls-1",
				"relationship_id": "dep-1"
			}`))
		case r.Method == http.MethodDelete && r.URL.Path == "/traceability-links":
			_, _ = w.Write([]byte(`{
				"deleted": true,
				"kind": "trace",
				"source_id": "uc-1",
				"target_id": "cls-1",
				"relationship_id": "dep-1"
			}`))
		case r.Method == http.MethodGet && r.URL.Path == "/elements/uc-1":
			_, _ = w.Write([]byte(`{
				"id": "uc-1",
				"name": "Place Order",
				"modelType": "UseCase",
				"parentId": "",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"traceability": {
					"upstream": [],
					"downstream": [
						{"kind": "transit", "element_id": "task-1", "element_name": "Validate Order", "element_type": "BPTask"}
					]
				}
			}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	graph, err := client.GetTraceability(ctx, "uc-1", vpclient.GetTraceabilityOptions{
		Direction: "downstream",
		MaxDepth:  2,
		LinkKinds: []string{"transit", "trace"},
		MaxNodes:  150,
	})
	if err != nil {
		t.Fatalf("GetTraceability failed: %v", err)
	}
	if lastMethod != http.MethodGet || lastPath != "/elements/uc-1/traceability" ||
		lastQuery != "direction=downstream&linkKinds=transit%2Ctrace&maxDepth=2&maxNodes=150" {
		t.Fatalf("unexpected GetTraceability request: %s %s?%s", lastMethod, lastPath, lastQuery)
	}
	if graph.RootElementID != "uc-1" || len(graph.Nodes) != 2 || len(graph.Links) != 1 {
		t.Fatalf("unexpected graph: %+v", graph)
	}

	created, err := client.CreateTraceabilityLink(ctx, vpclient.CreateTraceabilityLinkRequest{
		SourceID:      "uc-1",
		TargetID:      "cls-1",
		Kind:          "trace",
		Name:          "realizes",
		Documentation: "doc",
	})
	if err != nil {
		t.Fatalf("CreateTraceabilityLink failed: %v", err)
	}
	if lastMethod != http.MethodPost || lastPath != "/traceability-links" || lastBody["source_id"] != "uc-1" {
		t.Fatalf("unexpected CreateTraceabilityLink request: %s %s body=%+v", lastMethod, lastPath, lastBody)
	}
	if !created.Created || created.AlreadyExists || created.RelationshipID != "dep-1" {
		t.Fatalf("unexpected create result: %+v", created)
	}

	deleted, err := client.DeleteTraceabilityLink(ctx, vpclient.DeleteTraceabilityLinkRequest{
		SourceID:       "uc-1",
		TargetID:       "cls-1",
		Kind:           "trace",
		RelationshipID: "dep-1",
	})
	if err != nil {
		t.Fatalf("DeleteTraceabilityLink failed: %v", err)
	}
	if lastMethod != http.MethodDelete || lastPath != "/traceability-links" ||
		lastQuery != "kind=trace&relationshipId=dep-1&sourceId=uc-1&targetId=cls-1" {
		t.Fatalf("unexpected DeleteTraceabilityLink request: %s %s?%s", lastMethod, lastPath, lastQuery)
	}
	if !deleted.Deleted || deleted.RelationshipID != "dep-1" {
		t.Fatalf("unexpected delete result: %+v", deleted)
	}

	elem, err := client.GetElement(ctx, "uc-1", vpclient.GetElementOptions{})
	if err != nil {
		t.Fatalf("GetElement failed: %v", err)
	}
	if elem.Traceability == nil || len(elem.Traceability.Downstream) != 1 || elem.Traceability.Downstream[0].ElementID != "task-1" {
		t.Fatalf("unexpected element traceability: %+v", elem.Traceability)
	}
}
