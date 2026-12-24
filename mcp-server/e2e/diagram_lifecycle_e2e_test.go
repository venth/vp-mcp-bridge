//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

var pngMagicBytes = []byte{0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}

func TestWrite_DiagramLifecycleGeometryLayoutAndExport(t *testing.T) {
	requireWriteAllowed(t)

	session, cleanup := connectStdioSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	suffix := mustUniqueSuffix(t)
	classDiagramName := "E2E_Lifecycle_Class_" + suffix
	subDiagramName := "E2E_Lifecycle_Seq_" + suffix

	// 1. Create a new ClassDiagram via vp_create_diagram.
	createdDiagram := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type":  "ClassDiagram",
		"name":          classDiagramName,
		"documentation": "E2E lifecycle test diagram " + suffix,
	})
	if strings.TrimSpace(createdDiagram.ID) == "" {
		t.Fatalf("vp_create_diagram returned empty ID: %+v", createdDiagram)
	}
	if createdDiagram.Name != classDiagramName {
		t.Fatalf("created diagram name = %q, want %q", createdDiagram.Name, classDiagramName)
	}
	if createdDiagram.Type != "ClassDiagram" {
		t.Fatalf("created diagram type = %q, want %q", createdDiagram.Type, "ClassDiagram")
	}

	// Verify it appears in vp_list_diagrams.
	listRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
	if err != nil {
		t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
	}
	if listRes.IsError {
		t.Fatalf("vp_list_diagrams returned error: %s", extractToolText(t, listRes))
	}
	var listOut mcpserver.ListDiagramsOutput
	if err := json.Unmarshal([]byte(extractToolText(t, listRes)), &listOut); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams response: %v", err)
	}
	foundInList := false
	for _, d := range listOut.Diagrams {
		if d.ID == createdDiagram.ID && d.Name == classDiagramName {
			foundInList = true
			break
		}
	}
	if !foundInList {
		t.Fatalf("created diagram %q (%q) not found in vp_list_diagrams (%d diagrams)",
			createdDiagram.ID, classDiagramName, len(listOut.Diagrams))
	}

	// Verify it is readable via vp_get_diagram.
	initialGraph := callGetDiagramWithBounds(t, ctx, session, createdDiagram.ID, true)
	if initialGraph.ID != createdDiagram.ID || initialGraph.Name != classDiagramName {
		t.Fatalf("vp_get_diagram mismatch: got id=%q name=%q", initialGraph.ID, initialGraph.Name)
	}

	// 2. Create Package container and Class elements and add them to the new diagram.
	pkgElem := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Package",
		"name":       "E2E_Pkg_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, pkgElem.ID) })

	clsElem := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       "E2E_Cls_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, clsElem.ID) })

	peerElem := callCreateElement(t, ctx, session, map[string]any{
		"model_type": "Class",
		"name":       "E2E_Peer_" + suffix,
	})
	t.Cleanup(func() { bestEffortDeleteElement(t, session, peerElem.ID) })

	pkgNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       createdDiagram.ID,
		"model_element_id": pkgElem.ID,
		"x":                40,
		"y":                40,
		"width":            320,
		"height":           220,
	})
	clsNode := callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       createdDiagram.ID,
		"model_element_id": clsElem.ID,
		"x":                420,
		"y":                60,
		"width":            140,
		"height":           70,
	})
	_ = callAddNodeToDiagram(t, ctx, session, map[string]any{
		"diagram_id":       createdDiagram.ID,
		"model_element_id": peerElem.ID,
		"x":                420,
		"y":                180,
		"width":            140,
		"height":           70,
	})

	// 3. Update geometry and reparent clsNode into pkgNode via vp_update_diagram_element.
	updatedNode := callUpdateDiagramElement(t, ctx, session, map[string]any{
		"diagram_id":                createdDiagram.ID,
		"diagram_element_id":        clsNode.ID,
		"x":                         80,
		"y":                         100,
		"width":                     180,
		"height":                    90,
		"parent_diagram_element_id": pkgNode.ID,
	})
	if updatedNode.ID != clsNode.ID {
		t.Fatalf("updated node ID = %q, want %q", updatedNode.ID, clsNode.ID)
	}
	if updatedNode.Bounds == nil {
		t.Fatalf("expected updated node bounds to be populated")
	}
	if updatedNode.Bounds.X != 80 || updatedNode.Bounds.Y != 100 || updatedNode.Bounds.Width != 180 || updatedNode.Bounds.Height != 90 {
		t.Fatalf("unexpected updated bounds: %+v", updatedNode.Bounds)
	}
	if updatedNode.ParentID != pkgNode.ID {
		t.Fatalf("updated node parentId = %q, want %q", updatedNode.ParentID, pkgNode.ID)
	}

	// Verify updated geometry and container parenting via vp_get_diagram.
	graphAfterUpdate := callGetDiagramWithBounds(t, ctx, session, createdDiagram.ID, true)
	foundCls := findNodeByID(graphAfterUpdate.Nodes, clsNode.ID)
	if foundCls == nil {
		t.Fatalf("class node %q not found in vp_get_diagram after update", clsNode.ID)
	}
	if foundCls.ParentID != pkgNode.ID {
		t.Errorf("vp_get_diagram parentId = %q, want %q", foundCls.ParentID, pkgNode.ID)
	}
	if foundCls.Bounds == nil || foundCls.Bounds.X != 80 || foundCls.Bounds.Y != 100 || foundCls.Bounds.Width != 180 || foundCls.Bounds.Height != 90 {
		t.Errorf("vp_get_diagram bounds = %+v, want {X:80 Y:100 Width:180 Height:90}", foundCls.Bounds)
	}

	// Detach clsNode back to diagram root using empty string.
	detachedNode := callUpdateDiagramElement(t, ctx, session, map[string]any{
		"diagram_id":                createdDiagram.ID,
		"diagram_element_id":        clsNode.ID,
		"parent_diagram_element_id": "",
	})
	if detachedNode.ParentID != "" {
		t.Errorf("detached node parentId = %q, want empty", detachedNode.ParentID)
	}
	graphAfterDetach := callGetDiagramWithBounds(t, ctx, session, createdDiagram.ID, true)
	foundDetached := findNodeByID(graphAfterDetach.Nodes, clsNode.ID)
	if foundDetached == nil {
		t.Fatalf("class node %q not found in vp_get_diagram after detach", clsNode.ID)
	}
	if foundDetached.ParentID != "" {
		t.Errorf("vp_get_diagram parentId after detach = %q, want empty", foundDetached.ParentID)
	}

	// 4. Create a second diagram and link it as a subdiagram of clsElem (idempotently).
	subDiagram := callCreateDiagram(t, ctx, session, map[string]any{
		"diagram_type": "InteractionDiagram",
		"name":         subDiagramName,
	})
	linkFirst := callLinkSubdiagram(t, ctx, session, map[string]any{
		"element_id": clsElem.ID,
		"diagram_id": subDiagram.ID,
	})
	if linkFirst.ElementID != clsElem.ID || linkFirst.DiagramID != subDiagram.ID {
		t.Fatalf("unexpected link response: %+v", linkFirst)
	}
	if linkFirst.AlreadyLinked {
		t.Errorf("expected alreadyLinked=false on first link, got true")
	}

	// Verify subdiagram appears in vp_get_element.
	elemWithSub := callGetElement(t, ctx, session, clsElem.ID, map[string]any{
		"include_diagrams": true,
	})
	foundSub := false
	for _, sd := range elemWithSub.SubDiagrams {
		if sd.ID == subDiagram.ID {
			foundSub = true
			break
		}
	}
	if !foundSub {
		t.Fatalf("subdiagram %q not found in vp_get_element subDiagrams: %+v", subDiagram.ID, elemWithSub.SubDiagrams)
	}

	// Calling vp_link_subdiagram again must be idempotent.
	linkSecond := callLinkSubdiagram(t, ctx, session, map[string]any{
		"element_id": clsElem.ID,
		"diagram_id": subDiagram.ID,
	})
	if !linkSecond.AlreadyLinked {
		t.Errorf("expected alreadyLinked=true on second link, got false")
	}

	// 5. Run auto-layout (default auto and oriented hierarchical) on the populated diagram.
	layoutRes := callLayoutDiagram(t, ctx, session, map[string]any{
		"diagram_id":  createdDiagram.ID,
		"layout_type": "auto",
	})
	if layoutRes.DiagramID != createdDiagram.ID {
		t.Errorf("layout diagramId = %q, want %q", layoutRes.DiagramID, createdDiagram.ID)
	}
	if layoutRes.ElementCount < 3 {
		t.Errorf("layout elementCount = %d, want >= 3", layoutRes.ElementCount)
	}

	hierLayoutRes := callLayoutDiagram(t, ctx, session, map[string]any{
		"diagram_id":  createdDiagram.ID,
		"layout_type": "hierarchical",
		"orientation": "top_to_bottom",
	})
	if hierLayoutRes.LayoutType != "hierarchical" || hierLayoutRes.Orientation != "top_to_bottom" {
		t.Errorf("unexpected hierarchical layout result: %+v", hierLayoutRes)
	}

	graphAfterLayout := callGetDiagramWithBounds(t, ctx, session, createdDiagram.ID, true)
	for _, n := range graphAfterLayout.Nodes {
		if n.Bounds == nil || n.Bounds.Width <= 0 || n.Bounds.Height <= 0 {
			t.Errorf("node %q has invalid bounds after layout: %+v", n.ID, n.Bounds)
		}
	}

	// 6. Export diagram image as PNG and SVG.
	pngRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": createdDiagram.ID,
			"format":     "png",
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_export_diagram_image (png) failed: %v", err)
	}
	if pngRes.IsError {
		t.Fatalf("vp_export_diagram_image (png) returned error: %s", extractToolText(t, pngRes))
	}
	var imgContent *mcp.ImageContent
	for _, c := range pngRes.Content {
		if ic, ok := c.(*mcp.ImageContent); ok {
			imgContent = ic
			break
		}
	}
	if imgContent == nil {
		t.Fatalf("expected ImageContent in PNG export response, got %#v", pngRes.Content)
	}
	if imgContent.MIMEType != "image/png" {
		t.Errorf("PNG MIMEType = %q, want image/png", imgContent.MIMEType)
	}
	if !bytes.HasPrefix(imgContent.Data, pngMagicBytes) {
		t.Fatalf("PNG export data does not start with PNG magic bytes (len=%d)", len(imgContent.Data))
	}

	svgRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": createdDiagram.ID,
			"format":     "svg",
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_export_diagram_image (svg) failed: %v", err)
	}
	if svgRes.IsError {
		t.Fatalf("vp_export_diagram_image (svg) returned error: %s", extractToolText(t, svgRes))
	}
	svgText := extractToolText(t, svgRes)
	if !strings.Contains(svgText, "<svg") || !strings.Contains(svgText, "</svg>") {
		t.Fatalf("SVG export does not contain valid <svg>...</svg> markup (len=%d)", len(svgText))
	}
}

func TestReadOnly_ExportDiagramImageWorksInReadOnlyMode(t *testing.T) {
	requireBridgeOnline(t)

	session, cleanup := connectStdioSessionWithArgs(t, "--read-only")
	defer cleanup()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	listRes, err := session.CallTool(ctx, &mcp.CallToolParams{Name: "vp_list_diagrams"})
	if err != nil {
		t.Fatalf("CallTool vp_list_diagrams failed: %v", err)
	}
	if listRes.IsError {
		t.Fatalf("vp_list_diagrams returned error: %s", extractToolText(t, listRes))
	}
	var listOut mcpserver.ListDiagramsOutput
	if err := json.Unmarshal([]byte(extractToolText(t, listRes)), &listOut); err != nil {
		t.Fatalf("unmarshal vp_list_diagrams response: %v", err)
	}
	if len(listOut.Diagrams) == 0 {
		t.Skip("no diagrams in project to export")
	}

	diagramID := listOut.Diagrams[0].ID
	pngRes, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_export_diagram_image",
		Arguments: map[string]any{
			"diagram_id": diagramID,
			"format":     "png",
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_export_diagram_image in --read-only mode failed: %v", err)
	}
	if pngRes.IsError {
		t.Fatalf("vp_export_diagram_image in --read-only mode returned error: %s", extractToolText(t, pngRes))
	}
	var imgContent *mcp.ImageContent
	for _, c := range pngRes.Content {
		if ic, ok := c.(*mcp.ImageContent); ok {
			imgContent = ic
			break
		}
	}
	if imgContent == nil || imgContent.MIMEType != "image/png" || !bytes.HasPrefix(imgContent.Data, pngMagicBytes) {
		t.Fatalf("expected valid PNG ImageContent in --read-only mode, got %#v", pngRes.Content)
	}
}

func callCreateDiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) vpclient.DiagramSummary {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_create_diagram",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_create_diagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_create_diagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.DiagramSummary
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_create_diagram response: %v", err)
	}
	return out
}

func callLinkSubdiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) vpclient.SubdiagramLink {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_link_subdiagram",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_link_subdiagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_link_subdiagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.SubdiagramLink
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_link_subdiagram response: %v", err)
	}
	return out
}

func callUpdateDiagramElement(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) vpclient.Node {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_update_diagram_element",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_update_diagram_element failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_update_diagram_element returned error: %s", extractToolText(t, res))
	}
	var out vpclient.Node
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_update_diagram_element response: %v", err)
	}
	return out
}

func callLayoutDiagram(t *testing.T, ctx context.Context, session *mcp.ClientSession, args map[string]any) vpclient.DiagramLayoutResult {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name:      "vp_layout_diagram",
		Arguments: args,
	})
	if err != nil {
		t.Fatalf("CallTool vp_layout_diagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_layout_diagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.DiagramLayoutResult
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_layout_diagram response: %v", err)
	}
	return out
}

func callGetDiagramWithBounds(t *testing.T, ctx context.Context, session *mcp.ClientSession, diagramID string, includeBounds bool) vpclient.DiagramGraph {
	t.Helper()
	res, err := session.CallTool(ctx, &mcp.CallToolParams{
		Name: "vp_get_diagram",
		Arguments: map[string]any{
			"diagram_id":     diagramID,
			"include_bounds": includeBounds,
		},
	})
	if err != nil {
		t.Fatalf("CallTool vp_get_diagram failed: %v", err)
	}
	if res.IsError {
		t.Fatalf("vp_get_diagram returned error: %s", extractToolText(t, res))
	}
	var out vpclient.DiagramGraph
	if err := json.Unmarshal([]byte(extractToolText(t, res)), &out); err != nil {
		t.Fatalf("unmarshal vp_get_diagram response: %v", err)
	}
	return out
}

func findNodeByID(nodes []vpclient.Node, id string) *vpclient.Node {
	for i := range nodes {
		if nodes[i].ID == id {
			return &nodes[i]
		}
	}
	return nil
}
