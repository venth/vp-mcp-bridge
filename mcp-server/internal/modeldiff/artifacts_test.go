package modeldiff

import (
	"encoding/json"
	"testing"
)

func TestDiffDecisionTablesAndExtraArtifacts(t *testing.T) {
	before := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Artifacts: &Artifacts{
			DecisionTables: []DecisionTable{
				{
					Key:        "decisionTables:Approval",
					VpID:       "dtb1",
					DiagramKey: "DTBDecisionTableEditorDiagram:Approval",
					Name:       "Approval",
					Conditions: []DecisionTableEntry{{Index: 0, Name: "Score"}},
					Actions:    []DecisionTableEntry{{Index: 0, Name: "Decision"}},
					Rules: []DecisionTableRule{
						{
							Index:           0,
							Name:            "R1",
							ConditionValues: map[string]DecisionTableCell{"0": {Value: ">= 700"}},
							ActionValues:    map[string]DecisionTableCell{"0": {Value: "Approve"}},
						},
					},
				},
			},
			Extra: map[string]json.RawMessage{
				"vendorExt": json.RawMessage(`{"version": 1}`),
			},
		},
	}

	after := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "project"},
		Artifacts: &Artifacts{
			DecisionTables: []DecisionTable{
				{
					Key:        "decisionTables:Approval",
					VpID:       "dtb1",
					DiagramKey: "DTBDecisionTableEditorDiagram:Approval",
					Name:       "Approval",
					Conditions: []DecisionTableEntry{{Index: 0, Name: "Credit Score"}},
					Actions:    []DecisionTableEntry{{Index: 0, Name: "Decision"}, {Index: 1, Name: "Reason"}},
					Rules: []DecisionTableRule{
						{
							Index:           0,
							Name:            "R1",
							ConditionValues: map[string]DecisionTableCell{"0": {Value: ">= 720"}},
							ActionValues: map[string]DecisionTableCell{
								"0": {Value: "Approve"},
								"1": {Value: "Strong score"},
							},
						},
					},
				},
			},
			Extra: map[string]json.RawMessage{
				"vendorExt": json.RawMessage(`{"version": 2}`),
			},
		},
	}

	report, err := Compare(before, after, CompareOptions{Mode: ModeGolden})
	if err != nil {
		t.Fatalf("Compare failed: %v", err)
	}
	if report.Equal {
		t.Fatal("expected differences in decisionTables and extra artifacts")
	}

	var sawCondMod, sawActionAdd, sawCellMod, sawExtraMod bool
	for _, c := range report.Changes {
		switch {
		case c.Section == "artifacts.decisionTables" && c.FieldPath == "conditions[0].name" && c.Kind == ChangeModified:
			sawCondMod = true
		case c.Section == "artifacts.decisionTables" && c.FieldPath == "actions[1]" && c.Kind == ChangeAdded:
			sawActionAdd = true
		case c.Section == "artifacts.decisionTables" && c.FieldPath == "rules[0].conditionValues[0].value" && c.Kind == ChangeModified:
			sawCellMod = true
		case c.Section == "artifacts.extra" && c.EntityKey == "vendorExt" && c.Kind == ChangeModified:
			sawExtraMod = true
		}
	}
	if !sawCondMod || !sawActionAdd || !sawCellMod || !sawExtraMod {
		t.Fatalf("missing expected artifact diffs (cond=%v action=%v cell=%v extra=%v): %+v",
			sawCondMod, sawActionAdd, sawCellMod, sawExtraMod, report.Changes)
	}
}
