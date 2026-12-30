package modeldiff

import (
	"fmt"
	"sort"
	"strconv"
	"strings"
)

// MessageTuple is the semantic identity tuple aligned by LCS on InteractionDiagram messages.
type MessageTuple struct {
	SourceNodeKey       string
	TargetNodeKey       string
	MessageKind         string
	LabelOrOperationKey string
	Guard               string
}

func (t MessageTuple) label() string {
	lbl := t.LabelOrOperationKey
	if lbl == "" {
		lbl = "(unnamed)"
	}
	return fmt.Sprintf("%s -> %s : %s", t.SourceNodeKey, t.TargetNodeKey, lbl)
}

type seqItem struct {
	idx   int
	edge  DiagramEdge
	tuple MessageTuple
}

func buildMessageTuple(edge DiagramEdge, relByKey map[string]Relationship) MessageTuple {
	t := MessageTuple{
		SourceNodeKey:       edge.SourceNodeKey,
		TargetNodeKey:       edge.TargetNodeKey,
		LabelOrOperationKey: edge.Name,
	}
	if rel, ok := relByKey[edge.RelationshipKey]; ok && rel.Message != nil {
		t.MessageKind = rel.Message.MessageKind
		t.Guard = rel.Message.Guard
		if rel.Message.OperationKey != "" {
			t.LabelOrOperationKey = rel.Message.OperationKey
		} else if rel.Message.OperationName != "" {
			t.LabelOrOperationKey = rel.Message.OperationName
		}
	}
	return t
}

// lcsPairs computes one longest common subsequence of index pairs (i, j) where a[i] == b[j].
func lcsPairs(a, b []MessageTuple) [][2]int {
	m, n := len(a), len(b)
	if m == 0 || n == 0 {
		return nil
	}
	dp := make([][]int, m+1)
	for i := range dp {
		dp[i] = make([]int, n+1)
	}
	for i := m - 1; i >= 0; i-- {
		for j := n - 1; j >= 0; j-- {
			if a[i] == b[j] {
				dp[i][j] = dp[i+1][j+1] + 1
			} else if dp[i+1][j] >= dp[i][j+1] {
				dp[i][j] = dp[i+1][j]
			} else {
				dp[i][j] = dp[i][j+1]
			}
		}
	}
	var pairs [][2]int
	i, j := 0, 0
	for i < m && j < n {
		if a[i] == b[j] {
			pairs = append(pairs, [2]int{i, j})
			i++
			j++
		} else if dp[i+1][j] >= dp[i][j+1] {
			i++
		} else {
			j++
		}
	}
	return pairs
}

func diffSequenceEdges(diagramKey string, before, after []DiagramEdge, relByKeyBefore, relByKeyAfter map[string]Relationship) []DiffChange {
	var bMsgs, aMsgs []seqItem
	var bOther, aOther []DiagramEdge

	for i, e := range before {
		if e.SequenceIndex != nil || e.ModelType == "Message" {
			idx := len(bMsgs)
			if e.SequenceIndex != nil {
				idx = *e.SequenceIndex
			}
			bMsgs = append(bMsgs, seqItem{idx: idx, edge: e, tuple: buildMessageTuple(e, relByKeyBefore)})
		} else {
			bOther = append(bOther, e)
		}
		_ = i
	}
	for i, e := range after {
		if e.SequenceIndex != nil || e.ModelType == "Message" {
			idx := len(aMsgs)
			if e.SequenceIndex != nil {
				idx = *e.SequenceIndex
			}
			aMsgs = append(aMsgs, seqItem{idx: idx, edge: e, tuple: buildMessageTuple(e, relByKeyAfter)})
		} else {
			aOther = append(aOther, e)
		}
		_ = i
	}

	bTuples := make([]MessageTuple, len(bMsgs))
	for i, it := range bMsgs {
		bTuples[i] = it.tuple
	}
	aTuples := make([]MessageTuple, len(aMsgs))
	for i, it := range aMsgs {
		aTuples[i] = it.tuple
	}

	anchors := lcsPairs(bTuples, aTuples)
	bMatched := make([]bool, len(bMsgs))
	aMatched := make([]bool, len(aMsgs))
	for _, p := range anchors {
		bMatched[p[0]] = true
		aMatched[p[1]] = true
	}

	var changes []DiffChange
	entityKey := func(t MessageTuple) string {
		return fmt.Sprintf("%s/message[%s]", diagramKey, t.label())
	}
	diffEdgeMetadata := func(bItem, aItem seqItem) {
		ek := entityKey(aItem.tuple)
		if bItem.edge.ModelType != aItem.edge.ModelType {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
				FieldPath: "edges.modelType", Before: bItem.edge.ModelType, After: aItem.edge.ModelType,
			})
		}
		if bItem.edge.Name != aItem.edge.Name {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
				FieldPath: "edges.name", Before: bItem.edge.Name, After: aItem.edge.Name,
			})
		}
		if bItem.edge.RelationshipKey != aItem.edge.RelationshipKey {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
				FieldPath: "edges.relationshipKey", Before: bItem.edge.RelationshipKey, After: aItem.edge.RelationshipKey,
			})
		}
		bSt := append([]string(nil), bItem.edge.Stereotypes...)
		aSt := append([]string(nil), aItem.edge.Stereotypes...)
		sort.Strings(bSt)
		sort.Strings(aSt)
		if strings.Join(bSt, ",") != strings.Join(aSt, ",") {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
				FieldPath: "edges.stereotypes", Before: strings.Join(bSt, ","), After: strings.Join(aSt, ","),
			})
		}
	}

	// Compare edge metadata on LCS-anchored pairs.
	for _, p := range anchors {
		diffEdgeMetadata(bMsgs[p[0]], aMsgs[p[1]])
	}

	// 1. Pair identical unmatched tuples across the sequence as REORDERED (handles swaps cleanly).
	afterByTuple := make(map[MessageTuple][]int)
	for j, it := range aMsgs {
		if !aMatched[j] {
			afterByTuple[it.tuple] = append(afterByTuple[it.tuple], j)
		}
	}
	for i, it := range bMsgs {
		if bMatched[i] {
			continue
		}
		if js := afterByTuple[it.tuple]; len(js) > 0 {
			j := js[0]
			afterByTuple[it.tuple] = js[1:]
			bMatched[i] = true
			aMatched[j] = true
			changes = append(changes, DiffChange{
				Section:   "diagrams",
				EntityKey: entityKey(it.tuple),
				Kind:      ChangeReordered,
				FieldPath: "edges.sequenceIndex",
				Before:    strconv.Itoa(it.idx),
				After:     strconv.Itoa(aMsgs[j].idx),
			})
			diffEdgeMetadata(it, aMsgs[j])
		}
	}

	// 2. Within aligned gaps between LCS anchors, pair remaining items sharing (source, target) as MODIFIED.
	type gap struct {
		bStart, bEnd int
		aStart, aEnd int
	}
	var gaps []gap
	prevB, prevA := 0, 0
	for _, p := range anchors {
		gaps = append(gaps, gap{prevB, p[0], prevA, p[1]})
		prevB, prevA = p[0]+1, p[1]+1
	}
	gaps = append(gaps, gap{prevB, len(bMsgs), prevA, len(aMsgs)})

	for _, g := range gaps {
		type endPair struct{ src, dst string }
		aByEnd := make(map[endPair][]int)
		for j := g.aStart; j < g.aEnd; j++ {
			if !aMatched[j] {
				ep := endPair{aMsgs[j].tuple.SourceNodeKey, aMsgs[j].tuple.TargetNodeKey}
				aByEnd[ep] = append(aByEnd[ep], j)
			}
		}
		for i := g.bStart; i < g.bEnd; i++ {
			if bMatched[i] {
				continue
			}
			ep := endPair{bMsgs[i].tuple.SourceNodeKey, bMsgs[i].tuple.TargetNodeKey}
			js := aByEnd[ep]
			if len(js) == 0 {
				continue
			}
			j := js[0]
			aByEnd[ep] = js[1:]
			bMatched[i] = true
			aMatched[j] = true
			bt, at := bMsgs[i].tuple, aMsgs[j].tuple
			ek := fmt.Sprintf("%s/message[%d:%s->%s]", diagramKey, bMsgs[i].idx, bt.SourceNodeKey, bt.TargetNodeKey)
			if bt.MessageKind != at.MessageKind {
				changes = append(changes, DiffChange{
					Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
					FieldPath: "message.messageKind", Before: bt.MessageKind, After: at.MessageKind,
				})
			}
			if bt.LabelOrOperationKey != at.LabelOrOperationKey {
				changes = append(changes, DiffChange{
					Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
					FieldPath: "message.operation", Before: bt.LabelOrOperationKey, After: at.LabelOrOperationKey,
				})
			}
			if bt.Guard != at.Guard {
				changes = append(changes, DiffChange{
					Section: "diagrams", EntityKey: ek, Kind: ChangeModified,
					FieldPath: "message.guard", Before: bt.Guard, After: at.Guard,
				})
			}
		}
	}

	// 3. Emit remaining unmatched items as REMOVED / ADDED.
	for i, it := range bMsgs {
		if !bMatched[i] {
			changes = append(changes, DiffChange{
				Section:   "diagrams",
				EntityKey: entityKey(it.tuple),
				Kind:      ChangeRemoved,
				FieldPath: "edges",
				Before:    fmt.Sprintf("#%d %s", it.idx, it.tuple.label()),
			})
		}
	}
	for j, it := range aMsgs {
		if !aMatched[j] {
			changes = append(changes, DiffChange{
				Section:   "diagrams",
				EntityKey: entityKey(it.tuple),
				Kind:      ChangeAdded,
				FieldPath: "edges",
				After:     fmt.Sprintf("#%d %s", it.idx, it.tuple.label()),
			})
		}
	}

	// Diff non-message edges on the sequence diagram as an unordered multiset.
	if len(bOther) > 0 || len(aOther) > 0 {
		changes = append(changes, diffUnorderedDiagramEdges(diagramKey, bOther, aOther)...)
	}

	return changes
}

func diffUnorderedDiagramEdges(diagramKey string, before, after []DiagramEdge) []DiffChange {
	sig := func(e DiagramEdge) string {
		sts := append([]string(nil), e.Stereotypes...)
		sort.Strings(sts)
		return fmt.Sprintf("%s|%s|%s|%s|%s|%s", e.ModelType, e.SourceNodeKey, e.TargetNodeKey, e.Name, e.RelationshipKey, strings.Join(sts, ","))
	}
	bCount := make(map[string]int, len(before))
	for _, e := range before {
		bCount[sig(e)]++
	}
	aCount := make(map[string]int, len(after))
	for _, e := range after {
		aCount[sig(e)]++
	}
	allSigs := make([]string, 0, len(bCount)+len(aCount))
	seen := make(map[string]bool)
	for s := range bCount {
		seen[s] = true
		allSigs = append(allSigs, s)
	}
	for s := range aCount {
		if !seen[s] {
			allSigs = append(allSigs, s)
		}
	}
	sort.Strings(allSigs)
	var changes []DiffChange
	for _, s := range allSigs {
		diff := aCount[s] - bCount[s]
		ek := fmt.Sprintf("%s/edge[%s]", diagramKey, s)
		for k := 0; k < diff; k++ {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeAdded, FieldPath: "edges", After: s,
			})
		}
		for k := 0; k < -diff; k++ {
			changes = append(changes, DiffChange{
				Section: "diagrams", EntityKey: ek, Kind: ChangeRemoved, FieldPath: "edges", Before: s,
			})
		}
	}
	return changes
}
