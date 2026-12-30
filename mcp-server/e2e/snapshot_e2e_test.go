//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

var forbiddenSnapshotKeys = map[string]bool{
	"bounds":   true,
	"x":        true,
	"y":        true,
	"width":    true,
	"height":   true,
	"points":   true,
	"fontSize": true,
	"color":    true,
}

func assertNoForbiddenSnapshotKeys(t *testing.T, v any, path string) {
	t.Helper()
	switch node := v.(type) {
	case map[string]any:
		for k, val := range node {
			childPath := path + "." + k
			if forbiddenSnapshotKeys[k] {
				t.Fatalf("forbidden geometry/styling key %q found at %s", k, childPath)
			}
			assertNoForbiddenSnapshotKeys(t, val, childPath)
		}
	case []any:
		for i, item := range node {
			assertNoForbiddenSnapshotKeys(t, item, path+"["+strconv.Itoa(i)+"]")
		}
	}
}

func fetchRawSnapshot(t *testing.T, url string) []byte {
	t.Helper()
	httpClient := &http.Client{Timeout: vpclient.SnapshotTimeout}
	resp, err := httpClient.Get(url)
	if err != nil {
		t.Fatalf("GET %s failed: %v", url, err)
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatalf("read body from %s failed: %v", url, err)
	}
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("GET %s returned HTTP %d: %s", url, resp.StatusCode, strings.TrimSpace(string(body)))
	}
	return body
}

func TestSnapshotWireContractAndDeterminismE2E(t *testing.T) {
	requireBridgeOnline(t)

	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	// 1. Raw JSON hygiene & determinism
	raw1 := fetchRawSnapshot(t, testEnv.baseURL+"/snapshot")
	raw2 := fetchRawSnapshot(t, testEnv.baseURL+"/snapshot")
	if !bytes.Equal(raw1, raw2) {
		t.Fatalf("repeated GET /snapshot calls were not byte-identical (%d vs %d bytes)", len(raw1), len(raw2))
	}

	var ast map[string]any
	if err := json.Unmarshal(raw1, &ast); err != nil {
		t.Fatalf("unmarshal raw snapshot AST: %v", err)
	}
	assertNoForbiddenSnapshotKeys(t, ast, "$")

	metaObj, ok := ast["metadata"].(map[string]any)
	if !ok {
		t.Fatalf("expected metadata object, got %T", ast["metadata"])
	}
	allowedMeta := map[string]bool{"projectName": true, "vpVersion": true, "pluginVersion": true}
	for k := range metaObj {
		if !allowedMeta[k] {
			t.Fatalf("unexpected metadata key %q in snapshot (must contain only projectName, vpVersion, pluginVersion)", k)
		}
	}
	artifactsObj, ok := ast["artifacts"].(map[string]any)
	if !ok || len(artifactsObj) != 0 {
		t.Fatalf("expected empty artifacts object {}, got %#v", ast["artifacts"])
	}

	// 2. Typed client project snapshot decoding & semantic gap verification
	snap, err := client.GetProjectSnapshot(ctx, vpclient.SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetProjectSnapshot failed: %v", err)
	}
	if snap.WireVersion != 1 {
		t.Fatalf("expected wireVersion=1, got %d", snap.WireVersion)
	}
	if snap.Scope.Kind != "project" || snap.Scope.RootDiagramID != "" {
		t.Fatalf("unexpected scope: %+v", snap.Scope)
	}
	if snap.Metadata.ProjectName == "" || snap.Metadata.PluginVersion == "" {
		t.Fatalf("expected populated metadata, got %+v", snap.Metadata)
	}
	if strings.ContainsAny(snap.Metadata.ProjectName, "/\\") || strings.Contains(strings.ToLower(snap.Metadata.ProjectName), ".vpp") {
		t.Fatalf("metadata.projectName leaked path or .vpp filename: %q", snap.Metadata.ProjectName)
	}
	if len(snap.Elements) == 0 || len(snap.Relationships) == 0 || len(snap.Diagrams) == 0 {
		t.Fatalf("expected non-empty snapshot contents: elements=%d rels=%d diagrams=%d",
			len(snap.Elements), len(snap.Relationships), len(snap.Diagrams))
	}

	elemByID := make(map[string]vpclient.SnapshotElement, len(snap.Elements))
	var orderService *vpclient.SnapshotElement
	for i := range snap.Elements {
		el := &snap.Elements[i]
		elemByID[el.ID] = *el
		if el.ModelType == "Class" && el.Name == "OrderService" {
			orderService = el
		}
	}
	if orderService == nil {
		t.Fatal("expected Class OrderService in sample.vpp snapshot")
	}
	if !containsString(orderService.Stereotypes, "service") {
		t.Fatalf("expected stereotype 'service' on OrderService, got %v", orderService.Stereotypes)
	}
	if orderService.Documentation == "" {
		t.Fatal("expected documentation on OrderService when includeDocs defaults to true")
	}
	if len(orderService.TaggedValues) < 2 {
		t.Fatalf("expected tagged values (owner, tier) on OrderService, got %+v", orderService.TaggedValues)
	}
	foundAttr := false
	for _, attr := range orderService.Attributes {
		if attr.Name == "maxRetries" {
			foundAttr = true
			break
		}
	}
	if !foundAttr {
		t.Fatalf("expected attribute maxRetries on OrderService, got %+v", orderService.Attributes)
	}
	foundOp := false
	for _, op := range orderService.Operations {
		if op.Name == "placeOrder" {
			foundOp = true
			break
		}
	}
	if !foundOp {
		t.Fatalf("expected operation placeOrder on OrderService, got %+v", orderService.Operations)
	}
	domainPkg, ok := elemByID[orderService.ParentID]
	if !ok || domainPkg.Name != "domain" {
		t.Fatalf("expected OrderService parent package 'domain', got %+v (exists=%v)", domainPkg, ok)
	}
	corePkg, ok := elemByID[domainPkg.ParentID]
	if !ok || corePkg.Name != "core" {
		t.Fatalf("expected domain parent package 'core', got %+v (exists=%v)", corePkg, ok)
	}

	relByID := make(map[string]vpclient.SnapshotRelationship, len(snap.Relationships))
	foundNotifierAssoc := false
	for _, rel := range snap.Relationships {
		if rel.ID != "" {
			relByID[rel.ID] = rel
		}
		if rel.ModelType == "Association" && rel.Name == "notifier" {
			foundNotifierAssoc = true
			if rel.FromEnd == nil || rel.ToEnd == nil {
				t.Fatalf("expected non-nil fromEnd and toEnd on notifier Association, got %+v", rel)
			}
			if rel.FromEnd.AggregationKind != "none" || rel.ToEnd.AggregationKind != "none" {
				t.Fatalf("expected aggregationKind 'none' on notifier Association, got from=%q to=%q",
					rel.FromEnd.AggregationKind, rel.ToEnd.AggregationKind)
			}
		}
	}
	if !foundNotifierAssoc {
		t.Fatal("expected Association 'notifier' in sample.vpp snapshot")
	}

	var classDiagramID string
	var seqDiagramID string
	for _, diag := range snap.Diagrams {
		for _, node := range diag.Nodes {
			if node.ElementID != "" {
				if _, ok := elemByID[node.ElementID]; !ok {
					t.Fatalf("dangling node.elementId %q on diagram %q (%s) node %s (shapeType=%s)",
						node.ElementID, diag.Name, diag.DiagramType, node.NodeID, node.ShapeType)
				}
			}
		}
		for _, edge := range diag.Edges {
			if edge.RelationshipID != "" {
				if _, ok := relByID[edge.RelationshipID]; !ok {
					t.Fatalf("dangling edge.relationshipId %q on diagram %q (%s) edge %s (modelType=%s)",
						edge.RelationshipID, diag.Name, diag.DiagramType, edge.EdgeID, edge.ModelType)
				}
			}
		}
		if diag.DiagramType == "ClassDiagram" && diag.Name == "Core Domain" {
			classDiagramID = diag.ID
		}
		if diag.DiagramType == "InteractionDiagram" && diag.Name == "Order Checkout Flow" {
			seqDiagramID = diag.ID
			var seqIndices []int
			for _, edge := range diag.Edges {
				if edge.SequenceIndex != nil {
					seqIndices = append(seqIndices, *edge.SequenceIndex)
				}
			}
			if len(seqIndices) == 0 {
				t.Fatal("expected message edges with sequenceIndex on Order Checkout Flow")
			}
			for i, idx := range seqIndices {
				if idx != i {
					t.Fatalf("expected contiguous sequenceIndex starting at 0, got %v", seqIndices)
				}
			}
		}
	}
	if classDiagramID == "" {
		t.Fatal("expected ClassDiagram 'Core Domain' in sample.vpp snapshot")
	}
	if seqDiagramID == "" {
		t.Fatal("expected InteractionDiagram 'Order Checkout Flow' in sample.vpp snapshot")
	}

	// 3. includeDocs=false & includeTaggedValues=false
	falseFlag := false
	minimal, err := client.GetProjectSnapshot(ctx, vpclient.SnapshotOptions{
		IncludeDocs:         &falseFlag,
		IncludeTaggedValues: &falseFlag,
	})
	if err != nil {
		t.Fatalf("GetProjectSnapshot(false, false) failed: %v", err)
	}
	for _, el := range minimal.Elements {
		if el.Documentation != "" || len(el.TaggedValues) > 0 {
			t.Fatalf("expected no docs/taggedValues on element %s (%s), got doc=%q tv=%d",
				el.ID, el.Name, el.Documentation, len(el.TaggedValues))
		}
	}
	for _, rel := range minimal.Relationships {
		if rel.Documentation != "" || len(rel.TaggedValues) > 0 {
			t.Fatalf("expected no docs/taggedValues on relationship %s, got doc=%q tv=%d",
				rel.ID, rel.Documentation, len(rel.TaggedValues))
		}
	}
	for _, diag := range minimal.Diagrams {
		if diag.Documentation != "" {
			t.Fatalf("expected no docs on diagram %s, got doc=%q", diag.ID, diag.Documentation)
		}
	}

	// 4. Diagram-scoped snapshot transitive closure & 404 on unknown ID
	diagSnap, err := client.GetDiagramSnapshot(ctx, classDiagramID, vpclient.SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetDiagramSnapshot failed: %v", err)
	}
	if diagSnap.Scope.Kind != "diagram" || diagSnap.Scope.RootDiagramID != classDiagramID {
		t.Fatalf("unexpected diagram scope: %+v", diagSnap.Scope)
	}
	if len(diagSnap.Diagrams) != 1 || diagSnap.Diagrams[0].ID != classDiagramID {
		t.Fatalf("expected exactly 1 diagram %q, got %d", classDiagramID, len(diagSnap.Diagrams))
	}

	closedElems := make(map[string]vpclient.SnapshotElement, len(diagSnap.Elements))
	for _, el := range diagSnap.Elements {
		closedElems[el.ID] = el
	}
	closedRels := make(map[string]vpclient.SnapshotRelationship, len(diagSnap.Relationships))
	for _, rel := range diagSnap.Relationships {
		closedRels[rel.ID] = rel
	}
	for _, el := range diagSnap.Elements {
		if el.ParentID != "" {
			if _, ok := closedElems[el.ParentID]; !ok {
				t.Fatalf("dangling parentId %q on element %s (%s)", el.ParentID, el.ID, el.Name)
			}
		}
	}
	for _, rel := range diagSnap.Relationships {
		if rel.SourceID != "" {
			if _, ok := closedElems[rel.SourceID]; !ok {
				t.Fatalf("dangling sourceId %q on relationship %s", rel.SourceID, rel.ID)
			}
		}
		if rel.TargetID != "" {
			if _, ok := closedElems[rel.TargetID]; !ok {
				t.Fatalf("dangling targetId %q on relationship %s", rel.TargetID, rel.ID)
			}
		}
	}
	for _, node := range diagSnap.Diagrams[0].Nodes {
		if node.ElementID != "" {
			if _, ok := closedElems[node.ElementID]; !ok {
				t.Fatalf("dangling node.elementId %q on node %s", node.ElementID, node.NodeID)
			}
		}
	}
	for _, edge := range diagSnap.Diagrams[0].Edges {
		if edge.RelationshipID != "" {
			if _, ok := closedRels[edge.RelationshipID]; !ok {
				t.Fatalf("dangling edge.relationshipId %q on edge %s", edge.RelationshipID, edge.EdgeID)
			}
		}
	}
	hasDomain, hasCore := false, false
	for _, el := range diagSnap.Elements {
		if el.ModelType == "Package" && el.Name == "domain" {
			hasDomain = true
		}
		if el.ModelType == "Package" && el.Name == "core" {
			hasCore = true
		}
	}
	if !hasDomain || !hasCore {
		t.Fatalf("expected ancestor packages 'domain' and 'core' in diagram snapshot closure (domain=%v, core=%v)", hasDomain, hasCore)
	}

	// Also assert diagram-scoped referential integrity for InteractionDiagram "Order Checkout Flow"
	seqSnap, err := client.GetDiagramSnapshot(ctx, seqDiagramID, vpclient.SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetDiagramSnapshot(Order Checkout Flow) failed: %v", err)
	}
	if len(seqSnap.Diagrams) != 1 || seqSnap.Diagrams[0].ID != seqDiagramID {
		t.Fatalf("expected exactly 1 diagram %q, got %d", seqDiagramID, len(seqSnap.Diagrams))
	}
	seqElems := make(map[string]vpclient.SnapshotElement, len(seqSnap.Elements))
	for _, el := range seqSnap.Elements {
		seqElems[el.ID] = el
	}
	seqRels := make(map[string]vpclient.SnapshotRelationship, len(seqSnap.Relationships))
	for _, rel := range seqSnap.Relationships {
		if rel.ID != "" {
			seqRels[rel.ID] = rel
		}
	}
	for _, node := range seqSnap.Diagrams[0].Nodes {
		if node.ElementID != "" {
			if _, ok := seqElems[node.ElementID]; !ok {
				t.Fatalf("dangling node.elementId %q on Order Checkout Flow node %s (shapeType=%s)",
					node.ElementID, node.NodeID, node.ShapeType)
			}
		}
	}
	for _, edge := range seqSnap.Diagrams[0].Edges {
		if edge.RelationshipID != "" {
			if _, ok := seqRels[edge.RelationshipID]; !ok {
				t.Fatalf("dangling edge.relationshipId %q on Order Checkout Flow edge %s (modelType=%s)",
					edge.RelationshipID, edge.EdgeID, edge.ModelType)
			}
		}
	}

	_, err = client.GetDiagramSnapshot(ctx, "nonexistent-diagram-id", vpclient.SnapshotOptions{})
	var apiErr *vpclient.APIError
	if !errors.As(err, &apiErr) || apiErr.StatusCode != http.StatusNotFound {
		t.Fatalf("expected 404 APIError for unknown diagram ID, got %v", err)
	}

	// 5. modeldiff wire invariants, projection consistency across all diagrams, and canonical diff self-equality
	// Allow only orphaned cyclic Generalization endpoints leaked by TestDiagramLinterE2E/uml_class_valid_flawed_and_min_severity
	// (VP 18.1 throws StackOverflowError at v.cjy.bsf.a(:103) when deleting Generalizations in an active CycleA<->CycleB cycle,
	// leaving both sourceId and targetId dangling after clsA/clsB are deleted).
	orphanedCycleGenPaths := e2e.FindOrphanedGeneralizationCyclePaths(snap)
	if len(orphanedCycleGenPaths) > 4 {
		t.Fatalf("expected at most 4 allowlisted orphaned cyclic Generalization paths, got %d: %v",
			len(orphanedCycleGenPaths), orphanedCycleGenPaths)
	}
	var unexpectedViolations []modeldiff.WireViolation
	for _, v := range modeldiff.ValidateWire(snap) {
		if v.Code == "DANGLING_REF" && orphanedCycleGenPaths[v.Path] {
			continue
		}
		unexpectedViolations = append(unexpectedViolations, v)
	}
	if len(unexpectedViolations) != 0 {
		t.Fatalf("project wire violated invariants (%d): %v", len(unexpectedViolations), unexpectedViolations)
	}

	for _, d := range snap.Diagrams {
		diagWire, err := client.GetDiagramSnapshot(ctx, d.ID, vpclient.SnapshotOptions{})
		if err != nil {
			t.Fatalf("GetDiagramSnapshot(%s / %q) failed: %v", d.ID, d.Name, err)
		}
		if vs := modeldiff.ValidateWire(diagWire); len(vs) != 0 {
			t.Fatalf("diagram %s (%s %q) wire violated invariants (%d): %v", d.ID, d.DiagramType, d.Name, len(vs), vs)
		}
		if pvs := modeldiff.CheckDiagramProjectionConsistency(snap, diagWire); len(pvs) != 0 {
			t.Fatalf("diagram %s (%s %q) projection inconsistent (%d): %v", d.ID, d.DiagramType, d.Name, len(pvs), pvs)
		}
		if d.ID == classDiagramID || d.ID == seqDiagramID {
			dRes, err := modeldiff.Canonicalize(diagWire, modeldiff.CanonicalizeOptions{})
			if err != nil {
				t.Fatalf("Canonicalize(diagram %q) failed: %v", d.Name, err)
			}
			if len(dRes.Warnings) != 0 {
				t.Fatalf("expected 0 canonicalization warnings on diagram %q, got %v", d.Name, dRes.Warnings)
			}
			dSelf, err := modeldiff.Compare(dRes.Snapshot, dRes.Snapshot, modeldiff.CompareOptions{Mode: modeldiff.ModeGolden})
			if err != nil || !dSelf.Equal {
				t.Fatalf("expected ModeGolden self-compare Equal=true on diagram %q, got rep=%+v err=%v", d.Name, dSelf, err)
			}
		}
	}

	canonRes, err := modeldiff.Canonicalize(snap, modeldiff.CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize(projectWire) failed: %v", err)
	}
	if len(canonRes.Warnings) != len(orphanedCycleGenPaths) {
		t.Fatalf("expected %d canonicalization warnings (matching orphaned cyclic Generalizations), got %d: %v",
			len(orphanedCycleGenPaths), len(canonRes.Warnings), canonRes.Warnings)
	}
	for _, w := range canonRes.Warnings {
		matched := false
		for path := range orphanedCycleGenPaths {
			if strings.Contains(w, " at "+path+" replaced with ") {
				matched = true
				break
			}
		}
		if !matched {
			t.Fatalf("canonicalization warning %q did not map to an allowlisted orphaned cyclic Generalization path (%v)",
				w, orphanedCycleGenPaths)
		}
	}
	if canonRes.Snapshot.ContentHash == "" {
		t.Fatal("expected non-empty contentHash on canonicalized sample.vpp")
	}

	selfReport, err := modeldiff.Compare(canonRes.Snapshot, canonRes.Snapshot, modeldiff.CompareOptions{Mode: modeldiff.ModeGolden})
	if err != nil {
		t.Fatalf("ModeGolden self-compare failed: %v", err)
	}
	if !selfReport.Equal {
		t.Fatalf("expected ModeGolden self-compare Equal=true, got %+v", selfReport)
	}

	strippedRes, err := modeldiff.Canonicalize(snap, modeldiff.CanonicalizeOptions{StripIDs: true})
	if err != nil {
		t.Fatalf("Canonicalize(StripIDs=true) failed: %v", err)
	}
	if strippedRes.Snapshot.ContentHash != canonRes.Snapshot.ContentHash {
		t.Fatalf("StripIDs must not change contentHash: %s vs %s", strippedRes.Snapshot.ContentHash, canonRes.Snapshot.ContentHash)
	}
	strippedReport, err := modeldiff.Compare(canonRes.Snapshot, strippedRes.Snapshot, modeldiff.CompareOptions{Mode: modeldiff.ModeGolden})
	if err != nil {
		t.Fatalf("ModeGolden compare vs stripped snapshot failed: %v", err)
	}
	if !strippedReport.Equal {
		t.Fatalf("expected ModeGolden Equal=true vs stripped snapshot, got %+v", strippedReport)
	}
}

func containsString(items []string, target string) bool {
	for _, item := range items {
		if item == target {
			return true
		}
	}
	return false
}
