package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// Schema budget ratchet for the MCP tools/list surface.
//
// Every byte of tools/list is sent to the LLM client on connect, so the
// serialized schema is a shared, limited budget. Baselines below were measured
// on the default (write-enabled) server with 28 tools (13 read-only + 15 write)
// after v0.4.0 P4 plus the vp_layout_diagram UX safety warning.
//
// If this test fails, do NOT simply raise the budget. Prefer moving verbose
// notation guides and examples into MCP Resources (e.g. vp://guides/*) and keep
// tool descriptions/schemas concise. Lower the ratchet when schemas shrink.
const (
	// toolsListBaselineBytes is the measured serialized tools/list payload size.
	toolsListBaselineBytes = 103391
	// toolsListBudgetBytes = baseline + 4096 bytes of headroom.
	toolsListBudgetBytes = toolsListBaselineBytes + 4096

	// largestToolBaselineBytes is the measured size of the largest single tool definition.
	largestToolBaselineBytes = 19623 // vp_create_element
	// perToolBudgetBytes = largest tool baseline + 1024 bytes of headroom.
	perToolBudgetBytes = largestToolBaselineBytes + 1024
)

func TestToolsListSchemaBudgetRatchet(t *testing.T) {
	ts := httptest.NewServer(http.NotFoundHandler())
	defer ts.Close()

	client, err := vpclient.NewClient(ts.URL, ts.Client())
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}
	srv := mcpserver.New(client, "0.4.0-test")

	ctx := context.Background()
	t1, t2 := mcp.NewInMemoryTransports()
	if _, err := srv.Connect(ctx, t1, nil); err != nil {
		t.Fatalf("server connect: %v", err)
	}
	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "test", Version: "1.0.0"}, nil)
	session, err := mcpClient.Connect(ctx, t2, nil)
	if err != nil {
		t.Fatalf("client connect: %v", err)
	}
	defer session.Close()

	list, err := session.ListTools(ctx, &mcp.ListToolsParams{})
	if err != nil {
		t.Fatalf("ListTools: %v", err)
	}
	if len(list.Tools) != 28 {
		t.Fatalf("expected 28 tools, got %d", len(list.Tools))
	}

	payload, err := json.Marshal(list)
	if err != nil {
		t.Fatalf("marshal tools/list: %v", err)
	}
	t.Logf("tools/list serialized size: %d bytes (budget %d)", len(payload), toolsListBudgetBytes)
	if len(payload) > toolsListBudgetBytes {
		t.Errorf("tools/list payload is %d bytes, exceeding budget of %d bytes (baseline %d). "+
			"Move verbose notation guides into MCP Resources (vp://guides/*) instead of growing tool schemas.",
			len(payload), toolsListBudgetBytes, toolsListBaselineBytes)
	}

	largestName, largestSize := "", 0
	for _, tool := range list.Tools {
		b, err := json.Marshal(tool)
		if err != nil {
			t.Fatalf("marshal tool %s: %v", tool.Name, err)
		}
		if len(b) > largestSize {
			largestName, largestSize = tool.Name, len(b)
		}
		if len(b) > perToolBudgetBytes {
			t.Errorf("tool %s definition is %d bytes, exceeding per-tool ceiling of %d bytes (largest baseline %d). "+
				"Slim the description/schema or move guidance into vp://guides/* resources.",
				tool.Name, len(b), perToolBudgetBytes, largestToolBaselineBytes)
		}
	}
	t.Logf("largest tool: %s (%d bytes, ceiling %d)", largestName, largestSize, perToolBudgetBytes)
}
