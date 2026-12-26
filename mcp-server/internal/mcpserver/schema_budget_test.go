package mcpserver_test

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"sort"
	"strings"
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
// after v0.4.1 Package 3 schema slimming and vp://guides/* extraction.
//
// If this test fails, do NOT simply raise the budget. Prefer moving verbose
// notation guides and examples into MCP Resources (e.g. vp://guides/*) and keep
// tool descriptions/schemas concise. Lower the ratchet when schemas shrink.
const (
	// toolsListBaselineBytes is the measured serialized tools/list payload size.
	toolsListBaselineBytes = 75047
	// toolsListBudgetBytes = baseline + 4096 bytes of headroom.
	toolsListBudgetBytes = toolsListBaselineBytes + 4096

	// largestToolBaselineBytes is the measured size of the largest single tool definition.
	largestToolBaselineBytes = 9417 // vp_update_element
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

	type toolSize struct {
		name string
		size int
	}
	sizes := make([]toolSize, 0, len(list.Tools))
	largestName, largestSize := "", 0
	for _, tool := range list.Tools {
		b, err := json.Marshal(tool)
		if err != nil {
			t.Fatalf("marshal tool %s: %v", tool.Name, err)
		}
		sizes = append(sizes, toolSize{name: tool.Name, size: len(b)})
		if len(b) > largestSize {
			largestName, largestSize = tool.Name, len(b)
		}
		if len(b) > perToolBudgetBytes {
			t.Errorf("tool %s definition is %d bytes, exceeding per-tool ceiling of %d bytes (largest baseline %d). "+
				"Slim the description/schema or move guidance into vp://guides/* resources.",
				tool.Name, len(b), perToolBudgetBytes, largestToolBaselineBytes)
		}
	}
	sort.Slice(sizes, func(i, j int) bool {
		if sizes[i].size != sizes[j].size {
			return sizes[i].size > sizes[j].size
		}
		return sizes[i].name < sizes[j].name
	})
	topN := 5
	if len(sizes) < topN {
		topN = len(sizes)
	}
	for i := 0; i < topN; i++ {
		t.Logf("top[%d]: %s (%d bytes)", i+1, sizes[i].name, sizes[i].size)
	}
	t.Logf("largest tool: %s (%d bytes, ceiling %d)", largestName, largestSize, perToolBudgetBytes)
}

func TestWriteToolsNudgeBatchMutateAndGuides(t *testing.T) {
	ts := httptest.NewServer(http.NotFoundHandler())
	defer ts.Close()

	client, err := vpclient.NewClient(ts.URL, ts.Client())
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}

	session, cleanup := connectInMemory(t, client)
	defer cleanup()

	list, err := session.ListTools(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListTools: %v", err)
	}

	want := map[string]bool{
		"vp_create_diagram":      false,
		"vp_create_element":      false,
		"vp_add_node_to_diagram": false,
		"vp_create_relationship": false,
	}
	for _, tool := range list.Tools {
		if _, ok := want[tool.Name]; !ok {
			continue
		}
		want[tool.Name] = true
		firstSentence := tool.Description
		if idx := strings.Index(firstSentence, ". "); idx >= 0 {
			firstSentence = firstSentence[:idx+1]
		}
		if !strings.Contains(firstSentence, "vp_batch_mutate") {
			t.Errorf("tool %q first sentence must nudge vp_batch_mutate, got: %s", tool.Name, firstSentence)
		}
		if !strings.Contains(tool.Description, "vp://guides/") {
			t.Errorf("tool %q description must reference a vp://guides/ resource, got: %s", tool.Name, tool.Description)
		}
	}
	for name, seen := range want {
		if !seen {
			t.Errorf("missing expected tool %q", name)
		}
	}
}

func TestActivationDiagramOnlyNoteInToolsAndServerInstructions(t *testing.T) {
	ts := httptest.NewServer(http.NotFoundHandler())
	defer ts.Close()

	client, err := vpclient.NewClient(ts.URL, ts.Client())
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}

	session, cleanup := connectInMemory(t, client)
	defer cleanup()

	initRes := session.InitializeResult()
	if initRes == nil {
		t.Fatal("InitializeResult() returned nil")
	}
	for _, wantSubstr := range []string{"Activation", "InteractionDiagram", "vp_get_element", "404"} {
		if !strings.Contains(initRes.Instructions, wantSubstr) {
			t.Errorf("server Instructions missing %q, got: %s", wantSubstr, initRes.Instructions)
		}
	}

	list, err := session.ListTools(context.Background(), nil)
	if err != nil {
		t.Fatalf("ListTools: %v", err)
	}

	checked := map[string]bool{
		"vp_get_diagram": false,
		"vp_get_element": false,
	}
	for _, tool := range list.Tools {
		if _, ok := checked[tool.Name]; !ok {
			continue
		}
		checked[tool.Name] = true
		for _, wantSubstr := range []string{"Activation", "InteractionDiagram", "404"} {
			if !strings.Contains(tool.Description, wantSubstr) {
				t.Errorf("tool %q description missing %q, got: %s", tool.Name, wantSubstr, tool.Description)
			}
		}
	}
	for name, seen := range checked {
		if !seen {
			t.Errorf("missing expected tool %q", name)
		}
	}
}

func TestServerInstructionsReadOnlyVsReadWrite(t *testing.T) {
	ts := httptest.NewServer(http.NotFoundHandler())
	defer ts.Close()

	client, err := vpclient.NewClient(ts.URL, ts.Client())
	if err != nil {
		t.Fatalf("NewClient: %v", err)
	}

	rwSession, rwCleanup := connectInMemoryWithOptions(t, client, mcpserver.Options{ReadOnly: false})
	defer rwCleanup()

	rwInit := rwSession.InitializeResult()
	if rwInit == nil {
		t.Fatal("read-write InitializeResult() returned nil")
	}
	if !strings.Contains(rwInit.Instructions, "vp_batch_mutate") {
		t.Errorf("read-write server Instructions should mention vp_batch_mutate, got: %s", rwInit.Instructions)
	}
	if !strings.Contains(rwInit.Instructions, "vp://guides/*") {
		t.Errorf("read-write server Instructions should mention vp://guides/*, got: %s", rwInit.Instructions)
	}

	roSession, roCleanup := connectInMemoryWithOptions(t, client, mcpserver.Options{ReadOnly: true})
	defer roCleanup()

	roInit := roSession.InitializeResult()
	if roInit == nil {
		t.Fatal("read-only InitializeResult() returned nil")
	}
	if strings.Contains(roInit.Instructions, "vp_batch_mutate") {
		t.Errorf("read-only server Instructions must omit vp_batch_mutate, got: %s", roInit.Instructions)
	}
	for _, wantSubstr := range []string{"vp://guides/*", "Activation", "InteractionDiagram"} {
		if !strings.Contains(roInit.Instructions, wantSubstr) {
			t.Errorf("read-only server Instructions missing %q, got: %s", wantSubstr, roInit.Instructions)
		}
	}
}
