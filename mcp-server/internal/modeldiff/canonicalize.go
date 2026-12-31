package modeldiff

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strings"
	"unicode"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// Canonicalize converts a raw vpclient.SnapshotWire (wireVersion: 1) into a deterministic
// canonical schemaVersion: 1 Snapshot. Unresolvable reference IDs do not return an error:
// they are rewritten to DanglingRef ("~dangling") and reported in CanonicalizeResult.Warnings.
func Canonicalize(wire *vpclient.SnapshotWire, opts CanonicalizeOptions) (CanonicalizeResult, error) {
	if wire == nil {
		return CanonicalizeResult{}, errors.New("snapshot wire payload is nil")
	}
	if wire.WireVersion != 1 {
		return CanonicalizeResult{}, fmt.Errorf("unsupported wireVersion %d (expected 1)", wire.WireVersion)
	}

	var warnings []string
	warn := func(path, kind, rawID string) {
		warnings = append(warnings, fmt.Sprintf("dangling %s reference %q at %s replaced with %s", kind, rawID, path, DanglingRef))
	}

	elemKeys := buildElementKeyMap(wire)
	diagKeys := buildDiagramKeyMap(wire, elemKeys)
	refDiagKeys, ambiguousRefDiags := buildReferencedDiagramKeyMap(wire)

	// Build operationKey map across all elements' operations.
	resolveElemKey := func(path, id string) string {
		if id == "" {
			return ""
		}
		if k, ok := elemKeys[id]; ok {
			return k
		}
		warn(path, "element", id)
		return DanglingRef
	}
	resolveDiagKey := func(path, id string) string {
		if id == "" {
			return ""
		}
		if k, ok := diagKeys[id]; ok {
			return k
		}
		warn(path, "diagram", id)
		return DanglingRef
	}
	resolveSubDiagramKey := func(path, id string) string {
		if id == "" {
			return ""
		}
		if k, ok := diagKeys[id]; ok {
			return k
		}
		if k, ok := refDiagKeys[id]; ok {
			return k
		}
		if reason, ok := ambiguousRefDiags[id]; ok {
			warnings = append(warnings, fmt.Sprintf("%s at %s replaced with %s", reason, path, DanglingRef))
			return DanglingRef
		}
		warn(path, "diagram", id)
		return DanglingRef
	}
	resolveTypeKeyQuiet := func(id string) string {
		if k, ok := elemKeys[id]; ok {
			return k
		}
		return ""
	}

	opKeys := make(map[string]string)
	for _, el := range wire.Elements {
		ownerKey := elemKeys[el.ID]
		for _, op := range el.Operations {
			if op.ID != "" {
				opKeys[op.ID] = buildOperationSignature(ownerKey, op.Name, op.Parameters, resolveTypeKeyQuiet)
			}
		}
	}
	resolveOpKey := func(path, id string) string {
		if id == "" {
			return ""
		}
		if k, ok := opKeys[id]; ok {
			return k
		}
		if k, ok := elemKeys[id]; ok {
			return k
		}
		warn(path, "operation", id)
		return DanglingRef
	}

	scope := Scope{
		Kind: normalizeScalar(wire.Scope.Kind),
	}
	if wire.Scope.RootDiagramID != "" {
		scope.RootDiagramKey = resolveDiagKey("$.scope.rootDiagramId", wire.Scope.RootDiagramID)
	}

	metadata := Metadata{
		ProjectName:   normalizeScalar(wire.Metadata.ProjectName),
		VpVersion:     normalizeScalar(wire.Metadata.VpVersion),
		PluginVersion: normalizeScalar(wire.Metadata.PluginVersion),
	}

	// Canonicalize elements.
	elements := make([]Element, 0, len(wire.Elements))
	for i, w := range wire.Elements {
		elPath := fmt.Sprintf("$.elements[%d]", i)
		el := Element{
			Key:           elemKeys[w.ID],
			ModelType:     normalizeScalar(w.ModelType),
			Name:          normalizeScalar(w.Name),
			ParentKey:     resolveElemKey(elPath+".parentId", w.ParentID),
			ClassifierKey: resolveElemKey(elPath+".classifierId", w.ClassifierID),
			Stereotypes:   normalizeSortedStrings(w.Stereotypes),
		}
		if !opts.StripIDs {
			el.VpID = w.ID
		}
		if !opts.IgnoreDocumentation {
			el.Documentation = normalizeMultiline(w.Documentation)
		}
		if !opts.IgnoreTaggedValues {
			el.TaggedValues = canonicalizeTaggedValues(w.TaggedValues, elPath+".taggedValues", resolveElemKey)
		}
		if len(w.SubDiagramIDs) > 0 {
			subKeys := make([]string, 0, len(w.SubDiagramIDs))
			for j, sid := range w.SubDiagramIDs {
				if sid == "" {
					continue
				}
				subKeys = append(subKeys, resolveSubDiagramKey(fmt.Sprintf("%s.subDiagramIds[%d]", elPath, j), sid))
			}
			el.SubDiagramKeys = dedupeAndSort(subKeys)
		}
		if w.Classifier != nil {
			el.Classifier = canonicalizeClassifier(w.Classifier)
		}
		if len(w.Attributes) > 0 {
			el.Attributes = canonicalizeAttributes(w.Attributes, elPath+".attributes", opts, resolveElemKey)
		}
		if len(w.Operations) > 0 {
			el.Operations = canonicalizeOperations(w.Operations, elPath+".operations", opts, resolveElemKey)
		}
		if w.CombinedFragment != nil {
			el.CombinedFragment = canonicalizeCombinedFragment(w.CombinedFragment, elPath+".combinedFragment", resolveElemKey)
		}
		if w.Bpmn != nil {
			el.Bpmn = canonicalizeBpmn(w.Bpmn, elPath+".bpmn", resolveElemKey, resolveTypeKeyQuiet)
		}
		if w.Activity != nil {
			el.Activity = canonicalizeActivity(w.Activity, elPath+".activity", resolveElemKey)
		}
		if w.StateMachine != nil {
			el.StateMachine = canonicalizeStateMachine(w.StateMachine)
		}
		if w.Component != nil {
			el.Component = canonicalizeComponent(w.Component, elPath+".component", resolveElemKey)
		}
		if w.Deployment != nil {
			el.Deployment = canonicalizeDeployment(w.Deployment)
		}
		if w.Requirement != nil {
			el.Requirement = canonicalizeRequirement(w.Requirement, elPath+".requirement", resolveElemKey)
		}
		if w.TestCase != nil {
			el.TestCase = canonicalizeTestCase(w.TestCase, elPath+".testCase", resolveElemKey)
		}
		elements = append(elements, el)
	}
	sortElements(elements)

	// Canonicalize relationships and assign semantic keys (+ #1..#k for parallel edges).
	type relEntry struct {
		rel      Relationship
		baseKey  string
		tieHash  string
		rawWireI int
	}
	relEntries := make([]relEntry, 0, len(wire.Relationships))
	for i, w := range wire.Relationships {
		rp := fmt.Sprintf("$.relationships[%d]", i)
		rel := Relationship{
			ModelType:   normalizeScalar(w.ModelType),
			Name:        normalizeScalar(w.Name),
			SourceKey:   resolveElemKey(rp+".sourceId", w.SourceID),
			TargetKey:   resolveElemKey(rp+".targetId", w.TargetID),
			Stereotypes: normalizeSortedStrings(w.Stereotypes),
			IsDerived:   boolVal(w.IsDerived),
		}
		if !opts.StripIDs && w.ID != "" {
			rel.VpID = w.ID
		}
		if !opts.IgnoreDocumentation {
			rel.Documentation = normalizeMultiline(w.Documentation)
		}
		if !opts.IgnoreTaggedValues {
			rel.TaggedValues = canonicalizeTaggedValues(w.TaggedValues, rp+".taggedValues", resolveElemKey)
		}
		if w.FromEnd != nil {
			rel.FromEnd = canonicalizeAssocEnd(w.FromEnd)
		}
		if w.ToEnd != nil {
			rel.ToEnd = canonicalizeAssocEnd(w.ToEnd)
		}
		if w.Extend != nil {
			ext := &ExtendDetails{
				Condition:          normalizeScalar(w.Extend.Condition),
				ExtensionPointName: normalizeScalar(w.Extend.ExtensionPointName),
			}
			if ext.Condition != "" || ext.ExtensionPointName != "" {
				rel.Extend = ext
			}
		}
		if w.Bpmn != nil {
			rel.Bpmn = canonicalizeBpmn(w.Bpmn, rp+".bpmn", resolveElemKey, resolveTypeKeyQuiet)
		}
		if w.Activity != nil {
			rel.Activity = canonicalizeActivity(w.Activity, rp+".activity", resolveElemKey)
		}
		if w.StateMachine != nil {
			rel.StateMachine = canonicalizeStateMachine(w.StateMachine)
		}
		if w.Message != nil {
			msg := &MessageDetails{
				MessageKind:    normalizeSentinelScalar(w.Message.MessageKind),
				SequenceNumber: normalizeScalar(w.Message.SequenceNumber),
				Guard:          normalizeScalar(w.Message.Guard),
				OperationKey:   resolveOpKey(rp+".message.operationId", w.Message.OperationID),
				OperationName:  normalizeScalar(w.Message.OperationName),
			}
			if *msg != (MessageDetails{}) {
				rel.Message = msg
			}
		}
		if w.Component != nil {
			if k := normalizeSentinelScalar(w.Component.Kind); k != "" {
				rel.Component = &ComponentEdgeDetails{Kind: k}
			}
		}
		if w.Deployment != nil {
			rel.Deployment = canonicalizeDeployment(w.Deployment)
		}
		qualSig := relationshipQualifierDescriptor(w)
		if rel.Message != nil && rel.Message.OperationKey != "" {
			if qualSig != "" {
				qualSig += ";"
			}
			qualSig += "opKey=" + rel.Message.OperationKey
		}
		baseKey := buildRelationshipBaseKey(rel, qualSig)
		relEntries = append(relEntries, relEntry{
			rel:      rel,
			baseKey:  baseKey,
			tieHash:  canonicalRelationshipTieHash(rel),
			rawWireI: i,
		})
	}

	relGroups := make(map[string][]relEntry, len(relEntries))
	for _, re := range relEntries {
		relGroups[re.baseKey] = append(relGroups[re.baseKey], re)
	}
	relKeyByWireID := make(map[string]string, len(relEntries))
	relationships := make([]Relationship, 0, len(relEntries))
	for base, grp := range relGroups {
		if len(grp) == 1 {
			grp[0].rel.Key = base
			if wire.Relationships[grp[0].rawWireI].ID != "" {
				relKeyByWireID[wire.Relationships[grp[0].rawWireI].ID] = base
			}
			relationships = append(relationships, grp[0].rel)
			continue
		}
		sort.Slice(grp, func(i, j int) bool {
			if grp[i].tieHash != grp[j].tieHash {
				return grp[i].tieHash < grp[j].tieHash
			}
			return wire.Relationships[grp[i].rawWireI].ID < wire.Relationships[grp[j].rawWireI].ID
		})
		for k := range grp {
			key := fmt.Sprintf("%s#%d", base, k+1)
			grp[k].rel.Key = key
			if wire.Relationships[grp[k].rawWireI].ID != "" {
				relKeyByWireID[wire.Relationships[grp[k].rawWireI].ID] = key
			}
			relationships = append(relationships, grp[k].rel)
		}
	}
	sortRelationships(relationships)

	// Canonicalize diagrams.
	diagrams := make([]Diagram, 0, len(wire.Diagrams))
	for i, w := range wire.Diagrams {
		dp := fmt.Sprintf("$.diagrams[%d]", i)
		nodeKeys := buildDiagramNodeKeyMap(w, elemKeys)
		d := Diagram{
			Key:         diagKeys[w.ID],
			DiagramType: normalizeScalar(w.DiagramType),
			Name:        normalizeScalar(w.Name),
			ArtifactRef: normalizeScalar(w.ArtifactRef),
		}
		if !opts.StripIDs {
			d.VpID = w.ID
		}
		if !opts.IgnoreDocumentation {
			d.Documentation = normalizeMultiline(w.Documentation)
		}

		if len(w.Nodes) > 0 {
			nodes := make([]DiagramNode, 0, len(w.Nodes))
			for j, n := range w.Nodes {
				np := fmt.Sprintf("%s.nodes[%d]", dp, j)
				dn := DiagramNode{
					NodeKey:   nodeKeys[n.NodeID],
					ShapeType: normalizeScalar(n.ShapeType),
					BlackBox:  boolVal(n.BlackBox),
					Collapsed: boolVal(n.Collapsed),
				}
				if n.ElementID != "" {
					dn.ElementKey = resolveElemKey(np+".elementId", n.ElementID)
				}
				if n.ParentNodeID != "" {
					if pk, ok := nodeKeys[n.ParentNodeID]; ok {
						dn.ParentNodeKey = pk
					} else {
						warn(np+".parentNodeId", "node", n.ParentNodeID)
						dn.ParentNodeKey = DanglingRef
					}
				}
				nodes = append(nodes, dn)
			}
			sortDiagramNodes(nodes)
			d.Nodes = nodes
		}

		if len(w.Edges) > 0 {
			isInteraction := d.DiagramType == "InteractionDiagram"
			edges := make([]DiagramEdge, 0, len(w.Edges))
			// Also allow edges to reference other edges on the same diagram.
			edgeByID := make(map[string]vpclient.SnapshotDiagramEdge, len(w.Edges))
			for _, e := range w.Edges {
				edgeByID[e.EdgeID] = e
			}
			resolveEndpoint := func(epPath, id string) string {
				if id == "" {
					return ""
				}
				if nk, ok := nodeKeys[id]; ok {
					return nk
				}
				if e, ok := edgeByID[id]; ok {
					if rk, okR := relKeyByWireID[e.RelationshipID]; okR {
						return "edge:" + rk
					}
					return "edge:" + escapeKeySegment(normalizeScalar(e.ModelType)) + ":" + escapeKeySegment(normalizeScalar(e.Name))
				}
				warn(epPath, "diagram endpoint", id)
				return DanglingRef
			}
			for j, e := range w.Edges {
				ep := fmt.Sprintf("%s.edges[%d]", dp, j)
				de := DiagramEdge{
					ModelType:     normalizeScalar(e.ModelType),
					SourceNodeKey: resolveEndpoint(ep+".sourceNodeId", e.SourceNodeID),
					TargetNodeKey: resolveEndpoint(ep+".targetNodeId", e.TargetNodeID),
					Name:          normalizeScalar(e.Name),
					Stereotypes:   normalizeSortedStrings(e.Stereotypes),
				}
				if e.RelationshipID != "" {
					if rk, ok := relKeyByWireID[e.RelationshipID]; ok {
						de.RelationshipKey = rk
					} else {
						warn(ep+".relationshipId", "relationship", e.RelationshipID)
						de.RelationshipKey = DanglingRef
					}
				}
				if isInteraction && e.SequenceIndex != nil {
					v := *e.SequenceIndex
					de.SequenceIndex = &v
				}
				edges = append(edges, de)
			}
			if !isInteraction {
				sortDiagramEdges(edges)
			}
			d.Edges = edges
		}

		diagrams = append(diagrams, d)
	}
	sortDiagrams(diagrams)

	var artifacts *Artifacts
	if len(wire.Artifacts) > 0 {
		raw, err := json.Marshal(wire.Artifacts)
		if err != nil {
			return CanonicalizeResult{}, fmt.Errorf("marshal wire artifacts: %w", err)
		}
		var parsed Artifacts
		if err := json.Unmarshal(raw, &parsed); err != nil {
			return CanonicalizeResult{}, fmt.Errorf("decode wire artifacts: %w", err)
		}
		normalizeArtifacts(&parsed, opts)
		if !parsed.IsEmpty() {
			artifacts = &parsed
		}
	}

	snap := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope:         scope,
		Metadata:      metadata,
		Elements:      elements,
		Relationships: relationships,
		Diagrams:      diagrams,
		Artifacts:     artifacts,
	}
	hash, err := ComputeContentHash(snap)
	if err != nil {
		return CanonicalizeResult{}, err
	}
	snap.ContentHash = hash

	sort.Strings(warnings)
	return CanonicalizeResult{
		Snapshot: snap,
		Warnings: warnings,
	}, nil
}

// NormalizeSnapshot re-normalizes an already-decoded schemaVersion: 1 Snapshot so
// explicit defaults (false booleans, empty slices, "Unspecified" sentinels, unsorted
// collections) compare equal to omitted fields, and recomputes ContentHash.
func NormalizeSnapshot(snap Snapshot, opts CanonicalizeOptions) (Snapshot, error) {
	if snap.SchemaVersion != SchemaVersion {
		return Snapshot{}, fmt.Errorf("unsupported schemaVersion %d (expected %d)", snap.SchemaVersion, SchemaVersion)
	}

	out := Snapshot{
		SchemaVersion: SchemaVersion,
		Scope: Scope{
			Kind:           normalizeScalar(snap.Scope.Kind),
			RootDiagramKey: normalizeScalar(snap.Scope.RootDiagramKey),
		},
		Metadata: Metadata{
			ProjectName:   normalizeScalar(snap.Metadata.ProjectName),
			VpVersion:     normalizeScalar(snap.Metadata.VpVersion),
			PluginVersion: normalizeScalar(snap.Metadata.PluginVersion),
		},
	}

	if len(snap.Elements) > 0 {
		elems := make([]Element, 0, len(snap.Elements))
		for _, e := range snap.Elements {
			ne := e
			if opts.StripIDs {
				ne.VpID = ""
			}
			ne.Key = normalizeScalar(ne.Key)
			ne.ModelType = normalizeScalar(ne.ModelType)
			ne.Name = normalizeScalar(ne.Name)
			ne.ParentKey = normalizeScalar(ne.ParentKey)
			ne.ClassifierKey = normalizeScalar(ne.ClassifierKey)
			if opts.IgnoreDocumentation {
				ne.Documentation = ""
			} else {
				ne.Documentation = normalizeMultiline(ne.Documentation)
			}
			ne.Stereotypes = normalizeSortedStrings(ne.Stereotypes)
			if opts.IgnoreTaggedValues {
				ne.TaggedValues = nil
			} else {
				ne.TaggedValues = normalizeTaggedValuesSlice(ne.TaggedValues)
			}
			if len(ne.SubDiagramKeys) > 0 {
				ne.SubDiagramKeys = dedupeAndSort(normalizeStringsSlice(ne.SubDiagramKeys))
			} else {
				ne.SubDiagramKeys = nil
			}
			if ne.Classifier != nil {
				c := *ne.Classifier
				c.Visibility = normalizeSentinelScalar(c.Visibility)
				if len(c.EnumerationLiterals) > 0 {
					lits := make([]string, len(c.EnumerationLiterals))
					for i, l := range c.EnumerationLiterals {
						lits[i] = normalizeScalar(l)
					}
					c.EnumerationLiterals = lits
				} else {
					c.EnumerationLiterals = nil
				}
				if c.Visibility == "" && !c.IsAbstract && !c.IsLeaf && !c.IsActive && len(c.EnumerationLiterals) == 0 {
					ne.Classifier = nil
				} else {
					ne.Classifier = &c
				}
			}
			if len(ne.Attributes) > 0 {
				attrs := make([]Attribute, 0, len(ne.Attributes))
				for _, a := range ne.Attributes {
					na := a
					if opts.StripIDs {
						na.VpID = ""
					}
					na.Name = normalizeScalar(na.Name)
					na.Visibility = normalizeSentinelScalar(na.Visibility)
					na.Type = normalizeSentinelScalar(na.Type)
					na.TypeKey = normalizeScalar(na.TypeKey)
					na.Multiplicity = normalizeSentinelScalar(na.Multiplicity)
					na.InitialValue = normalizeScalar(na.InitialValue)
					na.Scope = normalizeSentinelScalar(na.Scope)
					na.Stereotypes = normalizeSortedStrings(na.Stereotypes)
					if opts.IgnoreDocumentation {
						na.Documentation = ""
					} else {
						na.Documentation = normalizeMultiline(na.Documentation)
					}
					if opts.IgnoreTaggedValues {
						na.TaggedValues = nil
					} else {
						na.TaggedValues = normalizeTaggedValuesSlice(na.TaggedValues)
					}
					attrs = append(attrs, na)
				}
				sort.Slice(attrs, func(i, j int) bool {
					if attrs[i].Name != attrs[j].Name {
						return attrs[i].Name < attrs[j].Name
					}
					return attrs[i].Type < attrs[j].Type
				})
				ne.Attributes = attrs
			} else {
				ne.Attributes = nil
			}
			if len(ne.Operations) > 0 {
				ops := make([]Operation, 0, len(ne.Operations))
				for _, o := range ne.Operations {
					no := o
					if opts.StripIDs {
						no.VpID = ""
					}
					no.Name = normalizeScalar(no.Name)
					no.Visibility = normalizeSentinelScalar(no.Visibility)
					no.ReturnType = normalizeSentinelScalar(no.ReturnType)
					no.ReturnTypeKey = normalizeScalar(no.ReturnTypeKey)
					no.Scope = normalizeSentinelScalar(no.Scope)
					no.Stereotypes = normalizeSortedStrings(no.Stereotypes)
					if len(no.Parameters) > 0 {
						ps := make([]Parameter, len(no.Parameters))
						for i, p := range no.Parameters {
							ps[i] = Parameter{
								Name:         normalizeScalar(p.Name),
								Type:         normalizeSentinelScalar(p.Type),
								TypeKey:      normalizeScalar(p.TypeKey),
								Direction:    normalizeSentinelScalar(p.Direction),
								Multiplicity: normalizeSentinelScalar(p.Multiplicity),
								DefaultValue: normalizeScalar(p.DefaultValue),
							}
						}
						no.Parameters = ps
					} else {
						no.Parameters = nil
					}
					if opts.IgnoreDocumentation {
						no.Documentation = ""
					} else {
						no.Documentation = normalizeMultiline(no.Documentation)
					}
					if opts.IgnoreTaggedValues {
						no.TaggedValues = nil
					} else {
						no.TaggedValues = normalizeTaggedValuesSlice(no.TaggedValues)
					}
					ops = append(ops, no)
				}
				sortOperations(ops)
				ne.Operations = ops
			} else {
				ne.Operations = nil
			}
			if ne.CombinedFragment != nil {
				cf := *ne.CombinedFragment
				cf.Operator = normalizeSentinelScalar(cf.Operator)
				if len(cf.Operands) > 0 {
					ops := make([]CombinedFragmentOperand, len(cf.Operands))
					for i, op := range cf.Operands {
						ops[i] = CombinedFragmentOperand{
							Name:  normalizeScalar(op.Name),
							Guard: normalizeScalar(op.Guard),
						}
					}
					cf.Operands = ops
				} else {
					cf.Operands = nil
				}
				if len(cf.CoveredLifelineKeys) > 0 {
					cf.CoveredLifelineKeys = dedupeAndSort(normalizeStringsSlice(cf.CoveredLifelineKeys))
				} else {
					cf.CoveredLifelineKeys = nil
				}
				if cf.Operator == "" && len(cf.Operands) == 0 && len(cf.CoveredLifelineKeys) == 0 {
					ne.CombinedFragment = nil
				} else {
					ne.CombinedFragment = &cf
				}
			}
			ne.Bpmn = normalizeBpmnStruct(ne.Bpmn)
			ne.Activity = normalizeActivityStruct(ne.Activity)
			ne.StateMachine = normalizeStateMachineStruct(ne.StateMachine)
			ne.Component = normalizeComponentStruct(ne.Component)
			ne.Deployment = normalizeDeploymentStruct(ne.Deployment)
			ne.Requirement = normalizeRequirementStruct(ne.Requirement)
			ne.TestCase = normalizeTestCaseStruct(ne.TestCase)
			elems = append(elems, ne)
		}
		sortElements(elems)
		out.Elements = elems
	}

	if len(snap.Relationships) > 0 {
		rels := make([]Relationship, 0, len(snap.Relationships))
		for _, r := range snap.Relationships {
			nr := r
			if opts.StripIDs {
				nr.VpID = ""
			}
			nr.Key = normalizeScalar(nr.Key)
			nr.ModelType = normalizeScalar(nr.ModelType)
			nr.Name = normalizeScalar(nr.Name)
			nr.SourceKey = normalizeScalar(nr.SourceKey)
			nr.TargetKey = normalizeScalar(nr.TargetKey)
			nr.Stereotypes = normalizeSortedStrings(nr.Stereotypes)
			if opts.IgnoreDocumentation {
				nr.Documentation = ""
			} else {
				nr.Documentation = normalizeMultiline(nr.Documentation)
			}
			if opts.IgnoreTaggedValues {
				nr.TaggedValues = nil
			} else {
				nr.TaggedValues = normalizeTaggedValuesSlice(nr.TaggedValues)
			}
			nr.FromEnd = normalizeAssocEndStruct(nr.FromEnd)
			nr.ToEnd = normalizeAssocEndStruct(nr.ToEnd)
			if nr.Extend != nil {
				ext := ExtendDetails{
					Condition:          normalizeScalar(nr.Extend.Condition),
					ExtensionPointName: normalizeScalar(nr.Extend.ExtensionPointName),
				}
				if ext == (ExtendDetails{}) {
					nr.Extend = nil
				} else {
					nr.Extend = &ext
				}
			}
			nr.Bpmn = normalizeBpmnStruct(nr.Bpmn)
			nr.Activity = normalizeActivityStruct(nr.Activity)
			nr.StateMachine = normalizeStateMachineStruct(nr.StateMachine)
			if nr.Message != nil {
				m := MessageDetails{
					MessageKind:    normalizeSentinelScalar(nr.Message.MessageKind),
					SequenceNumber: normalizeScalar(nr.Message.SequenceNumber),
					Guard:          normalizeScalar(nr.Message.Guard),
					OperationKey:   normalizeScalar(nr.Message.OperationKey),
					OperationName:  normalizeScalar(nr.Message.OperationName),
				}
				if m == (MessageDetails{}) {
					nr.Message = nil
				} else {
					nr.Message = &m
				}
			}
			if nr.Component != nil {
				k := normalizeSentinelScalar(nr.Component.Kind)
				if k == "" {
					nr.Component = nil
				} else {
					nr.Component = &ComponentEdgeDetails{Kind: k}
				}
			}
			nr.Deployment = normalizeDeploymentStruct(nr.Deployment)
			rels = append(rels, nr)
		}
		sortRelationships(rels)
		out.Relationships = rels
	}

	if len(snap.Diagrams) > 0 {
		diags := make([]Diagram, 0, len(snap.Diagrams))
		for _, d := range snap.Diagrams {
			nd := d
			if opts.StripIDs {
				nd.VpID = ""
			}
			nd.Key = normalizeScalar(nd.Key)
			nd.DiagramType = normalizeScalar(nd.DiagramType)
			nd.Name = normalizeScalar(nd.Name)
			nd.ArtifactRef = normalizeScalar(nd.ArtifactRef)
			if opts.IgnoreDocumentation {
				nd.Documentation = ""
			} else {
				nd.Documentation = normalizeMultiline(nd.Documentation)
			}
			if len(nd.Nodes) > 0 {
				nodes := make([]DiagramNode, len(nd.Nodes))
				for i, n := range nd.Nodes {
					nodes[i] = DiagramNode{
						NodeKey:       normalizeScalar(n.NodeKey),
						ElementKey:    normalizeScalar(n.ElementKey),
						ShapeType:     normalizeScalar(n.ShapeType),
						ParentNodeKey: normalizeScalar(n.ParentNodeKey),
						BlackBox:      n.BlackBox,
						Collapsed:     n.Collapsed,
					}
				}
				sortDiagramNodes(nodes)
				nd.Nodes = nodes
			} else {
				nd.Nodes = nil
			}
			if len(nd.Edges) > 0 {
				isInteraction := nd.DiagramType == "InteractionDiagram"
				edges := make([]DiagramEdge, len(nd.Edges))
				for i, e := range nd.Edges {
					var seq *int
					if isInteraction && e.SequenceIndex != nil {
						v := *e.SequenceIndex
						seq = &v
					}
					edges[i] = DiagramEdge{
						ModelType:       normalizeScalar(e.ModelType),
						RelationshipKey: normalizeScalar(e.RelationshipKey),
						SourceNodeKey:   normalizeScalar(e.SourceNodeKey),
						TargetNodeKey:   normalizeScalar(e.TargetNodeKey),
						Name:            normalizeScalar(e.Name),
						Stereotypes:     normalizeSortedStrings(e.Stereotypes),
						SequenceIndex:   seq,
					}
				}
				if !isInteraction {
					sortDiagramEdges(edges)
				}
				nd.Edges = edges
			} else {
				nd.Edges = nil
			}
			diags = append(diags, nd)
		}
		sortDiagrams(diags)
		out.Diagrams = diags
	}

	if snap.Artifacts != nil && !snap.Artifacts.IsEmpty() {
		raw, err := json.Marshal(snap.Artifacts)
		if err != nil {
			return Snapshot{}, fmt.Errorf("marshal artifacts: %w", err)
		}
		var a Artifacts
		if err := json.Unmarshal(raw, &a); err != nil {
			return Snapshot{}, fmt.Errorf("unmarshal artifacts: %w", err)
		}
		normalizeArtifacts(&a, opts)
		if !a.IsEmpty() {
			out.Artifacts = &a
		}
	}

	hash, err := ComputeContentHash(out)
	if err != nil {
		return Snapshot{}, err
	}
	out.ContentHash = hash
	return out, nil
}

// ComputeContentHash computes "sha256:<64-lowercase-hex>" over compact sorted-key
// UTF-8 JSON of { "artifacts", "diagrams", "elements", "relationships" } with all vpId fields stripped.
func ComputeContentHash(snap Snapshot) (string, error) {
	stripped := stripIDsCopy(snap)
	payload := struct {
		Artifacts     *Artifacts     `json:"artifacts,omitempty"`
		Diagrams      []Diagram      `json:"diagrams,omitempty"`
		Elements      []Element      `json:"elements,omitempty"`
		Relationships []Relationship `json:"relationships,omitempty"`
	}{
		Artifacts:     stripped.Artifacts,
		Diagrams:      stripped.Diagrams,
		Elements:      stripped.Elements,
		Relationships: stripped.Relationships,
	}
	raw, err := json.Marshal(payload)
	if err != nil {
		return "", err
	}
	canon, err := canonicalizeRawJSON(raw)
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256(canon)
	return "sha256:" + hex.EncodeToString(sum[:]), nil
}

// MarshalCanonical serializes a Snapshot as compact deterministic UTF-8 JSON with sorted object keys.
func MarshalCanonical(snap Snapshot) ([]byte, error) {
	raw, err := json.Marshal(snap)
	if err != nil {
		return nil, err
	}
	return canonicalizeRawJSON(raw)
}

func stripIDsCopy(snap Snapshot) Snapshot {
	out := snap
	if len(snap.Elements) > 0 {
		out.Elements = make([]Element, len(snap.Elements))
		for i, e := range snap.Elements {
			ne := e
			ne.VpID = ""
			if len(e.Attributes) > 0 {
				ne.Attributes = make([]Attribute, len(e.Attributes))
				for j, a := range e.Attributes {
					a.VpID = ""
					ne.Attributes[j] = a
				}
			}
			if len(e.Operations) > 0 {
				ne.Operations = make([]Operation, len(e.Operations))
				for j, o := range e.Operations {
					o.VpID = ""
					ne.Operations[j] = o
				}
			}
			out.Elements[i] = ne
		}
	}
	if len(snap.Relationships) > 0 {
		out.Relationships = make([]Relationship, len(snap.Relationships))
		for i, r := range snap.Relationships {
			r.VpID = ""
			out.Relationships[i] = r
		}
	}
	if len(snap.Diagrams) > 0 {
		out.Diagrams = make([]Diagram, len(snap.Diagrams))
		for i, d := range snap.Diagrams {
			d.VpID = ""
			out.Diagrams[i] = d
		}
	}
	if snap.Artifacts != nil && !snap.Artifacts.IsEmpty() {
		a := *snap.Artifacts
		if len(a.DecisionTables) > 0 {
			dts := make([]DecisionTable, len(a.DecisionTables))
			for i, dt := range a.DecisionTables {
				dt.VpID = ""
				dts[i] = dt
			}
			a.DecisionTables = dts
		}
		if len(a.UseCaseFlows) > 0 {
			ucs := make([]UseCaseFlowArtifact, len(a.UseCaseFlows))
			for i, uc := range a.UseCaseFlows {
				uc.VpID = ""
				ucs[i] = uc
			}
			a.UseCaseFlows = ucs
		}
		if len(a.BusinessRules) > 0 {
			brs := make([]BusinessRuleArtifact, len(a.BusinessRules))
			for i, br := range a.BusinessRules {
				br.VpID = ""
				brs[i] = br
			}
			a.BusinessRules = brs
		}
		out.Artifacts = &a
	}
	return out
}

func canonicalRelationshipTieHash(rel Relationship) string {
	cp := rel
	cp.Key = ""
	cp.VpID = ""
	raw, err := json.Marshal(cp)
	if err != nil {
		return shortHash(cp.ModelType, cp.SourceKey, cp.TargetKey, cp.Name, cp.Documentation)
	}
	canon, err := canonicalizeRawJSON(raw)
	if err != nil {
		return shortHash(string(raw))
	}
	return shortHash(string(canon))
}

func normalizeArtifacts(a *Artifacts, opts CanonicalizeOptions) {
	if len(a.DecisionTables) > 0 {
		for i := range a.DecisionTables {
			dt := &a.DecisionTables[i]
			if opts.StripIDs {
				dt.VpID = ""
			}
			dt.Key = normalizeScalar(dt.Key)
			dt.DiagramKey = normalizeScalar(dt.DiagramKey)
			dt.Name = normalizeScalar(dt.Name)
			for j := range dt.Conditions {
				dt.Conditions[j].Name = normalizeScalar(dt.Conditions[j].Name)
				dt.Conditions[j].Description = normalizeMultiline(dt.Conditions[j].Description)
				dt.Conditions[j].Filter = normalizeScalar(dt.Conditions[j].Filter)
			}
			for j := range dt.Actions {
				dt.Actions[j].Name = normalizeScalar(dt.Actions[j].Name)
				dt.Actions[j].Description = normalizeMultiline(dt.Actions[j].Description)
				dt.Actions[j].Filter = normalizeScalar(dt.Actions[j].Filter)
			}
			for j := range dt.Rules {
				r := &dt.Rules[j]
				r.Name = normalizeScalar(r.Name)
				r.Description = normalizeMultiline(r.Description)
				if len(r.ConditionValues) > 0 {
					cv := make(map[string]DecisionTableCell, len(r.ConditionValues))
					for k, cell := range r.ConditionValues {
						cv[normalizeScalar(k)] = DecisionTableCell{
							Value:       normalizeMultiline(cell.Value),
							Description: normalizeMultiline(cell.Description),
						}
					}
					r.ConditionValues = cv
				}
				if len(r.ActionValues) > 0 {
					av := make(map[string]DecisionTableCell, len(r.ActionValues))
					for k, cell := range r.ActionValues {
						av[normalizeScalar(k)] = DecisionTableCell{
							Value:       normalizeMultiline(cell.Value),
							Description: normalizeMultiline(cell.Description),
						}
					}
					r.ActionValues = av
				}
			}
		}
		sort.Slice(a.DecisionTables, func(i, j int) bool {
			return a.DecisionTables[i].Key < a.DecisionTables[j].Key
		})
	} else {
		a.DecisionTables = nil
	}
	if len(a.UseCaseFlows) > 0 {
		for i := range a.UseCaseFlows {
			uc := &a.UseCaseFlows[i]
			if opts.StripIDs {
				uc.VpID = ""
			}
			uc.Key = normalizeScalar(uc.Key)
			uc.OwningUseCaseKey = normalizeScalar(uc.OwningUseCaseKey)
			uc.PreConditions = normalizeMultiline(uc.PreConditions)
			uc.PostConditions = normalizeMultiline(uc.PostConditions)
			if len(uc.ExtensionPoints) > 0 {
				if norm, err := canonicalizeRawJSON(uc.ExtensionPoints); err == nil {
					uc.ExtensionPoints = norm
				}
			}
			if len(uc.Scenarios) > 0 {
				if norm, err := canonicalizeRawJSON(uc.Scenarios); err == nil {
					uc.Scenarios = norm
				}
			}
			if len(uc.Flows) > 0 {
				if norm, err := canonicalizeRawJSON(uc.Flows); err == nil {
					uc.Flows = norm
				}
			}
		}
		sort.Slice(a.UseCaseFlows, func(i, j int) bool {
			return a.UseCaseFlows[i].Key < a.UseCaseFlows[j].Key
		})
	} else {
		a.UseCaseFlows = nil
	}
	if len(a.BusinessRules) > 0 {
		for i := range a.BusinessRules {
			br := &a.BusinessRules[i]
			if opts.StripIDs {
				br.VpID = ""
			}
			br.Key = normalizeScalar(br.Key)
			br.DiagramKey = normalizeScalar(br.DiagramKey)
			br.Name = normalizeScalar(br.Name)
			br.RuleText = normalizeMultiline(br.RuleText)
			br.RuleType = normalizeSentinelScalar(br.RuleType)
			br.EnforcementLevel = normalizeSentinelScalar(br.EnforcementLevel)
			if opts.IgnoreDocumentation {
				br.Documentation = ""
			} else {
				br.Documentation = normalizeMultiline(br.Documentation)
			}
		}
		sort.Slice(a.BusinessRules, func(i, j int) bool {
			return a.BusinessRules[i].Key < a.BusinessRules[j].Key
		})
	} else {
		a.BusinessRules = nil
	}
	for k, v := range a.Extra {
		if norm, err := canonicalizeRawJSON(v); err == nil {
			a.Extra[k] = norm
		}
	}
}

func canonicalizeTaggedValues(in []vpclient.TaggedValue, path string, resolveElem func(string, string) string) []TaggedValue {
	if len(in) == 0 {
		return nil
	}
	out := make([]TaggedValue, 0, len(in))
	for i, tv := range in {
		out = append(out, TaggedValue{
			Name:       normalizeScalar(tv.Name),
			Value:      normalizeScalar(tv.Value),
			Type:       normalizeSentinelScalar(tv.Type),
			TargetKey:  resolveElem(fmt.Sprintf("%s[%d].valueElementId", path, i), tv.ValueElementID),
			Stereotype: normalizeScalar(tv.Stereotype),
		})
	}
	sortTaggedValues(out)
	return out
}

func normalizeTaggedValuesSlice(in []TaggedValue) []TaggedValue {
	if len(in) == 0 {
		return nil
	}
	out := make([]TaggedValue, len(in))
	for i, tv := range in {
		out[i] = TaggedValue{
			Name:       normalizeScalar(tv.Name),
			Value:      normalizeScalar(tv.Value),
			Type:       normalizeSentinelScalar(tv.Type),
			TargetKey:  normalizeScalar(tv.TargetKey),
			Stereotype: normalizeScalar(tv.Stereotype),
		}
	}
	sortTaggedValues(out)
	return out
}

func canonicalizeClassifier(in *vpclient.SnapshotClassifierDetails) *ClassifierDetails {
	c := &ClassifierDetails{
		Visibility: normalizeSentinelScalar(in.Visibility),
		IsAbstract: boolVal(in.IsAbstract),
		IsLeaf:     boolVal(in.IsLeaf),
		IsActive:   boolVal(in.IsActive),
	}
	if len(in.EnumerationLiterals) > 0 {
		lits := make([]string, len(in.EnumerationLiterals))
		for i, l := range in.EnumerationLiterals {
			lits[i] = normalizeScalar(l)
		}
		c.EnumerationLiterals = lits
	}
	if c.Visibility == "" && !c.IsAbstract && !c.IsLeaf && !c.IsActive && len(c.EnumerationLiterals) == 0 {
		return nil
	}
	return c
}

func canonicalizeAttributes(in []vpclient.SnapshotAttribute, path string, opts CanonicalizeOptions, resolveElem func(string, string) string) []Attribute {
	out := make([]Attribute, 0, len(in))
	for i, a := range in {
		ap := fmt.Sprintf("%s[%d]", path, i)
		na := Attribute{
			Name:         normalizeScalar(a.Name),
			Visibility:   normalizeSentinelScalar(a.Visibility),
			Type:         normalizeSentinelScalar(a.Type),
			TypeKey:      resolveElem(ap+".typeElementId", a.TypeElementID),
			Multiplicity: normalizeSentinelScalar(a.Multiplicity),
			InitialValue: normalizeScalar(a.InitialValue),
			Scope:        normalizeSentinelScalar(a.Scope),
			IsStatic:     boolVal(a.IsStatic),
			IsReadOnly:   boolVal(a.IsReadOnly),
			IsDerived:    boolVal(a.IsDerived),
			Stereotypes:  normalizeSortedStrings(a.Stereotypes),
		}
		if !opts.StripIDs {
			na.VpID = a.ID
		}
		if !opts.IgnoreDocumentation {
			na.Documentation = normalizeMultiline(a.Documentation)
		}
		if !opts.IgnoreTaggedValues {
			na.TaggedValues = canonicalizeTaggedValues(a.TaggedValues, ap+".taggedValues", resolveElem)
		}
		out = append(out, na)
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].Name != out[j].Name {
			return out[i].Name < out[j].Name
		}
		return out[i].Type < out[j].Type
	})
	return out
}

func canonicalizeOperations(in []vpclient.SnapshotOperation, path string, opts CanonicalizeOptions, resolveElem func(string, string) string) []Operation {
	out := make([]Operation, 0, len(in))
	for i, o := range in {
		opPath := fmt.Sprintf("%s[%d]", path, i)
		no := Operation{
			Name:          normalizeScalar(o.Name),
			Visibility:    normalizeSentinelScalar(o.Visibility),
			ReturnType:    normalizeSentinelScalar(o.ReturnType),
			ReturnTypeKey: resolveElem(opPath+".returnTypeElementId", o.ReturnTypeElementID),
			IsAbstract:    boolVal(o.IsAbstract),
			IsStatic:      boolVal(o.IsStatic),
			IsLeaf:        boolVal(o.IsLeaf),
			IsQuery:       boolVal(o.IsQuery),
			Scope:         normalizeSentinelScalar(o.Scope),
			Stereotypes:   normalizeSortedStrings(o.Stereotypes),
		}
		if !opts.StripIDs {
			no.VpID = o.ID
		}
		if len(o.Parameters) > 0 {
			ps := make([]Parameter, len(o.Parameters))
			for j, p := range o.Parameters {
				ps[j] = Parameter{
					Name:         normalizeScalar(p.Name),
					Type:         normalizeSentinelScalar(p.Type),
					TypeKey:      resolveElem(fmt.Sprintf("%s.parameters[%d].typeElementId", opPath, j), p.TypeElementID),
					Direction:    normalizeSentinelScalar(p.Direction),
					Multiplicity: normalizeSentinelScalar(p.Multiplicity),
					DefaultValue: normalizeScalar(p.DefaultValue),
				}
			}
			no.Parameters = ps
		}
		if !opts.IgnoreDocumentation {
			no.Documentation = normalizeMultiline(o.Documentation)
		}
		if !opts.IgnoreTaggedValues {
			no.TaggedValues = canonicalizeTaggedValues(o.TaggedValues, opPath+".taggedValues", resolveElem)
		}
		out = append(out, no)
	}
	sortOperations(out)
	return out
}

func canonicalizeCombinedFragment(in *vpclient.CombinedFragmentDetails, path string, resolveElem func(string, string) string) *CombinedFragmentDetails {
	cf := &CombinedFragmentDetails{
		Operator: normalizeSentinelScalar(in.Operator),
	}
	if len(in.Operands) > 0 {
		ops := make([]CombinedFragmentOperand, len(in.Operands))
		for i, o := range in.Operands {
			ops[i] = CombinedFragmentOperand{
				Name:  normalizeScalar(o.Name),
				Guard: normalizeScalar(o.Guard),
			}
		}
		cf.Operands = ops
	}
	if len(in.CoveredLifelineIDs) > 0 {
		cov := make([]string, 0, len(in.CoveredLifelineIDs))
		for i, cid := range in.CoveredLifelineIDs {
			if cid == "" {
				continue
			}
			cov = append(cov, resolveElem(fmt.Sprintf("%s.coveredLifelineIds[%d]", path, i), cid))
		}
		cf.CoveredLifelineKeys = dedupeAndSort(cov)
	}
	if cf.Operator == "" && len(cf.Operands) == 0 && len(cf.CoveredLifelineKeys) == 0 {
		return nil
	}
	return cf
}

func canonicalizeBpmn(in *vpclient.BpmnDetails, path string, resolveElem func(string, string) string, resolveOptionalElem func(string) string) *BpmnDetails {
	b := &BpmnDetails{
		ElementKind:         normalizeSentinelScalar(in.ElementKind),
		BlackBox:            boolVal(in.BlackBox),
		MultiInstance:       boolVal(in.MultiInstance),
		PoolKey:             resolveElem(path+".poolId", in.PoolID),
		ParentLaneKey:       resolveElem(path+".parentLaneId", in.ParentLaneID),
		TaskType:            normalizeSentinelScalar(in.TaskType),
		SubProcessType:      normalizeSentinelScalar(in.SubProcessType),
		LoopType:            normalizeSentinelScalar(in.LoopType),
		AdHoc:               boolVal(in.AdHoc),
		TriggeredByEvent:    boolVal(in.TriggeredByEvent),
		IsTransaction:       boolVal(in.IsTransaction),
		IsForCompensation:   boolVal(in.IsForCompensation),
		CalledElementKey:    resolveElem(path+".calledElementId", in.CalledElementID),
		CalledElementName:   normalizeScalar(in.CalledElementName),
		EventPosition:       normalizeSentinelScalar(in.EventPosition),
		EventTrigger:        normalizeSentinelScalar(in.EventTrigger),
		Interrupting:        cloneBoolPtr(in.Interrupting),
		Throwing:            cloneBoolPtr(in.Throwing),
		AttachedToKey:       resolveElem(path+".attachedToId", in.AttachedToID),
		GatewayType:         normalizeSentinelScalar(in.GatewayType),
		GatewayDirection:    normalizeSentinelScalar(in.GatewayDirection),
		ConditionType:       normalizeSentinelScalar(in.ConditionType),
		ConditionExpression: normalizeScalar(in.ConditionExpression),
		IsDefault:           boolVal(in.IsDefault),
		MessageKey:          resolveOptionalElem(in.MessageID),
		MessageName:         normalizeScalar(in.MessageName),
	}
	return normalizeBpmnStruct(b)
}

func canonicalizeActivity(in *vpclient.ActivityDetails, path string, resolveElem func(string, string) string) *ActivityDetails {
	a := &ActivityDetails{
		PartitionKey:  resolveElem(path+".partitionId", in.PartitionID),
		RepresentsKey: resolveElem(path+".representsId", in.RepresentsID),
		Guard:         normalizeScalar(in.Guard),
	}
	if len(in.ContainedElementIDs) > 0 {
		items := make([]string, 0, len(in.ContainedElementIDs))
		for i, cid := range in.ContainedElementIDs {
			if cid == "" {
				continue
			}
			items = append(items, resolveElem(fmt.Sprintf("%s.containedElementIds[%d]", path, i), cid))
		}
		a.ContainedElementKeys = dedupeAndSort(items)
	}
	return normalizeActivityStruct(a)
}

func canonicalizeStateMachine(in *vpclient.StateMachineDetails) *StateMachineDetails {
	return normalizeStateMachineStruct(&StateMachineDetails{
		Entry:           normalizeScalar(in.Entry),
		DoActivity:      normalizeScalar(in.DoActivity),
		Exit:            normalizeScalar(in.Exit),
		PseudoStateKind: normalizeSentinelScalar(in.PseudoStateKind),
		IsComposite:     boolVal(in.IsComposite),
		Trigger:         normalizeScalar(in.Trigger),
		Guard:           normalizeScalar(in.Guard),
		Effect:          normalizeScalar(in.Effect),
		Kind:            normalizeSentinelScalar(in.Kind),
	})
}

func canonicalizeComponent(in *vpclient.ComponentDetails, path string, resolveElem func(string, string) string) *ComponentDetails {
	return normalizeComponentStruct(&ComponentDetails{
		IsService:              boolVal(in.IsService),
		IsBehavior:             boolVal(in.IsBehavior),
		IsConjugated:           boolVal(in.IsConjugated),
		TypeKey:                resolveElem(path+".typeId", in.TypeID),
		TypeName:               normalizeSentinelScalar(in.TypeName),
		OwnerKey:               resolveElem(path+".ownerId", in.OwnerID),
		Multiplicity:           normalizeSentinelScalar(in.Multiplicity),
		Visibility:             normalizeSentinelScalar(in.Visibility),
		IndirectlyInstantiated: boolVal(in.IndirectlyInstantiated),
	})
}

func canonicalizeDeployment(in *vpclient.DeploymentDetails) *DeploymentDetails {
	return normalizeDeploymentStruct(&DeploymentDetails{
		FileName:           normalizeScalar(in.FileName),
		DeploymentLocation: normalizeScalar(in.DeploymentLocation),
		ExecutionLocation:  normalizeScalar(in.ExecutionLocation),
		IsActive:           boolVal(in.IsActive),
		IsManifestation:    boolVal(in.IsManifestation),
	})
}

func canonicalizeRequirement(in *vpclient.RequirementDetails, path string, resolveElem func(string, string) string) *RequirementDetails {
	return normalizeRequirementStruct(&RequirementDetails{
		RequirementID:        normalizeScalar(in.RequirementID),
		Text:                 normalizeMultiline(in.Text),
		Source:               normalizeScalar(in.Source),
		Kind:                 normalizeSentinelScalar(in.Kind),
		VerifyMethod:         normalizeSentinelScalar(in.VerifyMethod),
		Risk:                 normalizeSentinelScalar(in.Risk),
		ParentRequirementKey: resolveElem(path+".parentRequirementId", in.ParentRequirementID),
	})
}

func canonicalizeTestCase(in *vpclient.TestCaseDetails, path string, resolveElem func(string, string) string) *TestCaseDetails {
	return normalizeTestCaseStruct(&TestCaseDetails{
		ModelKey:  resolveElem(path+".modelId", in.ModelID),
		ModelName: normalizeScalar(in.ModelName),
		Steps:     canonicalizeTestCaseSteps(in.Steps),
	})
}

func canonicalizeTestCaseSteps(in []vpclient.TestCaseStep) []TestCaseStep {
	if len(in) == 0 {
		return nil
	}
	out := make([]TestCaseStep, len(in))
	for i, s := range in {
		out[i] = TestCaseStep{
			Name:            normalizeScalar(s.Name),
			Procedure:       normalizeMultiline(s.Procedure),
			ExpectedResults: normalizeMultiline(s.ExpectedResults),
			Steps:           canonicalizeTestCaseSteps(s.Steps),
		}
	}
	return out
}

func canonicalizeAssocEnd(in *vpclient.SnapshotAssociationEnd) *AssociationEnd {
	return normalizeAssocEndStruct(&AssociationEnd{
		Name:            normalizeScalar(in.Name),
		Multiplicity:    normalizeSentinelScalar(in.Multiplicity),
		AggregationKind: normalizeSentinelScalar(in.AggregationKind),
		Navigable:       cloneBoolPtr(in.Navigable),
		Visibility:      normalizeSentinelScalar(in.Visibility),
		IsLeaf:          boolVal(in.IsLeaf),
	})
}

func normalizeBpmnStruct(in *BpmnDetails) *BpmnDetails {
	if in == nil {
		return nil
	}
	b := *in
	b.ElementKind = normalizeSentinelScalar(b.ElementKind)
	b.PoolKey = normalizeScalar(b.PoolKey)
	b.ParentLaneKey = normalizeScalar(b.ParentLaneKey)
	b.TaskType = normalizeSentinelScalar(b.TaskType)
	b.SubProcessType = normalizeSentinelScalar(b.SubProcessType)
	b.LoopType = normalizeSentinelScalar(b.LoopType)
	b.CalledElementKey = normalizeScalar(b.CalledElementKey)
	b.CalledElementName = normalizeScalar(b.CalledElementName)
	b.EventPosition = normalizeSentinelScalar(b.EventPosition)
	b.EventTrigger = normalizeSentinelScalar(b.EventTrigger)
	b.AttachedToKey = normalizeScalar(b.AttachedToKey)
	b.GatewayType = normalizeSentinelScalar(b.GatewayType)
	b.GatewayDirection = normalizeSentinelScalar(b.GatewayDirection)
	b.ConditionType = normalizeSentinelScalar(b.ConditionType)
	b.ConditionExpression = normalizeScalar(b.ConditionExpression)
	b.MessageKey = normalizeScalar(b.MessageKey)
	b.MessageName = normalizeScalar(b.MessageName)
	if b.ElementKind == "" && !b.BlackBox && !b.MultiInstance && b.PoolKey == "" && b.ParentLaneKey == "" &&
		b.TaskType == "" && b.SubProcessType == "" && b.LoopType == "" && !b.AdHoc && !b.TriggeredByEvent &&
		!b.IsTransaction && !b.IsForCompensation && b.CalledElementKey == "" && b.CalledElementName == "" &&
		b.EventPosition == "" && b.EventTrigger == "" && b.Interrupting == nil && b.Throwing == nil &&
		b.AttachedToKey == "" && b.GatewayType == "" && b.GatewayDirection == "" && b.ConditionType == "" &&
		b.ConditionExpression == "" && !b.IsDefault && b.MessageKey == "" && b.MessageName == "" {
		return nil
	}
	return &b
}

func normalizeActivityStruct(in *ActivityDetails) *ActivityDetails {
	if in == nil {
		return nil
	}
	a := *in
	a.PartitionKey = normalizeScalar(a.PartitionKey)
	a.RepresentsKey = normalizeScalar(a.RepresentsKey)
	a.Guard = normalizeScalar(a.Guard)
	if len(a.ContainedElementKeys) > 0 {
		a.ContainedElementKeys = dedupeAndSort(normalizeStringsSlice(a.ContainedElementKeys))
	} else {
		a.ContainedElementKeys = nil
	}
	if a.PartitionKey == "" && a.RepresentsKey == "" && a.Guard == "" && len(a.ContainedElementKeys) == 0 {
		return nil
	}
	return &a
}

func normalizeStateMachineStruct(in *StateMachineDetails) *StateMachineDetails {
	if in == nil {
		return nil
	}
	s := *in
	s.Entry = normalizeScalar(s.Entry)
	s.DoActivity = normalizeScalar(s.DoActivity)
	s.Exit = normalizeScalar(s.Exit)
	s.PseudoStateKind = normalizeSentinelScalar(s.PseudoStateKind)
	s.Trigger = normalizeScalar(s.Trigger)
	s.Guard = normalizeScalar(s.Guard)
	s.Effect = normalizeScalar(s.Effect)
	s.Kind = normalizeSentinelScalar(s.Kind)
	if s == (StateMachineDetails{}) {
		return nil
	}
	return &s
}

func normalizeComponentStruct(in *ComponentDetails) *ComponentDetails {
	if in == nil {
		return nil
	}
	c := *in
	c.TypeKey = normalizeScalar(c.TypeKey)
	c.TypeName = normalizeSentinelScalar(c.TypeName)
	c.OwnerKey = normalizeScalar(c.OwnerKey)
	c.Multiplicity = normalizeSentinelScalar(c.Multiplicity)
	c.Visibility = normalizeSentinelScalar(c.Visibility)
	if c == (ComponentDetails{}) {
		return nil
	}
	return &c
}

func normalizeDeploymentStruct(in *DeploymentDetails) *DeploymentDetails {
	if in == nil {
		return nil
	}
	d := *in
	d.FileName = normalizeScalar(d.FileName)
	d.DeploymentLocation = normalizeScalar(d.DeploymentLocation)
	d.ExecutionLocation = normalizeScalar(d.ExecutionLocation)
	if d == (DeploymentDetails{}) {
		return nil
	}
	return &d
}

func normalizeRequirementStruct(in *RequirementDetails) *RequirementDetails {
	if in == nil {
		return nil
	}
	r := *in
	r.RequirementID = normalizeScalar(r.RequirementID)
	r.Text = normalizeMultiline(r.Text)
	r.Source = normalizeScalar(r.Source)
	r.Kind = normalizeSentinelScalar(r.Kind)
	r.VerifyMethod = normalizeSentinelScalar(r.VerifyMethod)
	r.Risk = normalizeSentinelScalar(r.Risk)
	r.ParentRequirementKey = normalizeScalar(r.ParentRequirementKey)
	if r == (RequirementDetails{}) {
		return nil
	}
	return &r
}

func normalizeTestCaseStruct(in *TestCaseDetails) *TestCaseDetails {
	if in == nil {
		return nil
	}
	tc := TestCaseDetails{
		ModelKey:  normalizeScalar(in.ModelKey),
		ModelName: normalizeScalar(in.ModelName),
		Steps:     normalizeTestCaseSteps(in.Steps),
	}
	if tc.ModelKey == "" && tc.ModelName == "" && len(tc.Steps) == 0 {
		return nil
	}
	return &tc
}

func normalizeTestCaseSteps(in []TestCaseStep) []TestCaseStep {
	if len(in) == 0 {
		return nil
	}
	out := make([]TestCaseStep, len(in))
	for i, s := range in {
		out[i] = TestCaseStep{
			Name:            normalizeScalar(s.Name),
			Procedure:       normalizeMultiline(s.Procedure),
			ExpectedResults: normalizeMultiline(s.ExpectedResults),
			Steps:           normalizeTestCaseSteps(s.Steps),
		}
	}
	return out
}

func normalizeAssocEndStruct(in *AssociationEnd) *AssociationEnd {
	if in == nil {
		return nil
	}
	e := AssociationEnd{
		Name:            normalizeScalar(in.Name),
		Multiplicity:    normalizeSentinelScalar(in.Multiplicity),
		AggregationKind: normalizeSentinelScalar(in.AggregationKind),
		Navigable:       cloneBoolPtr(in.Navigable),
		Visibility:      normalizeSentinelScalar(in.Visibility),
		IsLeaf:          in.IsLeaf,
	}
	if e.Name == "" && e.Multiplicity == "" && e.AggregationKind == "" && e.Navigable == nil && e.Visibility == "" && !e.IsLeaf {
		return nil
	}
	return &e
}

func stripControlChars(s string) string {
	var b strings.Builder
	b.Grow(len(s))
	for i := 0; i < len(s); i++ {
		if s[i] == '\r' {
			if i+1 < len(s) && s[i+1] == '\n' {
				i++
			}
			b.WriteByte('\n')
			continue
		}
		if s[i] < 0x20 && s[i] != '\n' && s[i] != '\t' {
			continue
		}
		if s[i] == 0x7f {
			continue
		}
		b.WriteByte(s[i])
	}
	return b.String()
}

func normalizeScalar(s string) string {
	if s == "" {
		return ""
	}
	return strings.TrimSpace(stripControlChars(s))
}

func normalizeSentinelScalar(s string) string {
	n := normalizeScalar(s)
	if strings.EqualFold(n, "unspecified") {
		return ""
	}
	return n
}

func normalizeMultiline(s string) string {
	if s == "" {
		return ""
	}
	clean := stripControlChars(s)
	lines := strings.Split(clean, "\n")
	for i, line := range lines {
		lines[i] = strings.TrimRightFunc(line, func(r rune) bool {
			return unicode.IsSpace(r)
		})
	}
	start := 0
	for start < len(lines) && lines[start] == "" {
		start++
	}
	end := len(lines)
	for end > start && lines[end-1] == "" {
		end--
	}
	if start >= end {
		return ""
	}
	return strings.Join(lines[start:end], "\n")
}

func normalizeStringsSlice(in []string) []string {
	out := make([]string, 0, len(in))
	for _, s := range in {
		if n := normalizeScalar(s); n != "" {
			out = append(out, n)
		}
	}
	return out
}

func normalizeSortedStrings(in []string) []string {
	if len(in) == 0 {
		return nil
	}
	return dedupeAndSort(normalizeStringsSlice(in))
}

func dedupeAndSort(in []string) []string {
	if len(in) == 0 {
		return nil
	}
	out := make([]string, len(in))
	copy(out, in)
	sort.Strings(out)
	w := 0
	for _, s := range out {
		if s == "" {
			continue
		}
		if w == 0 || out[w-1] != s {
			out[w] = s
			w++
		}
	}
	if w == 0 {
		return nil
	}
	return out[:w]
}

func boolVal(p *bool) bool {
	return p != nil && *p
}

func cloneBoolPtr(p *bool) *bool {
	if p == nil {
		return nil
	}
	v := *p
	return &v
}

func sortElements(elements []Element) {
	sort.Slice(elements, func(i, j int) bool {
		a, b := elements[i], elements[j]
		if a.ParentKey != b.ParentKey {
			return a.ParentKey < b.ParentKey
		}
		if a.ModelType != b.ModelType {
			return a.ModelType < b.ModelType
		}
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		return a.Key < b.Key
	})
}

func sortTaggedValues(tvs []TaggedValue) {
	sort.Slice(tvs, func(i, j int) bool {
		a, b := tvs[i], tvs[j]
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		if a.Type != b.Type {
			return a.Type < b.Type
		}
		if a.Value != b.Value {
			return a.Value < b.Value
		}
		if a.TargetKey != b.TargetKey {
			return a.TargetKey < b.TargetKey
		}
		return a.Stereotype < b.Stereotype
	})
}

func sortOperations(ops []Operation) {
	paramSig := func(ps []Parameter) string {
		parts := make([]string, len(ps))
		for i, p := range ps {
			parts[i] = p.Type
		}
		return strings.Join(parts, ",")
	}
	sort.Slice(ops, func(i, j int) bool {
		a, b := ops[i], ops[j]
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		pa, pb := paramSig(a.Parameters), paramSig(b.Parameters)
		if pa != pb {
			return pa < pb
		}
		return a.ReturnType < b.ReturnType
	})
}

func sortRelationships(rels []Relationship) {
	sort.Slice(rels, func(i, j int) bool {
		a, b := rels[i], rels[j]
		if a.ModelType != b.ModelType {
			return a.ModelType < b.ModelType
		}
		if a.SourceKey != b.SourceKey {
			return a.SourceKey < b.SourceKey
		}
		if a.TargetKey != b.TargetKey {
			return a.TargetKey < b.TargetKey
		}
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		return a.Key < b.Key
	})
}

func sortDiagrams(diags []Diagram) {
	sort.Slice(diags, func(i, j int) bool {
		a, b := diags[i], diags[j]
		if a.DiagramType != b.DiagramType {
			return a.DiagramType < b.DiagramType
		}
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		return a.Key < b.Key
	})
}

func sortDiagramNodes(nodes []DiagramNode) {
	sort.Slice(nodes, func(i, j int) bool {
		a, b := nodes[i], nodes[j]
		if a.ParentNodeKey != b.ParentNodeKey {
			return a.ParentNodeKey < b.ParentNodeKey
		}
		if a.ShapeType != b.ShapeType {
			return a.ShapeType < b.ShapeType
		}
		if a.ElementKey != b.ElementKey {
			return a.ElementKey < b.ElementKey
		}
		return a.NodeKey < b.NodeKey
	})
}

func sortDiagramEdges(edges []DiagramEdge) {
	sort.Slice(edges, func(i, j int) bool {
		a, b := edges[i], edges[j]
		if a.ModelType != b.ModelType {
			return a.ModelType < b.ModelType
		}
		if a.SourceNodeKey != b.SourceNodeKey {
			return a.SourceNodeKey < b.SourceNodeKey
		}
		if a.TargetNodeKey != b.TargetNodeKey {
			return a.TargetNodeKey < b.TargetNodeKey
		}
		if a.Name != b.Name {
			return a.Name < b.Name
		}
		if a.RelationshipKey != b.RelationshipKey {
			return a.RelationshipKey < b.RelationshipKey
		}
		return strings.Join(a.Stereotypes, ",") < strings.Join(b.Stereotypes, ",")
	})
}

// canonicalJSONEqual reports whether two values serialize to byte-identical canonical JSON.
func canonicalJSONEqual(a, b any) bool {
	ab, errA := json.Marshal(a)
	bb, errB := json.Marshal(b)
	if errA != nil || errB != nil {
		return false
	}
	ca, errA := canonicalizeRawJSON(ab)
	cb, errB := canonicalizeRawJSON(bb)
	if errA != nil || errB != nil {
		return false
	}
	return bytes.Equal(ca, cb)
}
