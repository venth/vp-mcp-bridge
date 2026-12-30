package e2e_test

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

type spyTB struct {
	testing.TB
	failed   bool
	messages []string
}

func (s *spyTB) Helper() {}

func (s *spyTB) Errorf(format string, args ...any) {
	s.failed = true
	s.messages = append(s.messages, fmt.Sprintf(format, args...))
}

func (s *spyTB) Fatalf(format string, args ...any) {
	s.failed = true
	s.messages = append(s.messages, fmt.Sprintf(format, args...))
}

func makeTestSnapshot(t *testing.T, className, doc string) modeldiff.Snapshot {
	t.Helper()
	wire := &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Metadata: vpclient.SnapshotMetadata{
			ProjectName:   "GoldenTest",
			VpVersion:     "18.1",
			PluginVersion: "0.5.0",
		},
		Elements: []vpclient.SnapshotElement{
			{
				ID:            "cls-id-" + className,
				ModelType:     "Class",
				Name:          className,
				Documentation: doc,
				Stereotypes:   []string{},
				SubDiagramIDs: []string{},
			},
		},
		Relationships: []vpclient.SnapshotRelationship{},
		Diagrams:      []vpclient.SnapshotDiagram{},
		Artifacts:     map[string]any{},
	}
	res, err := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize: %v", err)
	}
	return res.Snapshot
}

func TestAssertMatchesGoldenSnapshot(t *testing.T) {
	t.Run("creates golden when VP_UPDATE_GOLDEN=1 and passes on subsequent check", func(t *testing.T) {
		goldenPath := filepath.Join(t.TempDir(), "golden", "order.json")
		expected := makeTestSnapshot(t, "Order", "Initial doc")

		t.Setenv(e2e.EnvUpdateGolden, "1")
		spy := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy, expected, goldenPath, modeldiff.CompareOptions{})
		if spy.failed {
			t.Fatalf("unexpected failure during golden update: %v", spy.messages)
		}

		if _, err := os.Stat(goldenPath); err != nil {
			t.Fatalf("expected golden file created at %s: %v", goldenPath, err)
		}

		t.Setenv(e2e.EnvUpdateGolden, "")
		// Different vpId should still pass in default ModeGolden.
		actual := makeTestSnapshot(t, "Order", "Initial doc")
		actual.Elements[0].VpID = "completely-different-vp-id"
		spy2 := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy2, actual, goldenPath, modeldiff.CompareOptions{})
		if spy2.failed {
			t.Fatalf("expected matching snapshot to pass, got failures: %v", spy2.messages)
		}
	})

	t.Run("fails with formatted diff output on semantic mismatch", func(t *testing.T) {
		goldenPath := filepath.Join(t.TempDir(), "order.json")
		expected := makeTestSnapshot(t, "Order", "Initial doc")

		t.Setenv(e2e.EnvUpdateGolden, "true")
		e2e.AssertMatchesGoldenSnapshot(t, expected, goldenPath, modeldiff.CompareOptions{})

		t.Setenv(e2e.EnvUpdateGolden, "")
		actual := makeTestSnapshot(t, "Invoice", "Initial doc")
		spy := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy, actual, goldenPath, modeldiff.CompareOptions{})
		if !spy.failed {
			t.Fatal("expected AssertMatchesGoldenSnapshot to fail on semantic mismatch")
		}
		joined := strings.Join(spy.messages, "\n")
		if !strings.Contains(joined, "Differences found") || !strings.Contains(joined, "Invoice") {
			t.Fatalf("expected diff diagnostic mentioning Invoice, got:\n%s", joined)
		}
	})

	t.Run("respects IgnoreDocumentation option", func(t *testing.T) {
		goldenPath := filepath.Join(t.TempDir(), "order-docs.json")
		expected := makeTestSnapshot(t, "Order", "Doc A")

		t.Setenv(e2e.EnvUpdateGolden, "1")
		e2e.AssertMatchesGoldenSnapshot(t, expected, goldenPath, modeldiff.CompareOptions{})

		t.Setenv(e2e.EnvUpdateGolden, "")
		actual := makeTestSnapshot(t, "Order", "Doc B")
		spy := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy, actual, goldenPath, modeldiff.CompareOptions{
			IgnoreDocumentation: true,
		})
		if spy.failed {
			t.Fatalf("expected IgnoreDocumentation=true to pass, got: %v", spy.messages)
		}
	})

	t.Run("fails cleanly on missing or malformed golden file", func(t *testing.T) {
		t.Setenv(e2e.EnvUpdateGolden, "")
		actual := makeTestSnapshot(t, "Order", "")

		spyMissing := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spyMissing, actual, filepath.Join(t.TempDir(), "missing.json"), modeldiff.CompareOptions{})
		if !spyMissing.failed || !strings.Contains(strings.Join(spyMissing.messages, "\n"), e2e.EnvUpdateGolden) {
			t.Fatalf("expected missing golden failure mentioning %s, got failed=%v msgs=%v", e2e.EnvUpdateGolden, spyMissing.failed, spyMissing.messages)
		}

		badPath := filepath.Join(t.TempDir(), "bad.json")
		if err := os.WriteFile(badPath, []byte("{broken"), 0o644); err != nil {
			t.Fatal(err)
		}
		spyBad := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spyBad, actual, badPath, modeldiff.CompareOptions{})
		if !spyBad.failed {
			t.Fatal("expected malformed golden file to fail")
		}
	})

	t.Run("rejects invalid Mode even when VP_UPDATE_GOLDEN=1", func(t *testing.T) {
		goldenPath := filepath.Join(t.TempDir(), "invalid-mode.json")
		actual := makeTestSnapshot(t, "Order", "")

		t.Setenv(e2e.EnvUpdateGolden, "1")
		spy := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy, actual, goldenPath, modeldiff.CompareOptions{
			Mode: modeldiff.CompareMode("bogus"),
		})
		if !spy.failed {
			t.Fatal("expected invalid Mode to fail under VP_UPDATE_GOLDEN=1")
		}
		if _, err := os.Stat(goldenPath); !os.IsNotExist(err) {
			t.Fatalf("expected golden file not to be written on invalid Mode, stat err=%v", err)
		}
	})

	t.Run("rejects non-empty DiagramFilter when VP_UPDATE_GOLDEN=1", func(t *testing.T) {
		goldenPath := filepath.Join(t.TempDir(), "filtered-update.json")
		actual := makeTestSnapshot(t, "Order", "")

		t.Setenv(e2e.EnvUpdateGolden, "1")
		spy := &spyTB{TB: t}
		e2e.AssertMatchesGoldenSnapshot(spy, actual, goldenPath, modeldiff.CompareOptions{
			DiagramFilter: "Core Domain",
		})
		if !spy.failed {
			t.Fatal("expected non-empty DiagramFilter to fail under VP_UPDATE_GOLDEN=1")
		}
		joined := strings.Join(spy.messages, "\n")
		if !strings.Contains(strings.ToLower(joined), "diagram-scoped") {
			t.Fatalf("expected failure message to instruct passing a diagram-scoped snapshot, got:\n%s", joined)
		}
		if _, err := os.Stat(goldenPath); !os.IsNotExist(err) {
			t.Fatalf("expected golden file not to be written when DiagramFilter is set, stat err=%v", err)
		}
	})
}
