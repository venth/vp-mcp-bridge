//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"strings"
	"testing"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestSnapshotServerVsClientProjectionParityE2E(t *testing.T) {
	requireBridgeOnline(t)

	ctx, cancel := context.WithTimeout(context.Background(), 90*time.Second)
	defer cancel()

	client, err := vpclient.NewClient(testEnv.baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}

	projectWire, err := client.GetProjectSnapshot(ctx, vpclient.SnapshotOptions{})
	if err != nil {
		t.Fatalf("GetProjectSnapshot failed: %v", err)
	}

	orphanedCycleGenPaths := e2e.FindOrphanedGeneralizationCyclePaths(projectWire)
	if len(orphanedCycleGenPaths) > 4 {
		t.Fatalf("expected at most 4 allowlisted orphaned cyclic Generalization paths, got %d: %v",
			len(orphanedCycleGenPaths), orphanedCycleGenPaths)
	}
	var unexpectedViolations []modeldiff.WireViolation
	for _, v := range modeldiff.ValidateWire(projectWire) {
		if v.Code == "DANGLING_REF" && orphanedCycleGenPaths[v.Path] {
			continue
		}
		unexpectedViolations = append(unexpectedViolations, v)
	}
	if len(unexpectedViolations) != 0 {
		t.Fatalf("project wire violated invariants (%d): %v", len(unexpectedViolations), unexpectedViolations)
	}

	projectCanon, err := modeldiff.Canonicalize(projectWire, modeldiff.CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize(projectWire) failed: %v", err)
	}

	if len(projectWire.Diagrams) == 0 {
		t.Fatal("expected at least one diagram in sample.vpp")
	}

	knownOutOfScopeSubDiagramDiagrams := map[string]bool{
		"Order Fulfillment (BPMN)": true,
		"System Use Cases":         true,
	}
	relaxedCount := 0
	coveredStrict := make(map[string]int)
	for _, diag := range projectWire.Diagrams {
		diag := diag

		t.Run(diag.DiagramType+"/"+diag.Name, func(t *testing.T) {
			diagWire, err := client.GetDiagramSnapshot(ctx, diag.ID, vpclient.SnapshotOptions{})
			if err != nil {
				t.Fatalf("GetDiagramSnapshot(%s / %q) failed: %v", diag.ID, diag.Name, err)
			}
			if vs := modeldiff.ValidateWire(diagWire); len(vs) != 0 {
				t.Fatalf("diagram %s (%q) wire violated invariants (%d): %v", diag.ID, diag.Name, len(vs), vs)
			}
			diagCanon, err := modeldiff.Canonicalize(diagWire, modeldiff.CanonicalizeOptions{})
			if err != nil {
				t.Fatalf("Canonicalize(diagram %q) failed: %v", diag.Name, err)
			}

			outOfScopeSubDiagrams := countOutOfScopeSubDiagramRefs(diagWire)
			if len(diagCanon.Warnings) != outOfScopeSubDiagrams {
				t.Fatalf("expected %d canonicalization warning(s) (out-of-scope subDiagramIds) for diagram %q, got %d: %v",
					outOfScopeSubDiagrams, diag.Name, len(diagCanon.Warnings), diagCanon.Warnings)
			}
			for _, w := range diagCanon.Warnings {
				if !strings.Contains(w, ".subDiagramIds[") {
					t.Fatalf("unexpected non-subDiagramIds canonicalization warning for diagram %q: %s", diag.Name, w)
				}
			}

			if diagCanon.Snapshot.Scope.RootDiagramKey == "" {
				t.Fatalf("expected non-empty Scope.RootDiagramKey for diagram %q", diag.Name)
			}
			report, err := modeldiff.Compare(projectCanon.Snapshot, diagCanon.Snapshot, modeldiff.CompareOptions{
				Mode:          modeldiff.ModeGolden,
				DiagramFilter: diagCanon.Snapshot.Scope.RootDiagramKey,
			})
			if err != nil {
				t.Fatalf("Compare(project filtered by %q, server diagram snapshot) failed: %v", diagCanon.Snapshot.Scope.RootDiagramKey, err)
			}

			if outOfScopeSubDiagrams == 0 {
				if !report.Equal {
					t.Fatalf("server-vs-client projection parity mismatch for %s %q (changes=%d):\n%s",
						diag.DiagramType, diag.Name, report.Summary.Total, modeldiff.FormatText(report))
				}
				coveredStrict[diag.DiagramType]++
				return
			}

			if !knownOutOfScopeSubDiagramDiagrams[diag.Name] {
				t.Fatalf("unexpected diagram %s %q entered relaxed out-of-scope subDiagramIds parity branch", diag.DiagramType, diag.Name)
			}
			relaxedCount++
			if relaxedCount > 2 {
				t.Fatalf("relaxed out-of-scope subDiagramIds parity branch exceeded max 2 diagrams (got %d)", relaxedCount)
			}

			// Known wire limitation: GET /diagrams/{id}/snapshot only includes the root diagram in diagrams[],
			// so subDiagramIds pointing to other diagrams resolve to ~dangling in diagram-scoped canonicalization
			// while project-scoped canonicalization resolves them to their semantic DiagramType:Name keys.
			// Verify report.Changes matches the exact set of elements with out-of-scope SubDiagramIDs
			// and ch.After equals the exact transformed ch.Before (out-of-scope keys -> ~dangling, deduped & sorted).
			expectedEntityKeys := outOfScopeSubDiagramElementKeys(diagWire, diagCanon.Snapshot)
			inScopeDiagKeys := make(map[string]bool, len(diagCanon.Snapshot.Diagrams))
			for _, d := range diagCanon.Snapshot.Diagrams {
				inScopeDiagKeys[d.Key] = true
			}
			if len(report.Changes) != len(expectedEntityKeys) {
				t.Fatalf("expected %d subDiagramKeys parity delta(s) for %s %q, got %d:\n%s",
					len(expectedEntityKeys), diag.DiagramType, diag.Name, len(report.Changes), modeldiff.FormatText(report))
			}
			seenEntityKeys := make(map[string]bool, len(report.Changes))
			for _, ch := range report.Changes {
				if ch.Section != "elements" || ch.Kind != modeldiff.ChangeModified || ch.FieldPath != "subDiagramKeys" {
					t.Fatalf("unexpected non-subDiagramKeys parity mismatch for %s %q:\n%s",
						diag.DiagramType, diag.Name, modeldiff.FormatText(report))
				}
				if !expectedEntityKeys[ch.EntityKey] || seenEntityKeys[ch.EntityKey] {
					t.Fatalf("unexpected entityKey %q in subDiagramKeys parity delta for %s %q (expected %v)",
						ch.EntityKey, diag.DiagramType, diag.Name, expectedEntityKeys)
				}
				seenEntityKeys[ch.EntityKey] = true

				wantAfter := expectedTransformedSubDiagramKeys(ch.Before, inScopeDiagKeys)
				if ch.After != wantAfter {
					t.Fatalf("subDiagramKeys parity delta mismatch for %s %q element %s: before=%q after=%q, want %q",
						diag.DiagramType, diag.Name, ch.EntityKey, ch.Before, ch.After, wantAfter)
				}
			}
			t.Logf("diagram %s %q matched with only %d known out-of-scope subDiagramKeys delta(s)", diag.DiagramType, diag.Name, len(report.Changes))
		})
	}

	t.Logf("verified strict 0-diff server-vs-client projection parity across %d diagram(s): %v", len(projectWire.Diagrams), coveredStrict)
	if coveredStrict["ClassDiagram"] == 0 {
		t.Fatalf("expected at least one strict ClassDiagram in sample.vpp, covered=%v", coveredStrict)
	}
	if coveredStrict["InteractionDiagram"] == 0 {
		t.Fatalf("expected at least one strict InteractionDiagram in sample.vpp, covered=%v", coveredStrict)
	}
	if coveredStrict["BusinessProcessDiagram"] == 0 {
		t.Fatalf("expected at least one strict BusinessProcessDiagram in sample.vpp, covered=%v", coveredStrict)
	}
}

func countOutOfScopeSubDiagramRefs(diagWire *vpclient.SnapshotWire) int {
	diagIDs := make(map[string]bool, len(diagWire.Diagrams))
	for _, d := range diagWire.Diagrams {
		diagIDs[d.ID] = true
	}
	count := 0
	for _, el := range diagWire.Elements {
		for _, sid := range el.SubDiagramIDs {
			if sid != "" && !diagIDs[sid] {
				count++
			}
		}
	}
	return count
}

func outOfScopeSubDiagramElementKeys(diagWire *vpclient.SnapshotWire, diagSnap modeldiff.Snapshot) map[string]bool {
	diagIDs := make(map[string]bool, len(diagWire.Diagrams))
	for _, d := range diagWire.Diagrams {
		diagIDs[d.ID] = true
	}
	idToKey := make(map[string]string, len(diagSnap.Elements))
	for _, el := range diagSnap.Elements {
		if el.VpID != "" {
			idToKey[el.VpID] = el.Key
		}
	}
	out := make(map[string]bool)
	for _, el := range diagWire.Elements {
		for _, sid := range el.SubDiagramIDs {
			if sid != "" && !diagIDs[sid] {
				if key, ok := idToKey[el.ID]; ok {
					out[key] = true
				}
				break
			}
		}
	}
	return out
}

func expectedTransformedSubDiagramKeys(beforeCSV string, inScopeDiagKeys map[string]bool) string {
	if beforeCSV == "" {
		return ""
	}
	parts := strings.Split(beforeCSV, ",")
	seen := make(map[string]bool, len(parts))
	out := make([]string, 0, len(parts))
	for _, k := range parts {
		if k == "" {
			continue
		}
		mapped := k
		if !inScopeDiagKeys[k] {
			mapped = modeldiff.DanglingRef
		}
		if !seen[mapped] {
			seen[mapped] = true
			out = append(out, mapped)
		}
	}
	sort.Strings(out)
	return strings.Join(out, ",")
}

func runBridgeCLI(t *testing.T, args ...string) (int, string, string) {
	t.Helper()
	cmd := exec.Command(testEnv.binPath, args...)
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr
	err := cmd.Run()
	if err == nil {
		return 0, stdout.String(), stderr.String()
	}
	var exitErr *exec.ExitError
	if errors.As(err, &exitErr) {
		return exitErr.ExitCode(), stdout.String(), stderr.String()
	}
	t.Fatalf("exec %s %v failed: %v", testEnv.binPath, args, err)
	return -1, "", ""
}

func TestSnapshotAndDiffCLISmokeE2E(t *testing.T) {
	requireBridgeOnline(t)

	dir := t.TempDir()
	snap1Path := filepath.Join(dir, "core-domain-1.json")
	snap2Path := filepath.Join(dir, "core-domain-2.json")

	code, stdout, stderr := runBridgeCLI(t, "snapshot", "--bridge-url", testEnv.baseURL, "--diagram", "Core Domain", "-o", snap1Path)
	if code != 0 {
		t.Fatalf("snapshot #1 exited %d (stdout=%q stderr=%q)", code, stdout, stderr)
	}
	if stdout != "" {
		t.Fatalf("expected empty stdout with -o, got %q", stdout)
	}

	code, stdout, stderr = runBridgeCLI(t, "snapshot", "--bridge-url", testEnv.baseURL, "--diagram", "Core Domain", "-o", snap2Path)
	if code != 0 {
		t.Fatalf("snapshot #2 exited %d (stdout=%q stderr=%q)", code, stdout, stderr)
	}

	// Identical snapshots -> exit 0.
	code, stdout, stderr = runBridgeCLI(t, "diff", snap1Path, snap2Path, "--mode", "golden")
	if code != 0 {
		t.Fatalf("diff identical snapshots exited %d (stdout=%q stderr=%q)", code, stdout, stderr)
	}
	if !strings.Contains(stdout, "No differences") {
		t.Fatalf("expected 'No differences' in diff stdout, got %q", stdout)
	}

	// Live diff against the running VP bridge -> exit 0.
	code, stdout, stderr = runBridgeCLI(t, "diff", snap1Path, "--live", "--bridge-url", testEnv.baseURL, "--diagram", "Core Domain", "--mode", "golden")
	if code != 0 {
		t.Fatalf("diff --live exited %d (stdout=%q stderr=%q)", code, stdout, stderr)
	}

	// Mutated snapshot -> exit 1 with valid JSON DiffReport.
	raw, err := os.ReadFile(snap1Path)
	if err != nil {
		t.Fatalf("read %s: %v", snap1Path, err)
	}
	var snap modeldiff.Snapshot
	if err := json.Unmarshal(raw, &snap); err != nil {
		t.Fatalf("unmarshal %s: %v", snap1Path, err)
	}

	// Verify AssertMatchesGoldenSnapshot helper passes on live exported snapshot.
	e2e.AssertMatchesGoldenSnapshot(t, snap, snap1Path, modeldiff.CompareOptions{Mode: modeldiff.ModeGolden})

	mutated := snap
	if len(mutated.Elements) == 0 {
		t.Fatal("expected at least one element in Core Domain snapshot")
	}
	mutated.Elements = append([]modeldiff.Element(nil), snap.Elements...)
	mutated.Elements[0].Documentation = "mutated-for-cli-smoke-test"
	mutatedBytes, err := json.MarshalIndent(mutated, "", "  ")
	if err != nil {
		t.Fatalf("marshal mutated snapshot: %v", err)
	}
	snap3Path := filepath.Join(dir, "core-domain-mutated.json")
	if err := os.WriteFile(snap3Path, mutatedBytes, 0o644); err != nil {
		t.Fatalf("write %s: %v", snap3Path, err)
	}

	code, stdout, stderr = runBridgeCLI(t, "diff", snap1Path, snap3Path, "--mode", "golden", "--format", "json")
	if code != 1 {
		t.Fatalf("diff mutated snapshots exited %d, want 1 (stdout=%q stderr=%q)", code, stdout, stderr)
	}
	var rep modeldiff.DiffReport
	if err := json.Unmarshal([]byte(stdout), &rep); err != nil {
		t.Fatalf("diff --format json stdout invalid: %v\n%s", err, stdout)
	}
	if rep.Equal || rep.Summary.Total == 0 {
		t.Fatalf("expected non-equal diff report with changes > 0, got %+v", rep)
	}
}
