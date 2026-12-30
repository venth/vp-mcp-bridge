package cli

import (
	"bytes"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/modeldiff"
)

// RunDiff executes `vp-mcp-bridge diff` and returns an exit code.
//
// Exit code semantics:
//   - 0: Snapshots are semantically equal (or --no-exit-code, or -h / --help).
//   - 1: Semantic differences were detected.
//   - 2: Usage, I/O, JSON parse, bridge HTTP, validation, or compare error.
func RunDiff(args []string, env *Env) int {
	env = env.normalize()

	valueFlags := map[string]bool{
		"mode":       true,
		"format":     true,
		"diagram":    true,
		"bridge-url": true,
	}
	reordered := reorderFlagsFirst(args, valueFlags)

	fs := flag.NewFlagSet("diff", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	live := fs.Bool("live", false, "compare <before.json> against a live snapshot from the Visual Paradigm bridge")
	modeFlag := fs.String("mode", string(modeldiff.ModeProject), "comparison mode: project or golden")
	formatFlag := fs.String("format", "text", "output format: text, markdown, or json")
	diagramFlag := fs.String("diagram", "", "restrict comparison to a single diagram by key or name")
	ignoreDocs := fs.Bool("ignore-docs", false, "ignore documentation differences")
	ignoreDocumentation := fs.Bool("ignore-documentation", false, "ignore documentation differences (alias for --ignore-docs)")
	ignoreTagged := fs.Bool("ignore-tagged-values", false, "ignore taggedValues differences")
	noExitCode := fs.Bool("no-exit-code", false, "always exit 0 when comparison succeeds, even if differences exist")
	bridgeURLFlag := fs.String("bridge-url", "", "override loopback bridge URL when --live is set")

	if err := fs.Parse(reordered); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			printDiffUsage(env.Stdout)
			return 0
		}
		fmt.Fprintf(env.Stderr, "diff: %v\n", err)
		printDiffUsage(env.Stderr)
		return 2
	}

	mode := modeldiff.CompareMode(strings.ToLower(strings.TrimSpace(*modeFlag)))
	if mode != modeldiff.ModeProject && mode != modeldiff.ModeGolden {
		fmt.Fprintf(env.Stderr, "diff: unsupported --mode %q (expected project or golden)\n", *modeFlag)
		printDiffUsage(env.Stderr)
		return 2
	}

	format := strings.ToLower(strings.TrimSpace(*formatFlag))
	if format != "text" && format != "markdown" && format != "json" {
		fmt.Fprintf(env.Stderr, "diff: unsupported --format %q (expected text, markdown, or json)\n", *formatFlag)
		printDiffUsage(env.Stderr)
		return 2
	}

	pos := fs.Args()
	if *live {
		if len(pos) != 1 {
			fmt.Fprintf(env.Stderr, "diff: --live expects exactly 1 positional argument (<before.json>), got %d\n", len(pos))
			printDiffUsage(env.Stderr)
			return 2
		}
	} else {
		if len(pos) != 2 {
			fmt.Fprintf(env.Stderr, "diff: expected 2 positional arguments (<before.json> <after.json>), got %d\n", len(pos))
			printDiffUsage(env.Stderr)
			return 2
		}
	}

	beforeSnap, err := loadSnapshotFile(pos[0])
	if err != nil {
		fmt.Fprintf(env.Stderr, "diff: load before snapshot %s: %v\n", pos[0], err)
		return 2
	}

	var afterSnap modeldiff.Snapshot
	if *live {
		targetDiagram := ""
		if beforeSnap.Scope.Kind == "diagram" {
			targetDiagram = resolveLiveDiagramTarget(beforeSnap, strings.TrimSpace(*diagramFlag), mode)
			if targetDiagram == "" {
				fmt.Fprintln(env.Stderr, "diff: cannot determine target diagram for diagram-scoped --live comparison; pass --diagram <id-or-name>")
				return 2
			}
		}
		wire, fetchErr := fetchLiveWireSnapshot(env, *bridgeURLFlag, targetDiagram, false, false)
		if fetchErr != nil {
			fmt.Fprintf(env.Stderr, "diff: fetch live snapshot: %v\n", fetchErr)
			return 2
		}
		if valErr := checkStructuralWireViolations(wire); valErr != nil {
			fmt.Fprintf(env.Stderr, "diff: %v\n", valErr)
			return 2
		}
		res, canonErr := modeldiff.Canonicalize(wire, modeldiff.CanonicalizeOptions{
			StripIDs: mode == modeldiff.ModeGolden,
		})
		if canonErr != nil {
			fmt.Fprintf(env.Stderr, "diff: canonicalize live snapshot: %v\n", canonErr)
			return 2
		}
		for _, w := range res.Warnings {
			fmt.Fprintf(env.Stderr, "diff: warning: %s\n", w)
		}
		afterSnap = res.Snapshot
	} else {
		afterSnap, err = loadSnapshotFile(pos[1])
		if err != nil {
			fmt.Fprintf(env.Stderr, "diff: load after snapshot %s: %v\n", pos[1], err)
			return 2
		}
	}

	report, err := modeldiff.Compare(beforeSnap, afterSnap, modeldiff.CompareOptions{
		Mode:                mode,
		IgnoreDocumentation: *ignoreDocs || *ignoreDocumentation,
		IgnoreTaggedValues:  *ignoreTagged,
		DiagramFilter:       strings.TrimSpace(*diagramFlag),
	})
	if err != nil {
		fmt.Fprintf(env.Stderr, "diff: compare failed: %v\n", err)
		return 2
	}

	if err := writeDiffReport(env.Stdout, report, format); err != nil {
		fmt.Fprintf(env.Stderr, "diff: write output: %v\n", err)
		return 2
	}

	if !report.Equal && !*noExitCode {
		return 1
	}
	return 0
}

func resolveLiveDiagramTarget(beforeSnap modeldiff.Snapshot, diagramFlag string, mode modeldiff.CompareMode) string {
	if diagramFlag != "" {
		for _, d := range beforeSnap.Diagrams {
			if d.Key == diagramFlag && d.Name != "" {
				return d.Name
			}
		}
		return diagramFlag
	}
	if len(beforeSnap.Diagrams) == 1 {
		d := beforeSnap.Diagrams[0]
		if mode != modeldiff.ModeGolden && d.VpID != "" {
			return d.VpID
		}
		if d.Name != "" {
			return d.Name
		}
		return d.VpID
	}
	return ""
}

func loadSnapshotFile(path string) (modeldiff.Snapshot, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return modeldiff.Snapshot{}, err
	}
	var snap modeldiff.Snapshot
	dec := json.NewDecoder(bytes.NewReader(data))
	if err := dec.Decode(&snap); err != nil {
		return modeldiff.Snapshot{}, fmt.Errorf("parse JSON: %w", err)
	}
	var trailing any
	if err := dec.Decode(&trailing); err != io.EOF {
		return modeldiff.Snapshot{}, errors.New("unexpected trailing data after JSON snapshot")
	}
	if snap.SchemaVersion != modeldiff.SchemaVersion {
		return modeldiff.Snapshot{}, fmt.Errorf("unsupported schemaVersion %d (expected %d)", snap.SchemaVersion, modeldiff.SchemaVersion)
	}
	return snap, nil
}

func writeDiffReport(w io.Writer, report modeldiff.DiffReport, format string) error {
	switch format {
	case "text":
		_, err := io.WriteString(w, modeldiff.FormatText(report))
		return err
	case "markdown":
		_, err := io.WriteString(w, modeldiff.FormatMarkdown(report))
		return err
	case "json":
		raw, err := modeldiff.FormatJSON(report)
		if err != nil {
			return err
		}
		if _, err := w.Write(raw); err != nil {
			return err
		}
		_, err = w.Write([]byte{'\n'})
		return err
	default:
		return fmt.Errorf("unsupported format %q", format)
	}
}

// reorderFlagsFirst moves CLI flags before positional arguments so Go's flag.FlagSet
// accepts flags both before and after positional arguments (e.g., `diff a.json b.json --mode golden`).
func reorderFlagsFirst(args []string, valueFlags map[string]bool) []string {
	var flags []string
	var positionals []string

	for i := 0; i < len(args); i++ {
		arg := args[i]
		if arg == "--" {
			positionals = append(positionals, args[i:]...)
			break
		}
		if strings.HasPrefix(arg, "-") && arg != "-" {
			flags = append(flags, arg)
			name := strings.TrimLeft(arg, "-")
			if !strings.Contains(name, "=") && valueFlags[name] && i+1 < len(args) {
				i++
				flags = append(flags, args[i])
			}
			continue
		}
		positionals = append(positionals, arg)
	}
	return append(flags, positionals...)
}

func printDiffUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage:")
	fmt.Fprintln(w, "  vp-mcp-bridge diff <before.json> <after.json> [flags]")
	fmt.Fprintln(w, "  vp-mcp-bridge diff <before.json> --live [flags]")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags:")
	fmt.Fprintln(w, "  --live                    Compare against a live snapshot from Visual Paradigm")
	fmt.Fprintln(w, "  --mode <project|golden>   Comparison mode (default: project)")
	fmt.Fprintln(w, "  --format <text|markdown|json>  Output format (default: text)")
	fmt.Fprintln(w, "  --diagram <key-or-name>   Restrict comparison to a single diagram")
	fmt.Fprintln(w, "  --ignore-docs             Ignore documentation differences")
	fmt.Fprintln(w, "  --ignore-documentation    Alias for --ignore-docs")
	fmt.Fprintln(w, "  --ignore-tagged-values    Ignore taggedValues differences")
	fmt.Fprintln(w, "  --no-exit-code            Exit 0 even when semantic differences are found")
	fmt.Fprintln(w, "  --bridge-url <url>        Override Visual Paradigm bridge URL (with --live)")
	fmt.Fprintln(w, "  -h, --help                Show this help message")
}
