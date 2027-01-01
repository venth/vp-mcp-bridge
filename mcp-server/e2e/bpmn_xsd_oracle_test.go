package e2e_test

import (
	"os"
	"os/exec"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
)

func TestBpmnXSDOracle_CheckCacheMissingFiles(t *testing.T) {
	emptyDir := t.TempDir()
	if _, err := e2e.CheckBpmnXSDCache(emptyDir); err == nil {
		t.Fatal("expected error when XSD cache directory is empty")
	} else if !strings.Contains(err.Error(), "fetch-omg-bpmn-xsd.sh") {
		t.Fatalf("expected error to mention fetch-omg-bpmn-xsd.sh, got: %v", err)
	}
}

func TestBpmnXSDOracle_ValidateValidAndInvalidBPMN(t *testing.T) {
	if _, err := exec.LookPath("xmllint"); err != nil {
		if e2e.IsTruthyEnv(os.Getenv(e2e.EnvRequireBpmnXSD)) {
			t.Fatalf("xmllint required when %s=1: %v", e2e.EnvRequireBpmnXSD, err)
		}
		t.Skipf("xmllint not available in PATH: %v", err)
	}

	schemaDir, err := e2e.ResolveBpmnXSDDir()
	if err != nil {
		t.Fatalf("ResolveBpmnXSDDir: %v", err)
	}
	if _, err := e2e.CheckBpmnXSDCache(schemaDir); err != nil {
		if e2e.IsTruthyEnv(os.Getenv(e2e.EnvRequireBpmnXSD)) {
			t.Fatalf("%v", err)
		}
		t.Skipf("%v", err)
	}

	t.Run("valid minimal BPMN 2.0 XML passes offline XSD validation", func(t *testing.T) {
		validXML := `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             targetNamespace="http://example.com/bpmn/test"
             id="defs_1">
  <collaboration id="collab_1">
    <participant id="part_customer" name="Customer" processRef="proc_customer"/>
  </collaboration>
  <process id="proc_customer" isExecutable="false">
    <startEvent id="start_1" name="Hungry"/>
    <task id="task_1" name="Order Pizza"/>
    <endEvent id="end_1" name="Satisfied"/>
    <sequenceFlow id="flow_1" sourceRef="start_1" targetRef="task_1"/>
    <sequenceFlow id="flow_2" sourceRef="task_1" targetRef="end_1"/>
  </process>
</definitions>`

		e2e.AssertValidBpmnXML(t, validXML)
	})

	t.Run("schema-invalid BPMN XML fails with actionable stderr", func(t *testing.T) {
		invalidXML := `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             targetNamespace="http://example.com/bpmn/test"
             id="defs_bad">
  <process id="proc_bad">
    <notARealBpmnElement id="bad_1"/>
  </process>
</definitions>`

		err := e2e.ValidateBpmnXMLOffline(invalidXML, schemaDir, t.TempDir())
		if err == nil {
			t.Fatal("expected schema-invalid BPMN XML to fail validation")
		}
		if !strings.Contains(err.Error(), "notARealBpmnElement") {
			t.Fatalf("expected actionable stderr mentioning invalid element, got: %v", err)
		}
	})

	t.Run("malformed XML fails with actionable stderr", func(t *testing.T) {
		malformed := `<?xml version="1.0"?><definitions><unclosed></definitions>`
		err := e2e.ValidateBpmnXMLOffline(malformed, schemaDir, t.TempDir())
		if err == nil {
			t.Fatal("expected malformed XML to fail validation")
		}
		if !strings.Contains(err.Error(), "OMG BPMN 2.0 XSD validation failed") {
			t.Fatalf("expected clear validation error prefix, got: %v", err)
		}
	})
}
