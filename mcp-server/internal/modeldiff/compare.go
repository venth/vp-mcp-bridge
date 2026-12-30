package modeldiff

import (
	"fmt"
	"sort"
	"strconv"
	"strings"
)

const (
	renameMinFeatures  = 2
	renameMinJaccard   = 0.80
	renameTieTolerance = 1e-12
)

// Compare performs a deterministic dual-mode semantic comparison between two
// schemaVersion: 1 snapshots.
func Compare(before, after Snapshot, opts CompareOptions) (DiffReport, error) {
	mode := opts.Mode
	if mode == "" {
		mode = ModeProject
	}
	if mode != ModeProject && mode != ModeGolden {
		return DiffReport{}, fmt.Errorf("unsupported compare mode %q (expected %q or %q)", mode, ModeProject, ModeGolden)
	}

	normOpts := CanonicalizeOptions{
		StripIDs:            mode == ModeGolden,
		IgnoreDocumentation: opts.IgnoreDocumentation,
		IgnoreTaggedValues:  opts.IgnoreTaggedValues,
	}
	nb, err := NormalizeSnapshot(before, normOpts)
	if err != nil {
		return DiffReport{}, fmt.Errorf("normalize before snapshot: %w", err)
	}
	na, err := NormalizeSnapshot(after, normOpts)
	if err != nil {
		return DiffReport{}, fmt.Errorf("normalize after snapshot: %w", err)
	}

	if opts.DiagramFilter != "" {
		nb, err = filterSnapshotByDiagram(nb, opts.DiagramFilter)
		if err != nil {
			return DiffReport{}, fmt.Errorf("filter before snapshot: %w", err)
		}
		na, err = filterSnapshotByDiagram(na, opts.DiagramFilter)
		if err != nil {
			return DiffReport{}, fmt.Errorf("filter after snapshot: %w", err)
		}
	}

	if mode == ModeGolden && nb.ContentHash == na.ContentHash {
		return DiffReport{
			Equal:      true,
			Mode:       mode,
			BeforeHash: nb.ContentHash,
			AfterHash:  na.ContentHash,
			Changes:    []DiffChange{},
		}, nil
	}

	var changes []DiffChange

	// 1. Elements (Mode A 3-pass or Mode B exact key only).
	elemChanges, _, _ := diffElements(nb, na, mode)
	changes = append(changes, elemChanges...)

	// 2. Relationships.
	changes = append(changes, diffRelationships(nb.Relationships, na.Relationships, mode)...)

	// 3. Diagrams (membership, view-backed properties, LCS sequence messages).
	changes = append(changes, diffDiagrams(nb, na, mode)...)

	// 4. Artifacts (decisionTables, useCaseFlows, businessRules, extra).
	changes = append(changes, diffArtifacts(nb.Artifacts, na.Artifacts, mode)...)

	sortDiffChanges(changes)
	summary := summarizeChanges(changes)
	if changes == nil {
		changes = []DiffChange{}
	}

	return DiffReport{
		Equal:      len(changes) == 0,
		Mode:       mode,
		BeforeHash: nb.ContentHash,
		AfterHash:  na.ContentHash,
		Summary:    summary,
		Changes:    changes,
	}, nil
}

func filterSnapshotByDiagram(snap Snapshot, filter string) (Snapshot, error) {
	var matched []Diagram
	for _, d := range snap.Diagrams {
		if d.Key == filter || d.Name == filter {
			matched = append(matched, d)
		}
	}
	if len(matched) == 0 {
		out := Snapshot{
			SchemaVersion: SchemaVersion,
			Scope:         snap.Scope,
			Metadata:      snap.Metadata,
		}
		h, err := ComputeContentHash(out)
		if err != nil {
			return Snapshot{}, err
		}
		out.ContentHash = h
		return out, nil
	}

	elemKeys := make(map[string]bool)
	relKeys := make(map[string]bool)
	artifactRefs := make(map[string]bool)
	for _, d := range matched {
		if d.ArtifactRef != "" {
			artifactRefs[d.ArtifactRef] = true
		}
		for _, n := range d.Nodes {
			if n.ElementKey != "" {
				elemKeys[n.ElementKey] = true
			}
		}
		for _, e := range d.Edges {
			if e.RelationshipKey != "" {
				relKeys[e.RelationshipKey] = true
			}
		}
	}

	elemByKey := make(map[string]Element, len(snap.Elements))
	for _, e := range snap.Elements {
		elemByKey[e.Key] = e
	}
	relByKey := make(map[string]Relationship, len(snap.Relationships))
	for _, r := range snap.Relationships {
		relByKey[r.Key] = r
	}

	// Transitively close elemKeys over all element and relationship semantic reference keys.
	queue := make([]string, 0, len(elemKeys))
	for k := range elemKeys {
		queue = append(queue, k)
	}
	enqueueElem := func(k string) {
		if k == "" || k == DanglingRef || elemKeys[k] {
			return
		}
		if _, ok := elemByKey[k]; ok {
			elemKeys[k] = true
			queue = append(queue, k)
		}
	}
	enqueueRelRefs := func(r Relationship) {
		enqueueElem(r.SourceKey)
		enqueueElem(r.TargetKey)
		for _, tv := range r.TaggedValues {
			enqueueElem(tv.TargetKey)
		}
		if r.Bpmn != nil {
			enqueueElem(r.Bpmn.PoolKey)
			enqueueElem(r.Bpmn.ParentLaneKey)
			enqueueElem(r.Bpmn.CalledElementKey)
			enqueueElem(r.Bpmn.AttachedToKey)
			enqueueElem(r.Bpmn.MessageKey)
		}
		if r.Activity != nil {
			enqueueElem(r.Activity.PartitionKey)
			enqueueElem(r.Activity.RepresentsKey)
			for _, ck := range r.Activity.ContainedElementKeys {
				enqueueElem(ck)
			}
		}
		if r.Message != nil && r.Message.OperationKey != "" {
			enqueueElem(r.Message.OperationKey)
			if idx := strings.LastIndex(r.Message.OperationKey, "/Operation:"); idx > 0 {
				enqueueElem(r.Message.OperationKey[:idx])
			}
		}
	}
	for rk := range relKeys {
		if r, ok := relByKey[rk]; ok {
			enqueueRelRefs(r)
		}
	}
	for len(queue) > 0 {
		k := queue[0]
		queue = queue[1:]
		e, ok := elemByKey[k]
		if !ok {
			continue
		}
		enqueueElem(e.ParentKey)
		enqueueElem(e.ClassifierKey)
		for _, tv := range e.TaggedValues {
			enqueueElem(tv.TargetKey)
		}
		for _, a := range e.Attributes {
			enqueueElem(a.TypeKey)
			for _, tv := range a.TaggedValues {
				enqueueElem(tv.TargetKey)
			}
		}
		for _, o := range e.Operations {
			enqueueElem(o.ReturnTypeKey)
			for _, p := range o.Parameters {
				enqueueElem(p.TypeKey)
			}
			for _, tv := range o.TaggedValues {
				enqueueElem(tv.TargetKey)
			}
		}
		if e.CombinedFragment != nil {
			for _, lk := range e.CombinedFragment.CoveredLifelineKeys {
				enqueueElem(lk)
			}
		}
		if e.Bpmn != nil {
			enqueueElem(e.Bpmn.PoolKey)
			enqueueElem(e.Bpmn.ParentLaneKey)
			enqueueElem(e.Bpmn.CalledElementKey)
			enqueueElem(e.Bpmn.AttachedToKey)
			enqueueElem(e.Bpmn.MessageKey)
		}
		if e.Activity != nil {
			enqueueElem(e.Activity.PartitionKey)
			enqueueElem(e.Activity.RepresentsKey)
			for _, ck := range e.Activity.ContainedElementKeys {
				enqueueElem(ck)
			}
		}
		if e.Component != nil {
			enqueueElem(e.Component.TypeKey)
			enqueueElem(e.Component.OwnerKey)
		}
		if e.Requirement != nil {
			enqueueElem(e.Requirement.ParentRequirementKey)
		}
		if e.TestCase != nil {
			enqueueElem(e.TestCase.ModelKey)
		}
	}

	var rels []Relationship
	for _, r := range snap.Relationships {
		if relKeys[r.Key] || (r.ModelType == "Transit" && elemKeys[r.SourceKey] && elemKeys[r.TargetKey]) {
			rels = append(rels, r)
		}
	}
	var elems []Element
	for _, e := range snap.Elements {
		if elemKeys[e.Key] {
			elems = append(elems, e)
		}
	}
	var arts *Artifacts
	if snap.Artifacts != nil {
		var a Artifacts
		for _, dt := range snap.Artifacts.DecisionTables {
			if artifactRefs[dt.Key] {
				a.DecisionTables = append(a.DecisionTables, dt)
			}
		}
		for _, br := range snap.Artifacts.BusinessRules {
			if artifactRefs[br.Key] {
				a.BusinessRules = append(a.BusinessRules, br)
			}
		}
		for _, uc := range snap.Artifacts.UseCaseFlows {
			if uc.OwningUseCaseKey != "" && elemKeys[uc.OwningUseCaseKey] {
				a.UseCaseFlows = append(a.UseCaseFlows, uc)
			}
		}
		if !a.IsEmpty() {
			arts = &a
		}
	}

	out := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         Scope{Kind: "diagram", RootDiagramKey: matched[0].Key},
		Metadata:      snap.Metadata,
		Elements:      elems,
		Relationships: rels,
		Diagrams:      matched,
		Artifacts:     arts,
	}
	h, err := ComputeContentHash(out)
	if err != nil {
		return Snapshot{}, err
	}
	out.ContentHash = h
	return out, nil
}

type elemPair struct {
	bi, ai   int
	inferred bool
}

func diffElements(beforeSnap, afterSnap Snapshot, mode CompareMode) ([]DiffChange, map[string]string, map[string]string) {
	before := beforeSnap.Elements
	after := afterSnap.Elements
	bMatched := make([]bool, len(before))
	aMatched := make([]bool, len(after))
	var pairs []elemPair

	if mode == ModeProject {
		// Pass 1: vpId anchor with identical modelType.
		aByVpID := make(map[string]int, len(after))
		for j, el := range after {
			if el.VpID != "" {
				aByVpID[el.VpID] = j
			}
		}
		for i, el := range before {
			if el.VpID == "" {
				continue
			}
			if j, ok := aByVpID[el.VpID]; ok && !aMatched[j] && after[j].ModelType == el.ModelType {
				bMatched[i] = true
				aMatched[j] = true
				pairs = append(pairs, elemPair{bi: i, ai: j})
			}
		}
	}

	// Pass 2 (and sole pass for ModeGolden): exact Semantic Key match.
	aByKey := make(map[string]int, len(after))
	for j, el := range after {
		if !aMatched[j] {
			aByKey[el.Key] = j
		}
	}
	for i, el := range before {
		if bMatched[i] {
			continue
		}
		if j, ok := aByKey[el.Key]; ok && !aMatched[j] {
			bMatched[i] = true
			aMatched[j] = true
			pairs = append(pairs, elemPair{bi: i, ai: j})
		}
	}

	// Pass 3 (ModeProject only): bounded rename heuristic inside identical (parentKey, modelType).
	if mode == ModeProject {
		pairs = append(pairs, pairElementsByHeuristic(beforeSnap, afterSnap, bMatched, aMatched)...)
	}

	beforeToAfterKey := make(map[string]string, len(pairs))
	afterToBeforeKey := make(map[string]string, len(pairs))
	var changes []DiffChange
	for _, p := range pairs {
		b, a := before[p.bi], after[p.ai]
		beforeToAfterKey[b.Key] = a.Key
		afterToBeforeKey[a.Key] = b.Key
		changes = append(changes, diffElementPair(b, a, p.inferred)...)
	}
	for i, b := range before {
		if !bMatched[i] {
			changes = append(changes, DiffChange{
				Section: "elements", EntityKey: b.Key, Kind: ChangeRemoved, Before: b.ModelType + " " + b.Name,
			})
		}
	}
	for j, a := range after {
		if !aMatched[j] {
			changes = append(changes, DiffChange{
				Section: "elements", EntityKey: a.Key, Kind: ChangeAdded, After: a.ModelType + " " + a.Name,
			})
		}
	}
	return changes, beforeToAfterKey, afterToBeforeKey
}

func pairElementsByHeuristic(beforeSnap, afterSnap Snapshot, bMatched, aMatched []bool) []elemPair {
	type groupKey struct{ parentKey, modelType string }
	bGroups := make(map[groupKey][]int)
	aGroups := make(map[groupKey][]int)

	for i, el := range beforeSnap.Elements {
		if !bMatched[i] {
			gk := groupKey{el.ParentKey, el.ModelType}
			bGroups[gk] = append(bGroups[gk], i)
		}
	}
	for j, el := range afterSnap.Elements {
		if !aMatched[j] {
			gk := groupKey{el.ParentKey, el.ModelType}
			aGroups[gk] = append(aGroups[gk], j)
		}
	}

	bFeats := buildElementFeatureSets(beforeSnap)
	aFeats := buildElementFeatureSets(afterSnap)

	var pairs []elemPair
	var gkeys []groupKey
	for gk := range bGroups {
		if len(aGroups[gk]) > 0 {
			gkeys = append(gkeys, gk)
		}
	}
	sort.Slice(gkeys, func(i, j int) bool {
		if gkeys[i].parentKey != gkeys[j].parentKey {
			return gkeys[i].parentKey < gkeys[j].parentKey
		}
		return gkeys[i].modelType < gkeys[j].modelType
	})

	for _, gk := range gkeys {
		bis := bGroups[gk]
		ajs := aGroups[gk]

		// 3a. Requirement with identical non-empty requirementId matches immediately.
		aByReqID := make(map[string][]int)
		for _, j := range ajs {
			if r := afterSnap.Elements[j].Requirement; r != nil && r.RequirementID != "" {
				aByReqID[r.RequirementID] = append(aByReqID[r.RequirementID], j)
			}
		}
		bByReqID := make(map[string][]int)
		for _, i := range bis {
			if r := beforeSnap.Elements[i].Requirement; r != nil && r.RequirementID != "" {
				bByReqID[r.RequirementID] = append(bByReqID[r.RequirementID], i)
			}
		}
		var reqIDs []string
		for rid := range bByReqID {
			reqIDs = append(reqIDs, rid)
		}
		sort.Strings(reqIDs)
		for _, rid := range reqIDs {
			if len(bByReqID[rid]) == 1 && len(aByReqID[rid]) == 1 {
				i, j := bByReqID[rid][0], aByReqID[rid][0]
				if !bMatched[i] && !aMatched[j] {
					bMatched[i] = true
					aMatched[j] = true
					pairs = append(pairs, elemPair{bi: i, ai: j, inferred: true})
				}
			}
		}

		// 3b. Jaccard similarity >= 0.80 with >= 2 structural features and unique strict max in both directions.
		bestAForB := make(map[int]int)
		bestScoreForB := make(map[int]float64)
		tiedB := make(map[int]bool)

		bestBForA := make(map[int]int)
		bestScoreForA := make(map[int]float64)
		tiedA := make(map[int]bool)

		for _, i := range bis {
			if bMatched[i] {
				continue
			}
			fi := bFeats[beforeSnap.Elements[i].Key]
			if len(fi) < renameMinFeatures {
				continue
			}
			for _, j := range ajs {
				if aMatched[j] {
					continue
				}
				fj := aFeats[afterSnap.Elements[j].Key]
				if len(fj) < renameMinFeatures {
					continue
				}
				score := jaccard(fi, fj)
				if score < renameMinJaccard-renameTieTolerance {
					continue
				}
				if prev, ok := bestScoreForB[i]; !ok || score > prev+renameTieTolerance {
					bestScoreForB[i] = score
					bestAForB[i] = j
					tiedB[i] = false
				} else if absDiff(score, prev) <= renameTieTolerance {
					tiedB[i] = true
				}
				if prev, ok := bestScoreForA[j]; !ok || score > prev+renameTieTolerance {
					bestScoreForA[j] = score
					bestBForA[j] = i
					tiedA[j] = false
				} else if absDiff(score, prev) <= renameTieTolerance {
					tiedA[j] = true
				}
			}
		}

		for _, i := range bis {
			if bMatched[i] || tiedB[i] {
				continue
			}
			j, ok := bestAForB[i]
			if !ok || aMatched[j] || tiedA[j] {
				continue
			}
			if bestBForA[j] == i {
				bMatched[i] = true
				aMatched[j] = true
				pairs = append(pairs, elemPair{bi: i, ai: j, inferred: true})
			}
		}
	}
	return pairs
}

func buildElementFeatureSets(snap Snapshot) map[string]map[string]bool {
	feats := make(map[string]map[string]bool, len(snap.Elements))
	addFeat := func(elemKey, f string) {
		m := feats[elemKey]
		if m == nil {
			m = make(map[string]bool)
			feats[elemKey] = m
		}
		m[f] = true
	}
	for _, el := range snap.Elements {
		for _, a := range el.Attributes {
			addFeat(el.Key, "attr:"+a.Name+":"+a.Type)
		}
		for _, o := range el.Operations {
			ps := make([]string, len(o.Parameters))
			for i, p := range o.Parameters {
				ps[i] = p.Type
			}
			addFeat(el.Key, "op:"+o.Name+"("+strings.Join(ps, ",")+"):"+o.ReturnType)
		}
		if el.Classifier != nil {
			for _, lit := range el.Classifier.EnumerationLiterals {
				addFeat(el.Key, "lit:"+lit)
			}
		}
	}
	for _, r := range snap.Relationships {
		if r.SourceKey != "" {
			addFeat(r.SourceKey, "out:"+r.ModelType+"->"+r.TargetKey+":"+r.Name)
		}
		if r.TargetKey != "" {
			addFeat(r.TargetKey, "in:"+r.ModelType+"<-"+r.SourceKey+":"+r.Name)
		}
	}
	return feats
}

func jaccard(a, b map[string]bool) float64 {
	inter := 0
	for k := range a {
		if b[k] {
			inter++
		}
	}
	union := len(a) + len(b) - inter
	if union == 0 {
		return 0
	}
	return float64(inter) / float64(union)
}

func absDiff(a, b float64) float64 {
	if a > b {
		return a - b
	}
	return b - a
}

func diffElementPair(b, a Element, inferred bool) []DiffChange {
	var changes []DiffChange
	ek := a.Key
	addStr := func(field, bv, av string) {
		if bv != av {
			changes = append(changes, DiffChange{
				Section: "elements", EntityKey: ek, Kind: ChangeModified,
				FieldPath: field, Before: bv, After: av,
			})
		}
	}
	if b.Name != a.Name {
		changes = append(changes, DiffChange{
			Section: "elements", EntityKey: ek, Kind: ChangeRenamed,
			Inferred: inferred, FieldPath: "name", Before: b.Name, After: a.Name,
		})
	}
	if b.ParentKey != a.ParentKey {
		changes = append(changes, DiffChange{
			Section: "elements", EntityKey: ek, Kind: ChangeMoved,
			FieldPath: "parentKey", Before: b.ParentKey, After: a.ParentKey,
		})
	}
	addStr("classifierKey", b.ClassifierKey, a.ClassifierKey)
	addStr("documentation", b.Documentation, a.Documentation)
	addStr("stereotypes", strings.Join(b.Stereotypes, ","), strings.Join(a.Stereotypes, ","))
	addStr("subDiagramKeys", strings.Join(b.SubDiagramKeys, ","), strings.Join(a.SubDiagramKeys, ","))
	if !canonicalJSONEqual(b.TaggedValues, a.TaggedValues) {
		addStr("taggedValues", compactJSONStr(b.TaggedValues), compactJSONStr(a.TaggedValues))
	}
	if !canonicalJSONEqual(b.Classifier, a.Classifier) {
		changes = append(changes, diffJSONSubfield("elements", ek, "classifier", b.Classifier, a.Classifier)...)
	}
	if !canonicalJSONEqual(stripAttrIDs(b.Attributes), stripAttrIDs(a.Attributes)) {
		changes = append(changes, diffAttributes("elements", ek, b.Attributes, a.Attributes)...)
	}
	if !canonicalJSONEqual(stripOpIDs(b.Operations), stripOpIDs(a.Operations)) {
		changes = append(changes, diffOperations("elements", ek, b.Operations, a.Operations)...)
	}
	if !canonicalJSONEqual(b.CombinedFragment, a.CombinedFragment) {
		changes = append(changes, diffJSONSubfield("elements", ek, "combinedFragment", b.CombinedFragment, a.CombinedFragment)...)
	}
	if !canonicalJSONEqual(b.Bpmn, a.Bpmn) {
		changes = append(changes, diffJSONSubfield("elements", ek, "bpmn", b.Bpmn, a.Bpmn)...)
	}
	if !canonicalJSONEqual(b.Activity, a.Activity) {
		changes = append(changes, diffJSONSubfield("elements", ek, "activity", b.Activity, a.Activity)...)
	}
	if !canonicalJSONEqual(b.StateMachine, a.StateMachine) {
		changes = append(changes, diffJSONSubfield("elements", ek, "stateMachine", b.StateMachine, a.StateMachine)...)
	}
	if !canonicalJSONEqual(b.Component, a.Component) {
		changes = append(changes, diffJSONSubfield("elements", ek, "component", b.Component, a.Component)...)
	}
	if !canonicalJSONEqual(b.Deployment, a.Deployment) {
		changes = append(changes, diffJSONSubfield("elements", ek, "deployment", b.Deployment, a.Deployment)...)
	}
	if !canonicalJSONEqual(b.Requirement, a.Requirement) {
		changes = append(changes, diffJSONSubfield("elements", ek, "requirement", b.Requirement, a.Requirement)...)
	}
	if !canonicalJSONEqual(b.TestCase, a.TestCase) {
		changes = append(changes, diffJSONSubfield("elements", ek, "testCase", b.TestCase, a.TestCase)...)
	}
	return changes
}

func stripAttrIDs(in []Attribute) []Attribute {
	if len(in) == 0 {
		return nil
	}
	out := make([]Attribute, len(in))
	for i, a := range in {
		a.VpID = ""
		out[i] = a
	}
	return out
}

func stripOpIDs(in []Operation) []Operation {
	if len(in) == 0 {
		return nil
	}
	out := make([]Operation, len(in))
	for i, o := range in {
		o.VpID = ""
		out[i] = o
	}
	return out
}

func indexDuplicateAttributes(attrs []Attribute) map[string]Attribute {
	groups := make(map[string][]Attribute, len(attrs))
	for _, a := range attrs {
		a.VpID = ""
		groups[a.Name] = append(groups[a.Name], a)
	}
	out := make(map[string]Attribute, len(attrs))
	for nm, grp := range groups {
		if len(grp) == 1 {
			out[nm] = grp[0]
			continue
		}
		sort.Slice(grp, func(i, j int) bool {
			return compactJSONStr(grp[i]) < compactJSONStr(grp[j])
		})
		for k, a := range grp {
			out[fmt.Sprintf("%s#%d", nm, k+1)] = a
		}
	}
	return out
}

func diffAttributes(section, entityKey string, before, after []Attribute) []DiffChange {
	bMap := indexDuplicateAttributes(before)
	aMap := indexDuplicateAttributes(after)
	names := unionSortedKeys(bMap, aMap)
	var changes []DiffChange
	for _, nm := range names {
		b, okB := bMap[nm]
		a, okA := aMap[nm]
		fp := "attributes." + nm
		if !okB {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeAdded, FieldPath: fp, After: compactJSONStr(a)})
		} else if !okA {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeRemoved, FieldPath: fp, Before: compactJSONStr(b)})
		} else if !canonicalJSONEqual(b, a) {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: fp, Before: compactJSONStr(b), After: compactJSONStr(a)})
		}
	}
	return changes
}

func indexDuplicateOperations(ops []Operation) map[string]Operation {
	opSig := func(o Operation) string {
		ps := make([]string, len(o.Parameters))
		for i, p := range o.Parameters {
			if p.TypeKey != "" {
				ps[i] = p.Type + ":" + p.TypeKey
			} else {
				ps[i] = p.Type
			}
		}
		return o.Name + "(" + strings.Join(ps, ",") + ")"
	}
	groups := make(map[string][]Operation, len(ops))
	for _, o := range ops {
		o.VpID = ""
		sig := opSig(o)
		groups[sig] = append(groups[sig], o)
	}
	out := make(map[string]Operation, len(ops))
	for sig, grp := range groups {
		if len(grp) == 1 {
			out[sig] = grp[0]
			continue
		}
		sort.Slice(grp, func(i, j int) bool {
			return compactJSONStr(grp[i]) < compactJSONStr(grp[j])
		})
		for k, o := range grp {
			out[fmt.Sprintf("%s#%d", sig, k+1)] = o
		}
	}
	return out
}

func diffOperations(section, entityKey string, before, after []Operation) []DiffChange {
	bMap := indexDuplicateOperations(before)
	aMap := indexDuplicateOperations(after)
	sigs := unionSortedKeys(bMap, aMap)
	var changes []DiffChange
	for _, sig := range sigs {
		b, okB := bMap[sig]
		a, okA := aMap[sig]
		fp := "operations." + sig
		if !okB {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeAdded, FieldPath: fp, After: compactJSONStr(a)})
		} else if !okA {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeRemoved, FieldPath: fp, Before: compactJSONStr(b)})
		} else if !canonicalJSONEqual(b, a) {
			changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: fp, Before: compactJSONStr(b), After: compactJSONStr(a)})
		}
	}
	return changes
}

func diffRelationships(before, after []Relationship, mode CompareMode) []DiffChange {
	bMatched := make([]bool, len(before))
	aMatched := make([]bool, len(after))
	type rPair struct{ bi, ai int }
	var pairs []rPair

	if mode == ModeProject {
		aByVpID := make(map[string]int, len(after))
		for j, r := range after {
			if r.VpID != "" {
				aByVpID[r.VpID] = j
			}
		}
		for i, r := range before {
			if r.VpID == "" {
				continue
			}
			if j, ok := aByVpID[r.VpID]; ok && !aMatched[j] && after[j].ModelType == r.ModelType {
				bMatched[i] = true
				aMatched[j] = true
				pairs = append(pairs, rPair{i, j})
			}
		}
	}

	aByKey := make(map[string]int, len(after))
	for j, r := range after {
		if !aMatched[j] {
			aByKey[r.Key] = j
		}
	}
	for i, r := range before {
		if bMatched[i] {
			continue
		}
		if j, ok := aByKey[r.Key]; ok && !aMatched[j] {
			bMatched[i] = true
			aMatched[j] = true
			pairs = append(pairs, rPair{i, j})
		}
	}

	var changes []DiffChange
	const section = "relationships"
	for _, p := range pairs {
		b, a := before[p.bi], after[p.ai]
		ek := a.Key
		if b.Name != a.Name {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeRenamed, FieldPath: "name", Before: b.Name, After: a.Name})
		}
		if b.SourceKey != a.SourceKey {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "sourceKey", Before: b.SourceKey, After: a.SourceKey})
		}
		if b.TargetKey != a.TargetKey {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "targetKey", Before: b.TargetKey, After: a.TargetKey})
		}
		if b.IsDerived != a.IsDerived {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "isDerived", Before: strconv.FormatBool(b.IsDerived), After: strconv.FormatBool(a.IsDerived)})
		}
		if b.Documentation != a.Documentation {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "documentation", Before: b.Documentation, After: a.Documentation})
		}
		if strings.Join(b.Stereotypes, ",") != strings.Join(a.Stereotypes, ",") {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "stereotypes", Before: strings.Join(b.Stereotypes, ","), After: strings.Join(a.Stereotypes, ",")})
		}
		if !canonicalJSONEqual(b.TaggedValues, a.TaggedValues) {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "taggedValues", Before: compactJSONStr(b.TaggedValues), After: compactJSONStr(a.TaggedValues)})
		}
		changes = append(changes, diffAssocEnd(section, ek, "fromEnd", b.FromEnd, a.FromEnd)...)
		changes = append(changes, diffAssocEnd(section, ek, "toEnd", b.ToEnd, a.ToEnd)...)
		changes = append(changes, diffJSONSubfield(section, ek, "extend", b.Extend, a.Extend)...)
		changes = append(changes, diffJSONSubfield(section, ek, "bpmn", b.Bpmn, a.Bpmn)...)
		changes = append(changes, diffJSONSubfield(section, ek, "activity", b.Activity, a.Activity)...)
		changes = append(changes, diffJSONSubfield(section, ek, "stateMachine", b.StateMachine, a.StateMachine)...)
		changes = append(changes, diffJSONSubfield(section, ek, "message", b.Message, a.Message)...)
		changes = append(changes, diffJSONSubfield(section, ek, "component", b.Component, a.Component)...)
		changes = append(changes, diffJSONSubfield(section, ek, "deployment", b.Deployment, a.Deployment)...)
	}
	for i, b := range before {
		if !bMatched[i] {
			changes = append(changes, DiffChange{Section: section, EntityKey: b.Key, Kind: ChangeRemoved, Before: b.ModelType + " " + b.Name})
		}
	}
	for j, a := range after {
		if !aMatched[j] {
			changes = append(changes, DiffChange{Section: section, EntityKey: a.Key, Kind: ChangeAdded, After: a.ModelType + " " + a.Name})
		}
	}
	return changes
}

func diffAssocEnd(section, entityKey, prefix string, before, after *AssociationEnd) []DiffChange {
	if before == nil && after == nil {
		return nil
	}
	var b, a AssociationEnd
	if before != nil {
		b = *before
	}
	if after != nil {
		a = *after
	}
	var changes []DiffChange
	if b.Name != a.Name {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".name", Before: b.Name, After: a.Name})
	}
	if b.Multiplicity != a.Multiplicity {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".multiplicity", Before: b.Multiplicity, After: a.Multiplicity})
	}
	if b.AggregationKind != a.AggregationKind {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".aggregationKind", Before: b.AggregationKind, After: a.AggregationKind})
	}
	if b.Visibility != a.Visibility {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".visibility", Before: b.Visibility, After: a.Visibility})
	}
	if b.IsLeaf != a.IsLeaf {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".isLeaf", Before: strconv.FormatBool(b.IsLeaf), After: strconv.FormatBool(a.IsLeaf)})
	}
	if formatOptBool(b.Navigable) != formatOptBool(a.Navigable) {
		changes = append(changes, DiffChange{Section: section, EntityKey: entityKey, Kind: ChangeModified, FieldPath: prefix + ".navigable", Before: formatOptBool(b.Navigable), After: formatOptBool(a.Navigable)})
	}
	return changes
}

func formatOptBool(p *bool) string {
	if p == nil {
		return ""
	}
	return strconv.FormatBool(*p)
}

func diffDiagrams(beforeSnap, afterSnap Snapshot, mode CompareMode) []DiffChange {
	before := beforeSnap.Diagrams
	after := afterSnap.Diagrams
	bRelByKey := make(map[string]Relationship, len(beforeSnap.Relationships))
	for _, r := range beforeSnap.Relationships {
		bRelByKey[r.Key] = r
	}
	aRelByKey := make(map[string]Relationship, len(afterSnap.Relationships))
	for _, r := range afterSnap.Relationships {
		aRelByKey[r.Key] = r
	}

	bMatched := make([]bool, len(before))
	aMatched := make([]bool, len(after))
	type dPair struct{ bi, ai int }
	var pairs []dPair

	if mode == ModeProject {
		aByVpID := make(map[string]int, len(after))
		for j, d := range after {
			if d.VpID != "" {
				aByVpID[d.VpID] = j
			}
		}
		for i, d := range before {
			if d.VpID == "" {
				continue
			}
			if j, ok := aByVpID[d.VpID]; ok && !aMatched[j] && after[j].DiagramType == d.DiagramType {
				bMatched[i] = true
				aMatched[j] = true
				pairs = append(pairs, dPair{i, j})
			}
		}
	}

	aByKey := make(map[string]int, len(after))
	for j, d := range after {
		if !aMatched[j] {
			aByKey[d.Key] = j
		}
	}
	for i, d := range before {
		if bMatched[i] {
			continue
		}
		if j, ok := aByKey[d.Key]; ok && !aMatched[j] {
			bMatched[i] = true
			aMatched[j] = true
			pairs = append(pairs, dPair{i, j})
		}
	}

	var changes []DiffChange
	const section = "diagrams"
	for _, p := range pairs {
		b, a := before[p.bi], after[p.ai]
		ek := a.Key
		if b.Name != a.Name {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeRenamed, FieldPath: "name", Before: b.Name, After: a.Name})
		}
		if b.Documentation != a.Documentation {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "documentation", Before: b.Documentation, After: a.Documentation})
		}
		if b.ArtifactRef != a.ArtifactRef {
			changes = append(changes, DiffChange{Section: section, EntityKey: ek, Kind: ChangeModified, FieldPath: "artifactRef", Before: b.ArtifactRef, After: a.ArtifactRef})
		}

		// Nodes (membership + view-backed blackBox/collapsed).
		bNodes := make(map[string]DiagramNode, len(b.Nodes))
		for _, n := range b.Nodes {
			bNodes[n.NodeKey] = n
		}
		aNodes := make(map[string]DiagramNode, len(a.Nodes))
		for _, n := range a.Nodes {
			aNodes[n.NodeKey] = n
		}
		for _, nk := range unionSortedKeys(bNodes, aNodes) {
			bn, okB := bNodes[nk]
			an, okA := aNodes[nk]
			nek := ek + "/node[" + nk + "]"
			if !okB {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeAdded, FieldPath: "nodes", After: an.ShapeType})
				continue
			}
			if !okA {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeRemoved, FieldPath: "nodes", Before: bn.ShapeType})
				continue
			}
			if bn.ElementKey != an.ElementKey {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeModified, FieldPath: "nodes.elementKey", Before: bn.ElementKey, After: an.ElementKey})
			}
			if bn.ShapeType != an.ShapeType {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeModified, FieldPath: "nodes.shapeType", Before: bn.ShapeType, After: an.ShapeType})
			}
			if bn.ParentNodeKey != an.ParentNodeKey {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeMoved, FieldPath: "nodes.parentNodeKey", Before: bn.ParentNodeKey, After: an.ParentNodeKey})
			}
			if bn.BlackBox != an.BlackBox {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeModified, FieldPath: "nodes.blackBox", Before: strconv.FormatBool(bn.BlackBox), After: strconv.FormatBool(an.BlackBox)})
			}
			if bn.Collapsed != an.Collapsed {
				changes = append(changes, DiffChange{Section: section, EntityKey: nek, Kind: ChangeModified, FieldPath: "nodes.collapsed", Before: strconv.FormatBool(bn.Collapsed), After: strconv.FormatBool(an.Collapsed)})
			}
		}

		// Edges.
		if a.DiagramType == "InteractionDiagram" || b.DiagramType == "InteractionDiagram" {
			changes = append(changes, diffSequenceEdges(ek, b.Edges, a.Edges, bRelByKey, aRelByKey)...)
		} else {
			changes = append(changes, diffUnorderedDiagramEdges(ek, b.Edges, a.Edges)...)
		}
	}

	for i, b := range before {
		if !bMatched[i] {
			changes = append(changes, DiffChange{Section: section, EntityKey: b.Key, Kind: ChangeRemoved, Before: b.DiagramType + " " + b.Name})
		}
	}
	for j, a := range after {
		if !aMatched[j] {
			changes = append(changes, DiffChange{Section: section, EntityKey: a.Key, Kind: ChangeAdded, After: a.DiagramType + " " + a.Name})
		}
	}
	return changes
}

func diffJSONSubfield(section, entityKey, field string, before, after any) []DiffChange {
	if canonicalJSONEqual(before, after) {
		return nil
	}
	return []DiffChange{{
		Section: section, EntityKey: entityKey, Kind: ChangeModified,
		FieldPath: field, Before: compactJSONStr(before), After: compactJSONStr(after),
	}}
}

func compactJSONStr(v any) string {
	if v == nil {
		return ""
	}
	raw, err := canonicalWireBytes(v)
	if err != nil {
		return ""
	}
	s := string(raw)
	if s == "null" {
		return ""
	}
	return s
}

func unionSortedKeys[V any](a, b map[string]V) []string {
	set := make(map[string]bool, len(a)+len(b))
	for k := range a {
		set[k] = true
	}
	for k := range b {
		set[k] = true
	}
	keys := make([]string, 0, len(set))
	for k := range set {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	return keys
}

func sortDiffChanges(changes []DiffChange) {
	sort.Slice(changes, func(i, j int) bool {
		a, b := changes[i], changes[j]
		if a.Section != b.Section {
			return a.Section < b.Section
		}
		if a.EntityKey != b.EntityKey {
			return a.EntityKey < b.EntityKey
		}
		if a.Kind != b.Kind {
			return a.Kind < b.Kind
		}
		if a.FieldPath != b.FieldPath {
			return a.FieldPath < b.FieldPath
		}
		if a.Before != b.Before {
			return a.Before < b.Before
		}
		return a.After < b.After
	})
}

func summarizeChanges(changes []DiffChange) DiffSummary {
	var s DiffSummary
	for _, c := range changes {
		switch c.Kind {
		case ChangeAdded:
			s.Added++
		case ChangeRemoved:
			s.Removed++
		case ChangeModified:
			s.Modified++
		case ChangeRenamed:
			s.Renamed++
		case ChangeMoved:
			s.Moved++
		case ChangeReordered:
			s.Reordered++
		}
	}
	s.Total = len(changes)
	return s
}
