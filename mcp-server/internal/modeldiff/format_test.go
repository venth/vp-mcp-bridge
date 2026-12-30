package modeldiff

import (
	"encoding/json"
	"strings"
	"testing"
)

func TestFormattersDeterministicAndComplete(t *testing.T) {
	eq := DiffReport{
		Equal:      true,
		Mode:       ModeGolden,
		BeforeHash: "sha256:abc",
		AfterHash:  "sha256:abc",
		Changes:    []DiffChange{},
	}
	if got := FormatText(eq); !strings.Contains(got, "No differences") {
		t.Fatalf("unexpected equal text: %q", got)
	}
	if got := FormatMarkdown(eq); !strings.Contains(got, "No differences") {
		t.Fatalf("unexpected equal markdown: %q", got)
	}

	diff := DiffReport{
		Equal:      false,
		Mode:       ModeProject,
		BeforeHash: "sha256:111",
		AfterHash:  "sha256:222",
		Summary:    DiffSummary{Renamed: 1, Modified: 1, Total: 2},
		Changes: []DiffChange{
			{Section: "elements", EntityKey: "Class:New", Kind: ChangeRenamed, Inferred: true, FieldPath: "name", Before: "Old", After: "New"},
			{Section: "relationships", EntityKey: "Association|a|b", Kind: ChangeModified, FieldPath: "fromEnd.aggregationKind", Before: "none", After: "composite"},
		},
	}

	txt := FormatText(diff)
	if !strings.Contains(txt, "RENAMED (inferred)") || !strings.Contains(txt, "fromEnd.aggregationKind") {
		t.Fatalf("unexpected text output:\n%s", txt)
	}

	md := FormatMarkdown(diff)
	if !strings.Contains(md, "| Kind | Section | Entity | Field | Before | After |") || !strings.Contains(md, `Association\|a\|b`) {
		t.Fatalf("unexpected markdown output:\n%s", md)
	}

	js, err := FormatJSON(diff)
	if err != nil {
		t.Fatalf("FormatJSON failed: %v", err)
	}
	var parsed DiffReport
	if err := json.Unmarshal(js, &parsed); err != nil {
		t.Fatalf("FormatJSON produced invalid JSON: %v", err)
	}
	if parsed.Summary.Total != 2 || len(parsed.Changes) != 2 {
		t.Fatalf("unexpected round-tripped report: %+v", parsed)
	}
}
