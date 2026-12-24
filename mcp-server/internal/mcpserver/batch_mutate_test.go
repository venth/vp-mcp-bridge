package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestBatchMutateToolSchemaExecutionAndReadOnlyFiltering(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.Method == http.MethodPost && r.URL.Path == "/batch" {
			var req vpclient.BatchMutateRequest
			_ = json.NewDecoder(r.Body).Decode(&req)
			if len(req.Operations) > 0 && req.Operations[0].Op == "delete_element" {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","code":"disallowed_operation","message":"Operation 'delete_element' is explicitly disallowed inside vp_batch_mutate","failed_step_index":0,"op":"delete_element","dry_run":false,"rolled_back":false}`))
				return
			}
			if req.DryRun {
				_, _ = w.Write([]byte(`{"dry_run":true,"validated":true,"operation_count":2,"executed_count":0,"aliases":{},"results":[]}`))
				return
			}
			_, _ = w.Write([]byte(`{"dry_run":false,"validated":true,"operation_count":2,"executed_count":2,"aliases":{"d1":"diag-10","c1":"cls-10"},"results":[{"step_index":0,"op":"create_diagram","alias":"d1","id":"diag-10","result":{"id":"diag-10","name":"BatchDiag","type":"ClassDiagram"}},{"step_index":1,"op":"create_element","alias":"c1","id":"cls-10","result":{"id":"cls-10","name":"Invoice","model_type":"Class"}}]}`))
			return
		}
		w.WriteHeader(http.StatusNotFound)
	}))
	defer srv.Close()

	vpClient, err := vpclient.NewClient(srv.URL, nil)
	if err != nil {
		t.Fatalf("NewClient failed: %v", err)
	}
	ctx := context.Background()

	// 1. Default mode: 27 tools total, vp_batch_mutate exposes InputSchema and OutputSchema.
	session, cleanup := connectInMemory(t, vpClient)
	defer cleanup()

	listRes, err := session.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools failed: %v", err)
	}
	if len(listRes.Tools) != 27 {
		t.Fatalf("got %d total tools, want 27 (12 read-only + 15 write)", len(listRes.Tools))
	}
	var batchTool *mcp.Tool
	for _, tool := range listRes.Tools {
		if tool.Name == "vp_batch_mutate" {
			batchTool = tool
			break
		}
	}
	if batchTool == nil {
		t.Fatalf("expected vp_batch_mutate to be registered")
	}
	if batchTool.InputSchema == nil || batchTool.OutputSchema == nil {
		t.Fatalf("expected vp_batch_mutate to expose both InputSchema and OutputSchema")
	}

	// 2. Call vp_batch_mutate with dry_run=true
	dryCall, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_batch_mutate",
		Arguments: map[string]any{
			"dry_run": true,
			"operations": []map[string]any{
				{"op": "create_diagram", "alias": "d1", "params": map[string]any{"diagram_type": "ClassDiagram", "name": "BatchDiag"}},
				{"op": "create_element", "alias": "c1", "params": map[string]any{"model_type": "Class", "name": "Invoice"}},
			},
		},
	})
	if err != nil || dryCall.IsError {
		t.Fatalf("vp_batch_mutate(dry_run) failed: err=%v res=%v", err, dryCall)
	}
	var dryOut vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(extractText(t, dryCall)), &dryOut); err != nil {
		t.Fatalf("unmarshal dry_run output: %v", err)
	}
	if !dryOut.DryRun || !dryOut.Validated || dryOut.ExecutedCount != 0 {
		t.Fatalf("unexpected dry_run output: %+v", dryOut)
	}

	// 3. Call vp_batch_mutate normally
	execCall, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_batch_mutate",
		Arguments: map[string]any{
			"operations": []map[string]any{
				{"op": "create_diagram", "alias": "d1", "params": map[string]any{"diagram_type": "ClassDiagram", "name": "BatchDiag"}},
				{"op": "create_element", "alias": "c1", "params": map[string]any{"model_type": "Class", "name": "Invoice"}},
			},
		},
	})
	if err != nil || execCall.IsError {
		t.Fatalf("vp_batch_mutate failed: err=%v res=%v", err, execCall)
	}
	var execOut vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(extractText(t, execCall)), &execOut); err != nil {
		t.Fatalf("unmarshal exec output: %v", err)
	}
	if execOut.ExecutedCount != 2 || execOut.Aliases["d1"] != "diag-10" || execOut.Aliases["c1"] != "cls-10" {
		t.Fatalf("unexpected exec output: %+v", execOut)
	}

	// 4. Error propagation preserves structured batch error details
	errCall, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_batch_mutate",
		Arguments: map[string]any{
			"operations": []map[string]any{
				{"op": "delete_element", "params": map[string]any{"element_id": "x", "confirm": true}},
			},
		},
	})
	if err != nil {
		t.Fatalf("transport error calling vp_batch_mutate: %v", err)
	}
	if !errCall.IsError {
		t.Fatalf("expected IsError=true for disallowed op")
	}
	errText := extractText(t, errCall)
	if !strings.Contains(errText, "400") || !strings.Contains(errText, "step_index=0") || !strings.Contains(errText, "disallowed_operation") {
		t.Errorf("expected structured 400 error details, got: %s", errText)
	}

	// 5. Read-only mode: 12 read-only tools, vp_batch_mutate excluded
	roSession, roCleanup := connectInMemoryWithOptions(t, vpClient, mcpserver.Options{ReadOnly: true})
	defer roCleanup()

	roList, err := roSession.ListTools(ctx, nil)
	if err != nil {
		t.Fatalf("ListTools(--read-only) failed: %v", err)
	}
	if len(roList.Tools) != 12 {
		t.Errorf("got %d read-only tools, want 12", len(roList.Tools))
	}
	for _, tool := range roList.Tools {
		if tool.Name == "vp_batch_mutate" {
			t.Errorf("vp_batch_mutate must NOT be registered in read-only mode")
		}
	}
}
