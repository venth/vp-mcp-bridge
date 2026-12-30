package e2e_test

import (
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestFindOrphanedGeneralizationCyclePaths(t *testing.T) {
	snap := &vpclient.SnapshotWire{
		WireVersion: 1,
		Elements: []vpclient.SnapshotElement{
			{ID: "live1", ModelType: "Class", Name: "Live"},
		},
		Relationships: []vpclient.SnapshotRelationship{
			// Mutual 2-cycle between two deleted elements (should be allowlisted).
			{ID: "g1", ModelType: "Generalization", SourceID: "deadA", TargetID: "deadB"},
			{ID: "g2", ModelType: "Generalization", SourceID: "deadB", TargetID: "deadA"},
			// Non-cyclic orphaned Generalization (must NOT be allowlisted).
			{ID: "g3", ModelType: "Generalization", SourceID: "deadC", TargetID: "deadD"},
			// Self-loop orphaned Generalization (must NOT be allowlisted as mutual 2-cycle).
			{ID: "g4", ModelType: "Generalization", SourceID: "deadE", TargetID: "deadE"},
		},
	}

	got := e2e.FindOrphanedGeneralizationCyclePaths(snap)
	want := map[string]bool{
		"$.relationships[0].sourceId": true,
		"$.relationships[0].targetId": true,
		"$.relationships[1].sourceId": true,
		"$.relationships[1].targetId": true,
	}
	if len(got) != len(want) {
		t.Fatalf("expected %d allowlisted paths, got %d: %v", len(want), len(got), got)
	}
	for k := range want {
		if !got[k] {
			t.Errorf("missing expected allowlisted path %q in %v", k, got)
		}
	}
}
