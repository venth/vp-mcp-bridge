package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestValidateDiagramToolRegistrationAndRoundTrip(t *testing.T) {
	var mu sync.Mutex
	var recordedRequests []string

	mux := http.NewServeMux()
	mux.HandleFunc("/diagrams/diag-flawed/validate", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet {
			w.WriteHeader(http.StatusMethodNotAllowed)
			return
		}
		minSev := r.URL.Query().Get("minSeverity")
		mu.Lock()
		recordedRequests = append(recordedRequests, r.URL.Path+"?minSeverity="+minSev)
		mu.Unlock()

		w.Header().Set("Content-Type", "application/json")
		switch minSev {
		case "error":
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-flawed",
				"diagramName": "Order Process",
				"diagramType": "BusinessProcessDiagram",
				"valid": false,
				"summary": {
					"totalCount": 3,
					"errorCount": 1,
					"warningCount": 1,
					"infoCount": 1,
					"filteredCount": 1,
					"rulesEvaluated": 14
				},
				"violations": [
					{
						"ruleId": "BPMN-001",
						"severity": "error",
						"category": "notation",
						"message": "Process pool has no start event.",
						"rationale": "BPMN 2.0 processes should declare explicit trigger entry points.",
						"suggestion": "Add a Start Event connected to the initial activity.",
						"diagramElementId": "shape-pool-1",
						"modelElementId": "model-pool-1",
						"elementName": "Fulfillment",
						"elementType": "BPPool"
					}
				]
			}`))
		case "warning":
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-flawed",
				"diagramName": "Order Process",
				"diagramType": "BusinessProcessDiagram",
				"valid": false,
				"summary": {
					"totalCount": 3,
					"errorCount": 1,
					"warningCount": 1,
					"infoCount": 1,
					"filteredCount": 2,
					"rulesEvaluated": 14
				},
				"violations": [
					{
						"ruleId": "BPMN-001",
						"severity": "error",
						"category": "notation",
						"message": "Process pool has no start event.",
						"rationale": "BPMN 2.0 processes should declare explicit trigger entry points.",
						"suggestion": "Add a Start Event connected to the initial activity.",
						"diagramElementId": "shape-pool-1",
						"modelElementId": "model-pool-1",
						"elementName": "Fulfillment",
						"elementType": "BPPool"
					},
					{
						"ruleId": "BPMN-005",
						"severity": "warning",
						"category": "structure",
						"message": "Diverging gateway lacks a default flow.",
						"rationale": "Exclusive diverging gateways should specify a default fallback branch.",
						"suggestion": "Mark one outgoing SequenceFlow as default."
					}
				]
			}`))
		default:
			_, _ = w.Write([]byte(`{
				"diagramId": "diag-flawed",
				"diagramName": "Order Process",
				"diagramType": "BusinessProcessDiagram",
				"valid": false,
				"summary": {
					"totalCount": 3,
					"errorCount": 1,
					"warningCount": 1,
					"infoCount": 1,
					"filteredCount": 3,
					"rulesEvaluated": 14
				},
				"violations": [
					{
						"ruleId": "BPMN-001",
						"severity": "error",
						"category": "notation",
						"message": "Process pool has no start event.",
						"rationale": "BPMN 2.0 processes should declare explicit trigger entry points.",
						"suggestion": "Add a Start Event connected to the initial activity.",
						"diagramElementId": "shape-pool-1",
						"modelElementId": "model-pool-1",
						"elementName": "Fulfillment",
						"elementType": "BPPool"
					},
					{
						"ruleId": "BPMN-005",
						"severity": "warning",
						"category": "structure",
						"message": "Diverging gateway lacks a default flow.",
						"rationale": "Exclusive diverging gateways should specify a default fallback branch.",
						"suggestion": "Mark one outgoing SequenceFlow as default."
					},
					{
						"ruleId": "GEN-001",
						"severity": "info",
						"category": "naming",
						"message": "Element documentation is empty.",
						"rationale": "Documenting key elements aids long-term maintainability.",
						"suggestion": "Add concise documentation to the element."
					}
				]
			}`))
		}
	})
	mux.HandleFunc("/diagrams/diag-clean/validate", func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		recordedRequests = append(recordedRequests, r.URL.Path+"?minSeverity="+r.URL.Query().Get("minSeverity"))
		mu.Unlock()
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{
			"diagramId": "diag-clean",
			"diagramName": "Domain Model",
			"diagramType": "ClassDiagram",
			"valid": true,
			"summary": {
				"totalCount": 0,
				"errorCount": 0,
				"warningCount": 0,
				"infoCount": 0,
				"filteredCount": 0,
				"rulesEvaluated": 9
			},
			"violations": []
		}`))
	})
	mux.HandleFunc("/diagrams/diag-missing/validate", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusNotFound)
		_, _ = w.Write([]byte(`{"error":"Not Found","message":"Diagram not found: diag-missing"}`))
	})

	srv := httptest.NewServer(mux)
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	// 1. Default mode: 28 tools total, vp_validate_diagram registered with ReadOnlyHint=true.
	defaultSession, defaultCleanup := connectInMemory(t, client)
	defer defaultCleanup()

	defaultList, err := defaultSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools(default) failed: %v", err)
	}
	if len(defaultList.Tools) != 28 {
		t.Fatalf("got %d tools in default mode, want 28", len(defaultList.Tools))
	}

	var validateTool *mcp.Tool
	for _, tool := range defaultList.Tools {
		if tool.Name == "vp_validate_diagram" {
			validateTool = tool
			break
		}
	}
	if validateTool == nil {
		t.Fatal("expected vp_validate_diagram in default mode")
	}
	if validateTool.Annotations == nil || !validateTool.Annotations.ReadOnlyHint {
		t.Fatalf("vp_validate_diagram must have ReadOnlyHint=true, got %+v", validateTool.Annotations)
	}
	if strings.TrimSpace(validateTool.Description) == "" {
		t.Fatal("vp_validate_diagram description must be non-empty")
	}
	if validateTool.InputSchema == nil || validateTool.OutputSchema == nil {
		t.Fatal("vp_validate_diagram must expose InputSchema and OutputSchema")
	}

	// 2. ReadOnly mode: 13 tools total, vp_validate_diagram registered and callable.
	roSession, roCleanup := connectInMemoryWithOptions(t, client, mcpserver.Options{ReadOnly: true})
	defer roCleanup()

	roList, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools(read-only) failed: %v", err)
	}
	if len(roList.Tools) != 13 {
		t.Fatalf("got %d tools in read-only mode, want 13", len(roList.Tools))
	}
	var roFound bool
	for _, tool := range roList.Tools {
		if tool.Name == "vp_validate_diagram" {
			roFound = true
			if tool.Annotations == nil || !tool.Annotations.ReadOnlyHint {
				t.Fatalf("read-only vp_validate_diagram must have ReadOnlyHint=true")
			}
			break
		}
	}
	if !roFound {
		t.Fatal("expected vp_validate_diagram in read-only mode")
	}

	// 3. Default min_severity ("info") when omitted.
	resInfo, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_validate_diagram",
		Arguments: map[string]any{"diagram_id": "diag-flawed"},
	})
	if err != nil || resInfo.IsError {
		t.Fatalf("vp_validate_diagram(default) failed: err=%v res=%+v", err, resInfo)
	}
	var outInfo vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(extractText(t, resInfo)), &outInfo); err != nil {
		t.Fatalf("unmarshal info result: %v", err)
	}
	if outInfo.Valid || outInfo.DiagramID != "diag-flawed" || outInfo.DiagramName != "Order Process" || outInfo.DiagramType != "BusinessProcessDiagram" {
		t.Fatalf("unexpected info header: %+v", outInfo)
	}
	if outInfo.Summary.TotalCount != 3 || outInfo.Summary.ErrorCount != 1 || outInfo.Summary.WarningCount != 1 || outInfo.Summary.InfoCount != 1 || outInfo.Summary.FilteredCount != 3 || outInfo.Summary.RulesEvaluated != 14 {
		t.Fatalf("unexpected info summary: %+v", outInfo.Summary)
	}
	if len(outInfo.Violations) != 3 || outInfo.Violations[0].RuleID != "BPMN-001" || outInfo.Violations[0].DiagramElementID != "shape-pool-1" || outInfo.Violations[0].ModelElementID != "model-pool-1" {
		t.Fatalf("unexpected info violations: %+v", outInfo.Violations)
	}

	// 4. Explicit "warning" (with normalization) and "error".
	resWarn, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_validate_diagram",
		Arguments: map[string]any{"diagram_id": "diag-flawed", "min_severity": " WARNING "},
	})
	if err != nil || resWarn.IsError {
		t.Fatalf("vp_validate_diagram(warning) failed: err=%v res=%+v", err, resWarn)
	}
	var outWarn vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(extractText(t, resWarn)), &outWarn); err != nil {
		t.Fatalf("unmarshal warning result: %v", err)
	}
	if len(outWarn.Violations) != 2 || outWarn.Summary.FilteredCount != 2 {
		t.Fatalf("unexpected warning result: %+v", outWarn)
	}

	resErr, err := defaultSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_validate_diagram",
		Arguments: map[string]any{"diagram_id": "diag-flawed", "min_severity": "error"},
	})
	if err != nil || resErr.IsError {
		t.Fatalf("vp_validate_diagram(error) failed: err=%v res=%+v", err, resErr)
	}
	var outErr vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(extractText(t, resErr)), &outErr); err != nil {
		t.Fatalf("unmarshal error result: %v", err)
	}
	if len(outErr.Violations) != 1 || outErr.Violations[0].Severity != "error" || outErr.Summary.FilteredCount != 1 {
		t.Fatalf("unexpected error result: %+v", outErr)
	}

	// 5. Clean diagram returns valid=true, empty violations array, and explicit "filteredCount":0.
	resClean, err := roSession.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_validate_diagram",
		Arguments: map[string]any{"diagram_id": "diag-clean"},
	})
	if err != nil || resClean.IsError {
		t.Fatalf("vp_validate_diagram(clean) failed: err=%v res=%+v", err, resClean)
	}
	cleanRaw := extractText(t, resClean)
	if !strings.Contains(cleanRaw, `"filteredCount":0`) && !strings.Contains(cleanRaw, `"filteredCount": 0`) {
		t.Fatalf("expected clean result JSON to serialize explicit filteredCount=0, got: %s", cleanRaw)
	}
	var outClean vpclient.DiagramValidationResult
	if err := json.Unmarshal([]byte(cleanRaw), &outClean); err != nil {
		t.Fatalf("unmarshal clean result: %v", err)
	}
	if !outClean.Valid || outClean.Violations == nil || len(outClean.Violations) != 0 || outClean.Summary.FilteredCount != 0 {
		t.Fatalf("unexpected clean result: %+v", outClean)
	}

	mu.Lock()
	gotReqs := append([]string(nil), recordedRequests...)
	mu.Unlock()
	wantReqs := []string{
		"/diagrams/diag-flawed/validate?minSeverity=info",
		"/diagrams/diag-flawed/validate?minSeverity=warning",
		"/diagrams/diag-flawed/validate?minSeverity=error",
		"/diagrams/diag-clean/validate?minSeverity=info",
	}
	if len(gotReqs) != len(wantReqs) {
		t.Fatalf("recorded requests = %v, want %v", gotReqs, wantReqs)
	}
	for i := range wantReqs {
		if gotReqs[i] != wantReqs[i] {
			t.Errorf("request[%d] = %q, want %q", i, gotReqs[i], wantReqs[i])
		}
	}
}

func TestValidateDiagramValidationErrorsAndBridge404(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusNotFound)
		_, _ = w.Write([]byte(`{"error":"Not Found","message":"Diagram not found: missing-id"}`))
	}))
	defer srv.Close()

	client, err := vpclient.NewClient(srv.URL, srv.Client())
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	session, cleanup := connectInMemory(t, client)
	defer cleanup()
	ctx := context.Background()

	cases := []struct {
		name       string
		args       map[string]any
		wantSubstr string
	}{
		{
			name:       "blank diagram_id",
			args:       map[string]any{"diagram_id": "   "},
			wantSubstr: "diagram_id must not be empty",
		},
		{
			name:       "invalid min_severity",
			args:       map[string]any{"diagram_id": "diag-1", "min_severity": "critical"},
			wantSubstr: `invalid min_severity "critical": must be one of "error", "warning", or "info"`,
		},
		{
			name:       "bridge 404 propagated",
			args:       map[string]any{"diagram_id": "missing-id"},
			wantSubstr: "404",
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			res, err := session.CallTool(ctx, &mcp.CallToolParams{
				Name:      "vp_validate_diagram",
				Arguments: tc.args,
			})
			if err != nil {
				t.Fatalf("transport error calling vp_validate_diagram: %v", err)
			}
			if !res.IsError {
				t.Fatalf("expected IsError=true for %s", tc.name)
			}
			txt := extractText(t, res)
			if !strings.Contains(txt, tc.wantSubstr) {
				t.Fatalf("error text %q missing %q", txt, tc.wantSubstr)
			}
		})
	}
}

func TestReviewDiagramPromptIntegratesValidateDiagram(t *testing.T) {
	client, err := vpclient.NewClient("http://127.0.0.1:19876", nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	session, cleanup := connectInMemoryWithOptions(t, client, mcpserver.Options{ReadOnly: true})
	defer cleanup()
	ctx := context.Background()

	forbiddenWritePrefixes := []string{
		"vp_create_",
		"vp_update_",
		"vp_delete_",
		"vp_batch_mutate",
		"vp_save_project",
		"vp_layout_diagram",
	}

	t.Run("with_diagram_id", func(t *testing.T) {
		res, err := session.GetPrompt(ctx, &mcp.GetPromptParams{
			Name:      "vp_review_diagram",
			Arguments: map[string]string{"diagram_id": "diag-77"},
		})
		if err != nil {
			t.Fatalf("GetPrompt failed: %v", err)
		}
		txt := res.Messages[0].Content.(*mcp.TextContent).Text
		valIdx := strings.Index(txt, "vp_validate_diagram")
		getIdx := strings.Index(txt, "vp_get_diagram")
		if valIdx < 0 || getIdx < 0 || valIdx > getIdx {
			t.Fatalf("expected vp_validate_diagram before vp_get_diagram, got:\n%s", txt)
		}
		for _, must := range []string{
			"diag-77",
			"vp_get_element",
			"vp_export_diagram_image",
			"business logic",
			"architectural semantics",
			"Why It Violates",
		} {
			if !strings.Contains(txt, must) {
				t.Errorf("prompt missing %q:\n%s", must, txt)
			}
		}
		for _, forbidden := range forbiddenWritePrefixes {
			if strings.Contains(txt, forbidden) {
				t.Errorf("prompt must not reference write tool %q", forbidden)
			}
		}
	})

	t.Run("without_diagram_id", func(t *testing.T) {
		res, err := session.GetPrompt(ctx, &mcp.GetPromptParams{
			Name: "vp_review_diagram",
		})
		if err != nil {
			t.Fatalf("GetPrompt failed: %v", err)
		}
		txt := res.Messages[0].Content.(*mcp.TextContent).Text
		activeIdx := strings.Index(txt, "vp_get_active_diagram")
		valIdx := strings.Index(txt, "vp_validate_diagram")
		if activeIdx < 0 || valIdx < 0 || activeIdx > valIdx {
			t.Fatalf("expected vp_get_active_diagram followed by vp_validate_diagram, got:\n%s", txt)
		}
		for _, must := range []string{
			"vp_get_element",
			"vp_export_diagram_image",
			"business logic",
			"architectural semantics",
			"Why It Violates",
		} {
			if !strings.Contains(txt, must) {
				t.Errorf("prompt missing %q:\n%s", must, txt)
			}
		}
		for _, forbidden := range forbiddenWritePrefixes {
			if strings.Contains(txt, forbidden) {
				t.Errorf("prompt must not reference write tool %q", forbidden)
			}
		}
	})
}
