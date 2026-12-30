package e2e

import (
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/fsutil"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
)

// EnvUpdateGolden controls whether AssertMatchesGoldenSnapshot overwrites the
// golden fixture file with the normalized actual snapshot instead of comparing.
const EnvUpdateGolden = "VP_UPDATE_GOLDEN"

// AssertMatchesGoldenSnapshot compares got against the canonical golden snapshot
// stored at goldenPath using modeldiff.Compare (defaulting to modeldiff.ModeGolden
// when opts.Mode is empty).
//
// When VP_UPDATE_GOLDEN is set to a truthy value ("1", "true", "yes"), the helper
// writes the normalized snapshot atomically to goldenPath instead of failing.
func AssertMatchesGoldenSnapshot(t testing.TB, got modeldiff.Snapshot, goldenPath string, opts modeldiff.CompareOptions) {
	t.Helper()

	if opts.Mode == "" {
		opts.Mode = modeldiff.ModeGolden
	}
	if opts.Mode != modeldiff.ModeProject && opts.Mode != modeldiff.ModeGolden {
		t.Fatalf("unsupported compare mode %q (expected %q or %q)", opts.Mode, modeldiff.ModeProject, modeldiff.ModeGolden)
		return
	}

	if isUpdateGoldenEnabled() {
		if strings.TrimSpace(opts.DiagramFilter) != "" {
			t.Fatalf("cannot update golden snapshot %s with non-empty DiagramFilter %q: pass a diagram-scoped snapshot instead of an unfiltered project snapshot", goldenPath, opts.DiagramFilter)
			return
		}
		norm, err := modeldiff.NormalizeSnapshot(got, modeldiff.CanonicalizeOptions{
			StripIDs:            opts.Mode == modeldiff.ModeGolden,
			IgnoreDocumentation: opts.IgnoreDocumentation,
			IgnoreTaggedValues:  opts.IgnoreTaggedValues,
		})
		if err != nil {
			t.Fatalf("normalize snapshot for golden update %s: %v", goldenPath, err)
			return
		}
		compact, err := modeldiff.MarshalCanonical(norm)
		if err != nil {
			t.Fatalf("marshal golden snapshot %s: %v", goldenPath, err)
			return
		}
		var pretty bytes.Buffer
		if err := json.Indent(&pretty, compact, "", "  "); err != nil {
			t.Fatalf("indent golden snapshot %s: %v", goldenPath, err)
			return
		}
		pretty.WriteByte('\n')

		if err := os.MkdirAll(filepath.Dir(goldenPath), 0o755); err != nil {
			t.Fatalf("create golden directory for %s: %v", goldenPath, err)
			return
		}
		if err := fsutil.AtomicWriteFile(goldenPath, 0o644, func(w io.Writer) error {
			_, err := w.Write(pretty.Bytes())
			return err
		}); err != nil {
			t.Fatalf("write golden snapshot %s: %v", goldenPath, err)
			return
		}
		return
	}

	expected, err := readGoldenSnapshot(goldenPath)
	if err != nil {
		t.Fatalf("load golden snapshot %s: %v (set %s=1 to create or update)", goldenPath, err, EnvUpdateGolden)
		return
	}

	report, err := modeldiff.Compare(expected, got, opts)
	if err != nil {
		t.Fatalf("compare against golden snapshot %s: %v", goldenPath, err)
		return
	}

	if !report.Equal {
		t.Fatalf("snapshot does not match golden %s (set %s=1 to update):\n%s",
			goldenPath, EnvUpdateGolden, modeldiff.FormatText(report))
		return
	}
}

func readGoldenSnapshot(path string) (modeldiff.Snapshot, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return modeldiff.Snapshot{}, err
	}
	var snap modeldiff.Snapshot
	dec := json.NewDecoder(bytes.NewReader(raw))
	if err := dec.Decode(&snap); err != nil {
		return modeldiff.Snapshot{}, err
	}
	var trailing any
	if err := dec.Decode(&trailing); err != io.EOF {
		return modeldiff.Snapshot{}, errors.New("unexpected trailing data after JSON snapshot")
	}
	if snap.SchemaVersion != modeldiff.SchemaVersion {
		return modeldiff.Snapshot{}, errors.New("unsupported schemaVersion in golden snapshot")
	}
	return snap, nil
}

func isUpdateGoldenEnabled() bool {
	switch strings.ToLower(strings.TrimSpace(os.Getenv(EnvUpdateGolden))) {
	case "1", "true", "yes":
		return true
	default:
		return false
	}
}
