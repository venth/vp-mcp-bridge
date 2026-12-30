package modeldiff

import (
	"encoding/json"
	"fmt"
	"strings"
)

// FormatText renders a DiffReport as deterministic plain text.
func FormatText(report DiffReport) string {
	var b strings.Builder
	if report.Equal {
		fmt.Fprintf(&b, "No differences (mode=%s, hash=%s)\n", report.Mode, report.AfterHash)
		return b.String()
	}
	fmt.Fprintf(&b, "Differences found (mode=%s): %d total (+%d -%d ~%d renamed=%d moved=%d reordered=%d)\n",
		report.Mode, report.Summary.Total, report.Summary.Added, report.Summary.Removed,
		report.Summary.Modified, report.Summary.Renamed, report.Summary.Moved, report.Summary.Reordered)
	for _, c := range report.Changes {
		kind := string(c.Kind)
		if c.Inferred {
			kind += " (inferred)"
		}
		line := fmt.Sprintf("  [%s] %s %s", kind, c.Section, c.EntityKey)
		if c.FieldPath != "" {
			line += " ." + c.FieldPath
		}
		if c.Before != "" || c.After != "" {
			line += fmt.Sprintf(": %q -> %q", c.Before, c.After)
		}
		b.WriteString(line)
		b.WriteByte('\n')
	}
	return b.String()
}

// FormatMarkdown renders a DiffReport as a deterministic Markdown summary table.
func FormatMarkdown(report DiffReport) string {
	var b strings.Builder
	if report.Equal {
		fmt.Fprintf(&b, "**No differences** (`mode=%s`, `hash=%s`).\n", report.Mode, report.AfterHash)
		return b.String()
	}
	fmt.Fprintf(&b, "### Model Diff (`mode=%s`)\n\n", report.Mode)
	fmt.Fprintf(&b, "- **Total:** %d (added: %d, removed: %d, modified: %d, renamed: %d, moved: %d, reordered: %d)\n\n",
		report.Summary.Total, report.Summary.Added, report.Summary.Removed,
		report.Summary.Modified, report.Summary.Renamed, report.Summary.Moved, report.Summary.Reordered)
	b.WriteString("| Kind | Section | Entity | Field | Before | After |\n")
	b.WriteString("| :--- | :--- | :--- | :--- | :--- | :--- |\n")
	for _, c := range report.Changes {
		kind := string(c.Kind)
		if c.Inferred {
			kind += " (inferred)"
		}
		fmt.Fprintf(&b, "| %s | `%s` | `%s` | `%s` | %s | %s |\n",
			kind,
			escapeMD(c.Section),
			escapeMD(c.EntityKey),
			escapeMD(c.FieldPath),
			escapeMD(c.Before),
			escapeMD(c.After),
		)
	}
	return b.String()
}

// FormatJSON renders a DiffReport as deterministic indented UTF-8 JSON.
func FormatJSON(report DiffReport) ([]byte, error) {
	if report.Changes == nil {
		report.Changes = []DiffChange{}
	}
	return json.MarshalIndent(report, "", "  ")
}

func escapeMD(s string) string {
	s = strings.ReplaceAll(s, "|", `\|`)
	s = strings.ReplaceAll(s, "\n", " ")
	return s
}
