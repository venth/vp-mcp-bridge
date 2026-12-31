package modeldiff

import (
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func intPtr(v int) *int       { return &v }
func boolPtr(v bool) *bool    { return &v }
func strPtr(v string) *string { return &v }

func minimalValidProjectWire() *vpclient.SnapshotWire {
	return &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Metadata:    vpclient.SnapshotMetadata{ProjectName: "Demo", VpVersion: "18.1", PluginVersion: "0.5.0"},
		Elements: []vpclient.SnapshotElement{
			{ID: "pkg1", ModelType: "Package", Name: "core", Stereotypes: []string{}, SubDiagramIDs: []string{}},
			{
				ID:            "cls1",
				ModelType:     "Class",
				Name:          "Order",
				ParentID:      "pkg1",
				Stereotypes:   []string{"entity"},
				SubDiagramIDs: []string{"d1"},
				Attributes: []vpclient.SnapshotAttribute{
					{ID: "attr1", Name: "id", Type: "String", Stereotypes: []string{}},
				},
				Operations: []vpclient.SnapshotOperation{
					{
						ID:          "op1",
						Name:        "submit",
						ReturnType:  "void",
						Stereotypes: []string{},
						Parameters:  []vpclient.Parameter{{Name: "amount", Type: "int", Direction: "in"}},
					},
				},
			},
			{ID: "cls2", ModelType: "Class", Name: "Customer", ParentID: "pkg1", Stereotypes: []string{}, SubDiagramIDs: []string{}},
		},
		Relationships: []vpclient.SnapshotRelationship{
			{
				ID:          "rel1",
				ModelType:   "Association",
				Name:        "buyer",
				SourceID:    "cls1",
				TargetID:    "cls2",
				Stereotypes: []string{},
				FromEnd:     &vpclient.SnapshotAssociationEnd{AggregationKind: "none", Multiplicity: "*"},
				ToEnd:       &vpclient.SnapshotAssociationEnd{AggregationKind: "none", Multiplicity: "1", Navigable: boolPtr(true)},
			},
			{
				ModelType:   "Transit",
				SourceID:    "cls1",
				TargetID:    "cls2",
				Stereotypes: []string{},
			},
		},
		Diagrams: []vpclient.SnapshotDiagram{
			{
				ID:          "d1",
				DiagramType: "ClassDiagram",
				Name:        "Domain",
				Nodes: []vpclient.SnapshotDiagramNode{
					{NodeID: "n1", ElementID: "cls1", ShapeType: "Class"},
					{NodeID: "n2", ElementID: "cls2", ShapeType: "Class"},
				},
				Edges: []vpclient.SnapshotDiagramEdge{
					{EdgeID: "e1", RelationshipID: "rel1", ModelType: "Association", SourceNodeID: "n1", TargetNodeID: "n2", Name: "buyer", Stereotypes: []string{}},
				},
			},
		},
		Artifacts: map[string]any{},
	}
}

func TestValidateWireValid(t *testing.T) {
	wire := minimalValidProjectWire()
	if got := ValidateWire(wire); len(got) != 0 {
		t.Fatalf("expected 0 violations, got %v", got)
	}
}

func TestValidateWireCatchesInvariantViolations(t *testing.T) {
	t.Run("nil wire", func(t *testing.T) {
		vs := ValidateWire(nil)
		if len(vs) != 1 || vs[0].Code != "NIL_WIRE" {
			t.Fatalf("expected NIL_WIRE, got %v", vs)
		}
	})

	t.Run("bad version and scope", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.WireVersion = 2
		w.Scope.RootDiagramID = "d1"
		vs := ValidateWire(w)
		if !hasViolationCode(vs, "INVALID_WIRE_VERSION") || !hasViolationCode(vs, "INVALID_SCOPE") {
			t.Fatalf("expected version & scope violations, got %v", vs)
		}
	})

	t.Run("duplicate and empty IDs", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Elements = append(w.Elements, vpclient.SnapshotElement{ID: "cls1", ModelType: "Class", Name: "Dup"})
		w.Elements = append(w.Elements, vpclient.SnapshotElement{ID: "", ModelType: "Class", Name: "Empty"})
		w.Relationships = append(w.Relationships, vpclient.SnapshotRelationship{ID: "", ModelType: "Dependency", SourceID: "cls1", TargetID: "cls2"})
		w.Relationships = append(w.Relationships, vpclient.SnapshotRelationship{ID: "rel1", ModelType: "Usage", SourceID: "cls1", TargetID: "cls2"})
		w.Diagrams[0].Nodes = append(w.Diagrams[0].Nodes, vpclient.SnapshotDiagramNode{NodeID: "n1", ShapeType: "Class"})
		w.Diagrams[0].Edges = append(w.Diagrams[0].Edges, vpclient.SnapshotDiagramEdge{EdgeID: "e1", ModelType: "Association"})
		vs := ValidateWire(w)
		if !hasViolationCode(vs, "DUPLICATE_ID") || !hasViolationCode(vs, "EMPTY_ID") {
			t.Fatalf("expected DUPLICATE_ID and EMPTY_ID, got %v", vs)
		}
	})

	t.Run("all dangling references", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Elements[1].ParentID = "missing-parent"
		w.Elements[1].ClassifierID = "missing-classifier"
		w.Elements[1].SubDiagramIDs = []string{"missing-diag"}
		w.Elements[1].TaggedValues = []vpclient.TaggedValue{{Name: "ref", ValueElementID: "missing-tv"}}
		w.Elements[1].Attributes[0].TypeElementID = "missing-attr-type"
		w.Elements[1].Operations[0].ReturnTypeElementID = "missing-ret-type"
		w.Elements[1].Operations[0].Parameters[0].TypeElementID = "missing-param-type"
		w.Elements[1].CombinedFragment = &vpclient.CombinedFragmentDetails{CoveredLifelineIDs: []string{"missing-ll"}}
		w.Elements[1].Bpmn = &vpclient.BpmnDetails{PoolID: "missing-pool", ParentLaneID: "missing-lane", CalledElementID: "missing-called", AttachedToID: "missing-attach", MessageID: "missing-msg"}
		w.Elements[1].Activity = &vpclient.ActivityDetails{PartitionID: "missing-part", RepresentsID: "missing-rep", ContainedElementIDs: []string{"missing-cont"}}
		w.Elements[1].Component = &vpclient.ComponentDetails{TypeID: "missing-ctype", OwnerID: "missing-cowner"}
		w.Elements[1].Requirement = &vpclient.RequirementDetails{ParentRequirementID: "missing-req"}
		w.Elements[1].TestCase = &vpclient.TestCaseDetails{ModelID: "missing-tc"}
		w.Relationships[0].Message = &vpclient.MessageDetails{OperationID: "missing-op"}
		w.Diagrams[0].Nodes[0].ParentNodeID = "missing-node"
		w.Diagrams[0].Edges[0].RelationshipID = "missing-rel"
		w.Diagrams[0].Edges[0].SourceNodeID = "missing-src-node"
		w.Diagrams[0].Edges[0].TargetNodeID = "missing-tgt-node"
		vs := ValidateWire(w)
		wantMissing := []string{
			"missing-parent", "missing-classifier", "missing-diag", "missing-tv",
			"missing-attr-type", "missing-ret-type", "missing-param-type", "missing-ll",
			"missing-pool", "missing-lane", "missing-called", "missing-attach",
			"missing-part", "missing-rep", "missing-cont", "missing-ctype", "missing-cowner",
			"missing-req", "missing-tc", "missing-op", "missing-node", "missing-rel",
			"missing-src-node", "missing-tgt-node",
		}
		joined := make([]string, len(vs))
		for i, v := range vs {
			joined[i] = v.String()
		}
		all := strings.Join(joined, "\n")
		for _, id := range wantMissing {
			if !strings.Contains(all, id) {
				t.Errorf("expected violation mentioning %q, got:\n%s", id, all)
			}
		}
	})

	t.Run("sequence index invariants", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Diagrams[0].Edges[0].SequenceIndex = intPtr(0)
		vs := ValidateWire(w)
		if !hasViolationCode(vs, "UNEXPECTED_SEQUENCE_INDEX") {
			t.Fatalf("expected UNEXPECTED_SEQUENCE_INDEX, got %v", vs)
		}

		w2 := minimalValidProjectWire()
		w2.Diagrams[0].DiagramType = "InteractionDiagram"
		w2.Diagrams[0].Edges[0].SequenceIndex = intPtr(2)
		vs2 := ValidateWire(w2)
		if !hasViolationCode(vs2, "INVALID_SEQUENCE_INDEX") {
			t.Fatalf("expected INVALID_SEQUENCE_INDEX, got %v", vs2)
		}
	})

	t.Run("edge referencing another edge is valid", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Diagrams[0].Edges = append(w.Diagrams[0].Edges, vpclient.SnapshotDiagramEdge{
			EdgeID: "e2", ModelType: "Anchor", SourceNodeID: "n1", TargetNodeID: "e1",
		})
		if vs := ValidateWire(w); len(vs) != 0 {
			t.Fatalf("expected 0 violations when edge targets another edge, got %v", vs)
		}
	})

	t.Run("forbidden geometry keys in artifacts", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Artifacts = map[string]any{
			"decisionTables": []any{
				map[string]any{"key": "dt1", "width": 120},
			},
		}
		vs := ValidateWire(w)
		if !hasViolationCode(vs, "FORBIDDEN_GEOMETRY") {
			t.Fatalf("expected FORBIDDEN_GEOMETRY, got %v", vs)
		}
	})

	t.Run("Message.OperationID referencing element operation succeeds", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Relationships[0].Message = &vpclient.MessageDetails{OperationID: "op1", OperationName: "submit"}
		if vs := ValidateWire(w); len(vs) != 0 {
			t.Fatalf("expected 0 violations, got %v", vs)
		}
	})

	t.Run("referencedDiagrams validation invariants", func(t *testing.T) {
		w := minimalValidProjectWire()
		w.Scope = vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d1"}
		w.Elements[1].SubDiagramIDs = []string{"d1", "d-ref-1"}
		w.ReferencedDiagrams = []vpclient.WireReferencedDiagram{
			{ID: "d-ref-1", DiagramType: "BusinessProcessDiagram", Name: "Sub Flow"},
		}
		if vs := ValidateWire(w); len(vs) != 0 {
			t.Fatalf("expected 0 violations for valid diagram-scoped referencedDiagrams, got %v", vs)
		}

		// Empty ID, empty/whitespace DiagramType, duplicate ID, overlap with Diagrams
		wBad := minimalValidProjectWire()
		wBad.Scope = vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d1"}
		wBad.ReferencedDiagrams = []vpclient.WireReferencedDiagram{
			{ID: "", DiagramType: "ClassDiagram", Name: "EmptyID"},
			{ID: "d-ref-1", DiagramType: "", Name: "EmptyType"},
			{ID: "d-ref-ws", DiagramType: "   \t ", Name: "WhitespaceType"},
			{ID: "d-ref-1", DiagramType: "ClassDiagram", Name: "Dup"},
			{ID: "d1", DiagramType: "ClassDiagram", Name: "OverlapRoot"},
		}
		vs := ValidateWire(wBad)
		if !hasViolationCode(vs, "EMPTY_ID") || !hasViolationCode(vs, "EMPTY_DIAGRAM_TYPE") || !hasViolationCode(vs, "DUPLICATE_ID") {
			t.Fatalf("expected EMPTY_ID, EMPTY_DIAGRAM_TYPE, DUPLICATE_ID, got %v", vs)
		}
		wsTypeFound := false
		for _, v := range vs {
			if v.Code == "EMPTY_DIAGRAM_TYPE" && v.Path == "$.referencedDiagrams[2].diagramType" {
				wsTypeFound = true
			}
		}
		if !wsTypeFound {
			t.Fatalf("expected EMPTY_DIAGRAM_TYPE for whitespace-only diagramType at $.referencedDiagrams[2].diagramType, got %v", vs)
		}

		// Diagram scope rejects subDiagramId missing from both Diagrams and ReferencedDiagrams
		wDangling := minimalValidProjectWire()
		wDangling.Scope = vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d1"}
		wDangling.Elements[1].SubDiagramIDs = []string{"d-missing"}
		vsDangling := ValidateWire(wDangling)
		if !hasViolationCode(vsDangling, "DANGLING_REF") {
			t.Fatalf("expected DANGLING_REF for missing subDiagramId in diagram scope, got %v", vsDangling)
		}

		// Project scope rejects non-empty referencedDiagrams with INVALID_SCOPE and still requires subDiagramIds in Diagrams
		wProj := minimalValidProjectWire()
		wProj.Elements[1].SubDiagramIDs = []string{"d-ref-only"}
		wProj.ReferencedDiagrams = []vpclient.WireReferencedDiagram{
			{ID: "d-ref-only", DiagramType: "ClassDiagram", Name: "RefOnly"},
		}
		vsProj := ValidateWire(wProj)
		if !hasViolationCode(vsProj, "INVALID_SCOPE") || !hasViolationCode(vsProj, "DANGLING_REF") {
			t.Fatalf("expected INVALID_SCOPE and DANGLING_REF in project scope with referencedDiagrams, got %v", vsProj)
		}

		// Project scope with referencedDiagrams yields INVALID_SCOPE even when unreferenced by subDiagramIds
		wProjUnused := minimalValidProjectWire()
		wProjUnused.ReferencedDiagrams = []vpclient.WireReferencedDiagram{
			{ID: "d-ref-unused", DiagramType: "ClassDiagram", Name: "RefUnused"},
		}
		vsProjUnused := ValidateWire(wProjUnused)
		if !hasViolationCode(vsProjUnused, "INVALID_SCOPE") {
			t.Fatalf("expected INVALID_SCOPE for project-scoped referencedDiagrams, got %v", vsProjUnused)
		}
	})
}

func TestCheckDiagramProjectionConsistency(t *testing.T) {
	proj := minimalValidProjectWire()
	diag := &vpclient.SnapshotWire{
		WireVersion:   1,
		Scope:         vpclient.SnapshotScope{Kind: "diagram", RootDiagramID: "d1"},
		Metadata:      proj.Metadata,
		Elements:      append([]vpclient.SnapshotElement(nil), proj.Elements...),
		Relationships: append([]vpclient.SnapshotRelationship(nil), proj.Relationships...),
		Diagrams:      []vpclient.SnapshotDiagram{proj.Diagrams[0]},
		Artifacts:     map[string]any{},
	}

	if vs := CheckDiagramProjectionConsistency(proj, diag); len(vs) != 0 {
		t.Fatalf("expected 0 projection violations, got %v", vs)
	}

	t.Run("catches missing Transit in diagram projection", func(t *testing.T) {
		bad := *diag
		bad.Relationships = []vpclient.SnapshotRelationship{proj.Relationships[0]} // drop Transit
		vs := CheckDiagramProjectionConsistency(proj, &bad)
		if !hasProjViolationCode(vs, "MISSING_TRANSIT") {
			t.Fatalf("expected MISSING_TRANSIT, got %v", vs)
		}
	})

	t.Run("catches extra Transit in diagram projection", func(t *testing.T) {
		bad := *diag
		bad.Relationships = append(append([]vpclient.SnapshotRelationship(nil), proj.Relationships...), vpclient.SnapshotRelationship{
			ModelType: "Transit", SourceID: "cls2", TargetID: "cls1",
		})
		vs := CheckDiagramProjectionConsistency(proj, &bad)
		if !hasProjViolationCode(vs, "EXTRA_TRANSIT") {
			t.Fatalf("expected EXTRA_TRANSIT, got %v", vs)
		}
	})

	t.Run("catches element mismatch", func(t *testing.T) {
		bad := *diag
		elems := append([]vpclient.SnapshotElement(nil), proj.Elements...)
		elems[1].Name = "TamperedOrder"
		bad.Elements = elems
		vs := CheckDiagramProjectionConsistency(proj, &bad)
		if !hasProjViolationCode(vs, "ELEMENT_MISMATCH") {
			t.Fatalf("expected ELEMENT_MISMATCH, got %v", vs)
		}
	})

	t.Run("catches unreferenced non-Transit relationship", func(t *testing.T) {
		proj2 := minimalValidProjectWire()
		proj2.Relationships = append(proj2.Relationships, vpclient.SnapshotRelationship{
			ID: "rel2", ModelType: "Dependency", SourceID: "cls1", TargetID: "cls2", Stereotypes: []string{},
		})
		bad := *diag
		bad.Relationships = append(append([]vpclient.SnapshotRelationship(nil), diag.Relationships...), proj2.Relationships[2])
		vs := CheckDiagramProjectionConsistency(proj2, &bad)
		if !hasProjViolationCode(vs, "UNREFERENCED_RELATIONSHIP") {
			t.Fatalf("expected UNREFERENCED_RELATIONSHIP, got %v", vs)
		}
	})
}

func hasViolationCode(vs []WireViolation, code string) bool {
	for _, v := range vs {
		if v.Code == code {
			return true
		}
	}
	return false
}

func hasProjViolationCode(vs []ProjectionViolation, code string) bool {
	for _, v := range vs {
		if v.Code == code {
			return true
		}
	}
	return false
}
