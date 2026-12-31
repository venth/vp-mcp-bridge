package modeldiff

import (
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"sort"
	"strconv"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// escapeKeySegment percent-encodes reserved semantic-key delimiters:
// '%' -> '%25', '/' -> '%2F', ':' -> '%3A', '|' -> '%7C'.
func escapeKeySegment(s string) string {
	if s == "" {
		return ""
	}
	var b strings.Builder
	b.Grow(len(s))
	for i := 0; i < len(s); i++ {
		switch s[i] {
		case '%':
			b.WriteString("%25")
		case '/':
			b.WriteString("%2F")
		case ':':
			b.WriteString("%3A")
		case '|':
			b.WriteString("%7C")
		default:
			b.WriteByte(s[i])
		}
	}
	return b.String()
}

func shortHash(parts ...string) string {
	h := sha256.New()
	for _, p := range parts {
		h.Write([]byte(strconv.Itoa(len(p))))
		h.Write([]byte{':'})
		h.Write([]byte(p))
		h.Write([]byte{'\n'})
	}
	sum := h.Sum(nil)
	return hex.EncodeToString(sum)[:16]
}

func joinKey(parent, seg string) string {
	if parent == "" {
		return seg
	}
	return parent + "/" + seg
}

func buildOperationSignature(ownerKey, name string, params []vpclient.Parameter, resolveType func(string) string) string {
	paramTypes := make([]string, 0, len(params))
	for _, p := range params {
		t := normalizeSentinelScalar(p.Type)
		if t == "" && p.TypeElementID != "" && resolveType != nil {
			t = resolveType(p.TypeElementID)
		}
		paramTypes = append(paramTypes, escapeKeySegment(t))
	}
	return fmt.Sprintf("%s/Operation:%s(%s)", ownerKey, escapeKeySegment(normalizeScalar(name)), strings.Join(paramTypes, ","))
}

func buildDiagramKeyMap(wire *vpclient.SnapshotWire, elemKeys map[string]string) map[string]string {
	type diagEntry struct {
		idx     int
		id      string
		baseKey string
		sig     string
	}
	entries := make([]diagEntry, 0, len(wire.Diagrams))
	for i, d := range wire.Diagrams {
		dType := normalizeScalar(d.DiagramType)
		dName := normalizeScalar(d.Name)
		nodeSigs := make([]string, 0, len(d.Nodes))
		for _, n := range d.Nodes {
			ek := ""
			if n.ElementID != "" {
				if k, ok := elemKeys[n.ElementID]; ok {
					ek = k
				} else {
					ek = DanglingRef
				}
			}
			nodeSigs = append(nodeSigs, normalizeScalar(n.ShapeType)+":"+ek)
		}
		sort.Strings(nodeSigs)
		edgeSigs := make([]string, 0, len(d.Edges))
		for _, e := range d.Edges {
			edgeSigs = append(edgeSigs, normalizeScalar(e.ModelType)+":"+normalizeScalar(e.Name))
		}
		sort.Strings(edgeSigs)
		sig := shortHash(dType, dName, normalizeScalar(d.ArtifactRef), strings.Join(nodeSigs, ","), strings.Join(edgeSigs, ","))
		var base string
		if dName != "" {
			base = escapeKeySegment(dType) + ":" + escapeKeySegment(dName)
		} else {
			base = escapeKeySegment(dType) + ":~fp(" + sig + ")"
		}
		entries = append(entries, diagEntry{idx: i, id: d.ID, baseKey: base, sig: sig})
	}

	groups := make(map[string][]diagEntry, len(entries))
	for _, e := range entries {
		groups[e.baseKey] = append(groups[e.baseKey], e)
	}
	out := make(map[string]string, len(entries))
	for base, grp := range groups {
		if len(grp) == 1 {
			out[grp[0].id] = base
			continue
		}
		sort.Slice(grp, func(i, j int) bool {
			if grp[i].sig != grp[j].sig {
				return grp[i].sig < grp[j].sig
			}
			return grp[i].id < grp[j].id
		})
		for k, e := range grp {
			out[e.id] = fmt.Sprintf("%s#%d", base, k+1)
		}
	}
	return out
}

// buildReferencedDiagramKeyMap resolves semantic keys for diagram-scoped wire.ReferencedDiagrams
// without adding them to canonical Snapshot.Diagrams. Entries with a unique non-empty
// (diagramType, name) across wire.Diagrams ∪ wire.ReferencedDiagrams resolve to
// DiagramType:Name; malformed, unnamed, or ambiguous entries are recorded in ambiguous so callers
// emit a clear warning and fall back to ~dangling instead of emitting ":Name" or guessing #k.
func buildReferencedDiagramKeyMap(wire *vpclient.SnapshotWire) (map[string]string, map[string]string) {
	if normalizeScalar(wire.Scope.Kind) != "diagram" || len(wire.ReferencedDiagrams) == 0 {
		return nil, nil
	}
	type typeName struct {
		dType string
		dName string
	}
	counts := make(map[typeName]int, len(wire.Diagrams)+len(wire.ReferencedDiagrams))
	for _, d := range wire.Diagrams {
		counts[typeName{normalizeScalar(d.DiagramType), normalizeScalar(d.Name)}]++
	}
	for _, rd := range wire.ReferencedDiagrams {
		counts[typeName{normalizeScalar(rd.DiagramType), normalizeScalar(rd.Name)}]++
	}

	resolved := make(map[string]string, len(wire.ReferencedDiagrams))
	ambiguous := make(map[string]string)
	for _, rd := range wire.ReferencedDiagrams {
		if rd.ID == "" {
			continue
		}
		dType := normalizeScalar(rd.DiagramType)
		dName := normalizeScalar(rd.Name)
		if dType == "" {
			ambiguous[rd.ID] = fmt.Sprintf("malformed referenced diagram %q (empty diagramType)", rd.ID)
			continue
		}
		if dName == "" {
			ambiguous[rd.ID] = fmt.Sprintf("unnamed referenced diagram %q (%s)", rd.ID, dType)
			continue
		}
		if c := counts[typeName{dType, dName}]; c > 1 {
			ambiguous[rd.ID] = fmt.Sprintf("ambiguous referenced diagram %q (%s:%s appears %d times)", rd.ID, dType, dName, c)
			continue
		}
		resolved[rd.ID] = escapeKeySegment(dType) + ":" + escapeKeySegment(dName)
	}
	return resolved, ambiguous
}

func elementSubKindDescriptor(el vpclient.SnapshotElement, peerLabel func(string) string) string {
	var parts []string
	if el.Bpmn != nil {
		b := el.Bpmn
		if k := normalizeSentinelScalar(b.ElementKind); k != "" {
			parts = append(parts, "bpmn="+k)
		}
		if k := normalizeSentinelScalar(b.TaskType); k != "" {
			parts = append(parts, "task="+k)
		}
		if k := normalizeSentinelScalar(b.SubProcessType); k != "" {
			parts = append(parts, "sub="+k)
		}
		if k := normalizeSentinelScalar(b.LoopType); k != "" {
			parts = append(parts, "loop="+k)
		}
		if ep := normalizeSentinelScalar(b.EventPosition); ep != "" {
			parts = append(parts, "pos="+ep)
		}
		if et := normalizeSentinelScalar(b.EventTrigger); et != "" {
			parts = append(parts, "trig="+et)
		}
		if b.Interrupting != nil {
			parts = append(parts, fmt.Sprintf("intr=%t", *b.Interrupting))
		}
		if b.Throwing != nil {
			parts = append(parts, fmt.Sprintf("throw=%t", *b.Throwing))
		}
		if b.AttachedToID != "" {
			parts = append(parts, "attachedTo="+peerLabel(b.AttachedToID))
		}
		if b.CalledElementID != "" {
			parts = append(parts, "calls="+peerLabel(b.CalledElementID))
		} else if ce := normalizeScalar(b.CalledElementName); ce != "" {
			parts = append(parts, "callsName="+ce)
		}
		if gt := normalizeSentinelScalar(b.GatewayType); gt != "" {
			parts = append(parts, "gw="+gt)
		}
		if gd := normalizeSentinelScalar(b.GatewayDirection); gd != "" {
			parts = append(parts, "gwDir="+gd)
		}
		if boolVal(b.AdHoc) {
			parts = append(parts, "adHoc=true")
		}
		if boolVal(b.TriggeredByEvent) {
			parts = append(parts, "eventSub=true")
		}
		if boolVal(b.IsTransaction) {
			parts = append(parts, "tx=true")
		}
		if boolVal(b.IsForCompensation) {
			parts = append(parts, "comp=true")
		}
		if boolVal(b.MultiInstance) {
			parts = append(parts, "mi=true")
		}
	}
	if el.StateMachine != nil {
		sm := el.StateMachine
		if pk := normalizeSentinelScalar(sm.PseudoStateKind); pk != "" {
			parts = append(parts, "ps="+pk)
		}
		if e := normalizeScalar(sm.Entry); e != "" {
			parts = append(parts, "entry="+e)
		}
		if d := normalizeScalar(sm.DoActivity); d != "" {
			parts = append(parts, "do="+d)
		}
		if x := normalizeScalar(sm.Exit); x != "" {
			parts = append(parts, "exit="+x)
		}
		if boolVal(sm.IsComposite) {
			parts = append(parts, "composite=true")
		}
	}
	if el.ClassifierID != "" {
		parts = append(parts, "classifier="+peerLabel(el.ClassifierID))
	}
	if el.CombinedFragment != nil {
		cf := el.CombinedFragment
		if op := normalizeSentinelScalar(cf.Operator); op != "" {
			parts = append(parts, "op="+op)
		}
		if len(cf.Operands) > 0 {
			ops := make([]string, 0, len(cf.Operands))
			for _, o := range cf.Operands {
				ops = append(ops, normalizeScalar(o.Name)+":"+normalizeScalar(o.Guard))
			}
			parts = append(parts, "operands=["+strings.Join(ops, "|")+"]")
		}
		if len(cf.CoveredLifelineIDs) > 0 {
			cov := make([]string, 0, len(cf.CoveredLifelineIDs))
			for _, cid := range cf.CoveredLifelineIDs {
				cov = append(cov, peerLabel(cid))
			}
			sort.Strings(cov)
			parts = append(parts, "covered=["+strings.Join(cov, ",")+"]")
		}
	}
	if el.Activity != nil {
		if g := normalizeScalar(el.Activity.Guard); g != "" {
			parts = append(parts, "guard="+g)
		}
		if el.Activity.RepresentsID != "" {
			parts = append(parts, "rep="+peerLabel(el.Activity.RepresentsID))
		}
	}
	if el.Component != nil {
		c := el.Component
		if boolVal(c.IsService) {
			parts = append(parts, "svc=true")
		}
		if boolVal(c.IsBehavior) {
			parts = append(parts, "beh=true")
		}
		if boolVal(c.IsConjugated) {
			parts = append(parts, "conj=true")
		}
		if boolVal(c.IndirectlyInstantiated) {
			parts = append(parts, "ind=true")
		}
		if tn := normalizeScalar(c.TypeName); tn != "" {
			parts = append(parts, "type="+tn)
		}
		if m := normalizeSentinelScalar(c.Multiplicity); m != "" {
			parts = append(parts, "mult="+m)
		}
	}
	if el.Deployment != nil {
		d := el.Deployment
		if boolVal(d.IsActive) {
			parts = append(parts, "active=true")
		}
		if fn := normalizeScalar(d.FileName); fn != "" {
			parts = append(parts, "file="+fn)
		}
	}
	if el.Requirement != nil {
		if rid := normalizeScalar(el.Requirement.RequirementID); rid != "" {
			parts = append(parts, "reqId="+rid)
		}
	}
	if el.Classifier != nil {
		c := el.Classifier
		if v := normalizeSentinelScalar(c.Visibility); v != "" {
			parts = append(parts, "vis="+v)
		}
		if boolVal(c.IsAbstract) {
			parts = append(parts, "abs=true")
		}
		if boolVal(c.IsLeaf) {
			parts = append(parts, "leaf=true")
		}
		if boolVal(c.IsActive) {
			parts = append(parts, "active=true")
		}
		if len(c.EnumerationLiterals) > 0 {
			lits := make([]string, len(c.EnumerationLiterals))
			for i, l := range c.EnumerationLiterals {
				lits[i] = normalizeScalar(l)
			}
			parts = append(parts, "lits=["+strings.Join(lits, ",")+"]")
		}
	}
	if len(el.Attributes) > 0 {
		as := make([]string, 0, len(el.Attributes))
		for _, a := range el.Attributes {
			as = append(as, normalizeScalar(a.Name)+":"+normalizeSentinelScalar(a.Type))
		}
		sort.Strings(as)
		parts = append(parts, "attrs=["+strings.Join(as, ",")+"]")
	}
	if len(el.Operations) > 0 {
		os := make([]string, 0, len(el.Operations))
		for _, o := range el.Operations {
			ps := make([]string, 0, len(o.Parameters))
			for _, p := range o.Parameters {
				ps = append(ps, normalizeSentinelScalar(p.Type))
			}
			os = append(os, normalizeScalar(o.Name)+"("+strings.Join(ps, ",")+"):"+normalizeSentinelScalar(o.ReturnType))
		}
		sort.Strings(os)
		parts = append(parts, "ops=["+strings.Join(os, ",")+"]")
	}
	return strings.Join(parts, ";")
}

func relationshipQualifierDescriptor(rel vpclient.SnapshotRelationship) string {
	var parts []string
	if rel.Bpmn != nil {
		if ct := normalizeSentinelScalar(rel.Bpmn.ConditionType); ct != "" {
			parts = append(parts, "condType="+ct)
		}
		if ce := normalizeScalar(rel.Bpmn.ConditionExpression); ce != "" {
			parts = append(parts, "condExpr="+ce)
		}
		if boolVal(rel.Bpmn.IsDefault) {
			parts = append(parts, "default=true")
		}
		if mn := normalizeScalar(rel.Bpmn.MessageName); mn != "" {
			parts = append(parts, "msg="+mn)
		}
	}
	if rel.Activity != nil {
		if g := normalizeScalar(rel.Activity.Guard); g != "" {
			parts = append(parts, "guard="+g)
		}
	}
	if rel.StateMachine != nil {
		if t := normalizeScalar(rel.StateMachine.Trigger); t != "" {
			parts = append(parts, "trig="+t)
		}
		if g := normalizeScalar(rel.StateMachine.Guard); g != "" {
			parts = append(parts, "guard="+g)
		}
		if e := normalizeScalar(rel.StateMachine.Effect); e != "" {
			parts = append(parts, "eff="+e)
		}
		if k := normalizeSentinelScalar(rel.StateMachine.Kind); k != "" {
			parts = append(parts, "kind="+k)
		}
	}
	if rel.Message != nil {
		if mk := normalizeSentinelScalar(rel.Message.MessageKind); mk != "" {
			parts = append(parts, "mk="+mk)
		}
		if sq := normalizeScalar(rel.Message.SequenceNumber); sq != "" {
			parts = append(parts, "seq="+sq)
		}
		if g := normalizeScalar(rel.Message.Guard); g != "" {
			parts = append(parts, "guard="+g)
		}
		if on := normalizeScalar(rel.Message.OperationName); on != "" {
			parts = append(parts, "op="+on)
		}
	}
	if rel.Extend != nil {
		if c := normalizeScalar(rel.Extend.Condition); c != "" {
			parts = append(parts, "cond="+c)
		}
		if ep := normalizeScalar(rel.Extend.ExtensionPointName); ep != "" {
			parts = append(parts, "ep="+ep)
		}
	}
	if boolVal(rel.IsDerived) {
		parts = append(parts, "derived=true")
	}
	if rel.FromEnd != nil {
		parts = append(parts, "from={"+formatAssocEndSig(rel.FromEnd)+"}")
	}
	if rel.ToEnd != nil {
		parts = append(parts, "to={"+formatAssocEndSig(rel.ToEnd)+"}")
	}
	if rel.Component != nil {
		if k := normalizeSentinelScalar(rel.Component.Kind); k != "" {
			parts = append(parts, "compKind="+k)
		}
	}
	if rel.Deployment != nil && boolVal(rel.Deployment.IsManifestation) {
		parts = append(parts, "manifest=true")
	}
	return strings.Join(parts, ";")
}

func formatAssocEndSig(end *vpclient.SnapshotAssociationEnd) string {
	var p []string
	if n := normalizeScalar(end.Name); n != "" {
		p = append(p, "n="+n)
	}
	if m := normalizeSentinelScalar(end.Multiplicity); m != "" {
		p = append(p, "m="+m)
	}
	if a := normalizeSentinelScalar(end.AggregationKind); a != "" {
		p = append(p, "a="+a)
	}
	if end.Navigable != nil {
		p = append(p, fmt.Sprintf("nav=%t", *end.Navigable))
	}
	if v := normalizeSentinelScalar(end.Visibility); v != "" {
		p = append(p, "v="+v)
	}
	if boolVal(end.IsLeaf) {
		p = append(p, "leaf=true")
	}
	return strings.Join(p, ",")
}

// buildElementKeyMap computes order-independent, ID-independent semantic keys
// for all elements using scoped paths for named elements and 2-round WL-style
// structural fingerprinting (F0 -> F1 -> F2) for anonymous elements and tie-breaks.
func buildElementKeyMap(wire *vpclient.SnapshotWire) map[string]string {
	n := len(wire.Elements)
	elemByID := make(map[string]vpclient.SnapshotElement, n)
	for _, el := range wire.Elements {
		elemByID[el.ID] = el
	}

	// Preliminary local label (order-independent, ID-free) used inside F0/F1 peer labels.
	prelimPath := func(id string) string {
		if id == "" {
			return ""
		}
		if _, ok := elemByID[id]; !ok {
			return DanglingRef
		}
		var segs []string
		visited := make(map[string]bool)
		cur := id
		for cur != "" && !visited[cur] {
			visited[cur] = true
			el, ok := elemByID[cur]
			if !ok {
				segs = append(segs, DanglingRef)
				break
			}
			mt := normalizeScalar(el.ModelType)
			nm := normalizeScalar(el.Name)
			seg := escapeKeySegment(mt) + ":" + escapeKeySegment(nm)
			if nm == "" {
				seg = escapeKeySegment(mt) + ":~anon"
			}
			if mt == "Requirement" && el.Requirement != nil {
				if rid := normalizeScalar(el.Requirement.RequirementID); rid != "" {
					seg += "[reqId=" + escapeKeySegment(rid) + "]"
				}
			}
			segs = append(segs, seg)
			cur = el.ParentID
		}
		for i, j := 0, len(segs)-1; i < j; i, j = i+1, j-1 {
			segs[i], segs[j] = segs[j], segs[i]
		}
		return strings.Join(segs, "/")
	}

	// Round 0: F0 intrinsic signature.
	f0 := make(map[string]string, n)
	for _, el := range wire.Elements {
		sts := normalizeSortedStrings(el.Stereotypes)
		parentPrelim := ""
		if el.ParentID != "" {
			parentPrelim = prelimPath(el.ParentID)
		}
		desc := elementSubKindDescriptor(el, prelimPath)
		f0[el.ID] = shortHash(
			parentPrelim,
			normalizeScalar(el.ModelType),
			normalizeScalar(el.Name),
			strings.Join(sts, ","),
			desc,
		)
	}

	// Build 1-hop incident edge multisets from wire.Relationships.
	incoming := make(map[string][]string, n)
	outgoing := make(map[string][]string, n)
	inPeers := make(map[string][]string, n)
	outPeers := make(map[string][]string, n)

	peerF0Label := func(id string) string {
		if id == "" {
			return ""
		}
		el, ok := elemByID[id]
		if !ok {
			return DanglingRef
		}
		if nm := normalizeScalar(el.Name); nm != "" {
			return escapeKeySegment(normalizeScalar(el.ModelType)) + ":" + escapeKeySegment(nm) + "(" + f0[id] + ")"
		}
		return escapeKeySegment(normalizeScalar(el.ModelType)) + ":~fp0(" + f0[id] + ")"
	}

	for _, rel := range wire.Relationships {
		mt := normalizeScalar(rel.ModelType)
		nm := normalizeScalar(rel.Name)
		q := relationshipQualifierDescriptor(rel)
		sts := strings.Join(normalizeSortedStrings(rel.Stereotypes), ",")
		if rel.SourceID != "" {
			if _, ok := elemByID[rel.SourceID]; ok {
				outgoing[rel.SourceID] = append(outgoing[rel.SourceID], mt+"|"+peerF0Label(rel.TargetID)+"|"+nm+"|"+q+"|"+sts)
				if _, okT := elemByID[rel.TargetID]; okT {
					outPeers[rel.SourceID] = append(outPeers[rel.SourceID], rel.TargetID)
				}
			}
		}
		if rel.TargetID != "" {
			if _, ok := elemByID[rel.TargetID]; ok {
				incoming[rel.TargetID] = append(incoming[rel.TargetID], mt+"|"+peerF0Label(rel.SourceID)+"|"+nm+"|"+q+"|"+sts)
				if _, okS := elemByID[rel.SourceID]; okS {
					inPeers[rel.TargetID] = append(inPeers[rel.TargetID], rel.SourceID)
				}
			}
		}
	}

	// Round 1: F1 = hash(F0, sorted incoming, sorted outgoing).
	f1 := make(map[string]string, n)
	for _, el := range wire.Elements {
		in := incoming[el.ID]
		out := outgoing[el.ID]
		sort.Strings(in)
		sort.Strings(out)
		f1[el.ID] = shortHash(f0[el.ID], "in="+strings.Join(in, ";"), "out="+strings.Join(out, ";"))
	}

	// Round 2: F2 = hash(F1, sorted peer F1s).
	f2 := make(map[string]string, n)
	for _, el := range wire.Elements {
		inF1 := make([]string, 0, len(inPeers[el.ID]))
		for _, pid := range inPeers[el.ID] {
			inF1 = append(inF1, f1[pid])
		}
		outF1 := make([]string, 0, len(outPeers[el.ID]))
		for _, pid := range outPeers[el.ID] {
			outF1 = append(outF1, f1[pid])
		}
		sort.Strings(inF1)
		sort.Strings(outF1)
		f2[el.ID] = shortHash(f1[el.ID], "in2="+strings.Join(inF1, ","), "out2="+strings.Join(outF1, ","))
	}

	// Compute element depth (safe against cycles) and parent->children index for bottom-up subtree tie-breaking.
	depth := make(map[string]int, n)
	childrenByParent := make(map[string][]string, n)
	for _, el := range wire.Elements {
		if el.ParentID != "" {
			if _, okP := elemByID[el.ParentID]; okP {
				childrenByParent[el.ParentID] = append(childrenByParent[el.ParentID], el.ID)
			}
		}
	}
	var calcDepth func(id string, stack map[string]bool) int
	calcDepth = func(id string, stack map[string]bool) int {
		if d, ok := depth[id]; ok {
			return d
		}
		el, ok := elemByID[id]
		if !ok || el.ParentID == "" || stack[id] {
			depth[id] = 0
			return 0
		}
		if _, okP := elemByID[el.ParentID]; !okP {
			depth[id] = 1
			return 1
		}
		stack[id] = true
		d := calcDepth(el.ParentID, stack) + 1
		delete(stack, id)
		depth[id] = d
		return d
	}
	byDepth := make(map[int][]vpclient.SnapshotElement)
	maxDepth := 0
	for _, el := range wire.Elements {
		d := calcDepth(el.ID, make(map[string]bool))
		byDepth[d] = append(byDepth[d], el)
		if d > maxDepth {
			maxDepth = d
		}
	}

	// ID-free diagram labels for SubDiagramIDs tie-breaking.
	diagLabelByID := make(map[string]string, len(wire.Diagrams)+len(wire.ReferencedDiagrams))
	for _, d := range wire.Diagrams {
		diagLabelByID[d.ID] = normalizeScalar(d.DiagramType) + ":" + normalizeScalar(d.Name)
	}
	if normalizeScalar(wire.Scope.Kind) == "diagram" {
		for _, rd := range wire.ReferencedDiagrams {
			if _, exists := diagLabelByID[rd.ID]; !exists {
				diagLabelByID[rd.ID] = normalizeScalar(rd.DiagramType) + ":" + normalizeScalar(rd.Name)
			}
		}
	}

	// Secondary geometry/ID-free content hash for deterministic tie-breaking,
	// including all remaining intrinsic fields and a bottom-up child-subtree signature.
	contentTieBase := make(map[string]string, n)
	for _, el := range wire.Elements {
		var subDiagSig string
		if len(el.SubDiagramIDs) > 0 {
			subLabels := make([]string, 0, len(el.SubDiagramIDs))
			for _, sid := range el.SubDiagramIDs {
				if sid == "" {
					continue
				}
				if lbl, ok := diagLabelByID[sid]; ok {
					subLabels = append(subLabels, lbl)
				} else {
					subLabels = append(subLabels, DanglingRef)
				}
			}
			sort.Strings(subLabels)
			subDiagSig = fmt.Sprintf("subDiags[%d]=%s", len(subLabels), strings.Join(subLabels, ","))
		}
		var reqSig string
		if el.Requirement != nil {
			r := el.Requirement
			reqSig = strings.Join([]string{
				normalizeMultiline(r.Text),
				normalizeScalar(r.Source),
				normalizeSentinelScalar(r.Kind),
				normalizeSentinelScalar(r.VerifyMethod),
				normalizeSentinelScalar(r.Risk),
				prelimPath(r.ParentRequirementID),
			}, "|")
		}
		var tcSig string
		if el.TestCase != nil {
			tc := el.TestCase
			tcSig = strings.Join([]string{
				prelimPath(tc.ModelID),
				normalizeScalar(tc.ModelName),
				testCaseStepsTieSig(tc.Steps),
			}, "|")
		}
		var depSig string
		if el.Deployment != nil {
			dep := el.Deployment
			depSig = strings.Join([]string{
				normalizeScalar(dep.DeploymentLocation),
				normalizeScalar(dep.ExecutionLocation),
				fmt.Sprintf("manifest=%t", boolVal(dep.IsManifestation)),
			}, "|")
		}
		contentTieBase[el.ID] = shortHash(
			f2[el.ID],
			normalizeMultiline(el.Documentation),
			taggedValuesTieSig(el.TaggedValues, prelimPath),
			subDiagSig,
			reqSig,
			tcSig,
			depSig,
		)
	}
	contentTie := make(map[string]string, n)
	for d := maxDepth; d >= 0; d-- {
		for _, el := range byDepth[d] {
			kids := childrenByParent[el.ID]
			if len(kids) == 0 {
				contentTie[el.ID] = contentTieBase[el.ID]
				continue
			}
			childSigs := make([]string, 0, len(kids))
			for _, cid := range kids {
				childSigs = append(childSigs, contentTie[cid])
			}
			sort.Strings(childSigs)
			contentTie[el.ID] = shortHash(contentTieBase[el.ID], "children="+strings.Join(childSigs, ","))
		}
	}

	// Assign finalized keys level by level (parents before children).
	finalKey := make(map[string]string, n)
	for d := 0; d <= maxDepth; d++ {
		level := byDepth[d]
		type candidate struct {
			el      vpclient.SnapshotElement
			baseKey string
			isAnon  bool
		}
		groups := make(map[string][]candidate, len(level))
		for _, el := range level {
			var parentKey string
			if el.ParentID != "" {
				if pk, ok := finalKey[el.ParentID]; ok {
					parentKey = pk
				} else {
					parentKey = DanglingRef
				}
			}
			mt := normalizeScalar(el.ModelType)
			nm := normalizeScalar(el.Name)
			isAnon := nm == ""
			var seg string
			if isAnon {
				seg = escapeKeySegment(mt) + ":~fp(" + f1[el.ID] + ")"
			} else {
				seg = escapeKeySegment(mt) + ":" + escapeKeySegment(nm)
				if mt == "Requirement" && el.Requirement != nil {
					if rid := normalizeScalar(el.Requirement.RequirementID); rid != "" {
						seg += "[reqId=" + escapeKeySegment(rid) + "]"
					}
				}
			}
			bk := joinKey(parentKey, seg)
			groups[bk] = append(groups[bk], candidate{el: el, baseKey: bk, isAnon: isAnon})
		}

		// Resolve collisions within this level.
		baseKeys := make([]string, 0, len(groups))
		for bk := range groups {
			baseKeys = append(baseKeys, bk)
		}
		sort.Strings(baseKeys)
		for _, bk := range baseKeys {
			grp := groups[bk]
			if len(grp) == 1 {
				finalKey[grp[0].el.ID] = bk
				continue
			}
			// For anonymous F1 collisions, refine using F2 first.
			if grp[0].isAnon {
				subGroups := make(map[string][]candidate, len(grp))
				for _, c := range grp {
					var parentKey string
					if c.el.ParentID != "" {
						if pk, ok := finalKey[c.el.ParentID]; ok {
							parentKey = pk
						} else {
							parentKey = DanglingRef
						}
					}
					refined := joinKey(parentKey, escapeKeySegment(normalizeScalar(c.el.ModelType))+":~fp("+f2[c.el.ID]+")")
					subGroups[refined] = append(subGroups[refined], c)
				}
				subKeys := make([]string, 0, len(subGroups))
				for sk := range subGroups {
					subKeys = append(subKeys, sk)
				}
				sort.Strings(subKeys)
				for _, sk := range subKeys {
					sg := subGroups[sk]
					if len(sg) == 1 {
						finalKey[sg[0].el.ID] = sk
						continue
					}
					sort.Slice(sg, func(i, j int) bool {
						ci, cj := contentTie[sg[i].el.ID], contentTie[sg[j].el.ID]
						if ci != cj {
							return ci < cj
						}
						return sg[i].el.ID < sg[j].el.ID
					})
					for k, c := range sg {
						finalKey[c.el.ID] = fmt.Sprintf("%s#%d", sk, k+1)
					}
				}
				continue
			}

			// Duplicate named siblings: sort by (F1, F2, contentTie) and assign #1..#k.
			sort.Slice(grp, func(i, j int) bool {
				fi, fj := f1[grp[i].el.ID], f1[grp[j].el.ID]
				if fi != fj {
					return fi < fj
				}
				f2i, f2j := f2[grp[i].el.ID], f2[grp[j].el.ID]
				if f2i != f2j {
					return f2i < f2j
				}
				ci, cj := contentTie[grp[i].el.ID], contentTie[grp[j].el.ID]
				if ci != cj {
					return ci < cj
				}
				return grp[i].el.ID < grp[j].el.ID
			})
			for k, c := range grp {
				finalKey[c.el.ID] = fmt.Sprintf("%s#%d", bk, k+1)
			}
		}
	}
	return finalKey
}

func taggedValuesTieSig(tvs []vpclient.TaggedValue, peerLabel func(string) string) string {
	if len(tvs) == 0 {
		return ""
	}
	parts := make([]string, 0, len(tvs))
	for _, tv := range tvs {
		tk := ""
		if tv.ValueElementID != "" {
			tk = peerLabel(tv.ValueElementID)
		}
		parts = append(parts, normalizeScalar(tv.Name)+"="+normalizeScalar(tv.Type)+":"+normalizeScalar(tv.Value)+":"+tk)
	}
	sort.Strings(parts)
	return strings.Join(parts, ";")
}

func testCaseStepsTieSig(steps []vpclient.TestCaseStep) string {
	if len(steps) == 0 {
		return ""
	}
	parts := make([]string, len(steps))
	for i, s := range steps {
		parts[i] = normalizeScalar(s.Name) + ":" + normalizeMultiline(s.Procedure) + ":" + normalizeMultiline(s.ExpectedResults) + "[" + testCaseStepsTieSig(s.Steps) + "]"
	}
	return strings.Join(parts, ";")
}

// buildDiagramNodeKeyMap assigns deterministic, ID-independent nodeKeys for all shapes
// on a single diagram, including the unified Activation rule:
// (ownerLifelineOrActorNodeKey, "Activation", firstIncidentMessageIndex).
func buildDiagramNodeKeyMap(diag vpclient.SnapshotDiagram, elemKeys map[string]string) map[string]string {
	nodeByID := make(map[string]vpclient.SnapshotDiagramNode, len(diag.Nodes))
	for _, n := range diag.Nodes {
		nodeByID[n.NodeID] = n
	}

	// Minimum incident sequenceIndex per node (for unified Activation keying).
	minSeq := make(map[string]int)
	incidentEdgeSigs := make(map[string][]string)
	for _, e := range diag.Edges {
		esig := normalizeScalar(e.ModelType) + ":" + normalizeScalar(e.Name)
		if e.SequenceIndex != nil {
			idx := *e.SequenceIndex
			if prev, ok := minSeq[e.SourceNodeID]; !ok || idx < prev {
				minSeq[e.SourceNodeID] = idx
			}
			if prev, ok := minSeq[e.TargetNodeID]; !ok || idx < prev {
				minSeq[e.TargetNodeID] = idx
			}
			esig = fmt.Sprintf("%s@%d", esig, idx)
		}
		if e.SourceNodeID != "" {
			incidentEdgeSigs[e.SourceNodeID] = append(incidentEdgeSigs[e.SourceNodeID], "out:"+esig)
		}
		if e.TargetNodeID != "" {
			incidentEdgeSigs[e.TargetNodeID] = append(incidentEdgeSigs[e.TargetNodeID], "in:"+esig)
		}
	}
	nodeEdgeHash := func(nodeID string) string {
		sigs := incidentEdgeSigs[nodeID]
		sort.Strings(sigs)
		return shortHash(strings.Join(sigs, ";"))
	}

	// Resolve non-Activation nodes first (top-down by parent depth).
	finalKey := make(map[string]string, len(diag.Nodes))

	var resolveNonActivation func(n vpclient.SnapshotDiagramNode, visited map[string]bool) string
	resolveNonActivation = func(n vpclient.SnapshotDiagramNode, visited map[string]bool) string {
		if k, ok := finalKey[n.NodeID]; ok {
			return k
		}
		if visited[n.NodeID] {
			return escapeKeySegment(normalizeScalar(n.ShapeType)) + ":~fp(" + nodeEdgeHash(n.NodeID) + ")"
		}
		visited[n.NodeID] = true
		if n.ElementID != "" {
			if ek, ok := elemKeys[n.ElementID]; ok {
				return ek
			}
			return DanglingRef
		}
		parentKey := ""
		if n.ParentNodeID != "" {
			if p, ok := nodeByID[n.ParentNodeID]; ok && p.ShapeType != "Activation" {
				parentKey = resolveNonActivation(p, visited)
			}
		}
		return joinKey(parentKey, escapeKeySegment(normalizeScalar(n.ShapeType))+":~fp("+nodeEdgeHash(n.NodeID)+")")
	}

	// Phase 1: Assign base keys to non-Activation nodes and disambiguate collisions.
	nonActGroups := make(map[string][]vpclient.SnapshotDiagramNode)
	for _, n := range diag.Nodes {
		if normalizeScalar(n.ShapeType) == "Activation" {
			continue
		}
		base := resolveNonActivation(n, make(map[string]bool))
		nonActGroups[base] = append(nonActGroups[base], n)
	}
	nonActBases := make([]string, 0, len(nonActGroups))
	for b := range nonActGroups {
		nonActBases = append(nonActBases, b)
	}
	sort.Strings(nonActBases)
	for _, base := range nonActBases {
		grp := nonActGroups[base]
		if len(grp) == 1 {
			finalKey[grp[0].NodeID] = base
			continue
		}
		parentTieKey := func(parentID string) string {
			if parentID == "" {
				return ""
			}
			if p, ok := nodeByID[parentID]; ok && normalizeScalar(p.ShapeType) != "Activation" {
				return resolveNonActivation(p, make(map[string]bool))
			}
			return DanglingRef
		}
		sort.Slice(grp, func(i, j int) bool {
			hi, hj := nodeEdgeHash(grp[i].NodeID), nodeEdgeHash(grp[j].NodeID)
			if hi != hj {
				return hi < hj
			}
			si, sj := normalizeScalar(grp[i].ShapeType), normalizeScalar(grp[j].ShapeType)
			if si != sj {
				return si < sj
			}
			bbi, bbj := boolVal(grp[i].BlackBox), boolVal(grp[j].BlackBox)
			if bbi != bbj {
				return !bbi && bbj
			}
			ci, cj := boolVal(grp[i].Collapsed), boolVal(grp[j].Collapsed)
			if ci != cj {
				return !ci && cj
			}
			pi, pj := parentTieKey(grp[i].ParentNodeID), parentTieKey(grp[j].ParentNodeID)
			if pi != pj {
				return pi < pj
			}
			return grp[i].NodeID < grp[j].NodeID
		})
		for k, n := range grp {
			finalKey[n.NodeID] = fmt.Sprintf("%s#%d", base, k+1)
		}
	}

	// Phase 2: Unified Activation keying rule.
	// Walks up ParentNodeID until finding the owning non-Activation lifeline/actor node.
	ownerNodeKey := func(nodeID string) string {
		visited := make(map[string]bool)
		cur := nodeID
		for cur != "" && !visited[cur] {
			visited[cur] = true
			n, ok := nodeByID[cur]
			if !ok {
				return DanglingRef
			}
			if normalizeScalar(n.ShapeType) != "Activation" {
				if k, okK := finalKey[n.NodeID]; okK {
					return k
				}
				return DanglingRef
			}
			cur = n.ParentNodeID
		}
		return ""
	}

	actGroups := make(map[string][]vpclient.SnapshotDiagramNode)
	for _, n := range diag.Nodes {
		if normalizeScalar(n.ShapeType) != "Activation" {
			continue
		}
		ownerKey := ownerNodeKey(n.ParentNodeID)
		var seg string
		if idx, ok := minSeq[n.NodeID]; ok {
			seg = fmt.Sprintf("Activation:%d", idx)
		} else {
			seg = "Activation:none"
		}
		base := joinKey(ownerKey, seg)
		actGroups[base] = append(actGroups[base], n)
	}
	actBases := make([]string, 0, len(actGroups))
	for b := range actGroups {
		actBases = append(actBases, b)
	}
	sort.Strings(actBases)
	for _, base := range actBases {
		grp := actGroups[base]
		if len(grp) == 1 && !strings.HasSuffix(base, "Activation:none") {
			finalKey[grp[0].NodeID] = base
			continue
		}
		sort.Slice(grp, func(i, j int) bool {
			hi, hj := nodeEdgeHash(grp[i].NodeID), nodeEdgeHash(grp[j].NodeID)
			if hi != hj {
				return hi < hj
			}
			return grp[i].NodeID < grp[j].NodeID
		})
		for k, n := range grp {
			if len(grp) == 1 {
				finalKey[n.NodeID] = base
			} else {
				finalKey[n.NodeID] = fmt.Sprintf("%s#%d", base, k+1)
			}
		}
	}

	return finalKey
}

func buildRelationshipBaseKey(rel Relationship, qualSig string) string {
	sts := strings.Join(rel.Stereotypes, ",")
	return fmt.Sprintf("%s|%s|%s|%s|%s|%s",
		escapeKeySegment(rel.ModelType),
		rel.SourceKey,
		rel.TargetKey,
		escapeKeySegment(rel.Name),
		escapeKeySegment(qualSig),
		escapeKeySegment(sts),
	)
}
