package vpclient

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func boolPtr(v bool) *bool { return &v }

func TestGetProjectAndDiagramSnapshotQueryParamsAndDecoding(t *testing.T) {
	var seenPath string
	var seenQuery string
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenPath = r.URL.Path
		seenQuery = r.URL.RawQuery
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{
			"wireVersion": 1,
			"scope": {"kind": "project"},
			"metadata": {"projectName": "Demo", "vpVersion": "18.1", "pluginVersion": "0.5.0"},
			"elements": [{
				"id": "e1",
				"modelType": "Class",
				"name": "Status",
				"stereotypes": ["enum"],
				"subDiagramIds": ["d1"],
				"classifier": {"visibility": "public", "isAbstract": true, "enumerationLiterals": ["NEW", "DONE"]},
				"attributes": [{"id": "a1", "name": "code", "type": "int", "stereotypes": []}],
				"operations": [{"id": "o1", "name": "label", "returnType": "String", "stereotypes": [], "parameters": [{"name": "lang", "type": "String"}]}]
			}],
			"relationships": [{
				"id": "r1",
				"modelType": "Association",
				"name": "owns",
				"sourceId": "e1",
				"targetId": "e2",
				"stereotypes": ["domain"],
				"isDerived": true,
				"fromEnd": {"multiplicity": "1", "aggregationKind": "composite", "navigable": true},
				"toEnd": {"name": "items", "multiplicity": "0..*", "aggregationKind": "none", "navigable": false},
				"extend": {"condition": "ok", "extensionPointId": "ep1", "extensionPointName": "After"}
			}],
			"diagrams": [{
				"id": "d1",
				"diagramType": "InteractionDiagram",
				"name": "Seq",
				"nodes": [{"nodeId": "n1", "shapeType": "BPPool", "blackBox": true, "collapsed": false}],
				"edges": [{"edgeId": "c1", "relationshipId": "r1", "modelType": "Message", "sourceNodeId": "n1", "targetNodeId": "n2", "name": "call", "stereotypes": ["sync"], "sequenceIndex": 0}]
			}],
			"artifacts": {}
		}`))
	}))
	defer srv.Close()

	client, err := NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	snap, err := client.GetProjectSnapshot(context.Background(), SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetProjectSnapshot failed: %v", err)
	}
	if seenPath != "/snapshot" || seenQuery != "" {
		t.Fatalf("unexpected request: %s?%s", seenPath, seenQuery)
	}
	if snap.WireVersion != 1 || snap.Scope.Kind != "project" || snap.Metadata.ProjectName != "Demo" {
		t.Fatalf("unexpected envelope: %+v", snap)
	}
	if snap.Elements[0].Classifier == nil || len(snap.Elements[0].Classifier.EnumerationLiterals) != 2 {
		t.Fatalf("expected classifier literals decoded, got %+v", snap.Elements[0].Classifier)
	}
	if snap.Relationships[0].FromEnd == nil || snap.Relationships[0].FromEnd.AggregationKind != "composite" {
		t.Fatalf("expected composite fromEnd, got %+v", snap.Relationships[0].FromEnd)
	}
	if snap.Relationships[0].Extend == nil || snap.Relationships[0].Extend.Condition != "ok" {
		t.Fatalf("expected extend details, got %+v", snap.Relationships[0].Extend)
	}
	if snap.Diagrams[0].Edges[0].SequenceIndex == nil || *snap.Diagrams[0].Edges[0].SequenceIndex != 0 {
		t.Fatalf("expected sequenceIndex 0, got %+v", snap.Diagrams[0].Edges[0].SequenceIndex)
	}
	if snap.Diagrams[0].Nodes[0].BlackBox == nil || !*snap.Diagrams[0].Nodes[0].BlackBox {
		t.Fatalf("expected blackBox true, got %+v", snap.Diagrams[0].Nodes[0].BlackBox)
	}
	if len(snap.Artifacts) != 0 {
		t.Fatalf("expected empty artifacts map, got %+v", snap.Artifacts)
	}

	// Explicit false flags and diagram path encoding
	_, err = client.GetDiagramSnapshot(context.Background(), "diag/1", SnapshotOptions{
		IncludeDocs:         boolPtr(false),
		IncludeTaggedValues: boolPtr(false),
	})
	if err != nil {
		t.Fatalf("GetDiagramSnapshot failed: %v", err)
	}
	if !strings.Contains(seenQuery, "includeDocs=false") || !strings.Contains(seenQuery, "includeTaggedValues=false") {
		t.Fatalf("expected false query params, got %q", seenQuery)
	}
}

func TestSnapshotErrorsAndValidation(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.URL.Path == "/snapshot" {
			w.WriteHeader(http.StatusUnprocessableEntity)
			_, _ = w.Write([]byte(`{"status":422,"error":"Unprocessable Entity","message":"element limit exceeded"}`))
			return
		}
		w.WriteHeader(http.StatusNotFound)
		_, _ = w.Write([]byte(`{"status":404,"error":"Not Found","message":"Diagram not found: missing"}`))
	}))
	defer srv.Close()

	client, err := NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	_, err = client.GetProjectSnapshot(context.Background(), SnapshotOptions{})
	var apiErr *APIError
	if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusUnprocessableEntity {
		t.Fatalf("expected 422 APIError, got %v", err)
	}

	_, err = client.GetDiagramSnapshot(context.Background(), "missing", SnapshotOptions{})
	if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusNotFound {
		t.Fatalf("expected 404 APIError, got %v", err)
	}

	if _, err := client.GetDiagramSnapshot(context.Background(), "   ", SnapshotOptions{}); err == nil {
		t.Fatal("expected error for blank diagram ID")
	}
}

func TestSnapshotTimeoutAndBodyLimitWiring(t *testing.T) {
	if SnapshotTimeout < 35*time.Second {
		t.Fatalf("SnapshotTimeout must be >= 35s, got %s", SnapshotTimeout)
	}
	if maxSnapshotBodyBytes != 16*1024*1024 {
		t.Fatalf("expected 16 MB maxSnapshotBodyBytes, got %d", maxSnapshotBodyBytes)
	}

	baseHTTP := &http.Client{Timeout: DefaultTimeout}
	client, err := NewClient("http://127.0.0.1:19876", baseHTTP)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	upgraded := client.httpClientForMinTimeout(SnapshotTimeout)
	if upgraded.Timeout != SnapshotTimeout {
		t.Fatalf("expected upgraded timeout %s, got %s", SnapshotTimeout, upgraded.Timeout)
	}
	if baseHTTP.Timeout != DefaultTimeout {
		t.Fatalf("base http.Client timeout must not be mutated, got %s", baseHTTP.Timeout)
	}

	// Context cancellation still terminates immediately
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		<-r.Context().Done()
	}))
	defer srv.Close()
	cancelClient, err := NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 50*time.Millisecond)
	defer cancel()
	if _, err := cancelClient.GetProjectSnapshot(ctx, SnapshotOptions{}); !errors.Is(err, context.DeadlineExceeded) {
		t.Fatalf("expected context.DeadlineExceeded, got %v", err)
	}
}
