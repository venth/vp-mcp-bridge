package e2e

import (
	"bytes"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
)

const (
	// EnvRequireBpmnXSD causes AssertValidBpmnXML to fail (t.Fatalf) instead of
	// skipping when xmllint or the cached OMG BPMN 2.0 XSD files are absent.
	EnvRequireBpmnXSD = "VP_REQUIRE_BPMN_XSD"
	// EnvBpmnXSDDir optionally overrides the default <repo-root>/.cache/omg-bpmn-xsd directory.
	EnvBpmnXSDDir = "VP_BPMN_XSD_DIR"
)

var requiredBpmnXSDFiles = []string{
	"BPMN20.xsd",
	"Semantic.xsd",
	"BPMNDI.xsd",
	"DC.xsd",
	"DI.xsd",
}

// ResolveBpmnXSDDir returns the OMG BPMN 2.0 XSD cache directory
// (VP_BPMN_XSD_DIR if set, otherwise <repo-root>/.cache/omg-bpmn-xsd).
func ResolveBpmnXSDDir() (string, error) {
	if override := strings.TrimSpace(os.Getenv(EnvBpmnXSDDir)); override != "" {
		return filepath.Abs(override)
	}
	repoRoot, err := findRepoRoot()
	if err != nil {
		return "", err
	}
	return filepath.Join(repoRoot, ".cache", "omg-bpmn-xsd"), nil
}

func findRepoRoot() (string, error) {
	dir, err := os.Getwd()
	if err != nil {
		return "", fmt.Errorf("determine working directory: %w", err)
	}
	for {
		if info, statErr := os.Stat(filepath.Join(dir, "pom.xml")); statErr == nil && !info.IsDir() {
			return dir, nil
		}
		parent := filepath.Dir(dir)
		if parent == dir {
			return "", errors.New("could not locate repository root (pom.xml not found in parent directories)")
		}
		dir = parent
	}
}

// CheckBpmnXSDCache verifies that all 5 official OMG BPMN 2.0 XSD files exist
// and are non-empty inside schemaDir, returning the full path to BPMN20.xsd.
func CheckBpmnXSDCache(schemaDir string) (string, error) {
	if strings.TrimSpace(schemaDir) == "" {
		return "", errors.New("OMG BPMN 2.0 XSD directory is empty")
	}
	var missing []string
	for _, name := range requiredBpmnXSDFiles {
		p := filepath.Join(schemaDir, name)
		info, err := os.Stat(p)
		if err != nil || info.IsDir() || info.Size() == 0 {
			missing = append(missing, name)
		}
	}
	if len(missing) > 0 {
		return "", fmt.Errorf(
			"OMG BPMN 2.0 XSD cache incomplete at %s (missing: %s); run `./scripts/fetch-omg-bpmn-xsd.sh`",
			schemaDir,
			strings.Join(missing, ", "),
		)
	}
	return filepath.Join(schemaDir, "BPMN20.xsd"), nil
}

// ValidateBpmnXMLOffline writes xmlContent to a temporary file inside workDir and
// validates it strictly offline against BPMN20.xsd in schemaDir via xmllint.
func ValidateBpmnXMLOffline(xmlContent, schemaDir, workDir string) error {
	if strings.TrimSpace(xmlContent) == "" {
		return errors.New("BPMN XML content is empty")
	}
	xmllintPath, err := exec.LookPath("xmllint")
	if err != nil {
		return fmt.Errorf("xmllint not found in PATH: %w", err)
	}
	schemaPath, err := CheckBpmnXSDCache(schemaDir)
	if err != nil {
		return err
	}
	bpmnFile := filepath.Join(workDir, "diagram.bpmn")
	if err := os.WriteFile(bpmnFile, []byte(xmlContent), 0o600); err != nil {
		return fmt.Errorf("write temporary BPMN XML file: %w", err)
	}

	cmd := exec.Command(xmllintPath, "--nonet", "--noout", "--schema", schemaPath, bpmnFile)
	var out bytes.Buffer
	cmd.Stdout = &out
	cmd.Stderr = &out
	if err := cmd.Run(); err != nil {
		detail := strings.TrimSpace(out.String())
		if detail == "" {
			detail = err.Error()
		}
		return fmt.Errorf("OMG BPMN 2.0 XSD validation failed (%v):\n%s", err, detail)
	}
	return nil
}

// AssertValidBpmnXML validates xmlContent strictly offline against the cached
// OMG BPMN 2.0 XSD schemas using xmllint. When xmllint or the cached XSD files
// are missing, it fails if VP_REQUIRE_BPMN_XSD=1 or skips with fetch instructions.
func AssertValidBpmnXML(t testing.TB, xmlContent string) {
	t.Helper()

	requireXSD := IsTruthyEnv(os.Getenv(EnvRequireBpmnXSD))
	handleMissing := func(format string, args ...any) {
		if requireXSD {
			t.Fatalf(format, args...)
		} else {
			t.Skipf(format, args...)
		}
	}

	if _, err := exec.LookPath("xmllint"); err != nil {
		handleMissing("skipping OMG BPMN 2.0 XSD validation: xmllint not found in PATH (%v). Install libxml2/xmllint and run ./scripts/fetch-omg-bpmn-xsd.sh", err)
		return
	}

	schemaDir, err := ResolveBpmnXSDDir()
	if err != nil {
		handleMissing("skipping OMG BPMN 2.0 XSD validation: %v. Run ./scripts/fetch-omg-bpmn-xsd.sh", err)
		return
	}
	if _, err := CheckBpmnXSDCache(schemaDir); err != nil {
		handleMissing("skipping OMG BPMN 2.0 XSD validation: %v", err)
		return
	}

	if err := ValidateBpmnXMLOffline(xmlContent, schemaDir, t.TempDir()); err != nil {
		t.Fatalf("%v", err)
	}
}
