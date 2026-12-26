package cli

import (
	"encoding/xml"
	"fmt"
	"io"
	"os"
	"strings"
)

// PluginXMLInfo captures metadata parsed from a Visual Paradigm plugin.xml file.
type PluginXMLInfo struct {
	ID      string
	Name    string
	Version string
}

type pluginXMLDoc struct {
	ID      string `xml:"id,attr"`
	Name    string `xml:"name,attr"`
	Version string `xml:"version,attr"`
}

// ParsePluginXML parses the root <plugin ...> attributes from an XML reader.
func ParsePluginXML(r io.Reader) (PluginXMLInfo, error) {
	var doc pluginXMLDoc
	dec := xml.NewDecoder(io.LimitReader(r, 1<<20))
	if err := dec.Decode(&doc); err != nil {
		return PluginXMLInfo{}, fmt.Errorf("parse plugin.xml: %w", err)
	}
	info := PluginXMLInfo{
		ID:      strings.TrimSpace(doc.ID),
		Name:    strings.TrimSpace(doc.Name),
		Version: strings.TrimSpace(doc.Version),
	}
	if info.Version == "" {
		return info, fmt.Errorf("plugin.xml is missing a non-empty version attribute")
	}
	return info, nil
}

// ReadPluginXMLFile reads and parses a plugin.xml file from disk.
func ReadPluginXMLFile(path string) (PluginXMLInfo, error) {
	f, err := os.Open(path)
	if err != nil {
		return PluginXMLInfo{}, err
	}
	defer f.Close()
	return ParsePluginXML(f)
}
