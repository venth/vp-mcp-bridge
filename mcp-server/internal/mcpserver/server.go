package mcpserver

import (
	"context"
	"encoding/base64"
	"fmt"
	"strings"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// ListDiagramsOutput wraps the diagram list in a JSON object for MCP structured content.
type ListDiagramsOutput struct {
	Diagrams []vpclient.DiagramSummary `json:"diagrams"`
}

// GetActiveDiagramInput defines the parameters for the vp_get_active_diagram tool.
type GetActiveDiagramInput struct {
	IncludeBounds bool `json:"include_bounds,omitempty" jsonschema:"Include x/y/width/height bounds on nodes (default: false). Leave false unless layout geometry is needed."`
	IncludeDocs   bool `json:"include_docs,omitempty" jsonschema:"Include documentation text on every node and edge (default: false). Leave false and use vp_get_element for specific items."`
}

// GetDiagramInput defines the parameters for the vp_get_diagram tool.
type GetDiagramInput struct {
	DiagramID     string `json:"diagram_id" jsonschema:"Diagram ID obtained from vp_list_diagrams."`
	IncludeBounds bool   `json:"include_bounds,omitempty" jsonschema:"Include x/y/width/height bounds on nodes (default: false). Leave false unless layout geometry is needed."`
	IncludeDocs   bool   `json:"include_docs,omitempty" jsonschema:"Include documentation text on every node and edge (default: false). Leave false and use vp_get_element for specific items."`
}

// GetElementInput defines the parameters for the vp_get_element tool.
type GetElementInput struct {
	ElementID            string `json:"element_id" jsonschema:"Model element ID (e.g. modelElementId from vp_get_diagram, childIds from vp_get_element, or id from vp_search_elements)."`
	IncludeChildren      *bool  `json:"include_children,omitempty" jsonschema:"Include resolved child element summaries (id, name, modelType, stereotypes) in the response (default: true). Set to false to omit children."`
	IncludeRelationships *bool  `json:"include_relationships,omitempty" jsonschema:"Include model-level incoming, outgoing, and transit relationships for impact analysis (default: true). Set to false to omit relationships."`
	IncludeDiagrams      *bool  `json:"include_diagrams,omitempty" jsonschema:"Include where-used diagrams (diagrams) and attached sub-diagrams (subDiagrams) for impact analysis and drill-down navigation (default: true). Set to false to omit."`
	IncludeTaggedValues  *bool  `json:"include_tagged_values,omitempty" jsonschema:"Include custom tagged values (stereotyped metadata/properties) on the element (default: true). Set to false to omit taggedValues."`
	IncludeScenarios     *bool  `json:"include_scenarios,omitempty" jsonschema:"Include structured use case scenarios, flows of events, pre/post conditions, and extension points when the element is a UseCase (default: true). Set to false to omit useCase."`
}

// SearchElementsInput defines the parameters for the vp_search_elements tool.
type SearchElementsInput struct {
	Q          string `json:"q,omitempty" jsonschema:"Optional case-insensitive substring to match against element names."`
	ModelType  string `json:"model_type,omitempty" jsonschema:"Optional exact Visual Paradigm modelType filter (e.g. Class, Interface, UseCase, Actor, Component, Operation, Attribute)."`
	Stereotype string `json:"stereotype,omitempty" jsonschema:"Optional case-insensitive stereotype filter (e.g. entity, service, boundary)."`
	Limit      int    `json:"limit,omitempty" jsonschema:"Maximum number of results to return (1-200, default: 50)."`
	Offset     int    `json:"offset,omitempty" jsonschema:"Number of matching results to skip for pagination (default: 0)."`
}

// Options configures optional behavior of the MCP server.
type Options struct {
	// ReadOnly disables registration of all write/mutation tools when true.
	ReadOnly bool
}

// UpdateElementInput defines the parameters for the vp_update_element tool.
type UpdateElementInput struct {
	ElementID          string            `json:"element_id" jsonschema:"ID of the model element to update."`
	Name               *string           `json:"name,omitempty" jsonschema:"Optional new name for the element."`
	Documentation      *string           `json:"documentation,omitempty" jsonschema:"Optional new documentation text. Pass an empty string to clear documentation."`
	AddStereotypes     []string          `json:"add_stereotypes,omitempty" jsonschema:"Optional list of stereotypes to add to the element."`
	RemoveStereotypes  []string          `json:"remove_stereotypes,omitempty" jsonschema:"Optional list of stereotypes to remove from the element."`
	SetTaggedValues    map[string]string `json:"set_tagged_values,omitempty" jsonschema:"Optional map of tagged value names to string values to create or update."`
	RemoveTaggedValues []string          `json:"remove_tagged_values,omitempty" jsonschema:"Optional list of tagged value names to remove."`
}

// CreateElementInput defines the parameters for the vp_create_element tool.
type CreateElementInput struct {
	ModelType     string   `json:"model_type" jsonschema:"Visual Paradigm model element type. Supported types: Package, Class, Interface, Actor, UseCase, Component, Attribute, Operation, InteractionLifeLine, NOTE."`
	Name          string   `json:"name,omitempty" jsonschema:"Optional name for the new model element."`
	ParentID      string   `json:"parent_id,omitempty" jsonschema:"Optional ID of the parent container element (e.g., Package or Class)."`
	Documentation string   `json:"documentation,omitempty" jsonschema:"Optional documentation text for the new element."`
	Stereotypes   []string `json:"stereotypes,omitempty" jsonschema:"Optional list of stereotypes to apply to the new element."`
}

// AddNodeToDiagramInput defines the parameters for the vp_add_node_to_diagram tool.
type AddNodeToDiagramInput struct {
	DiagramID      string `json:"diagram_id" jsonschema:"ID of the target diagram."`
	ModelElementID string `json:"model_element_id" jsonschema:"ID of the existing model element to place on the diagram."`
	X              *int   `json:"x,omitempty" jsonschema:"Optional X coordinate for the diagram shape."`
	Y              *int   `json:"y,omitempty" jsonschema:"Optional Y coordinate for the diagram shape."`
	Width          *int   `json:"width,omitempty" jsonschema:"Optional width for the diagram shape."`
	Height         *int   `json:"height,omitempty" jsonschema:"Optional height for the diagram shape."`
}

// CreateRelationshipInput defines the parameters for the vp_create_relationship tool.
type CreateRelationshipInput struct {
	RelationshipType string   `json:"relationship_type" jsonschema:"Relationship type. Supported types: Association, Dependency, Generalization, Realization, Usage, Message."`
	FromID           string   `json:"from_id" jsonschema:"ID of the source model element."`
	ToID             string   `json:"to_id" jsonschema:"ID of the target model element."`
	Name             string   `json:"name,omitempty" jsonschema:"Optional name/label for the relationship."`
	Documentation    string   `json:"documentation,omitempty" jsonschema:"Optional documentation text for the relationship."`
	Stereotypes      []string `json:"stereotypes,omitempty" jsonschema:"Optional list of stereotypes to apply to the relationship."`
	DiagramID        string   `json:"diagram_id,omitempty" jsonschema:"Optional diagram ID on which to also create a visual connector."`
	FromShapeID      string   `json:"from_shape_id,omitempty" jsonschema:"Optional source diagram shape ID when creating a connector on diagram_id."`
	ToShapeID        string   `json:"to_shape_id,omitempty" jsonschema:"Optional target diagram shape ID when creating a connector on diagram_id."`
}

// RemoveDiagramElementInput defines the parameters for the vp_remove_diagram_element tool.
type RemoveDiagramElementInput struct {
	DiagramID string `json:"diagram_id" jsonschema:"ID of the diagram containing the shape or connector."`
	ShapeID   string `json:"shape_id" jsonschema:"ID of the diagram element (shape or connector) to remove from the diagram view."`
}

// DeleteElementInput defines the parameters for the vp_delete_element tool.
type DeleteElementInput struct {
	ElementID string `json:"element_id" jsonschema:"ID of the model element to permanently delete from the project repository."`
	Confirm   bool   `json:"confirm,omitempty" jsonschema:"Must be set to true to confirm permanent deletion of the model element, its children, and all diagram views (default: false)."`
}

// ExportDiagramImageInput defines the parameters for the vp_export_diagram_image tool.
type ExportDiagramImageInput struct {
	DiagramID string   `json:"diagram_id" jsonschema:"ID of the diagram to export (obtained from vp_list_diagrams or vp_get_active_diagram)."`
	Format    string   `json:"format,omitempty" jsonschema:"Output format: 'png' (default, returned as an inline image) or 'svg' (returned as SVG markup text)."`
	Scale     *float64 `json:"scale,omitempty" jsonschema:"Optional rendering scale factor between 0.25 and 4.0 (default: 1.0)."`
}

// CreateDiagramInput defines the parameters for the vp_create_diagram tool.
type CreateDiagramInput struct {
	DiagramType   string `json:"diagram_type" jsonschema:"Visual Paradigm diagram type (e.g. ClassDiagram, SequenceDiagram, UseCaseDiagram, ComponentDiagram, ActivityDiagram, BusinessProcessDiagram, DeploymentDiagram, StateDiagram, PackageDiagram)."`
	Name          string `json:"name" jsonschema:"Name for the new diagram."`
	Documentation string `json:"documentation,omitempty" jsonschema:"Optional documentation text describing the diagram's purpose."`
}

// LinkSubdiagramInput defines the parameters for the vp_link_subdiagram tool.
type LinkSubdiagramInput struct {
	ElementID string `json:"element_id" jsonschema:"ID of the model element to attach the sub-diagram to."`
	DiagramID string `json:"diagram_id" jsonschema:"ID of the existing diagram to link as a drill-down sub-diagram."`
}

// UpdateDiagramElementInput defines the parameters for the vp_update_diagram_element tool.
type UpdateDiagramElementInput struct {
	DiagramID              string  `json:"diagram_id" jsonschema:"ID of the diagram containing the shape."`
	DiagramElementID       string  `json:"diagram_element_id" jsonschema:"ID of the diagram element (shape) to move, resize, or reparent."`
	X                      *int    `json:"x,omitempty" jsonschema:"Optional new X coordinate for the shape."`
	Y                      *int    `json:"y,omitempty" jsonschema:"Optional new Y coordinate for the shape."`
	Width                  *int    `json:"width,omitempty" jsonschema:"Optional new width for the shape."`
	Height                 *int    `json:"height,omitempty" jsonschema:"Optional new height for the shape."`
	ParentDiagramElementID *string `json:"parent_diagram_element_id,omitempty" jsonschema:"Optional parent container shape ID. Omit to leave parent unchanged, pass empty string \"\" to detach to the diagram root, or pass a container shape ID to reparent inside that container."`
}

// LayoutDiagramInput defines the parameters for the vp_layout_diagram tool.
type LayoutDiagramInput struct {
	DiagramID   string `json:"diagram_id" jsonschema:"ID of the diagram to automatically arrange."`
	LayoutType  string `json:"layout_type,omitempty" jsonschema:"Optional layout algorithm (auto, hierarchical, orthogonal, organic, circular, tree, compact, balloon_tree, compact_tree, directed_tree, hv_tree, smart_organic). Uses auto when omitted."`
	Orientation string `json:"orientation,omitempty" jsonschema:"Optional layout orientation (top_to_bottom, bottom_to_top, left_to_right, right_to_left; supported by hierarchical and directed_tree). Uses the bridge default when omitted."`
}

// New constructs an MCP server wired to the given Visual Paradigm HTTP bridge client.
func New(client *vpclient.Client, version string, opts ...Options) *mcp.Server {
	if client == nil {
		panic("mcpserver: vpclient must not be nil")
	}
	if version == "" {
		version = "dev"
	}

	var opt Options
	if len(opts) > 0 {
		opt = opts[0]
	}

	server := mcp.NewServer(&mcp.Implementation{
		Name:    "vp-mcp-bridge",
		Version: version,
	}, nil)

	readOnly := &mcp.ToolAnnotations{
		ReadOnlyHint: true,
	}

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_health",
		Description: "Check whether Visual Paradigm Desktop and the vp-mcp-bridge plugin are reachable and which project is currently open.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, _ struct{}) (*mcp.CallToolResult, *vpclient.HealthStatus, error) {
		health, err := client.Health(ctx)
		if err != nil {
			return nil, nil, err
		}
		return nil, health, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_list_diagrams",
		Description: "List all diagrams (id, name, type) in the active Visual Paradigm project. Start here to discover diagram IDs before calling vp_get_diagram.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, _ struct{}) (*mcp.CallToolResult, ListDiagramsOutput, error) {
		diagrams, err := client.ListDiagrams(ctx)
		if err != nil {
			return nil, ListDiagramsOutput{}, err
		}
		return nil, ListDiagramsOutput{Diagrams: diagrams}, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_get_active_diagram",
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of the currently open/active diagram in Visual Paradigm. Use this as the first step whenever the user asks about the current or open diagram. For InteractionDiagram, edges are sorted chronologically from top to bottom. Keep include_bounds and include_docs false (default) to save context, and call vp_get_element only for specific elements of interest.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in GetActiveDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramGraph, error) {
		graph, err := client.GetActiveDiagram(ctx, in.IncludeBounds, in.IncludeDocs)
		if err != nil {
			return nil, nil, err
		}
		return nil, graph, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_get_diagram",
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of a Visual Paradigm diagram. For InteractionDiagram, edges are sorted chronologically from top to bottom. Keep include_bounds and include_docs false (default) to save context, and call vp_get_element only for specific elements of interest.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in GetDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramGraph, error) {
		graph, err := client.GetDiagram(ctx, in.DiagramID, vpclient.GetDiagramOptions{
			IncludeBounds: in.IncludeBounds,
			IncludeDocs:   in.IncludeDocs,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, graph, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_get_element",
		Description: "Read full details (name, modelType, parentId, childIds, stereotypes, cleaned documentation, semantic operation/attribute/message details, and by default resolved children summaries, model-level relationships, where-used diagrams, attached sub-diagrams, tagged values, and use case scenarios/flows) of a single Visual Paradigm model element by ID. Use for impact analysis (where an element is used across diagrams and what it connects to in the model) and for drilling down into sub-diagrams.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in GetElementInput) (*mcp.CallToolResult, any, error) {
		opts := vpclient.GetElementOptions{
			IncludeChildren:      boolOrDefault(in.IncludeChildren, true),
			IncludeRelationships: boolOrDefault(in.IncludeRelationships, true),
			IncludeDiagrams:      boolOrDefault(in.IncludeDiagrams, true),
			IncludeTaggedValues:  boolOrDefault(in.IncludeTaggedValues, true),
			IncludeScenarios:     boolOrDefault(in.IncludeScenarios, true),
		}
		elem, err := client.GetElement(ctx, in.ElementID, opts)
		if err != nil {
			return nil, nil, err
		}
		return nil, elem, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_search_elements",
		Description: "Search model elements across the entire Visual Paradigm project repository without opening diagrams. Filter by name substring (q), exact model_type, and/or stereotype, with deterministic pagination (limit, offset). Use this to locate elements across the repository before inspecting them with vp_get_element.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in SearchElementsInput) (*mcp.CallToolResult, *vpclient.ElementSearchResult, error) {
		res, err := client.SearchElements(ctx, vpclient.SearchElementsOptions{
			Query:      in.Q,
			ModelType:  in.ModelType,
			Stereotype: in.Stereotype,
			Limit:      in.Limit,
			Offset:     in.Offset,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_export_diagram_image",
		Description: "Render a Visual Paradigm diagram as a PNG image (default) or SVG vector markup so you can visually inspect layout, overlaps, readability, and visual structure. Use after creating, modifying, or laying out diagrams to verify the visual result.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in ExportDiagramImageInput) (*mcp.CallToolResult, any, error) {
		format := strings.ToLower(strings.TrimSpace(in.Format))
		if format == "" {
			format = "png"
		}
		if format != "png" && format != "svg" {
			return nil, nil, fmt.Errorf("unsupported export format %q: must be \"png\" or \"svg\"", in.Format)
		}
		if in.Scale != nil && (*in.Scale < 0.25 || *in.Scale > 4.0) {
			return nil, nil, fmt.Errorf("scale must be between 0.25 and 4.0, got %g", *in.Scale)
		}

		res, err := client.ExportDiagramImage(ctx, in.DiagramID, vpclient.ExportDiagramImageOptions{
			Format: format,
			Scale:  in.Scale,
		})
		if err != nil {
			return nil, nil, err
		}

		resFormat := strings.ToLower(strings.TrimSpace(res.Format))
		if resFormat == "" {
			resFormat = format
		}

		switch resFormat {
		case "svg":
			if strings.TrimSpace(res.SVG) == "" {
				return nil, nil, fmt.Errorf("diagram %s SVG export returned empty content", in.DiagramID)
			}
			return &mcp.CallToolResult{
				Content: []mcp.Content{
					&mcp.TextContent{Text: res.SVG},
				},
			}, nil, nil
		case "png":
			if strings.TrimSpace(res.DataBase64) == "" {
				return nil, nil, fmt.Errorf("diagram %s PNG export returned empty image data", in.DiagramID)
			}
			pngBytes, err := base64.StdEncoding.DecodeString(res.DataBase64)
			if err != nil {
				return nil, nil, fmt.Errorf("decode PNG export for diagram %s: %w", in.DiagramID, err)
			}
			if len(pngBytes) == 0 {
				return nil, nil, fmt.Errorf("diagram %s PNG export decoded to empty bytes", in.DiagramID)
			}
			mimeType := strings.TrimSpace(res.MimeType)
			if mimeType == "" {
				mimeType = "image/png"
			}
			diagramID := res.DiagramID
			if diagramID == "" {
				diagramID = in.DiagramID
			}
			summary := fmt.Sprintf("Exported diagram %s as PNG", diagramID)
			if res.Width != nil && res.Height != nil {
				summary = fmt.Sprintf("Exported diagram %s as PNG (%dx%d)", diagramID, *res.Width, *res.Height)
			}
			return &mcp.CallToolResult{
				Content: []mcp.Content{
					&mcp.ImageContent{
						MIMEType: mimeType,
						Data:     pngBytes,
					},
					&mcp.TextContent{
						Text: summary,
					},
				},
			}, nil, nil
		default:
			return nil, nil, fmt.Errorf("unexpected export format %q returned by bridge", res.Format)
		}
	})

	if !opt.ReadOnly {
		registerWriteTools(server, client)
	}

	return server
}

func registerWriteTools(server *mcp.Server, client *vpclient.Client) {
	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_update_element",
		Description: "Update an existing Visual Paradigm model element's name, documentation (pass empty string to clear), stereotypes (add/remove), or tagged values (set/remove).",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in UpdateElementInput) (*mcp.CallToolResult, any, error) {
		elem, err := client.UpdateElement(ctx, in.ElementID, vpclient.UpdateElementRequest{
			Name:               in.Name,
			Documentation:      in.Documentation,
			AddStereotypes:     in.AddStereotypes,
			RemoveStereotypes:  in.RemoveStereotypes,
			SetTaggedValues:    in.SetTaggedValues,
			RemoveTaggedValues: in.RemoveTaggedValues,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, elem, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_element",
		Description: "Create a new model element in the active Visual Paradigm project. Supported model_type values: Package, Class, Interface, Actor, UseCase, Component, Attribute, Operation, InteractionLifeLine, NOTE.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateElementInput) (*mcp.CallToolResult, any, error) {
		elem, err := client.CreateElement(ctx, vpclient.CreateElementRequest{
			ModelType:     in.ModelType,
			Name:          in.Name,
			ParentID:      in.ParentID,
			Documentation: in.Documentation,
			Stereotypes:   in.Stereotypes,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, elem, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_add_node_to_diagram",
		Description: "Add an existing Visual Paradigm model element as a visual shape/node on a diagram, optionally specifying x, y, width, and height bounds.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in AddNodeToDiagramInput) (*mcp.CallToolResult, *vpclient.Node, error) {
		node, err := client.AddNodeToDiagram(ctx, in.DiagramID, vpclient.AddDiagramNodeRequest{
			ModelElementID: in.ModelElementID,
			X:              in.X,
			Y:              in.Y,
			Width:          in.Width,
			Height:         in.Height,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, node, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_relationship",
		Description: "Create a model relationship between two elements (and optionally draw a connector on a diagram). Supported relationship_type values: Association, Dependency, Generalization, Realization, Usage, Message.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateRelationshipInput) (*mcp.CallToolResult, *vpclient.CreatedRelationship, error) {
		rel, err := client.CreateRelationship(ctx, vpclient.CreateRelationshipRequest{
			RelationshipType: in.RelationshipType,
			FromID:           in.FromID,
			ToID:             in.ToID,
			Name:             in.Name,
			Documentation:    in.Documentation,
			Stereotypes:      in.Stereotypes,
			DiagramID:        in.DiagramID,
			FromShapeID:      in.FromShapeID,
			ToShapeID:        in.ToShapeID,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, rel, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_remove_diagram_element",
		Description: "Remove a visual shape or connector from a specific Visual Paradigm diagram without deleting the underlying model element from the project repository.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in RemoveDiagramElementInput) (*mcp.CallToolResult, *vpclient.DiagramElementRemoval, error) {
		res, err := client.RemoveDiagramElement(ctx, in.DiagramID, in.ShapeID)
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_delete_element",
		Description: "Permanently delete a model element, its child elements, and all of its diagram views from the active Visual Paradigm project. Requires confirm=true.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(true),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in DeleteElementInput) (*mcp.CallToolResult, *vpclient.ElementDeletion, error) {
		res, err := client.DeleteElement(ctx, in.ElementID, in.Confirm)
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_diagram",
		Description: "Create a new empty diagram of a specified type in the active Visual Paradigm project. Use this before populating a new view with vp_add_node_to_diagram and vp_create_relationship, or before attaching it as a drill-down view via vp_link_subdiagram.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramSummary, error) {
		res, err := client.CreateDiagram(ctx, vpclient.CreateDiagramRequest{
			DiagramType:   in.DiagramType,
			Name:          in.Name,
			Documentation: in.Documentation,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_link_subdiagram",
		Description: "Attach an existing diagram as a drill-down sub-diagram on a Visual Paradigm model element (e.g., linking a SequenceDiagram or ActivityDiagram to a UseCase or Component). Idempotent when the link already exists.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in LinkSubdiagramInput) (*mcp.CallToolResult, *vpclient.SubdiagramLink, error) {
		res, err := client.LinkSubdiagram(ctx, in.ElementID, vpclient.LinkSubdiagramRequest{
			DiagramID: in.DiagramID,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_update_diagram_element",
		Description: "Move, resize, or reparent a visual shape on a Visual Paradigm diagram. Use to adjust coordinates/dimensions, nest a shape inside a container (such as a Package or Component), or detach a shape back to the diagram root by passing parent_diagram_element_id=\"\".",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in UpdateDiagramElementInput) (*mcp.CallToolResult, *vpclient.Node, error) {
		res, err := client.UpdateDiagramElement(ctx, in.DiagramID, in.DiagramElementID, vpclient.UpdateDiagramElementRequest{
			X:                      in.X,
			Y:                      in.Y,
			Width:                  in.Width,
			Height:                 in.Height,
			ParentDiagramElementID: in.ParentDiagramElementID,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_layout_diagram",
		Description: "Automatically arrange shapes and connectors on a Visual Paradigm diagram using a layout algorithm and optional orientation. Use after adding or modifying multiple diagram nodes to eliminate overlaps and improve readability.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in LayoutDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramLayoutResult, error) {
		res, err := client.LayoutDiagram(ctx, in.DiagramID, vpclient.LayoutDiagramRequest{
			LayoutType:  in.LayoutType,
			Orientation: in.Orientation,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})
}

func boolPtr(v bool) *bool {
	return &v
}

func boolOrDefault(v *bool, defaultVal bool) bool {
	if v == nil {
		return defaultVal
	}
	return *v
}
