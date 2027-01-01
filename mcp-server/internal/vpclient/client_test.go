package vpclient_test

import (
	"context"
	"encoding/json"
	"errors"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestBaseURLFromEnv(t *testing.T) {
	t.Run("defaults when unset", func(t *testing.T) {
		t.Setenv(vpclient.EnvBridgeURL, "")
		if got := vpclient.BaseURLFromEnv(); got != vpclient.DefaultBaseURL {
			t.Fatalf("got %q, want %q", got, vpclient.DefaultBaseURL)
		}
	})

	t.Run("uses trimmed env value", func(t *testing.T) {
		t.Setenv(vpclient.EnvBridgeURL, "  http://127.0.0.1:21000/  ")
		if got := vpclient.BaseURLFromEnv(); got != "http://127.0.0.1:21000" {
			t.Fatalf("got %q, want %q", got, "http://127.0.0.1:21000")
		}
	})
}

func TestClientHealth(t *testing.T) {
	t.Run("parses version metadata when present", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if r.Method != http.MethodGet || r.URL.Path != "/health" {
				t.Errorf("unexpected request: %s %s", r.Method, r.URL.String())
			}
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": true,
				"projectName":   "Payments",
				"pluginVersion": "0.4.0",
				"vpVersion":     "18.1",
			})
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.Health(context.Background())
		if err != nil {
			t.Fatalf("Health failed: %v", err)
		}
		if got.Status != "ok" || !got.ProjectLoaded || got.ProjectName != "Payments" ||
			got.PluginVersion != "0.4.0" || got.VpVersion != "18.1" {
			t.Fatalf("unexpected health status: %+v", got)
		}
	})

	t.Run("remains backward-compatible when version fields are absent", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":        "ok",
				"projectLoaded": false,
				"projectName":   "",
			})
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.Health(context.Background())
		if err != nil {
			t.Fatalf("Health failed: %v", err)
		}
		if got.Status != "ok" || got.ProjectLoaded || got.PluginVersion != "" || got.VpVersion != "" {
			t.Fatalf("unexpected health status: %+v", got)
		}
	})
}

func TestClientListDiagrams(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet || r.URL.Path != "/diagrams" {
			t.Errorf("unexpected request: %s %s", r.Method, r.URL.String())
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode([]map[string]any{
			{"id": "d-1", "name": "Domain Model", "type": "ClassDiagram"},
			{"id": "d-2", "name": "Checkout Flow", "type": "SequenceDiagram"},
		})
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	got, err := client.ListDiagrams(context.Background())
	if err != nil {
		t.Fatalf("ListDiagrams failed: %v", err)
	}
	if len(got) != 2 {
		t.Fatalf("got %d diagrams, want 2", len(got))
	}
	if got[0].ID != "d-1" || got[0].Name != "Domain Model" || got[0].Type != "ClassDiagram" {
		t.Fatalf("unexpected diagram[0]: %+v", got[0])
	}
}

func TestClientGetDiagram(t *testing.T) {
	t.Run("default flags false and path escaping", func(t *testing.T) {
		var gotRawPath string
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotRawPath = r.URL.EscapedPath()
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "diag:1/2",
				"name": "System",
				"type": "ComponentDiagram",
				"documentation": "",
				"nodes": [
					{
						"id": "n1",
						"modelElementId": "m1",
						"name": "API",
						"shapeType": "Component",
						"modelType": "Component",
						"parentId": "",
						"stereotypes": ["service"]
					}
				],
				"edges": [
					{
						"id": "e1",
						"modelElementId": "me1",
						"name": "calls",
						"shapeType": "Dependency",
						"modelType": "Dependency",
						"sourceId": "n1",
						"targetId": "n2"
					}
				]
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetDiagram(context.Background(), "diag:1/2", vpclient.GetDiagramOptions{})
		if err != nil {
			t.Fatalf("GetDiagram failed: %v", err)
		}
		if gotRawPath != "/diagrams/diag:1%2F2" {
			t.Fatalf("got escaped path %q, want %q", gotRawPath, "/diagrams/diag:1%2F2")
		}
		if gotQuery != "includeBounds=false&includeDocs=false" {
			t.Fatalf("got query %q, want %q", gotQuery, "includeBounds=false&includeDocs=false")
		}
		if got.ID != "diag:1/2" || len(got.Nodes) != 1 || len(got.Edges) != 1 {
			t.Fatalf("unexpected diagram graph: %+v", got)
		}
		if got.Nodes[0].Bounds != nil || got.Nodes[0].Documentation != nil {
			t.Fatalf("expected optional node fields to be nil, got %+v", got.Nodes[0])
		}
		if got.Edges[0].Documentation != nil {
			t.Fatalf("expected optional edge documentation to be nil, got %+v", got.Edges[0])
		}
	})

	t.Run("includeBounds and includeDocs true", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "d1",
				"name": "System",
				"type": "ClassDiagram",
				"documentation": "Diagram doc",
				"nodes": [
					{
						"id": "n1",
						"modelElementId": "m1",
						"name": "Order",
						"shapeType": "Class",
						"modelType": "Class",
						"parentId": "pkg1",
						"stereotypes": [],
						"documentation": "Order entity",
						"bounds": {"x": 10, "y": 20, "width": 120, "height": 80},
						"classifierId": "cls-order",
						"subDiagramIds": ["sub-1", "sub-2"]
					},
					{
						"id": "n2",
						"modelElementId": "m2",
						"name": "PaymentCheck",
						"shapeType": "CombinedFragment",
						"modelType": "CombinedFragment",
						"parentId": "",
						"stereotypes": [],
						"operator": "alt",
						"guard": "[amount > 0]"
					}
				],
				"edges": [
					{
						"id": "e1",
						"modelElementId": "me1",
						"name": "owns",
						"shapeType": "Association",
						"modelType": "Association",
						"sourceId": "n1",
						"targetId": "n2",
						"documentation": "1 to many",
						"message": {
							"messageKind": "synch",
							"sequenceNumber": "1.2",
							"guard": "[amount > 0]",
							"operationId": "op-1",
							"operationName": "charge"
						}
					}
				]
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetDiagram(context.Background(), "d1", vpclient.GetDiagramOptions{
			IncludeBounds: true,
			IncludeDocs:   true,
		})
		if err != nil {
			t.Fatalf("GetDiagram failed: %v", err)
		}
		if gotQuery != "includeBounds=true&includeDocs=true" {
			t.Fatalf("got query %q, want %q", gotQuery, "includeBounds=true&includeDocs=true")
		}
		if got.Nodes[0].Bounds == nil || got.Nodes[0].Bounds.Width != 120 || got.Nodes[0].Bounds.Height != 80 {
			t.Fatalf("unexpected bounds: %+v", got.Nodes[0].Bounds)
		}
		if got.Nodes[0].Documentation == nil || *got.Nodes[0].Documentation != "Order entity" {
			t.Fatalf("unexpected node documentation: %+v", got.Nodes[0].Documentation)
		}
		if got.Nodes[0].Operator != nil || got.Nodes[0].Guard != nil {
			t.Fatalf("expected nil operator/guard on regular node, got %+v", got.Nodes[0])
		}
		if got.Nodes[0].ClassifierID != "cls-order" {
			t.Fatalf("got classifierId %q, want %q", got.Nodes[0].ClassifierID, "cls-order")
		}
		if len(got.Nodes[0].SubDiagramIDs) != 2 || got.Nodes[0].SubDiagramIDs[0] != "sub-1" || got.Nodes[0].SubDiagramIDs[1] != "sub-2" {
			t.Fatalf("unexpected subDiagramIds: %+v", got.Nodes[0].SubDiagramIDs)
		}
		if len(got.Nodes) != 2 {
			t.Fatalf("got %d nodes, want 2", len(got.Nodes))
		}
		if got.Nodes[1].ClassifierID != "" {
			t.Fatalf("expected empty classifierId when omitted, got %q", got.Nodes[1].ClassifierID)
		}
		if len(got.Nodes[1].SubDiagramIDs) != 0 {
			t.Fatalf("expected empty subDiagramIds when omitted, got %+v", got.Nodes[1].SubDiagramIDs)
		}
		if got.Nodes[1].Operator == nil || *got.Nodes[1].Operator != "alt" {
			t.Fatalf("unexpected operator: %+v", got.Nodes[1].Operator)
		}
		if got.Nodes[1].Guard == nil || *got.Nodes[1].Guard != "[amount > 0]" {
			t.Fatalf("unexpected guard: %+v", got.Nodes[1].Guard)
		}
		if got.Edges[0].Documentation == nil || *got.Edges[0].Documentation != "1 to many" {
			t.Fatalf("unexpected edge documentation: %+v", got.Edges[0].Documentation)
		}
		if got.Edges[0].Message == nil || got.Edges[0].Message.MessageKind != "synch" || got.Edges[0].Message.SequenceNumber != "1.2" || got.Edges[0].Message.OperationID != "op-1" || got.Edges[0].Message.OperationName != "charge" {
			t.Fatalf("unexpected edge message details: %+v", got.Edges[0].Message)
		}
	})

	t.Run("rejects empty diagram id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		_, err = client.GetDiagram(context.Background(), "   ", vpclient.GetDiagramOptions{})
		if err == nil || !strings.Contains(err.Error(), "diagram") {
			t.Fatalf("expected validation error for empty diagram id, got: %v", err)
		}
	})
}

func TestClientGetActiveDiagram(t *testing.T) {
	t.Run("fetches active diagram with default flags false", func(t *testing.T) {
		var gotPath string
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotPath = r.URL.Path
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "d-active",
				"name": "Checkout Sequence",
				"type": "InteractionDiagram",
				"documentation": "",
				"nodes": [
					{
						"id": "n1",
						"modelElementId": "m1",
						"name": "alt",
						"shapeType": "CombinedFragment",
						"modelType": "CombinedFragment",
						"parentId": "",
						"stereotypes": [],
						"operator": "alt",
						"guard": "[valid]"
					}
				],
				"edges": []
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetActiveDiagram(context.Background(), false, false)
		if err != nil {
			t.Fatalf("GetActiveDiagram failed: %v", err)
		}
		if gotPath != "/diagrams/active" {
			t.Fatalf("got path %q, want %q", gotPath, "/diagrams/active")
		}
		if gotQuery != "includeBounds=false&includeDocs=false" {
			t.Fatalf("got query %q, want %q", gotQuery, "includeBounds=false&includeDocs=false")
		}
		if got.ID != "d-active" || got.Type != "InteractionDiagram" || len(got.Nodes) != 1 {
			t.Fatalf("unexpected active diagram: %+v", got)
		}
		if got.Nodes[0].Operator == nil || *got.Nodes[0].Operator != "alt" {
			t.Fatalf("unexpected operator: %+v", got.Nodes[0].Operator)
		}
		if got.Nodes[0].Guard == nil || *got.Nodes[0].Guard != "[valid]" {
			t.Fatalf("unexpected guard: %+v", got.Nodes[0].Guard)
		}
	})

	t.Run("fetches active diagram with includeBounds and includeDocs true", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "d-active",
				"name": "Active",
				"type": "ClassDiagram",
				"documentation": "Active doc",
				"nodes": [],
				"edges": []
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetActiveDiagram(context.Background(), true, true)
		if err != nil {
			t.Fatalf("GetActiveDiagram failed: %v", err)
		}
		if gotQuery != "includeBounds=true&includeDocs=true" {
			t.Fatalf("got query %q, want %q", gotQuery, "includeBounds=true&includeDocs=true")
		}
		if got.Documentation != "Active doc" {
			t.Fatalf("unexpected documentation: %q", got.Documentation)
		}
	})

	t.Run("returns 404 APIError when no active diagram is open", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusNotFound)
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":  404,
				"error":   "Not Found",
				"message": "No active diagram is open",
			})
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.GetActiveDiagram(context.Background(), false, false)
		if err == nil {
			t.Fatalf("expected error, got nil")
		}
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) {
			t.Fatalf("expected *vpclient.APIError, got %T: %v", err, err)
		}
		if apiErr.StatusCode != http.StatusNotFound || apiErr.Message != "No active diagram is open" {
			t.Fatalf("unexpected APIError: %+v", apiErr)
		}
	})
}

func TestClientGetElement(t *testing.T) {
	t.Run("fetches element with path escaping and all flags false", func(t *testing.T) {
		var gotRawPath string
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotRawPath = r.URL.EscapedPath()
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "el/42",
				"name": "PaymentGateway",
				"modelType": "Interface",
				"parentId": "pkg-1",
				"childIds": ["op-1", "op-2"],
				"stereotypes": ["boundary"],
				"documentation": "Handles card charges"
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetElement(context.Background(), "el/42", vpclient.GetElementOptions{})
		if err != nil {
			t.Fatalf("GetElement failed: %v", err)
		}
		if gotRawPath != "/elements/el%2F42" {
			t.Fatalf("got escaped path %q, want %q", gotRawPath, "/elements/el%2F42")
		}
		if gotQuery != "" {
			t.Fatalf("got query %q, want empty", gotQuery)
		}
		if got.ID != "el/42" || got.Name != "PaymentGateway" || len(got.ChildIDs) != 2 || got.Documentation != "Handles card charges" {
			t.Fatalf("unexpected element details: %+v", got)
		}
		if got.Children != nil || got.ChildrenTruncated || got.Relationships != nil || got.RelationshipsTruncated || got.Diagrams != nil || got.DiagramsTruncated || got.SubDiagrams != nil || got.SubDiagramsTruncated {
			t.Fatalf("expected optional fields to be nil/false, got %+v", got)
		}
	})

	t.Run("fetches element with children, relationships, and diagrams flags true", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "cls-1",
				"name": "Order",
				"modelType": "Class",
				"parentId": "pkg-1",
				"childIds": ["attr-1", "op-1"],
				"stereotypes": ["entity"],
				"documentation": "Order aggregate",
				"classifierId": "cls-order-type",
				"children": [
					{"id": "attr-1", "name": "total : Money", "modelType": "Attribute", "stereotypes": [], "classifierId": "cls-money"},
					{"id": "op-1", "name": "submit", "modelType": "Operation", "stereotypes": ["command"]}
				],
				"childrenTruncated": true,
				"relationships": [
					{
						"id": "rel-1",
						"modelType": "Dependency",
						"name": "uses",
						"direction": "OUTGOING",
						"otherEndId": "cls-pay",
						"otherEndName": "PaymentService",
						"otherEndModelType": "Class",
						"stereotypes": ["sync"]
					}
				],
				"relationshipsTruncated": true,
				"diagrams": [
					{"id": "d-1", "name": "Overview", "type": "ClassDiagram"}
				],
				"diagramsTruncated": true,
				"subDiagrams": [
					{"id": "sub-1", "name": "Order Flow", "type": "BusinessProcessDiagram"}
				],
				"subDiagramsTruncated": true,
				"taggedValues": [
					{"name": "owner", "value": "billing", "type": "string", "stereotype": "service"}
				],
				"taggedValuesTruncated": true,
				"operation": {
					"visibility": "public",
					"returnType": "boolean",
					"returnTypeElementId": "cls-bool",
					"parameters": [{"name": "id", "type": "String", "direction": "in"}],
					"isQuery": true
				},
				"attribute": {
					"visibility": "private",
					"type": "Money",
					"typeElementId": "cls-money",
					"multiplicity": "1",
					"isReadOnly": true
				},
				"message": {
					"messageKind": "asynch",
					"sequenceNumber": "2.1",
					"guard": "[ready]",
					"operationId": "op-1",
					"operationName": "submit"
				},
				"useCase": {
					"preConditions": "Cart not empty",
					"postConditions": "Order created",
					"scenarios": [
						{
							"id": "sc-1",
							"name": "Main Flow",
							"steps": [
								{"id": "st-1", "text": "Submit order", "type": "NORMAL"}
							],
							"activityDiagramId": "act-1"
						}
					],
					"flows": [
						{
							"name": "Primary",
							"inputHeader": "Actor",
							"responseHeader": "System",
							"items": [{"sequenceNumber": 1, "eventType": "INPUT", "value": "Clicks pay"}]
						}
					],
					"extensionPoints": [
						{"id": "ep-1", "name": "Apply Coupon", "sequenceNumber": 1}
					],
					"scenariosTruncated": true
				}
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.GetElement(context.Background(), "cls-1", vpclient.GetElementOptions{
			IncludeChildren:      true,
			IncludeRelationships: true,
			IncludeDiagrams:      true,
			IncludeTaggedValues:  true,
			IncludeScenarios:     true,
		})
		if err != nil {
			t.Fatalf("GetElement failed: %v", err)
		}
		if gotQuery != "includeChildren=true&includeDiagrams=true&includeRelationships=true&includeScenarios=true&includeTaggedValues=true" {
			t.Fatalf("got query %q, want %q", gotQuery, "includeChildren=true&includeDiagrams=true&includeRelationships=true&includeScenarios=true&includeTaggedValues=true")
		}
		if len(got.Children) != 2 {
			t.Fatalf("got %d children, want 2", len(got.Children))
		}
		if got.ClassifierID != "cls-order-type" {
			t.Fatalf("got element classifierId %q, want %q", got.ClassifierID, "cls-order-type")
		}
		if got.Children[0].ID != "attr-1" || got.Children[0].Name != "total : Money" || got.Children[0].ModelType != "Attribute" || got.Children[0].ClassifierID != "cls-money" {
			t.Fatalf("unexpected child[0]: %+v", got.Children[0])
		}
		if got.Children[1].ID != "op-1" || len(got.Children[1].Stereotypes) != 1 || got.Children[1].Stereotypes[0] != "command" || got.Children[1].ClassifierID != "" {
			t.Fatalf("unexpected child[1]: %+v", got.Children[1])
		}
		if !got.ChildrenTruncated {
			t.Fatalf("expected ChildrenTruncated=true")
		}
		if len(got.Relationships) != 1 || got.Relationships[0].ID != "rel-1" || got.Relationships[0].Direction != "OUTGOING" || got.Relationships[0].OtherEndID != "cls-pay" || !got.RelationshipsTruncated {
			t.Fatalf("unexpected relationships: %+v (truncated=%v)", got.Relationships, got.RelationshipsTruncated)
		}
		if len(got.Diagrams) != 1 || got.Diagrams[0].ID != "d-1" || !got.DiagramsTruncated {
			t.Fatalf("unexpected diagrams: %+v (truncated=%v)", got.Diagrams, got.DiagramsTruncated)
		}
		if len(got.SubDiagrams) != 1 || got.SubDiagrams[0].ID != "sub-1" || !got.SubDiagramsTruncated {
			t.Fatalf("unexpected subDiagrams: %+v (truncated=%v)", got.SubDiagrams, got.SubDiagramsTruncated)
		}
		if len(got.TaggedValues) != 1 || got.TaggedValues[0].Name != "owner" || got.TaggedValues[0].Value != "billing" || !got.TaggedValuesTruncated {
			t.Fatalf("unexpected taggedValues: %+v (truncated=%v)", got.TaggedValues, got.TaggedValuesTruncated)
		}
		if got.Operation == nil || got.Operation.ReturnType != "boolean" || !got.Operation.IsQuery || len(got.Operation.Parameters) != 1 {
			t.Fatalf("unexpected operation: %+v", got.Operation)
		}
		if got.Attribute == nil || got.Attribute.Type != "Money" || !got.Attribute.IsReadOnly {
			t.Fatalf("unexpected attribute: %+v", got.Attribute)
		}
		if got.Message == nil || got.Message.MessageKind != "asynch" || got.Message.OperationName != "submit" {
			t.Fatalf("unexpected message: %+v", got.Message)
		}
		if got.UseCase == nil || got.UseCase.PreConditions != "Cart not empty" || len(got.UseCase.Scenarios) != 1 || len(got.UseCase.Flows) != 1 || len(got.UseCase.ExtensionPoints) != 1 || !got.UseCase.ScenariosTruncated {
			t.Fatalf("unexpected useCase: %+v", got.UseCase)
		}
	})

	t.Run("rejects empty element id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		_, err = client.GetElement(context.Background(), "", vpclient.GetElementOptions{})
		if err == nil || !strings.Contains(err.Error(), "element") {
			t.Fatalf("expected validation error for empty element id, got: %v", err)
		}
	})
}

func TestClientSearchElements(t *testing.T) {
	t.Run("sends filters and pagination query parameters", func(t *testing.T) {
		var gotPath string
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotPath = r.URL.Path
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"items": [
					{"id": "el-1", "name": "Order Service", "modelType": "Class", "parentId": "pkg-1", "stereotypes": ["service"], "classifierId": "cls-1"}
				],
				"total": 10,
				"offset": 5,
				"limit": 25,
				"hasMore": true
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.SearchElements(context.Background(), vpclient.SearchElementsOptions{
			Query:      "Order Service",
			ModelType:  "Class",
			Stereotype: "service",
			Limit:      25,
			Offset:     5,
		})
		if err != nil {
			t.Fatalf("SearchElements failed: %v", err)
		}
		if gotPath != "/elements/search" {
			t.Fatalf("got path %q, want %q", gotPath, "/elements/search")
		}
		if gotQuery != "limit=25&modelType=Class&offset=5&q=Order+Service&stereotype=service" {
			t.Fatalf("got query %q, want %q", gotQuery, "limit=25&modelType=Class&offset=5&q=Order+Service&stereotype=service")
		}
		if got.Total != 10 || got.Offset != 5 || got.Limit != 25 || !got.HasMore || len(got.Items) != 1 {
			t.Fatalf("unexpected search result: %+v", got)
		}
		if got.Items[0].ID != "el-1" || got.Items[0].ClassifierID != "cls-1" {
			t.Fatalf("unexpected search item[0]: %+v", got.Items[0])
		}
	})

	t.Run("omits empty options", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"items": [], "total": 0, "offset": 0, "limit": 50, "hasMore": false}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.SearchElements(context.Background(), vpclient.SearchElementsOptions{})
		if err != nil {
			t.Fatalf("SearchElements failed: %v", err)
		}
		if gotQuery != "" {
			t.Fatalf("got query %q, want empty", gotQuery)
		}
		if len(got.Items) != 0 || got.Total != 0 || got.Limit != 50 {
			t.Fatalf("unexpected empty search result: %+v", got)
		}
	})
}

func TestClientHTTPErrors(t *testing.T) {
	tests := []struct {
		name       string
		statusCode int
		errorLabel string
		message    string
	}{
		{
			name:       "400 Bad Request",
			statusCode: http.StatusBadRequest,
			errorLabel: "Bad Request",
			message:    "Invalid diagram identifier",
		},
		{
			name:       "404 Not Found",
			statusCode: http.StatusNotFound,
			errorLabel: "Not Found",
			message:    "Diagram not found: missing-id",
		},
		{
			name:       "503 Service Unavailable",
			statusCode: http.StatusServiceUnavailable,
			errorLabel: "Service Unavailable",
			message:    "Visual Paradigm EDT is unavailable",
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				w.Header().Set("Content-Type", "application/json")
				w.WriteHeader(tc.statusCode)
				_ = json.NewEncoder(w).Encode(map[string]any{
					"status":  tc.statusCode,
					"error":   tc.errorLabel,
					"message": tc.message,
				})
			}))
			defer srv.Close()

			client, err := vpclient.NewClient(srv.URL, nil)
			if err != nil {
				t.Fatalf("NewClient failed: %v", err)
			}

			_, err = client.GetDiagram(context.Background(), "missing-id", vpclient.GetDiagramOptions{})
			if err == nil {
				t.Fatalf("expected error, got nil")
			}

			var apiErr *vpclient.APIError
			if !errors.As(err, &apiErr) {
				t.Fatalf("expected *vpclient.APIError, got %T: %v", err, err)
			}
			if apiErr.StatusCode != tc.statusCode {
				t.Fatalf("got status %d, want %d", apiErr.StatusCode, tc.statusCode)
			}
			if apiErr.Message != tc.message {
				t.Fatalf("got message %q, want %q", apiErr.Message, tc.message)
			}
			if !strings.Contains(err.Error(), tc.message) {
				t.Fatalf("error string %q does not contain %q", err.Error(), tc.message)
			}
		})
	}
}

func TestClientConnectionRefused(t *testing.T) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("failed to allocate unused port: %v", err)
	}
	addr := ln.Addr().String()
	_ = ln.Close()

	client, err := vpclient.NewClient("http://"+addr, &http.Client{Timeout: 2 * time.Second})
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	_, err = client.Health(context.Background())
	if err == nil {
		t.Fatalf("expected connection error, got nil")
	}

	var unavailErr *vpclient.UnavailableError
	if !errors.As(err, &unavailErr) {
		t.Fatalf("expected *vpclient.UnavailableError, got %T: %v", err, err)
	}
	msg := err.Error()
	if !strings.Contains(msg, "Visual Paradigm") || !strings.Contains(msg, "vp-mcp-bridge") {
		t.Fatalf("expected helpful Visual Paradigm / vp-mcp-bridge message, got: %q", msg)
	}
}

func strPtr(s string) *string { return &s }
func intPtr(i int) *int       { return &i }

func TestClientUpdateElement(t *testing.T) {
	t.Run("sends PATCH with JSON body including empty documentation string", func(t *testing.T) {
		var gotMethod, gotPath, gotContentType string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			gotContentType = r.Header.Get("Content-Type")
			if err := json.NewDecoder(r.Body).Decode(&gotBody); err != nil {
				t.Errorf("decode request body: %v", err)
			}
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "el/1",
				"name": "OrderService",
				"modelType": "Class",
				"parentId": "pkg-1",
				"childIds": [],
				"stereotypes": ["service"],
				"documentation": ""
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.UpdateElement(context.Background(), "el/1", vpclient.UpdateElementRequest{
			Name:               strPtr("OrderService"),
			Documentation:      strPtr(""),
			AddStereotypes:     []string{"service"},
			RemoveStereotypes:  []string{"legacy"},
			SetTaggedValues:    map[string]string{"owner": "billing"},
			RemoveTaggedValues: []string{"deprecatedTag"},
		})
		if err != nil {
			t.Fatalf("UpdateElement failed: %v", err)
		}
		if gotMethod != http.MethodPatch {
			t.Fatalf("got method %q, want PATCH", gotMethod)
		}
		if gotPath != "/elements/el%2F1" {
			t.Fatalf("got path %q, want /elements/el%%2F1", gotPath)
		}
		if gotContentType != "application/json" {
			t.Fatalf("got Content-Type %q, want application/json", gotContentType)
		}
		if gotBody["name"] != "OrderService" {
			t.Fatalf("got name %v, want OrderService", gotBody["name"])
		}
		docVal, hasDoc := gotBody["documentation"]
		if !hasDoc || docVal != "" {
			t.Fatalf("expected empty string documentation in payload, got hasDoc=%v val=%v", hasDoc, docVal)
		}
		if got.ID != "el/1" || got.Name != "OrderService" || len(got.Stereotypes) != 1 {
			t.Fatalf("unexpected updated element: %+v", got)
		}
	})

	t.Run("omits nil optional fields", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"id":"el-1","name":"Renamed","modelType":"Class","parentId":"","childIds":[],"stereotypes":[],"documentation":"kept"}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.UpdateElement(context.Background(), "el-1", vpclient.UpdateElementRequest{
			Name: strPtr("Renamed"),
		})
		if err != nil {
			t.Fatalf("UpdateElement failed: %v", err)
		}
		if _, hasDoc := gotBody["documentation"]; hasDoc {
			t.Fatalf("expected documentation to be omitted when nil, got %v", gotBody)
		}
		if _, hasAdd := gotBody["addStereotypes"]; hasAdd {
			t.Fatalf("expected addStereotypes to be omitted when nil, got %v", gotBody)
		}
	})

	t.Run("rejects empty element id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		_, err = client.UpdateElement(context.Background(), "   ", vpclient.UpdateElementRequest{})
		if err == nil || !strings.Contains(err.Error(), "element") {
			t.Fatalf("expected validation error for empty element id, got: %v", err)
		}
	})
}

func TestClientCreateElement(t *testing.T) {
	var gotMethod, gotPath, gotContentType string
	var gotBody map[string]any
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotMethod = r.Method
		gotPath = r.URL.Path
		gotContentType = r.Header.Get("Content-Type")
		_ = json.NewDecoder(r.Body).Decode(&gotBody)
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusCreated)
		_, _ = w.Write([]byte(`{
			"id": "elem-new",
			"name": "PaymentGateway",
			"modelType": "Class",
			"parentId": "pkg-123",
			"childIds": [],
			"stereotypes": ["service"],
			"documentation": "Optional docs"
		}`))
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	got, err := client.CreateElement(context.Background(), vpclient.CreateElementRequest{
		ModelType:     "Class",
		Name:          "PaymentGateway",
		ParentID:      "pkg-123",
		Documentation: "Optional docs",
		Stereotypes:   []string{"service"},
	})
	if err != nil {
		t.Fatalf("CreateElement failed: %v", err)
	}
	if gotMethod != http.MethodPost || gotPath != "/elements" || gotContentType != "application/json" {
		t.Fatalf("unexpected request: %s %s (%s)", gotMethod, gotPath, gotContentType)
	}
	if gotBody["modelType"] != "Class" || gotBody["parentId"] != "pkg-123" {
		t.Fatalf("unexpected request body: %v", gotBody)
	}
	if got.ID != "elem-new" || got.Name != "PaymentGateway" || got.ModelType != "Class" {
		t.Fatalf("unexpected created element: %+v", got)
	}
}

func TestClientAddNodeToDiagram(t *testing.T) {
	t.Run("sends POST /diagrams/{id}/nodes with bounds", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id": "shape-1",
				"modelElementId": "elem-123",
				"name": "PaymentGateway",
				"shapeType": "Class",
				"modelType": "Class",
				"parentId": "",
				"stereotypes": ["service"],
				"bounds": {"x": 100, "y": 120, "width": 160, "height": 80}
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.AddNodeToDiagram(context.Background(), "diag/1", vpclient.AddDiagramNodeRequest{
			ModelElementID: "elem-123",
			X:              intPtr(100),
			Y:              intPtr(120),
			Width:          intPtr(160),
			Height:         intPtr(80),
		})
		if err != nil {
			t.Fatalf("AddNodeToDiagram failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/diagrams/diag%2F1/nodes" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if gotBody["modelElementId"] != "elem-123" || gotBody["x"] != float64(100) || gotBody["height"] != float64(80) {
			t.Fatalf("unexpected body: %v", gotBody)
		}
		if got.ID != "shape-1" || got.ModelElementID != "elem-123" || got.Bounds == nil || got.Bounds.Width != 160 {
			t.Fatalf("unexpected node: %+v", got)
		}
	})

	t.Run("rejects empty diagram id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		_, err = client.AddNodeToDiagram(context.Background(), "", vpclient.AddDiagramNodeRequest{ModelElementID: "elem-1"})
		if err == nil || !strings.Contains(err.Error(), "diagram") {
			t.Fatalf("expected validation error for empty diagram id, got: %v", err)
		}
	})
}

func TestClientCreateRelationship(t *testing.T) {
	var gotMethod, gotPath string
	var gotBody map[string]any
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotMethod = r.Method
		gotPath = r.URL.Path
		_ = json.NewDecoder(r.Body).Decode(&gotBody)
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusCreated)
		_, _ = w.Write([]byte(`{
			"id": "rel-123",
			"modelType": "Dependency",
			"name": "uses",
			"fromId": "elem-1",
			"toId": "elem-2",
			"stereotypes": ["call"],
			"documentation": "Optional docs",
			"diagramId": "diag-1",
			"connectorId": "conn-456"
		}`))
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	got, err := client.CreateRelationship(context.Background(), vpclient.CreateRelationshipRequest{
		RelationshipType: "Dependency",
		FromID:           "elem-1",
		ToID:             "elem-2",
		Name:             "uses",
		Documentation:    "Optional docs",
		Stereotypes:      []string{"call"},
		DiagramID:        "diag-1",
		FromShapeID:      "shape-1",
		ToShapeID:        "shape-2",
	})
	if err != nil {
		t.Fatalf("CreateRelationship failed: %v", err)
	}
	if gotMethod != http.MethodPost || gotPath != "/relationships" {
		t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
	}
	if gotBody["relationshipType"] != "Dependency" || gotBody["fromShapeId"] != "shape-1" || gotBody["toShapeId"] != "shape-2" {
		t.Fatalf("unexpected request body: %v", gotBody)
	}
	if got.ID != "rel-123" || got.ConnectorID != "conn-456" || got.DiagramID != "diag-1" || len(got.Stereotypes) != 1 {
		t.Fatalf("unexpected created relationship: %+v", got)
	}
}

func TestClientRemoveDiagramElement(t *testing.T) {
	t.Run("sends DELETE /diagrams/{diagramId}/elements/{shapeId}", func(t *testing.T) {
		var gotMethod, gotPath string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"diagramId": "diag/1",
				"diagramElementId": "shape/1",
				"shapeType": "Class",
				"modelElementId": "elem-1",
				"removed": true,
				"modelPreserved": true
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.RemoveDiagramElement(context.Background(), "diag/1", "shape/1")
		if err != nil {
			t.Fatalf("RemoveDiagramElement failed: %v", err)
		}
		if gotMethod != http.MethodDelete || gotPath != "/diagrams/diag%2F1/elements/shape%2F1" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if !got.Removed || !got.ModelPreserved || got.ModelElementID != "elem-1" {
			t.Fatalf("unexpected removal result: %+v", got)
		}
	})

	t.Run("rejects empty ids", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.RemoveDiagramElement(context.Background(), "", "shape-1"); err == nil {
			t.Fatalf("expected error for empty diagram id")
		}
		if _, err := client.RemoveDiagramElement(context.Background(), "diag-1", " "); err == nil {
			t.Fatalf("expected error for empty shape id")
		}
	})
}

func TestClientDeleteElement(t *testing.T) {
	t.Run("sends DELETE /elements/{id}?confirm=true", func(t *testing.T) {
		var gotMethod, gotPath, gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "elem-1",
				"name": "OrderService",
				"modelType": "Class",
				"deleted": true,
				"removedChildCount": 3,
				"affectedDiagramCount": 2,
				"removedDiagramViewCount": 2
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.DeleteElement(context.Background(), "elem-1", true)
		if err != nil {
			t.Fatalf("DeleteElement failed: %v", err)
		}
		if gotMethod != http.MethodDelete || gotPath != "/elements/elem-1" || gotQuery != "confirm=true" {
			t.Fatalf("unexpected request: %s %s?%s", gotMethod, gotPath, gotQuery)
		}
		if !got.Deleted || got.RemovedChildCount != 3 || got.AffectedDiagramCount != 2 || got.RemovedDiagramViewCount != 2 {
			t.Fatalf("unexpected deletion result: %+v", got)
		}
	})

	t.Run("maps 409 Conflict to APIError when confirm is false", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusConflict)
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":  409,
				"error":   "Conflict",
				"message": "Deletion requires confirm=true",
			})
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.DeleteElement(context.Background(), "elem-1", false)
		if err == nil {
			t.Fatalf("expected 409 error, got nil")
		}
		if gotQuery != "confirm=false" && gotQuery != "" {
			t.Fatalf("unexpected query for confirm=false: %q", gotQuery)
		}
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusConflict {
			t.Fatalf("expected 409 *APIError, got %T: %v", err, err)
		}
	})

	t.Run("rejects empty element id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.DeleteElement(context.Background(), "", true); err == nil {
			t.Fatalf("expected validation error for empty element id")
		}
	})
}

func TestClientDeleteDiagram(t *testing.T) {
	t.Run("sends DELETE /diagrams/{id}?confirm=true", func(t *testing.T) {
		var gotMethod, gotPath, gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "diag-1",
				"name": "Core Domain",
				"diagramType": "ClassDiagram",
				"deleted": true,
				"removedShapeCount": 4,
				"removedConnectorCount": 2
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.DeleteDiagram(context.Background(), "diag-1", true)
		if err != nil {
			t.Fatalf("DeleteDiagram failed: %v", err)
		}
		if gotMethod != http.MethodDelete || gotPath != "/diagrams/diag-1" || gotQuery != "confirm=true" {
			t.Fatalf("unexpected request: %s %s?%s", gotMethod, gotPath, gotQuery)
		}
		if !got.Deleted || got.ID != "diag-1" || got.Name != "Core Domain" || got.DiagramType != "ClassDiagram" || got.RemovedShapeCount != 4 || got.RemovedConnectorCount != 2 {
			t.Fatalf("unexpected diagram deletion result: %+v", got)
		}
	})

	t.Run("maps 400 Bad Request to APIError when confirm is false", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusBadRequest)
			_ = json.NewEncoder(w).Encode(map[string]any{
				"status":  400,
				"error":   "Bad Request",
				"message": "Deletion requires confirm=true",
			})
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.DeleteDiagram(context.Background(), "diag-1", false)
		if err == nil {
			t.Fatalf("expected 400 error, got nil")
		}
		if gotQuery != "confirm=false" {
			t.Fatalf("unexpected query for confirm=false: %q", gotQuery)
		}
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusBadRequest {
			t.Fatalf("expected 400 *APIError, got %T: %v", err, err)
		}
	})

	t.Run("rejects empty diagram id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.DeleteDiagram(context.Background(), " ", true); err == nil {
			t.Fatalf("expected validation error for empty diagram id")
		}
	})
}

func float64Ptr(v float64) *float64 { return &v }

func TestClientCreateDiagram(t *testing.T) {
	t.Run("sends POST /diagrams with documentation", func(t *testing.T) {
		var gotMethod, gotPath, gotContentType string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.Path
			gotContentType = r.Header.Get("Content-Type")
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"diag-new","name":"Checkout Flow","type":"SequenceDiagram"}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.CreateDiagram(context.Background(), vpclient.CreateDiagramRequest{
			DiagramType:   "SequenceDiagram",
			Name:          "Checkout Flow",
			Documentation: "End-to-end checkout sequence",
		})
		if err != nil {
			t.Fatalf("CreateDiagram failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/diagrams" || gotContentType != "application/json" {
			t.Fatalf("unexpected request: %s %s (%s)", gotMethod, gotPath, gotContentType)
		}
		if gotBody["diagramType"] != "SequenceDiagram" || gotBody["name"] != "Checkout Flow" || gotBody["documentation"] != "End-to-end checkout sequence" {
			t.Fatalf("unexpected request body: %v", gotBody)
		}
		if got.ID != "diag-new" || got.Name != "Checkout Flow" || got.Type != "SequenceDiagram" {
			t.Fatalf("unexpected diagram summary: %+v", got)
		}
	})

	t.Run("omits empty documentation and translates HTTP error", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusBadRequest)
			_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","message":"Unsupported diagram type"}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.CreateDiagram(context.Background(), vpclient.CreateDiagramRequest{
			DiagramType: "UnknownDiagram",
			Name:        "Test",
		})
		if err == nil {
			t.Fatalf("expected error, got nil")
		}
		if _, hasDoc := gotBody["documentation"]; hasDoc {
			t.Fatalf("expected documentation to be omitted when empty, got: %v", gotBody)
		}
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusBadRequest {
			t.Fatalf("expected 400 *APIError, got %T: %v", err, err)
		}
	})
}

func TestClientLinkSubdiagram(t *testing.T) {
	t.Run("sends POST /elements/{id}/subdiagrams", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"elementId": "uc/1",
				"diagramId": "diag-2",
				"diagramName": "Checkout Flow",
				"diagramType": "SequenceDiagram",
				"alreadyLinked": true
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.LinkSubdiagram(context.Background(), "uc/1", vpclient.LinkSubdiagramRequest{
			DiagramID: "diag-2",
		})
		if err != nil {
			t.Fatalf("LinkSubdiagram failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/elements/uc%2F1/subdiagrams" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if gotBody["diagramId"] != "diag-2" {
			t.Fatalf("unexpected request body: %v", gotBody)
		}
		if got.ElementID != "uc/1" || got.DiagramID != "diag-2" || got.DiagramName != "Checkout Flow" || got.DiagramType != "SequenceDiagram" || !got.AlreadyLinked {
			t.Fatalf("unexpected subdiagram link: %+v", got)
		}
	})

	t.Run("rejects empty element id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.LinkSubdiagram(context.Background(), "  ", vpclient.LinkSubdiagramRequest{DiagramID: "d-1"}); err == nil {
			t.Fatalf("expected validation error for empty element id")
		}
	})
}

func TestClientUpdateDiagramElement(t *testing.T) {
	t.Run("sends PATCH with bounds and container parentDiagramElementId", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"id": "shape/1",
				"modelElementId": "elem-1",
				"name": "Order",
				"shapeType": "Class",
				"modelType": "Class",
				"parentId": "pkg-shape-1",
				"bounds": {"x": 40, "y": 60, "width": 180, "height": 90}
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.UpdateDiagramElement(context.Background(), "diag/1", "shape/1", vpclient.UpdateDiagramElementRequest{
			X:                      intPtr(40),
			Y:                      intPtr(60),
			Width:                  intPtr(180),
			Height:                 intPtr(90),
			ParentDiagramElementID: strPtr("pkg-shape-1"),
		})
		if err != nil {
			t.Fatalf("UpdateDiagramElement failed: %v", err)
		}
		if gotMethod != http.MethodPatch || gotPath != "/diagrams/diag%2F1/elements/shape%2F1" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if gotBody["x"] != float64(40) || gotBody["y"] != float64(60) || gotBody["width"] != float64(180) || gotBody["height"] != float64(90) || gotBody["parentDiagramElementId"] != "pkg-shape-1" {
			t.Fatalf("unexpected request body: %v", gotBody)
		}
		if got.ID != "shape/1" || got.ParentID != "pkg-shape-1" || got.Stereotypes == nil {
			t.Fatalf("unexpected node (stereotypes must be non-nil): %+v", got)
		}
	})

	t.Run("serializes empty string parentDiagramElementId to detach to root", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"id":"shape-1","modelElementId":"elem-1","name":"Order","shapeType":"Class","modelType":"Class","parentId":"","stereotypes":[]}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.UpdateDiagramElement(context.Background(), "diag-1", "shape-1", vpclient.UpdateDiagramElementRequest{
			ParentDiagramElementID: strPtr(""),
		})
		if err != nil {
			t.Fatalf("UpdateDiagramElement failed: %v", err)
		}
		val, present := gotBody["parentDiagramElementId"]
		if !present || val != "" {
			t.Fatalf("expected parentDiagramElementId=\"\" to be serialized, got present=%v val=%v (body=%v)", present, val, gotBody)
		}
		if _, hasX := gotBody["x"]; hasX {
			t.Fatalf("expected nil x to be omitted, got body=%v", gotBody)
		}
	})

	t.Run("omits parentDiagramElementId when nil", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"id":"shape-1","modelElementId":"elem-1","name":"Order","shapeType":"Class","modelType":"Class","parentId":"pkg-1","stereotypes":[]}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.UpdateDiagramElement(context.Background(), "diag-1", "shape-1", vpclient.UpdateDiagramElementRequest{
			X: intPtr(10),
		})
		if err != nil {
			t.Fatalf("UpdateDiagramElement failed: %v", err)
		}
		if _, present := gotBody["parentDiagramElementId"]; present {
			t.Fatalf("expected nil parentDiagramElementId to be omitted, got body=%v", gotBody)
		}
	})

	t.Run("rejects empty ids", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.UpdateDiagramElement(context.Background(), "", "shape-1", vpclient.UpdateDiagramElementRequest{}); err == nil {
			t.Fatalf("expected error for empty diagram id")
		}
		if _, err := client.UpdateDiagramElement(context.Background(), "diag-1", " ", vpclient.UpdateDiagramElementRequest{}); err == nil {
			t.Fatalf("expected error for empty diagram element id")
		}
	})
}

func TestClientLayoutDiagram(t *testing.T) {
	t.Run("sends POST /diagrams/{id}/layout with options", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"diagramId": "diag/1",
				"layoutType": "hierarchical",
				"orientation": "leftToRight",
				"elementCount": 12
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.LayoutDiagram(context.Background(), "diag/1", vpclient.LayoutDiagramRequest{
			LayoutType:  "hierarchical",
			Orientation: "leftToRight",
		})
		if err != nil {
			t.Fatalf("LayoutDiagram failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/diagrams/diag%2F1/layout" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if gotBody["layoutType"] != "hierarchical" || gotBody["orientation"] != "leftToRight" {
			t.Fatalf("unexpected body: %v", gotBody)
		}
		if got.DiagramID != "diag/1" || got.LayoutType != "hierarchical" || got.Orientation != "leftToRight" || got.ElementCount != 12 {
			t.Fatalf("unexpected layout result: %+v", got)
		}
	})

	t.Run("omits empty layout fields", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"diagramId":"diag-1","layoutType":"hierarchical","orientation":"topToBottom","elementCount":4}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.LayoutDiagram(context.Background(), "diag-1", vpclient.LayoutDiagramRequest{})
		if err != nil {
			t.Fatalf("LayoutDiagram failed: %v", err)
		}
		if len(gotBody) != 0 {
			t.Fatalf("expected empty JSON object when fields omitted, got %v", gotBody)
		}
	})

	t.Run("rejects empty diagram id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.LayoutDiagram(context.Background(), " ", vpclient.LayoutDiagramRequest{}); err == nil {
			t.Fatalf("expected validation error for empty diagram id")
		}
	})
}

func TestClientExportDiagramImage(t *testing.T) {
	t.Run("exports PNG with format and scale query params", func(t *testing.T) {
		var gotMethod, gotPath, gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.EscapedPath()
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"diagramId": "diag/1",
				"format": "png",
				"mimeType": "image/png",
				"width": 800,
				"height": 600,
				"dataBase64": "iVBORw0KGgo="
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.ExportDiagramImage(context.Background(), "diag/1", vpclient.ExportDiagramImageOptions{
			Format: "png",
			Scale:  float64Ptr(1.5),
		})
		if err != nil {
			t.Fatalf("ExportDiagramImage failed: %v", err)
		}
		if gotMethod != http.MethodGet || gotPath != "/diagrams/diag%2F1/export" || gotQuery != "format=png&scale=1.5" {
			t.Fatalf("unexpected request: %s %s?%s", gotMethod, gotPath, gotQuery)
		}
		if got.DiagramID != "diag/1" || got.Format != "png" || got.MimeType != "image/png" || got.DataBase64 != "iVBORw0KGgo=" {
			t.Fatalf("unexpected export response: %+v", got)
		}
		if got.Width == nil || *got.Width != 800 || got.Height == nil || *got.Height != 600 {
			t.Fatalf("unexpected dimensions: width=%v height=%v", got.Width, got.Height)
		}
	})

	t.Run("exports SVG and omits nil scale", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-1",
				"format": "svg",
				"mimeType": "image/svg+xml",
				"svg": "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.ExportDiagramImage(context.Background(), "diag-1", vpclient.ExportDiagramImageOptions{
			Format: "svg",
		})
		if err != nil {
			t.Fatalf("ExportDiagramImage failed: %v", err)
		}
		if gotQuery != "format=svg" {
			t.Fatalf("got query %q, want %q", gotQuery, "format=svg")
		}
		if got.Format != "svg" || !strings.Contains(got.SVG, "<svg") {
			t.Fatalf("unexpected SVG export: %+v", got)
		}
	})

	t.Run("omits empty query options and translates HTTP error", func(t *testing.T) {
		var gotQuery string
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotQuery = r.URL.RawQuery
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Diagram not found"}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.ExportDiagramImage(context.Background(), "missing", vpclient.ExportDiagramImageOptions{})
		if err == nil {
			t.Fatalf("expected error, got nil")
		}
		if gotQuery != "" {
			t.Fatalf("expected empty query, got %q", gotQuery)
		}
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusNotFound {
			t.Fatalf("expected 404 *APIError, got %T: %v", err, err)
		}
	})

	t.Run("rejects empty diagram id", func(t *testing.T) {
		client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}
		if _, err := client.ExportDiagramImage(context.Background(), " ", vpclient.ExportDiagramImageOptions{}); err == nil {
			t.Fatalf("expected validation error for empty diagram id")
		}
	})
}

func boolPtr(b bool) *bool { return &b }

func TestClientCreateElementRichUML(t *testing.T) {
	t.Run("creates Attribute with AttributeSpec", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id": "attr-1",
				"name": "amount",
				"modelType": "Attribute",
				"parentId": "cls-1",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"attribute": {
					"visibility": "private",
					"type": "Money",
					"typeElementId": "cls-money",
					"multiplicity": "1",
					"initialValue": "0",
					"isStatic": true
				}
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.CreateElement(context.Background(), vpclient.CreateElementRequest{
			ModelType: "Attribute",
			Name:      "amount",
			ParentID:  "cls-1",
			Attribute: &vpclient.AttributeSpec{
				Visibility:   strPtr("private"),
				TypeID:       strPtr("cls-money"),
				Multiplicity: strPtr("1"),
				InitialValue: strPtr("0"),
				IsStatic:     boolPtr(true),
			},
		})
		if err != nil {
			t.Fatalf("CreateElement failed: %v", err)
		}
		attrBody, ok := gotBody["attribute"].(map[string]any)
		if !ok {
			t.Fatalf("expected attribute object in body, got %v", gotBody)
		}
		if attrBody["visibility"] != "private" || attrBody["typeId"] != "cls-money" || attrBody["multiplicity"] != "1" || attrBody["initialValue"] != "0" || attrBody["isStatic"] != true {
			t.Fatalf("unexpected attribute body: %v", attrBody)
		}
		if _, hasType := attrBody["type"]; hasType {
			t.Fatalf("expected nil type to be omitted, got %v", attrBody)
		}
		if got.Attribute == nil || got.Attribute.TypeElementID != "cls-money" || !got.Attribute.IsStatic {
			t.Fatalf("unexpected attribute response: %+v", got.Attribute)
		}
	})

	t.Run("creates Operation with OperationSpec and parameters", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id": "op-1",
				"name": "charge",
				"modelType": "Operation",
				"parentId": "cls-1",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"operation": {
					"visibility": "public",
					"returnType": "boolean",
					"isStatic": false,
					"isAbstract": true,
					"parameters": [
						{"name": "amount", "type": "Money", "typeElementId": "cls-money", "direction": "in", "multiplicity": "1", "defaultValue": "0"}
					]
				}
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		params := []vpclient.ParameterSpec{
			{
				Name:         "amount",
				TypeID:       strPtr("cls-money"),
				Direction:    strPtr("in"),
				Multiplicity: strPtr("1"),
				DefaultValue: strPtr("0"),
			},
		}
		got, err := client.CreateElement(context.Background(), vpclient.CreateElementRequest{
			ModelType: "Operation",
			Name:      "charge",
			ParentID:  "cls-1",
			Operation: &vpclient.OperationSpec{
				Visibility: strPtr("public"),
				ReturnType: strPtr("boolean"),
				IsStatic:   boolPtr(false),
				IsAbstract: boolPtr(true),
				Parameters: &params,
			},
		})
		if err != nil {
			t.Fatalf("CreateElement failed: %v", err)
		}
		opBody, ok := gotBody["operation"].(map[string]any)
		if !ok {
			t.Fatalf("expected operation object in body, got %v", gotBody)
		}
		if opBody["visibility"] != "public" || opBody["returnType"] != "boolean" || opBody["isStatic"] != false || opBody["isAbstract"] != true {
			t.Fatalf("unexpected operation body: %v", opBody)
		}
		gotParams, ok := opBody["parameters"].([]any)
		if !ok || len(gotParams) != 1 {
			t.Fatalf("expected 1 parameter in body, got %v", opBody["parameters"])
		}
		p0 := gotParams[0].(map[string]any)
		if p0["name"] != "amount" || p0["typeId"] != "cls-money" || p0["direction"] != "in" || p0["multiplicity"] != "1" || p0["defaultValue"] != "0" {
			t.Fatalf("unexpected parameter[0]: %v", p0)
		}
		if got.Operation == nil || got.Operation.ReturnType != "boolean" || !got.Operation.IsAbstract || len(got.Operation.Parameters) != 1 {
			t.Fatalf("unexpected operation response: %+v", got.Operation)
		}
	})

	t.Run("creates InteractionLifeLine with baseClassifierId", func(t *testing.T) {
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"id": "ll-1",
				"name": "paymentSvc",
				"modelType": "InteractionLifeLine",
				"parentId": "",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"classifierId": "cls-payment"
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.CreateElement(context.Background(), vpclient.CreateElementRequest{
			ModelType:        "InteractionLifeLine",
			Name:             "paymentSvc",
			BaseClassifierID: "cls-payment",
		})
		if err != nil {
			t.Fatalf("CreateElement failed: %v", err)
		}
		if gotBody["baseClassifierId"] != "cls-payment" {
			t.Fatalf("expected baseClassifierId=cls-payment, got %v", gotBody)
		}
		if got.ClassifierID != "cls-payment" {
			t.Fatalf("expected classifierId=cls-payment, got %+v", got)
		}
	})
}

func TestClientUpdateElementRichUML(t *testing.T) {
	t.Run("Operation parameters omitted vs empty slice vs populated", func(t *testing.T) {
		var rawBodies []map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			var b map[string]any
			_ = json.NewDecoder(r.Body).Decode(&b)
			rawBodies = append(rawBodies, b)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"id":"op-1","name":"charge","modelType":"Operation","parentId":"cls-1","childIds":[],"stereotypes":[],"documentation":""}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		// 1. Parameters nil -> omitted
		_, err = client.UpdateElement(context.Background(), "op-1", vpclient.UpdateElementRequest{
			Operation: &vpclient.OperationSpec{
				Visibility: strPtr("protected"),
			},
		})
		if err != nil {
			t.Fatalf("UpdateElement (nil params) failed: %v", err)
		}

		// 2. Parameters &[]ParameterSpec{} -> serialized as "parameters": []
		emptyParams := []vpclient.ParameterSpec{}
		_, err = client.UpdateElement(context.Background(), "op-1", vpclient.UpdateElementRequest{
			Operation: &vpclient.OperationSpec{
				Parameters: &emptyParams,
			},
		})
		if err != nil {
			t.Fatalf("UpdateElement (empty params) failed: %v", err)
		}

		// 3. Parameters populated
		populated := []vpclient.ParameterSpec{{Name: "id", Type: strPtr("String")}}
		_, err = client.UpdateElement(context.Background(), "op-1", vpclient.UpdateElementRequest{
			Operation: &vpclient.OperationSpec{
				Parameters: &populated,
			},
		})
		if err != nil {
			t.Fatalf("UpdateElement (populated params) failed: %v", err)
		}

		if len(rawBodies) != 3 {
			t.Fatalf("expected 3 requests, got %d", len(rawBodies))
		}
		op0 := rawBodies[0]["operation"].(map[string]any)
		if _, hasParams := op0["parameters"]; hasParams {
			t.Fatalf("expected nil parameters to be omitted, got %v", op0)
		}
		op1 := rawBodies[1]["operation"].(map[string]any)
		p1, hasP1 := op1["parameters"]
		if !hasP1 {
			t.Fatalf("expected empty slice parameters to be present in JSON, got %v", op1)
		}
		p1Slice, ok := p1.([]any)
		if !ok || len(p1Slice) != 0 {
			t.Fatalf("expected parameters to be [], got %#v", p1)
		}
		op2 := rawBodies[2]["operation"].(map[string]any)
		p2Slice, ok := op2["parameters"].([]any)
		if !ok || len(p2Slice) != 1 {
			t.Fatalf("expected 1 parameter, got %#v", op2["parameters"])
		}
	})

	t.Run("baseClassifierId empty string detaches while nil omits", func(t *testing.T) {
		var rawBodies []map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			var b map[string]any
			_ = json.NewDecoder(r.Body).Decode(&b)
			rawBodies = append(rawBodies, b)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"id":"ll-1","name":"ll","modelType":"InteractionLifeLine","parentId":"","childIds":[],"stereotypes":[],"documentation":""}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.UpdateElement(context.Background(), "ll-1", vpclient.UpdateElementRequest{
			BaseClassifierID: strPtr(""),
		})
		if err != nil {
			t.Fatalf("UpdateElement (detach) failed: %v", err)
		}
		_, err = client.UpdateElement(context.Background(), "ll-1", vpclient.UpdateElementRequest{
			Name: strPtr("renamed"),
		})
		if err != nil {
			t.Fatalf("UpdateElement (nil baseClassifierId) failed: %v", err)
		}

		val, present := rawBodies[0]["baseClassifierId"]
		if !present || val != "" {
			t.Fatalf("expected baseClassifierId=\"\" in JSON, got present=%v val=%v", present, val)
		}
		if _, present := rawBodies[1]["baseClassifierId"]; present {
			t.Fatalf("expected nil baseClassifierId to be omitted, got %v", rawBodies[1])
		}
	})
}

func TestClientCreateRelationshipRichMessage(t *testing.T) {
	var gotBody map[string]any
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewDecoder(r.Body).Decode(&gotBody)
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusCreated)
		_, _ = w.Write([]byte(`{
			"id": "msg-1",
			"modelType": "Message",
			"name": "charge",
			"fromId": "ll-1",
			"toId": "ll-2",
			"stereotypes": [],
			"diagramId": "seq-1",
			"connectorId": "conn-msg-1",
			"message": {
				"messageKind": "synch",
				"sequenceNumber": "1",
				"guard": "[amount > 0]",
				"operationId": "op-1",
				"operationName": "charge"
			}
		}`))
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	msgY := 240
	got, err := client.CreateRelationship(context.Background(), vpclient.CreateRelationshipRequest{
		RelationshipType: "Message",
		FromID:           "ll-1",
		ToID:             "ll-2",
		Name:             "charge",
		DiagramID:        "seq-1",
		MessageKind:      "synch",
		OperationID:      "op-1",
		Guard:            "[amount > 0]",
		MessageY:         &msgY,
	})
	if err != nil {
		t.Fatalf("CreateRelationship failed: %v", err)
	}
	if gotBody["messageKind"] != "synch" || gotBody["operationId"] != "op-1" || gotBody["guard"] != "[amount > 0]" || gotBody["messageY"] != float64(240) {
		t.Fatalf("unexpected request body: %v", gotBody)
	}
	if got.Message == nil || got.Message.MessageKind != "synch" || got.Message.OperationID != "op-1" || got.Message.OperationName != "charge" || got.Message.Guard != "[amount > 0]" {
		t.Fatalf("unexpected message response: %+v", got.Message)
	}
}

func TestClientCreateCombinedFragment(t *testing.T) {
	t.Run("sends POST /combined-fragments and decodes response", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.Path
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{
				"diagramId": "seq-1",
				"elementId": "cf-1",
				"shapeId": "cf-shape-1",
				"name": "PaymentBranch",
				"operator": "alt",
				"operands": [
					{"id": "opd-1", "name": "ok", "guard": "[amount > 0]"},
					{"id": "opd-2", "name": "fallback", "guard": "else"}
				],
				"coveredLifelineIds": ["ll-1", "ll-2"]
			}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.CreateCombinedFragment(context.Background(), vpclient.CreateCombinedFragmentRequest{
			DiagramID: "seq-1",
			Name:      "PaymentBranch",
			Operator:  "alt",
			Operands: []vpclient.CombinedFragmentOperandSpec{
				{Name: "ok", Guard: "[amount > 0]"},
				{Name: "fallback", Guard: "else"},
			},
			X:                  intPtr(50),
			Y:                  intPtr(150),
			Width:              intPtr(400),
			Height:             intPtr(220),
			CoveredLifelineIDs: []string{"ll-1", "ll-2"},
			Documentation:      "Handles payment branches",
		})
		if err != nil {
			t.Fatalf("CreateCombinedFragment failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/combined-fragments" {
			t.Fatalf("unexpected request: %s %s", gotMethod, gotPath)
		}
		if gotBody["diagramId"] != "seq-1" || gotBody["operator"] != "alt" || gotBody["x"] != float64(50) || gotBody["documentation"] != "Handles payment branches" {
			t.Fatalf("unexpected body: %v", gotBody)
		}
		if got.ElementID != "cf-1" || got.ShapeID != "cf-shape-1" || got.Operator != "alt" || len(got.Operands) != 2 || len(got.CoveredLifelineIDs) != 2 {
			t.Fatalf("unexpected created combined fragment: %+v", got)
		}
		if got.Operands[0].ID != "opd-1" || got.Operands[0].Guard != "[amount > 0]" {
			t.Fatalf("unexpected operand[0]: %+v", got.Operands[0])
		}
	})

	t.Run("normalizes nil operands to empty slice", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"diagramId":"seq-1","elementId":"cf-1","shapeId":"cf-shape-1","name":"opt","operator":"opt"}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		got, err := client.CreateCombinedFragment(context.Background(), vpclient.CreateCombinedFragmentRequest{
			DiagramID: "seq-1",
			Operator:  "opt",
			Operands:  []vpclient.CombinedFragmentOperandSpec{{Guard: "[valid]"}},
		})
		if err != nil {
			t.Fatalf("CreateCombinedFragment failed: %v", err)
		}
		if got.Operands == nil || len(got.Operands) != 0 {
			t.Fatalf("expected non-nil empty operands slice, got %#v", got.Operands)
		}
	})

	t.Run("propagates 400, 404, and 409 API errors", func(t *testing.T) {
		for _, status := range []int{http.StatusBadRequest, http.StatusNotFound, http.StatusConflict} {
			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				w.Header().Set("Content-Type", "application/json")
				w.WriteHeader(status)
				_ = json.NewEncoder(w).Encode(map[string]any{
					"status":  status,
					"error":   http.StatusText(status),
					"message": "combined fragment error",
				})
			}))

			client, err := vpclient.NewClient(srv.URL, nil)
			if err != nil {
				srv.Close()
				t.Fatalf("NewClient failed: %v", err)
			}

			_, err = client.CreateCombinedFragment(context.Background(), vpclient.CreateCombinedFragmentRequest{
				DiagramID: "seq-1",
				Operator:  "alt",
				Operands:  []vpclient.CombinedFragmentOperandSpec{{Guard: "[ok]"}},
			})
			srv.Close()

			var apiErr *vpclient.APIError
			if !errors.As(err, &apiErr) || apiErr.StatusCode != status {
				t.Fatalf("expected HTTP %d *APIError, got %T: %v", status, err, err)
			}
		}
	})
}

func TestClientGetElementCombinedFragment(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{
			"id": "cf-1",
			"name": "RetryLoop",
			"modelType": "CombinedFragment",
			"parentId": "",
			"childIds": ["opd-1"],
			"stereotypes": [],
			"documentation": "Retries up to 3 times",
			"combinedFragment": {
				"operator": "loop",
				"operands": [
					{"id": "opd-1", "name": "retry", "guard": "[attempts < 3]"}
				],
				"coveredLifelineIds": ["ll-1", "ll-2"]
			}
		}`))
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	got, err := client.GetElement(context.Background(), "cf-1", vpclient.GetElementOptions{})
	if err != nil {
		t.Fatalf("GetElement failed: %v", err)
	}
	if got.CombinedFragment == nil {
		t.Fatalf("expected CombinedFragment details, got nil")
	}
	if got.CombinedFragment.Operator != "loop" || len(got.CombinedFragment.Operands) != 1 || len(got.CombinedFragment.CoveredLifelineIDs) != 2 {
		t.Fatalf("unexpected CombinedFragment details: %+v", got.CombinedFragment)
	}
	if got.CombinedFragment.Operands[0].ID != "opd-1" || got.CombinedFragment.Operands[0].Guard != "[attempts < 3]" {
		t.Fatalf("unexpected CombinedFragment operand[0]: %+v", got.CombinedFragment.Operands[0])
	}
}

func TestClientBpmnReadModels(t *testing.T) {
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
						"id": "s-sp",
						"modelElementId": "m-sp",
						"name": "Process Payment",
						"shapeType": "BPSubProcess",
						"modelType": "BPSubProcess",
						"parentId": "s-lane",
						"stereotypes": [],
						"subDiagramIds": ["bpmn-sub-1"],
						"bpmn": {
							"elementKind": "sub_process",
							"subProcessType": "embedded",
							"loopType": "none",
							"adHoc": true,
							"triggeredByEvent": false,
							"isForCompensation": false,
							"collapsed": true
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
					},
					{
						"id": "s-call",
						"modelElementId": "m-call",
						"name": "Run External Audit",
						"shapeType": "BPCallActivity",
						"modelType": "BPCallActivity",
						"parentId": "s-lane",
						"stereotypes": [],
						"bpmn": {
							"elementKind": "call_activity",
							"calledElementId": "m-sp",
							"collapsed": false
						}
					}
				],
				"edges": [
					{
						"id": "c-1",
						"modelElementId": "m-sf1",
						"name": "yes",
						"shapeType": "BPSequenceFlow",
						"modelType": "BPSequenceFlow",
						"sourceId": "s-gw",
						"targetId": "s-sp",
						"bpmn": {
							"elementKind": "sequence_flow",
							"conditionType": "expression",
							"conditionExpression": "inStock == true",
							"isDefault": false
						}
					},
					{
						"id": "c-2",
						"modelElementId": "m-sf2",
						"name": "",
						"shapeType": "BPSequenceFlow",
						"modelType": "BPSequenceFlow",
						"sourceId": "s-gw",
						"targetId": "s-end",
						"bpmn": {
							"elementKind": "sequence_flow",
							"conditionType": "default",
							"isDefault": true
						}
					}
				]
			}`))
		case "/elements/m-rule":
			_, _ = w.Write([]byte(`{
				"id": "m-rule",
				"name": "Stock Replenished",
				"modelType": "BPIntermediateEvent",
				"parentId": "m-lane",
				"childIds": [],
				"stereotypes": [],
				"documentation": "",
				"bpmn": {
					"elementKind": "event",
					"eventPosition": "intermediate",
					"eventTrigger": "conditional",
					"interrupting": true,
					"throwing": false
				}
			}`))
		case "/elements/m-uml":
			_, _ = w.Write([]byte(`{
				"id": "m-uml",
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

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	graph, err := client.GetDiagram(context.Background(), "bpmn-1", vpclient.GetDiagramOptions{})
	if err != nil {
		t.Fatalf("GetDiagram failed: %v", err)
	}
	if len(graph.Nodes) != 3 || len(graph.Edges) != 2 {
		t.Fatalf("unexpected graph counts: nodes=%d edges=%d", len(graph.Nodes), len(graph.Edges))
	}
	spBpmn := graph.Nodes[0].Bpmn
	if spBpmn == nil || spBpmn.ElementKind != "sub_process" || spBpmn.Collapsed == nil || !*spBpmn.Collapsed || spBpmn.AdHoc == nil || !*spBpmn.AdHoc {
		t.Fatalf("unexpected subProcess bpmn summary: %+v", spBpmn)
	}
	bndBpmn := graph.Nodes[1].Bpmn
	if bndBpmn == nil || bndBpmn.AttachedToID != "m-task" || bndBpmn.Interrupting == nil || *bndBpmn.Interrupting {
		t.Fatalf("unexpected boundary event bpmn summary: %+v", bndBpmn)
	}
	callBpmn := graph.Nodes[2].Bpmn
	if callBpmn == nil || callBpmn.CalledElementID != "m-sp" || callBpmn.Collapsed == nil || *callBpmn.Collapsed {
		t.Fatalf("unexpected call activity bpmn summary: %+v", callBpmn)
	}
	defEdge := graph.Edges[1].Bpmn
	if defEdge == nil || defEdge.ConditionType != "default" || defEdge.IsDefault == nil || !*defEdge.IsDefault {
		t.Fatalf("unexpected default sequence flow bpmn summary: %+v", defEdge)
	}

	ruleElem, err := client.GetElement(context.Background(), "m-rule", vpclient.GetElementOptions{})
	if err != nil {
		t.Fatalf("GetElement m-rule failed: %v", err)
	}
	if ruleElem.Bpmn == nil || ruleElem.Bpmn.EventTrigger != "conditional" {
		t.Fatalf("expected conditional eventTrigger, got: %+v", ruleElem.Bpmn)
	}

	umlElem, err := client.GetElement(context.Background(), "m-uml", vpclient.GetElementOptions{})
	if err != nil {
		t.Fatalf("GetElement m-uml failed: %v", err)
	}
	if umlElem.Bpmn != nil {
		t.Fatalf("expected nil Bpmn on UML element, got: %+v", umlElem.Bpmn)
	}
}

func TestClientP4BpmnWriteSerialization(t *testing.T) {
	strPtr := func(s string) *string { return &s }
	boolPtr := func(b bool) *bool { return &b }

	var requests []struct {
		method string
		path   string
		body   map[string]any
	}

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var payload map[string]any
		if err := json.NewDecoder(r.Body).Decode(&payload); err != nil {
			t.Errorf("decode body failed: %v", err)
		}
		requests = append(requests, struct {
			method string
			path   string
			body   map[string]any
		}{method: r.Method, path: r.URL.Path, body: payload})

		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"m-task","name":"Charge Card","modelType":"BPTask","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"task","taskType":"service","loopType":"mi_parallel","isForCompensation":true}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-sp":
			_, _ = w.Write([]byte(`{"id":"m-sp","name":"Fulfill","modelType":"BPSubProcess","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"sub_process","subProcessType":"embedded","loopType":"none","adHoc":false,"triggeredByEvent":false,"isTransaction":true,"isForCompensation":false}}`))
		case r.Method == http.MethodPost && r.URL.Path == "/diagrams/d-bpmn/nodes":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"s-sp","modelElementId":"m-sp","name":"Fulfill","shapeType":"BPSubProcess","modelType":"BPSubProcess","parentId":"s-lane","stereotypes":[],"bpmn":{"elementKind":"sub_process","collapsed":true}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/diagrams/d-bpmn/elements/s-pool":
			_, _ = w.Write([]byte(`{"id":"s-pool","modelElementId":"m-pool","name":"External","shapeType":"BPPool","modelType":"BPPool","parentId":"","stereotypes":[],"bpmn":{"elementKind":"pool","blackBox":true}}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	created, err := client.CreateElement(ctx, vpclient.CreateElementRequest{
		ModelType: "Task",
		Name:      "Charge Card",
		ParentID:  "m-lane",
		Bpmn: &vpclient.BpmnSpec{
			TaskType:          strPtr("service"),
			LoopType:          strPtr("mi_parallel"),
			IsForCompensation: boolPtr(true),
		},
	})
	if err != nil {
		t.Fatalf("CreateElement failed: %v", err)
	}
	if created.Bpmn == nil || created.Bpmn.TaskType != "service" || created.Bpmn.LoopType != "mi_parallel" {
		t.Fatalf("unexpected created bpmn: %+v", created.Bpmn)
	}

	updated, err := client.UpdateElement(ctx, "m-sp", vpclient.UpdateElementRequest{
		Bpmn: &vpclient.BpmnSpec{
			SubProcessType:   strPtr("embedded"),
			LoopType:         strPtr("none"),
			AdHoc:            boolPtr(false),
			TriggeredByEvent: boolPtr(false),
			IsTransaction:    boolPtr(true),
		},
	})
	if err != nil {
		t.Fatalf("UpdateElement failed: %v", err)
	}
	if updated.Bpmn == nil || updated.Bpmn.IsTransaction == nil || !*updated.Bpmn.IsTransaction {
		t.Fatalf("unexpected updated bpmn: %+v", updated.Bpmn)
	}

	added, err := client.AddNodeToDiagram(ctx, "d-bpmn", vpclient.AddDiagramNodeRequest{
		ModelElementID:         "m-sp",
		ParentDiagramElementID: "s-lane",
		Collapsed:              boolPtr(true),
	})
	if err != nil {
		t.Fatalf("AddNodeToDiagram failed: %v", err)
	}
	if added.ParentID != "s-lane" || added.Bpmn == nil || added.Bpmn.Collapsed == nil || !*added.Bpmn.Collapsed {
		t.Fatalf("unexpected added node: %+v", added)
	}

	updatedShape, err := client.UpdateDiagramElement(ctx, "d-bpmn", "s-pool", vpclient.UpdateDiagramElementRequest{
		BlackBox: boolPtr(true),
	})
	if err != nil {
		t.Fatalf("UpdateDiagramElement failed: %v", err)
	}
	if updatedShape.Bpmn == nil || updatedShape.Bpmn.BlackBox == nil || !*updatedShape.Bpmn.BlackBox {
		t.Fatalf("unexpected updated shape: %+v", updatedShape)
	}

	if len(requests) != 4 {
		t.Fatalf("got %d requests, want 4", len(requests))
	}
	createBpmn := requests[0].body["bpmn"].(map[string]any)
	if createBpmn["taskType"] != "service" || createBpmn["loopType"] != "mi_parallel" || createBpmn["isForCompensation"] != true {
		t.Fatalf("unexpected createElement bpmn JSON: %+v", createBpmn)
	}
	updateBpmn := requests[1].body["bpmn"].(map[string]any)
	if updateBpmn["subProcessType"] != "embedded" || updateBpmn["adHoc"] != false || updateBpmn["isTransaction"] != true {
		t.Fatalf("unexpected updateElement bpmn JSON: %+v", updateBpmn)
	}
	if requests[2].body["parentDiagramElementId"] != "s-lane" || requests[2].body["collapsed"] != true {
		t.Fatalf("unexpected addNode JSON: %+v", requests[2].body)
	}
	if requests[3].body["blackBox"] != true {
		t.Fatalf("unexpected updateDiagramElement JSON: %+v", requests[3].body)
	}
}

func TestClientP5BpmnEventsAndGatewaysSerialization(t *testing.T) {
	strPtr := func(s string) *string { return &s }
	boolPtr := func(b bool) *bool { return &b }

	var requests []struct {
		method string
		path   string
		body   map[string]any
	}

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var payload map[string]any
		if err := json.NewDecoder(r.Body).Decode(&payload); err != nil {
			t.Errorf("decode body failed: %v", err)
		}
		requests = append(requests, struct {
			method string
			path   string
			body   map[string]any
		}{method: r.Method, path: r.URL.Path, body: payload})

		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/elements":
			w.WriteHeader(http.StatusCreated)
			_, _ = w.Write([]byte(`{"id":"m-ev","name":"Timeout","modelType":"BPIntermediateEvent","parentId":"m-task","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"event","eventPosition":"intermediate","eventTrigger":"timer","interrupting":false,"attachedToId":"m-task"}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-ev":
			_, _ = w.Write([]byte(`{"id":"m-ev","name":"Timeout","modelType":"BPIntermediateEvent","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"event","eventPosition":"intermediate","eventTrigger":"signal","throwing":false}}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/m-gw":
			_, _ = w.Write([]byte(`{"id":"m-gw","name":"Decision","modelType":"BPGateway","parentId":"m-lane","childIds":[],"stereotypes":[],"documentation":"","bpmn":{"elementKind":"gateway","gatewayType":"exclusive","gatewayDirection":"diverging"}}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	created, err := client.CreateElement(ctx, vpclient.CreateElementRequest{
		ModelType: "IntermediateEvent",
		Name:      "Timeout",
		Bpmn: &vpclient.BpmnSpec{
			EventTrigger: strPtr("timer"),
			Interrupting: boolPtr(false),
			AttachedToID: strPtr("m-task"),
		},
	})
	if err != nil {
		t.Fatalf("CreateElement failed: %v", err)
	}
	if created.Bpmn == nil || created.Bpmn.AttachedToID != "m-task" || created.Bpmn.Interrupting == nil || *created.Bpmn.Interrupting {
		t.Fatalf("unexpected created event bpmn: %+v", created.Bpmn)
	}

	// Update with explicit throwing=false and attachedToId="" (detach).
	_, err = client.UpdateElement(ctx, "m-ev", vpclient.UpdateElementRequest{
		Bpmn: &vpclient.BpmnSpec{
			EventTrigger: strPtr("signal"),
			Throwing:     boolPtr(false),
			AttachedToID: strPtr(""),
		},
	})
	if err != nil {
		t.Fatalf("UpdateElement event failed: %v", err)
	}

	_, err = client.UpdateElement(ctx, "m-gw", vpclient.UpdateElementRequest{
		Bpmn: &vpclient.BpmnSpec{
			GatewayType:      strPtr("exclusive"),
			GatewayDirection: strPtr("diverging"),
		},
	})
	if err != nil {
		t.Fatalf("UpdateElement gateway failed: %v", err)
	}

	if len(requests) != 3 {
		t.Fatalf("got %d requests, want 3", len(requests))
	}
	createBpmn := requests[0].body["bpmn"].(map[string]any)
	if createBpmn["eventTrigger"] != "timer" || createBpmn["interrupting"] != false || createBpmn["attachedToId"] != "m-task" {
		t.Fatalf("unexpected createEvent bpmn JSON: %+v", createBpmn)
	}
	updateBpmn := requests[1].body["bpmn"].(map[string]any)
	if updateBpmn["eventTrigger"] != "signal" || updateBpmn["throwing"] != false {
		t.Fatalf("unexpected updateEvent bpmn JSON: %+v", updateBpmn)
	}
	attachedVal, hasAttached := updateBpmn["attachedToId"]
	if !hasAttached || attachedVal != "" {
		t.Fatalf("expected explicit empty string attachedToId in JSON, got has=%v val=%#v", hasAttached, attachedVal)
	}
	gwBpmn := requests[2].body["bpmn"].(map[string]any)
	if gwBpmn["gatewayType"] != "exclusive" || gwBpmn["gatewayDirection"] != "diverging" {
		t.Fatalf("unexpected gateway bpmn JSON: %+v", gwBpmn)
	}
}

func TestClientBpmnFlowsWriteMarshaling(t *testing.T) {
	type captured struct {
		method string
		path   string
		body   map[string]any
	}
	var requests []captured

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var body map[string]any
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			t.Fatalf("decode body: %v", err)
		}
		requests = append(requests, captured{method: r.Method, path: r.URL.Path, body: body})
		w.Header().Set("Content-Type", "application/json")
		switch {
		case r.Method == http.MethodPost && r.URL.Path == "/relationships":
			w.WriteHeader(http.StatusCreated)
			if body["relationshipType"] == "SequenceFlow" {
				_, _ = w.Write([]byte(`{
					"id":"sf-1","modelType":"BPSequenceFlow","name":"ok","fromId":"gw-1","toId":"t-1",
					"stereotypes":[],"diagramId":"d-1","connectorId":"c-1",
					"bpmn":{"elementKind":"sequence_flow","conditionType":"expression","conditionExpression":"x > 10","isDefault":false}
				}`))
				return
			}
			_, _ = w.Write([]byte(`{
				"id":"mf-1","modelType":"BPMessageFlow","name":"send","fromId":"p-1","toId":"ev-1",
				"stereotypes":[],"diagramId":"d-1","connectorId":"c-2",
				"bpmn":{"elementKind":"message_flow","messageId":"msg-1","messageName":"Order Request"}
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/sf-1":
			_, _ = w.Write([]byte(`{
				"id":"sf-1","name":"ok","modelType":"BPSequenceFlow","parentId":"","childIds":[],"stereotypes":[],"documentation":"",
				"bpmn":{"elementKind":"sequence_flow","conditionType":"none","isDefault":false}
			}`))
		case r.Method == http.MethodPatch && r.URL.Path == "/elements/mf-1":
			_, _ = w.Write([]byte(`{
				"id":"mf-1","name":"send","modelType":"BPMessageFlow","parentId":"","childIds":[],"stereotypes":[],"documentation":"",
				"bpmn":{"elementKind":"message_flow"}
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

	sf, err := client.CreateRelationship(ctx, vpclient.CreateRelationshipRequest{
		RelationshipType: "SequenceFlow",
		FromID:           "gw-1",
		ToID:             "t-1",
		Name:             "ok",
		DiagramID:        "d-1",
		Bpmn: &vpclient.BpmnSpec{
			ConditionType:       strPtr("expression"),
			ConditionExpression: strPtr("x > 10"),
			IsDefault:           boolPtr(false),
		},
	})
	if err != nil {
		t.Fatalf("CreateRelationship SequenceFlow failed: %v", err)
	}
	if sf.Bpmn == nil || sf.Bpmn.ConditionType != "expression" || sf.Bpmn.ConditionExpression != "x > 10" || sf.Bpmn.IsDefault == nil || *sf.Bpmn.IsDefault {
		t.Fatalf("unexpected SequenceFlow bpmn response: %+v", sf.Bpmn)
	}

	mf, err := client.CreateRelationship(ctx, vpclient.CreateRelationshipRequest{
		RelationshipType: "MessageFlow",
		FromID:           "p-1",
		ToID:             "ev-1",
		Name:             "send",
		DiagramID:        "d-1",
		Bpmn: &vpclient.BpmnSpec{
			MessageName: strPtr("Order Request"),
		},
	})
	if err != nil {
		t.Fatalf("CreateRelationship MessageFlow failed: %v", err)
	}
	if mf.Bpmn == nil || mf.Bpmn.MessageID != "msg-1" || mf.Bpmn.MessageName != "Order Request" {
		t.Fatalf("unexpected MessageFlow bpmn response: %+v", mf.Bpmn)
	}

	// Explicit false and "" must serialize in PATCH payloads.
	_, err = client.UpdateElement(ctx, "sf-1", vpclient.UpdateElementRequest{
		Bpmn: &vpclient.BpmnSpec{
			ConditionExpression: strPtr(""),
			IsDefault:           boolPtr(false),
		},
	})
	if err != nil {
		t.Fatalf("UpdateElement sf-1 failed: %v", err)
	}

	_, err = client.UpdateElement(ctx, "mf-1", vpclient.UpdateElementRequest{
		Bpmn: &vpclient.BpmnSpec{
			MessageName: strPtr(""),
		},
	})
	if err != nil {
		t.Fatalf("UpdateElement mf-1 failed: %v", err)
	}

	if len(requests) != 4 {
		t.Fatalf("got %d requests, want 4", len(requests))
	}
	sfCreateBpmn := requests[0].body["bpmn"].(map[string]any)
	if sfCreateBpmn["conditionType"] != "expression" || sfCreateBpmn["conditionExpression"] != "x > 10" || sfCreateBpmn["isDefault"] != false {
		t.Fatalf("unexpected SequenceFlow create bpmn JSON: %+v", sfCreateBpmn)
	}
	mfCreateBpmn := requests[1].body["bpmn"].(map[string]any)
	if mfCreateBpmn["messageName"] != "Order Request" {
		t.Fatalf("unexpected MessageFlow create bpmn JSON: %+v", mfCreateBpmn)
	}
	sfUpdateBpmn := requests[2].body["bpmn"].(map[string]any)
	if val, ok := sfUpdateBpmn["conditionExpression"]; !ok || val != "" {
		t.Fatalf("expected explicit empty conditionExpression, got ok=%v val=%#v", ok, val)
	}
	if val, ok := sfUpdateBpmn["isDefault"]; !ok || val != false {
		t.Fatalf("expected explicit false isDefault, got ok=%v val=%#v", ok, val)
	}
	mfUpdateBpmn := requests[3].body["bpmn"].(map[string]any)
	if val, ok := mfUpdateBpmn["messageName"]; !ok || val != "" {
		t.Fatalf("expected explicit empty messageName, got ok=%v val=%#v", ok, val)
	}
}

func TestValidateDiagram(t *testing.T) {
	var seenPaths []string
	var seenMinSeverities []string

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		seenPaths = append(seenPaths, r.URL.Path)
		seenMinSeverities = append(seenMinSeverities, r.URL.Query().Get("minSeverity"))

		switch r.URL.Path {
		case "/diagrams/diag-1/validate":
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-1",
				"diagramName": "Order Process",
				"diagramType": "BusinessProcessDiagram",
				"valid": false,
				"summary": {
					"totalCount": 3,
					"errorCount": 1,
					"warningCount": 1,
					"infoCount": 1,
					"filteredCount": 1,
					"rulesEvaluated": 12
				},
				"violations": [
					{
						"ruleId": "BPMN-001",
						"severity": "error",
						"category": "notation",
						"message": "Missing end event",
						"rationale": "Every process flow must terminate cleanly.",
						"suggestion": "Add an End Event and connect outgoing flows.",
						"diagramElementId": "sh-1",
						"modelElementId": "el-1",
						"elementName": "Process Order",
						"elementType": "BPTask"
					}
				]
			}`))
		case "/diagrams/diag-empty/validate":
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-empty",
				"diagramName": "Clean Class Diagram",
				"diagramType": "ClassDiagram",
				"valid": true,
				"summary": {
					"totalCount": 0,
					"errorCount": 0,
					"warningCount": 0,
					"infoCount": 0,
					"filteredCount": 0,
					"rulesEvaluated": 8
				},
				"violations": null
			}`))
		case "/diagrams/missing/validate":
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"Diagram not found: missing"}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	if _, err := client.ValidateDiagram(ctx, "   ", "info"); err == nil {
		t.Fatal("expected error for blank diagram_id")
	}

	res, err := client.ValidateDiagram(ctx, "diag-1", " warning ")
	if err != nil {
		t.Fatalf("ValidateDiagram failed: %v", err)
	}
	if res.DiagramID != "diag-1" || res.DiagramName != "Order Process" || res.DiagramType != "BusinessProcessDiagram" || res.Valid {
		t.Fatalf("unexpected DiagramValidationResult header: %+v", res)
	}
	if res.Summary.TotalCount != 3 || res.Summary.ErrorCount != 1 || res.Summary.WarningCount != 1 || res.Summary.InfoCount != 1 || res.Summary.FilteredCount != 1 || res.Summary.RulesEvaluated != 12 {
		t.Fatalf("unexpected ValidationSummary: %+v", res.Summary)
	}
	if len(res.Violations) != 1 || res.Violations[0].RuleID != "BPMN-001" || res.Violations[0].DiagramElementID != "sh-1" {
		t.Fatalf("unexpected Violations: %+v", res.Violations)
	}

	clean, err := client.ValidateDiagram(ctx, "diag-empty", "")
	if err != nil {
		t.Fatalf("ValidateDiagram(diag-empty) failed: %v", err)
	}
	if !clean.Valid || clean.Violations == nil || len(clean.Violations) != 0 || clean.Summary.FilteredCount != 0 {
		t.Fatalf("expected non-nil empty violations slice and valid=true, got %+v", clean)
	}
	cleanWire, err := json.Marshal(clean.Summary)
	if err != nil {
		t.Fatalf("marshal clean ValidationSummary: %v", err)
	}
	if !strings.Contains(string(cleanWire), `"filteredCount":0`) {
		t.Fatalf("expected ValidationSummary JSON to serialize explicit filteredCount=0, got %s", string(cleanWire))
	}

	if _, err := client.ValidateDiagram(ctx, "missing", "error"); err == nil {
		t.Fatal("expected 404 error for missing diagram")
	}

	if len(seenPaths) != 3 || seenMinSeverities[0] != "warning" || seenMinSeverities[1] != "" || seenMinSeverities[2] != "error" {
		t.Fatalf("unexpected requests: paths=%v minSeverities=%v", seenPaths, seenMinSeverities)
	}
}

func TestExportBpmnXML(t *testing.T) {
	var seenPaths []string
	var seenIncludeExt []string

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenPaths = append(seenPaths, r.URL.Path)
		seenIncludeExt = append(seenIncludeExt, r.URL.Query().Get("includeVpExtensions"))
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/diagrams/diag-bpmn/bpmn-xml":
			inc := r.URL.Query().Get("includeVpExtensions") == "true"
			_ = json.NewEncoder(w).Encode(map[string]any{
				"diagramId":           "diag-bpmn",
				"format":              "bpmn_xml",
				"mimeType":            "application/xml",
				"includeVpExtensions": inc,
				"xml":                 `<?xml version="1.0" encoding="UTF-8"?><definitions id="def1"/>`,
			})
		case "/diagrams/bad-req/bpmn-xml":
			w.WriteHeader(http.StatusBadRequest)
			_, _ = w.Write([]byte(`{"error":"Bad Request","message":"Invalid boolean value for query parameter 'includeVpExtensions'; expected 'true' or 'false'"}`))
		case "/diagrams/missing/bpmn-xml":
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"Diagram not found: missing"}`))
		case "/diagrams/diag-class/bpmn-xml":
			w.WriteHeader(http.StatusUnprocessableEntity)
			_, _ = w.Write([]byte(`{"error":"Unprocessable Entity","message":"Diagram 'diag-class' has diagramType 'ClassDiagram'; BPMN XML export applies only to BusinessProcessDiagram"}`))
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	if _, err := client.ExportBpmnXML(ctx, "   ", false); err == nil {
		t.Fatal("expected error for blank diagram_id")
	}

	resFalse, err := client.ExportBpmnXML(ctx, "diag-bpmn", false)
	if err != nil {
		t.Fatalf("ExportBpmnXML(false) failed: %v", err)
	}
	if resFalse.DiagramID != "diag-bpmn" || resFalse.Format != "bpmn_xml" || resFalse.MimeType != "application/xml" || resFalse.IncludeVpExtensions || !strings.Contains(resFalse.XML, "<definitions") {
		t.Fatalf("unexpected BpmnXmlExport(false): %+v", resFalse)
	}

	resTrue, err := client.ExportBpmnXML(ctx, "diag-bpmn", true)
	if err != nil {
		t.Fatalf("ExportBpmnXML(true) failed: %v", err)
	}
	if !resTrue.IncludeVpExtensions {
		t.Fatalf("expected IncludeVpExtensions=true, got %+v", resTrue)
	}

	for _, tc := range []struct {
		id         string
		wantStatus int
	}{
		{"bad-req", http.StatusBadRequest},
		{"missing", http.StatusNotFound},
		{"diag-class", http.StatusUnprocessableEntity},
	} {
		_, err := client.ExportBpmnXML(ctx, tc.id, false)
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) || apiErr.StatusCode != tc.wantStatus {
			t.Fatalf("ExportBpmnXML(%q): expected APIError %d, got %v", tc.id, tc.wantStatus, err)
		}
	}

	if len(seenPaths) != 5 || seenIncludeExt[0] != "false" || seenIncludeExt[1] != "true" {
		t.Fatalf("unexpected requests: paths=%v includeVpExtensions=%v", seenPaths, seenIncludeExt)
	}
}
