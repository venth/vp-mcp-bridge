package e2e

import (
	"encoding/xml"
	"fmt"
	"io"
	"math"
	"strconv"
	"strings"
)

// SVGRect represents an axis-aligned rectangle in SVG canvas coordinates.
type SVGRect struct {
	X      float64
	Y      float64
	Width  float64
	Height float64
}

// SVGText represents a rendered <text> or <tspan> node in SVG canvas coordinates.
type SVGText struct {
	Text          string
	X             float64
	Y             float64
	HasX          bool
	HasY          bool
	ClipRect      *SVGRect
	localClipRect *SVGRect
	localClipX    float64
	localClipY    float64
	hasLocalClip  bool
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
	Bounds  SVGRect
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

// svgMatrix represents a 2D SVG affine transformation matrix:
//
//	[ a c e ]   [ x ]   [ a*x + c*y + e ]
//	[ b d f ] * [ y ] = [ b*x + d*y + f ]
//	[ 0 0 1 ]   [ 1 ]   [       1       ]
type svgMatrix struct {
	a, b, c, d, e, f float64
}

func identityMatrix() svgMatrix {
	return svgMatrix{a: 1, d: 1}
}

func (m svgMatrix) multiply(o svgMatrix) svgMatrix {
	return svgMatrix{
		a: m.a*o.a + m.c*o.b,
		b: m.b*o.a + m.d*o.b,
		c: m.a*o.c + m.c*o.d,
		d: m.b*o.c + m.d*o.d,
		e: m.a*o.e + m.c*o.f + m.e,
		f: m.b*o.e + m.d*o.f + m.f,
	}
}

func (m svgMatrix) applyPoint(x, y float64) (float64, float64) {
	return m.a*x + m.c*y + m.e, m.b*x + m.d*y + m.f
}

func (m svgMatrix) invert() (svgMatrix, bool) {
	det := m.a*m.d - m.b*m.c
	if math.Abs(det) <= 1e-9 {
		return svgMatrix{}, false
	}
	invDet := 1.0 / det
	invA := m.d * invDet
	invB := -m.b * invDet
	invC := -m.c * invDet
	invD := m.a * invDet
	return svgMatrix{
		a: invA,
		b: invB,
		c: invC,
		d: invD,
		e: -(invA*m.e + invC*m.f),
		f: -(invB*m.e + invD*m.f),
	}, true
}

// applyRect transforms all four corners of the local rectangle (x, y, w, h)
// and returns the resulting axis-aligned bounding box in canvas coordinates.
func (m svgMatrix) applyRect(x, y, w, h float64) SVGRect {
	x1, y1 := m.applyPoint(x, y)
	x2, y2 := m.applyPoint(x+w, y)
	x3, y3 := m.applyPoint(x+w, y+h)
	x4, y4 := m.applyPoint(x, y+h)

	minX := math.Min(math.Min(x1, x2), math.Min(x3, x4))
	maxX := math.Max(math.Max(x1, x2), math.Max(x3, x4))
	minY := math.Min(math.Min(y1, y2), math.Min(y3, y4))
	maxY := math.Max(math.Max(y1, y2), math.Max(y3, y4))

	return SVGRect{
		X:      minX,
		Y:      minY,
		Width:  maxX - minX,
		Height: maxY - minY,
	}
}

// ParseSVG parses Visual Paradigm 18.1 SVG markup (Batik SVGGraphics2D output),
// composing full 2D affine transforms (translate, rotate, scale, skewX, skewY,
// matrix), <clipPath> rectangles/paths, rendered <rect>/<polygon> shapes, and
// <text>/<tspan> captions.
func ParseSVG(svgMarkup string) (ParsedSVG, error) {
	dec := xml.NewDecoder(strings.NewReader(svgMarkup))
	var result ParsedSVG

	type frame struct {
		elem       string
		ctm        svgMatrix
		clipID     string
		clipCTM    svgMatrix
		inClipPath bool
		inDefs     bool
	}
	var stack []frame
	clipRects := make(map[string]SVGRect)

	curCTM := func() svgMatrix {
		if len(stack) == 0 {
			return identityMatrix()
		}
		return stack[len(stack)-1].ctm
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
	activeClipRef := func() (string, svgMatrix) {
		for i := len(stack) - 1; i >= 0; i-- {
			if !stack[i].inClipPath && stack[i].clipID != "" {
				return stack[i].clipID, stack[i].clipCTM
			}
		}
		return "", identityMatrix()
	}

	var inText, activeTspan bool
	var curText, curTspan SVGText
	var curTextLocalX, curTextLocalY float64
	var curTextClipRef string
	var curTextClipCTM svgMatrix
	var textBuf, tspanBuf strings.Builder

	attachClip := func(dst *SVGText, ref string, clipCTM svgMatrix) {
		if ref == "" {
			return
		}
		cr, ok := clipRects[ref]
		if !ok {
			return
		}
		tc := clipCTM.applyRect(cr.X, cr.Y, cr.Width, cr.Height)
		dst.ClipRect = &tc
		if inv, invertible := clipCTM.invert(); invertible {
			crCopy := cr
			dst.localClipRect = &crCopy
			dst.localClipX, dst.localClipY = inv.applyPoint(dst.X, dst.Y)
			dst.hasLocalClip = true
		}
	}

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
			localMat := identityMatrix()
			var idAttr, clipPathAttr string
			for _, a := range t.Attr {
				switch a.Name.Local {
				case "transform":
					localMat = localMat.multiply(parseSVGTransform(a.Value))
				case "id":
					idAttr = strings.TrimSpace(a.Value)
				case "clip-path":
					clipPathAttr = parseClipURL(a.Value)
				}
			}

			parentCTM := curCTM()
			elemCTM := parentCTM.multiply(localMat)
			// SVG <clipPath> defines userSpaceOnUse geometry in the coordinate frame of the
			// referencing element, so transforms inside <clipPath> start from identity.
			if t.Name.Local == "clipPath" {
				elemCTM = localMat
			}

			fr := frame{
				elem:       t.Name.Local,
				ctm:        elemCTM,
				inDefs:     t.Name.Local == "defs",
				inClipPath: t.Name.Local == "clipPath",
			}
			if fr.inClipPath {
				fr.clipID = idAttr
			} else if clipPathAttr != "" {
				fr.clipID = clipPathAttr
				fr.clipCTM = elemCTM
			}
			stack = append(stack, fr)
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
				if r, rw, rh, ok := parseSVGRect(t.Attr, elemCTM); ok {
					if clipPathID != "" {
						clipRects[clipPathID] = r
					} else if !inDefs && rw > 0 && rh > 0 {
						result.Rects = append(result.Rects, r)
					}
				}

			case "polygon":
				if !inDefs && clipPathID == "" {
					if pts := attrValue(t.Attr, "points"); pts != "" {
						if poly, ok := parseSVGPolygon(pts, elemCTM); ok {
							result.Polygons = append(result.Polygons, poly)
						}
					}
				}

			case "path":
				if clipPathID != "" {
					if d := attrValue(t.Attr, "d"); d != "" {
						if r, ok := parseSimplePathBounds(d, elemCTM); ok {
							clipRects[clipPathID] = r
						}
					}
				}

			case "text":
				if !inDefs && clipPathID == "" {
					inText = true
					textBuf.Reset()
					var hasX, hasY bool
					curTextLocalX, curTextLocalY, hasX, hasY = parseXYAttrs(t.Attr, 0, 0)
					curText = makeSVGText(elemCTM, curTextLocalX, curTextLocalY, hasX, hasY)
					curTextClipRef, curTextClipCTM = activeClipRef()
					attachClip(&curText, curTextClipRef, curTextClipCTM)
				}

			case "tspan":
				if inText {
					activeTspan = true
					tspanBuf.Reset()
					curTspan = curText
					curTspan.Text = ""
					lx, ly, hasX, hasY := parseXYAttrs(t.Attr, curTextLocalX, curTextLocalY)
					if hasX || hasY {
						updated := makeSVGText(elemCTM, lx, ly, hasX, hasY)
						curTspan.X, curTspan.Y = updated.X, updated.Y
						curTspan.HasX = curTspan.HasX || updated.HasX
						curTspan.HasY = curTspan.HasY || updated.HasY
						attachClip(&curTspan, curTextClipRef, curTextClipCTM)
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
					if txt := strings.TrimSpace(tspanBuf.String()); txt != "" {
						curTspan.Text = txt
						result.Texts = append(result.Texts, curTspan)
					}
					activeTspan = false
				}
			case "text":
				if inText {
					if txt := strings.TrimSpace(textBuf.String()); txt != "" {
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

// parseSVGTransform parses an SVG transform attribute value and composes its
// sequence of 2D affine operations left-to-right (M = M * T_i):
// translate(tx[, ty]), scale(sx[, sy]), rotate(angle[, cx, cy]),
// matrix(a, b, c, d, e, f), skewX(angle), and skewY(angle).
func parseSVGTransform(transform string) svgMatrix {
	m := identityMatrix()
	rest := transform
	for len(rest) > 0 {
		open := strings.IndexByte(rest, '(')
		if open < 0 {
			break
		}
		closeIdx := strings.IndexByte(rest[open+1:], ')')
		if closeIdx < 0 {
			break
		}
		rawName := strings.TrimSpace(rest[:open])
		// Trim any leading commas or separators left over between functions.
		if idx := strings.LastIndexAny(rawName, " \t\r\n,"); idx >= 0 {
			rawName = rawName[idx+1:]
		}
		args := splitNumericArgs(rest[open+1 : open+1+closeIdx])
		rest = rest[open+1+closeIdx+1:]

		switch rawName {
		case "translate":
			if len(args) >= 1 {
				tx := args[0]
				ty := 0.0
				if len(args) >= 2 {
					ty = args[1]
				}
				m = m.multiply(svgMatrix{a: 1, d: 1, e: tx, f: ty})
			}
		case "scale":
			if len(args) >= 1 {
				sx := args[0]
				sy := sx
				if len(args) >= 2 {
					sy = args[1]
				}
				m = m.multiply(svgMatrix{a: sx, d: sy})
			}
		case "rotate":
			if len(args) >= 1 {
				rad := args[0] * math.Pi / 180.0
				cos := math.Cos(rad)
				sin := math.Sin(rad)
				rot := svgMatrix{a: cos, b: sin, c: -sin, d: cos}
				if len(args) >= 3 {
					cx, cy := args[1], args[2]
					tTo := svgMatrix{a: 1, d: 1, e: cx, f: cy}
					tBack := svgMatrix{a: 1, d: 1, e: -cx, f: -cy}
					m = m.multiply(tTo.multiply(rot).multiply(tBack))
				} else {
					m = m.multiply(rot)
				}
			}
		case "matrix":
			if len(args) == 6 {
				m = m.multiply(svgMatrix{
					a: args[0], b: args[1],
					c: args[2], d: args[3],
					e: args[4], f: args[5],
				})
			}
		case "skewX":
			if len(args) >= 1 {
				t := math.Tan(args[0] * math.Pi / 180.0)
				m = m.multiply(svgMatrix{a: 1, c: t, d: 1})
			}
		case "skewY":
			if len(args) >= 1 {
				t := math.Tan(args[0] * math.Pi / 180.0)
				m = m.multiply(svgMatrix{a: 1, b: t, d: 1})
			}
		}
	}
	return m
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

// parseSimplePathBounds extracts the transformed axis-aligned bounding box of
// simple polygonal SVG clipPath commands (e.g. Batik's
// "M0 0 L260 0 L260 280 L0 280 L0 0 Z").
func parseSimplePathBounds(d string, ctm svgMatrix) (SVGRect, bool) {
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

	record := func(lx, ly float64) {
		x, y := ctm.applyPoint(lx, ly)
		hasPoint = true
		minX, minY = math.Min(minX, x), math.Min(minY, y)
		maxX, maxY = math.Max(maxX, x), math.Max(maxY, y)
	}

	for i := 0; i < len(tokens); {
		tok := tokens[i]
		if len(tok) == 1 && strings.ContainsAny(tok, "MLHVZmlz") {
			cmd = tok
			i++
			continue
		}
		switch cmd {
		case "M", "L", "m", "l":
			if i+1 >= len(tokens) {
				return SVGRect{}, false
			}
			a, err1 := strconv.ParseFloat(tokens[i], 64)
			b, err2 := strconv.ParseFloat(tokens[i+1], 64)
			if err1 != nil || err2 != nil {
				return SVGRect{}, false
			}
			if cmd == "m" || cmd == "l" {
				curX += a
				curY += b
			} else {
				curX, curY = a, b
			}
			record(curX, curY)
			i += 2
		case "H", "V":
			v, err := strconv.ParseFloat(tokens[i], 64)
			if err != nil {
				return SVGRect{}, false
			}
			if cmd == "H" {
				curX = v
			} else {
				curY = v
			}
			record(curX, curY)
			i++
		default:
			i++
		}
	}
	if !hasPoint {
		return SVGRect{}, false
	}
	return SVGRect{X: minX, Y: minY, Width: maxX - minX, Height: maxY - minY}, true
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

func attrValue(attrs []xml.Attr, name string) string {
	for _, a := range attrs {
		if a.Name.Local == name {
			return a.Value
		}
	}
	return ""
}

func parseXYAttrs(attrs []xml.Attr, defX, defY float64) (x, y float64, hasX, hasY bool) {
	x, y = defX, defY
	for _, a := range attrs {
		switch a.Name.Local {
		case "x":
			if v, err := parseSVGFloat(a.Value); err == nil {
				x, hasX = v, true
			}
		case "y":
			if v, err := parseSVGFloat(a.Value); err == nil {
				y, hasY = v, true
			}
		}
	}
	return x, y, hasX, hasY
}

func makeSVGText(ctm svgMatrix, lx, ly float64, hasX, hasY bool) SVGText {
	if !hasX && !hasY {
		return SVGText{}
	}
	tx, ty := ctm.applyPoint(lx, ly)
	return SVGText{
		X:    tx,
		Y:    ty,
		HasX: hasX || (hasY && math.Abs(ctm.c) > 1e-9),
		HasY: hasY || (hasX && math.Abs(ctm.b) > 1e-9),
	}
}

func parseSVGRect(attrs []xml.Attr, ctm svgMatrix) (rect SVGRect, rw, rh float64, ok bool) {
	var rx, ry float64
	var hasW, hasH bool
	for _, a := range attrs {
		v, err := parseSVGFloat(a.Value)
		if err != nil {
			continue
		}
		switch a.Name.Local {
		case "x":
			rx = v
		case "y":
			ry = v
		case "width":
			rw, hasW = v, true
		case "height":
			rh, hasH = v, true
		}
	}
	if !hasW || !hasH {
		return SVGRect{}, 0, 0, false
	}
	return ctm.applyRect(rx, ry, rw, rh), rw, rh, true
}

func parseSVGPolygon(raw string, ctm svgMatrix) (SVGPolygon, bool) {
	nums := splitNumericArgs(raw)
	if len(nums) < 6 || len(nums)%2 != 0 {
		return SVGPolygon{}, false
	}
	pts := make([]SVGPoint, 0, len(nums)/2)
	var sumX, sumY float64
	minX, minY := math.Inf(1), math.Inf(1)
	maxX, maxY := math.Inf(-1), math.Inf(-1)
	for i := 0; i < len(nums); i += 2 {
		x, y := ctm.applyPoint(nums[i], nums[i+1])
		pts = append(pts, SVGPoint{X: x, Y: y})
		sumX += x
		sumY += y
		minX, minY = math.Min(minX, x), math.Min(minY, y)
		maxX, maxY = math.Max(maxX, x), math.Max(maxY, y)
	}
	n := float64(len(pts))
	return SVGPolygon{
		Points:  pts,
		CenterX: sumX / n,
		CenterY: sumY / n,
		Bounds:  SVGRect{X: minX, Y: minY, Width: maxX - minX, Height: maxY - minY},
	}, true
}

func parseSVGFloat(s string) (float64, error) {
	fields := strings.Fields(s)
	if len(fields) == 0 {
		return 0, fmt.Errorf("empty numeric value")
	}
	return strconv.ParseFloat(strings.TrimSuffix(fields[0], "px"), 64)
}
