package vpclient

import "strings"

// Capabilities mirrors io.github.venth.vpmcp.domain.CapabilitiesDto.
// Wire fields use snake_case consistently across both GET /health and GET /project.
type Capabilities struct {
	EditionTier      string   `json:"edition_tier"`
	DiagramTypes     []string `json:"diagram_types"`
	ExportFormats    []string `json:"export_formats"`
	ResolutionSource string   `json:"resolution_source"`
}

// SupportsDiagramType reports whether diagramType is advertised in DiagramTypes.
func (c *Capabilities) SupportsDiagramType(diagramType string) bool {
	if c == nil {
		return false
	}
	target := strings.TrimSpace(diagramType)
	if target == "" {
		return false
	}
	for _, candidate := range c.DiagramTypes {
		if candidate == target {
			return true
		}
	}
	return false
}

// SupportsExportFormat reports whether format is advertised in ExportFormats.
func (c *Capabilities) SupportsExportFormat(format string) bool {
	if c == nil {
		return false
	}
	target := strings.TrimSpace(format)
	if target == "" {
		return false
	}
	for _, candidate := range c.ExportFormats {
		if candidate == target {
			return true
		}
	}
	return false
}
