package modeldiff

import (
	"testing"
)

func makeSeqFixture(names []string) ([]DiagramEdge, map[string]Relationship) {
	edges := make([]DiagramEdge, len(names))
	rels := make(map[string]Relationship, len(names))
	for i, nm := range names {
		idx := i
		rk := "Message|" + nm
		edges[i] = DiagramEdge{
			ModelType:       "Message",
			RelationshipKey: rk,
			SourceNodeKey:   "Client",
			TargetNodeKey:   "Server",
			Name:            nm,
			SequenceIndex:   &idx,
		}
		rels[rk] = Relationship{
			Key:       rk,
			ModelType: "Message",
			Name:      nm,
			Message: &MessageDetails{
				MessageKind:   "call",
				OperationName: nm,
			},
		}
	}
	return edges, rels
}

func TestDiffSequenceEdgesInsertDeleteSwapAndModify(t *testing.T) {
	baseNames := []string{"m0", "m1", "m2", "m3", "m4", "m5", "m6", "m7", "m8", "m9", "m10"}

	t.Run("insert 1 message in 11-message sequence reports 1 ADDED", func(t *testing.T) {
		afterNames := append(append([]string{}, baseNames[:5]...), append([]string{"inserted"}, baseNames[5:]...)...)
		bE, bR := makeSeqFixture(baseNames)
		aE, aR := makeSeqFixture(afterNames)
		changes := diffSequenceEdges("InteractionDiagram:Flow", bE, aE, bR, aR)
		if len(changes) != 1 || changes[0].Kind != ChangeAdded {
			t.Fatalf("expected exactly 1 ADDED change, got %+v", changes)
		}
	})

	t.Run("delete 1 message in 11-message sequence reports 1 REMOVED", func(t *testing.T) {
		afterNames := append(append([]string{}, baseNames[:4]...), baseNames[5:]...)
		bE, bR := makeSeqFixture(baseNames)
		aE, aR := makeSeqFixture(afterNames)
		changes := diffSequenceEdges("InteractionDiagram:Flow", bE, aE, bR, aR)
		if len(changes) != 1 || changes[0].Kind != ChangeRemoved {
			t.Fatalf("expected exactly 1 REMOVED change, got %+v", changes)
		}
	})

	t.Run("swap 2 adjacent messages reports REORDERED", func(t *testing.T) {
		afterNames := append([]string{}, baseNames...)
		afterNames[3], afterNames[4] = afterNames[4], afterNames[3]
		bE, bR := makeSeqFixture(baseNames)
		aE, aR := makeSeqFixture(afterNames)
		changes := diffSequenceEdges("InteractionDiagram:Flow", bE, aE, bR, aR)
		if len(changes) != 1 || changes[0].Kind != ChangeReordered {
			t.Fatalf("expected exactly 1 REORDERED change, got %+v", changes)
		}
	})

	t.Run("guard and operation edit on matching endpoints reports MODIFIED", func(t *testing.T) {
		bE, bR := makeSeqFixture([]string{"auth", "pay", "confirm"})
		aE, aR := makeSeqFixture([]string{"auth", "charge", "confirm"})
		r := aR["Message|charge"]
		r.Message.Guard = "[valid]"
		aR["Message|charge"] = r
		changes := diffSequenceEdges("InteractionDiagram:Flow", bE, aE, bR, aR)
		if len(changes) != 2 {
			t.Fatalf("expected 2 MODIFIED changes (operation + guard), got %+v", changes)
		}
		for _, c := range changes {
			if c.Kind != ChangeModified {
				t.Fatalf("expected MODIFIED, got %+v", c)
			}
		}
	})
}
