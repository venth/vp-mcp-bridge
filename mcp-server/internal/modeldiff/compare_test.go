package modeldiff

import (
	"testing"
)

func TestCompareRejectsUnsupportedSchemaAndMode(t *testing.T) {
	valid := Snapshot{SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"}}
	bad := Snapshot{SchemaVersion: 99, Scope: Scope{Kind: "project"}}

	if _, err := Compare(bad, valid, CompareOptions{}); err == nil {
		t.Fatal("expected error for unsupported before schemaVersion")
	}
	if _, err := Compare(valid, bad, CompareOptions{}); err == nil {
		t.Fatal("expected error for unsupported after schemaVersion")
	}
	if _, err := Compare(valid, valid, CompareOptions{Mode: "fuzzy"}); err == nil {
		t.Fatal("expected error for unsupported mode")
	}
}

func TestComparePureVpIDSwapIsEqual(t *testing.T) {
	b := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Elements:      []Element{{Key: "Class:Order", VpID: "old_1", ModelType: "Class", Name: "Order"}},
	}
	a := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Elements:      []Element{{Key: "Class:Order", VpID: "new_2", ModelType: "Class", Name: "Order"}},
	}
	for _, mode := range []CompareMode{ModeProject, ModeGolden} {
		rep, err := Compare(b, a, CompareOptions{Mode: mode})
		if err != nil {
			t.Fatalf("mode %s Compare failed: %v", mode, err)
		}
		if !rep.Equal || rep.BeforeHash != rep.AfterHash {
			t.Fatalf("mode %s expected equal on pure vpId swap, got %+v", mode, rep)
		}
	}
}

func TestCompareModeProjectVsModeGoldenRenameAndMove(t *testing.T) {
	before := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Elements: []Element{
			{Key: "Package:a", VpID: "pkg_a", ModelType: "Package", Name: "a"},
			{Key: "Package:b", VpID: "pkg_b", ModelType: "Package", Name: "b"},
			{Key: "Package:a/Class:Order", VpID: "cls_1", ModelType: "Class", Name: "Order", ParentKey: "Package:a"},
		},
	}
	after := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Elements: []Element{
			{Key: "Package:a", VpID: "pkg_a", ModelType: "Package", Name: "a"},
			{Key: "Package:b", VpID: "pkg_b", ModelType: "Package", Name: "b"},
			{Key: "Package:b/Class:PurchaseOrder", VpID: "cls_1", ModelType: "Class", Name: "PurchaseOrder", ParentKey: "Package:b"},
		},
	}

	// ModeProject anchors on vpId -> RENAMED + MOVED.
	repA, err := Compare(before, after, CompareOptions{Mode: ModeProject})
	if err != nil {
		t.Fatalf("ModeProject failed: %v", err)
	}
	if repA.Summary.Renamed != 1 || repA.Summary.Moved != 1 || repA.Summary.Added != 0 || repA.Summary.Removed != 0 {
		t.Fatalf("ModeProject expected 1 renamed + 1 moved, got %+v (%+v)", repA.Summary, repA.Changes)
	}

	// ModeGolden strips vpIds -> REMOVED + ADDED.
	repB, err := Compare(before, after, CompareOptions{Mode: ModeGolden})
	if err != nil {
		t.Fatalf("ModeGolden failed: %v", err)
	}
	if repB.Summary.Removed != 1 || repB.Summary.Added != 1 || repB.Summary.Renamed != 0 || repB.Summary.Moved != 0 {
		t.Fatalf("ModeGolden expected 1 removed + 1 added, got %+v (%+v)", repB.Summary, repB.Changes)
	}
}

func TestComparePass2SemanticFallbackAndPass3BoundedHeuristic(t *testing.T) {
	t.Run("Pass 2 delete-and-recreate with new vpId is Equal", func(t *testing.T) {
		b := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{
				{Key: "Class:Order", VpID: "id_old", ModelType: "Class", Name: "Order"},
				{Key: "Class:Item", VpID: "id_item", ModelType: "Class", Name: "Item"},
			},
		}
		a := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{
				{Key: "Class:Order", VpID: "id_new", ModelType: "Class", Name: "Order"},
				{Key: "Class:Item", VpID: "id_item", ModelType: "Class", Name: "Item"},
			},
		}
		rep, err := Compare(b, a, CompareOptions{Mode: ModeProject})
		if err != nil || !rep.Equal {
			t.Fatalf("expected Equal, got rep=%+v err=%v", rep, err)
		}
	})

	t.Run("Pass 3 inferred rename on >=0.80 Jaccard with >=2 members", func(t *testing.T) {
		attrs := []Attribute{
			{Name: "a1", Type: "int"},
			{Name: "a2", Type: "int"},
			{Name: "a3", Type: "int"},
			{Name: "a4", Type: "int"},
			{Name: "a5", Type: "int"},
		}
		b := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Class:OldName", VpID: "v1", ModelType: "Class", Name: "OldName", Attributes: attrs}},
		}
		a := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Class:NewName", VpID: "v2", ModelType: "Class", Name: "NewName", Attributes: attrs[:4]}},
		}
		rep, err := Compare(b, a, CompareOptions{Mode: ModeProject})
		if err != nil {
			t.Fatalf("Compare failed: %v", err)
		}
		if rep.Summary.Renamed != 1 {
			t.Fatalf("expected 1 inferred RENAMED, got %+v", rep.Changes)
		}
		var sawInferredRename bool
		for _, c := range rep.Changes {
			if c.Kind == ChangeRenamed && c.Inferred && c.Before == "OldName" && c.After == "NewName" {
				sawInferredRename = true
			}
		}
		if !sawInferredRename {
			t.Fatalf("expected inferred RENAMED OldName->NewName, got %+v", rep.Changes)
		}
		// ModeGolden must NOT infer rename.
		repG, err := Compare(b, a, CompareOptions{Mode: ModeGolden})
		if err != nil {
			t.Fatalf("ModeGolden failed: %v", err)
		}
		if repG.Summary.Renamed != 0 || repG.Summary.Removed != 1 || repG.Summary.Added != 1 {
			t.Fatalf("ModeGolden must not infer rename, got %+v", repG.Changes)
		}
	})

	t.Run("Pass 3 never pairs bare leaf nodes or tied candidates", func(t *testing.T) {
		b := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Class:LeafA", VpID: "v1", ModelType: "Class", Name: "LeafA"}},
		}
		a := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Class:LeafB", VpID: "v2", ModelType: "Class", Name: "LeafB"}},
		}
		rep, err := Compare(b, a, CompareOptions{Mode: ModeProject})
		if err != nil {
			t.Fatalf("Compare failed: %v", err)
		}
		if rep.Summary.Renamed != 0 || rep.Summary.Removed != 1 || rep.Summary.Added != 1 {
			t.Fatalf("bare leaf nodes must never heuristically pair, got %+v", rep.Changes)
		}

		// Tie: two identical new candidates for one removed element.
		attrs := []Attribute{{Name: "x", Type: "int"}, {Name: "y", Type: "int"}}
		bTie := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Class:Orig", VpID: "v1", ModelType: "Class", Name: "Orig", Attributes: attrs}},
		}
		aTie := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{
				{Key: "Class:Cand1", VpID: "v2", ModelType: "Class", Name: "Cand1", Attributes: attrs},
				{Key: "Class:Cand2", VpID: "v3", ModelType: "Class", Name: "Cand2", Attributes: attrs},
			},
		}
		repTie, err := Compare(bTie, aTie, CompareOptions{Mode: ModeProject})
		if err != nil {
			t.Fatalf("Compare tie failed: %v", err)
		}
		if repTie.Summary.Renamed != 0 {
			t.Fatalf("tied heuristic candidates must not pair, got %+v", repTie.Changes)
		}
	})

	t.Run("Pass 3 matches Requirement by identical requirementId", func(t *testing.T) {
		b := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Requirement:Old[reqId=REQ-42]", VpID: "r1", ModelType: "Requirement", Name: "Old", Requirement: &RequirementDetails{RequirementID: "REQ-42", Text: "v1"}}},
		}
		a := Snapshot{
			SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
			Elements: []Element{{Key: "Requirement:New[reqId=REQ-42]", VpID: "r2", ModelType: "Requirement", Name: "New", Requirement: &RequirementDetails{RequirementID: "REQ-42", Text: "v2"}}},
		}
		rep, err := Compare(b, a, CompareOptions{Mode: ModeProject})
		if err != nil {
			t.Fatalf("Compare failed: %v", err)
		}
		if rep.Summary.Renamed != 1 {
			t.Fatalf("expected inferred rename via requirementId, got %+v", rep.Changes)
		}
		var sawReqRename, sawReqMod bool
		for _, c := range rep.Changes {
			if c.Kind == ChangeRenamed && c.Inferred && c.Before == "Old" && c.After == "New" {
				sawReqRename = true
			}
			if c.Kind == ChangeModified && c.FieldPath == "requirement" {
				sawReqMod = true
			}
		}
		if !sawReqRename || !sawReqMod {
			t.Fatalf("expected inferred rename + requirement modification, got %+v", rep.Changes)
		}
	})
}

func TestCompareAssociationEndsBpmnViewPropsAndIgnoreOptions(t *testing.T) {
	b := Snapshot{
		SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
		Elements: []Element{
			{
				Key: "Class:Order", ModelType: "Class", Name: "Order",
				Documentation: "old doc",
				TaggedValues:  []TaggedValue{{Name: "env", Value: "dev"}},
			},
			{Key: "Class:Item", ModelType: "Class", Name: "Item"},
		},
		Relationships: []Relationship{
			{
				Key: "Association|Class:Order|Class:Item", VpID: "rel1", ModelType: "Association",
				SourceKey: "Class:Order", TargetKey: "Class:Item",
				FromEnd: &AssociationEnd{AggregationKind: "none", Multiplicity: "1"},
				ToEnd:   &AssociationEnd{Name: "items", AggregationKind: "none", Multiplicity: "*", Navigable: boolPtr(false)},
			},
		},
		Diagrams: []Diagram{
			{
				Key: "BusinessProcessDiagram:P", DiagramType: "BusinessProcessDiagram", Name: "P",
				Nodes: []DiagramNode{
					{NodeKey: "Pool:A", ShapeType: "BPPool", BlackBox: false, Collapsed: false},
				},
			},
			{
				Key: "ClassDiagram:Other", DiagramType: "ClassDiagram", Name: "Other",
				Documentation: "unrelated doc change",
			},
		},
	}
	a := Snapshot{
		SchemaVersion: SchemaVersion, Scope: Scope{Kind: "project"},
		Elements: []Element{
			{
				Key: "Class:Order", ModelType: "Class", Name: "Order",
				Documentation: "new doc",
				TaggedValues:  []TaggedValue{{Name: "env", Value: "prod"}},
			},
			{Key: "Class:Item", ModelType: "Class", Name: "Item"},
		},
		Relationships: []Relationship{
			{
				Key: "Association|Class:Order|Class:Item", VpID: "rel1", ModelType: "Association",
				SourceKey: "Class:Order", TargetKey: "Class:Item",
				FromEnd: &AssociationEnd{AggregationKind: "composite", Multiplicity: "1"},
				ToEnd:   &AssociationEnd{Name: "items", AggregationKind: "none", Multiplicity: "1..*", Navigable: boolPtr(true)},
			},
		},
		Diagrams: []Diagram{
			{
				Key: "BusinessProcessDiagram:P", DiagramType: "BusinessProcessDiagram", Name: "P",
				Nodes: []DiagramNode{
					{NodeKey: "Pool:A", ShapeType: "BPPool", BlackBox: true, Collapsed: true},
				},
			},
			{
				Key: "ClassDiagram:Other", DiagramType: "ClassDiagram", Name: "Other",
				Documentation: "changed doc",
			},
		},
	}

	rep, err := Compare(b, a, CompareOptions{Mode: ModeProject, IgnoreDocumentation: true, IgnoreTaggedValues: true})
	if err != nil {
		t.Fatalf("Compare failed: %v", err)
	}
	var sawAgg, sawMult, sawNav, sawBB, sawCol bool
	for _, c := range rep.Changes {
		if c.FieldPath == "documentation" || c.FieldPath == "taggedValues" {
			t.Fatalf("expected docs and taggedValues to be ignored, got %+v", c)
		}
		switch c.FieldPath {
		case "fromEnd.aggregationKind":
			sawAgg = c.Before == "none" && c.After == "composite"
		case "toEnd.multiplicity":
			sawMult = c.Before == "*" && c.After == "1..*"
		case "toEnd.navigable":
			sawNav = c.Before == "false" && c.After == "true"
		case "nodes.blackBox":
			sawBB = c.Before == "false" && c.After == "true"
		case "nodes.collapsed":
			sawCol = c.Before == "false" && c.After == "true"
		}
	}
	if !sawAgg || !sawMult || !sawNav || !sawBB || !sawCol {
		t.Fatalf("missing expected diffs (agg=%v mult=%v nav=%v bb=%v col=%v): %+v",
			sawAgg, sawMult, sawNav, sawBB, sawCol, rep.Changes)
	}

	// DiagramFilter restricts to "Other" only; with IgnoreDocumentation=true, must be Equal.
	filtered, err := Compare(b, a, CompareOptions{Mode: ModeGolden, DiagramFilter: "Other", IgnoreDocumentation: true})
	if err != nil {
		t.Fatalf("filtered Compare failed: %v", err)
	}
	if !filtered.Equal {
		t.Fatalf("expected filtered Equal=true, got %+v", filtered)
	}
}
