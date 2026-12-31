package e2e

import (
	"encoding/xml"
	"fmt"
	"io"
	"math"
	"strconv"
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

// SVGRect represents an axis-aligned rectangle in SVG canvas coordinates.
type SVGRect struct {
	X      float64
	Y      float64
	Width  float64
	Height float64
}

// SVGText represents a rendered <text> or <tspan> node in SVG canvas coordinates.
type SVGText struct {
	Text     string
	X        float64
	Y        float64
	HasX     bool
	HasY     bool
	ClipRect *SVGRect
}

// SVGPoint represents a 2D point in SVG canvas coordinates.
type SVGPoint struct {
	X float64
	Y float64
}

// SVGPolygon represents a rendered <polygon> element in SVG canvas coordinates.
type SVGPolygon struct {
	Points  []SVGPoint
	CenterX float64
	CenterY float64
}

// ParsedSVG holds extracted geometry and text from a Visual Paradigm SVG export.
type ParsedSVG struct {
	ViewBox  *SVGRect
	Width    float64
	Height   float64
	Texts    []SVGText
	Rects    []SVGRect
	Polygons []SVGPolygon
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

type svgTransform struct {
	tx, ty float64
}

// ParseSVG parses Visual Paradigm 18.1 SVG markup (Batik SVGGraphics2D output),
// resolving accumulated translate(...) and matrix(..., e, f) transforms, <clipPath>
// rectangles/paths, rendered <rect> shapes, and <text>/<tspan> captions.
func ParseSVG(svgMarkup string) (ParsedSVG, error) {
	dec := xml.NewDecoder(strings.NewReader(svgMarkup))
	var result ParsedSVG

	type frame struct {
		elem       string
		tx, ty     float64
		clipID     string
		clipOX     float64
		clipOY     float64
		inClipPath bool
		inDefs     bool
	}
	var stack []frame
	clipRects := make(map[string]SVGRect)

	curOffset := func() (float64, float64) {
		var sx, sy float64
		for _, f := range stack {
			sx += f.tx
			sy += f.ty
		}
		return sx, sy
	}
	inDefsOrClip := func() (inDefs bool, clipPathID string) {
		for _, f := range stack {
			if f.inDefs {
				inDefs = true
			}
			if f.inClipPath && f.clipID != "" {
				clipPathID = f.clipID
			}
		}
		return inDefs, clipPathID
	}
	activeClipRef := func() (string, float64, float64) {
		for i := len(stack) - 1; i >= 0; i-- {
			if !stack[i].inClipPath && stack[i].clipID != "" {
				return stack[i].clipID, stack[i].clipOX, stack[i].clipOY
			}
		}
		return "", 0, 0
	}

	var inText bool
	var curText SVGText
	var textBuf strings.Builder
	var activeTspan bool
	var curTspan SVGText
	var tspanBuf strings.Builder
	var textHadTspans bool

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
			var tx, ty float64
			var idAttr, clipPathAttr string
			for _, a := range t.Attr {
				switch a.Name.Local {
				case "transform":
					dx, dy := parseSVGTransform(a.Value)
					tx += dx
					ty += dy
				case "id":
					idAttr = strings.TrimSpace(a.Value)
				case "clip-path":
					clipPathAttr = parseClipURL(a.Value)
				}
			}

			fr := frame{
				elem:       t.Name.Local,
				tx:         tx,
				ty:         ty,
				inDefs:     t.Name.Local == "defs",
				inClipPath: t.Name.Local == "clipPath",
			}
			if fr.inClipPath {
				fr.clipID = idAttr
			} else if clipPathAttr != "" {
				fr.clipID = clipPathAttr
			}
			stack = append(stack, fr)
			ox, oy := curOffset()
			if !fr.inClipPath && fr.clipID != "" {
				stack[len(stack)-1].clipOX = ox
				stack[len(stack)-1].clipOY = oy
			}
			inDefs, clipPathID := inDefsOrClip()

			switch t.Name.Local {
			case "svg":
				for _, a := range t.Attr {
					switch a.Name.Local {
					case "width":
						if v, err := parseSVGFloat(a.Value); err == nil {
							result.Width = v
						}
					case "height":
						if v, err := parseSVGFloat(a.Value); err == nil {
							result.Height = v
						}
					case "viewBox":
						if vb, ok := parseViewBox(a.Value); ok {
							result.ViewBox = &vb
						}
					}
				}

			case "rect":
				r := SVGRect{X: ox, Y: oy}
				var hasW, hasH bool
				for _, a := range t.Attr {
					switch a.Name.Local {
					case "x":
						if v, err := parseSVGFloat(a.Value); err == nil {
							r.X = ox + v
						}
					case "y":
						if v, err := parseSVGFloat(a.Value); err == nil {
							r.Y = oy + v
						}
					case "width":
						if v, err := parseSVGFloat(a.Value); err == nil {
							r.Width = v
							hasW = true
						}
					case "height":
						if v, err := parseSVGFloat(a.Value); err == nil {
							r.Height = v
							hasH = true
						}
					}
				}
				if hasW && hasH {
					if clipPathID != "" {
						clipRects[clipPathID] = r
					} else if !inDefs && r.Width > 0 && r.Height > 0 {
						result.Rects = append(result.Rects, r)
					}
				}

			case "polygon":
				if !inDefs && clipPathID == "" {
					for _, a := range t.Attr {
						if a.Name.Local == "points" {
							if poly, ok := parseSVGPolygon(a.Value, ox, oy); ok {
								result.Polygons = append(result.Polygons, poly)
							}
						}
					}
				}

			case "path":
				if clipPathID != "" {
					for _, a := range t.Attr {
						if a.Name.Local == "d" {
							if r, ok := parseSimplePathBounds(a.Value, ox, oy); ok {
								clipRects[clipPathID] = r
							}
						}
					}
				}

			case "text":
				if !inDefs && clipPathID == "" {
					inText = true
					textHadTspans = false
					textBuf.Reset()
					curText = SVGText{}
					for _, a := range t.Attr {
						switch a.Name.Local {
						case "x":
							if v, err := parseSVGFloat(a.Value); err == nil {
								curText.X = v + ox
								curText.HasX = true
							}
						case "y":
							if v, err := parseSVGFloat(a.Value); err == nil {
								curText.Y = v + oy
								curText.HasY = true
							}
						}
					}
					if ref, clipOX, clipOY := activeClipRef(); ref != "" {
						if cr, ok := clipRects[ref]; ok {
							crCopy := cr
							// SVG userSpaceOnUse clipPath coordinates belong to the element declaring clip-path.
							crCopy.X += clipOX
							crCopy.Y += clipOY
							curText.ClipRect = &crCopy
						}
					}
				}

			case "tspan":
				if inText {
					textHadTspans = true
					activeTspan = true
					tspanBuf.Reset()
					curTspan = SVGText{
						X:        curText.X,
						Y:        curText.Y,
						HasX:     curText.HasX,
						HasY:     curText.HasY,
						ClipRect: curText.ClipRect,
					}
					for _, a := range t.Attr {
						switch a.Name.Local {
						case "x":
							if v, err := parseSVGFloat(a.Value); err == nil {
								curTspan.X = v + ox
								curTspan.HasX = true
							}
						case "y":
							if v, err := parseSVGFloat(a.Value); err == nil {
								curTspan.Y = v + oy
								curTspan.HasY = true
							}
						}
					}
				}
			}

		case xml.CharData:
			if activeTspan {
				tspanBuf.Write(t)
			} else if inText {
				textBuf.Write(t)
			}

		case xml.EndElement:
			switch t.Name.Local {
			case "tspan":
				if activeTspan {
					txt := strings.TrimSpace(tspanBuf.String())
					if txt != "" {
						curTspan.Text = txt
						result.Texts = append(result.Texts, curTspan)
					}
					activeTspan = false
				}
			case "text":
				if inText {
					txt := strings.TrimSpace(textBuf.String())
					if txt != "" && !textHadTspans {
						curText.Text = txt
						result.Texts = append(result.Texts, curText)
					} else if txt != "" {
						// Mixed text directly inside <text> alongside <tspan>.
						curText.Text = txt
						result.Texts = append(result.Texts, curText)
					}
					inText = false
				}
			}
			if len(stack) > 0 {
				stack = stack[:len(stack)-1]
			}
		}
	}

	return result, nil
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
				if trimmed == exp || strings.Contains(trimmed, exp) {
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
		for _, tn := range nonWatermarkTexts {
			if tn.ClipRect == nil {
				continue
			}
			cr := tn.ClipRect
			if cr.Width <= 1 || cr.Height <= 1 {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q is clipped by a collapsed clipPath rect (w=%.1f h=%.1f)",
						tn.Text, cr.Width, cr.Height,
					),
				})
				continue
			}
			if tn.HasY && (tn.Y < cr.Y-DefaultClipBoxTolerancePx || tn.Y > cr.Y+cr.Height+DefaultClipBoxTolerancePx) {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q baseline y=%.1f falls outside clipPath vertical bounds [%.1f, %.1f]",
						tn.Text, tn.Y, cr.Y, cr.Y+cr.Height,
					),
				})
			}
			if tn.HasX && (tn.X < cr.X-DefaultClipBoxTolerancePx || tn.X > cr.X+cr.Width+DefaultClipBoxTolerancePx) {
				violations = append(violations, SVGViolation{
					Rule: "TEXT_CLIPPED",
					Message: fmt.Sprintf(
						"SVG text %q x=%.1f falls outside clipPath horizontal bounds [%.1f, %.1f]",
						tn.Text, tn.X, cr.X, cr.X+cr.Width,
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

func parseSVGTransform(transform string) (float64, float64) {
	var tx, ty float64
	rest := transform
	for len(rest) > 0 {
		tIdx := strings.Index(rest, "translate(")
		mIdx := strings.Index(rest, "matrix(")
		switch {
		case tIdx >= 0 && (mIdx < 0 || tIdx < mIdx):
			sub := rest[tIdx+len("translate("):]
			end := strings.IndexByte(sub, ')')
			if end < 0 {
				return tx, ty
			}
			nums := splitNumericArgs(sub[:end])
			if len(nums) >= 1 {
				tx += nums[0]
			}
			if len(nums) >= 2 {
				ty += nums[1]
			}
			rest = sub[end+1:]
		case mIdx >= 0:
			sub := rest[mIdx+len("matrix("):]
			end := strings.IndexByte(sub, ')')
			if end < 0 {
				return tx, ty
			}
			nums := splitNumericArgs(sub[:end])
			// matrix(a, b, c, d, e, f): translation components are e and f.
			if len(nums) == 6 {
				tx += nums[4]
				ty += nums[5]
			}
			rest = sub[end+1:]
		default:
			return tx, ty
		}
	}
	return tx, ty
}

func parseClipURL(val string) string {
	idx := strings.Index(val, "url(#")
	if idx < 0 {
		return ""
	}
	rest := val[idx+len("url(#"):]
	end := strings.IndexByte(rest, ')')
	if end < 0 {
		return ""
	}
	return strings.TrimSpace(rest[:end])
}

func parseViewBox(val string) (SVGRect, bool) {
	nums := splitNumericArgs(val)
	if len(nums) != 4 {
		return SVGRect{}, false
	}
	return SVGRect{X: nums[0], Y: nums[1], Width: nums[2], Height: nums[3]}, true
}

// parseSimplePathBounds extracts the bounding box of simple polygonal SVG clipPath
// commands (e.g. Batik's "M0 0 L260 0 L260 280 L0 280 L0 0 Z").
func parseSimplePathBounds(d string, ox, oy float64) (SVGRect, bool) {
	// Tokenize command letters and numeric pairs.
	spaced := strings.NewReplacer(
		"M", " M ", "L", " L ", "H", " H ", "V", " V ", "Z", " Z ",
		"m", " m ", "l", " l ", "z", " z ", ",", " ",
	).Replace(d)
	tokens := strings.Fields(spaced)
	minX, minY := math.Inf(1), math.Inf(1)
	maxX, maxY := math.Inf(-1), math.Inf(-1)
	var curX, curY float64
	cmd := ""
	hasPoint := false

	record := func(x, y float64) {
		hasPoint = true
		if x < minX {
			minX = x
		}
		if y < minY {
			minY = y
		}
		if x > maxX {
			maxX = x
		}
		if y > maxY {
			maxY = y
		}
	}

	for i := 0; i < len(tokens); {
		tok := tokens[i]
		if len(tok) == 1 && strings.ContainsAny(tok, "MLHVZmlz") {
			cmd = tok
			i++
			continue
		}
		switch cmd {
		case "M", "L":
			if i+1 >= len(tokens) {
				return SVGRect{}, false
			}
			x, err1 := strconv.ParseFloat(tokens[i], 64)
			y, err2 := strconv.ParseFloat(tokens[i+1], 64)
			if err1 != nil || err2 != nil {
				return SVGRect{}, false
			}
			curX, curY = x, y
			record(curX+ox, curY+oy)
			i += 2
		case "m", "l":
			if i+1 >= len(tokens) {
				return SVGRect{}, false
			}
			dx, err1 := strconv.ParseFloat(tokens[i], 64)
			dy, err2 := strconv.ParseFloat(tokens[i+1], 64)
			if err1 != nil || err2 != nil {
				return SVGRect{}, false
			}
			curX += dx
			curY += dy
			record(curX+ox, curY+oy)
			i += 2
		case "H":
			x, err := strconv.ParseFloat(tokens[i], 64)
			if err != nil {
				return SVGRect{}, false
			}
			curX = x
			record(curX+ox, curY+oy)
			i++
		case "V":
			y, err := strconv.ParseFloat(tokens[i], 64)
			if err != nil {
				return SVGRect{}, false
			}
			curY = y
			record(curX+ox, curY+oy)
			i++
		default:
			i++
		}
	}
	if !hasPoint {
		return SVGRect{}, false
	}
	return SVGRect{
		X:      minX,
		Y:      minY,
		Width:  maxX - minX,
		Height: maxY - minY,
	}, true
}

func splitNumericArgs(s string) []float64 {
	parts := strings.FieldsFunc(s, func(r rune) bool {
		return r == ',' || r == ' ' || r == '\t' || r == '\n' || r == '\r'
	})
	out := make([]float64, 0, len(parts))
	for _, p := range parts {
		if v, err := parseSVGFloat(p); err == nil {
			out = append(out, v)
		}
	}
	return out
}

func parseSVGPolygon(raw string, ox, oy float64) (SVGPolygon, bool) {
	nums := splitNumericArgs(raw)
	if len(nums) < 6 || len(nums)%2 != 0 {
		return SVGPolygon{}, false
	}
	pts := make([]SVGPoint, 0, len(nums)/2)
	var sumX, sumY float64
	for i := 0; i < len(nums); i += 2 {
		x := nums[i] + ox
		y := nums[i+1] + oy
		pts = append(pts, SVGPoint{X: x, Y: y})
		sumX += x
		sumY += y
	}
	n := float64(len(pts))
	return SVGPolygon{
		Points:  pts,
		CenterX: sumX / n,
		CenterY: sumY / n,
	}, true
}

func parseSVGFloat(s string) (float64, error) {
	fields := strings.Fields(s)
	if len(fields) == 0 {
		return 0, fmt.Errorf("empty numeric value")
	}
	return strconv.ParseFloat(strings.TrimSuffix(fields[0], "px"), 64)
}
