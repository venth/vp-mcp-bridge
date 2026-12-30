package e2e

import (
	"strconv"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// FindOrphanedGeneralizationCyclePaths returns wire JSON paths for orphaned
// Generalization endpoints that belong to a mutual 2-cycle (src->dst and dst->src).
func FindOrphanedGeneralizationCyclePaths(snap *vpclient.SnapshotWire) map[string]bool {
	elemByID := make(map[string]bool, len(snap.Elements))
	for _, el := range snap.Elements {
		elemByID[el.ID] = true
	}
	type edgePair struct{ src, dst string }
	orphanedEdges := make(map[edgePair]bool)
	for _, rel := range snap.Relationships {
		if rel.ModelType == "Generalization" && rel.SourceID != "" && rel.TargetID != "" && rel.SourceID != rel.TargetID {
			if !elemByID[rel.SourceID] && !elemByID[rel.TargetID] {
				orphanedEdges[edgePair{rel.SourceID, rel.TargetID}] = true
			}
		}
	}
	out := make(map[string]bool)
	for i, rel := range snap.Relationships {
		if rel.ModelType == "Generalization" && rel.SourceID != "" && rel.TargetID != "" && rel.SourceID != rel.TargetID {
			if orphanedEdges[edgePair{rel.SourceID, rel.TargetID}] && orphanedEdges[edgePair{rel.TargetID, rel.SourceID}] {
				prefix := "$.relationships[" + strconv.Itoa(i) + "]"
				out[prefix+".sourceId"] = true
				out[prefix+".targetId"] = true
			}
		}
	}
	return out
}
