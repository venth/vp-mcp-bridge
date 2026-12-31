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
	ModelType  string `json:"model_type,omitempty" jsonschema:"Optional exact Visual Paradigm modelType filter (e.g. Class, Interface, UseCase, Actor, Component, Port, Node, Artifact, DeploymentSpecification, Requirement, TestCase, Operation, Attribute)."`
	Stereotype string `json:"stereotype,omitempty" jsonschema:"Optional case-insensitive stereotype filter (e.g. entity, service, boundary)."`
	Limit      int    `json:"limit,omitempty" jsonschema:"Maximum number of results to return (1-200, default: 50)."`
	Offset     int    `json:"offset,omitempty" jsonschema:"Number of matching results to skip for pagination (default: 0)."`
}

// Options configures optional behavior of the MCP server.
type Options struct {
	// ReadOnly disables registration of all write/mutation tools when true.
	ReadOnly bool
}

// AttributeInput defines UML Attribute properties for vp_create_element and vp_update_element.
type AttributeInput struct {
	Visibility   *string `json:"visibility,omitempty" jsonschema:"public, private, protected, or package."`
	Type         *string `json:"type,omitempty" jsonschema:"Textual type name (excl. type_id); \"\" clears."`
	TypeID       *string `json:"type_id,omitempty" jsonschema:"Classifier element ID (excl. type)."`
	Multiplicity *string `json:"multiplicity,omitempty" jsonschema:"UML multiplicity (e.g. 1, 0..*); \"\" clears."`
	InitialValue *string `json:"initial_value,omitempty" jsonschema:"Initial value expression; \"\" clears."`
	IsStatic     *bool   `json:"is_static,omitempty" jsonschema:"Classifier-scoped static flag."`
}

// ParameterInput defines a UML Operation parameter.
type ParameterInput struct {
	Name         string  `json:"name" jsonschema:"Parameter name."`
	Type         *string `json:"type,omitempty" jsonschema:"Textual type name (excl. type_id)."`
	TypeID       *string `json:"type_id,omitempty" jsonschema:"Classifier element ID (excl. type)."`
	Direction    *string `json:"direction,omitempty" jsonschema:"in, out, or inout."`
	Multiplicity *string `json:"multiplicity,omitempty" jsonschema:"Parameter multiplicity (e.g. 1, 0..*)."`
	DefaultValue *string `json:"default_value,omitempty" jsonschema:"Default value expression."`
}

// OperationInput defines UML Operation properties for vp_create_element and vp_update_element.
type OperationInput struct {
	Visibility   *string           `json:"visibility,omitempty" jsonschema:"public, private, protected, or package."`
	ReturnType   *string           `json:"return_type,omitempty" jsonschema:"Textual return type (excl. return_type_id); \"\" clears."`
	ReturnTypeID *string           `json:"return_type_id,omitempty" jsonschema:"Classifier return type ID (excl. return_type)."`
	IsStatic     *bool             `json:"is_static,omitempty" jsonschema:"Classifier-scoped static flag."`
	IsAbstract   *bool             `json:"is_abstract,omitempty" jsonschema:"Abstract operation flag."`
	Parameters   *[]ParameterInput `json:"parameters,omitempty" jsonschema:"Full replacement list on update; [] clears, omit to keep."`
}

// CombinedFragmentOperandInput defines an operand (branch) of a UML CombinedFragment.
type CombinedFragmentOperandInput struct {
	Name  string `json:"name,omitempty" jsonschema:"Optional name for the interaction operand."`
	Guard string `json:"guard,omitempty" jsonschema:"Optional interaction constraint or guard expression (e.g. \"[amount > 0]\" or \"else\")."`
}

// CreateCombinedFragmentInput defines the parameters for the vp_create_combined_fragment tool.
type CreateCombinedFragmentInput struct {
	DiagramID          string                         `json:"diagram_id" jsonschema:"ID of the target SequenceDiagram (InteractionDiagram) where the combined fragment will be created."`
	Name               string                         `json:"name,omitempty" jsonschema:"Optional name for the combined fragment."`
	Operator           string                         `json:"operator" jsonschema:"Interaction operator: alt, opt, loop, par, break, critical, neg, assert, ignore, consider, strict, or seq."`
	Operands           []CombinedFragmentOperandInput `json:"operands" jsonschema:"One or more interaction operands (branches) with optional names and guard expressions."`
	X                  *int                           `json:"x,omitempty" jsonschema:"Optional X coordinate for the combined fragment frame on the diagram."`
	Y                  *int                           `json:"y,omitempty" jsonschema:"Optional Y coordinate for the combined fragment frame on the diagram."`
	Width              *int                           `json:"width,omitempty" jsonschema:"Optional width for the combined fragment frame."`
	Height             *int                           `json:"height,omitempty" jsonschema:"Optional height for the combined fragment frame."`
	CoveredLifelineIDs []string                       `json:"covered_lifeline_ids,omitempty" jsonschema:"Optional list of InteractionLifeLine model element IDs covered by this combined fragment."`
	Documentation      string                         `json:"documentation,omitempty" jsonschema:"Optional documentation text for the combined fragment."`
}

// BpmnInput defines BPMN 2.0 Task, SubProcess, Event, Gateway, and Flow properties for vp_create_element, vp_create_relationship, and vp_update_element.
type BpmnInput struct {
	TaskType            *string `json:"task_type,omitempty" jsonschema:"BPTask subtype; \"none\" clears (see vp://guides/bpmn)."`
	SubProcessType      *string `json:"sub_process_type,omitempty" jsonschema:"BPSubProcess subtype; \"none\" clears (see vp://guides/bpmn)."`
	LoopType            *string `json:"loop_type,omitempty" jsonschema:"none, standard, mi_parallel, or mi_sequential."`
	AdHoc               *bool   `json:"ad_hoc,omitempty" jsonschema:"BPSubProcess ad-hoc marker."`
	TriggeredByEvent    *bool   `json:"triggered_by_event,omitempty" jsonschema:"BPSubProcess event-triggered flag."`
	IsTransaction       *bool   `json:"is_transaction,omitempty" jsonschema:"BPSubProcess transaction flag."`
	IsForCompensation   *bool   `json:"is_for_compensation,omitempty" jsonschema:"BPTask/BPSubProcess compensation marker."`
	EventTrigger        *string `json:"event_trigger,omitempty" jsonschema:"Event trigger; \"none\" clears (matrix: vp://guides/bpmn)."`
	Interrupting        *bool   `json:"interrupting,omitempty" jsonschema:"Start/Intermediate Event interrupting flag (vp://guides/bpmn)."`
	Throwing            *bool   `json:"throwing,omitempty" jsonschema:"Intermediate Event throwing flag (vp://guides/bpmn)."`
	AttachedToID        *string `json:"attached_to_id,omitempty" jsonschema:"Boundary Event host activity ID; \"\" detaches (vp://guides/bpmn)."`
	GatewayType         *string `json:"gateway_type,omitempty" jsonschema:"BPGateway type; \"none\" clears (vp://guides/bpmn)."`
	GatewayDirection    *string `json:"gateway_direction,omitempty" jsonschema:"unspecified, converging, diverging, or mixed."`
	ConditionType       *string `json:"condition_type,omitempty" jsonschema:"SequenceFlow: none, expression, default, or timeout."`
	ConditionExpression *string `json:"condition_expression,omitempty" jsonschema:"SequenceFlow expression; \"\" clears."`
	IsDefault           *bool   `json:"is_default,omitempty" jsonschema:"SequenceFlow default flow flag."`
	MessageName         *string `json:"message_name,omitempty" jsonschema:"MessageFlow IBPMessage name; \"\" deletes message."`
}

// ActivityInput defines UML Activity Diagram flow and partition properties for vp_create_element, vp_create_relationship, and vp_update_element.
type ActivityInput struct {
	Guard        *string `json:"guard,omitempty" jsonschema:"ControlFlow/ObjectFlow guard; \"\" clears."`
	RepresentsID *string `json:"represents_id,omitempty" jsonschema:"ActivityPartition represented element ID; \"\" clears."`
}

// StateMachineInput defines UML State Machine properties for State (entry, do_activity, exit) and Transition (trigger, guard, effect, kind).
type StateMachineInput struct {
	Entry      *string `json:"entry,omitempty" jsonschema:"State entry behavior; \"\" deletes."`
	DoActivity *string `json:"do_activity,omitempty" jsonschema:"State doActivity behavior; \"\" deletes."`
	Exit       *string `json:"exit,omitempty" jsonschema:"State exit behavior; \"\" deletes."`
	Trigger    *string `json:"trigger,omitempty" jsonschema:"Transition trigger; \"\" deletes."`
	Guard      *string `json:"guard,omitempty" jsonschema:"Transition guard; \"\" deletes."`
	Effect     *string `json:"effect,omitempty" jsonschema:"Transition effect; \"\" deletes."`
	Kind       *string `json:"kind,omitempty" jsonschema:"Transition kind: external, internal, or local."`
}

// ComponentInput defines UML Component and Port properties for vp_create_element and vp_update_element.
type ComponentInput struct {
	TypeID                 *string `json:"type_id,omitempty" jsonschema:"Port classifier ID (excl. type, supports $ref); \"\" clears."`
	Type                   *string `json:"type,omitempty" jsonschema:"Port textual type (excl. type_id); \"\" clears."`
	IsService              *bool   `json:"is_service,omitempty" jsonschema:"Port isService flag."`
	IsBehavior             *bool   `json:"is_behavior,omitempty" jsonschema:"Port isBehavior flag."`
	IsConjugated           *bool   `json:"is_conjugated,omitempty" jsonschema:"Port isConjugated flag."`
	Multiplicity           *string `json:"multiplicity,omitempty" jsonschema:"Port multiplicity; \"\" clears."`
	Visibility             *string `json:"visibility,omitempty" jsonschema:"Port visibility; \"\" clears."`
	IndirectlyInstantiated *bool   `json:"indirectly_instantiated,omitempty" jsonschema:"Component indirectlyInstantiated flag."`
}

// DeploymentInput defines UML Deployment properties for Node, Artifact, and DeploymentSpecification.
type DeploymentInput struct {
	IsActive           *bool   `json:"is_active,omitempty" jsonschema:"Node active flag."`
	FileName           *string `json:"file_name,omitempty" jsonschema:"Artifact or DeploymentSpecification file name."`
	DeploymentLocation *string `json:"deployment_location,omitempty" jsonschema:"DeploymentSpecification deployment path."`
	ExecutionLocation  *string `json:"execution_location,omitempty" jsonschema:"DeploymentSpecification execution path."`
}

// RequirementInput defines SysML/VP Requirement properties for vp_create_element and vp_update_element.
type RequirementInput struct {
	RequirementID *string `json:"requirement_id,omitempty" jsonschema:"Requirement ID (e.g. REQ-001); \"\" clears."`
	Text          *string `json:"text,omitempty" jsonschema:"Specification text; \"\" clears."`
	Source        *string `json:"source,omitempty" jsonschema:"Requirement source; \"\" clears."`
	Kind          *string `json:"kind,omitempty" jsonschema:"Category (e.g. Functional); \"\" clears."`
	VerifyMethod  *string `json:"verify_method,omitempty" jsonschema:"Verification method (e.g. Test); \"\" clears."`
	Risk          *string `json:"risk,omitempty" jsonschema:"Risk level (e.g. High, Low); \"\" clears."`
}

// TestCaseStepInput defines an ordered step (with optional recursive sub-steps) on a TestCase.
// Nested sub-steps use []map[string]any to keep MCP JSON Schema generation acyclic while supporting
// arbitrary nesting of {name?, procedure?, expected_results?, steps?}.
type TestCaseStepInput struct {
	Name            *string          `json:"name,omitempty" jsonschema:"Step name."`
	Procedure       *string          `json:"procedure,omitempty" jsonschema:"Step procedure."`
	ExpectedResults *string          `json:"expected_results,omitempty" jsonschema:"Expected outcome."`
	Steps           []map[string]any `json:"steps,omitempty" jsonschema:"Nested sub-steps (see vp://guides/requirements)."`
}

// TestCaseInput defines TestCase ordered steps for vp_create_element and vp_update_element.
type TestCaseInput struct {
	Steps *[]TestCaseStepInput `json:"steps,omitempty" jsonschema:"Ordered steps (omit to keep, [] clears; vp://guides/requirements)."`
}

// UpdateElementInput defines the parameters for the vp_update_element tool.
type UpdateElementInput struct {
	ElementID          string             `json:"element_id" jsonschema:"ID of the model element to update."`
	Name               *string            `json:"name,omitempty" jsonschema:"New name."`
	Documentation      *string            `json:"documentation,omitempty" jsonschema:"New documentation; \"\" clears."`
	AddStereotypes     []string           `json:"add_stereotypes,omitempty" jsonschema:"Stereotypes to add."`
	RemoveStereotypes  []string           `json:"remove_stereotypes,omitempty" jsonschema:"Stereotypes to remove."`
	SetTaggedValues    map[string]string  `json:"set_tagged_values,omitempty" jsonschema:"Tagged values to set."`
	RemoveTaggedValues []string           `json:"remove_tagged_values,omitempty" jsonschema:"Tagged value names to remove."`
	Attribute          *AttributeInput    `json:"attribute,omitempty" jsonschema:"Attribute properties (vp://guides/uml)."`
	Operation          *OperationInput    `json:"operation,omitempty" jsonschema:"Operation properties (vp://guides/uml)."`
	BaseClassifierID   *string            `json:"base_classifier_id,omitempty" jsonschema:"InteractionLifeLine classifier ID; \"\" detaches."`
	Bpmn               *BpmnInput         `json:"bpmn,omitempty" jsonschema:"BPMN 2.0 properties (vp://guides/bpmn)."`
	Activity           *ActivityInput     `json:"activity,omitempty" jsonschema:"Activity properties (vp://guides/uml)."`
	StateMachine       *StateMachineInput `json:"state_machine,omitempty" jsonschema:"State Machine properties (vp://guides/uml)."`
	Component          *ComponentInput    `json:"component,omitempty" jsonschema:"Component/Port properties (vp://guides/uml)."`
	Deployment         *DeploymentInput   `json:"deployment,omitempty" jsonschema:"Deployment properties (vp://guides/uml)."`
	Requirement        *RequirementInput  `json:"requirement,omitempty" jsonschema:"Requirement properties (vp://guides/requirements)."`
	TestCase           *TestCaseInput     `json:"test_case,omitempty" jsonschema:"TestCase steps (vp://guides/requirements)."`
}

// CreateElementInput defines the parameters for the vp_create_element tool.
type CreateElementInput struct {
	ModelType        string             `json:"model_type" jsonschema:"Element type (e.g. Class, Node, Requirement, TestCase, State, Action, BPTask; full list: vp://guides/uml, vp://guides/bpmn, vp://guides/requirements)."`
	Name             string             `json:"name,omitempty" jsonschema:"Optional element name."`
	ParentID         string             `json:"parent_id,omitempty" jsonschema:"Optional parent container ID (required for Attribute, Operation, BPLane; Requirement nesting; see vp://guides/*)."`
	Documentation    string             `json:"documentation,omitempty" jsonschema:"Optional documentation text."`
	Stereotypes      []string           `json:"stereotypes,omitempty" jsonschema:"Optional stereotypes (e.g. [\"device\"] or [\"executionEnvironment\"] on Node)."`
	Attribute        *AttributeInput    `json:"attribute,omitempty" jsonschema:"Attribute properties (vp://guides/uml)."`
	Operation        *OperationInput    `json:"operation,omitempty" jsonschema:"Operation properties (vp://guides/uml)."`
	BaseClassifierID string             `json:"base_classifier_id,omitempty" jsonschema:"InteractionLifeLine classifier ID."`
	Bpmn             *BpmnInput         `json:"bpmn,omitempty" jsonschema:"BPMN 2.0 properties (vp://guides/bpmn)."`
	Activity         *ActivityInput     `json:"activity,omitempty" jsonschema:"Activity properties (vp://guides/uml)."`
	StateMachine     *StateMachineInput `json:"state_machine,omitempty" jsonschema:"State Machine properties (vp://guides/uml)."`
	Component        *ComponentInput    `json:"component,omitempty" jsonschema:"Component/Port properties (vp://guides/uml)."`
	Deployment       *DeploymentInput   `json:"deployment,omitempty" jsonschema:"Deployment properties (vp://guides/uml)."`
	Requirement      *RequirementInput  `json:"requirement,omitempty" jsonschema:"Requirement properties (vp://guides/requirements)."`
	TestCase         *TestCaseInput     `json:"test_case,omitempty" jsonschema:"TestCase steps (vp://guides/requirements)."`
}

// AddNodeToDiagramInput defines the parameters for the vp_add_node_to_diagram tool.
type AddNodeToDiagramInput struct {
	DiagramID              string `json:"diagram_id" jsonschema:"ID of the target diagram."`
	ModelElementID         string `json:"model_element_id" jsonschema:"ID of the existing model element to place on the diagram."`
	X                      *int   `json:"x,omitempty" jsonschema:"Optional X coordinate for the diagram shape."`
	Y                      *int   `json:"y,omitempty" jsonschema:"Optional Y coordinate for the diagram shape."`
	Width                  *int   `json:"width,omitempty" jsonschema:"Optional width for the diagram shape."`
	Height                 *int   `json:"height,omitempty" jsonschema:"Optional height for the diagram shape."`
	ParentDiagramElementID string `json:"parent_diagram_element_id,omitempty" jsonschema:"Optional container or Boundary Event host shape ID (vp://guides/batch-and-layout)."`
	Collapsed              *bool  `json:"collapsed,omitempty" jsonschema:"Optional BPSubProcess collapsed view state."`
	BlackBox               *bool  `json:"black_box,omitempty" jsonschema:"Optional BPPool black-box view state."`
}

// CreateRelationshipInput defines the parameters for the vp_create_relationship tool.
type CreateRelationshipInput struct {
	RelationshipType string             `json:"relationship_type" jsonschema:"Relationship type (e.g. Association, Realization, Deployment, Manifestation, RequirementDerive, Satisfy, Verify, RQTrace, BPSequenceFlow; full list: vp://guides/*)."`
	FromID           string             `json:"from_id" jsonschema:"ID of the source model element."`
	ToID             string             `json:"to_id" jsonschema:"ID of the target model element."`
	Name             string             `json:"name,omitempty" jsonschema:"Optional name/label for the relationship."`
	Documentation    string             `json:"documentation,omitempty" jsonschema:"Optional documentation text for the relationship."`
	Stereotypes      []string           `json:"stereotypes,omitempty" jsonschema:"Optional list of stereotypes to apply to the relationship."`
	DiagramID        string             `json:"diagram_id,omitempty" jsonschema:"Optional diagram ID on which to also create a visual connector."`
	FromShapeID      string             `json:"from_shape_id,omitempty" jsonschema:"Optional source shape ID when drawing on diagram_id."`
	ToShapeID        string             `json:"to_shape_id,omitempty" jsonschema:"Optional target shape ID when drawing on diagram_id."`
	MessageKind      string             `json:"message_kind,omitempty" jsonschema:"Message kind: synch, asynch, reply, create, destroy, or send."`
	OperationID      string             `json:"operation_id,omitempty" jsonschema:"Operation ID bound to a Message (synch/asynch)."`
	Guard            string             `json:"guard,omitempty" jsonschema:"Guard expression (Message, ControlFlow, ObjectFlow, Transition)."`
	MessageY         *int               `json:"message_y,omitempty" jsonschema:"Optional vertical Y for Message on InteractionDiagram (default: auto-stacked)."`
	Bpmn             *BpmnInput         `json:"bpmn,omitempty" jsonschema:"BPMN 2.0 flow properties (vp://guides/bpmn)."`
	Activity         *ActivityInput     `json:"activity,omitempty" jsonschema:"Activity flow properties (vp://guides/uml)."`
	StateMachine     *StateMachineInput `json:"state_machine,omitempty" jsonschema:"State Machine Transition properties (vp://guides/uml)."`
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

// DeleteDiagramInput defines the parameters for the vp_delete_diagram tool.
type DeleteDiagramInput struct {
	DiagramID string `json:"diagram_id" jsonschema:"ID of the diagram to permanently delete."`
	Confirm   bool   `json:"confirm,omitempty" jsonschema:"Must be set to true to confirm permanent diagram deletion (default: false)."`
}

// ExportDiagramImageInput defines the parameters for the vp_export_diagram_image tool.
type ExportDiagramImageInput struct {
	DiagramID string   `json:"diagram_id" jsonschema:"ID of the diagram to export (obtained from vp_list_diagrams or vp_get_active_diagram)."`
	Format    string   `json:"format,omitempty" jsonschema:"Output format: 'png' (default, returned as an inline image) or 'svg' (returned as SVG markup text)."`
	Scale     *float64 `json:"scale,omitempty" jsonschema:"Optional rendering scale factor between 0.25 and 4.0 (default: 1.0)."`
}

// ValidateDiagramInput defines the parameters for the vp_validate_diagram tool.
type ValidateDiagramInput struct {
	DiagramID   string `json:"diagram_id" jsonschema:"Target diagram ID to validate (obtained from vp_list_diagrams or vp_get_active_diagram)."`
	MinSeverity string `json:"min_severity,omitempty" jsonschema:"Optional minimum violation severity to include in violations: 'error', 'warning', or 'info' (default: 'info')."`
}

// CreateDiagramInput defines the parameters for the vp_create_diagram tool.
type CreateDiagramInput struct {
	DiagramType   string `json:"diagram_type" jsonschema:"Visual Paradigm diagram type (e.g. ClassDiagram, SequenceDiagram, UseCaseDiagram, ComponentDiagram, ActivityDiagram, StateMachineDiagram, StateDiagram, BusinessProcessDiagram, DeploymentDiagram, RequirementDiagram, PackageDiagram)."`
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
	DiagramElementID       string  `json:"diagram_element_id" jsonschema:"ID of the diagram element (shape) to move, resize, reparent, or update view state on."`
	X                      *int    `json:"x,omitempty" jsonschema:"Optional new X coordinate for the shape."`
	Y                      *int    `json:"y,omitempty" jsonschema:"Optional new Y coordinate for the shape."`
	Width                  *int    `json:"width,omitempty" jsonschema:"Optional new width for the shape."`
	Height                 *int    `json:"height,omitempty" jsonschema:"Optional new height for the shape."`
	ParentDiagramElementID *string `json:"parent_diagram_element_id,omitempty" jsonschema:"Optional parent container shape ID. Omit to leave parent unchanged, pass empty string \"\" to detach to the diagram root, or pass a container shape ID to reparent inside that container."`
	Collapsed              *bool   `json:"collapsed,omitempty" jsonschema:"Optional BPMN SubProcess collapsed presentation state (valid only for BPSubProcess shapes)."`
	BlackBox               *bool   `json:"black_box,omitempty" jsonschema:"Optional BPMN Pool black-box presentation state (valid only for BPPool shapes)."`
}

// LayoutDiagramInput defines the parameters for the vp_layout_diagram tool.
type LayoutDiagramInput struct {
	DiagramID   string `json:"diagram_id" jsonschema:"ID of the diagram to automatically arrange."`
	LayoutType  string `json:"layout_type,omitempty" jsonschema:"Optional layout algorithm (auto, hierarchical, orthogonal, organic, circular, tree, compact, balloon_tree, compact_tree, directed_tree, hv_tree, smart_organic). Uses auto when omitted."`
	Orientation string `json:"orientation,omitempty" jsonschema:"Optional layout orientation (top_to_bottom, bottom_to_top, left_to_right, right_to_left; supported by hierarchical and directed_tree). Uses the bridge default when omitted."`
}

// ListPackagesInput defines the parameters for the vp_list_packages tool.
type ListPackagesInput struct {
	RootElementID string `json:"root_element_id,omitempty" jsonschema:"Optional root container element ID to scope package traversal (defaults to project root)."`
	MaxDepth      int    `json:"max_depth,omitempty" jsonschema:"Maximum package nesting depth to traverse (1-20, default: 5)."`
}

// GetModelTreeInput defines the parameters for the vp_get_model_tree tool.
type GetModelTreeInput struct {
	RootElementID  string   `json:"root_element_id,omitempty" jsonschema:"Optional root element ID to scope traversal (defaults to project root)."`
	MaxDepth       int      `json:"max_depth,omitempty" jsonschema:"Maximum tree depth to traverse (1-10, default: 3)."`
	Types          []string `json:"types,omitempty" jsonschema:"Optional list of exact Visual Paradigm model types to filter by (ancestor containers leading to matching descendants are preserved with matches_filter=false)."`
	OffDiagramOnly bool     `json:"off_diagram_only,omitempty" jsonschema:"When true, return only elements with diagram_view_count == 0 plus ancestor containers needed for tree context (default: false)."`
	MaxNodes       int      `json:"max_nodes,omitempty" jsonschema:"Hard cap on total returned nodes (1-2000, default: 500)."`
}

// FindOrphanElementsInput defines the parameters for the vp_find_orphan_elements tool.
type FindOrphanElementsInput struct {
	RootElementID     string   `json:"root_element_id,omitempty" jsonschema:"Optional root element ID to restrict the audit scan to a subtree."`
	Types             []string `json:"types,omitempty" jsonschema:"Optional list of exact Visual Paradigm model types to restrict the scan to."`
	IncludeDuplicates *bool    `json:"include_duplicates,omitempty" jsonschema:"Include duplicate element name groups in the audit report (default: true)."`
	DuplicateScope    string   `json:"duplicate_scope,omitempty" jsonschema:"Duplicate grouping scope: 'same_package' (default) or 'global'."`
}

// GetTraceabilityInput defines the parameters for the vp_get_traceability tool.
type GetTraceabilityInput struct {
	ElementID string   `json:"element_id" jsonschema:"Root model element ID to start traceability traversal from."`
	Direction string   `json:"direction,omitempty" jsonschema:"Traversal direction: 'upstream' (links where element is target), 'downstream' (links where element is source), or 'both' (default)."`
	MaxDepth  int      `json:"max_depth,omitempty" jsonschema:"Maximum traversal depth in hops (1-5, default: 1)."`
	LinkKinds []string `json:"link_kinds,omitempty" jsonschema:"Optional subset of link kinds to traverse: 'transit' (VP Model Transitor), 'trace' (UML <<trace>> and RQTrace relationships), and/or 'requirement' (RequirementDerive, RQRefine, Satisfy, Verify, SysMLCopy, and TestCase.getModel links). Defaults to all three."`
	MaxNodes  int      `json:"max_nodes,omitempty" jsonschema:"Hard cap on total returned nodes (1-1000, default: 200)."`
}

// CreateTraceabilityLinkInput defines the parameters for the vp_create_traceability_link tool.
type CreateTraceabilityLinkInput struct {
	SourceID      string `json:"source_id" jsonschema:"Upstream source model element ID."`
	TargetID      string `json:"target_id" jsonschema:"Downstream target model element ID."`
	Kind          string `json:"kind" jsonschema:"Traceability link kind: 'transit' (VP Model Transitor) or 'trace' (UML <<trace>> dependency relationship)."`
	Name          string `json:"name,omitempty" jsonschema:"Optional link name (supported for 'trace'; rejected with 400 for 'transit')."`
	Documentation string `json:"documentation,omitempty" jsonschema:"Optional link documentation (supported for 'trace'; rejected with 400 for 'transit')."`
}

// DeleteTraceabilityLinkInput defines the parameters for the vp_delete_traceability_link tool.
type DeleteTraceabilityLinkInput struct {
	SourceID       string `json:"source_id" jsonschema:"Upstream source model element ID."`
	TargetID       string `json:"target_id" jsonschema:"Downstream target model element ID."`
	Kind           string `json:"kind" jsonschema:"Traceability link kind to remove: 'transit' or 'trace'."`
	RelationshipID string `json:"relationship_id,omitempty" jsonschema:"Optional relationship ID to disambiguate when multiple 'trace' links exist between the same pair (rejected with 400 for 'transit')."`
}

// BatchOperationInput defines a single constructive step inside vp_batch_mutate.
type BatchOperationInput struct {
	Op     string         `json:"op" jsonschema:"Constructive op: create_diagram, create_element, update_element, add_node_to_diagram, update_diagram_element, create_relationship, create_combined_fragment, link_subdiagram, create_traceability_link, or layout_diagram."`
	Alias  string         `json:"alias,omitempty" jsonschema:"Optional unique alias for later \"$ref:<alias>\" references (vp://guides/batch-and-layout)."`
	Params map[string]any `json:"params" jsonschema:"Snake_case params matching the single tool (supports \"$ref:<alias>\" in ID fields)."`
}

// BatchMutateInput defines the parameters for the vp_batch_mutate tool.
type BatchMutateInput struct {
	DryRun     bool                  `json:"dry_run,omitempty" jsonschema:"Validate without mutating (default: false)."`
	Operations []BatchOperationInput `json:"operations" jsonschema:"Ordered list of 1-100 constructive operations."`
}

const (
	serverWriteInstructions = "Prefer vp_batch_mutate when creating or updating more than 2 elements/links. "
	serverBaseInstructions  = "Read vp://guides/* resources (bpmn, uml, requirements, batch-and-layout) for detailed notation rules and examples. " +
		"On InteractionDiagram, Activation nodes are diagram-level shapes only (not repository model elements); calling vp_get_element on an Activation returns 404."
)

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

	instructions := serverBaseInstructions
	if !opt.ReadOnly {
		instructions = serverWriteInstructions + serverBaseInstructions
	}

	server := mcp.NewServer(&mcp.Implementation{
		Name:    "vp-mcp-bridge",
		Version: version,
	}, &mcp.ServerOptions{
		Instructions: instructions,
	})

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
		Name:        "vp_get_project_info",
		Description: "Inspect metadata of the currently open Visual Paradigm project: project name, backing file status (basename only), dirty/unsaved state, diagram count and counts by type, total model element count, and optional Visual Paradigm edition.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, _ struct{}) (*mcp.CallToolResult, *vpclient.ProjectInfo, error) {
		info, err := client.GetProjectInfo(ctx)
		if err != nil {
			return nil, nil, err
		}
		return nil, info, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_list_packages",
		Description: "Return a fast structural hierarchy of container elements (Package, Model, Subsystem) in the Visual Paradigm repository to orient navigation in large projects.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in ListPackagesInput) (*mcp.CallToolResult, any, error) {
		res, err := client.ListPackages(ctx, vpclient.ListPackagesOptions{
			RootElementID: in.RootElementID,
			MaxDepth:      in.MaxDepth,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_get_model_tree",
		Description: "Traverse the hierarchical Visual Paradigm model repository tree, explicitly including off-diagram elements. Supports depth and node caps, model type filtering, and off_diagram_only mode.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in GetModelTreeInput) (*mcp.CallToolResult, any, error) {
		res, err := client.GetModelTree(ctx, vpclient.GetModelTreeOptions{
			RootElementID:  in.RootElementID,
			MaxDepth:       in.MaxDepth,
			Types:          in.Types,
			OffDiagramOnly: in.OffDiagramOnly,
			MaxNodes:       in.MaxNodes,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_find_orphan_elements",
		Description: "Audit Visual Paradigm repository hygiene by finding model elements with zero diagram views (excluding structural sub-elements, metadata, relationships, and containers) and duplicate element names within the same package or globally.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in FindOrphanElementsInput) (*mcp.CallToolResult, *vpclient.OrphanAuditResult, error) {
		res, err := client.FindOrphanElements(ctx, vpclient.FindOrphanElementsOptions{
			RootElementID:     in.RootElementID,
			Types:             in.Types,
			IncludeDuplicates: in.IncludeDuplicates,
			DuplicateScope:    in.DuplicateScope,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_get_traceability",
		Description: "Traverse upstream and/or downstream traceability links ('transit' via Visual Paradigm Model Transitor, 'trace' via UML <<trace>> / RQTrace relationships, and 'requirement' via RequirementDerive, RQRefine, Satisfy, Verify, SysMLCopy, and TestCase.getModel links) from a root model element up to max_depth hops with cycle protection. Returns a flat graph of nodes and links.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in GetTraceabilityInput) (*mcp.CallToolResult, *vpclient.TraceabilityGraph, error) {
		res, err := client.GetTraceability(ctx, in.ElementID, vpclient.GetTraceabilityOptions{
			Direction: in.Direction,
			MaxDepth:  in.MaxDepth,
			LinkKinds: in.LinkKinds,
			MaxNodes:  in.MaxNodes,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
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
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of the currently open/active diagram in Visual Paradigm. Start here for the current diagram. InteractionDiagram edges are sorted chronologically top-to-bottom; nodes/edges include context-scoped notation metadata (BPMN, Activity, StateMachine, Component, Deployment, Requirement/TestCase). Keep include_bounds and include_docs false (default) to save context.",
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
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of a diagram by ID. InteractionDiagram edges are sorted chronologically top-to-bottom; Activation nodes are diagram-level shapes only (not repository model elements, so vp_get_element returns 404). Nodes/edges include context-scoped notation metadata (BPMN, Activity, StateMachine, Component, Deployment, Requirement/TestCase). Keep include_bounds and include_docs false (default) to save context.",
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
		Description: "Read full details of a model element by ID, including semantic UML/BPMN/Requirement/TestCase metadata, optional 1-hop traceability summary, and (by default) children, relationships, where-used diagrams, sub-diagrams, tagged values, and use case scenarios. Use for impact analysis and drill-down into sub-diagrams. Note: InteractionDiagram Activation nodes are diagram-level shapes only (not repository model elements) and return 404 here.",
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

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_validate_diagram",
		Description: "Run deterministic UML and BPMN 2.0 notation and structural validation on a Visual Paradigm diagram, returning violations with rule ID, severity, rationale, and remediation suggestion.",
		Annotations: readOnly,
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in ValidateDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramValidationResult, error) {
		if strings.TrimSpace(in.DiagramID) == "" {
			return nil, nil, fmt.Errorf("diagram_id must not be empty")
		}
		minSev := strings.ToLower(strings.TrimSpace(in.MinSeverity))
		if minSev == "" {
			minSev = "info"
		}
		if minSev != "error" && minSev != "warning" && minSev != "info" {
			return nil, nil, fmt.Errorf("invalid min_severity %q: must be one of \"error\", \"warning\", or \"info\"", in.MinSeverity)
		}

		res, err := client.ValidateDiagram(ctx, in.DiagramID, minSev)
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	registerResources(server, client)
	registerPrompts(server)

	if !opt.ReadOnly {
		registerWriteTools(server, client)
	}

	return server
}

func registerWriteTools(server *mcp.Server, client *vpclient.Client) {
	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_update_element",
		Description: "Partially update a model element's name, documentation (\"\" clears), stereotypes, tagged values, base_classifier_id, or notation sub-object (attribute, operation, bpmn, activity, state_machine, component, deployment, requirement, test_case). Pass \"none\", false, or \"\" for orphan-free clearing; diagram view states (collapsed, black_box) use vp_update_diagram_element. Guides: vp://guides/bpmn, vp://guides/uml, vp://guides/requirements.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in UpdateElementInput) (*mcp.CallToolResult, any, error) {
		tcSpec, err := toTestCaseSpec(in.TestCase)
		if err != nil {
			return nil, nil, err
		}
		elem, err := client.UpdateElement(ctx, in.ElementID, vpclient.UpdateElementRequest{
			Name:               in.Name,
			Documentation:      in.Documentation,
			AddStereotypes:     in.AddStereotypes,
			RemoveStereotypes:  in.RemoveStereotypes,
			SetTaggedValues:    in.SetTaggedValues,
			RemoveTaggedValues: in.RemoveTaggedValues,
			Attribute:          toAttributeSpec(in.Attribute),
			Operation:          toOperationSpec(in.Operation),
			BaseClassifierID:   in.BaseClassifierID,
			Bpmn:               toBpmnSpec(in.Bpmn),
			Activity:           toActivitySpec(in.Activity),
			StateMachine:       toStateMachineSpec(in.StateMachine),
			Component:          toComponentSpec(in.Component),
			Deployment:         toDeploymentSpec(in.Deployment),
			Requirement:        toRequirementSpec(in.Requirement),
			TestCase:           tcSpec,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, elem, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_element",
		Description: "Prefer vp_batch_mutate when creating or updating more than 2 elements/links. Create a model element (UML, Activity, State Machine, Component/Port, Deployment Node/Artifact/DeploymentSpecification, Requirement, TestCase, or BPMN 2.0). Key VP 18.1 rules: model devices/execution environments as Node with stereotypes [\"device\"] or [\"executionEnvironment\"]; connect TestCase -> Requirement via Verify. Guides: vp://guides/uml, vp://guides/bpmn, vp://guides/requirements, vp://guides/batch-and-layout.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateElementInput) (*mcp.CallToolResult, any, error) {
		tcSpec, err := toTestCaseSpec(in.TestCase)
		if err != nil {
			return nil, nil, err
		}
		elem, err := client.CreateElement(ctx, vpclient.CreateElementRequest{
			ModelType:        in.ModelType,
			Name:             in.Name,
			ParentID:         in.ParentID,
			Documentation:    in.Documentation,
			Stereotypes:      in.Stereotypes,
			Attribute:        toAttributeSpec(in.Attribute),
			Operation:        toOperationSpec(in.Operation),
			BaseClassifierID: in.BaseClassifierID,
			Bpmn:             toBpmnSpec(in.Bpmn),
			Activity:         toActivitySpec(in.Activity),
			StateMachine:     toStateMachineSpec(in.StateMachine),
			Component:        toComponentSpec(in.Component),
			Deployment:       toDeploymentSpec(in.Deployment),
			Requirement:      toRequirementSpec(in.Requirement),
			TestCase:         tcSpec,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, elem, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_add_node_to_diagram",
		Description: "Prefer vp_batch_mutate when creating or updating more than 2 elements/links. Place an existing model element as a shape on a diagram with optional bounds, container/host attachment (parent_diagram_element_id), and BPMN view states (collapsed, black_box). Guide: vp://guides/batch-and-layout.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in AddNodeToDiagramInput) (*mcp.CallToolResult, *vpclient.Node, error) {
		node, err := client.AddNodeToDiagram(ctx, in.DiagramID, vpclient.AddDiagramNodeRequest{
			ModelElementID:         in.ModelElementID,
			X:                      in.X,
			Y:                      in.Y,
			Width:                  in.Width,
			Height:                 in.Height,
			ParentDiagramElementID: in.ParentDiagramElementID,
			Collapsed:              in.Collapsed,
			BlackBox:               in.BlackBox,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, node, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_relationship",
		Description: "Prefer vp_batch_mutate when creating or updating more than 2 elements/links. Create a model relationship and optional diagram connector. Key VP 18.1 rules: Association covers Node communication paths; Deployment is Node -> Artifact; Manifestation adds \"manifest\"; Requirements directions: RequirementDerive (Requirement -> Requirement), RQRefine (UseCase -> Requirement), RQTrace (Class -> Requirement; reversed returns 409), Satisfy (Component -> Requirement), Verify (TestCase -> Requirement), SysMLCopy. Guides: vp://guides/uml, vp://guides/bpmn, vp://guides/requirements, vp://guides/batch-and-layout.",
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
			MessageKind:      in.MessageKind,
			OperationID:      in.OperationID,
			Guard:            in.Guard,
			MessageY:         in.MessageY,
			Bpmn:             toBpmnSpec(in.Bpmn),
			Activity:         toActivitySpec(in.Activity),
			StateMachine:     toStateMachineSpec(in.StateMachine),
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, rel, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_combined_fragment",
		Description: "Create a UML CombinedFragment (e.g. alt, opt, loop, par, break) with one or more guarded interaction operands directly on a SequenceDiagram, optionally specifying bounds and covered lifelines.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateCombinedFragmentInput) (*mcp.CallToolResult, *vpclient.CreatedCombinedFragment, error) {
		res, err := client.CreateCombinedFragment(ctx, vpclient.CreateCombinedFragmentRequest{
			DiagramID:          in.DiagramID,
			Name:               in.Name,
			Operator:           in.Operator,
			Operands:           toCombinedFragmentOperandSpecs(in.Operands),
			X:                  in.X,
			Y:                  in.Y,
			Width:              in.Width,
			Height:             in.Height,
			CoveredLifelineIDs: in.CoveredLifelineIDs,
			Documentation:      in.Documentation,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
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
		Name:        "vp_delete_diagram",
		Description: "Permanently delete a diagram (requires confirm=true). Structural/behavioral diagrams (Class, BPMN, Use Case) keep model elements in the repository — run vp_find_orphan_elements to clean up orphans. InteractionDiagram (Sequence) automatically removes local sequence elements (IFrame, lifelines, fragments, messages) while preserving base classifiers.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(true),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in DeleteDiagramInput) (*mcp.CallToolResult, *vpclient.DiagramDeletion, error) {
		res, err := client.DeleteDiagram(ctx, in.DiagramID, in.Confirm)
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_diagram",
		Description: "Prefer vp_batch_mutate when creating or updating more than 2 elements/links. Create a new empty diagram of a specified type in the active Visual Paradigm project. Use before populating a view or attaching via vp_link_subdiagram. Guide: vp://guides/batch-and-layout.",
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
		Description: "Move, resize, reparent, or toggle BPMN view states (collapsed for BPSubProcess, black_box for BPPool) on a visual shape in a Visual Paradigm diagram. Use to adjust coordinates/dimensions, nest a shape inside a container (such as a Pool, Lane, SubProcess, Package, or Component), or detach a shape back to the diagram root by passing parent_diagram_element_id=\"\".",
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
			Collapsed:              in.Collapsed,
			BlackBox:               in.BlackBox,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_layout_diagram",
		Description: "Automatically arrange shapes and connectors on a Visual Paradigm diagram using a layout algorithm and optional orientation. Use after adding or modifying multiple diagram nodes to eliminate overlaps and improve readability. Safe on newly created diagrams; do NOT run on pre-existing human-curated diagrams without explicit user confirmation, because it repositions manual layouts.",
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

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_save_project",
		Description: "Explicitly save the currently open Visual Paradigm project in place to its existing .vpp file. Fails cleanly without opening a dialog if the project has no backing file.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, _ struct{}) (*mcp.CallToolResult, *vpclient.ProjectSaveResult, error) {
		res, err := client.SaveProject(ctx)
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_create_traceability_link",
		Description: "Create a 'transit' (Visual Paradigm Model Transitor) or 'trace' (UML <<trace>> dependency relationship) traceability link from source_id (upstream) to target_id (downstream). Idempotent when an equivalent link already exists.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in CreateTraceabilityLinkInput) (*mcp.CallToolResult, *vpclient.CreateTraceabilityLinkResult, error) {
		res, err := client.CreateTraceabilityLink(ctx, vpclient.CreateTraceabilityLinkRequest{
			SourceID:      in.SourceID,
			TargetID:      in.TargetID,
			Kind:          in.Kind,
			Name:          in.Name,
			Documentation: in.Documentation,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_delete_traceability_link",
		Description: "Remove an existing 'transit' or 'trace' traceability link between source_id and target_id without deleting either endpoint model element. Optional relationship_id disambiguates multiple 'trace' links.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  true,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in DeleteTraceabilityLinkInput) (*mcp.CallToolResult, *vpclient.DeleteTraceabilityLinkResult, error) {
		res, err := client.DeleteTraceabilityLink(ctx, vpclient.DeleteTraceabilityLinkRequest{
			SourceID:       in.SourceID,
			TargetID:       in.TargetID,
			Kind:           in.Kind,
			RelationshipID: in.RelationshipID,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})

	mcp.AddTool(server, &mcp.Tool{
		Name:        "vp_batch_mutate",
		Description: "Validate upfront (dry_run=true) and execute 1-100 constructive modeling ops in a single Swing EDT pass with $ref:<alias> substitution and reverse-order compensation on failure. Destructive ops and save_project are rejected. Guide: vp://guides/batch-and-layout.",
		Annotations: &mcp.ToolAnnotations{
			ReadOnlyHint:    false,
			DestructiveHint: boolPtr(false),
			IdempotentHint:  false,
		},
	}, func(ctx context.Context, _ *mcp.CallToolRequest, in BatchMutateInput) (*mcp.CallToolResult, *vpclient.BatchMutateResult, error) {
		ops := make([]vpclient.BatchOperation, len(in.Operations))
		for i, op := range in.Operations {
			ops[i] = vpclient.BatchOperation{
				Op:     op.Op,
				Alias:  op.Alias,
				Params: op.Params,
			}
		}
		res, err := client.BatchMutate(ctx, vpclient.BatchMutateRequest{
			DryRun:     in.DryRun,
			Operations: ops,
		})
		if err != nil {
			return nil, nil, err
		}
		return nil, res, nil
	})
}

func toAttributeSpec(in *AttributeInput) *vpclient.AttributeSpec {
	if in == nil {
		return nil
	}
	return &vpclient.AttributeSpec{
		Visibility:   in.Visibility,
		Type:         in.Type,
		TypeID:       in.TypeID,
		Multiplicity: in.Multiplicity,
		InitialValue: in.InitialValue,
		IsStatic:     in.IsStatic,
	}
}

func toOperationSpec(in *OperationInput) *vpclient.OperationSpec {
	if in == nil {
		return nil
	}
	spec := &vpclient.OperationSpec{
		Visibility:   in.Visibility,
		ReturnType:   in.ReturnType,
		ReturnTypeID: in.ReturnTypeID,
		IsStatic:     in.IsStatic,
		IsAbstract:   in.IsAbstract,
	}
	if in.Parameters != nil {
		params := make([]vpclient.ParameterSpec, len(*in.Parameters))
		for i, p := range *in.Parameters {
			params[i] = vpclient.ParameterSpec{
				Name:         p.Name,
				Type:         p.Type,
				TypeID:       p.TypeID,
				Direction:    p.Direction,
				Multiplicity: p.Multiplicity,
				DefaultValue: p.DefaultValue,
			}
		}
		spec.Parameters = &params
	}
	return spec
}

func toBpmnSpec(in *BpmnInput) *vpclient.BpmnSpec {
	if in == nil {
		return nil
	}
	return &vpclient.BpmnSpec{
		TaskType:            in.TaskType,
		SubProcessType:      in.SubProcessType,
		LoopType:            in.LoopType,
		AdHoc:               in.AdHoc,
		TriggeredByEvent:    in.TriggeredByEvent,
		IsTransaction:       in.IsTransaction,
		IsForCompensation:   in.IsForCompensation,
		EventTrigger:        in.EventTrigger,
		Interrupting:        in.Interrupting,
		Throwing:            in.Throwing,
		AttachedToID:        in.AttachedToID,
		GatewayType:         in.GatewayType,
		GatewayDirection:    in.GatewayDirection,
		ConditionType:       in.ConditionType,
		ConditionExpression: in.ConditionExpression,
		IsDefault:           in.IsDefault,
		MessageName:         in.MessageName,
	}
}

func toActivitySpec(in *ActivityInput) *vpclient.ActivitySpec {
	if in == nil {
		return nil
	}
	return &vpclient.ActivitySpec{
		Guard:        in.Guard,
		RepresentsID: in.RepresentsID,
	}
}

func toStateMachineSpec(in *StateMachineInput) *vpclient.StateMachineSpec {
	if in == nil {
		return nil
	}
	return &vpclient.StateMachineSpec{
		Entry:      in.Entry,
		DoActivity: in.DoActivity,
		Exit:       in.Exit,
		Trigger:    in.Trigger,
		Guard:      in.Guard,
		Effect:     in.Effect,
		Kind:       in.Kind,
	}
}

func toComponentSpec(in *ComponentInput) *vpclient.ComponentSpec {
	if in == nil {
		return nil
	}
	return &vpclient.ComponentSpec{
		TypeID:                 in.TypeID,
		Type:                   in.Type,
		IsService:              in.IsService,
		IsBehavior:             in.IsBehavior,
		IsConjugated:           in.IsConjugated,
		Multiplicity:           in.Multiplicity,
		Visibility:             in.Visibility,
		IndirectlyInstantiated: in.IndirectlyInstantiated,
	}
}

func toDeploymentSpec(in *DeploymentInput) *vpclient.DeploymentSpec {
	if in == nil {
		return nil
	}
	return &vpclient.DeploymentSpec{
		IsActive:           in.IsActive,
		FileName:           in.FileName,
		DeploymentLocation: in.DeploymentLocation,
		ExecutionLocation:  in.ExecutionLocation,
	}
}

func toRequirementSpec(in *RequirementInput) *vpclient.RequirementSpec {
	if in == nil {
		return nil
	}
	return &vpclient.RequirementSpec{
		RequirementID: in.RequirementID,
		Text:          in.Text,
		Source:        in.Source,
		Kind:          in.Kind,
		VerifyMethod:  in.VerifyMethod,
		Risk:          in.Risk,
	}
}

func toTestCaseSpec(in *TestCaseInput) (*vpclient.TestCaseSpec, error) {
	if in == nil {
		return nil, nil
	}
	spec := &vpclient.TestCaseSpec{}
	if in.Steps != nil {
		steps, err := toTestCaseStepSpecs(*in.Steps)
		if err != nil {
			return nil, err
		}
		spec.Steps = &steps
	}
	return spec, nil
}

func toTestCaseStepSpecs(in []TestCaseStepInput) ([]vpclient.TestCaseStepSpec, error) {
	out := make([]vpclient.TestCaseStepSpec, len(in))
	for i, s := range in {
		subSteps, err := toNestedTestCaseStepSpecs(s.Steps, 2)
		if err != nil {
			return nil, err
		}
		out[i] = vpclient.TestCaseStepSpec{
			Name:            s.Name,
			Procedure:       s.Procedure,
			ExpectedResults: s.ExpectedResults,
			Steps:           subSteps,
		}
	}
	return out, nil
}

func toNestedTestCaseStepSpecs(in []map[string]any, depth int) ([]vpclient.TestCaseStepSpec, error) {
	if len(in) == 0 {
		return nil, nil
	}
	if depth > 10 {
		return nil, fmt.Errorf("test_case.steps exceeds maximum nesting depth of 10")
	}
	out := make([]vpclient.TestCaseStepSpec, len(in))
	for i, m := range in {
		if m == nil {
			return nil, fmt.Errorf("test_case.steps nested item %d must be an object", i)
		}
		name, err := optionalStringFromMap(m, "name")
		if err != nil {
			return nil, err
		}
		procedure, err := optionalStringFromMap(m, "procedure")
		if err != nil {
			return nil, err
		}
		expectedResults, err := optionalStringFromMap(m, "expected_results")
		if err != nil {
			return nil, err
		}
		var subSteps []vpclient.TestCaseStepSpec
		if rawSub, ok := m["steps"]; ok && rawSub != nil {
			rawSlice, ok := rawSub.([]any)
			if !ok {
				return nil, fmt.Errorf("test_case.steps[].steps must be an array")
			}
			subMaps := make([]map[string]any, len(rawSlice))
			for j, item := range rawSlice {
				subMap, ok := item.(map[string]any)
				if !ok {
					return nil, fmt.Errorf("test_case.steps[].steps[%d] must be an object", j)
				}
				subMaps[j] = subMap
			}
			subSteps, err = toNestedTestCaseStepSpecs(subMaps, depth+1)
			if err != nil {
				return nil, err
			}
		}
		out[i] = vpclient.TestCaseStepSpec{
			Name:            name,
			Procedure:       procedure,
			ExpectedResults: expectedResults,
			Steps:           subSteps,
		}
	}
	return out, nil
}

func optionalStringFromMap(m map[string]any, key string) (*string, error) {
	raw, ok := m[key]
	if !ok || raw == nil {
		return nil, nil
	}
	str, ok := raw.(string)
	if !ok {
		return nil, fmt.Errorf("test_case.steps[].%s must be a string", key)
	}
	return &str, nil
}

func toCombinedFragmentOperandSpecs(in []CombinedFragmentOperandInput) []vpclient.CombinedFragmentOperandSpec {
	out := make([]vpclient.CombinedFragmentOperandSpec, len(in))
	for i, op := range in {
		out[i] = vpclient.CombinedFragmentOperandSpec{
			Name:  op.Name,
			Guard: op.Guard,
		}
	}
	return out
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
