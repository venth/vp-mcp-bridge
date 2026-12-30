package modeldiff

import (
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestEscapeKeySegment(t *testing.T) {
	got := escapeKeySegment("a/b:c|d%e")
	want := "a%2Fb%3Ac%7Cd%25e"
	if got != want {
		t.Fatalf("escapeKeySegment = %q, want %q", got, want)
	}
}

func TestScopedKeysOverloadsAndRequirements(t *testing.T) {
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Elements: []vpclient.SnapshotElement{
			{ID: "p1", ModelType: "Package", Name: "api/v1:core"},
			{
				ID:        "c1",
				ModelType: "Class",
				Name:      "Calc",
				ParentID:  "p1",
				Operations: []vpclient.SnapshotOperation{
					{ID: "op1", Name: "add", Parameters: []vpclient.Parameter{{Name: "a", Type: "int"}, {Name: "b", Type: "int"}}},
					{ID: "op2", Name: "add", Parameters: []vpclient.Parameter{{Name: "a", Type: "double"}}},
				},
			},
			{
				ID:          "r1",
				ModelType:   "Requirement",
				Name:        "Latency",
				ParentID:    "p1",
				Requirement: &vpclient.RequirementDetails{RequirementID: "REQ-01:A"},
			},
		},
		Relationships: []vpclient.SnapshotRelationship{
			{ID: "m1", ModelType: "Message", SourceID: "c1", TargetID: "c1", Message: &vpclient.MessageDetails{OperationID: "op1", OperationName: "add"}},
			{ID: "m2", ModelType: "Message", SourceID: "c1", TargetID: "c1", Message: &vpclient.MessageDetails{OperationID: "op2", OperationName: "add"}},
		},
	}

	res, err := Canonicalize(wire, CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize failed: %v", err)
	}
	if len(res.Warnings) != 0 {
		t.Fatalf("expected 0 warnings, got %v", res.Warnings)
	}

	byName := make(map[string]Element)
	for _, e := range res.Snapshot.Elements {
		byName[e.Name] = e
	}
	if got := byName["Calc"].Key; got != "Package:api%2Fv1%3Acore/Class:Calc" {
		t.Fatalf("unexpected escaped Class key: %q", got)
	}
	if got := byName["Latency"].Key; got != "Package:api%2Fv1%3Acore/Requirement:Latency[reqId=REQ-01%3AA]" {
		t.Fatalf("unexpected Requirement key: %q", got)
	}

	opKeys := make(map[string]bool)
	for _, r := range res.Snapshot.Relationships {
		if r.Message != nil && r.Message.OperationKey != "" {
			opKeys[r.Message.OperationKey] = true
		}
	}
	wantOp1 := "Package:api%2Fv1%3Acore/Class:Calc/Operation:add(int,int)"
	wantOp2 := "Package:api%2Fv1%3Acore/Class:Calc/Operation:add(double)"
	if !opKeys[wantOp1] || !opKeys[wantOp2] {
		t.Fatalf("expected overloaded operation keys %q and %q, got %v", wantOp1, wantOp2, opKeys)
	}
}

func TestAnonymousBpmnEventsGatewaysAndIsomorphicTwins(t *testing.T) {
	build := func(idPrefix string) *vpclient.SnapshotWire {
		return &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "project"},
			Elements: []vpclient.SnapshotElement{
				{ID: idPrefix + "pool", ModelType: "BPPool", Name: "Process"},
				{ID: idPrefix + "start", ModelType: "BPStartEvent", Name: "", ParentID: idPrefix + "pool", Bpmn: &vpclient.BpmnDetails{EventPosition: "start", EventTrigger: "none"}},
				{ID: idPrefix + "gw", ModelType: "BPGateway", Name: "", ParentID: idPrefix + "pool", Bpmn: &vpclient.BpmnDetails{GatewayType: "parallel", GatewayDirection: "diverging"}},
				// Two genuinely isomorphic unnamed tasks hanging off the parallel gateway.
				{ID: idPrefix + "t1", ModelType: "BPTask", Name: "", ParentID: idPrefix + "pool", Bpmn: &vpclient.BpmnDetails{TaskType: "service"}},
				{ID: idPrefix + "t2", ModelType: "BPTask", Name: "", ParentID: idPrefix + "pool", Bpmn: &vpclient.BpmnDetails{TaskType: "service"}},
				{ID: idPrefix + "end", ModelType: "BPEndEvent", Name: "", ParentID: idPrefix + "pool", Bpmn: &vpclient.BpmnDetails{EventPosition: "end", EventTrigger: "none"}},
			},
			Relationships: []vpclient.SnapshotRelationship{
				{ID: idPrefix + "f0", ModelType: "BPSequenceFlow", SourceID: idPrefix + "start", TargetID: idPrefix + "gw"},
				{ID: idPrefix + "f1", ModelType: "BPSequenceFlow", SourceID: idPrefix + "gw", TargetID: idPrefix + "t1"},
				{ID: idPrefix + "f2", ModelType: "BPSequenceFlow", SourceID: idPrefix + "gw", TargetID: idPrefix + "t2"},
				{ID: idPrefix + "f3", ModelType: "BPSequenceFlow", SourceID: idPrefix + "t1", TargetID: idPrefix + "end"},
				{ID: idPrefix + "f4", ModelType: "BPSequenceFlow", SourceID: idPrefix + "t2", TargetID: idPrefix + "end"},
			},
		}
	}

	r1, err := Canonicalize(build("a_"), CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("r1 canonicalize failed: %v", err)
	}
	r2, err := Canonicalize(build("z_"), CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("r2 canonicalize failed: %v", err)
	}
	if r1.Snapshot.ContentHash != r2.Snapshot.ContentHash {
		t.Fatalf("isomorphic BPMN graphs with different VP IDs should match hash: %s vs %s", r1.Snapshot.ContentHash, r2.Snapshot.ContentHash)
	}
	b1, _ := MarshalCanonical(r1.Snapshot)
	b2, _ := MarshalCanonical(r2.Snapshot)
	if string(b1) != string(b2) {
		t.Fatalf("expected byte-identical canonical JSON:\n%s\nvs\n%s", b1, b2)
	}

	keys := make(map[string]bool)
	for _, el := range r1.Snapshot.Elements {
		if keys[el.Key] {
			t.Fatalf("duplicate element key %q", el.Key)
		}
		keys[el.Key] = true
		if el.Name == "" && !strings.Contains(el.Key, ":~fp(") {
			t.Fatalf("expected ~fp(...) key for anonymous element %s, got %q", el.ModelType, el.Key)
		}
	}
}

func TestDuplicateNamesSameAndSiblingPackages(t *testing.T) {
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Elements: []vpclient.SnapshotElement{
			{ID: "p1", ModelType: "Package", Name: "alpha"},
			{ID: "p2", ModelType: "Package", Name: "beta"},
			{ID: "c1", ModelType: "Class", Name: "Item", ParentID: "p1", Attributes: []vpclient.SnapshotAttribute{{ID: "a1", Name: "sku", Type: "String"}}},
			{ID: "c2", ModelType: "Class", Name: "Item", ParentID: "p1", Attributes: []vpclient.SnapshotAttribute{{ID: "a2", Name: "qty", Type: "int"}}},
			{ID: "c3", ModelType: "Class", Name: "Item", ParentID: "p2"},
		},
	}

	res, err := Canonicalize(wire, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize failed: %v", err)
	}
	seen := make(map[string]bool)
	for _, el := range res.Snapshot.Elements {
		if seen[el.Key] {
			t.Fatalf("collision on key %q", el.Key)
		}
		seen[el.Key] = true
	}
	if !seen["Package:beta/Class:Item"] {
		t.Fatalf("expected unscoped sibling duplicate in beta to have clean key, got %v", seen)
	}
	if !seen["Package:alpha/Class:Item#1"] || !seen["Package:alpha/Class:Item#2"] {
		t.Fatalf("expected same-container duplicates disambiguated #1/#2, got %v", seen)
	}
}

func TestUnifiedActivationKeying(t *testing.T) {
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d1"},
		Elements: []vpclient.SnapshotElement{
			{ID: "ll1", ModelType: "InteractionLifeLine", Name: "Client"},
			{ID: "act1", ModelType: "InteractionActor", Name: "User"},
		},
		Relationships: []vpclient.SnapshotRelationship{
			{ID: "m1", ModelType: "Message", SourceID: "act1", TargetID: "ll1", Name: "login"},
		},
		Diagrams: []vpclient.SnapshotDiagram{
			{
				ID:          "d1",
				DiagramType: "InteractionDiagram",
				Name:        "Login",
				Nodes: []vpclient.SnapshotDiagramNode{
					{NodeID: "sn_actor", ElementID: "act1", ShapeType: "InteractionActor"},
					{NodeID: "sn_ll", ElementID: "ll1", ShapeType: "InteractionLifeLine"},
					{NodeID: "sn_a1", ElementID: "", ShapeType: "Activation", ParentNodeID: "sn_actor"},
					{NodeID: "sn_a2", ElementID: "", ShapeType: "Activation", ParentNodeID: "sn_ll"},
					{NodeID: "sn_a3", ElementID: "", ShapeType: "Activation", ParentNodeID: "sn_ll"},
				},
				Edges: []vpclient.SnapshotDiagramEdge{
					{EdgeID: "e1", RelationshipID: "m1", ModelType: "Message", SourceNodeID: "sn_a1", TargetNodeID: "sn_a2", Name: "login", SequenceIndex: intPtr(0)},
				},
			},
		},
	}

	res, err := Canonicalize(wire, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize failed: %v", err)
	}
	nodeKeys := make(map[string]bool)
	for _, n := range res.Snapshot.Diagrams[0].Nodes {
		nodeKeys[n.NodeKey] = true
	}
	want := []string{
		"InteractionActor:User/Activation:0",
		"InteractionLifeLine:Client/Activation:0",
		"InteractionLifeLine:Client/Activation:none",
	}
	for _, w := range want {
		if !nodeKeys[w] {
			t.Errorf("expected Activation nodeKey %q, got %v", w, nodeKeys)
		}
	}
}

func TestFingerprintIDInvarianceUnnamedContainersDuplicateDiagramsAndCollidingViews(t *testing.T) {
	t.Run("unnamed sibling BPSubProcess containers owning distinct tasks", func(t *testing.T) {
		build := func(sub1ID, sub2ID string) *vpclient.SnapshotWire {
			return &vpclient.SnapshotWire{
				WireVersion: 1,
				Scope:       vpclient.SnapshotScope{Kind: "project"},
				Elements: []vpclient.SnapshotElement{
					{ID: "pool", ModelType: "BPPool", Name: "Main"},
					{ID: sub1ID, ModelType: "BPSubProcess", Name: "", ParentID: "pool"},
					{ID: sub2ID, ModelType: "BPSubProcess", Name: "", ParentID: "pool"},
					{ID: "t_a", ModelType: "BPTask", Name: "Approve", ParentID: sub1ID},
					{ID: "t_b", ModelType: "BPTask", Name: "Reject", ParentID: sub2ID},
				},
			}
		}
		r1, err := Canonicalize(build("sub_a", "sub_z"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r1 failed: %v", err)
		}
		r2, err := Canonicalize(build("sub_z", "sub_a"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r2 failed: %v", err)
		}
		if r1.Snapshot.ContentHash != r2.Snapshot.ContentHash {
			t.Fatalf("unnamed BPSubProcess hash leaked raw VP IDs: %s != %s", r1.Snapshot.ContentHash, r2.Snapshot.ContentHash)
		}
		rep, err := Compare(r1.Snapshot, r2.Snapshot, CompareOptions{Mode: ModeGolden})
		if err != nil || !rep.Equal {
			t.Fatalf("expected ModeGolden Equal=true, got rep=%+v err=%v", rep, err)
		}
	})

	t.Run("same-named ClassDiagrams showing different classes", func(t *testing.T) {
		build := func(d1ID, d2ID string) *vpclient.SnapshotWire {
			return &vpclient.SnapshotWire{
				WireVersion: 1,
				Scope:       vpclient.SnapshotScope{Kind: "project"},
				Elements: []vpclient.SnapshotElement{
					{ID: "c_alpha", ModelType: "Class", Name: "Alpha"},
					{ID: "c_beta", ModelType: "Class", Name: "Beta"},
				},
				Diagrams: []vpclient.SnapshotDiagram{
					{
						ID: d1ID, DiagramType: "ClassDiagram", Name: "Overview",
						Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "c_alpha", ShapeType: "Class"}},
					},
					{
						ID: d2ID, DiagramType: "ClassDiagram", Name: "Overview",
						Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n2", ElementID: "c_beta", ShapeType: "Class"}},
					},
				},
			}
		}
		r1, err := Canonicalize(build("d_a", "d_z"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r1 failed: %v", err)
		}
		r2, err := Canonicalize(build("d_z", "d_a"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r2 failed: %v", err)
		}
		if r1.Snapshot.ContentHash != r2.Snapshot.ContentHash {
			t.Fatalf("duplicate ClassDiagram hash leaked raw VP IDs: %s != %s", r1.Snapshot.ContentHash, r2.Snapshot.ContentHash)
		}
		rep, err := Compare(r1.Snapshot, r2.Snapshot, CompareOptions{Mode: ModeGolden})
		if err != nil || !rep.Equal {
			t.Fatalf("expected ModeGolden Equal=true, got rep=%+v err=%v", rep, err)
		}
	})

	t.Run("colliding diagram views differing in BlackBox and Collapsed", func(t *testing.T) {
		build := func(n1ID, n2ID string) *vpclient.SnapshotWire {
			return &vpclient.SnapshotWire{
				WireVersion: 1,
				Scope:       vpclient.SnapshotScope{Kind: "project"},
				Elements: []vpclient.SnapshotElement{
					{ID: "pool1", ModelType: "BPPool", Name: "Partner"},
				},
				Diagrams: []vpclient.SnapshotDiagram{
					{
						ID: "d1", DiagramType: "BusinessProcessDiagram", Name: "Collab",
						Nodes: []vpclient.SnapshotDiagramNode{
							{NodeID: n1ID, ElementID: "pool1", ShapeType: "BPPool", BlackBox: boolPtr(true), Collapsed: boolPtr(false)},
							{NodeID: n2ID, ElementID: "pool1", ShapeType: "BPPool", BlackBox: boolPtr(false), Collapsed: boolPtr(true)},
						},
					},
				},
			}
		}
		r1, err := Canonicalize(build("n_a", "n_z"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r1 failed: %v", err)
		}
		r2, err := Canonicalize(build("n_z", "n_a"), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("r2 failed: %v", err)
		}
		if r1.Snapshot.ContentHash != r2.Snapshot.ContentHash {
			t.Fatalf("colliding view hash leaked raw NodeIDs: %s != %s", r1.Snapshot.ContentHash, r2.Snapshot.ContentHash)
		}
		rep, err := Compare(r1.Snapshot, r2.Snapshot, CompareOptions{Mode: ModeGolden})
		if err != nil || !rep.Equal {
			t.Fatalf("expected ModeGolden Equal=true, got rep=%+v err=%v", rep, err)
		}
	})
}
