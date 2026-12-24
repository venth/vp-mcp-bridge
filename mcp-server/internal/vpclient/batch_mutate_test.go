package vpclient_test

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestBatchMutateSuccessDryRunAndStructuredErrors(t *testing.T) {
	t.Run("success_and_dry_run", func(t *testing.T) {
		var gotMethod, gotPath string
		var gotBody map[string]any
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			gotMethod = r.Method
			gotPath = r.URL.Path
			_ = json.NewDecoder(r.Body).Decode(&gotBody)
			w.Header().Set("Content-Type", "application/json")
			if dry, _ := gotBody["dry_run"].(bool); dry {
				_, _ = w.Write([]byte(`{"dry_run":true,"validated":true,"operation_count":1,"executed_count":0,"aliases":{},"results":[]}`))
				return
			}
			_, _ = w.Write([]byte(`{"dry_run":false,"validated":true,"operation_count":2,"executed_count":2,"aliases":{"d1":"diag-1","c1":"cls-1"},"results":[{"step_index":0,"op":"create_diagram","alias":"d1","id":"diag-1","result":{"id":"diag-1","name":"Domain","type":"ClassDiagram"}},{"step_index":1,"op":"create_element","alias":"c1","id":"cls-1","result":{"id":"cls-1","name":"Order","model_type":"Class"}}]}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		res, err := client.BatchMutate(context.Background(), vpclient.BatchMutateRequest{
			DryRun: false,
			Operations: []vpclient.BatchOperation{
				{Op: "create_diagram", Alias: "d1", Params: map[string]any{"diagram_type": "ClassDiagram", "name": "Domain"}},
				{Op: "create_element", Alias: "c1", Params: map[string]any{"model_type": "Class", "name": "Order"}},
			},
		})
		if err != nil {
			t.Fatalf("BatchMutate failed: %v", err)
		}
		if gotMethod != http.MethodPost || gotPath != "/batch" {
			t.Fatalf("got %s %s, want POST /batch", gotMethod, gotPath)
		}
		if res.DryRun || !res.Validated || res.OperationCount != 2 || res.ExecutedCount != 2 {
			t.Fatalf("unexpected result: %+v", res)
		}
		if res.Aliases["d1"] != "diag-1" || res.Aliases["c1"] != "cls-1" || len(res.Results) != 2 {
			t.Fatalf("unexpected aliases/results: %+v", res)
		}

		dryRes, err := client.BatchMutate(context.Background(), vpclient.BatchMutateRequest{
			DryRun: true,
			Operations: []vpclient.BatchOperation{
				{Op: "create_diagram", Params: map[string]any{"diagram_type": "ClassDiagram", "name": "Domain"}},
			},
		})
		if err != nil {
			t.Fatalf("BatchMutate(dry_run) failed: %v", err)
		}
		if !dryRes.DryRun || !dryRes.Validated || dryRes.ExecutedCount != 0 {
			t.Fatalf("unexpected dry_run result: %+v", dryRes)
		}
	})

	t.Run("structured_phase1_and_phase2_error_decoding", func(t *testing.T) {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			var body map[string]any
			_ = json.NewDecoder(r.Body).Decode(&body)
			w.Header().Set("Content-Type", "application/json")
			ops, _ := body["operations"].([]any)
			if len(ops) == 1 {
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"status":400,"error":"Bad Request","code":"invalid_ref","message":"Unknown alias reference '$ref:missing'","failed_step_index":0,"op":"add_node_to_diagram","dry_run":false,"rolled_back":false}`))
				return
			}
			w.WriteHeader(http.StatusConflict)
			_, _ = w.Write([]byte(`{"status":409,"error":"Ambiguous shape","code":"conflict","message":"Ambiguous shape","failed_step_index":3,"op":"create_relationship","dry_run":false,"rolled_back":false,"rollback_warnings":["Step 2 (layout_diagram): could not revert"]}`))
		}))
		defer srv.Close()

		client, err := vpclient.NewClient(srv.URL, nil)
		if err != nil {
			t.Fatalf("NewClient failed: %v", err)
		}

		_, err = client.BatchMutate(context.Background(), vpclient.BatchMutateRequest{
			Operations: []vpclient.BatchOperation{{Op: "add_node_to_diagram", Params: map[string]any{}}},
		})
		var apiErr *vpclient.APIError
		if !errors.As(err, &apiErr) {
			t.Fatalf("expected APIError, got %T: %v", err, err)
		}
		if apiErr.StatusCode != 400 || apiErr.Code != "invalid_ref" || apiErr.FailedStepIndex == nil || *apiErr.FailedStepIndex != 0 {
			t.Fatalf("unexpected 400 APIError: %+v", apiErr)
		}
		if apiErr.RolledBack == nil || *apiErr.RolledBack {
			t.Fatalf("expected rolled_back=false, got %+v", apiErr.RolledBack)
		}
		if !strings.Contains(apiErr.Error(), "step_index=0") || !strings.Contains(apiErr.Error(), "code=invalid_ref") {
			t.Errorf("error string missing structured details: %s", apiErr.Error())
		}

		_, err = client.BatchMutate(context.Background(), vpclient.BatchMutateRequest{
			Operations: []vpclient.BatchOperation{
				{Op: "create_diagram", Params: map[string]any{}},
				{Op: "create_relationship", Params: map[string]any{}},
			},
		})
		apiErr = nil
		if !errors.As(err, &apiErr) {
			t.Fatalf("expected APIError, got %T: %v", err, err)
		}
		if apiErr.StatusCode != 409 || apiErr.FailedStepIndex == nil || *apiErr.FailedStepIndex != 3 || len(apiErr.RollbackWarnings) != 1 {
			t.Fatalf("unexpected 409 APIError: %+v", apiErr)
		}
		if !strings.Contains(apiErr.Error(), "rollback_warnings=") {
			t.Errorf("error string missing rollback_warnings: %s", apiErr.Error())
		}
	})
}
