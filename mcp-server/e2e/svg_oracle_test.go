package e2e_test

import (
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

func TestSVGOracle_CleanPass(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="400" viewBox="0 0 800 400">
		<defs>
			<clipPath id="clip1"><path d="M0 0 L260 0 L260 120 L0 120 L0 0 Z"/></clipPath>
		</defs>
		<g transform="translate(40, 40)">
			<rect x="0" y="0" width="600" height="260"/>
			<text x="12" y="20">OrderDomain</text>
		</g>
		<g transform="translate(70, 90)" clip-path="url(#clip1)">
			<rect x="0" y="0" width="260" height="120"/>
			<text x="10" y="24"><tspan>OrderService</tspan></text>
			<text x="10" y="48">checkout</text>
		</g>
		<g transform="translate(380, 90)">
			<rect x="0" y="0" width="220" height="120"/>
			<text x="10" y="24">Payment</text>
			<text x="10" y="42">Gateway</text>
		</g>
		<text x="10" y="390">Visual Paradigm [evaluation copy]</text>
	</svg>`

	graph := &vpclient.DiagramGraph{
		ID:   "d1",
		Name: "Order Domain",
		Type: "ClassDiagram",
		Nodes: []vpclient.Node{
			{ID: "pkg", Name: "OrderDomain", ShapeType: "Package", Bounds: &vpclient.Bounds{X: 40, Y: 40, Width: 600, Height: 260}},
			{ID: "c1", Name: "OrderService", ShapeType: "Class", ParentID: "pkg", Bounds: &vpclient.Bounds{X: 70, Y: 90, Width: 260, Height: 120}},
			{ID: "c2", Name: "PaymentGateway", ShapeType: "Class", ParentID: "pkg", Bounds: &vpclient.Bounds{X: 380, Y: 90, Width: 220, Height: 120}},
		},
	}

	violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"OrderDomain", "OrderService", "checkout", "Payment Gateway"},
		Graph:          graph,
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants returned unexpected error: %v", err)
	}
	if len(violations) != 0 {
		t.Fatalf("expected 0 violations on clean diagram, got: %+v", violations)
	}
}

func TestSVGOracle_DetectsNegativeCoordinates(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
		<g transform="translate(-25, 10)">
			<rect x="0" y="0" width="120" height="60"/>
			<text x="10" y="25">ClippedLeft</text>
		</g>
	</svg>`

	violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"ClippedLeft"},
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants error: %v", err)
	}
	assertHasViolationRule(t, violations, "NEGATIVE_COORD")
}

func TestSVGOracle_DetectsMissingLabel(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
		<rect x="20" y="20" width="120" height="60"/>
		<text x="30" y="45">OrderService</text>
		<text x="10" y="280">MissingLabel [evaluation copy]</text>
	</svg>`

	violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"OrderService", "MissingLabel"},
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants error: %v", err)
	}
	assertHasViolationRule(t, violations, "MISSING_LABEL")
}

func TestSVGOracle_DetectsTextClipping(t *testing.T) {
	t.Run("clipPath vertical overflow", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<defs>
				<clipPath id="clipBox"><rect x="0" y="0" width="200" height="40"/></clipPath>
			</defs>
			<g transform="translate(20, 20)" clip-path="url(#clipBox)">
				<rect x="0" y="0" width="200" height="40"/>
				<text x="10" y="55">OverflowedText</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"OverflowedText"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("collapsed zero-size clipPath", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<defs>
				<clipPath id="zeroClip"><rect x="0" y="0" width="0" height="0"/></clipPath>
			</defs>
			<g transform="translate(20, 20)" clip-path="url(#zeroClip)">
				<text x="10" y="20">HiddenCaption</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("Requirement box bottom attribute clipped", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400">
			<g transform="translate(60, 60)">
				<rect x="0" y="0" width="260" height="120"/>
				<text x="12" y="24">Braking Safety</text>
				<text x="12" y="145">kind = "Safety"</text>
			</g>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r1",
			Name: "Safety",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:        "req1",
					Name:      "Braking Safety",
					ShapeType: "Requirement",
					Bounds:    &vpclient.Bounds{X: 60, Y: 60, Width: 260, Height: 120},
					Requirement: &vpclient.RequirementNodeSummary{
						RequirementID: "REQ-1",
						Kind:          "Safety",
					},
				},
			},
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Braking Safety", "Safety"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("stacked identical-size Requirement boxes do not cross-match", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="650">
			<g transform="translate(60, 40)">
				<rect x="0" y="0" width="280" height="240"/>
				<text x="12" y="24">Parent Safety</text>
				<text x="12" y="110">kind = "Safety"</text>
				<text x="12" y="130">risk = "High"</text>
			</g>
			<g transform="translate(60, 320)">
				<rect x="0" y="0" width="280" height="240"/>
				<text x="12" y="24">Child Distance</text>
				<text x="12" y="110">kind = "Performance"</text>
				<text x="12" y="130">risk = "High"</text>
			</g>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r2",
			Name: "Stacked Safety",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "Parent Safety",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 40, Width: 280, Height: 240},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Kind: "Safety", Risk: "High"},
				},
				{
					ID:          "req2",
					Name:        "Child Distance",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 320, Width: 280, Height: 240},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-2", Kind: "Performance", Risk: "High"},
				},
			},
		}
		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Parent Safety", "Child Distance", "Safety", "Performance"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for clean stacked Requirement boxes, got: %+v", violations)
		}
	})
}

func TestSVGOracle_DetectsSiblingOverlapAndRespectsExceptions(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400">
		<rect x="40" y="40" width="160" height="80"/>
		<rect x="150" y="60" width="160" height="80"/>
		<text x="50" y="70">ClassA</text>
		<text x="160" y="90">ClassB</text>
	</svg>`

	overlappingGraph := &vpclient.DiagramGraph{
		ID:   "d-ov",
		Name: "Overlap",
		Type: "ClassDiagram",
		Nodes: []vpclient.Node{
			{ID: "a", Name: "ClassA", ShapeType: "Class", Bounds: &vpclient.Bounds{X: 40, Y: 40, Width: 160, Height: 80}},
			{ID: "b", Name: "ClassB", ShapeType: "Class", Bounds: &vpclient.Bounds{X: 150, Y: 60, Width: 160, Height: 80}},
		},
	}

	violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"ClassA", "ClassB"},
		Graph:          overlappingGraph,
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants error: %v", err)
	}
	assertHasViolationRule(t, violations, "SIBLING_OVERLAP")

	// Sequence diagram CombinedFragment spanning across lifelines and BPMN boundary event must NOT trigger SIBLING_OVERLAP.
	seqGraph := &vpclient.DiagramGraph{
		ID:   "seq1",
		Name: "Seq",
		Type: "InteractionDiagram",
		Nodes: []vpclient.Node{
			{ID: "l1", Name: "A", ShapeType: "InteractionLifeLine", Bounds: &vpclient.Bounds{X: 60, Y: 40, Width: 100, Height: 300}},
			{ID: "l2", Name: "B", ShapeType: "InteractionLifeLine", Bounds: &vpclient.Bounds{X: 280, Y: 40, Width: 100, Height: 300}},
			{ID: "cf", Name: "opt", ShapeType: "CombinedFragment", Bounds: &vpclient.Bounds{X: 40, Y: 140, Width: 360, Height: 120}},
		},
	}
	seqSVG := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400"><text x="70" y="60">A</text><text x="290" y="60">B</text></svg>`
	seqViolations, err := e2e.CheckSVGInvariants(seqSVG, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"A", "B"},
		Graph:          seqGraph,
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants(seq) error: %v", err)
	}
	if len(seqViolations) != 0 {
		t.Fatalf("expected 0 violations for sequence CombinedFragment spanning lifelines, got: %+v", seqViolations)
	}
}

func TestSVGOracle_DetectsContainerOverflowAndAllowsBoundaryEvents(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="600" height="400">
		<rect x="40" y="40" width="200" height="150"/>
		<rect x="180" y="80" width="120" height="80"/>
		<text x="50" y="60">DomainPkg</text>
		<text x="190" y="100">EscapedClass</text>
	</svg>`

	overflowGraph := &vpclient.DiagramGraph{
		ID:   "d-cont",
		Name: "Overflow",
		Type: "ClassDiagram",
		Nodes: []vpclient.Node{
			{ID: "pkg", Name: "DomainPkg", ShapeType: "Package", Bounds: &vpclient.Bounds{X: 40, Y: 40, Width: 200, Height: 150}},
			{ID: "cls", Name: "EscapedClass", ShapeType: "Class", ParentID: "pkg", Bounds: &vpclient.Bounds{X: 180, Y: 80, Width: 120, Height: 80}},
		},
	}

	violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"DomainPkg", "EscapedClass"},
		Graph:          overflowGraph,
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants error: %v", err)
	}
	assertHasViolationRule(t, violations, "CONTAINER_OVERFLOW")

	// BPMN boundary event attached to a task straddles its border legitimately.
	bpmnGraph := &vpclient.DiagramGraph{
		ID:   "d-bpmn",
		Name: "Bpmn",
		Type: "BusinessProcessDiagram",
		Nodes: []vpclient.Node{
			{ID: "task", Name: "Approve", ShapeType: "BPTask", Bounds: &vpclient.Bounds{X: 100, Y: 100, Width: 140, Height: 60}},
			{
				ID:        "ev",
				Name:      "Timeout",
				ShapeType: "BPIntermediateEvent",
				ParentID:  "task",
				Bounds:    &vpclient.Bounds{X: 220, Y: 142, Width: 36, Height: 36},
				Bpmn:      &vpclient.BpmnNodeSummary{ElementKind: "intermediateEvent", AttachedToID: "task-model"},
			},
		},
	}
	bpmnSVG := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300"><text x="110" y="130">Approve</text><text x="220" y="190">Timeout</text></svg>`
	bpmnViolations, err := e2e.CheckSVGInvariants(bpmnSVG, e2e.SVGOracleOptions{
		ExpectedLabels: []string{"Approve", "Timeout"},
		Graph:          bpmnGraph,
	})
	if err != nil {
		t.Fatalf("CheckSVGInvariants(bpmn) error: %v", err)
	}
	if len(bpmnViolations) != 0 {
		t.Fatalf("expected 0 violations for BPMN boundary event straddling host task, got: %+v", bpmnViolations)
	}
}

func TestSVGOracle_RectOmittedXYInheritsTransform(t *testing.T) {
	t.Run("negative translated rect without x/y triggers NEGATIVE_COORD", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<g transform="translate(-25, 10)">
				<rect width="120" height="60"/>
				<text x="40" y="25">ShiftedRect</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"ShiftedRect"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "NEGATIVE_COORD")
	})

	t.Run("translated rect without x/y inherits parent transform for geometry matching", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400">
			<g transform="translate(60, 60)">
				<rect width="260" height="120"/>
				<text x="12" y="24">Translated Req</text>
				<text x="12" y="145">kind = "Safety"</text>
			</g>
		</svg>`

		parsed, err := e2e.ParseSVG(svg)
		if err != nil {
			t.Fatalf("ParseSVG error: %v", err)
		}
		if len(parsed.Rects) != 1 || parsed.Rects[0].X != 60 || parsed.Rects[0].Y != 60 {
			t.Fatalf("expected translated rect at (60, 60), got: %+v", parsed.Rects)
		}

		graph := &vpclient.DiagramGraph{
			ID:   "r-tx",
			Name: "Translated",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "Translated Req",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 60, Width: 260, Height: 120},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Kind: "Safety"},
				},
			},
		}
		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Translated Req", "Safety"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})
}

func TestSVGOracle_ClipPathCoordinateFrame(t *testing.T) {
	t.Run("text translated outside parent clipPath triggers TEXT_CLIPPED", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<defs>
				<clipPath id="parentClip"><rect x="0" y="0" width="200" height="40"/></clipPath>
			</defs>
			<g transform="translate(20, 20)" clip-path="url(#parentClip)">
				<g transform="translate(0, 80)">
					<text x="10" y="20">OutsideParentClip</text>
				</g>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"OutsideParentClip"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("text inside parent clipPath under nested transform has zero violations", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<defs>
				<clipPath id="parentClip"><rect x="0" y="0" width="200" height="100"/></clipPath>
			</defs>
			<g transform="translate(20, 20)" clip-path="url(#parentClip)">
				<g transform="translate(60, 70)">
					<text x="-20" y="-10">InsideParentClip</text>
				</g>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"InsideParentClip"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations when text sits inside parent clipPath, got: %+v", violations)
		}
	})
}

func TestSVGOracle_RequirementTextClippingDynamicAndFallback(t *testing.T) {
	t.Run("60px Requirement box overflowing by >80px triggers TEXT_CLIPPED", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400">
			<g transform="translate(60, 60)">
				<rect x="0" y="0" width="260" height="60"/>
				<text x="12" y="24">Short Req</text>
				<text x="12" y="150">kind = "Safety"</text>
			</g>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r-short",
			Name: "Short Req",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "Short Req",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 60, Width: 260, Height: 60},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Kind: "Safety"},
				},
			},
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Short Req", "Safety"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("Requirement without matching rect falls back to node.Bounds", func(t *testing.T) {
		// Include an unrelated rect of the same size far away (score >= 1000) to verify
		// it is rejected instead of accepted as a false match.
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="500">
			<rect x="450" y="320" width="260" height="60"/>
			<text x="72" y="84">NoRect Req</text>
			<text x="72" y="150">kind = "Safety"</text>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r-norect",
			Name: "NoRect Req",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "NoRect Req",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 60, Width: 260, Height: 60},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Kind: "Safety"},
				},
			},
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"NoRect Req", "Safety"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("Requirement with no matching rect and nil bounds emits violation", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="400">
			<text x="72" y="84">NilBounds Req</text>
			<text x="72" y="150">kind = "Safety"</text>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r-nilbounds",
			Name: "NilBounds Req",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "NilBounds Req",
					ShapeType:   "Requirement",
					Bounds:      nil,
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Kind: "Safety"},
				},
			},
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"NilBounds Req", "Safety"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("stacked Requirement boxes in same column have no cross-box false positives", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="500">
			<g transform="translate(60, 40)">
				<rect x="0" y="0" width="260" height="60"/>
				<text x="12" y="24">Top Safety</text>
				<text x="12" y="48">risk = "High"</text>
			</g>
			<g transform="translate(60, 260)">
				<rect x="0" y="0" width="260" height="60"/>
				<text x="12" y="24">Bottom Safety</text>
				<text x="12" y="48">risk = "High"</text>
			</g>
		</svg>`
		graph := &vpclient.DiagramGraph{
			ID:   "r-stacked-col",
			Name: "Stacked Column",
			Type: "RequirementDiagram",
			Nodes: []vpclient.Node{
				{
					ID:          "req1",
					Name:        "Top Safety",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 40, Width: 260, Height: 60},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-1", Risk: "High"},
				},
				{
					ID:          "req2",
					Name:        "Bottom Safety",
					ShapeType:   "Requirement",
					Bounds:      &vpclient.Bounds{X: 60, Y: 260, Width: 260, Height: 60},
					Requirement: &vpclient.RequirementNodeSummary{RequirementID: "REQ-2", Risk: "High"},
				},
			},
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Top Safety", "Bottom Safety", "High"},
			Graph:          graph,
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for clean stacked short Requirement boxes, got: %+v", violations)
		}
	})
}

func TestSVGOracle_DetectsEllipsisTruncation(t *testing.T) {
	t.Run("ASCII ellipsis truncation triggers TEXT_TRUNCATED", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="200">
			<g transform="translate(20, 20)">
				<rect x="0" y="0" width="260" height="120"/>
				<text x="10" y="24">OrderService</text>
				<text x="4" y="48">+checkout(orderId : String, amount : double) :...</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"OrderService", "checkout"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_TRUNCATED")
	})

	t.Run("Unicode horizontal ellipsis truncation triggers TEXT_TRUNCATED", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="200">
			<g transform="translate(20, 20)">
				<rect x="0" y="0" width="260" height="120"/>
				<text x="10" y="24">StripeGateway</text>
				<text x="4" y="48"><tspan>+charge(orderId : String, amount : double) : b…</tspan></text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"StripeGateway", "charge"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_TRUNCATED")
	})

	t.Run("intentional ellipsis in ExpectedLabels is allowed", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="200">
			<rect x="20" y="20" width="260" height="80"/>
			<text x="30" y="50">Loading...</text>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Loading..."},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for expected ellipsis label, got: %+v", violations)
		}
	})

	t.Run("expected ellipsis prefix does not mask trailing truncation", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="200">
			<rect x="20" y="20" width="260" height="80"/>
			<text x="30" y="50">Loading... retry attempt trun...</text>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Loading..."},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_TRUNCATED")
	})

	t.Run("full non-truncated operation signature passes cleanly", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="420" height="200">
			<g transform="translate(20, 20)">
				<rect x="0" y="0" width="340" height="130"/>
				<text x="10" y="24">OrderService</text>
				<text x="4" y="48">+checkout(orderId : String, amount : double) : boolean</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"OrderService", "checkout"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for full signature, got: %+v", violations)
		}
	})
}

func TestSVGOracle_ParsesPolygons(t *testing.T) {
	svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
		<g transform="translate(10, 20)">
			<polygon points="50,80 44,92 56,92"/>
		</g>
	</svg>`

	parsed, err := e2e.ParseSVG(svg)
	if err != nil {
		t.Fatalf("ParseSVG error: %v", err)
	}
	if len(parsed.Polygons) != 1 {
		t.Fatalf("expected 1 polygon, got %d: %+v", len(parsed.Polygons), parsed.Polygons)
	}
	p := parsed.Polygons[0]
	if len(p.Points) != 3 {
		t.Fatalf("expected 3 polygon vertices, got %d", len(p.Points))
	}
	if p.Points[0].X != 60 || p.Points[0].Y != 100 {
		t.Fatalf("expected first transformed vertex (60,100), got (%.1f,%.1f)", p.Points[0].X, p.Points[0].Y)
	}
}

func TestSVGOracle_2DAffineTransforms(t *testing.T) {
	t.Run("vertical -90 deg swimlane header via translate+rotate and matrix", func(t *testing.T) {
		// Standard Batik/VP vertical swimlane headers: rotated -90 deg with a clipPath
		// and negative local x coordinate that maps to positive canvas coordinates.
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="400" viewBox="0 0 800 400">
			<defs>
				<clipPath id="poolHeaderClip"><path d="M0 0 L180 0 L180 30 L0 30 L0 0 Z"/></clipPath>
				<clipPath id="laneHeaderClip"><rect x="0" y="0" width="90" height="24"/></clipPath>
			</defs>
			<g transform="translate(40, 220) rotate(-90)" clip-path="url(#poolHeaderClip)">
				<rect x="0" y="0" width="180" height="30"/>
				<text x="70" y="20">Customer</text>
			</g>
			<g transform="matrix(0, -1, 1, 0, 70, 130)" clip-path="url(#laneHeaderClip)">
				<rect x="0" y="0" width="90" height="24"/>
				<text x="30" y="16">Clerk</text>
			</g>
			<g transform="translate(30, 200) rotate(-90)">
				<text x="-50" y="20">Kitchen</text>
			</g>
		</svg>`

		parsed, err := e2e.ParseSVG(svg)
		if err != nil {
			t.Fatalf("ParseSVG error: %v", err)
		}
		if len(parsed.Rects) != 2 {
			t.Fatalf("expected 2 rects, got %d: %+v", len(parsed.Rects), parsed.Rects)
		}
		// Pool header rect (0,0,180,30) under translate(40,220)*rotate(-90) -> AABB (40,40,30,180).
		r0 := parsed.Rects[0]
		if !approxEq(r0.X, 40) || !approxEq(r0.Y, 40) || !approxEq(r0.Width, 30) || !approxEq(r0.Height, 180) {
			t.Fatalf("unexpected rotated pool header AABB: got %+v, want (40, 40, 30, 180)", r0)
		}
		// Lane header rect (0,0,90,24) under matrix(0,-1,1,0,70,130) -> AABB (70,40,24,90).
		r1 := parsed.Rects[1]
		if !approxEq(r1.X, 70) || !approxEq(r1.Y, 40) || !approxEq(r1.Width, 24) || !approxEq(r1.Height, 90) {
			t.Fatalf("unexpected matrix-rotated lane header AABB: got %+v, want (70, 40, 24, 90)", r1)
		}

		// Verify transformed text coordinates:
		// "Customer" at (70,20) -> (60, 150); "Clerk" at (30,16) -> (86, 100); "Kitchen" at (-50,20) -> (50, 250).
		wantTextCoords := map[string][2]float64{
			"Customer": {60, 150},
			"Clerk":    {86, 100},
			"Kitchen":  {50, 250},
		}
		for _, tn := range parsed.Texts {
			want, ok := wantTextCoords[tn.Text]
			if !ok {
				continue
			}
			if !approxEq(tn.X, want[0]) || !approxEq(tn.Y, want[1]) {
				t.Fatalf("text %q got (%.2f, %.2f), want (%.2f, %.2f)", tn.Text, tn.X, tn.Y, want[0], want[1])
			}
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Customer", "Clerk", "Kitchen"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for vertical -90 deg swimlane headers, got: %+v", violations)
		}
	})

	t.Run("rotate(angle, cx, cy) around pivot", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="400">
			<g transform="rotate(-90, 55, 130)">
				<text x="20" y="130">Delivery</text>
			</g>
		</svg>`

		parsed, err := e2e.ParseSVG(svg)
		if err != nil {
			t.Fatalf("ParseSVG error: %v", err)
		}
		if len(parsed.Texts) != 1 {
			t.Fatalf("expected 1 text, got %d", len(parsed.Texts))
		}
		// (20, 130) rotated -90 deg about (55, 130) -> (55, 165).
		if !approxEq(parsed.Texts[0].X, 55) || !approxEq(parsed.Texts[0].Y, 165) {
			t.Fatalf("rotate(-90, 55, 130) on (20,130): got (%.2f, %.2f), want (55, 165)", parsed.Texts[0].X, parsed.Texts[0].Y)
		}
		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Delivery"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for rotate(angle, cx, cy), got: %+v", violations)
		}
	})

	t.Run("diagonal -45 deg watermark and rotated elements without false positives", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="600" height="400">
			<defs>
				<clipPath id="diagClip"><rect x="0" y="0" width="120" height="40"/></clipPath>
			</defs>
			<g transform="translate(300, 220) rotate(-45)">
				<text x="-140" y="0">Visual Paradigm [evaluation copy]</text>
			</g>
			<g transform="translate(180, 200) rotate(-45)" clip-path="url(#diagClip)">
				<rect x="0" y="0" width="120" height="40"/>
				<text x="15" y="22">Diagonal Note</text>
			</g>
			<g transform="translate(100, 100) scale(2, 1.5)">
				<polygon points="10,20 30,20 20,40"/>
			</g>
		</svg>`

		parsed, err := e2e.ParseSVG(svg)
		if err != nil {
			t.Fatalf("ParseSVG error: %v", err)
		}
		if len(parsed.Polygons) != 1 {
			t.Fatalf("expected 1 polygon, got %d", len(parsed.Polygons))
		}
		// Polygon vertex (10,20) under translate(100,100)*scale(2,1.5) -> (120, 130).
		if !approxEq(parsed.Polygons[0].Points[0].X, 120) || !approxEq(parsed.Polygons[0].Points[0].Y, 130) {
			t.Fatalf("scaled polygon vertex[0]: got (%.2f, %.2f), want (120, 130)",
				parsed.Polygons[0].Points[0].X, parsed.Polygons[0].Points[0].Y)
		}

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Diagonal Note"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		if len(violations) != 0 {
			t.Fatalf("expected 0 violations for diagonal -45 deg elements and watermark, got: %+v", violations)
		}
	})

	t.Run("rotated shape extending into negative coordinates still triggers NEGATIVE_COORD", func(t *testing.T) {
		// Rect (0,0,100,30) translated to (20, 50) then rotated -90 deg extends to y = 50 - 100 = -50.
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<g transform="translate(20, 50) rotate(-90)">
				<rect x="0" y="0" width="100" height="30"/>
				<text x="80" y="15">OverflowTop</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"OverflowTop"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "NEGATIVE_COORD")
	})

	t.Run("rotated text outside rotated clipPath still triggers TEXT_CLIPPED", func(t *testing.T) {
		svg := `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
			<defs>
				<clipPath id="rotClip"><rect x="0" y="0" width="100" height="30"/></clipPath>
			</defs>
			<g transform="translate(40, 220) rotate(-90)" clip-path="url(#rotClip)">
				<text x="140" y="15">ClippedVertical</text>
			</g>
		</svg>`

		violations, err := e2e.CheckSVGInvariants(svg, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"ClippedVertical"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants error: %v", err)
		}
		assertHasViolationRule(t, violations, "TEXT_CLIPPED")
	})

	t.Run("oblique -45 deg rotated clipPath detects out-of-bounds text in local frame", func(t *testing.T) {
		outsideSVG := `<svg xmlns="http://www.w3.org/2000/svg" width="600" height="400">
			<defs>
				<clipPath id="c"><rect x="0" y="0" width="120" height="40"/></clipPath>
			</defs>
			<g transform="translate(180,200) rotate(-45)" clip-path="url(#c)">
				<text x="50" y="70">Outside</text>
			</g>
		</svg>`

		outsideViolations, err := e2e.CheckSVGInvariants(outsideSVG, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Outside"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants(outside) error: %v", err)
		}
		assertHasViolationRule(t, outsideViolations, "TEXT_CLIPPED")

		insideSVG := `<svg xmlns="http://www.w3.org/2000/svg" width="600" height="400">
			<defs>
				<clipPath id="c"><rect x="0" y="0" width="120" height="40"/></clipPath>
			</defs>
			<g transform="translate(180,200) rotate(-45)" clip-path="url(#c)">
				<text x="50" y="25">Inside</text>
			</g>
		</svg>`

		insideViolations, err := e2e.CheckSVGInvariants(insideSVG, e2e.SVGOracleOptions{
			ExpectedLabels: []string{"Inside"},
		})
		if err != nil {
			t.Fatalf("CheckSVGInvariants(inside) error: %v", err)
		}
		if len(insideViolations) != 0 {
			t.Fatalf("expected 0 violations for text inside oblique clipPath, got: %+v", insideViolations)
		}
	})
}

func approxEq(a, b float64) bool {
	diff := a - b
	if diff < 0 {
		diff = -diff
	}
	return diff < 1e-3
}

func assertHasViolationRule(t *testing.T, violations []e2e.SVGViolation, wantRule string) {
	t.Helper()
	for _, v := range violations {
		if v.Rule == wantRule {
			return
		}
	}
	var got []string
	for _, v := range violations {
		got = append(got, v.Rule+": "+v.Message)
	}
	t.Fatalf("expected violation with rule %q, got (%d): %s", wantRule, len(violations), strings.Join(got, "; "))
}
