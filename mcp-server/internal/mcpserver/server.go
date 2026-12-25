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
	Visibility   *string `json:"visibility,omitempty" jsonschema:"Optional UML visibility (public, private, protected, package)."`
	Type         *string `json:"type,omitempty" jsonschema:"Optional primitive or textual type name (e.g. String, int, Money). Mutually exclusive with type_id. Pass empty string \"\" on update to clear."`
	TypeID       *string `json:"type_id,omitempty" jsonschema:"Optional model element ID of a classifier (Class, Interface, DataType) to reference as the attribute type. Mutually exclusive with type. Pass empty string \"\" on update to clear."`
	Multiplicity *string `json:"multiplicity,omitempty" jsonschema:"Optional UML multiplicity (e.g. 1, 0..1, 0..*, 1..*). Pass empty string \"\" on update to clear."`
	InitialValue *string `json:"initial_value,omitempty" jsonschema:"Optional initial value expression. Pass empty string \"\" on update to clear."`
	IsStatic     *bool   `json:"is_static,omitempty" jsonschema:"Optional static (classifier-scoped) flag."`
}

// ParameterInput defines a UML Operation parameter.
type ParameterInput struct {
	Name         string  `json:"name" jsonschema:"Parameter name."`
	Type         *string `json:"type,omitempty" jsonschema:"Optional primitive or textual type name. Mutually exclusive with type_id."`
	TypeID       *string `json:"type_id,omitempty" jsonschema:"Optional model element ID of a classifier to reference as the parameter type. Mutually exclusive with type."`
	Direction    *string `json:"direction,omitempty" jsonschema:"Optional parameter direction (in, out, inout)."`
	Multiplicity *string `json:"multiplicity,omitempty" jsonschema:"Optional parameter multiplicity (e.g. 1, 0..*)."`
	DefaultValue *string `json:"default_value,omitempty" jsonschema:"Optional default value expression."`
}

// OperationInput defines UML Operation properties for vp_create_element and vp_update_element.
type OperationInput struct {
	Visibility   *string           `json:"visibility,omitempty" jsonschema:"Optional UML visibility (public, private, protected, package)."`
	ReturnType   *string           `json:"return_type,omitempty" jsonschema:"Optional primitive or textual return type name (e.g. void, boolean, String). Mutually exclusive with return_type_id. Pass empty string \"\" on update to clear."`
	ReturnTypeID *string           `json:"return_type_id,omitempty" jsonschema:"Optional model element ID of a classifier to reference as the return type. Mutually exclusive with return_type. Pass empty string \"\" on update to clear."`
	IsStatic     *bool             `json:"is_static,omitempty" jsonschema:"Optional static (classifier-scoped) flag."`
	IsAbstract   *bool             `json:"is_abstract,omitempty" jsonschema:"Optional abstract operation flag."`
	Parameters   *[]ParameterInput `json:"parameters,omitempty" jsonschema:"Optional full list of operation parameters (replaces existing parameters on update). Omit to leave unchanged; pass an empty array [] to clear all parameters."`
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
	TaskType            *string `json:"task_type,omitempty" jsonschema:"Optional BPMN 2.0 Task subtype (valid only for BPTask/Task): none, service, user, script, manual, send, receive, business_rule. Pass \"none\" on update to clear."`
	SubProcessType      *string `json:"sub_process_type,omitempty" jsonschema:"Optional BPMN 2.0 SubProcess subtype (valid only for BPSubProcess/SubProcess): none, embedded, independent, reference. Pass \"none\" on update to clear."`
	LoopType            *string `json:"loop_type,omitempty" jsonschema:"Optional BPMN 2.0 activity loop marker (valid for BPTask/Task and BPSubProcess/SubProcess): none, standard, mi_parallel, mi_sequential. Pass \"none\" on update to clear."`
	AdHoc               *bool   `json:"ad_hoc,omitempty" jsonschema:"Optional BPMN 2.0 ad-hoc subprocess marker (valid only for BPSubProcess/SubProcess). Pass false on update to clear."`
	TriggeredByEvent    *bool   `json:"triggered_by_event,omitempty" jsonschema:"Optional BPMN 2.0 event-triggered subprocess flag (valid only for BPSubProcess/SubProcess)."`
	IsTransaction       *bool   `json:"is_transaction,omitempty" jsonschema:"Optional BPMN 2.0 transaction subprocess flag (valid only for BPSubProcess/SubProcess)."`
	IsForCompensation   *bool   `json:"is_for_compensation,omitempty" jsonschema:"Optional BPMN 2.0 compensation activity marker (valid for BPTask/Task and BPSubProcess/SubProcess)."`
	EventTrigger        *string `json:"event_trigger,omitempty" jsonschema:"Optional BPMN 2.0 Event trigger/result (valid only for BPStartEvent, BPIntermediateEvent, BPEndEvent). StartEvent: none, message, timer, error, escalation, compensation, conditional, signal, multiple, parallel_multiple. IntermediateEvent: none, message, timer, error, escalation, cancel, compensation, conditional, link, signal, multiple, parallel_multiple. EndEvent: none, message, error, escalation, cancel, compensation, link, signal, multiple, terminate. Pass \"none\" on update to clear."`
	Interrupting        *bool   `json:"interrupting,omitempty" jsonschema:"Optional BPMN 2.0 interrupting/cancel-activity flag (valid for BPStartEvent and BPIntermediateEvent when the effective event_trigger supports it: message, timer, escalation, conditional, signal, multiple, parallel_multiple; invalid on BPEndEvent or trigger \"none\")."`
	Throwing            *bool   `json:"throwing,omitempty" jsonschema:"Optional BPMN 2.0 catching/throwing flag (valid only for BPIntermediateEvent on triggers supporting catching/throwing: message, escalation, compensation, link, signal, multiple)."`
	AttachedToID        *string `json:"attached_to_id,omitempty" jsonschema:"Optional host activity model element ID (BPTask, BPSubProcess, or BPCallActivity) to attach a Boundary BPIntermediateEvent to. Pass empty string \"\" in vp_update_element to detach from the host without deleting the event. To render attached on a diagram, also pass the host shape ID as parent_diagram_element_id in vp_add_node_to_diagram."`
	GatewayType         *string `json:"gateway_type,omitempty" jsonschema:"Optional BPMN 2.0 Gateway type (valid only for BPGateway/Gateway): none, exclusive, parallel, inclusive, event_based, complex. Pass \"none\" on update to clear."`
	GatewayDirection    *string `json:"gateway_direction,omitempty" jsonschema:"Optional BPMN 2.0 Gateway direction (valid only for BPGateway/Gateway): unspecified, converging, diverging, mixed."`
	ConditionType       *string `json:"condition_type,omitempty" jsonschema:"Optional BPMN 2.0 SequenceFlow condition type (valid only for BPSequenceFlow/SequenceFlow): none, expression, default, timeout. Pass \"none\" on update to clear."`
	ConditionExpression *string `json:"condition_expression,omitempty" jsonschema:"Optional BPMN 2.0 SequenceFlow condition expression (valid only for BPSequenceFlow/SequenceFlow; non-empty implies condition_type=\"expression\" if omitted). Pass empty string \"\" on update to clear."`
	IsDefault           *bool   `json:"is_default,omitempty" jsonschema:"Optional BPMN 2.0 SequenceFlow default flow flag (valid only for BPSequenceFlow/SequenceFlow; true implies condition_type=\"default\" if omitted). Pass false on update to clear default status."`
	MessageName         *string `json:"message_name,omitempty" jsonschema:"Optional BPMN 2.0 MessageFlow message name backed by IBPMessage (valid only for BPMessageFlow/MessageFlow). Pass empty string \"\" on update to detach and delete the attached IBPMessage."`
}

// ActivityInput defines UML Activity Diagram flow and partition properties for vp_create_element, vp_create_relationship, and vp_update_element.
type ActivityInput struct {
	Guard        *string `json:"guard,omitempty" jsonschema:"Optional guard expression for ControlFlow or ObjectFlow. Pass empty string \"\" on update to clear (and delete the underlying IGuard for ObjectFlow without orphans)."`
	RepresentsID *string `json:"represents_id,omitempty" jsonschema:"Optional model element ID represented by an ActivityPartition. Pass empty string \"\" on update to clear."`
}

// StateMachineInput defines UML State Machine properties for State (entry, do_activity, exit) and Transition (trigger, guard, effect, kind).
type StateMachineInput struct {
	Entry      *string `json:"entry,omitempty" jsonschema:"Optional State entry behavior text backed by IActivity (valid only for State/State2). Pass empty string \"\" on update to clear and delete the underlying IActivity without orphans."`
	DoActivity *string `json:"do_activity,omitempty" jsonschema:"Optional State doActivity behavior text backed by IActivity (valid only for State/State2). Pass empty string \"\" on update to clear and delete the underlying IActivity without orphans."`
	Exit       *string `json:"exit,omitempty" jsonschema:"Optional State exit behavior text backed by IActivity (valid only for State/State2). Pass empty string \"\" on update to clear and delete the underlying IActivity without orphans."`
	Trigger    *string `json:"trigger,omitempty" jsonschema:"Optional Transition trigger event text backed by ITrigger (valid only for Transition/Transition2). Pass empty string \"\" on update to clear and delete the underlying ITrigger without orphans."`
	Guard      *string `json:"guard,omitempty" jsonschema:"Optional Transition guard condition backed by IConstraintElement (valid only for Transition/Transition2). Pass empty string \"\" on update to clear and delete the underlying IConstraintElement without orphans."`
	Effect     *string `json:"effect,omitempty" jsonschema:"Optional Transition effect behavior text backed by IActivity (valid only for Transition/Transition2). Pass empty string \"\" on update to clear and delete the underlying IActivity without orphans."`
	Kind       *string `json:"kind,omitempty" jsonschema:"Optional Transition kind (valid only for Transition/Transition2): external (default), internal, or local."`
}

// ComponentInput defines UML Component and Port properties for vp_create_element and vp_update_element.
type ComponentInput struct {
	TypeID                 *string `json:"type_id,omitempty" jsonschema:"Optional classifier model element ID (Interface, Class, Component, Actor, DataType) for a Port type (supports $ref:<alias> in vp_batch_mutate). Mutually exclusive with type. Pass empty string \"\" on update to clear the port type."`
	Type                   *string `json:"type,omitempty" jsonschema:"Optional textual type fallback for a Port when type_id is not set. Mutually exclusive with type_id. Pass empty string \"\" on update to clear the port type."`
	IsService              *bool   `json:"is_service,omitempty" jsonschema:"Optional UML Port isService flag (valid only for Port)."`
	IsBehavior             *bool   `json:"is_behavior,omitempty" jsonschema:"Optional UML Port isBehavior flag (valid only for Port)."`
	IsConjugated           *bool   `json:"is_conjugated,omitempty" jsonschema:"Optional UML Port isConjugated flag (valid only for Port)."`
	Multiplicity           *string `json:"multiplicity,omitempty" jsonschema:"Optional UML Port multiplicity (e.g. 1, 0..1, 1..*). Pass empty string \"\" on update to clear."`
	Visibility             *string `json:"visibility,omitempty" jsonschema:"Optional UML Port visibility (public, private, protected, package, unspecified). Pass empty string \"\" on update to clear."`
	IndirectlyInstantiated *bool   `json:"indirectly_instantiated,omitempty" jsonschema:"Optional UML Component indirectlyInstantiated flag (valid only for Component)."`
}

// DeploymentInput defines UML Deployment properties for Node, Artifact, and DeploymentSpecification.
type DeploymentInput struct {
	IsActive           *bool   `json:"is_active,omitempty" jsonschema:"Optional active flag on a Deployment Node (valid only for Node)."`
	FileName           *string `json:"file_name,omitempty" jsonschema:"Optional file name on an Artifact or DeploymentSpecification (e.g. app.jar, deploy.yaml)."`
	DeploymentLocation *string `json:"deployment_location,omitempty" jsonschema:"Optional deployment location path on a DeploymentSpecification (valid only for DeploymentSpecification)."`
	ExecutionLocation  *string `json:"execution_location,omitempty" jsonschema:"Optional execution location path on a DeploymentSpecification (valid only for DeploymentSpecification)."`
}

// RequirementInput defines SysML/VP Requirement properties for vp_create_element and vp_update_element.
type RequirementInput struct {
	RequirementID *string `json:"requirement_id,omitempty" jsonschema:"Optional requirement identifier (e.g. REQ-001). Pass empty string \"\" on update to clear."`
	Text          *string `json:"text,omitempty" jsonschema:"Optional requirement specification text. Pass empty string \"\" on update to clear."`
	Source        *string `json:"source,omitempty" jsonschema:"Optional requirement source/origin. Pass empty string \"\" on update to clear."`
	Kind          *string `json:"kind,omitempty" jsonschema:"Optional requirement kind/category (e.g. Functional, Security, Performance). Pass empty string \"\" on update to clear."`
	VerifyMethod  *string `json:"verify_method,omitempty" jsonschema:"Optional verification method (e.g. Analysis, Demonstration, Inspection, Test). Pass empty string \"\" on update to clear."`
	Risk          *string `json:"risk,omitempty" jsonschema:"Optional risk level (e.g. High, Medium, Low). Pass empty string \"\" on update to clear."`
}

// TestCaseStepInput defines an ordered step (with optional recursive sub-steps) on a TestCase.
// Nested sub-steps use []map[string]any to keep MCP JSON Schema generation acyclic while supporting
// arbitrary nesting of {name?, procedure?, expected_results?, steps?}.
type TestCaseStepInput struct {
	Name            *string          `json:"name,omitempty" jsonschema:"Optional step name/title."`
	Procedure       *string          `json:"procedure,omitempty" jsonschema:"Optional test procedure/action."`
	ExpectedResults *string          `json:"expected_results,omitempty" jsonschema:"Optional expected outcome/assertion."`
	Steps           []map[string]any `json:"steps,omitempty" jsonschema:"Optional nested sub-steps; each item is an object with optional name, procedure, expected_results, and nested steps array."`
}

// TestCaseInput defines TestCase ordered steps for vp_create_element and vp_update_element.
type TestCaseInput struct {
	Steps *[]TestCaseStepInput `json:"steps,omitempty" jsonschema:"Optional ordered list of test steps (supporting recursive sub-steps). Omit on update to preserve existing steps; pass an array to replace atomically or [] to clear all steps (recursively deleting removed TestCaseStep instances). To link a TestCase to a Requirement, create a Verify relationship (TestCase -> Requirement) via vp_create_relationship."`
}

// UpdateElementInput defines the parameters for the vp_update_element tool.
type UpdateElementInput struct {
	ElementID          string             `json:"element_id" jsonschema:"ID of the model element to update."`
	Name               *string            `json:"name,omitempty" jsonschema:"Optional new name for the element."`
	Documentation      *string            `json:"documentation,omitempty" jsonschema:"Optional new documentation text. Pass an empty string to clear documentation."`
	AddStereotypes     []string           `json:"add_stereotypes,omitempty" jsonschema:"Optional list of stereotypes to add to the element."`
	RemoveStereotypes  []string           `json:"remove_stereotypes,omitempty" jsonschema:"Optional list of stereotypes to remove from the element."`
	SetTaggedValues    map[string]string  `json:"set_tagged_values,omitempty" jsonschema:"Optional map of tagged value names to string values to create or update."`
	RemoveTaggedValues []string           `json:"remove_tagged_values,omitempty" jsonschema:"Optional list of tagged value names to remove."`
	Attribute          *AttributeInput    `json:"attribute,omitempty" jsonschema:"Optional UML Attribute properties to update (valid only when target element is an Attribute)."`
	Operation          *OperationInput    `json:"operation,omitempty" jsonschema:"Optional UML Operation properties to update (valid only when target element is an Operation)."`
	BaseClassifierID   *string            `json:"base_classifier_id,omitempty" jsonschema:"Optional classifier model element ID to bind to an InteractionLifeLine. Omit to leave unchanged, or pass empty string \"\" to detach the base classifier."`
	Bpmn               *BpmnInput         `json:"bpmn,omitempty" jsonschema:"Optional BPMN 2.0 properties to partially update (valid for BPTask, BPSubProcess, BPStartEvent, BPIntermediateEvent, BPEndEvent, BPGateway, BPSequenceFlow, and BPMessageFlow; omitted fields stay unchanged, \"none\" or false clears markers, attached_to_id=\"\" detaches a Boundary Event, condition_expression=\"\" clears flow condition, message_name=\"\" detaches and deletes the attached IBPMessage). Pool black_box and SubProcess collapsed are diagram view properties configured via vp_add_node_to_diagram / vp_update_diagram_element."`
	Activity           *ActivityInput     `json:"activity,omitempty" jsonschema:"Optional Activity Diagram properties to update (guard for ControlFlow/ObjectFlow, represents_id for ActivityPartition; pass empty string \"\" to clear without orphans)."`
	StateMachine       *StateMachineInput `json:"state_machine,omitempty" jsonschema:"Optional State Machine properties to update (entry/do_activity/exit for State; trigger/guard/effect/kind for Transition; pass empty string \"\" to clear and delete underlying sub-elements without orphans)."`
	Component          *ComponentInput    `json:"component,omitempty" jsonschema:"Optional Component/Port properties to update (type_id/type, is_service, is_behavior, is_conjugated, multiplicity, visibility for Port; indirectly_instantiated for Component; pass empty string \"\" to clear Port type/multiplicity/visibility)."`
	Deployment         *DeploymentInput   `json:"deployment,omitempty" jsonschema:"Optional Deployment properties to update (is_active for Node; file_name for Artifact; file_name/deployment_location/execution_location for DeploymentSpecification)."`
	Requirement        *RequirementInput  `json:"requirement,omitempty" jsonschema:"Optional Requirement properties to update (requirement_id, text, source, kind, verify_method, risk; pass empty string \"\" to clear any field)."`
	TestCase           *TestCaseInput     `json:"test_case,omitempty" jsonschema:"Optional TestCase properties to update (steps; omit steps to preserve existing steps, pass [] to clear all steps cleanly). Connect TestCase -> Requirement via Verify relationship."`
}

// CreateElementInput defines the parameters for the vp_create_element tool.
type CreateElementInput struct {
	ModelType        string             `json:"model_type" jsonschema:"Visual Paradigm model element type. Supported UML types: Package, Class, Interface, Actor, UseCase, Component, Port, Node, Artifact, DeploymentSpecification, Attribute, Operation, InteractionLifeLine, NOTE. Note: Visual Paradigm 18.1 has no separate Device or ExecutionEnvironment model types — model them as Node with stereotypes [\"device\"] or [\"executionEnvironment\"]. Supported Requirements & Testing types: Requirement (supports requirement payload and nesting via parent_id under Requirement or Package/Model; use RQRefine for UseCase -> Requirement), TestCase (supports test_case.steps recursive step tree; connect TestCase -> Requirement via Verify relationship). Supported Activity types: Action (ActivityAction), InitialNode, ActivityFinalNode, FlowFinalNode, DecisionNode, MergeNode, ForkNode, JoinNode, ActivityPartition, ObjectNode. Supported State Machine types: State (State2), Region, InitialPseudoState, FinalState (FinalState2), ChoicePseudoState (Choice), JunctionPseudoState (Junction), ShallowHistoryPseudoState (ShallowHistory), DeepHistoryPseudoState (DeepHistory), TerminatePseudoState (Terminate), ForkPseudoState (Fork), JoinPseudoState (Join). Supported BPMN 2.0 types: BPPool (alias Pool), BPLane (alias Lane, requires parent_id), BPTask (alias Task), BPSubProcess (alias SubProcess), BPStartEvent (alias StartEvent), BPIntermediateEvent (alias IntermediateEvent), BPEndEvent (alias EndEvent), BPGateway (alias Gateway)."`
	Name             string             `json:"name,omitempty" jsonschema:"Optional name for the new model element."`
	ParentID         string             `json:"parent_id,omitempty" jsonschema:"Optional ID of the parent container element (e.g. Package, Class, Component, Node, Artifact, DeploymentSpecification, Port, Requirement, ActivityPartition, State, Region, BPPool, BPLane, or BPSubProcess). Required for Attribute, Operation, and BPLane/Lane (must reference a BPPool or BPLane). For Requirement, parent_id on a Requirement (or Package/Model) models containment; UseCase is rejected as parent_id (use RQRefine UseCase -> Requirement instead). For TestCase, parent_id sets package/container ownership (connect TestCase -> Requirement via Verify relationship). For Port, parent_id (when provided) must reference a Component, Class, Node, or Port. For Boundary BPIntermediateEvent, use bpmn.attached_to_id instead of a different parent_id."`
	Documentation    string             `json:"documentation,omitempty" jsonschema:"Optional documentation text for the new element."`
	Stereotypes      []string           `json:"stereotypes,omitempty" jsonschema:"Optional list of stereotypes to apply to the new element (e.g. [\"device\"] or [\"executionEnvironment\"] on Node)."`
	Attribute        *AttributeInput    `json:"attribute,omitempty" jsonschema:"Optional UML Attribute properties (valid when model_type is Attribute): visibility, type or type_id, multiplicity, initial_value, is_static."`
	Operation        *OperationInput    `json:"operation,omitempty" jsonschema:"Optional UML Operation properties (valid when model_type is Operation): visibility, return_type or return_type_id, is_static, is_abstract, parameters."`
	BaseClassifierID string             `json:"base_classifier_id,omitempty" jsonschema:"Optional classifier model element ID (Class, Interface, Component, Actor) to bind as the base classifier when model_type is InteractionLifeLine."`
	Bpmn             *BpmnInput         `json:"bpmn,omitempty" jsonschema:"Optional BPMN 2.0 properties (valid for BPTask/Task, BPSubProcess/SubProcess, BPStartEvent/StartEvent, BPIntermediateEvent/IntermediateEvent, BPEndEvent/EndEvent, and BPGateway/Gateway). Pool black_box and SubProcess collapsed are diagram view properties configured via vp_add_node_to_diagram / vp_update_diagram_element."`
	Activity         *ActivityInput     `json:"activity,omitempty" jsonschema:"Optional Activity Diagram properties (represents_id for ActivityPartition)."`
	StateMachine     *StateMachineInput `json:"state_machine,omitempty" jsonschema:"Optional State Machine properties (entry, do_activity, exit for State/State2)."`
	Component        *ComponentInput    `json:"component,omitempty" jsonschema:"Optional Component/Port properties (type_id/type, is_service, is_behavior, is_conjugated, multiplicity, visibility for Port; indirectly_instantiated for Component)."`
	Deployment       *DeploymentInput   `json:"deployment,omitempty" jsonschema:"Optional Deployment properties (is_active for Node; file_name for Artifact; file_name, deployment_location, execution_location for DeploymentSpecification)."`
	Requirement      *RequirementInput  `json:"requirement,omitempty" jsonschema:"Optional Requirement properties (valid when model_type is Requirement): requirement_id, text, source, kind, verify_method, risk."`
	TestCase         *TestCaseInput     `json:"test_case,omitempty" jsonschema:"Optional TestCase properties (valid when model_type is TestCase): steps (ordered recursive step tree). Connect TestCase -> Requirement via Verify relationship."`
}

// AddNodeToDiagramInput defines the parameters for the vp_add_node_to_diagram tool.
type AddNodeToDiagramInput struct {
	DiagramID              string `json:"diagram_id" jsonschema:"ID of the target diagram."`
	ModelElementID         string `json:"model_element_id" jsonschema:"ID of the existing model element to place on the diagram."`
	X                      *int   `json:"x,omitempty" jsonschema:"Optional X coordinate for the diagram shape."`
	Y                      *int   `json:"y,omitempty" jsonschema:"Optional Y coordinate for the diagram shape."`
	Width                  *int   `json:"width,omitempty" jsonschema:"Optional width for the diagram shape."`
	Height                 *int   `json:"height,omitempty" jsonschema:"Optional height for the diagram shape."`
	ParentDiagramElementID string `json:"parent_diagram_element_id,omitempty" jsonschema:"Optional container or host diagram element (shape) ID on the same diagram (e.g. Requirement, Component, Node, Artifact, DeploymentSpecification, ActivityPartition, composite State, Region, Pool, Lane, SubProcess, UML Package, or host Task/SubProcess/CallActivity shape for a Boundary IntermediateEvent) to nest or attach the new shape directly inside (synchronized with model parenting for nested Requirements, Ports, nested Components, Nodes, Artifacts, and DeploymentSpecifications)."`
	Collapsed              *bool  `json:"collapsed,omitempty" jsonschema:"Optional BPMN SubProcess collapsed presentation state (valid only for BPSubProcess shapes)."`
	BlackBox               *bool  `json:"black_box,omitempty" jsonschema:"Optional BPMN Pool black-box presentation state (valid only for BPPool shapes)."`
}

// CreateRelationshipInput defines the parameters for the vp_create_relationship tool.
type CreateRelationshipInput struct {
	RelationshipType string             `json:"relationship_type" jsonschema:"Relationship type. Supported UML types: Association (also used for Deployment communication paths between Nodes), Dependency, Generalization, Realization (provided interface on Component diagrams), Usage (required interface on Component diagrams), Connector (Port/Component/Interface wiring; no kind property in VP 18.1), Deployment (Node -> Artifact; VP 18.1 requires Node as from_id and Artifact as to_id), Manifestation (creates IDependency with stereotype \"manifest\", typically Artifact -> Component), Message, ControlFlow, ObjectFlow, Transition (Transition2). Supported Requirements types (VP 18.1 endpoint directions): RequirementDerive (Requirement -> Requirement), RQRefine (UseCase -> Requirement), RQTrace (Class -> Requirement; reversed Requirement -> Class fails with 409 Conflict), Satisfy (Component -> Requirement), Verify (TestCase -> Requirement), SysMLCopy (Requirement -> Requirement). Model nested requirement containment via parent_id on Requirement, not as a relationship. Supported BPMN 2.0 types: BPSequenceFlow (alias SequenceFlow), BPMessageFlow (alias MessageFlow)."`
	FromID           string             `json:"from_id" jsonschema:"ID of the source model element."`
	ToID             string             `json:"to_id" jsonschema:"ID of the target model element."`
	Name             string             `json:"name,omitempty" jsonschema:"Optional name/label for the relationship."`
	Documentation    string             `json:"documentation,omitempty" jsonschema:"Optional documentation text for the relationship."`
	Stereotypes      []string           `json:"stereotypes,omitempty" jsonschema:"Optional list of stereotypes to apply to the relationship."`
	DiagramID        string             `json:"diagram_id,omitempty" jsonschema:"Optional diagram ID on which to also create a visual connector."`
	FromShapeID      string             `json:"from_shape_id,omitempty" jsonschema:"Optional source diagram shape ID when creating a connector on diagram_id."`
	ToShapeID        string             `json:"to_shape_id,omitempty" jsonschema:"Optional target diagram shape ID when creating a connector on diagram_id."`
	MessageKind      string             `json:"message_kind,omitempty" jsonschema:"Optional UML Message kind (valid when relationship_type is Message): synch, asynch, reply, create, or destroy."`
	OperationID      string             `json:"operation_id,omitempty" jsonschema:"Optional Operation model element ID to bind to a Message (valid when relationship_type is Message)."`
	Guard            string             `json:"guard,omitempty" jsonschema:"Optional guard expression (valid for Message, ControlFlow, ObjectFlow, and Transition/Transition2)."`
	Bpmn             *BpmnInput         `json:"bpmn,omitempty" jsonschema:"Optional BPMN 2.0 flow properties. For BPSequenceFlow/SequenceFlow: condition_type (none, expression, default, timeout), condition_expression (non-empty implies expression), is_default (true implies default). For BPMessageFlow/MessageFlow: message_name (creates and attaches IBPMessage when non-empty)."`
	Activity         *ActivityInput     `json:"activity,omitempty" jsonschema:"Optional Activity Diagram flow properties (guard for ControlFlow or ObjectFlow)."`
	StateMachine     *StateMachineInput `json:"state_machine,omitempty" jsonschema:"Optional State Machine Transition properties (trigger, guard, effect, kind: external|internal|local)."`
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
	Op     string         `json:"op" jsonschema:"Constructive operation name: create_diagram, create_element, update_element, add_node_to_diagram, update_diagram_element, create_relationship, create_combined_fragment, link_subdiagram, create_traceability_link, or layout_diagram. Destructive operations and save_project are rejected."`
	Alias  string         `json:"alias,omitempty" jsonschema:"Optional unique local alias (pattern ^[A-Za-z][A-Za-z0-9_-]{0,63}$) bound to the primary ID produced by create_diagram, create_element, add_node_to_diagram, create_relationship, create_combined_fragment, or create_traceability_link (kind='trace'). Earlier aliases can be referenced in later steps via \"$ref:<alias>\"."`
	Params map[string]any `json:"params" jsonschema:"Snake_case parameter object matching the corresponding single tool. Any ID field (including ID arrays such as covered_lifeline_ids) may supply \"$ref:<alias>\" referencing an alias declared by an earlier step."`
}

// BatchMutateInput defines the parameters for the vp_batch_mutate tool.
type BatchMutateInput struct {
	DryRun     bool                  `json:"dry_run,omitempty" jsonschema:"When true, runs full Phase 1 read-only validation against the live project without applying any mutations (default: false)."`
	Operations []BatchOperationInput `json:"operations" jsonschema:"Non-empty ordered list of 1 to 100 constructive operations to validate upfront and execute atomically in a single Swing EDT pass with reverse-order compensation on mid-batch runtime failure."`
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
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of the currently open/active diagram in Visual Paradigm. Use this as the first step whenever the user asks about the current or open diagram. For InteractionDiagram, edges are sorted chronologically from top to bottom. For ActivityDiagram, nodes/edges include lightweight activity metadata (nodeKind, guard). For StateDiagram/StateMachineDiagram, nodes/edges include lightweight stateMachine metadata (entry, doActivity, exit, isComposite, pseudoStateKind, trigger, guard, effect, non-default kind). For ComponentDiagram, nodes/edges include lightweight component metadata (parentId, isService, isBehavior, isConjugated, typeName, multiplicity, indirectlyInstantiated, kind). For DeploymentDiagram, nodes/edges include lightweight deployment metadata (parentId, fileName, deploymentLocation, executionLocation, isActive, isManifestation). For RequirementDiagram, nodes include lightweight requirement/testCase metadata (parentId, requirementId, text, kind, verifyMethod, risk, modelId, stepCount). For BPMN 2.0 BusinessProcessDiagram, nodes and edges include lightweight bpmn metadata. Keep include_bounds and include_docs false (default) to save context, and call vp_get_element only for specific elements of interest.",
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
		Description: "Read the semantic graph (nodes, containers via parentId, edges) of a Visual Paradigm diagram. For InteractionDiagram, edges are sorted chronologically from top to bottom. For ActivityDiagram, nodes/edges include lightweight activity metadata (nodeKind, guard). For StateDiagram/StateMachineDiagram, nodes/edges include lightweight stateMachine metadata (entry, doActivity, exit, isComposite, pseudoStateKind, trigger, guard, effect, non-default kind). For ComponentDiagram, nodes/edges include lightweight component metadata (parentId, isService, isBehavior, isConjugated, typeName, multiplicity, indirectlyInstantiated, kind). For DeploymentDiagram, nodes/edges include lightweight deployment metadata (parentId, fileName, deploymentLocation, executionLocation, isActive, isManifestation). For RequirementDiagram, nodes include lightweight requirement/testCase metadata (parentId, requirementId, text, kind, verifyMethod, risk, modelId, stepCount). For BPMN 2.0 BusinessProcessDiagram, nodes and edges include lightweight bpmn metadata. Keep include_bounds and include_docs false (default) to save context, and call vp_get_element only for specific elements of interest.",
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
		Description: "Read full details (name, modelType, parentId, childIds, stereotypes, cleaned documentation, semantic operation/attribute/message/Requirement/TestCase/Activity/StateMachine/Component/Deployment/BPMN 2.0 details, optional 1-hop traceability summary when direct transit/trace/requirement links exist, and by default resolved children summaries, model-level relationships, where-used diagrams, attached sub-diagrams, tagged values, and use case scenarios/flows) of a single Visual Paradigm model element by ID. Use for impact analysis (where an element is used across diagrams and what it connects to in the model) and for drilling down into sub-diagrams.",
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
		Description: "Update an existing Visual Paradigm model element's name, documentation (pass empty string to clear), stereotypes (add/remove), tagged values (set/remove), UML Attribute/Operation properties, InteractionLifeLine base_classifier_id (pass \"\" to detach), Requirement properties (requirement sub-object: requirement_id, text, source, kind, verify_method, risk; pass \"\" to clear), TestCase properties (test_case sub-object: ordered recursive steps; omit steps to preserve, pass [] to clear all steps cleanly; connect TestCase -> Requirement via Verify relationship), Component/Port properties (component sub-object: type_id/type, is_service, is_behavior, is_conjugated, multiplicity, visibility for Port; indirectly_instantiated for Component; pass \"\" to clear Port type), Deployment properties (deployment sub-object: is_active for Node; file_name for Artifact; file_name/deployment_location/execution_location for DeploymentSpecification), Activity flow/partition properties (activity sub-object: guard, represents_id; pass \"\" to clear without orphans), State Machine State/Transition properties (state_machine sub-object: entry/do_activity/exit for State, trigger/guard/effect/kind for Transition; pass \"\" to clear without orphans), or BPMN 2.0 Task/SubProcess/Event/Gateway/SequenceFlow/MessageFlow properties (bpmn sub-object). Pool black_box and SubProcess collapsed are diagram view properties configured via vp_add_node_to_diagram / vp_update_diagram_element.",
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
		Description: "Create a new model element in the active Visual Paradigm project. Supported UML types: Package, Class, Interface, Actor, UseCase, Component (supports component.indirectly_instantiated), Port (supports component type_id/type, is_service, is_behavior, is_conjugated, multiplicity, visibility), Node (supports deployment.is_active; model devices/execution environments via stereotypes [\"device\"] or [\"executionEnvironment\"]), Artifact (supports deployment.file_name), DeploymentSpecification (supports deployment file_name, deployment_location, execution_location), Attribute, Operation, InteractionLifeLine, NOTE. Supported Requirements & Testing types: Requirement (supports requirement payload and parent_id nesting under Requirement or Package/Model; use RQRefine for UseCase -> Requirement), TestCase (supports test_case.steps recursive step tree; TestCaseStep is managed via test_case.steps; connect TestCase -> Requirement via Verify relationship). Supported Activity types: Action (ActivityAction), InitialNode, ActivityFinalNode, FlowFinalNode, DecisionNode, MergeNode, ForkNode, JoinNode, ActivityPartition, ObjectNode. Supported State Machine types: State (State2; supports state_machine entry/do_activity/exit), Region, InitialPseudoState, FinalState (FinalState2), ChoicePseudoState, JunctionPseudoState, ShallowHistoryPseudoState, DeepHistoryPseudoState, TerminatePseudoState, ForkPseudoState, JoinPseudoState. Supported BPMN 2.0 types: BPPool (Pool), BPLane (Lane), BPTask (Task), BPSubProcess (SubProcess), BPStartEvent, BPIntermediateEvent, BPEndEvent, BPGateway.",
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
		Description: "Add an existing Visual Paradigm model element as a visual shape/node on a diagram, optionally specifying bounds (x, y, width, height), direct container or host attachment via parent_diagram_element_id (Component, Node, Artifact, DeploymentSpecification, ActivityPartition, composite State, Region, Pool, Lane, SubProcess, UML Package, or host Task/SubProcess/CallActivity shape for a Boundary Event), and BPMN view states (collapsed for BPSubProcess, black_box for BPPool).",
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
		Description: "Create a model relationship between two elements (and optionally draw a connector on a diagram). Supported UML relationship_type values: Association (also used for Deployment communication paths between Nodes), Dependency, Generalization, Realization (provided interface on Component diagrams), Usage (required interface on Component diagrams), Connector (connects Port/Component/Interface endpoints; no kind property in VP 18.1), Deployment (Node -> Artifact; VP 18.1 requires Node as from_id and Artifact as to_id), Manifestation (creates IDependency with stereotype \"manifest\", typically Artifact -> Component), Message (with message_kind, operation_id, guard), ControlFlow (with guard or activity.guard), ObjectFlow (with guard or activity.guard), Transition (alias Transition2; with state_machine trigger/guard/effect/kind or guard). Supported Requirements relationship_type values (verified VP 18.1 endpoint directions): RequirementDerive (Requirement -> Requirement), RQRefine (UseCase -> Requirement), RQTrace (Class -> Requirement; reversed Requirement -> Class fails with 409 Conflict), Satisfy (Component -> Requirement), Verify (TestCase -> Requirement), SysMLCopy (Requirement -> Requirement). Model nested requirement containment via parent_id on Requirement, not as a relationship. Supported BPMN 2.0 relationship_type values: BPSequenceFlow (alias SequenceFlow) and BPMessageFlow (alias MessageFlow).",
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
		Description: "Validate upfront (supporting dry_run=true) and execute 1-100 constructive modeling operations (create_diagram, create_element, update_element, add_node_to_diagram, update_diagram_element, create_relationship, create_combined_fragment, link_subdiagram, create_traceability_link, layout_diagram) in a single Swing EDT pass with local $ref:<alias> substitution and reverse-order compensation on runtime failure. Destructive operations and save_project are rejected.",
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
