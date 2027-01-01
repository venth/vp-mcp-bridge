package e2e

import (
	"fmt"
	"math"
	"strings"
	"testing"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// Default geometric tolerances for the pure-Go SVG invariants oracle, calibrated
// to Visual Paradigm 18.1 Batik SVGGraphics2D exports without flaky font-metric
// assumptions:
//   - MinCoordTolerancePx (-1.0): any rendered shape or text coordinate below -1px
//     indicates negative-canvas clipping/overflow.
//   - SiblingOverlapTolerancePx (4.0): sibling shapes whose bounding boxes overlap
//     by strictly more than 4px in BOTH X and Y are flagged as unintended overlap.
//   - ContainerStrokeTolerancePx (4.0): child shapes declared inside a container
//     may touch or extend up to 4px into the container border stroke.
//   - ClipBoxTolerancePx (2.0): text baseline/origin tolerance relative to an
//     enclosing SVG <clipPath> box or matched Requirement shape <rect>.
const (
	DefaultMinCoordTolerancePx        = -1.0
	DefaultSiblingOverlapTolerancePx  = 4.0
	DefaultContainerStrokeTolerancePx = 4.0
	DefaultClipBoxTolerancePx         = 2.0
)

// SVGViolation describes a single deterministic geometric invariant violation.
type SVGViolation struct {
	Rule    string
	Message string
}

// SVGOracleOptions configures the geometric invariant checks performed by
// CheckSVGInvariants and AssertSVGInvariants.
type SVGOracleOptions struct {
	// ExpectedLabels lists human-visible labels that must appear in non-empty,
	// non-watermark <text>/<tspan> elements.
	ExpectedLabels []string

	// Graph is the optional vp_get_diagram(include_bounds=true) payload used for
	// exact sibling-overlap, container-containment, and Requirement box clipping checks.
	Graph *vpclient.DiagramGraph

	// MinCoordTolerancePx overrides DefaultMinCoordTolerancePx when non-zero.
	MinCoordTolerancePx float64
	// SiblingOverlapTolerancePx overrides DefaultSiblingOverlapTolerancePx when > 0.
	SiblingOverlapTolerancePx float64
	// ContainerStrokeTolerancePx overrides DefaultContainerStrokeTolerancePx when > 0.
	ContainerStrokeTolerancePx float64
	// SkipTextClipping disables SVG clip-path and Requirement-box clipping heuristics.
	SkipTextClipping bool
}

// CheckSVGInvariants evaluates all deterministic geometric invariants on svgMarkup
// and optional opts.Graph, returning all violations found.
func CheckSVGInvariants(svgMarkup string, opts SVGOracleOptions) ([]SVGViolation, error) {
	parsed, err := ParseSVG(svgMarkup)
	if err != nil {
		return nil, err
	}

	minCoord := opts.MinCoordTolerancePx
	if minCoord == 0 {
		minCoord = DefaultMinCoordTolerancePx
	}
	overlapTol := opts.SiblingOverlapTolerancePx
	if overlapTol <= 0 {
		overlapTol = DefaultSiblingOverlapTolerancePx
	}
	containTol := opts.ContainerStrokeTolerancePx
	if containTol <= 0 {
		containTol = DefaultContainerStrokeTolerancePx
	}

	var violations []SVGViolation

	// 1. Positive canvas coordinates (SVG rects, SVG text, and Graph bounds).
	for _, r := range parsed.Rects {
		if r.X < minCoord || r.Y < minCoord {
			violations = append(violations, SVGViolation{
				Rule: "NEGATIVE_COORD",
				Message: fmt.Sprintf(
					"rendered SVG <rect> extends into negative coordinates: x=%.1f y=%.1f w=%.1f h=%.1f (min allowed %.1f)",
					r.X, r.Y, r.Width, r.Height, minCoord,
				),
			})
		}
	}
	var nonWatermarkTexts []SVGText
	var allTextParts []string
	for _, tn := range parsed.Texts {
		if strings.Contains(tn.Text, "[evaluation copy]") {
			continue
		}
		nonWatermarkTexts = append(nonWatermarkTexts, tn)
		allTextParts = append(allTextParts, tn.Text)
		if (tn.HasX && tn.X < minCoord) || (tn.HasY && tn.Y < minCoord) {
			violations = append(violations, SVGViolation{
				Rule: "NEGATIVE_COORD",
				Message: fmt.Sprintf(
					"rendered SVG <text> %q extends into negative coordinates: x=%.1f y=%.1f (min allowed %.1f)",
					tn.Text, tn.X, tn.Y, minCoord,
				),
			})
		}
	}
	if opts.Graph != nil {
		for _, n := range opts.Graph.Nodes {
			if n.Bounds == nil {
				continue
			}
			if float64(n.Bounds.X) < minCoord || float64(n.Bounds.Y) < minCoord {
				violations = append(violations, SVGViolation{
					Rule: "NEGATIVE_COORD",
					Message: fmt.Sprintf(
						"diagram node %q (%s) has negative bounds: x=%d y=%d w=%d h=%d",
						n.Name, n.ShapeType, n.Bounds.X, n.Bounds.Y, n.Bounds.Width, n.Bounds.Height,
					),
				})
			}
		}
	}

	// 2. Expected labels rendered (no zero-size / dropped captions).
	normalizedJoined := normalizeWhitespace(strings.Join(allTextParts, " "))
	for _, want := range opts.ExpectedLabels {
		normWant := normalizeWhitespace(want)
		if normWant == "" {
			continue
		}
		if !strings.Contains(normalizedJoined, normWant) {
			violations = append(violations, SVGViolation{
				Rule: "MISSING_LABEL",
				Message: fmt.Sprintf(
					"expected label %q not found in rendered SVG text (rendered tokens: %q)",
					want, allTextParts,
				),
			})
		}
	}

	// 3. Text clipping / truncation / collapsed-box heuristics (deterministic, zero font-metric guessing).
	if !opts.SkipTextClipping {
		// 3.0 Horizontal ellipsis truncation detection ("..." or "…").
		var expectedEllipsisLabels []string
		for _, want := range opts.ExpectedLabels {
			normWant := normalizeWhitespace(want)
			if strings.HasSuffix(normWant, "...") || strings.HasSuffix(normWant, "…") {
				expectedEllipsisLabels = append(expectedEllipsisLabels, normWant)
			}
		}
		for _, tn := range nonWatermarkTexts {
			trimmed := normalizeWhitespace(tn.Text)
			if !strings.HasSuffix(trimmed, "...") && !strings.HasSuffix(trimmed, "…") {
				continue
			}
			allowed := false
			for _, exp := range expectedEllipsisLabels {
				if strings.HasSuffix(trimmed, exp) {
					allowed = true
					break
				}
			}
			if !allowed {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_TRUNCATED",
					Message: fmt.Sprintf(
						"SVG text %q at (x=%.1f, y=%.1f) ends with ellipsis truncation; widen the enclosing shape so full labels/signatures render cleanly",
						tn.Text, tn.X, tn.Y,
					),
				})
			}
		}

		// 3a. SVG clip-path box bounds vs text anchor coordinates.
		// When clipCTM is invertible, evaluate containment in the clip-path's
		// unrotated local frame so oblique rotations do not inflate the AABB.
		for _, tn := range nonWatermarkTexts {
			if tn.ClipRect == nil {
				continue
			}
			if tn.ClipRect.Width <= 1 || tn.ClipRect.Height <= 1 {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q is clipped by a collapsed clipPath rect (w=%.1f h=%.1f)",
						tn.Text, tn.ClipRect.Width, tn.ClipRect.Height,
					),
				})
				continue
			}
			cr := tn.ClipRect
			checkX, checkY := tn.X, tn.Y
			if tn.hasLocalClip && tn.localClipRect != nil {
				cr = tn.localClipRect
				checkX, checkY = tn.localClipX, tn.localClipY
			}
			if tn.HasY && (checkY < cr.Y-DefaultClipBoxTolerancePx || checkY > cr.Y+cr.Height+DefaultClipBoxTolerancePx) {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q baseline y=%.1f falls outside clipPath vertical bounds [%.1f, %.1f]",
						tn.Text, checkY, cr.Y, cr.Y+cr.Height,
					),
				})
			}
			if tn.HasX && (checkX < cr.X-DefaultClipBoxTolerancePx || checkX > cr.X+cr.Width+DefaultClipBoxTolerancePx) {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q x=%.1f falls outside clipPath horizontal bounds [%.1f, %.1f]",
						tn.Text, checkX, cr.X, cr.X+cr.Width,
					),
				})
			}
		}

		// 3b. Zero-size labelled nodes & Requirement box bottom-attribute clipping check.
		if opts.Graph != nil {
			for i, n := range opts.Graph.Nodes {
				if n.Bounds != nil && strings.TrimSpace(n.Name) != "" && (n.Bounds.Width <= 0 || n.Bounds.Height <= 0) {
					violations = append(violations, SVGViolation{
						Rule: "TEXT_CLIPPED",
						Message: fmt.Sprintf(
							"labelled node %q (%s) has collapsed bounds w=%d h=%d",
							n.Name, n.ShapeType, n.Bounds.Width, n.Bounds.Height,
						),
					})
				}
				if n.Requirement != nil {
					violations = append(violations, checkRequirementTextClipping(i, opts.Graph.Nodes, parsed, nonWatermarkTexts)...)
				}
			}
		}
	}

	// 4 & 5. Sibling shape overlap and container containment (via Graph bounds).
	if opts.Graph != nil {
		violations = append(violations, checkSiblingOverlaps(opts.Graph, overlapTol)...)
		violations = append(violations, checkContainerContainment(opts.Graph, containTol)...)
	}

	return violations, nil
}

// AssertSVGInvariants runs CheckSVGInvariants and fails the test with every
// violation listed if any invariant is broken.
func AssertSVGInvariants(t testing.TB, svgMarkup string, opts SVGOracleOptions) {
	t.Helper()
	violations, err := CheckSVGInvariants(svgMarkup, opts)
	if err != nil {
		t.Fatalf("SVG oracle parse error: %v", err)
		return
	}
	if len(violations) > 0 {
		var sb strings.Builder
		sb.WriteString(fmt.Sprintf("SVG geometric invariants failed (%d violation(s)):\n", len(violations)))
		for i, v := range violations {
			sb.WriteString(fmt.Sprintf("  %d. [%s] %s\n", i+1, v.Rule, v.Message))
		}
		t.Fatalf("%s", sb.String())
	}
}

func checkRequirementTextClipping(nodeIdx int, allNodes []vpclient.Node, parsed ParsedSVG, texts []SVGText) []SVGViolation {
	node := allNodes[nodeIdx]
	if node.Requirement == nil {
		return nil
	}
	// Locate this Requirement's own title text first so that multiple identically-sized
	// Requirement boxes stacked vertically match their exact enclosing <rect>.
	var anchorText *SVGText
	trimmedName := strings.TrimSpace(node.Name)
	if trimmedName != "" {
		for i := range texts {
			if strings.Contains(texts[i].Text, trimmedName) && texts[i].HasY {
				anchorText = &texts[i]
				break
			}
		}
	}

	probeValues := []string{
		strings.TrimSpace(node.Requirement.Kind),
		strings.TrimSpace(node.Requirement.Risk),
		strings.TrimSpace(node.Requirement.VerifyMethod),
	}
	if anchorText == nil {
		for _, pv := range probeValues {
			if pv == "" {
				continue
			}
			for i := range texts {
				if strings.Contains(texts[i].Text, pv) && texts[i].HasY {
					anchorText = &texts[i]
					break
				}
			}
			if anchorText != nil {
				break
			}
		}
	}
	if anchorText == nil {
		return nil
	}

	// Match the Requirement's SVG <rect> by bounding-box dimensions and containment of anchorText.
	var matched *SVGRect
	bestScore := math.MaxFloat64
	if node.Bounds != nil && node.Bounds.Width > 0 && node.Bounds.Height > 0 {
		for i := range parsed.Rects {
			r := parsed.Rects[i]
			dw := math.Abs(r.Width - float64(node.Bounds.Width))
			dh := math.Abs(r.Height - float64(node.Bounds.Height))
			if dw > 24 || dh > 24 {
				continue
			}
			penalty := 0.0
			if anchorText.HasX && (anchorText.X < r.X-4 || anchorText.X > r.X+r.Width+4) {
				penalty += 1000.0
			}
			if anchorText.HasY && (anchorText.Y < r.Y-4 || anchorText.Y > r.Y+r.Height+4) {
				penalty += 1000.0
			}
			score := dw + dh + penalty
			if score < bestScore {
				bestScore = score
				matched = &parsed.Rects[i]
			}
		}
	}

	usedFallbackBounds := false
	if matched == nil || bestScore >= 1000.0 {
		if node.Bounds == nil || node.Bounds.Width <= 0 || node.Bounds.Height <= 0 {
			return []SVGViolation{{
				Rule: "TEXT_CLIPPED",
				Message: fmt.Sprintf(
					"Requirement %q has no matching enclosing SVG <rect> and no usable diagram bounds",
					node.Name,
				),
			}}
		}
		fallback := SVGRect{
			X:      float64(node.Bounds.X),
			Y:      float64(node.Bounds.Y),
			Width:  float64(node.Bounds.Width),
			Height: float64(node.Bounds.Height),
		}
		matched = &fallback
		usedFallbackBounds = true
	}

	// Compute a dynamic vertical lower bound from the top Y of the next Requirement box
	// in the same horizontal column (or canvas bottom when none lies below), aligned to
	// matched's coordinate frame.
	offsetX, offsetY := 0.0, 0.0
	if !usedFallbackBounds && node.Bounds != nil {
		offsetX = matched.X - float64(node.Bounds.X)
		offsetY = matched.Y - float64(node.Bounds.Y)
	}
	lowerBound := math.Inf(1)
	if parsed.ViewBox != nil && parsed.ViewBox.Height > 0 {
		lowerBound = parsed.ViewBox.Y + parsed.ViewBox.Height
	} else if parsed.Height > 0 {
		lowerBound = parsed.Height
	}
	hasNextReqBelow := false
	for i := range allNodes {
		if i == nodeIdx {
			continue
		}
		other := allNodes[i]
		if other.Requirement == nil || other.Bounds == nil || other.Bounds.Width <= 0 || other.Bounds.Height <= 0 {
			continue
		}
		otherX := float64(other.Bounds.X) + offsetX
		otherY := float64(other.Bounds.Y) + offsetY
		otherRight := otherX + float64(other.Bounds.Width)
		if math.Min(matched.X+matched.Width, otherRight) <= math.Max(matched.X, otherX) {
			continue
		}
		if otherY > matched.Y && otherY < lowerBound {
			lowerBound = otherY
			hasNextReqBelow = true
		}
	}

	// Check rendered attribute text lines belonging to this Requirement box:
	// filter horizontally to the matched <rect> and vertically to the dynamic lower bound.
	var violations []SVGViolation
	rectTop := matched.Y
	rectBottom := matched.Y + matched.Height
	for _, pv := range probeValues {
		if pv == "" {
			continue
		}
		for _, tn := range texts {
			if !tn.HasY || !strings.Contains(tn.Text, pv) {
				continue
			}
			if tn.HasX && (tn.X < matched.X-4 || tn.X > matched.X+matched.Width+4) {
				continue
			}
			if tn.Y < rectTop-DefaultClipBoxTolerancePx {
				continue
			}
			if hasNextReqBelow {
				if tn.Y >= lowerBound-DefaultClipBoxTolerancePx {
					continue
				}
			} else if tn.Y > lowerBound+DefaultClipBoxTolerancePx {
				continue
			}
			if tn.Y > rectBottom+DefaultClipBoxTolerancePx {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"Requirement %q attribute text %q at y=%.1f extends outside shape <rect> vertical bounds [%.1f, %.1f]",
						node.Name, tn.Text, tn.Y, rectTop, rectBottom,
					),
				})
			}
		}
	}
	return violations
}

func checkSiblingOverlaps(graph *vpclient.DiagramGraph, tol float64) []SVGViolation {
	isSequence := graph.Type == "InteractionDiagram"
	siblingsByParent := make(map[string][]vpclient.Node)
	for _, n := range graph.Nodes {
		if n.Bounds == nil || n.Bounds.Width <= 0 || n.Bounds.Height <= 0 {
			continue
		}
		// Exclude boundary-attached BPMN events and UML boundary ports.
		if n.Bpmn != nil && strings.TrimSpace(n.Bpmn.AttachedToID) != "" {
			continue
		}
		if n.ShapeType == "Port" || n.ModelType == "Port" {
			continue
		}
		// On InteractionDiagram, Activations sit directly on lifelines and
		// CombinedFragments intentionally span across sibling lifeline stems.
		if isSequence && (n.ShapeType == "Activation" || n.ShapeType == "InteractionOperand") {
			continue
		}
		siblingsByParent[n.ParentID] = append(siblingsByParent[n.ParentID], n)
	}

	var violations []SVGViolation
	for _, group := range siblingsByParent {
		for i := 0; i < len(group); i++ {
			for j := i + 1; j < len(group); j++ {
				a, b := group[i], group[j]
				if isSequence && isSequenceOverlayPair(a, b) {
					continue
				}
				overlapX := math.Min(float64(a.Bounds.X+a.Bounds.Width), float64(b.Bounds.X+b.Bounds.Width)) -
					math.Max(float64(a.Bounds.X), float64(b.Bounds.X))
				overlapY := math.Min(float64(a.Bounds.Y+a.Bounds.Height), float64(b.Bounds.Y+b.Bounds.Height)) -
					math.Max(float64(a.Bounds.Y), float64(b.Bounds.Y))
				if overlapX > tol && overlapY > tol {
					violations = append(violations, SVGViolation{
						Rule: "SIBLING_OVERLAP",
						Message: fmt.Sprintf(
							"sibling shapes %q (%s, %+v) and %q (%s, %+v) overlap by %.1fpx x %.1fpx (tolerance %.1fpx)",
							a.Name, a.ShapeType, *a.Bounds, b.Name, b.ShapeType, *b.Bounds, overlapX, overlapY, tol,
						),
					})
				}
			}
		}
	}
	return violations
}

func isSequenceOverlayPair(a, b vpclient.Node) bool {
	isCF := func(n vpclient.Node) bool {
		return n.ShapeType == "CombinedFragment" || n.ModelType == "CombinedFragment"
	}
	isParticipant := func(n vpclient.Node) bool {
		return n.ShapeType == "InteractionLifeLine" || n.ShapeType == "InteractionActor" ||
			n.ModelType == "InteractionLifeLine" || n.ModelType == "InteractionActor"
	}
	return (isCF(a) && isParticipant(b)) || (isCF(b) && isParticipant(a))
}

func checkContainerContainment(graph *vpclient.DiagramGraph, tol float64) []SVGViolation {
	nodesByID := make(map[string]vpclient.Node, len(graph.Nodes))
	for _, n := range graph.Nodes {
		nodesByID[n.ID] = n
	}

	var violations []SVGViolation
	for _, child := range graph.Nodes {
		if child.ParentID == "" || child.Bounds == nil {
			continue
		}
		if child.Bpmn != nil && strings.TrimSpace(child.Bpmn.AttachedToID) != "" {
			continue
		}
		if child.ShapeType == "Port" || child.ModelType == "Port" || child.ShapeType == "Activation" {
			continue
		}
		parent, ok := nodesByID[child.ParentID]
		if !ok || parent.Bounds == nil {
			continue
		}
		cb, pb := child.Bounds, parent.Bounds
		if float64(cb.X) < float64(pb.X)-tol ||
			float64(cb.Y) < float64(pb.Y)-tol ||
			float64(cb.X+cb.Width) > float64(pb.X+pb.Width)+tol ||
			float64(cb.Y+cb.Height) > float64(pb.Y+pb.Height)+tol {
			violations = append(violations, SVGViolation{
				Rule: "CONTAINER_OVERFLOW",
				Message: fmt.Sprintf(
					"child %q (%s, %+v) overflows parent container %q (%s, %+v) beyond %.1fpx tolerance",
					child.Name, child.ShapeType, *cb, parent.Name, parent.ShapeType, *pb, tol,
				),
			})
		}
	}
	return violations
}

func normalizeWhitespace(s string) string {
	return strings.Join(strings.Fields(s), " ")
}
