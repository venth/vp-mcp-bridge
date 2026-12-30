package cli

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

var validDiagramIDPattern = regexp.MustCompile(`^[a-zA-Z0-9._:-]{1,128}$`)

// RunSnapshot executes `vp-mcp-bridge snapshot` and returns an exit code.
//
// Exit code semantics:
//   - 0: Snapshot exported and canonicalized cleanly (or -h / --help).
//   - 2: Usage, bridge HTTP, wire validation, canonicalization, or I/O error.
func RunSnapshot(args []string, env *Env) int {
	env = env.normalize()

	fs := flag.NewFlagSet("snapshot", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	diagramFlag := fs.String("diagram", "", "export a single diagram-scoped snapshot by diagram ID or exact name")
	stripIDs := fs.Bool("strip-ids", false, "omit all vpId fields from canonical output")
	excludeDocs := fs.Bool("exclude-docs", false, "exclude documentation fields from the exported snapshot")
	excludeTagged := fs.Bool("exclude-tagged-values", false, "exclude taggedValues from the exported snapshot")
	outShort := fs.String("o", "", "write canonical JSON atomically to file (defaults to stdout)")
	outLong := fs.String("output", "", "write canonical JSON atomically to file (alias for -o)")
	bridgeURLFlag := fs.String("bridge-url", "", "override loopback bridge URL (defaults to VP_BRIDGE_URL or http://127.0.0.1:19876)")

	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			printSnapshotUsage(env.Stdout)
			return 0
		}
		fmt.Fprintf(env.Stderr, "snapshot: %v\n", err)
		printSnapshotUsage(env.Stderr)
		return 2
	}
	if fs.NArg() > 0 {
		fmt.Fprintf(env.Stderr, "snapshot: unexpected positional arguments: %v\n", fs.Args())
		printSnapshotUsage(env.Stderr)
		return 2
	}

	outPath := strings.TrimSpace(*outShort)
	outPathLong := strings.TrimSpace(*outLong)
	if outPath != "" && outPathLong != "" && outPath != outPathLong {
		fmt.Fprintln(env.Stderr, "snapshot: -o and --output cannot specify different paths")
		return 2
	}
	if outPath == "" {
		outPath = outPathLong
	}

	wire, err := fetchLiveWireSnapshot(env, *bridgeURLFlag, strings.TrimSpace(*diagramFlag), *excludeDocs, *excludeTagged)
	if err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: %v\n", err)
		return 2
	}

	if err := checkStructuralWireViolations(wire); err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: %v\n", err)
		return 2
	}

	res, err := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{
		StripIDs:            *stripIDs,
		IgnoreDocumentation: *excludeDocs,
		IgnoreTaggedValues:  *excludeTagged,
	})
	if err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: canonicalize failed: %v\n", err)
		return 2
	}

	for _, w := range res.Warnings {
		fmt.Fprintf(env.Stderr, "snapshot: warning: %s\n", w)
	}

	encoded, err := encodePrettyCanonicalSnapshot(res.Snapshot)
	if err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: encode canonical JSON: %v\n", err)
		return 2
	}

	if outPath == "" || outPath == "-" {
		if _, err := env.Stdout.Write(encoded); err != nil {
			fmt.Fprintf(env.Stderr, "snapshot: write stdout: %v\n", err)
			return 2
		}
		return 0
	}

	if info, statErr := os.Stat(outPath); statErr == nil && info.IsDir() {
		fmt.Fprintf(env.Stderr, "snapshot: output path %q is a directory\n", outPath)
		return 2
	}
	if err := os.MkdirAll(filepath.Dir(outPath), 0o755); err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: create output directory: %v\n", err)
		return 2
	}
	if err := AtomicWriteFile(outPath, 0o644, func(w io.Writer) error {
		_, err := w.Write(encoded)
		return err
	}); err != nil {
		fmt.Fprintf(env.Stderr, "snapshot: write %s: %v\n", outPath, err)
		return 2
	}
	return 0
}

func resolveBridgeURL(flagVal string, env *Env) string {
	if trimmed := strings.TrimSpace(flagVal); trimmed != "" {
		return trimmed
	}
	if fromEnv := strings.TrimSpace(env.Getenv(vpclient.EnvBridgeURL)); fromEnv != "" {
		return fromEnv
	}
	return vpclient.DefaultBaseURL
}

func fetchLiveWireSnapshot(env *Env, bridgeURLFlag, diagramRef string, excludeDocs, excludeTagged bool) (*vpclient.SnapshotWire, error) {
	bridgeURL := resolveBridgeURL(bridgeURLFlag, env)
	client, err := env.NewBridgeClient(bridgeURL)
	if err != nil {
		return nil, fmt.Errorf("invalid bridge URL %q: %w", bridgeURL, err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), vpclient.SnapshotTimeout)
	defer cancel()

	var opts vpclient.SnapshotOptions
	if excludeDocs {
		f := false
		opts.IncludeDocs = &f
	}
	if excludeTagged {
		f := false
		opts.IncludeTaggedValues = &f
	}

	if diagramRef == "" {
		return client.GetProjectSnapshot(ctx, opts)
	}

	if validDiagramIDPattern.MatchString(diagramRef) {
		wire, err := client.GetDiagramSnapshot(ctx, diagramRef, opts)
		if err == nil {
			return wire, nil
		}
		var apiErr *vpclient.APIError
		isNotFound := errors.As(err, &apiErr) && apiErr.StatusCode == http.StatusNotFound
		isInvalidID400 := errors.As(err, &apiErr) && apiErr.StatusCode == http.StatusBadRequest &&
			strings.Contains(strings.ToLower(apiErr.Message), "invalid diagram identifier")
		if !isNotFound && !isInvalidID400 {
			return nil, err
		}
	}

	diagrams, listErr := client.ListDiagrams(ctx)
	if listErr != nil {
		return nil, fmt.Errorf("diagram %q not found by ID and listing diagrams failed: %w", diagramRef, listErr)
	}

	var matches []vpclient.DiagramSummary
	for _, d := range diagrams {
		if d.ID == diagramRef {
			return client.GetDiagramSnapshot(ctx, d.ID, opts)
		}
		if d.Name == diagramRef {
			matches = append(matches, d)
		}
	}
	if len(matches) == 0 {
		return nil, fmt.Errorf("diagram %q not found", diagramRef)
	}
	if len(matches) > 1 {
		ids := make([]string, 0, len(matches))
		for _, m := range matches {
			ids = append(ids, fmt.Sprintf("%s (%s)", m.ID, m.Type))
		}
		return nil, fmt.Errorf("diagram name %q is ambiguous; pass an explicit diagram ID: %s", diagramRef, strings.Join(ids, ", "))
	}
	return client.GetDiagramSnapshot(ctx, matches[0].ID, opts)
}

func checkStructuralWireViolations(wire *vpclient.SnapshotWire) error {
	violations := modeldiff.ValidateWire(wire)
	var structural []string
	for _, v := range violations {
		// DANGLING_REF is handled resiliently by modeldiff.Canonicalize (emitted as warnings on stderr).
		if v.Code == "DANGLING_REF" {
			continue
		}
		structural = append(structural, v.String())
	}
	if len(structural) == 0 {
		return nil
	}
	return fmt.Errorf("wire snapshot failed validation (%d violation(s)): %s", len(structural), strings.Join(structural, "; "))
}

func encodePrettyCanonicalSnapshot(snap modeldiff.Snapshot) ([]byte, error) {
	compact, err := modeldiff.MarshalCanonical(snap)
	if err != nil {
		return nil, err
	}
	var buf bytes.Buffer
	if err := json.Indent(&buf, compact, "", "  "); err != nil {
		return nil, err
	}
	buf.WriteByte('\n')
	return buf.Bytes(), nil
}

func printSnapshotUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage:")
	fmt.Fprintln(w, "  vp-mcp-bridge snapshot [flags]")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags:")
	fmt.Fprintln(w, "  --diagram <id-or-name>   Export a single diagram-scoped snapshot")
	fmt.Fprintln(w, "  --strip-ids              Omit all vpId fields from canonical output")
	fmt.Fprintln(w, "  --exclude-docs           Exclude documentation fields")
	fmt.Fprintln(w, "  --exclude-tagged-values  Exclude taggedValues fields")
	fmt.Fprintln(w, "  -o, --output <file>      Write canonical JSON atomically to file (default: stdout)")
	fmt.Fprintln(w, "  --bridge-url <url>       Override Visual Paradigm bridge URL")
	fmt.Fprintln(w, "  -h, --help               Show this help message")
}
