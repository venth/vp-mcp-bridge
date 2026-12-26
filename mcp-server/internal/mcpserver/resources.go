package mcpserver

import (
	"context"
	"embed"
	"encoding/json"
	"fmt"
	"net/url"
	"strings"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

//go:embed guides/*.md
var guidesFS embed.FS

const (
	resourceMIMETypeJSON     = "application/json"
	resourceMIMETypeMarkdown = "text/markdown"

	resourceURIProject       = "vp://project"
	resourceURIDiagrams      = "vp://diagrams"
	resourceURIActiveDiagram = "vp://active-diagram"
	resourceURIPackages      = "vp://packages"

	resourceURIGuideBPMN           = "vp://guides/bpmn"
	resourceURIGuideUML            = "vp://guides/uml"
	resourceURIGuideRequirements   = "vp://guides/requirements"
	resourceURIGuideBatchAndLayout = "vp://guides/batch-and-layout"

	resourceTemplateDiagrams = "vp://diagrams/{id}"
	resourceTemplateElements = "vp://elements/{id}"

	resourcePrefixDiagrams = "vp://diagrams/"
	resourcePrefixElements = "vp://elements/"
)

type staticGuide struct {
	uri         string
	name        string
	title       string
	description string
	filePath    string
}

var staticGuides = []staticGuide{
	{
		uri:         resourceURIGuideBPMN,
		name:        "guide-bpmn",
		title:       "BPMN 2.0 Modeling Guide",
		description: "Static Markdown reference for BPMN 2.0 element/flow types, event trigger matrices, boundary events, view states, orphan-free clearing, and JSON examples.",
		filePath:    "guides/bpmn.md",
	},
	{
		uri:         resourceURIGuideUML,
		name:        "guide-uml",
		title:       "UML Modeling Guide",
		description: "Static Markdown reference for UML Class, Sequence, Activity, State Machine, Component/Port, and Deployment types, sub-objects, and relationships.",
		filePath:    "guides/uml.md",
	},
	{
		uri:         resourceURIGuideRequirements,
		name:        "guide-requirements",
		title:       "Requirements & Traceability Guide",
		description: "Static Markdown reference for Requirement fields, TestCase recursive steps, verified VP 18.1 relationship directions, and traceability link_kinds.",
		filePath:    "guides/requirements.md",
	},
	{
		uri:         resourceURIGuideBatchAndLayout,
		name:        "guide-batch-and-layout",
		title:       "Batch Mutation & Layout Guide",
		description: "Static Markdown reference for vp_batch_mutate constructive ops, $ref:<alias> substitution, dry_run, container/host parenting, and vp_layout_diagram UX safety.",
		filePath:    "guides/batch-and-layout.md",
	},
}

func registerResources(server *mcp.Server, client *vpclient.Client) {
	server.AddResource(&mcp.Resource{
		URI:         resourceURIProject,
		Name:        "project",
		Title:       "Active Project Metadata",
		Description: "Active Visual Paradigm project metadata, backing file status, dirty state, diagram counts, and total model element count (backed by GET /project).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		info, err := client.GetProjectInfo(ctx)
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, info)
	})

	server.AddResource(&mcp.Resource{
		URI:         resourceURIDiagrams,
		Name:        "diagrams",
		Title:       "Project Diagrams",
		Description: "List of all diagrams (id, name, type) in the active Visual Paradigm project (backed by GET /diagrams).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		diagrams, err := client.ListDiagrams(ctx)
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, ListDiagramsOutput{Diagrams: diagrams})
	})

	server.AddResource(&mcp.Resource{
		URI:         resourceURIActiveDiagram,
		Name:        "active-diagram",
		Title:       "Active Diagram Graph",
		Description: "Full semantic graph (nodes, containers, edges) of the currently open/active Visual Paradigm diagram (backed by GET /diagrams/active).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		graph, err := client.GetActiveDiagram(ctx, false, false)
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, graph)
	})

	server.AddResource(&mcp.Resource{
		URI:         resourceURIPackages,
		Name:        "packages",
		Title:       "Package Hierarchy",
		Description: "Structural hierarchy skeleton of packages and containers in the active Visual Paradigm project (backed by GET /packages).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		packages, err := client.ListPackages(ctx, vpclient.ListPackagesOptions{})
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, packages)
	})

	server.AddResourceTemplate(&mcp.ResourceTemplate{
		URITemplate: resourceTemplateDiagrams,
		Name:        "diagram-by-id",
		Title:       "Diagram Graph by ID",
		Description: "Full semantic graph (nodes, containers, edges) of the Visual Paradigm diagram identified by {id} (backed by GET /diagrams/{id}).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		diagramID, err := extractTemplateID(req.Params.URI, resourcePrefixDiagrams, "diagram")
		if err != nil {
			return nil, err
		}
		graph, err := client.GetDiagram(ctx, diagramID, vpclient.GetDiagramOptions{
			IncludeBounds: false,
			IncludeDocs:   false,
		})
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, graph)
	})

	server.AddResourceTemplate(&mcp.ResourceTemplate{
		URITemplate: resourceTemplateElements,
		Name:        "element-by-id",
		Title:       "Model Element Details by ID",
		Description: "Full details of the Visual Paradigm model element identified by {id}, including children, relationships, where-used diagrams, sub-diagrams, tagged values, use case flows, and traceability summary (backed by GET /elements/{id}).",
		MIMEType:    resourceMIMETypeJSON,
	}, func(ctx context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
		elementID, err := extractTemplateID(req.Params.URI, resourcePrefixElements, "element")
		if err != nil {
			return nil, err
		}
		elem, err := client.GetElement(ctx, elementID, vpclient.GetElementOptions{
			IncludeChildren:      true,
			IncludeRelationships: true,
			IncludeDiagrams:      true,
			IncludeTaggedValues:  true,
			IncludeScenarios:     true,
		})
		if err != nil {
			return nil, err
		}
		return jsonResourceResult(req.Params.URI, elem)
	})

	for _, g := range staticGuides {
		guide := g
		server.AddResource(&mcp.Resource{
			URI:         guide.uri,
			Name:        guide.name,
			Title:       guide.title,
			Description: guide.description,
			MIMEType:    resourceMIMETypeMarkdown,
		}, func(_ context.Context, req *mcp.ReadResourceRequest) (*mcp.ReadResourceResult, error) {
			content, err := guidesFS.ReadFile(guide.filePath)
			if err != nil {
				return nil, fmt.Errorf("read embedded guide %s: %w", guide.uri, err)
			}
			return &mcp.ReadResourceResult{
				Contents: []*mcp.ResourceContents{
					{
						URI:      req.Params.URI,
						MIMEType: resourceMIMETypeMarkdown,
						Text:     string(content),
					},
				},
			}, nil
		})
	}
}

func extractTemplateID(uri, prefix, kind string) (string, error) {
	if !strings.HasPrefix(uri, prefix) {
		return "", fmt.Errorf("invalid %s resource URI %q", kind, uri)
	}
	rawID := strings.TrimPrefix(uri, prefix)
	if strings.Contains(rawID, "/") || strings.Contains(rawID, "?") || strings.Contains(rawID, "#") {
		return "", fmt.Errorf("invalid %s id in resource URI %q: must be a single path segment", kind, uri)
	}
	decoded, err := url.PathUnescape(rawID)
	if err != nil {
		return "", fmt.Errorf("invalid %s id encoding in resource URI %q: %w", kind, uri, err)
	}
	id := strings.TrimSpace(decoded)
	if id == "" {
		return "", fmt.Errorf("invalid %s id in resource URI %q: must not be empty", kind, uri)
	}
	return id, nil
}

func jsonResourceResult(uri string, payload any) (*mcp.ReadResourceResult, error) {
	encoded, err := json.Marshal(payload)
	if err != nil {
		return nil, fmt.Errorf("marshal resource %s as JSON: %w", uri, err)
	}
	return &mcp.ReadResourceResult{
		Contents: []*mcp.ResourceContents{
			{
				URI:      uri,
				MIMEType: resourceMIMETypeJSON,
				Text:     string(encoded),
			},
		},
	}, nil
}
