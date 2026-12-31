package modeldiff

import (
	"bytes"
	"encoding/json"
	"fmt"
	"math/rand"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestCanonicalizeShuffleAndRandomIDInvariance(t *testing.T) {
	base := func(seed int64) *vpclient.SnapshotWire {
		r := rand.New(rand.NewSource(seed))
		idMap := make(map[string]string)
		remap := func(orig string) string {
			if orig == "" {
				return ""
			}
			if mapped, ok := idMap[orig]; ok {
				return mapped
			}
			nid := fmt.Sprintf("vp_%08x", r.Uint32())
			idMap[orig] = nid
			return nid
		}

		elems := []vpclient.SnapshotElement{
			{ID: remap("pkg1"), ModelType: "Package", Name: "core"},
			{
				ID:            remap("cls1"),
				ModelType:     "Class",
				Name:          "Order",
				ParentID:      remap("pkg1"),
				Stereotypes:   []string{"zeta", "alpha", "alpha"},
				SubDiagramIDs: []string{remap("d2"), remap("d1")},
				TaggedValues: []vpclient.TaggedValue{
					{Name: "tier", Value: "1", Type: "text"},
					{Name: "owner", Value: "checkout", Type: "text"},
				},
				Attributes: []vpclient.SnapshotAttribute{
					{ID: remap("a1"), Name: "total", Type: "Decimal", Visibility: "private"},
					{ID: remap("a2"), Name: "id", Type: "String", Visibility: "private"},
				},
				Operations: []vpclient.SnapshotOperation{
					{ID: remap("o1"), Name: "pay", ReturnType: "bool", Parameters: []vpclient.Parameter{{Name: "amt", Type: "Decimal"}}},
					{ID: remap("o2"), Name: "cancel", ReturnType: "void"},
				},
			},
			{ID: remap("cls2"), ModelType: "Class", Name: "Customer", ParentID: remap("pkg1")},
			{ID: remap("pool"), ModelType: "BPPool", Name: "Flow"},
			{ID: remap("ev"), ModelType: "BPStartEvent", ParentID: remap("pool"), Bpmn: &vpclient.BpmnDetails{EventPosition: "start", EventTrigger: "none"}},
			{ID: remap("tsk"), ModelType: "BPTask", Name: "Validate", ParentID: remap("pool"), Bpmn: &vpclient.BpmnDetails{TaskType: "user"}},
		}
		rels := []vpclient.SnapshotRelationship{
			{ID: remap("r1"), ModelType: "Association", Name: "buyer", SourceID: remap("cls1"), TargetID: remap("cls2"), FromEnd: &vpclient.SnapshotAssociationEnd{AggregationKind: "composite", Multiplicity: "1"}, ToEnd: &vpclient.SnapshotAssociationEnd{AggregationKind: "none", Multiplicity: "1"}},
			{ID: remap("r2"), ModelType: "BPSequenceFlow", SourceID: remap("ev"), TargetID: remap("tsk")},
			{ModelType: "Transit", SourceID: remap("cls1"), TargetID: remap("tsk")},
		}
		diags := []vpclient.SnapshotDiagram{
			{
				ID: remap("d1"), DiagramType: "ClassDiagram", Name: "Domain",
				Nodes: []vpclient.SnapshotDiagramNode{
					{NodeID: remap("n1"), ElementID: remap("cls1"), ShapeType: "Class"},
					{NodeID: remap("n2"), ElementID: remap("cls2"), ShapeType: "Class"},
				},
				Edges: []vpclient.SnapshotDiagramEdge{
					{EdgeID: remap("e1"), RelationshipID: remap("r1"), ModelType: "Association", SourceNodeID: remap("n1"), TargetNodeID: remap("n2"), Name: "buyer"},
				},
			},
			{
				ID: remap("d2"), DiagramType: "BusinessProcessDiagram", Name: "Checkout",
				Nodes: []vpclient.SnapshotDiagramNode{
					{NodeID: remap("n3"), ElementID: remap("pool"), ShapeType: "BPPool"},
					{NodeID: remap("n4"), ElementID: remap("ev"), ShapeType: "BPStartEvent", ParentNodeID: remap("n3")},
					{NodeID: remap("n5"), ElementID: remap("tsk"), ShapeType: "BPTask", ParentNodeID: remap("n3")},
				},
				Edges: []vpclient.SnapshotDiagramEdge{
					{EdgeID: remap("e2"), RelationshipID: remap("r2"), ModelType: "BPSequenceFlow", SourceNodeID: remap("n4"), TargetNodeID: remap("n5")},
				},
			},
		}

		// Shuffle every unordered collection.
		r.Shuffle(len(elems), func(i, j int) { elems[i], elems[j] = elems[j], elems[i] })
		for i := range elems {
			r.Shuffle(len(elems[i].Stereotypes), func(a, b int) {
				elems[i].Stereotypes[a], elems[i].Stereotypes[b] = elems[i].Stereotypes[b], elems[i].Stereotypes[a]
			})
			r.Shuffle(len(elems[i].TaggedValues), func(a, b int) {
				elems[i].TaggedValues[a], elems[i].TaggedValues[b] = elems[i].TaggedValues[b], elems[i].TaggedValues[a]
			})
			r.Shuffle(len(elems[i].Attributes), func(a, b int) {
				elems[i].Attributes[a], elems[i].Attributes[b] = elems[i].Attributes[b], elems[i].Attributes[a]
			})
			r.Shuffle(len(elems[i].Operations), func(a, b int) {
				elems[i].Operations[a], elems[i].Operations[b] = elems[i].Operations[b], elems[i].Operations[a]
			})
			r.Shuffle(len(elems[i].SubDiagramIDs), func(a, b int) {
				elems[i].SubDiagramIDs[a], elems[i].SubDiagramIDs[b] = elems[i].SubDiagramIDs[b], elems[i].SubDiagramIDs[a]
			})
		}
		r.Shuffle(len(rels), func(i, j int) { rels[i], rels[j] = rels[j], rels[i] })
		r.Shuffle(len(diags), func(i, j int) { diags[i], diags[j] = diags[j], diags[i] })
		for i := range diags {
			r.Shuffle(len(diags[i].Nodes), func(a, b int) { diags[i].Nodes[a], diags[i].Nodes[b] = diags[i].Nodes[b], diags[i].Nodes[a] })
			r.Shuffle(len(diags[i].Edges), func(a, b int) { diags[i].Edges[a], diags[i].Edges[b] = diags[i].Edges[b], diags[i].Edges[a] })
		}

		return &vpclient.SnapshotWire{
			WireVersion:   1,
			Scope:         vpclient.SnapshotScope{Kind: "project"},
			Metadata:      vpclient.SnapshotMetadata{ProjectName: "Shop"},
			Elements:      elems,
			Relationships: rels,
			Diagrams:      diags,
			Artifacts:     map[string]any{"customExt": map[string]any{"z": 1, "a": 2}},
		}
	}

	refRes, err := Canonicalize(base(1), CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("seed 1 canonicalize failed: %v", err)
	}
	if len(refRes.Warnings) != 0 {
		t.Fatalf("expected 0 warnings, got %v", refRes.Warnings)
	}
	refBytes, err := MarshalCanonical(refRes.Snapshot)
	if err != nil {
		t.Fatalf("MarshalCanonical failed: %v", err)
	}

	for seed := int64(2); seed <= 10; seed++ {
		gotRes, err := Canonicalize(base(seed), CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("seed %d canonicalize failed: %v", seed, err)
		}
		if gotRes.Snapshot.ContentHash != refRes.Snapshot.ContentHash {
			t.Fatalf("seed %d hash mismatch: %s != %s", seed, gotRes.Snapshot.ContentHash, refRes.Snapshot.ContentHash)
		}
		gotBytes, _ := MarshalCanonical(gotRes.Snapshot)
		if !bytes.Equal(gotBytes, refBytes) {
			t.Fatalf("seed %d canonical JSON mismatch:\n%s\nvs\n%s", seed, gotBytes, refBytes)
		}
	}
}

func TestCanonicalizeResilientDanglingRefs(t *testing.T) {
	makeWire := func(missingID string) *vpclient.SnapshotWire {
		return &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "project"},
			Elements: []vpclient.SnapshotElement{
				{
					ID:            "e1",
					ModelType:     "Class",
					Name:          "Orphan",
					ParentID:      missingID,
					ClassifierID:  missingID,
					SubDiagramIDs: []string{"diag_" + missingID},
				},
			},
			Relationships: []vpclient.SnapshotRelationship{
				{ID: "r1", ModelType: "Dependency", SourceID: "e1", TargetID: "tgt_" + missingID},
			},
		}
	}

	r1, err := Canonicalize(makeWire("deadbeef"), CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("expected resilient Canonicalize without error, got %v", err)
	}
	r2, err := Canonicalize(makeWire("cafebabe"), CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("expected resilient Canonicalize without error, got %v", err)
	}

	if len(r1.Warnings) < 4 {
		t.Fatalf("expected warnings for dangling refs, got %v", r1.Warnings)
	}
	if !strings.Contains(strings.Join(r1.Warnings, "\n"), "deadbeef") {
		t.Fatalf("expected missing raw ID in warnings, got %v", r1.Warnings)
	}
	if r1.Snapshot.Elements[0].ParentKey != DanglingRef || r1.Snapshot.Relationships[0].TargetKey != DanglingRef {
		t.Fatalf("expected ~dangling sentinel, got parent=%q target=%q", r1.Snapshot.Elements[0].ParentKey, r1.Snapshot.Relationships[0].TargetKey)
	}
	if r1.Snapshot.ContentHash != r2.Snapshot.ContentHash {
		t.Fatalf("contentHash must be independent of raw dangling VP IDs: %s vs %s", r1.Snapshot.ContentHash, r2.Snapshot.ContentHash)
	}
}

func TestCanonicalizeElidesSentinelsAndDefaultsAndNormalizesProse(t *testing.T) {
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Elements: []vpclient.SnapshotElement{
			{
				ID:            "c1",
				ModelType:     "Class",
				Name:          "  Widget  ",
				Documentation: "\r\n\r\nLine one   \r\n\r\nLine two\t \r\n\r\n",
				Classifier: &vpclient.SnapshotClassifierDetails{
					Visibility: "Unspecified",
					IsAbstract: boolPtr(false),
					IsLeaf:     boolPtr(false),
					IsActive:   boolPtr(false),
				},
				Attributes: []vpclient.SnapshotAttribute{
					{
						ID:           "a1",
						Name:         "count",
						Visibility:   "unspecified",
						Multiplicity: "Unspecified",
						IsStatic:     boolPtr(false),
						IsReadOnly:   boolPtr(false),
						IsDerived:    boolPtr(false),
					},
				},
			},
		},
	}

	res, err := Canonicalize(wire, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize failed: %v", err)
	}
	el := res.Snapshot.Elements[0]
	if el.Name != "Widget" {
		t.Fatalf("expected trimmed name 'Widget', got %q", el.Name)
	}
	if el.Documentation != "Line one\n\nLine two" {
		t.Fatalf("unexpected normalized prose: %q", el.Documentation)
	}
	if el.Classifier != nil {
		t.Fatalf("expected empty/default Classifier to be elided, got %+v", el.Classifier)
	}
	raw, err := MarshalCanonical(res.Snapshot)
	if err != nil {
		t.Fatalf("MarshalCanonical failed: %v", err)
	}
	text := string(raw)
	for _, forbidden := range []string{"isAbstract", "isStatic", "isReadOnly", "isDerived", "Unspecified", "unspecified", "vpId"} {
		if strings.Contains(text, forbidden) {
			t.Fatalf("expected %q to be elided from canonical JSON, got: %s", forbidden, text)
		}
	}

	// Explicitly spelled defaults in decoded schemaVersion: 1 JSON must normalize to identical hash.
	explicitJSON := `{
		"schemaVersion": 1,
		"scope": {"kind": "project"},
		"metadata": {},
		"elements": [{
			"key": "Class:Widget",
			"modelType": "Class",
			"name": "Widget",
			"documentation": "Line one\n\nLine two",
			"stereotypes": [],
			"subDiagramKeys": [],
			"classifier": {"visibility": "Unspecified", "isAbstract": false, "isLeaf": false, "isActive": false},
			"attributes": [{"name": "count", "visibility": "unspecified", "isStatic": false, "stereotypes": []}]
		}]
	}`
	var decoded Snapshot
	if err := json.Unmarshal([]byte(explicitJSON), &decoded); err != nil {
		t.Fatalf("decode explicit JSON: %v", err)
	}
	norm, err := NormalizeSnapshot(decoded, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("NormalizeSnapshot failed: %v", err)
	}
	if norm.ContentHash != res.Snapshot.ContentHash {
		t.Fatalf("explicit defaults should hash equal to omitted fields: %s != %s", norm.ContentHash, res.Snapshot.ContentHash)
	}
}

func TestArtifactsExtraRoundTripAndHashInclusion(t *testing.T) {
	w1 := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Artifacts: map[string]any{
			"decisionTables": []any{
				map[string]any{"key": "decisionTables:T1", "name": "T1"},
			},
			"futureMatrix": map[string]any{"b": 2, "a": []any{"x", "y"}},
		},
	}
	w2 := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Artifacts: map[string]any{
			"decisionTables": []any{
				map[string]any{"key": "decisionTables:T1", "name": "T1"},
			},
			"futureMatrix": map[string]any{"b": 3, "a": []any{"x", "y"}},
		},
	}

	r1, err := Canonicalize(w1, CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("w1 canonicalize failed: %v", err)
	}
	r2, err := Canonicalize(w2, CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("w2 canonicalize failed: %v", err)
	}
	if r1.Snapshot.ContentHash == r2.Snapshot.ContentHash {
		t.Fatal("expected unknown artifacts.Extra changes to alter contentHash")
	}

	raw, err := MarshalCanonical(r1.Snapshot)
	if err != nil {
		t.Fatalf("MarshalCanonical failed: %v", err)
	}
	var roundTripped Snapshot
	if err := json.Unmarshal(raw, &roundTripped); err != nil {
		t.Fatalf("Unmarshal round-trip failed: %v", err)
	}
	if roundTripped.Artifacts == nil || string(roundTripped.Artifacts.Extra["futureMatrix"]) != `{"a":["x","y"],"b":2}` {
		t.Fatalf("expected preserved Extra key, got %+v", roundTripped.Artifacts)
	}
}

func TestExcludedBPMessageIDIsAcceptedAndOmitsMessageKeyWithoutWarning(t *testing.T) {
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Elements: []vpclient.SnapshotElement{
			{ID: "p1", ModelType: "BPPool", Name: "Buyer"},
			{ID: "p2", ModelType: "BPPool", Name: "Seller"},
		},
		Relationships: []vpclient.SnapshotRelationship{
			{
				ID:        "mf1",
				ModelType: "BPMessageFlow",
				SourceID:  "p1",
				TargetID:  "p2",
				Bpmn: &vpclient.BpmnDetails{
					ElementKind: "message_flow",
					MessageID:   "excluded_bp_message_id",
					MessageName: "Order Request",
				},
			},
		},
	}

	if vs := ValidateWire(wire); len(vs) != 0 {
		t.Fatalf("expected 0 ValidateWire violations for excluded BPMessage bpmn.messageId, got %v", vs)
	}

	res, err := Canonicalize(wire, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize failed: %v", err)
	}
	if len(res.Warnings) != 0 {
		t.Fatalf("expected 0 warnings for excluded BPMessage bpmn.messageId, got %v", res.Warnings)
	}
	if len(res.Snapshot.Relationships) != 1 || res.Snapshot.Relationships[0].Bpmn == nil {
		t.Fatalf("expected 1 BPMessageFlow relationship with bpmn details, got %+v", res.Snapshot.Relationships)
	}
	got := res.Snapshot.Relationships[0].Bpmn
	if got.MessageKey != "" {
		t.Fatalf("expected MessageKey to be omitted, got %q", got.MessageKey)
	}
	if got.MessageName != "Order Request" {
		t.Fatalf("expected MessageName %q, got %q", "Order Request", got.MessageName)
	}
}

func TestCanonicalizeParallelOverloadedMessagesStripIDsAndShuffleInvariance(t *testing.T) {
	makeWire := func(m1ID, m2ID string, swapOrder bool) *vpclient.SnapshotWire {
		rels := []vpclient.SnapshotRelationship{
			{
				ID:        m1ID,
				ModelType: "Message",
				Name:      "add",
				SourceID:  "ll1",
				TargetID:  "ll2",
				Message: &vpclient.MessageDetails{
					MessageKind:   "call",
					OperationID:   "op_int",
					OperationName: "add",
				},
			},
			{
				ID:        m2ID,
				ModelType: "Message",
				Name:      "add",
				SourceID:  "ll1",
				TargetID:  "ll2",
				Message: &vpclient.MessageDetails{
					MessageKind:   "call",
					OperationID:   "op_str",
					OperationName: "add",
				},
			},
		}
		if swapOrder {
			rels[0], rels[1] = rels[1], rels[0]
		}
		return &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "project"},
			Elements: []vpclient.SnapshotElement{
				{
					ID:        "cls",
					ModelType: "Class",
					Name:      "Calc",
					Operations: []vpclient.SnapshotOperation{
						{ID: "op_int", Name: "add", Parameters: []vpclient.Parameter{{Name: "x", Type: "int"}}},
						{ID: "op_str", Name: "add", Parameters: []vpclient.Parameter{{Name: "s", Type: "String"}}},
					},
				},
				{ID: "ll1", ModelType: "InteractionLifeLine", Name: "Client"},
				{ID: "ll2", ModelType: "InteractionLifeLine", Name: "Server", ClassifierID: "cls"},
			},
			Relationships: rels,
		}
	}

	// Put m1ID > m2ID while m1 comes first in slice so StripIDs:false sorts differently from StripIDs:true.
	w1 := makeWire("z_msg_1", "a_msg_2", false)
	resKeep, err := Canonicalize(w1, CanonicalizeOptions{StripIDs: false})
	if err != nil {
		t.Fatalf("Canonicalize(StripIDs:false) failed: %v", err)
	}
	resStrip, err := Canonicalize(w1, CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize(StripIDs:true) failed: %v", err)
	}
	if resKeep.Snapshot.ContentHash != resStrip.Snapshot.ContentHash {
		t.Fatalf("StripIDs changed contentHash for parallel overloaded Messages: %s != %s",
			resKeep.Snapshot.ContentHash, resStrip.Snapshot.ContentHash)
	}

	// Swapped slice order and swapped vpIds must produce the exact same ContentHash.
	w2 := makeWire("a_msg_1", "z_msg_2", true)
	resSwapped, err := Canonicalize(w2, CanonicalizeOptions{StripIDs: false})
	if err != nil {
		t.Fatalf("Canonicalize(swapped) failed: %v", err)
	}
	if resSwapped.Snapshot.ContentHash != resKeep.Snapshot.ContentHash {
		t.Fatalf("swapped order/vpIds changed contentHash for parallel overloaded Messages: %s != %s",
			resSwapped.Snapshot.ContentHash, resKeep.Snapshot.ContentHash)
	}
}

func TestNormalizeArtifactsInnerTextAndIgnoreDocumentation(t *testing.T) {
	crlfSnap := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Artifacts: &Artifacts{
			DecisionTables: []DecisionTable{
				{
					Key:        "decisionTables:Approval",
					DiagramKey: "DTBDecisionTableEditorDiagram:Approval",
					Name:       "Approval",
					Conditions: []DecisionTableEntry{{Index: 0, Name: "  Score  ", Description: "Line 1  \r\nLine 2\r\n"}},
					Actions:    []DecisionTableEntry{{Index: 0, Name: "Decision"}},
					Rules: []DecisionTableRule{
						{
							Index:       0,
							Name:        " R1 ",
							Description: "Rule desc\r\nline 2  \r\n",
							ConditionValues: map[string]DecisionTableCell{
								"0": {Value: ">= 700\r\n", Description: "Cell\r\ndesc  \r\n"},
							},
							ActionValues: map[string]DecisionTableCell{
								"0": {Value: "Approve\r\n"},
							},
						},
					},
				},
			},
			BusinessRules: []BusinessRuleArtifact{
				{
					Key:           "businessRules:BR1",
					Name:          "  MinScore  ",
					RuleText:      "Score >= 700\r\nAlways\r\n",
					Documentation: "Internal author notes\r\n",
				},
			},
		},
	}

	lfSnap := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Artifacts: &Artifacts{
			DecisionTables: []DecisionTable{
				{
					Key:        "decisionTables:Approval",
					DiagramKey: "DTBDecisionTableEditorDiagram:Approval",
					Name:       "Approval",
					Conditions: []DecisionTableEntry{{Index: 0, Name: "Score", Description: "Line 1\nLine 2"}},
					Actions:    []DecisionTableEntry{{Index: 0, Name: "Decision"}},
					Rules: []DecisionTableRule{
						{
							Index:       0,
							Name:        "R1",
							Description: "Rule desc\nline 2",
							ConditionValues: map[string]DecisionTableCell{
								"0": {Value: ">= 700", Description: "Cell\ndesc"},
							},
							ActionValues: map[string]DecisionTableCell{
								"0": {Value: "Approve"},
							},
						},
					},
				},
			},
			BusinessRules: []BusinessRuleArtifact{
				{
					Key:           "businessRules:BR1",
					Name:          "MinScore",
					RuleText:      "Score >= 700\nAlways",
					Documentation: "",
				},
			},
		},
	}

	nCRLF, err := NormalizeSnapshot(crlfSnap, CanonicalizeOptions{IgnoreDocumentation: true})
	if err != nil {
		t.Fatalf("NormalizeSnapshot(crlf) failed: %v", err)
	}
	nLF, err := NormalizeSnapshot(lfSnap, CanonicalizeOptions{IgnoreDocumentation: true})
	if err != nil {
		t.Fatalf("NormalizeSnapshot(lf) failed: %v", err)
	}
	if nCRLF.ContentHash != nLF.ContentHash {
		t.Fatalf("CRLF inner text and IgnoreDocumentation on artifacts must normalize identically: %s != %s",
			nCRLF.ContentHash, nLF.ContentHash)
	}
	if nCRLF.Artifacts.BusinessRules[0].Documentation != "" {
		t.Fatalf("expected BusinessRuleArtifact.Documentation cleared under IgnoreDocumentation, got %q",
			nCRLF.Artifacts.BusinessRules[0].Documentation)
	}
}

func TestCanonicalizeReferencedDiagrams(t *testing.T) {
	t.Run("unique referenced diagram resolves identically to project scope with matching contentHash", func(t *testing.T) {
		projWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "project"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-sub"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
				{
					ID: "d-sub", DiagramType: "BusinessProcessDiagram", Name: "Order Fulfillment",
				},
			},
		}
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-sub"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-sub", DiagramType: "BusinessProcessDiagram", Name: "Order Fulfillment"},
			},
		}

		projRes, err := Canonicalize(projWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize(projWire) failed: %v", err)
		}
		diagRes, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize(diagWire) failed: %v", err)
		}
		if len(diagRes.Warnings) != 0 {
			t.Fatalf("expected 0 warnings, got %v", diagRes.Warnings)
		}
		if len(diagRes.Snapshot.Diagrams) != 1 {
			t.Fatalf("referencedDiagrams must not be added to Snapshot.Diagrams; got %d", len(diagRes.Snapshot.Diagrams))
		}
		if got := diagRes.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != "BusinessProcessDiagram:Order Fulfillment" {
			t.Fatalf("expected resolved subDiagramKeys [BusinessProcessDiagram:Order Fulfillment], got %v", got)
		}

		report, err := Compare(projRes.Snapshot, diagRes.Snapshot, CompareOptions{
			Mode:          ModeGolden,
			DiagramFilter: diagRes.Snapshot.Scope.RootDiagramKey,
		})
		if err != nil {
			t.Fatalf("Compare failed: %v", err)
		}
		if !report.Equal || len(report.Changes) != 0 || report.BeforeHash != report.AfterHash {
			t.Fatalf("expected strict 0-diff parity and matching hashes, got equal=%v before=%s after=%s changes=%v",
				report.Equal, report.BeforeHash, report.AfterHash, report.Changes)
		}
	})

	t.Run("colliding (diagramType, name) in referencedDiagrams falls back to ~dangling with warning", func(t *testing.T) {
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-dup-1", "d-dup-2"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-dup-1", DiagramType: "BusinessProcessDiagram", Name: "Shared Name"},
				{ID: "d-dup-2", DiagramType: "BusinessProcessDiagram", Name: "Shared Name"},
			},
		}

		res, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 2 {
			t.Fatalf("expected 2 ambiguity warnings, got %d: %v", len(res.Warnings), res.Warnings)
		}
		for _, w := range res.Warnings {
			if !strings.Contains(w, "ambiguous") || !strings.Contains(w, DanglingRef) {
				t.Fatalf("expected clear ambiguity warning with %s, got %q", DanglingRef, w)
			}
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})

	t.Run("truly missing subDiagramId still warns and rewrites to ~dangling", func(t *testing.T) {
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-missing"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
		}

		res, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 1 || !strings.Contains(res.Warnings[0], "d-missing") {
			t.Fatalf("expected 1 dangling warning for d-missing, got %v", res.Warnings)
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})

	t.Run("whitespace-only diagramType in referencedDiagrams warns and rewrites to ~dangling", func(t *testing.T) {
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-blank-type"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-blank-type", DiagramType: "  \t ", Name: "Order Fulfillment"},
			},
		}

		res, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 1 || !strings.Contains(res.Warnings[0], "d-blank-type") || !strings.Contains(res.Warnings[0], DanglingRef) {
			t.Fatalf("expected 1 malformed warning for d-blank-type with %s, got %v", DanglingRef, res.Warnings)
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})

	t.Run("unnamed referencedDiagrams warns and rewrites to ~dangling", func(t *testing.T) {
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-unnamed"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-unnamed", DiagramType: "BusinessProcessDiagram", Name: "   "},
			},
		}

		res, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 1 || !strings.Contains(res.Warnings[0], "unnamed") || !strings.Contains(res.Warnings[0], DanglingRef) {
			t.Fatalf("expected 1 unnamed warning with %s, got %v", DanglingRef, res.Warnings)
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})

	t.Run("root diagram vs referencedDiagrams (diagramType, name) collision warns and rewrites to ~dangling", func(t *testing.T) {
		diagWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d-root"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-collide"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-collide", DiagramType: "UseCaseDiagram", Name: "System Use Cases"},
			},
		}

		res, err := Canonicalize(diagWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 1 || !strings.Contains(res.Warnings[0], "ambiguous") || !strings.Contains(res.Warnings[0], DanglingRef) {
			t.Fatalf("expected 1 ambiguity warning with %s, got %v", DanglingRef, res.Warnings)
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})

	t.Run("project-scoped referencedDiagrams is ignored by Canonicalize", func(t *testing.T) {
		projWire := &vpclient.SnapshotWire{
			WireVersion: 1,
			Scope:       vpclient.SnapshotScope{Kind: "project"},
			Elements: []vpclient.SnapshotElement{
				{ID: "uc1", ModelType: "UseCase", Name: "Checkout", SubDiagramIDs: []string{"d-ref"}},
			},
			Diagrams: []vpclient.SnapshotDiagram{
				{
					ID: "d-root", DiagramType: "UseCaseDiagram", Name: "System Use Cases",
					Nodes: []vpclient.SnapshotDiagramNode{{NodeID: "n1", ElementID: "uc1", ShapeType: "UseCase"}},
				},
			},
			ReferencedDiagrams: []vpclient.WireReferencedDiagram{
				{ID: "d-ref", DiagramType: "BusinessProcessDiagram", Name: "Order Fulfillment"},
			},
		}

		res, err := Canonicalize(projWire, CanonicalizeOptions{StripIDs: true})
		if err != nil {
			t.Fatalf("Canonicalize failed: %v", err)
		}
		if len(res.Warnings) != 1 || !strings.Contains(res.Warnings[0], "d-ref") || !strings.Contains(res.Warnings[0], DanglingRef) {
			t.Fatalf("expected 1 dangling warning for project-scoped referencedDiagram d-ref, got %v", res.Warnings)
		}
		if got := res.Snapshot.Elements[0].SubDiagramKeys; len(got) != 1 || got[0] != DanglingRef {
			t.Fatalf("expected subDiagramKeys [%s], got %v", DanglingRef, got)
		}
	})
}
