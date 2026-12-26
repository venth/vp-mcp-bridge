//go:build live

package e2e_test

import (
	"context"
	"encoding/json"
	"encoding/xml"
	"fmt"
	"io"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

type svgTextNode struct {
	Text string
	X    float64
	Y    float64
	HasY bool
}

type svgRectNode struct {
	X      float64
	Y      float64
	Width  float64
	Height float64
}

type parsedSVG struct {
	Texts []svgTextNode
	Rects []svgRectNode
}

// parseSVG extracts <text> and <rect> elements along with accumulated translate(tx, ty) transforms.
func parseSVG(svgMarkup string) (parsedSVG, error) {
	dec := xml.NewDecoder(strings.NewReader(svgMarkup))
	var result parsedSVG

	type offset struct{ dx, dy float64 }
	var stack []offset
	curOffset := func() (float64, float64) {
		var sx, sy float64
		for _, o := range stack {
			sx += o.dx
			sy += o.dy
		}
		return sx, sy
	}

	var inText bool
	var curText svgTextNode
	var textBuf strings.Builder

	for {
		tok, err := dec.Token()
		if err == io.EOF {
			break
		}
		if err != nil {
			return result, fmt.Errorf("parse SVG XML: %w", err)
		}

		switch t := tok.(type) {
		case xml.StartElement:
			var dx, dy float64
			for _, a := range t.Attr {
				if a.Name.Local == "transform" {
					tx, ty := parseTranslate(a.Value)
					dx += tx
					dy += ty
				}
			}
			stack = append(stack, offset{dx: dx, dy: dy})
			ox, oy := curOffset()

			switch t.Name.Local {
			case "text":
				inText = true
				textBuf.Reset()
				curText = svgTextNode{}
				for _, a := range t.Attr {
					switch a.Name.Local {
					case "x":
						if v, err := parseFirstFloat(a.Value); err == nil {
							curText.X = v + ox
						}
					case "y":
						if v, err := parseFirstFloat(a.Value); err == nil {
							curText.Y = v + oy
							curText.HasY = true
						}
					}
				}
			case "rect":
				var r svgRectNode
				var hasW, hasH bool
				for _, a := range t.Attr {
					switch a.Name.Local {
					case "x":
						if v, err := parseFirstFloat(a.Value); err == nil {
							r.X = v + ox
						}
					case "y":
						if v, err := parseFirstFloat(a.Value); err == nil {
							r.Y = v + oy
						}
					case "width":
						if v, err := parseFirstFloat(a.Value); err == nil {
							r.Width = v
							hasW = true
						}
					case "height":
						if v, err := parseFirstFloat(a.Value); err == nil {
							r.Height = v
							hasH = true
						}
					}
				}
				if hasW && hasH && r.Width > 0 && r.Height > 0 {
					result.Rects = append(result.Rects, r)
				}
			}

		case xml.CharData:
			if inText {
				textBuf.Write(t)
			}

		case xml.EndElement:
			if t.Name.Local == "text" && inText {
				txt := strings.TrimSpace(textBuf.String())
				if txt != "" {
					curText.Text = txt
					result.Texts = append(result.Texts, curText)
				}
				inText = false
			}
			if len(stack) > 0 {
				stack = stack[:len(stack)-1]
			}
		}
	}

	return result, nil
}

func parseTranslate(transform string) (float64, float64) {
	idx := strings.Index(transform, "translate(")
	if idx < 0 {
		return 0, 0
	}
	rest := transform[idx+len("translate("):]
	end := strings.IndexByte(rest, ')')
	if end < 0 {
		return 0, 0
	}
	parts := strings.FieldsFunc(rest[:end], func(r rune) bool {
		return r == ',' || r == ' ' || r == '\t'
	})
	if len(parts) == 0 {
		return 0, 0
	}
	x, _ := strconv.ParseFloat(parts[0], 64)
	var y float64
	if len(parts) > 1 {
		y, _ = strconv.ParseFloat(parts[1], 64)
	}
	return x, y
}

func parseFirstFloat(s string) (float64, error) {
	fields := strings.Fields(s)
	if len(fields) == 0 {
		return 0, fmt.Errorf("empty numeric value")
	}
	return strconv.ParseFloat(strings.TrimSuffix(fields[0], "px"), 64)
}

func connectLiveMCPSession(t *testing.T) (*mcp.ClientSession, *vpclient.Client, func()) {
	t.Helper()

	baseURL := vpclient.BaseURLFromEnv()
	client, err := vpclient.NewClient(baseURL, nil)
	if err != nil {
		t.Fatalf("NewClient(%q): %v", baseURL, err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	health, err := client.Health(ctx)
	if err != nil {
		t.Fatalf("live Visual Paradigm bridge unreachable at %s (start VP 18.1 with vp-mcp-bridge plugin first): %v", baseURL, err)
	}
	if !health.ProjectLoaded {
		t.Fatalf("live Visual Paradigm bridge at %s has no loaded project", baseURL)
	}
	t.Logf("connected to live VP %s (plugin %s) at %s", health.VpVersion, health.PluginVersion, baseURL)

	srv := mcpserver.New(client, "live-test")
	t1, t2 := mcp.NewInMemoryTransports()
	if _, err := srv.Connect(context.Background(), t1, nil); err != nil {
		t.Fatalf("server connect: %v", err)
	}
	mcpClient := mcp.NewClient(&mcp.Implementation{Name: "live-rendering-test", Version: "1.0.0"}, nil)
	session, err := mcpClient.Connect(context.Background(), t2, nil)
	if err != nil {
		t.Fatalf("client connect: %v", err)
	}
	return session, client, func() {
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

// TestLive_BpmnCaptionsAndRequirementBoundsRendering is an opt-in regression test
// (run via `go test -tags=live -v ./e2e -run TestLive_BpmnCaptionsAndRequirementBoundsRendering`)
// against a running Visual Paradigm 18.1 instance.
//
// It creates temporary BPMN and Requirement diagrams via vp_batch_mutate, exports SVG via
// vp_export_diagram_image, and verifies that expected labels and Requirement attributes render
// cleanly without clipping. Created model elements are deleted in t.Cleanup (the bridge does not
// expose diagram deletion, so do not save the temporary empty diagrams in VP if testing on a live project).
func TestLive_BpmnCaptionsAndRequirementBoundsRendering(t *testing.T) {
	session, client, cleanup := connectLiveMCPSession(t)
	t.Cleanup(cleanup)

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	suffix := fmt.Sprintf("%d", time.Now().UnixNano()%1_000_000)

	// 1. Create BPMN diagram + Pool + 2 Lanes + StartEvent + User Task + Exclusive Gateway + 2 EndEvents + Yes/No SequenceFlows
	bpmnOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "bpmn_diag",
			"params": map[string]any{
				"diagram_type": "BusinessProcessDiagram",
				"name":         "LiveRender_BPMN_" + suffix,
			},
		},
		{
			"op":    "create_element",
			"alias": "pool",
			"params": map[string]any{
				"model_type": "BPPool",
				"name":       "Order Fulfillment",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "pool_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:bpmn_diag",
				"model_element_id": "$ref:pool",
				"x":                40,
				"y":                40,
				"width":            920,
				"height":           360,
			},
		},
		{
			"op":    "create_element",
			"alias": "lane_a",
			"params": map[string]any{
				"model_type": "BPLane",
				"name":       "Sales",
				"parent_id":  "$ref:pool",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "lane_a_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:lane_a",
				"parent_diagram_element_id": "$ref:pool_shape",
				"x":                         70,
				"y":                         40,
				"width":                     890,
				"height":                    180,
			},
		},
		{
			"op":    "create_element",
			"alias": "lane_b",
			"params": map[string]any{
				"model_type": "BPLane",
				"name":       "Operations",
				"parent_id":  "$ref:pool",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "lane_b_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:lane_b",
				"parent_diagram_element_id": "$ref:pool_shape",
				"x":                         70,
				"y":                         220,
				"width":                     890,
				"height":                    180,
			},
		},
		{
			"op":    "create_element",
			"alias": "start_ev",
			"params": map[string]any{
				"model_type": "BPStartEvent",
				"name":       "Order Received",
				"parent_id":  "$ref:lane_a",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "start_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:start_ev",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         130,
				"y":                         105,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_element",
			"alias": "review_task",
			"params": map[string]any{
				"model_type": "BPTask",
				"name":       "Review Order",
				"parent_id":  "$ref:lane_a",
				"bpmn": map[string]any{
					"task_type": "user",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "task_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:review_task",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         240,
				"y":                         90,
				"width":                     140,
				"height":                    66,
			},
		},
		{
			"op":    "create_element",
			"alias": "gw",
			"params": map[string]any{
				"model_type": "BPGateway",
				"name":       "Approved?",
				"parent_id":  "$ref:lane_a",
				"bpmn": map[string]any{
					"gateway_type": "exclusive",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "gw_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:gw",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         460,
				"y":                         100,
				"width":                     46,
				"height":                    46,
			},
		},
		{
			"op":    "create_element",
			"alias": "end_yes",
			"params": map[string]any{
				"model_type": "BPEndEvent",
				"name":       "Order Approved",
				"parent_id":  "$ref:lane_a",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "end_yes_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:end_yes",
				"parent_diagram_element_id": "$ref:lane_a_shape",
				"x":                         660,
				"y":                         105,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_element",
			"alias": "end_no",
			"params": map[string]any{
				"model_type": "BPEndEvent",
				"name":       "Order Rejected",
				"parent_id":  "$ref:lane_b",
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "end_no_shape",
			"params": map[string]any{
				"diagram_id":                "$ref:bpmn_diag",
				"model_element_id":          "$ref:end_no",
				"parent_diagram_element_id": "$ref:lane_b_shape",
				"x":                         660,
				"y":                         285,
				"width":                     36,
				"height":                    36,
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_1",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:start_ev",
				"to_id":             "$ref:review_task",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:start_shape",
				"to_shape_id":       "$ref:task_shape",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_2",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:review_task",
				"to_id":             "$ref:gw",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:task_shape",
				"to_shape_id":       "$ref:gw_shape",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_yes",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:gw",
				"to_id":             "$ref:end_yes",
				"name":              "Yes",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:gw_shape",
				"to_shape_id":       "$ref:end_yes_shape",
			},
		},
		{
			"op":    "create_relationship",
			"alias": "flow_no",
			"params": map[string]any{
				"relationship_type": "BPSequenceFlow",
				"from_id":           "$ref:gw",
				"to_id":             "$ref:end_no",
				"name":              "No",
				"diagram_id":        "$ref:bpmn_diag",
				"from_shape_id":     "$ref:gw_shape",
				"to_shape_id":       "$ref:end_no_shape",
			},
		},
	}

	bpmnBatchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": bpmnOps,
	})
	var bpmnBatch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(bpmnBatchRaw), &bpmnBatch); err != nil {
		t.Fatalf("unmarshal BPMN batch result: %v", err)
	}
	t.Cleanup(func() {
		cleanCtx, cleanCancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cleanCancel()
		for _, alias := range []string{"flow_1", "flow_2", "flow_yes", "flow_no", "pool"} {
			if id, ok := bpmnBatch.Aliases[alias]; ok && id != "" {
				_, _ = client.DeleteElement(cleanCtx, id, true)
			}
		}
	})

	bpmnDiagID := bpmnBatch.Aliases["bpmn_diag"]
	bpmnSVG := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
		"diagram_id": bpmnDiagID,
		"format":     "svg",
	})
	parsedBpmn, err := parseSVG(bpmnSVG)
	if err != nil {
		t.Fatalf("parse BPMN SVG: %v", err)
	}
	var allBpmnTexts []string
	for _, tn := range parsedBpmn.Texts {
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		allBpmnTexts = append(allBpmnTexts, tn.Text)
	}
	joinedBpmnTexts := strings.Join(allBpmnTexts, " ")
	t.Logf("BPMN SVG non-watermark <text> nodes (%d): %q", len(allBpmnTexts), allBpmnTexts)

	for _, wantLabel := range []string{
		"Order Received",
		"Review Order",
		"Approved?",
		"Order Approved",
		"Order Rejected",
		"Yes",
		"No",
	} {
		// VP may wrap multi-word captions across multiple <text> nodes, so check joined text.
		if !strings.Contains(joinedBpmnTexts, wantLabel) {
			t.Errorf("BPMN SVG missing expected rendered label %q (all <text>: %q)", wantLabel, allBpmnTexts)
		}
	}

	// 2. Create Requirement diagram + Requirement with text, source, kind, risk, verify_method (omitting height)
	reqOps := []map[string]any{
		{
			"op":    "create_diagram",
			"alias": "req_diag",
			"params": map[string]any{
				"diagram_type": "RequirementDiagram",
				"name":         "LiveRender_Req_" + suffix,
			},
		},
		{
			"op":    "create_element",
			"alias": "req",
			"params": map[string]any{
				"model_type": "Requirement",
				"name":       "Hardware MFA Authentication",
				"requirement": map[string]any{
					"requirement_id": "REQ-LIVE-001",
					"text":           "All administrative accounts must authenticate using hardware-backed multi-factor credentials.",
					"source":         "Security Policy",
					"kind":           "Functional",
					"verify_method":  "Test",
					"risk":           "High",
				},
			},
		},
		{
			"op":    "add_node_to_diagram",
			"alias": "req_shape",
			"params": map[string]any{
				"diagram_id":       "$ref:req_diag",
				"model_element_id": "$ref:req",
				"x":                60,
				"y":                60,
				"width":            260,
			},
		},
	}

	reqBatchRaw := callLiveToolText(t, ctx, session, "vp_batch_mutate", map[string]any{
		"operations": reqOps,
	})
	var reqBatch vpclient.BatchMutateResult
	if err := json.Unmarshal([]byte(reqBatchRaw), &reqBatch); err != nil {
		t.Fatalf("unmarshal Requirement batch result: %v", err)
	}
	t.Cleanup(func() {
		cleanCtx, cleanCancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cleanCancel()
		if id, ok := reqBatch.Aliases["req"]; ok && id != "" {
			_, _ = client.DeleteElement(cleanCtx, id, true)
		}
	})

	reqDiagID := reqBatch.Aliases["req_diag"]
	reqGraph, err := client.GetDiagram(ctx, reqDiagID, vpclient.GetDiagramOptions{IncludeBounds: true})
	if err != nil {
		t.Fatalf("GetDiagram(req): %v", err)
	}
	if len(reqGraph.Nodes) != 1 || reqGraph.Nodes[0].Bounds == nil {
		t.Fatalf("expected 1 Requirement node with bounds, got: %+v", reqGraph.Nodes)
	}
	reqBounds := reqGraph.Nodes[0].Bounds
	t.Logf("Requirement node bounds: x=%d y=%d width=%d height=%d", reqBounds.X, reqBounds.Y, reqBounds.Width, reqBounds.Height)

	reqSVG := callLiveToolText(t, ctx, session, "vp_export_diagram_image", map[string]any{
		"diagram_id": reqDiagID,
		"format":     "svg",
	})
	parsedReq, err := parseSVG(reqSVG)
	if err != nil {
		t.Fatalf("parse Requirement SVG: %v", err)
	}
	var allReqTexts []string
	var kindText *svgTextNode
	for i := range parsedReq.Texts {
		tn := parsedReq.Texts[i]
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		allReqTexts = append(allReqTexts, fmt.Sprintf("%q@(%.1f,%.1f)", tn.Text, tn.X, tn.Y))
		if strings.Contains(tn.Text, "Functional") {
			kindText = &parsedReq.Texts[i]
		}
	}
	t.Logf("Requirement SVG non-watermark <text> nodes (%d): %s", len(allReqTexts), strings.Join(allReqTexts, ", "))
	t.Logf("Requirement SVG <rect> nodes (%d): %+v", len(parsedReq.Rects), parsedReq.Rects)

	// Find the <rect> closest in size to the Requirement shape bounds (ignoring the outer SVG canvas background rect).
	var shapeRect *svgRectNode
	bestDiff := 1e9
	for i := range parsedReq.Rects {
		r := parsedReq.Rects[i]
		dw := r.Width - float64(reqBounds.Width)
		if dw < 0 {
			dw = -dw
		}
		dh := r.Height - float64(reqBounds.Height)
		if dh < 0 {
			dh = -dh
		}
		diff := dw + dh
		if diff <= 20 && diff < bestDiff {
			bestDiff = diff
			shapeRect = &parsedReq.Rects[i]
		}
	}
	if shapeRect == nil {
		t.Fatalf("could not locate Requirement shape <rect> matching bounds %+v in SVG rects %+v", reqBounds, parsedReq.Rects)
	}
	t.Logf("Matched Requirement shape <rect>: %+v", *shapeRect)

	if kindText == nil {
		t.Fatalf("Requirement SVG missing rendered kind attribute 'Functional' (texts: %s)", strings.Join(allReqTexts, ", "))
	}
	if kindText.HasY {
		rectTop := shapeRect.Y
		rectBottom := shapeRect.Y + shapeRect.Height
		if kindText.Y < rectTop || kindText.Y > rectBottom {
			t.Errorf("Requirement kind text %q at y=%.1f is outside shape vertical bounds [%.1f, %.1f]",
				kindText.Text, kindText.Y, rectTop, rectBottom)
		}
	}
}
