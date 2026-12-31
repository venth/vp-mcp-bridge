package modeldiff

import (
	"bytes"
	"encoding/json"
	"fmt"
	"sort"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

var forbiddenGeometryKeys = map[string]bool{
	"bounds":   true,
	"x":        true,
	"y":        true,
	"width":    true,
	"height":   true,
	"points":   true,
	"fontSize": true,
	"color":    true,
}

// ValidateWire checks structural, ID uniqueness, referential integrity, sequenceIndex,
// and geometry-free invariants on a raw vpclient.SnapshotWire payload.
func ValidateWire(wire *vpclient.SnapshotWire) []WireViolation {
	if wire == nil {
		return []WireViolation{{Code: "NIL_WIRE", Path: "$", Message: "snapshot wire payload is nil"}}
	}

	var violations []WireViolation
	add := func(code, path, format string, args ...any) {
		violations = append(violations, WireViolation{
			Code:    code,
			Path:    path,
			Message: fmt.Sprintf(format, args...),
		})
	}

	if wire.WireVersion != 1 {
		add("INVALID_WIRE_VERSION", "$.wireVersion", "expected wireVersion 1, got %d", wire.WireVersion)
	}

	elemByID := make(map[string]int, len(wire.Elements))
	opByID := make(map[string]string)
	attrIDs := make(map[string]string)
	for i, el := range wire.Elements {
		elPath := fmt.Sprintf("$.elements[%d]", i)
		if el.ID == "" {
			add("EMPTY_ID", elPath+".id", "element id must not be empty")
		} else if prev, dup := elemByID[el.ID]; dup {
			add("DUPLICATE_ID", elPath+".id", "duplicate element id %q (first seen at $.elements[%d])", el.ID, prev)
		} else {
			elemByID[el.ID] = i
		}
		for j, attr := range el.Attributes {
			ap := fmt.Sprintf("%s.attributes[%d]", elPath, j)
			if attr.ID == "" {
				add("EMPTY_ID", ap+".id", "attribute id must not be empty")
			} else if prev, dup := attrIDs[attr.ID]; dup {
				add("DUPLICATE_ID", ap+".id", "duplicate attribute id %q (first seen at %s)", attr.ID, prev)
			} else {
				attrIDs[attr.ID] = ap
			}
		}
		for j, op := range el.Operations {
			opPath := fmt.Sprintf("%s.operations[%d]", elPath, j)
			if op.ID == "" {
				add("EMPTY_ID", opPath+".id", "operation id must not be empty")
			} else if prev, dup := opByID[op.ID]; dup {
				add("DUPLICATE_ID", opPath+".id", "duplicate operation id %q (first seen at %s)", op.ID, prev)
			} else {
				opByID[op.ID] = opPath
			}
		}
	}

	diagByID := make(map[string]int, len(wire.Diagrams))
	for i, d := range wire.Diagrams {
		dp := fmt.Sprintf("$.diagrams[%d]", i)
		if d.ID == "" {
			add("EMPTY_ID", dp+".id", "diagram id must not be empty")
		} else if prev, dup := diagByID[d.ID]; dup {
			add("DUPLICATE_ID", dp+".id", "duplicate diagram id %q (first seen at $.diagrams[%d])", d.ID, prev)
		} else {
			diagByID[d.ID] = i
		}
	}

	refDiagByID := make(map[string]int, len(wire.ReferencedDiagrams))
	for i, rd := range wire.ReferencedDiagrams {
		rp := fmt.Sprintf("$.referencedDiagrams[%d]", i)
		if rd.ID == "" {
			add("EMPTY_ID", rp+".id", "referenced diagram id must not be empty")
		} else if prev, dup := refDiagByID[rd.ID]; dup {
			add("DUPLICATE_ID", rp+".id", "duplicate referenced diagram id %q (first seen at $.referencedDiagrams[%d])", rd.ID, prev)
		} else if prev, overlap := diagByID[rd.ID]; overlap {
			add("DUPLICATE_ID", rp+".id", "referenced diagram id %q overlaps with $.diagrams[%d]", rd.ID, prev)
		} else {
			refDiagByID[rd.ID] = i
		}
		if normalizeScalar(rd.DiagramType) == "" {
			add("EMPTY_DIAGRAM_TYPE", rp+".diagramType", "referenced diagram diagramType must not be empty")
		}
	}

	switch wire.Scope.Kind {
	case "project":
		if wire.Scope.RootDiagramID != "" {
			add("INVALID_SCOPE", "$.scope.rootDiagramId", "project scope must have empty rootDiagramId, got %q", wire.Scope.RootDiagramID)
		}
		if len(wire.ReferencedDiagrams) > 0 {
			add("INVALID_SCOPE", "$.referencedDiagrams", "project scope must not include referencedDiagrams, got %d", len(wire.ReferencedDiagrams))
		}
	case "diagram":
		if wire.Scope.RootDiagramID == "" {
			add("INVALID_SCOPE", "$.scope.rootDiagramId", "diagram scope requires non-empty rootDiagramId")
		} else if _, ok := diagByID[wire.Scope.RootDiagramID]; !ok {
			add("DANGLING_REF", "$.scope.rootDiagramId", "rootDiagramId %q does not exist in diagrams[]", wire.Scope.RootDiagramID)
		}
	default:
		add("INVALID_SCOPE", "$.scope.kind", "expected scope.kind 'project' or 'diagram', got %q", wire.Scope.Kind)
	}

	relByID := make(map[string]int, len(wire.Relationships))
	type transitPair struct{ src, dst string }
	transitSeen := make(map[transitPair]int)
	for i, rel := range wire.Relationships {
		rp := fmt.Sprintf("$.relationships[%d]", i)
		if rel.ModelType == "Transit" {
			pair := transitPair{rel.SourceID, rel.TargetID}
			if prev, dup := transitSeen[pair]; dup {
				add("DUPLICATE_TRANSIT", rp, "duplicate Transit pair (%q -> %q) (first seen at $.relationships[%d])", rel.SourceID, rel.TargetID, prev)
			} else {
				transitSeen[pair] = i
			}
			if rel.ID != "" {
				if prev, dup := relByID[rel.ID]; dup {
					add("DUPLICATE_ID", rp+".id", "duplicate relationship id %q (first seen at $.relationships[%d])", rel.ID, prev)
				} else {
					relByID[rel.ID] = i
				}
			}
			continue
		}
		if rel.ID == "" {
			add("EMPTY_ID", rp+".id", "non-Transit relationship (%s) id must not be empty", rel.ModelType)
		} else if prev, dup := relByID[rel.ID]; dup {
			add("DUPLICATE_ID", rp+".id", "duplicate relationship id %q (first seen at $.relationships[%d])", rel.ID, prev)
		} else {
			relByID[rel.ID] = i
		}
	}

	checkElemRef := func(path, id string) {
		if id == "" {
			return
		}
		if _, ok := elemByID[id]; !ok {
			add("DANGLING_REF", path, "referenced element id %q not found in elements[]", id)
		}
	}

	for i, el := range wire.Elements {
		elPath := fmt.Sprintf("$.elements[%d]", i)
		checkElemRef(elPath+".parentId", el.ParentID)
		checkElemRef(elPath+".classifierId", el.ClassifierID)
		if wire.Scope.Kind == "project" {
			for j, subID := range el.SubDiagramIDs {
				if subID == "" {
					add("EMPTY_ID", fmt.Sprintf("%s.subDiagramIds[%d]", elPath, j), "subDiagramId must not be empty")
				} else if _, ok := diagByID[subID]; !ok {
					add("DANGLING_REF", fmt.Sprintf("%s.subDiagramIds[%d]", elPath, j), "referenced diagram id %q not found in diagrams[]", subID)
				}
			}
		} else if wire.Scope.Kind == "diagram" {
			for j, subID := range el.SubDiagramIDs {
				if subID == "" {
					add("EMPTY_ID", fmt.Sprintf("%s.subDiagramIds[%d]", elPath, j), "subDiagramId must not be empty")
				} else if _, okDiag := diagByID[subID]; !okDiag {
					if _, okRef := refDiagByID[subID]; !okRef {
						add("DANGLING_REF", fmt.Sprintf("%s.subDiagramIds[%d]", elPath, j), "referenced diagram id %q not found in diagrams[] or referencedDiagrams[]", subID)
					}
				}
			}
		}
		for j, tv := range el.TaggedValues {
			checkElemRef(fmt.Sprintf("%s.taggedValues[%d].valueElementId", elPath, j), tv.ValueElementID)
		}
		for j, attr := range el.Attributes {
			ap := fmt.Sprintf("%s.attributes[%d]", elPath, j)
			checkElemRef(ap+".typeElementId", attr.TypeElementID)
			for k, tv := range attr.TaggedValues {
				checkElemRef(fmt.Sprintf("%s.taggedValues[%d].valueElementId", ap, k), tv.ValueElementID)
			}
		}
		for j, op := range el.Operations {
			opPath := fmt.Sprintf("%s.operations[%d]", elPath, j)
			checkElemRef(opPath+".returnTypeElementId", op.ReturnTypeElementID)
			for k, p := range op.Parameters {
				checkElemRef(fmt.Sprintf("%s.parameters[%d].typeElementId", opPath, k), p.TypeElementID)
			}
			for k, tv := range op.TaggedValues {
				checkElemRef(fmt.Sprintf("%s.taggedValues[%d].valueElementId", opPath, k), tv.ValueElementID)
			}
		}
		if el.CombinedFragment != nil {
			for j, cid := range el.CombinedFragment.CoveredLifelineIDs {
				checkElemRef(fmt.Sprintf("%s.combinedFragment.coveredLifelineIds[%d]", elPath, j), cid)
			}
		}
		if el.Bpmn != nil {
			checkElemRef(elPath+".bpmn.poolId", el.Bpmn.PoolID)
			checkElemRef(elPath+".bpmn.parentLaneId", el.Bpmn.ParentLaneID)
			checkElemRef(elPath+".bpmn.calledElementId", el.Bpmn.CalledElementID)
			checkElemRef(elPath+".bpmn.attachedToId", el.Bpmn.AttachedToID)
			// bpmn.messageId references BPMessage, excluded by SnapshotNoiseFilter; bpmn.messageName carries the semantic name.
		}
		if el.Activity != nil {
			checkElemRef(elPath+".activity.partitionId", el.Activity.PartitionID)
			checkElemRef(elPath+".activity.representsId", el.Activity.RepresentsID)
			for j, cid := range el.Activity.ContainedElementIDs {
				checkElemRef(fmt.Sprintf("%s.activity.containedElementIds[%d]", elPath, j), cid)
			}
		}
		if el.Component != nil {
			checkElemRef(elPath+".component.typeId", el.Component.TypeID)
			checkElemRef(elPath+".component.ownerId", el.Component.OwnerID)
		}
		if el.Requirement != nil {
			checkElemRef(elPath+".requirement.parentRequirementId", el.Requirement.ParentRequirementID)
		}
		if el.TestCase != nil {
			checkElemRef(elPath+".testCase.modelId", el.TestCase.ModelID)
		}
	}

	for i, rel := range wire.Relationships {
		rp := fmt.Sprintf("$.relationships[%d]", i)
		checkElemRef(rp+".sourceId", rel.SourceID)
		checkElemRef(rp+".targetId", rel.TargetID)
		for j, tv := range rel.TaggedValues {
			checkElemRef(fmt.Sprintf("%s.taggedValues[%d].valueElementId", rp, j), tv.ValueElementID)
		}
		if rel.Message != nil && rel.Message.OperationID != "" {
			if _, ok := opByID[rel.Message.OperationID]; !ok {
				if _, okElem := elemByID[rel.Message.OperationID]; !okElem {
					add("DANGLING_REF", rp+".message.operationId", "referenced operation id %q not found in operations[] or elements[]", rel.Message.OperationID)
				}
			}
		}
		if rel.Bpmn != nil {
			checkElemRef(rp+".bpmn.poolId", rel.Bpmn.PoolID)
			checkElemRef(rp+".bpmn.parentLaneId", rel.Bpmn.ParentLaneID)
			checkElemRef(rp+".bpmn.calledElementId", rel.Bpmn.CalledElementID)
			checkElemRef(rp+".bpmn.attachedToId", rel.Bpmn.AttachedToID)
			// bpmn.messageId references BPMessage, excluded by SnapshotNoiseFilter; bpmn.messageName carries the semantic name.
		}
		if rel.Activity != nil {
			checkElemRef(rp+".activity.partitionId", rel.Activity.PartitionID)
			checkElemRef(rp+".activity.representsId", rel.Activity.RepresentsID)
			for j, cid := range rel.Activity.ContainedElementIDs {
				checkElemRef(fmt.Sprintf("%s.activity.containedElementIds[%d]", rp, j), cid)
			}
		}
	}

	for i, diag := range wire.Diagrams {
		dp := fmt.Sprintf("$.diagrams[%d]", i)
		nodeByID := make(map[string]int, len(diag.Nodes))
		for j, n := range diag.Nodes {
			np := fmt.Sprintf("%s.nodes[%d]", dp, j)
			if n.NodeID == "" {
				add("EMPTY_ID", np+".nodeId", "diagram nodeId must not be empty")
			} else if prev, dup := nodeByID[n.NodeID]; dup {
				add("DUPLICATE_ID", np+".nodeId", "duplicate nodeId %q (first seen at %s.nodes[%d])", n.NodeID, dp, prev)
			} else {
				nodeByID[n.NodeID] = j
			}
		}
		edgeByID := make(map[string]int, len(diag.Edges))
		for j, e := range diag.Edges {
			ep := fmt.Sprintf("%s.edges[%d]", dp, j)
			if e.EdgeID == "" {
				add("EMPTY_ID", ep+".edgeId", "diagram edgeId must not be empty")
			} else if prev, dup := edgeByID[e.EdgeID]; dup {
				add("DUPLICATE_ID", ep+".edgeId", "duplicate edgeId %q (first seen at %s.edges[%d])", e.EdgeID, dp, prev)
			} else {
				edgeByID[e.EdgeID] = j
			}
		}
		for j, n := range diag.Nodes {
			np := fmt.Sprintf("%s.nodes[%d]", dp, j)
			checkElemRef(np+".elementId", n.ElementID)
			if n.ParentNodeID != "" {
				if n.ParentNodeID == n.NodeID {
					add("SELF_PARENT", np+".parentNodeId", "node %q references itself as parentNodeId", n.NodeID)
				} else if _, ok := nodeByID[n.ParentNodeID]; !ok {
					add("DANGLING_REF", np+".parentNodeId", "parentNodeId %q not found in diagram nodes[]", n.ParentNodeID)
				}
			}
		}
		isInteraction := diag.DiagramType == "InteractionDiagram"
		nextSeq := 0
		for j, e := range diag.Edges {
			ep := fmt.Sprintf("%s.edges[%d]", dp, j)
			if e.RelationshipID != "" {
				if _, ok := relByID[e.RelationshipID]; !ok {
					add("DANGLING_REF", ep+".relationshipId", "relationshipId %q not found in relationships[]", e.RelationshipID)
				}
			}
			if e.SourceNodeID != "" {
				_, okNode := nodeByID[e.SourceNodeID]
				_, okEdge := edgeByID[e.SourceNodeID]
				if !okNode && !okEdge {
					add("DANGLING_REF", ep+".sourceNodeId", "sourceNodeId %q not found in diagram nodes[] or edges[]", e.SourceNodeID)
				}
			}
			if e.TargetNodeID != "" {
				_, okNode := nodeByID[e.TargetNodeID]
				_, okEdge := edgeByID[e.TargetNodeID]
				if !okNode && !okEdge {
					add("DANGLING_REF", ep+".targetNodeId", "targetNodeId %q not found in diagram nodes[] or edges[]", e.TargetNodeID)
				}
			}
			if isInteraction {
				if e.SequenceIndex != nil {
					if *e.SequenceIndex != nextSeq {
						add("INVALID_SEQUENCE_INDEX", ep+".sequenceIndex", "expected sequenceIndex %d, got %d", nextSeq, *e.SequenceIndex)
					}
					nextSeq++
				}
			} else if e.SequenceIndex != nil {
				add("UNEXPECTED_SEQUENCE_INDEX", ep+".sequenceIndex", "non-InteractionDiagram (%s) must have nil sequenceIndex, got %d", diag.DiagramType, *e.SequenceIndex)
			}
		}
	}

	if len(wire.Artifacts) > 0 {
		checkNoForbiddenGeometryKeys(wire.Artifacts, "$.artifacts", add)
	}

	sort.Slice(violations, func(i, j int) bool {
		if violations[i].Path != violations[j].Path {
			return violations[i].Path < violations[j].Path
		}
		if violations[i].Code != violations[j].Code {
			return violations[i].Code < violations[j].Code
		}
		return violations[i].Message < violations[j].Message
	})
	return violations
}

func checkNoForbiddenGeometryKeys(v any, path string, add func(code, path, format string, args ...any)) {
	switch node := v.(type) {
	case map[string]any:
		keys := make([]string, 0, len(node))
		for k := range node {
			keys = append(keys, k)
		}
		sort.Strings(keys)
		for _, k := range keys {
			cp := path + "." + k
			if forbiddenGeometryKeys[k] {
				add("FORBIDDEN_GEOMETRY", cp, "forbidden geometry/styling key %q in artifacts", k)
			}
			checkNoForbiddenGeometryKeys(node[k], cp, add)
		}
	case []any:
		for i, item := range node {
			checkNoForbiddenGeometryKeys(item, fmt.Sprintf("%s[%d]", path, i), add)
		}
	}
}

// CheckDiagramProjectionConsistency verifies that diagramWire matches the projection of
// projectWire onto the diagram's closed element subset (including symmetric Transit closure).
func CheckDiagramProjectionConsistency(projectWire, diagramWire *vpclient.SnapshotWire) []ProjectionViolation {
	var violations []ProjectionViolation
	add := func(code, path, format string, args ...any) {
		violations = append(violations, ProjectionViolation{
			Code:    code,
			Path:    path,
			Message: fmt.Sprintf(format, args...),
		})
	}

	if projectWire == nil {
		return []ProjectionViolation{{Code: "NIL_PROJECT", Path: "$", Message: "project wire snapshot is nil"}}
	}
	if diagramWire == nil {
		return []ProjectionViolation{{Code: "NIL_DIAGRAM", Path: "$", Message: "diagram wire snapshot is nil"}}
	}
	if projectWire.Scope.Kind != "project" {
		add("INVALID_PROJECT_SCOPE", "$.project.scope.kind", "expected 'project', got %q", projectWire.Scope.Kind)
	}
	if diagramWire.Scope.Kind != "diagram" {
		add("INVALID_DIAGRAM_SCOPE", "$.diagram.scope.kind", "expected 'diagram', got %q", diagramWire.Scope.Kind)
	}
	if len(diagramWire.Diagrams) != 1 {
		add("INVALID_DIAGRAM_COUNT", "$.diagram.diagrams", "expected exactly 1 diagram, got %d", len(diagramWire.Diagrams))
		return violations
	}
	rootDiag := diagramWire.Diagrams[0]
	if rootDiag.ID != diagramWire.Scope.RootDiagramID {
		add("ROOT_DIAGRAM_MISMATCH", "$.diagram.diagrams[0].id", "diagram id %q does not match scope.rootDiagramId %q", rootDiag.ID, diagramWire.Scope.RootDiagramID)
	}

	projDiagByID := make(map[string]vpclient.SnapshotDiagram, len(projectWire.Diagrams))
	for _, d := range projectWire.Diagrams {
		projDiagByID[d.ID] = d
	}
	if projDiag, ok := projDiagByID[rootDiag.ID]; !ok {
		add("MISSING_DIAGRAM", "$.diagram.diagrams[0]", "diagram %q not found in projectWire", rootDiag.ID)
	} else if !wireJSONEqual(projDiag, rootDiag) {
		add("DIAGRAM_MISMATCH", "$.diagram.diagrams[0]", "diagram %q differs from projectWire", rootDiag.ID)
	}

	projElemByID := make(map[string]vpclient.SnapshotElement, len(projectWire.Elements))
	for _, el := range projectWire.Elements {
		projElemByID[el.ID] = el
	}
	closedElems := make(map[string]bool, len(diagramWire.Elements))
	for i, el := range diagramWire.Elements {
		closedElems[el.ID] = true
		p := fmt.Sprintf("$.diagram.elements[%d]", i)
		projEl, ok := projElemByID[el.ID]
		if !ok {
			add("EXTRA_ELEMENT", p, "element %q (%s) not found in projectWire", el.ID, el.ModelType)
		} else if !wireJSONEqual(projEl, el) {
			add("ELEMENT_MISMATCH", p, "element %q (%s) differs from projectWire", el.ID, el.ModelType)
		}
	}

	type transitPair struct{ src, dst string }
	projRelByID := make(map[string]vpclient.SnapshotRelationship, len(projectWire.Relationships))
	projTransitInClosure := make(map[transitPair]bool)
	for _, rel := range projectWire.Relationships {
		if rel.ID != "" {
			projRelByID[rel.ID] = rel
		}
		if rel.ModelType == "Transit" && closedElems[rel.SourceID] && closedElems[rel.TargetID] {
			projTransitInClosure[transitPair{rel.SourceID, rel.TargetID}] = true
		}
	}

	edgeRelIDs := make(map[string]bool, len(rootDiag.Edges))
	for _, edge := range rootDiag.Edges {
		if edge.RelationshipID != "" {
			edgeRelIDs[edge.RelationshipID] = true
		}
	}

	diagRelByID := make(map[string]vpclient.SnapshotRelationship, len(diagramWire.Relationships))
	diagTransit := make(map[transitPair]bool)
	for i, rel := range diagramWire.Relationships {
		p := fmt.Sprintf("$.diagram.relationships[%d]", i)
		if rel.ModelType == "Transit" {
			pair := transitPair{rel.SourceID, rel.TargetID}
			diagTransit[pair] = true
			if !projTransitInClosure[pair] {
				add("EXTRA_TRANSIT", p, "Transit (%q -> %q) not present in projectWire projection", rel.SourceID, rel.TargetID)
			}
			continue
		}
		if rel.ID != "" {
			diagRelByID[rel.ID] = rel
			projRel, ok := projRelByID[rel.ID]
			if !ok {
				add("EXTRA_RELATIONSHIP", p, "relationship %q (%s) not found in projectWire", rel.ID, rel.ModelType)
			} else if !wireJSONEqual(projRel, rel) {
				add("RELATIONSHIP_MISMATCH", p, "relationship %q (%s) differs from projectWire", rel.ID, rel.ModelType)
			}
			if !edgeRelIDs[rel.ID] {
				add("UNREFERENCED_RELATIONSHIP", p, "non-Transit relationship %q (%s) is not referenced by any edge on diagram %q", rel.ID, rel.ModelType, rootDiag.ID)
			}
		}
	}

	for _, edge := range rootDiag.Edges {
		if edge.RelationshipID != "" {
			if _, ok := diagRelByID[edge.RelationshipID]; !ok {
				add("MISSING_EDGE_RELATIONSHIP", fmt.Sprintf("$.diagram.diagrams[0].edges[%s]", edge.EdgeID), "edge %q references relationship %q missing from diagramWire.relationships", edge.EdgeID, edge.RelationshipID)
			}
		}
	}

	for pair := range projTransitInClosure {
		if !diagTransit[pair] {
			add("MISSING_TRANSIT", "$.diagram.relationships", "Transit (%q -> %q) exists in projectWire within diagram closure but is missing from diagramWire", pair.src, pair.dst)
		}
	}

	sort.Slice(violations, func(i, j int) bool {
		if violations[i].Path != violations[j].Path {
			return violations[i].Path < violations[j].Path
		}
		if violations[i].Code != violations[j].Code {
			return violations[i].Code < violations[j].Code
		}
		return violations[i].Message < violations[j].Message
	})
	return violations
}

func wireJSONEqual(a, b any) bool {
	ab, errA := canonicalWireBytes(a)
	bb, errB := canonicalWireBytes(b)
	if errA != nil || errB != nil {
		return false
	}
	return bytes.Equal(ab, bb)
}

func canonicalWireBytes(v any) ([]byte, error) {
	raw, err := json.Marshal(v)
	if err != nil {
		return nil, err
	}
	return canonicalizeRawJSON(raw)
}
