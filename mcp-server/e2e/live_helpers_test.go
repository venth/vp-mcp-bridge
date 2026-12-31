//go:build live

package e2e_test

import (
	"context"
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func isLiveKeepEnabled() bool {
	return e2e.IsTruthyEnv(os.Getenv(e2e.EnvLiveKeep))
}

func requireLiveSandbox(t *testing.T, client *vpclient.Client) *vpclient.HealthStatus {
	t.Helper()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf(
			"live Visual Paradigm bridge unreachable at %s (start VP 18.1 with vp-mcp-bridge plugin first): %v",
			e2e.ResolveLiveBaseURL(os.Getenv),
			err,
		)
	}
	allowAny := e2e.IsTruthyEnv(os.Getenv(e2e.EnvLiveAllowAnyProject))
	if err := e2e.CheckLiveSandbox(health, allowAny); err != nil {
		t.Fatalf("%v", err)
	}
	return health
}

func requireDiagramCapability(t *testing.T, health *vpclient.HealthStatus, diagramType string) {
	t.Helper()
	if reason, ok := e2e.CheckDiagramCapability(health, diagramType); !ok {
		t.Skip(reason)
	}
}

func connectLiveMCPSession(t *testing.T) (*mcp.ClientSession, *vpclient.Client, *vpclient.HealthStatus, func()) {
	t.Helper()

	baseURL := e2e.ResolveLiveBaseURL(os.Getenv)
	client, err := vpclient.NewClient(baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient(%q): %v", baseURL, err)
	}

	health := requireLiveSandbox(t, client)
	t.Logf(
		"connected to live VP %s (plugin %s, project=%q, file=%q, sandbox=%t) at %s",
		health.VpVersion,
		health.PluginVersion,
		health.ProjectName,
		health.ProjectFileName,
		health.Sandbox,
		baseURL,
	)

	srv := mcpserver.New(client, "live-golden")
	t1, t2 := mcp.NewInMemoryTransports()
	if _, err := srv.Connect(context.Background(), t1, nil); err != nil {
		t.Fatalf("server connect: %v", err)
	}
	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "live-golden-test", Version: "1.0.0"}, nil)
	session, err := mcpClient.Connect(context.Background(), t2, nil)
	if err != nil {
		t.Fatalf("client connect: %v", err)
	}
	return session, client, health, func() {
		_ = session.Close()
	}
}

func callLiveToolText(t *testing.T, ctx context.Context, session *mcp.ClientSession, name string, args map[string]any) string {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      name,
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool %s failed: %v", name, err)
	}
	var out strings.Builder
	for _, c := range res.Content {
		if tc, ok := c.(*mcp.TextContent); ok {
			out.WriteString(tc.Text)
		}
	}
	if res.IsError {
		t.Fatalf("tool %s returned error: %s", name, out.String())
	}
	return out.String()
}

type liveArtifactTracker struct {
	t               *testing.T
	session         *mcp.ClientSession
	client          *vpclient.Client
	baselineDiags   map[string]bool
	baselineOrphans int
	diagrams        []vpclient.DiagramSummary
	elements        []string
	traceLinks      []vpclient.DeleteTraceabilityLinkRequest
}

func newLiveArtifactTracker(t *testing.T, ctx context.Context, session *mcp.ClientSession, client *vpclient.Client) *liveArtifactTracker {
	t.Helper()

	diags, err := client.ListDiagrams(ctx)
	if err != nil {
		t.Fatalf("baseline ListDiagrams: %v", err)
	}
	diagSet := make(map[string]bool, len(diags))
	for _, d := range diags {
		diagSet[d.ID] = true
	}

	incDup := false
	orphans, err := client.FindOrphanElements(ctx, vpclient.FindOrphanElementsOptions{
		IncludeDuplicates: &incDup,
	})
	if err != nil {
		t.Fatalf("baseline FindOrphanElements: %v", err)
	}

	tracker := &liveArtifactTracker{
		t:               t,
		session:         session,
		client:          client,
		baselineDiags:   diagSet,
		baselineOrphans: orphans.OrphanCount,
	}

	t.Cleanup(tracker.cleanup)
	return tracker
}

func (tr *liveArtifactTracker) trackDiagram(id, name, diagType string) {
	if id == "" {
		return
	}
	tr.diagrams = append(tr.diagrams, vpclient.DiagramSummary{ID: id, Name: name, Type: diagType})
}

func (tr *liveArtifactTracker) trackElement(id string) {
	if id == "" {
		return
	}
	tr.elements = append(tr.elements, id)
}

func (tr *liveArtifactTracker) trackTraceLink(req vpclient.DeleteTraceabilityLinkRequest) {
	tr.traceLinks = append(tr.traceLinks, req)
}

func (tr *liveArtifactTracker) cleanup() {
	if isLiveKeepEnabled() {
		for _, d := range tr.diagrams {
			tr.t.Logf("%s=1: keeping diagram %q (%s, id=%s) for visual inspection", e2e.EnvLiveKeep, d.Name, d.Type, d.ID)
		}
		return
	}

	cleanCtx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	// 1. Delete traceability links first so neither endpoint retains dangling links.
	for i := len(tr.traceLinks) - 1; i >= 0; i-- {
		link := tr.traceLinks[i]
		if _, err := tr.client.DeleteTraceabilityLink(cleanCtx, link); err != nil {
			tr.t.Logf("cleanup DeleteTraceabilityLink(%+v) failed: %v", link, err)
		}
	}

	// 2. Delete created diagrams via vp_delete_diagram(confirm=true).
	for i := len(tr.diagrams) - 1; i >= 0; i-- {
		d := tr.diagrams[i]
		if _, err := tr.client.DeleteDiagram(cleanCtx, d.ID, true); err != nil {
			tr.t.Errorf("cleanup DeleteDiagram(%q, id=%s) failed: %v", d.Name, d.ID, err)
		}
	}

	// 3. Delete created model elements via vp_delete_element(confirm=true) in reverse creation order.
	for i := len(tr.elements) - 1; i >= 0; i-- {
		id := tr.elements[i]
		if _, err := tr.client.DeleteElement(cleanCtx, id, true); err != nil {
			// Ignore 404 when a parent deletion or InteractionDiagram cascade already deleted this element.
			if apiErr, ok := err.(*vpclient.APIError); ok && apiErr.StatusCode == 404 {
				continue
			}
			tr.t.Errorf("cleanup DeleteElement(%s) failed: %v", id, err)
		}
	}

	// 4. Verify zero leaked diagrams and zero leaked orphans relative to baseline.
	afterDiags, err := tr.client.ListDiagrams(cleanCtx)
	if err != nil {
		tr.t.Errorf("post-cleanup ListDiagrams failed: %v", err)
		return
	}
	var leakedDiags []string
	for _, d := range afterDiags {
		if !tr.baselineDiags[d.ID] {
			leakedDiags = append(leakedDiags, d.Name+"("+d.Type+","+d.ID+")")
		}
	}
	if len(leakedDiags) > 0 {
		tr.t.Errorf("cleanup leaked %d diagram(s): %v", len(leakedDiags), leakedDiags)
	}

	incDup := false
	afterOrphans, err := tr.client.FindOrphanElements(cleanCtx, vpclient.FindOrphanElementsOptions{
		IncludeDuplicates: &incDup,
	})
	if err != nil {
		tr.t.Errorf("post-cleanup FindOrphanElements failed: %v", err)
		return
	}
	if afterOrphans.OrphanCount > tr.baselineOrphans {
		raw, _ := json.Marshal(afterOrphans.Orphans)
		tr.t.Errorf(
			"cleanup leaked %d orphan element(s) (baseline=%d, after=%d): %s",
			afterOrphans.OrphanCount-tr.baselineOrphans,
			tr.baselineOrphans,
			afterOrphans.OrphanCount,
			string(raw),
		)
	}
}

// TestSandboxGuardLive verifies that the live bridge enforces the sandbox guard
// (passes on a vp-mcp-bridge:sandbox project; fails closed on any non-sandbox project).
func TestSandboxGuardLive(t *testing.T) {
	baseURL := e2e.ResolveLiveBaseURL(os.Getenv)
	client, err := vpclient.NewClient(baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient(%q): %v", baseURL, err)
	}
	health := requireLiveSandbox(t, client)
	if !health.Sandbox && !e2e.IsTruthyEnv(os.Getenv(e2e.EnvLiveAllowAnyProject)) {
		t.Fatalf("expected sandbox=true after requireLiveSandbox, got %+v", health)
	}
	t.Logf("sandbox guard passed: project=%q file=%q sandbox=%t", health.ProjectName, health.ProjectFileName, health.Sandbox)
}
