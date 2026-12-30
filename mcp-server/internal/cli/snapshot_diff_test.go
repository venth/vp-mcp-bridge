package cli

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func sampleWireSnapshot() *vpclient.SnapshotWire {
	return &vpclient.SnapshotWire{
		WireVersion: 1,
		Scope:       vpclient.SnapshotScope{Kind: "project"},
		Metadata: vpclient.SnapshotMetadata{
			ProjectName:   "SampleProject",
			VpVersion:     "18.1",
			PluginVersion: "0.5.0",
		},
		Elements: []vpclient.SnapshotElement{
			{
				ID:            "pkg-1",
				ModelType:     "Package",
				Name:          "domain",
				Stereotypes:   []string{},
				SubDiagramIDs: []string{},
			},
			{
				ID:            "cls-1",
				ModelType:     "Class",
				Name:          "Order",
				ParentID:      "pkg-1",
				Documentation: "Order entity",
				Stereotypes:   []string{"entity"},
				TaggedValues:  []vpclient.TaggedValue{{Name: "owner", Value: "checkout"}},
				SubDiagramIDs: []string{},
			},
		},
		Relationships: []vpclient.SnapshotRelationship{},
		Diagrams: []vpclient.SnapshotDiagram{
			{
				ID:          "diag-1",
				DiagramType: "ClassDiagram",
				Name:        "Core Domain",
				Nodes: []vpclient.SnapshotDiagramNode{
					{NodeID: "n-1", ElementID: "cls-1", ShapeType: "Class"},
				},
				Edges: []vpclient.SnapshotDiagramEdge{},
			},
		},
		Artifacts: map[string]any{},
	}
}

func sampleDiagramWireSnapshot() *vpclient.SnapshotWire {
	w := sampleWireSnapshot()
	w.Scope = vpclient.SnapshotScope{
		Kind:          "diagram",
		RootDiagramID: "diag-1",
	}
	return w
}

func newFakeSnapshotServer(t *testing.T, projectWire, diagramWire *vpclient.SnapshotWire, captureQuery *string) *httptest.Server {
	t.Helper()
	return httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if captureQuery != nil {
			*captureQuery = r.URL.RawQuery
		}
		w.Header().Set("Content-Type", "application/json")
		switch r.URL.Path {
		case "/snapshot":
			if projectWire == nil {
				w.WriteHeader(http.StatusInternalServerError)
				_, _ = w.Write([]byte(`{"error":"Internal Server Error","message":"boom"}`))
				return
			}
			_ = json.NewEncoder(w).Encode(projectWire)
		case "/diagrams":
			_ = json.NewEncoder(w).Encode([]vpclient.DiagramSummary{
				{ID: "diag-1", Name: "Core Domain", Type: "ClassDiagram"},
			})
		case "/diagrams/diag-1/snapshot":
			if diagramWire == nil {
				w.WriteHeader(http.StatusNotFound)
				_, _ = w.Write([]byte(`{"error":"Not Found","message":"diagram not found"}`))
				return
			}
			_ = json.NewEncoder(w).Encode(diagramWire)
		default:
			if strings.Contains(r.URL.Path, " ") {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"error":"Bad Request","message":"Invalid diagram identifier"}`))
				return
			}
			w.WriteHeader(http.StatusNotFound)
			_, _ = w.Write([]byte(`{"error":"Not Found","message":"not found"}`))
		}
	}))
}

func TestRunSnapshotSuccessAndFlags(t *testing.T) {
	t.Run("help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--help"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if !strings.Contains(stdout.String(), "vp-mcp-bridge snapshot") {
			t.Fatalf("unexpected help stdout: %q", stdout.String())
		}
		if stderr.Len() != 0 {
			t.Fatalf("expected empty stderr, got %q", stderr.String())
		}
	})

	t.Run("project snapshot to stdout with strip-ids and exclude flags", func(t *testing.T) {
		var rawQuery string
		srv := newFakeSnapshotServer(t, sampleWireSnapshot(), nil, &rawQuery)
		defer srv.Close()

		var stdout, stderr bytes.Buffer
		env := &Env{
			Stdout: &stdout,
			Stderr: &stderr,
			Getenv: func(string) string { return "" },
		}
		code := RunSnapshot([]string{
			"--bridge-url", srv.URL,
			"--strip-ids",
			"--exclude-docs",
			"--exclude-tagged-values",
		}, env)
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if stderr.Len() != 0 {
			t.Fatalf("expected empty stderr, got %q", stderr.String())
		}
		if !strings.Contains(rawQuery, "includeDocs=false") || !strings.Contains(rawQuery, "includeTaggedValues=false") {
			t.Fatalf("expected includeDocs=false and includeTaggedValues=false in query, got %q", rawQuery)
		}

		var snap modeldiff.Snapshot
		if err := json.Unmarshal(stdout.Bytes(), &snap); err != nil {
			t.Fatalf("stdout is not valid Snapshot JSON: %v\n%s", err, stdout.String())
		}
		if snap.SchemaVersion != modeldiff.SchemaVersion {
			t.Fatalf("schemaVersion = %d, want %d", snap.SchemaVersion, modeldiff.SchemaVersion)
		}
		if snap.ContentHash == "" {
			t.Fatal("expected non-empty contentHash")
		}
		for _, el := range snap.Elements {
			if el.VpID != "" {
				t.Fatalf("expected vpId stripped on %s, got %q", el.Key, el.VpID)
			}
			if el.Documentation != "" || len(el.TaggedValues) > 0 {
				t.Fatalf("expected docs and tagged values excluded on %s", el.Key)
			}
		}
	})

	t.Run("diagram snapshot by name written atomically to file", func(t *testing.T) {
		srv := newFakeSnapshotServer(t, sampleWireSnapshot(), sampleDiagramWireSnapshot(), nil)
		defer srv.Close()

		outPath := filepath.Join(t.TempDir(), "nested", "core-domain.json")
		var stdout, stderr bytes.Buffer
		env := &Env{
			Stdout: &stdout,
			Stderr: &stderr,
			Getenv: func(k string) string {
				if k == vpclient.EnvBridgeURL {
					return srv.URL
				}
				return ""
			},
		}
		code := RunSnapshot([]string{"--diagram", "Core Domain", "-o", outPath}, env)
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if stdout.Len() != 0 {
			t.Fatalf("expected empty stdout when writing to file, got %q", stdout.String())
		}
		data, err := os.ReadFile(outPath)
		if err != nil {
			t.Fatalf("read output file: %v", err)
		}
		var snap modeldiff.Snapshot
		if err := json.Unmarshal(data, &snap); err != nil {
			t.Fatalf("parse output file: %v", err)
		}
		if snap.Scope.Kind != "diagram" || snap.Scope.RootDiagramKey == "" {
			t.Fatalf("unexpected diagram scope: %+v", snap.Scope)
		}
	})

	t.Run("dangling ref warnings go to stderr without corrupting stdout JSON", func(t *testing.T) {
		wire := sampleWireSnapshot()
		wire.Relationships = append(wire.Relationships, vpclient.SnapshotRelationship{
			ID:          "rel-orphan",
			ModelType:   "Generalization",
			Name:        "",
			SourceID:    "missing-src",
			TargetID:    "missing-dst",
			Stereotypes: []string{},
		})
		srv := newFakeSnapshotServer(t, wire, nil, nil)
		defer srv.Close()

		var stdout, stderr bytes.Buffer
		env := &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }}
		code := RunSnapshot([]string{"--bridge-url", srv.URL}, env)
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if !strings.Contains(stderr.String(), "warning:") {
			t.Fatalf("expected canonicalization warnings on stderr, got %q", stderr.String())
		}
		var snap modeldiff.Snapshot
		if err := json.Unmarshal(stdout.Bytes(), &snap); err != nil {
			t.Fatalf("stdout JSON corrupted when warnings present: %v\n%s", err, stdout.String())
		}
	})
}

func TestRunSnapshotErrorsExit2(t *testing.T) {
	t.Run("unknown flag exits 2", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--bogus-flag"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
		if stderr.Len() == 0 {
			t.Fatal("expected error message on stderr")
		}
	})

	t.Run("unexpected positional argument exits 2", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"extra-arg"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
	})

	t.Run("bridge HTTP error exits 2", func(t *testing.T) {
		srv := newFakeSnapshotServer(t, nil, nil, nil)
		defer srv.Close()
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--bridge-url", srv.URL}, &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
		if stdout.Len() != 0 {
			t.Fatalf("expected empty stdout on error, got %q", stdout.String())
		}
	})

	t.Run("structural wire validation error exits 2", func(t *testing.T) {
		badWire := sampleWireSnapshot()
		badWire.Elements[1].ID = badWire.Elements[0].ID // DUPLICATE_ID
		srv := newFakeSnapshotServer(t, badWire, nil, nil)
		defer srv.Close()
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--bridge-url", srv.URL}, &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
		if !strings.Contains(stderr.String(), "DUPLICATE_ID") {
			t.Fatalf("expected DUPLICATE_ID in stderr, got %q", stderr.String())
		}
	})

	t.Run("unknown diagram name exits 2", func(t *testing.T) {
		srv := newFakeSnapshotServer(t, sampleWireSnapshot(), sampleDiagramWireSnapshot(), nil)
		defer srv.Close()
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--bridge-url", srv.URL, "--diagram", "No Such Diagram"}, &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
		if !strings.Contains(stderr.String(), "No Such Diagram") {
			t.Fatalf("expected diagram name in stderr, got %q", stderr.String())
		}
	})

	t.Run("output path IO error exits 2", func(t *testing.T) {
		srv := newFakeSnapshotServer(t, sampleWireSnapshot(), nil, nil)
		defer srv.Close()
		dirPath := t.TempDir() // directory path cannot be overwritten as regular file
		var stdout, stderr bytes.Buffer
		code := RunSnapshot([]string{"--bridge-url", srv.URL, "-o", dirPath}, &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }})
		if code != 2 {
			t.Fatalf("code = %d, want 2", code)
		}
	})
}

func writeCanonicalFixture(t *testing.T, dir, name string, wire *vpclient.SnapshotWire) string {
	t.Helper()
	res, err := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{})
	if err != nil {
		t.Fatalf("Canonicalize: %v", err)
	}
	raw, err := modeldiff.MarshalCanonical(res.Snapshot)
	if err != nil {
		t.Fatalf("MarshalCanonical: %v", err)
	}
	p := filepath.Join(dir, name)
	if err := os.WriteFile(p, raw, 0o644); err != nil {
		t.Fatalf("WriteFile: %v", err)
	}
	return p
}

func TestRunDiffExitCodesFormatsAndOptions(t *testing.T) {
	dir := t.TempDir()
	w1 := sampleWireSnapshot()
	w2 := sampleWireSnapshot()
	w2.Elements[1].Documentation = "Updated order documentation"

	w3 := sampleWireSnapshot()
	w3.Elements[1].Name = "PurchaseOrder"

	f1 := writeCanonicalFixture(t, dir, "before.json", w1)
	f2 := writeCanonicalFixture(t, dir, "doc-changed.json", w2)
	f3 := writeCanonicalFixture(t, dir, "renamed.json", w3)

	t.Run("help exits 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{"--help"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0", code)
		}
		if !strings.Contains(stdout.String(), "vp-mcp-bridge diff") {
			t.Fatalf("unexpected help stdout: %q", stdout.String())
		}
	})

	t.Run("identical files exit 0", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, f1}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if !strings.Contains(stdout.String(), "No differences") {
			t.Fatalf("unexpected stdout: %q", stdout.String())
		}
	})

	t.Run("differences exit 1 and support flags after positional args", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, f3, "--mode", "golden", "--format", "json"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 1 {
			t.Fatalf("code = %d, want 1 (stderr=%s)", code, stderr.String())
		}
		if stderr.Len() != 0 {
			t.Fatalf("expected empty stderr, got %q", stderr.String())
		}
		var rep modeldiff.DiffReport
		if err := json.Unmarshal(stdout.Bytes(), &rep); err != nil {
			t.Fatalf("stdout not valid DiffReport JSON: %v\n%s", err, stdout.String())
		}
		if rep.Equal || rep.Mode != modeldiff.ModeGolden || rep.Summary.Total == 0 {
			t.Fatalf("unexpected diff report: %+v", rep)
		}
	})

	t.Run("markdown format and --no-exit-code exits 0 on differences", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, f3, "--format", "markdown", "--no-exit-code"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
		if !strings.Contains(stdout.String(), "### Model Diff") || !strings.Contains(stdout.String(), "| Kind |") {
			t.Fatalf("unexpected markdown output: %q", stdout.String())
		}
	})

	t.Run("--ignore-documentation and --ignore-docs suppress doc diffs", func(t *testing.T) {
		for _, flagName := range []string{"--ignore-documentation", "--ignore-docs"} {
			var stdout, stderr bytes.Buffer
			code := RunDiff([]string{f1, f2, flagName}, &Env{Stdout: &stdout, Stderr: &stderr})
			if code != 0 {
				t.Fatalf("%s: code = %d, want 0 (stdout=%s stderr=%s)", flagName, code, stdout.String(), stderr.String())
			}
		}
	})

	t.Run("--ignore-tagged-values suppresses tagged value diffs", func(t *testing.T) {
		wTV := sampleWireSnapshot()
		wTV.Elements[1].TaggedValues = []vpclient.TaggedValue{{Name: "owner", Value: "payments"}}
		fTV := writeCanonicalFixture(t, dir, "tv-changed.json", wTV)

		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, fTV, "--ignore-tagged-values"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stdout=%s stderr=%s)", code, stdout.String(), stderr.String())
		}
	})

	t.Run("--diagram filters comparison", func(t *testing.T) {
		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, f1, "--diagram", "Core Domain"}, &Env{Stdout: &stdout, Stderr: &stderr})
		if code != 0 {
			t.Fatalf("code = %d, want 0 (stderr=%s)", code, stderr.String())
		}
	})

	t.Run("--live compares file against live bridge snapshot", func(t *testing.T) {
		srv := newFakeSnapshotServer(t, w3, nil, nil)
		defer srv.Close()

		var stdout, stderr bytes.Buffer
		code := RunDiff([]string{f1, "--live", "--bridge-url", srv.URL, "--mode", "project"}, &Env{
			Stdout: &stdout,
			Stderr: &stderr,
			Getenv: func(string) string { return "" },
		})
		if code != 1 {
			t.Fatalf("code = %d, want 1 (stdout=%s stderr=%s)", code, stdout.String(), stderr.String())
		}
		if !strings.Contains(stdout.String(), "RENAMED") {
			t.Fatalf("expected RENAMED in mode=project live diff, got %q", stdout.String())
		}
	})
}

func TestRunDiffErrorsExit2(t *testing.T) {
	dir := t.TempDir()
	validFile := writeCanonicalFixture(t, dir, "valid.json", sampleWireSnapshot())
	malformedFile := filepath.Join(dir, "malformed.json")
	if err := os.WriteFile(malformedFile, []byte("{not-json"), 0o644); err != nil {
		t.Fatal(err)
	}
	badSchemaFile := filepath.Join(dir, "bad-schema.json")
	if err := os.WriteFile(badSchemaFile, []byte(`{"schemaVersion":99}`), 0o644); err != nil {
		t.Fatal(err)
	}

	cases := []struct {
		name string
		args []string
	}{
		{"unknown flag", []string{"--nope", validFile, validFile}},
		{"too few args", []string{validFile}},
		{"too many args", []string{validFile, validFile, validFile}},
		{"--live with two files", []string{"--live", validFile, validFile}},
		{"--live with zero files", []string{"--live"}},
		{"invalid mode", []string{validFile, validFile, "--mode", "bogus"}},
		{"invalid format", []string{validFile, validFile, "--format", "xml"}},
		{"missing file", []string{filepath.Join(dir, "missing.json"), validFile}},
		{"malformed JSON", []string{malformedFile, validFile}},
		{"unsupported schemaVersion", []string{badSchemaFile, validFile}},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var stdout, stderr bytes.Buffer
			code := RunDiff(tc.args, &Env{Stdout: &stdout, Stderr: &stderr, Getenv: func(string) string { return "" }})
			if code != 2 {
				t.Fatalf("code = %d, want 2 (stdout=%q stderr=%q)", code, stdout.String(), stderr.String())
			}
			if stdout.Len() != 0 {
				t.Fatalf("expected empty stdout on error, got %q", stdout.String())
			}
			if stderr.Len() == 0 {
				t.Fatal("expected error message on stderr")
			}
		})
	}
}
