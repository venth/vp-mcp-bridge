package vpclient

// HealthStatus mirrors io.github.venth.vpmcp.domain.HealthStatus.
type HealthStatus struct {
	Status          string        `json:"status"`
	ProjectLoaded   bool          `json:"projectLoaded"`
	ProjectName     string        `json:"projectName"`
	ProjectFileName string        `json:"projectFileName,omitempty"`
	Sandbox         bool          `json:"sandbox"`
	PluginVersion   string        `json:"pluginVersion,omitempty"`
	VpVersion       string        `json:"vpVersion,omitempty"`
	Capabilities    *Capabilities `json:"capabilities,omitempty"`
}

// DiagramSummary mirrors io.github.venth.vpmcp.domain.DiagramSummary.
type DiagramSummary struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	Type string `json:"type"`
}

// Bounds mirrors io.github.venth.vpmcp.domain.BoundsDto.
type Bounds struct {
	X      int `json:"x"`
	Y      int `json:"y"`
	Width  int `json:"width"`
	Height int `json:"height"`
}

// BpmnNodeSummary mirrors io.github.venth.vpmcp.domain.BpmnNodeSummaryDto.
type BpmnNodeSummary struct {
	ElementKind       string `json:"elementKind"`
	BlackBox          *bool  `json:"blackBox,omitempty"`
	TaskType          string `json:"taskType,omitempty"`
	SubProcessType    string `json:"subProcessType,omitempty"`
	LoopType          string `json:"loopType,omitempty"`
	AdHoc             *bool  `json:"adHoc,omitempty"`
	TriggeredByEvent  *bool  `json:"triggeredByEvent,omitempty"`
	IsForCompensation *bool  `json:"isForCompensation,omitempty"`
	Collapsed         *bool  `json:"collapsed,omitempty"`
	CalledElementID   string `json:"calledElementId,omitempty"`
	EventPosition     string `json:"eventPosition,omitempty"`
	EventTrigger      string `json:"eventTrigger,omitempty"`
	Interrupting      *bool  `json:"interrupting,omitempty"`
	Throwing          *bool  `json:"throwing,omitempty"`
	AttachedToID      string `json:"attachedToId,omitempty"`
	GatewayType       string `json:"gatewayType,omitempty"`
}

// BpmnEdgeSummary mirrors io.github.venth.vpmcp.domain.BpmnEdgeSummaryDto.
type BpmnEdgeSummary struct {
	ElementKind         string `json:"elementKind"`
	ConditionType       string `json:"conditionType,omitempty"`
	ConditionExpression string `json:"conditionExpression,omitempty"`
	IsDefault           *bool  `json:"isDefault,omitempty"`
	MessageName         string `json:"messageName,omitempty"`
}

// BpmnDetails mirrors io.github.venth.vpmcp.domain.BpmnDetailsDto.
type BpmnDetails struct {
	ElementKind         string `json:"elementKind"`
	BlackBox            *bool  `json:"blackBox,omitempty"`
	MultiInstance       *bool  `json:"multiInstance,omitempty"`
	PoolID              string `json:"poolId,omitempty"`
	ParentLaneID        string `json:"parentLaneId,omitempty"`
	TaskType            string `json:"taskType,omitempty"`
	SubProcessType      string `json:"subProcessType,omitempty"`
	LoopType            string `json:"loopType,omitempty"`
	AdHoc               *bool  `json:"adHoc,omitempty"`
	TriggeredByEvent    *bool  `json:"triggeredByEvent,omitempty"`
	IsTransaction       *bool  `json:"isTransaction,omitempty"`
	IsForCompensation   *bool  `json:"isForCompensation,omitempty"`
	CalledElementID     string `json:"calledElementId,omitempty"`
	CalledElementName   string `json:"calledElementName,omitempty"`
	EventPosition       string `json:"eventPosition,omitempty"`
	EventTrigger        string `json:"eventTrigger,omitempty"`
	Interrupting        *bool  `json:"interrupting,omitempty"`
	Throwing            *bool  `json:"throwing,omitempty"`
	AttachedToID        string `json:"attachedToId,omitempty"`
	GatewayType         string `json:"gatewayType,omitempty"`
	GatewayDirection    string `json:"gatewayDirection,omitempty"`
	ConditionType       string `json:"conditionType,omitempty"`
	ConditionExpression string `json:"conditionExpression,omitempty"`
	IsDefault           *bool  `json:"isDefault,omitempty"`
	MessageID           string `json:"messageId,omitempty"`
	MessageName         string `json:"messageName,omitempty"`
}

// ActivityNodeSummary mirrors io.github.venth.vpmcp.domain.ActivityNodeSummaryDto.
type ActivityNodeSummary struct {
	NodeKind string `json:"nodeKind,omitempty"`
}

// ActivityEdgeSummary mirrors io.github.venth.vpmcp.domain.ActivityEdgeSummaryDto.
type ActivityEdgeSummary struct {
	Guard string `json:"guard,omitempty"`
}

// ActivityDetails mirrors io.github.venth.vpmcp.domain.ActivityDetailsDto.
type ActivityDetails struct {
	PartitionID         string   `json:"partitionId,omitempty"`
	RepresentsID        string   `json:"representsId,omitempty"`
	ContainedElementIDs []string `json:"containedElementIds,omitempty"`
	Guard               string   `json:"guard,omitempty"`
}

// StateMachineNodeSummary mirrors io.github.venth.vpmcp.domain.StateMachineNodeSummaryDto.
type StateMachineNodeSummary struct {
	Entry           string `json:"entry,omitempty"`
	DoActivity      string `json:"doActivity,omitempty"`
	Exit            string `json:"exit,omitempty"`
	IsComposite     *bool  `json:"isComposite,omitempty"`
	PseudoStateKind string `json:"pseudoStateKind,omitempty"`
}

// StateMachineEdgeSummary mirrors io.github.venth.vpmcp.domain.StateMachineEdgeSummaryDto.
type StateMachineEdgeSummary struct {
	Trigger string `json:"trigger,omitempty"`
	Guard   string `json:"guard,omitempty"`
	Effect  string `json:"effect,omitempty"`
	Kind    string `json:"kind,omitempty"`
}

// StateMachineDetails mirrors io.github.venth.vpmcp.domain.StateMachineDetailsDto.
type StateMachineDetails struct {
	Entry           string `json:"entry,omitempty"`
	DoActivity      string `json:"doActivity,omitempty"`
	Exit            string `json:"exit,omitempty"`
	PseudoStateKind string `json:"pseudoStateKind,omitempty"`
	IsComposite     *bool  `json:"isComposite,omitempty"`
	Trigger         string `json:"trigger,omitempty"`
	Guard           string `json:"guard,omitempty"`
	Effect          string `json:"effect,omitempty"`
	Kind            string `json:"kind,omitempty"`
}

// ComponentNodeSummary mirrors io.github.venth.vpmcp.domain.ComponentNodeSummaryDto.
type ComponentNodeSummary struct {
	ParentID               string `json:"parentId,omitempty"`
	IsService              *bool  `json:"isService,omitempty"`
	IsBehavior             *bool  `json:"isBehavior,omitempty"`
	IsConjugated           *bool  `json:"isConjugated,omitempty"`
	TypeName               string `json:"typeName,omitempty"`
	Multiplicity           string `json:"multiplicity,omitempty"`
	IndirectlyInstantiated *bool  `json:"indirectlyInstantiated,omitempty"`
}

// ComponentEdgeSummary mirrors io.github.venth.vpmcp.domain.ComponentEdgeSummaryDto.
type ComponentEdgeSummary struct {
	Kind string `json:"kind,omitempty"`
}

// ComponentDetails mirrors io.github.venth.vpmcp.domain.ComponentDetailsDto.
type ComponentDetails struct {
	IsService              *bool  `json:"isService,omitempty"`
	IsBehavior             *bool  `json:"isBehavior,omitempty"`
	IsConjugated           *bool  `json:"isConjugated,omitempty"`
	TypeID                 string `json:"typeId,omitempty"`
	TypeName               string `json:"typeName,omitempty"`
	OwnerID                string `json:"ownerId,omitempty"`
	Multiplicity           string `json:"multiplicity,omitempty"`
	Visibility             string `json:"visibility,omitempty"`
	IndirectlyInstantiated *bool  `json:"indirectlyInstantiated,omitempty"`
}

// DeploymentNodeSummary mirrors io.github.venth.vpmcp.domain.DeploymentNodeSummaryDto.
type DeploymentNodeSummary struct {
	ParentID           string `json:"parentId,omitempty"`
	FileName           string `json:"fileName,omitempty"`
	DeploymentLocation string `json:"deploymentLocation,omitempty"`
	ExecutionLocation  string `json:"executionLocation,omitempty"`
	IsActive           *bool  `json:"isActive,omitempty"`
}

// DeploymentEdgeSummary mirrors io.github.venth.vpmcp.domain.DeploymentEdgeSummaryDto.
type DeploymentEdgeSummary struct {
	IsManifestation *bool `json:"isManifestation,omitempty"`
}

// DeploymentDetails mirrors io.github.venth.vpmcp.domain.DeploymentDetailsDto.
type DeploymentDetails struct {
	FileName           string `json:"fileName,omitempty"`
	DeploymentLocation string `json:"deploymentLocation,omitempty"`
	ExecutionLocation  string `json:"executionLocation,omitempty"`
	IsActive           *bool  `json:"isActive,omitempty"`
	IsManifestation    *bool  `json:"isManifestation,omitempty"`
}

// RequirementNodeSummary mirrors io.github.venth.vpmcp.domain.RequirementNodeSummaryDto.
type RequirementNodeSummary struct {
	ParentID      string `json:"parentId,omitempty"`
	RequirementID string `json:"requirementId,omitempty"`
	Text          string `json:"text,omitempty"`
	Kind          string `json:"kind,omitempty"`
	VerifyMethod  string `json:"verifyMethod,omitempty"`
	Risk          string `json:"risk,omitempty"`
}

// TestCaseNodeSummary mirrors io.github.venth.vpmcp.domain.TestCaseNodeSummaryDto.
type TestCaseNodeSummary struct {
	ModelID   string `json:"modelId,omitempty"`
	StepCount *int   `json:"stepCount,omitempty"`
}

// RequirementDetails mirrors io.github.venth.vpmcp.domain.RequirementDetailsDto.
type RequirementDetails struct {
	RequirementID       string `json:"requirementId,omitempty"`
	Text                string `json:"text,omitempty"`
	Source              string `json:"source,omitempty"`
	Kind                string `json:"kind,omitempty"`
	VerifyMethod        string `json:"verifyMethod,omitempty"`
	Risk                string `json:"risk,omitempty"`
	ParentRequirementID string `json:"parentRequirementId,omitempty"`
}

// TestCaseStep mirrors io.github.venth.vpmcp.domain.TestCaseStepDto.
type TestCaseStep struct {
	Name            string         `json:"name,omitempty"`
	Procedure       string         `json:"procedure,omitempty"`
	ExpectedResults string         `json:"expectedResults,omitempty"`
	Steps           []TestCaseStep `json:"steps,omitempty"`
}

// TestCaseDetails mirrors io.github.venth.vpmcp.domain.TestCaseDetailsDto.
type TestCaseDetails struct {
	ModelID   string         `json:"modelId,omitempty"`
	ModelName string         `json:"modelName,omitempty"`
	Steps     []TestCaseStep `json:"steps,omitempty"`
}

// Node mirrors io.github.venth.vpmcp.domain.NodeDto.
type Node struct {
	ID             string                   `json:"id"`
	ModelElementID string                   `json:"modelElementId"`
	Name           string                   `json:"name"`
	ShapeType      string                   `json:"shapeType"`
	ModelType      string                   `json:"modelType"`
	ParentID       string                   `json:"parentId"`
	Stereotypes    []string                 `json:"stereotypes"`
	Documentation  *string                  `json:"documentation,omitempty"`
	Bounds         *Bounds                  `json:"bounds,omitempty"`
	Operator       *string                  `json:"operator,omitempty"`
	Guard          *string                  `json:"guard,omitempty"`
	ClassifierID   string                   `json:"classifierId,omitempty"`
	SubDiagramIDs  []string                 `json:"subDiagramIds,omitempty"`
	Bpmn           *BpmnNodeSummary         `json:"bpmn,omitempty"`
	Activity       *ActivityNodeSummary     `json:"activity,omitempty"`
	StateMachine   *StateMachineNodeSummary `json:"stateMachine,omitempty"`
	Component      *ComponentNodeSummary    `json:"component,omitempty"`
	Deployment     *DeploymentNodeSummary   `json:"deployment,omitempty"`
	Requirement    *RequirementNodeSummary  `json:"requirement,omitempty"`
	TestCase       *TestCaseNodeSummary     `json:"testCase,omitempty"`
}

// Edge mirrors io.github.venth.vpmcp.domain.EdgeDto.
type Edge struct {
	ID             string                   `json:"id"`
	ModelElementID string                   `json:"modelElementId"`
	Name           string                   `json:"name"`
	ShapeType      string                   `json:"shapeType"`
	ModelType      string                   `json:"modelType"`
	SourceID       string                   `json:"sourceId"`
	TargetID       string                   `json:"targetId"`
	Documentation  *string                  `json:"documentation,omitempty"`
	Message        *MessageDetails          `json:"message,omitempty"`
	Bpmn           *BpmnEdgeSummary         `json:"bpmn,omitempty"`
	Activity       *ActivityEdgeSummary     `json:"activity,omitempty"`
	StateMachine   *StateMachineEdgeSummary `json:"stateMachine,omitempty"`
	Component      *ComponentEdgeSummary    `json:"component,omitempty"`
	Deployment     *DeploymentEdgeSummary   `json:"deployment,omitempty"`
}

// DiagramGraph mirrors io.github.venth.vpmcp.domain.DiagramGraph.
type DiagramGraph struct {
	ID            string `json:"id"`
	Name          string `json:"name"`
	Type          string `json:"type"`
	Documentation string `json:"documentation"`
	Nodes         []Node `json:"nodes"`
	Edges         []Edge `json:"edges"`
}

// ElementChildSummary mirrors io.github.venth.vpmcp.domain.ElementChildSummary.
type ElementChildSummary struct {
	ID           string   `json:"id"`
	Name         string   `json:"name"`
	ModelType    string   `json:"modelType"`
	Stereotypes  []string `json:"stereotypes"`
	ClassifierID string   `json:"classifierId,omitempty"`
}

// ModelRelationship mirrors io.github.venth.vpmcp.domain.ModelRelationshipDto.
type ModelRelationship struct {
	ID                string   `json:"id,omitempty"`
	ModelType         string   `json:"modelType,omitempty"`
	Name              string   `json:"name,omitempty"`
	Direction         string   `json:"direction"`
	OtherEndID        string   `json:"otherEndId,omitempty"`
	OtherEndName      string   `json:"otherEndName,omitempty"`
	OtherEndModelType string   `json:"otherEndModelType,omitempty"`
	Stereotypes       []string `json:"stereotypes,omitempty"`
}

// DiagramRef mirrors io.github.venth.vpmcp.domain.DiagramRefDto.
type DiagramRef struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	Type string `json:"type"`
}

// TaggedValue mirrors io.github.venth.vpmcp.domain.TaggedValueDto.
type TaggedValue struct {
	Name           string `json:"name"`
	Value          string `json:"value"`
	Type           string `json:"type"`
	ValueElementID string `json:"valueElementId,omitempty"`
	Stereotype     string `json:"stereotype,omitempty"`
}

// Parameter mirrors io.github.venth.vpmcp.domain.ParameterDto.
type Parameter struct {
	Name          string `json:"name"`
	Type          string `json:"type"`
	TypeElementID string `json:"typeElementId,omitempty"`
	Direction     string `json:"direction,omitempty"`
	Multiplicity  string `json:"multiplicity,omitempty"`
	DefaultValue  string `json:"defaultValue,omitempty"`
}

// OperationDetails mirrors io.github.venth.vpmcp.domain.OperationDetailsDto.
type OperationDetails struct {
	Visibility          string      `json:"visibility,omitempty"`
	ReturnType          string      `json:"returnType,omitempty"`
	ReturnTypeElementID string      `json:"returnTypeElementId,omitempty"`
	Parameters          []Parameter `json:"parameters,omitempty"`
	IsAbstract          bool        `json:"isAbstract,omitempty"`
	IsStatic            bool        `json:"isStatic,omitempty"`
	IsLeaf              bool        `json:"isLeaf,omitempty"`
	IsQuery             bool        `json:"isQuery,omitempty"`
	Scope               string      `json:"scope,omitempty"`
}

// AttributeDetails mirrors io.github.venth.vpmcp.domain.AttributeDetailsDto.
type AttributeDetails struct {
	Visibility    string `json:"visibility,omitempty"`
	Type          string `json:"type,omitempty"`
	TypeElementID string `json:"typeElementId,omitempty"`
	Multiplicity  string `json:"multiplicity,omitempty"`
	InitialValue  string `json:"initialValue,omitempty"`
	Scope         string `json:"scope,omitempty"`
	IsStatic      bool   `json:"isStatic,omitempty"`
	IsReadOnly    bool   `json:"isReadOnly,omitempty"`
	IsDerived     bool   `json:"isDerived,omitempty"`
}

// MessageDetails mirrors io.github.venth.vpmcp.domain.MessageDetailsDto.
type MessageDetails struct {
	MessageKind    string `json:"messageKind,omitempty"`
	SequenceNumber string `json:"sequenceNumber,omitempty"`
	Guard          string `json:"guard,omitempty"`
	OperationID    string `json:"operationId,omitempty"`
	OperationName  string `json:"operationName,omitempty"`
}

// CombinedFragmentOperand mirrors io.github.venth.vpmcp.domain.CombinedFragmentOperandDto.
type CombinedFragmentOperand struct {
	ID    string `json:"id"`
	Name  string `json:"name,omitempty"`
	Guard string `json:"guard,omitempty"`
}

// CombinedFragmentDetails mirrors io.github.venth.vpmcp.domain.CombinedFragmentDetailsDto.
type CombinedFragmentDetails struct {
	Operator           string                    `json:"operator,omitempty"`
	Operands           []CombinedFragmentOperand `json:"operands,omitempty"`
	CoveredLifelineIDs []string                  `json:"coveredLifelineIds,omitempty"`
}

// UseCaseExtensionPoint mirrors io.github.venth.vpmcp.domain.UseCaseExtensionPointDto.
type UseCaseExtensionPoint struct {
	ID             string `json:"id"`
	Name           string `json:"name"`
	SequenceNumber int    `json:"sequenceNumber"`
}

// UseCaseExtension mirrors io.github.venth.vpmcp.domain.UseCaseExtensionDto.
type UseCaseExtension struct {
	ID                      string        `json:"id"`
	Text                    string        `json:"text"`
	Type                    string        `json:"type"`
	ExtensionPointUseCaseID string        `json:"extensionPointUseCaseId,omitempty"`
	SubSteps                []UseCaseStep `json:"subSteps,omitempty"`
}

// UseCaseStep mirrors io.github.venth.vpmcp.domain.UseCaseStepDto.
type UseCaseStep struct {
	ID         string             `json:"id"`
	Text       string             `json:"text"`
	Type       string             `json:"type"`
	SubSteps   []UseCaseStep      `json:"subSteps,omitempty"`
	Extensions []UseCaseExtension `json:"extensions,omitempty"`
}

// UseCaseScenario mirrors io.github.venth.vpmcp.domain.UseCaseScenarioDto.
type UseCaseScenario struct {
	ID                string             `json:"id"`
	Name              string             `json:"name"`
	Steps             []UseCaseStep      `json:"steps,omitempty"`
	Extensions        []UseCaseExtension `json:"extensions,omitempty"`
	ActivityDiagramID string             `json:"activityDiagramId,omitempty"`
	SequenceDiagramID string             `json:"sequenceDiagramId,omitempty"`
}

// UseCaseFlowItem mirrors io.github.venth.vpmcp.domain.UseCaseFlowItemDto.
type UseCaseFlowItem struct {
	SequenceNumber int    `json:"sequenceNumber"`
	EventType      string `json:"eventType"`
	Value          string `json:"value"`
}

// UseCaseFlow mirrors io.github.venth.vpmcp.domain.UseCaseFlowDto.
type UseCaseFlow struct {
	Name           string            `json:"name"`
	InputHeader    string            `json:"inputHeader,omitempty"`
	ResponseHeader string            `json:"responseHeader,omitempty"`
	Items          []UseCaseFlowItem `json:"items,omitempty"`
}

// UseCaseDetails mirrors io.github.venth.vpmcp.domain.UseCaseDetailsDto.
type UseCaseDetails struct {
	PreConditions      string                  `json:"preConditions,omitempty"`
	PostConditions     string                  `json:"postConditions,omitempty"`
	Scenarios          []UseCaseScenario       `json:"scenarios,omitempty"`
	Flows              []UseCaseFlow           `json:"flows,omitempty"`
	ExtensionPoints    []UseCaseExtensionPoint `json:"extensionPoints,omitempty"`
	ScenariosTruncated bool                    `json:"scenariosTruncated,omitempty"`
}

// ElementSummary mirrors io.github.venth.vpmcp.domain.ElementSummaryDto.
type ElementSummary struct {
	ID           string   `json:"id"`
	Name         string   `json:"name"`
	ModelType    string   `json:"modelType"`
	ParentID     string   `json:"parentId"`
	Stereotypes  []string `json:"stereotypes"`
	ClassifierID string   `json:"classifierId,omitempty"`
}

// ElementSearchResult mirrors io.github.venth.vpmcp.domain.ElementSearchResultDto.
type ElementSearchResult struct {
	Items   []ElementSummary `json:"items"`
	Total   int              `json:"total"`
	Offset  int              `json:"offset"`
	Limit   int              `json:"limit"`
	HasMore bool             `json:"hasMore"`
}

// ElementTraceabilityLink mirrors io.github.venth.vpmcp.domain.ElementTraceabilityLinkDto.
type ElementTraceabilityLink struct {
	Kind             string `json:"kind"`
	ElementID        string `json:"element_id"`
	ElementName      string `json:"element_name"`
	ElementType      string `json:"element_type"`
	RelationshipID   string `json:"relationship_id,omitempty"`
	RelationshipType string `json:"relationship_type,omitempty"`
}

// ElementTraceability mirrors io.github.venth.vpmcp.domain.ElementTraceabilityDto.
type ElementTraceability struct {
	Upstream   []ElementTraceabilityLink `json:"upstream"`
	Downstream []ElementTraceabilityLink `json:"downstream"`
}

// ElementDetails mirrors io.github.venth.vpmcp.domain.ElementDetailsDto.
type ElementDetails struct {
	ID                     string                   `json:"id"`
	Name                   string                   `json:"name"`
	ModelType              string                   `json:"modelType"`
	ParentID               string                   `json:"parentId"`
	ChildIDs               []string                 `json:"childIds"`
	Stereotypes            []string                 `json:"stereotypes"`
	Documentation          string                   `json:"documentation"`
	Children               []ElementChildSummary    `json:"children,omitempty"`
	ChildrenTruncated      bool                     `json:"childrenTruncated,omitempty"`
	ClassifierID           string                   `json:"classifierId,omitempty"`
	Relationships          []ModelRelationship      `json:"relationships,omitempty"`
	RelationshipsTruncated bool                     `json:"relationshipsTruncated,omitempty"`
	Diagrams               []DiagramRef             `json:"diagrams,omitempty"`
	DiagramsTruncated      bool                     `json:"diagramsTruncated,omitempty"`
	SubDiagrams            []DiagramRef             `json:"subDiagrams,omitempty"`
	SubDiagramsTruncated   bool                     `json:"subDiagramsTruncated,omitempty"`
	TaggedValues           []TaggedValue            `json:"taggedValues,omitempty"`
	TaggedValuesTruncated  bool                     `json:"taggedValuesTruncated,omitempty"`
	Operation              *OperationDetails        `json:"operation,omitempty"`
	Attribute              *AttributeDetails        `json:"attribute,omitempty"`
	Message                *MessageDetails          `json:"message,omitempty"`
	UseCase                *UseCaseDetails          `json:"useCase,omitempty"`
	CombinedFragment       *CombinedFragmentDetails `json:"combinedFragment,omitempty"`
	Bpmn                   *BpmnDetails             `json:"bpmn,omitempty"`
	Traceability           *ElementTraceability     `json:"traceability,omitempty"`
	Activity               *ActivityDetails         `json:"activity,omitempty"`
	StateMachine           *StateMachineDetails     `json:"stateMachine,omitempty"`
	Component              *ComponentDetails        `json:"component,omitempty"`
	Deployment             *DeploymentDetails       `json:"deployment,omitempty"`
	Requirement            *RequirementDetails      `json:"requirement,omitempty"`
	TestCase               *TestCaseDetails         `json:"testCase,omitempty"`
}

// GetDiagramOptions controls optional payload fields returned by GET /diagrams/{id}.
type GetDiagramOptions struct {
	IncludeBounds bool
	IncludeDocs   bool
}

// GetElementOptions controls optional payload fields returned by GET /elements/{id}.
type GetElementOptions struct {
	IncludeChildren      bool
	IncludeRelationships bool
	IncludeDiagrams      bool
	IncludeTaggedValues  bool
	IncludeScenarios     bool
}

// SearchElementsOptions controls filtering and pagination for GET /elements/search.
type SearchElementsOptions struct {
	Query      string
	ModelType  string
	Stereotype string
	Limit      int
	Offset     int
}

// AttributeSpec is the JSON specification for UML Attribute properties.
type AttributeSpec struct {
	Visibility   *string `json:"visibility,omitempty"`
	Type         *string `json:"type,omitempty"`
	TypeID       *string `json:"typeId,omitempty"`
	Multiplicity *string `json:"multiplicity,omitempty"`
	InitialValue *string `json:"initialValue,omitempty"`
	IsStatic     *bool   `json:"isStatic,omitempty"`
}

// ParameterSpec is the JSON specification for a UML Operation parameter.
type ParameterSpec struct {
	Name         string  `json:"name"`
	Type         *string `json:"type,omitempty"`
	TypeID       *string `json:"typeId,omitempty"`
	Direction    *string `json:"direction,omitempty"`
	Multiplicity *string `json:"multiplicity,omitempty"`
	DefaultValue *string `json:"defaultValue,omitempty"`
}

// OperationSpec is the JSON specification for UML Operation properties.
// Parameters uses a pointer to a slice so nil omits the field (unchanged on update)
// while an empty slice pointer serializes as "parameters":[] (clear all).
type OperationSpec struct {
	Visibility   *string          `json:"visibility,omitempty"`
	ReturnType   *string          `json:"returnType,omitempty"`
	ReturnTypeID *string          `json:"returnTypeId,omitempty"`
	IsStatic     *bool            `json:"isStatic,omitempty"`
	IsAbstract   *bool            `json:"isAbstract,omitempty"`
	Parameters   *[]ParameterSpec `json:"parameters,omitempty"`
}

// BpmnSpec is the JSON specification for BPMN 2.0 Task, SubProcess, Event, Gateway, and Flow properties.
type BpmnSpec struct {
	TaskType            *string `json:"taskType,omitempty"`
	SubProcessType      *string `json:"subProcessType,omitempty"`
	LoopType            *string `json:"loopType,omitempty"`
	AdHoc               *bool   `json:"adHoc,omitempty"`
	TriggeredByEvent    *bool   `json:"triggeredByEvent,omitempty"`
	IsTransaction       *bool   `json:"isTransaction,omitempty"`
	IsForCompensation   *bool   `json:"isForCompensation,omitempty"`
	EventTrigger        *string `json:"eventTrigger,omitempty"`
	Interrupting        *bool   `json:"interrupting,omitempty"`
	Throwing            *bool   `json:"throwing,omitempty"`
	AttachedToID        *string `json:"attachedToId,omitempty"`
	GatewayType         *string `json:"gatewayType,omitempty"`
	GatewayDirection    *string `json:"gatewayDirection,omitempty"`
	ConditionType       *string `json:"conditionType,omitempty"`
	ConditionExpression *string `json:"conditionExpression,omitempty"`
	IsDefault           *bool   `json:"isDefault,omitempty"`
	MessageName         *string `json:"messageName,omitempty"`
}

// ActivitySpec is the JSON specification for UML Activity flow/partition properties.
type ActivitySpec struct {
	Guard        *string `json:"guard,omitempty"`
	RepresentsID *string `json:"representsId,omitempty"`
}

// StateMachineSpec is the JSON specification for UML State and Transition properties.
type StateMachineSpec struct {
	Entry      *string `json:"entry,omitempty"`
	DoActivity *string `json:"doActivity,omitempty"`
	Exit       *string `json:"exit,omitempty"`
	Trigger    *string `json:"trigger,omitempty"`
	Guard      *string `json:"guard,omitempty"`
	Effect     *string `json:"effect,omitempty"`
	Kind       *string `json:"kind,omitempty"`
}

// ComponentSpec is the JSON specification for UML Port and Component properties.
type ComponentSpec struct {
	TypeID                 *string `json:"typeId,omitempty"`
	Type                   *string `json:"type,omitempty"`
	IsService              *bool   `json:"isService,omitempty"`
	IsBehavior             *bool   `json:"isBehavior,omitempty"`
	IsConjugated           *bool   `json:"isConjugated,omitempty"`
	Multiplicity           *string `json:"multiplicity,omitempty"`
	Visibility             *string `json:"visibility,omitempty"`
	IndirectlyInstantiated *bool   `json:"indirectlyInstantiated,omitempty"`
}

// DeploymentSpec is the JSON specification for UML Node, Artifact, and DeploymentSpecification properties.
type DeploymentSpec struct {
	IsActive           *bool   `json:"isActive,omitempty"`
	FileName           *string `json:"fileName,omitempty"`
	DeploymentLocation *string `json:"deploymentLocation,omitempty"`
	ExecutionLocation  *string `json:"executionLocation,omitempty"`
}

// RequirementSpec is the JSON specification for SysML/VP Requirement properties.
type RequirementSpec struct {
	RequirementID *string `json:"requirementId,omitempty"`
	Text          *string `json:"text,omitempty"`
	Source        *string `json:"source,omitempty"`
	Kind          *string `json:"kind,omitempty"`
	VerifyMethod  *string `json:"verifyMethod,omitempty"`
	Risk          *string `json:"risk,omitempty"`
}

// TestCaseStepSpec is the JSON specification for a recursive TestCase step.
type TestCaseStepSpec struct {
	Name            *string            `json:"name,omitempty"`
	Procedure       *string            `json:"procedure,omitempty"`
	ExpectedResults *string            `json:"expectedResults,omitempty"`
	Steps           []TestCaseStepSpec `json:"steps,omitempty"`
}

// TestCaseSpec is the JSON specification for TestCase ordered steps.
// Steps uses a pointer to a slice so nil omits the field (preserves existing steps on update)
// while an empty slice pointer serializes as "steps":[] (clears all steps).
type TestCaseSpec struct {
	Steps *[]TestCaseStepSpec `json:"steps,omitempty"`
}

// UpdateElementRequest is the JSON request body for PATCH /elements/{id}.
type UpdateElementRequest struct {
	Name               *string           `json:"name,omitempty"`
	Documentation      *string           `json:"documentation,omitempty"`
	AddStereotypes     []string          `json:"addStereotypes,omitempty"`
	RemoveStereotypes  []string          `json:"removeStereotypes,omitempty"`
	SetTaggedValues    map[string]string `json:"setTaggedValues,omitempty"`
	RemoveTaggedValues []string          `json:"removeTaggedValues,omitempty"`
	Attribute          *AttributeSpec    `json:"attribute,omitempty"`
	Operation          *OperationSpec    `json:"operation,omitempty"`
	BaseClassifierID   *string           `json:"baseClassifierId,omitempty"`
	Bpmn               *BpmnSpec         `json:"bpmn,omitempty"`
	Activity           *ActivitySpec     `json:"activity,omitempty"`
	StateMachine       *StateMachineSpec `json:"stateMachine,omitempty"`
	Component          *ComponentSpec    `json:"component,omitempty"`
	Deployment         *DeploymentSpec   `json:"deployment,omitempty"`
	Requirement        *RequirementSpec  `json:"requirement,omitempty"`
	TestCase           *TestCaseSpec     `json:"testCase,omitempty"`
}

// CreateElementRequest is the JSON request body for POST /elements.
type CreateElementRequest struct {
	ModelType        string            `json:"modelType"`
	Name             string            `json:"name,omitempty"`
	ParentID         string            `json:"parentId,omitempty"`
	Documentation    string            `json:"documentation,omitempty"`
	Stereotypes      []string          `json:"stereotypes,omitempty"`
	Attribute        *AttributeSpec    `json:"attribute,omitempty"`
	Operation        *OperationSpec    `json:"operation,omitempty"`
	BaseClassifierID string            `json:"baseClassifierId,omitempty"`
	Bpmn             *BpmnSpec         `json:"bpmn,omitempty"`
	Activity         *ActivitySpec     `json:"activity,omitempty"`
	StateMachine     *StateMachineSpec `json:"stateMachine,omitempty"`
	Component        *ComponentSpec    `json:"component,omitempty"`
	Deployment       *DeploymentSpec   `json:"deployment,omitempty"`
	Requirement      *RequirementSpec  `json:"requirement,omitempty"`
	TestCase         *TestCaseSpec     `json:"testCase,omitempty"`
}

// AddDiagramNodeRequest is the JSON request body for POST /diagrams/{id}/nodes.
type AddDiagramNodeRequest struct {
	ModelElementID         string `json:"modelElementId"`
	X                      *int   `json:"x,omitempty"`
	Y                      *int   `json:"y,omitempty"`
	Width                  *int   `json:"width,omitempty"`
	Height                 *int   `json:"height,omitempty"`
	ParentDiagramElementID string `json:"parentDiagramElementId,omitempty"`
	Collapsed              *bool  `json:"collapsed,omitempty"`
	BlackBox               *bool  `json:"blackBox,omitempty"`
}

// CreateRelationshipRequest is the JSON request body for POST /relationships.
type CreateRelationshipRequest struct {
	RelationshipType string            `json:"relationshipType"`
	FromID           string            `json:"fromId"`
	ToID             string            `json:"toId"`
	Name             string            `json:"name,omitempty"`
	Documentation    string            `json:"documentation,omitempty"`
	Stereotypes      []string          `json:"stereotypes,omitempty"`
	DiagramID        string            `json:"diagramId,omitempty"`
	FromShapeID      string            `json:"fromShapeId,omitempty"`
	ToShapeID        string            `json:"toShapeId,omitempty"`
	MessageKind      string            `json:"messageKind,omitempty"`
	OperationID      string            `json:"operationId,omitempty"`
	Guard            string            `json:"guard,omitempty"`
	MessageY         *int              `json:"messageY,omitempty"`
	Bpmn             *BpmnSpec         `json:"bpmn,omitempty"`
	Activity         *ActivitySpec     `json:"activity,omitempty"`
	StateMachine     *StateMachineSpec `json:"stateMachine,omitempty"`
}

// CreatedRelationship mirrors the JSON response for POST /relationships.
type CreatedRelationship struct {
	ID            string               `json:"id"`
	ModelType     string               `json:"modelType"`
	Name          string               `json:"name"`
	FromID        string               `json:"fromId"`
	ToID          string               `json:"toId"`
	Stereotypes   []string             `json:"stereotypes"`
	Documentation string               `json:"documentation,omitempty"`
	DiagramID     string               `json:"diagramId,omitempty"`
	ConnectorID   string               `json:"connectorId,omitempty"`
	Message       *MessageDetails      `json:"message,omitempty"`
	Bpmn          *BpmnDetails         `json:"bpmn,omitempty"`
	Activity      *ActivityDetails     `json:"activity,omitempty"`
	StateMachine  *StateMachineDetails `json:"stateMachine,omitempty"`
	Deployment    *DeploymentDetails   `json:"deployment,omitempty"`
}

// CombinedFragmentOperandSpec defines an operand when creating a CombinedFragment.
type CombinedFragmentOperandSpec struct {
	Name  string `json:"name,omitempty"`
	Guard string `json:"guard,omitempty"`
}

// CreateCombinedFragmentRequest is the JSON request body for POST /combined-fragments.
type CreateCombinedFragmentRequest struct {
	DiagramID          string                        `json:"diagramId"`
	Name               string                        `json:"name,omitempty"`
	Operator           string                        `json:"operator"`
	Operands           []CombinedFragmentOperandSpec `json:"operands"`
	X                  *int                          `json:"x,omitempty"`
	Y                  *int                          `json:"y,omitempty"`
	Width              *int                          `json:"width,omitempty"`
	Height             *int                          `json:"height,omitempty"`
	CoveredLifelineIDs []string                      `json:"coveredLifelineIds,omitempty"`
	Documentation      string                        `json:"documentation,omitempty"`
}

// CreatedCombinedFragment mirrors the JSON response for POST /combined-fragments.
type CreatedCombinedFragment struct {
	DiagramID          string                    `json:"diagramId"`
	ElementID          string                    `json:"elementId"`
	ShapeID            string                    `json:"shapeId"`
	Name               string                    `json:"name"`
	Operator           string                    `json:"operator"`
	Operands           []CombinedFragmentOperand `json:"operands"`
	CoveredLifelineIDs []string                  `json:"coveredLifelineIds,omitempty"`
}

// DiagramElementRemoval mirrors the JSON response for DELETE /diagrams/{diagramId}/elements/{shapeId}.
type DiagramElementRemoval struct {
	DiagramID        string `json:"diagramId"`
	DiagramElementID string `json:"diagramElementId"`
	ShapeType        string `json:"shapeType"`
	ModelElementID   string `json:"modelElementId,omitempty"`
	Removed          bool   `json:"removed"`
	ModelPreserved   bool   `json:"modelPreserved"`
}

// ElementDeletion mirrors the JSON response for DELETE /elements/{id}.
type ElementDeletion struct {
	ID                      string `json:"id"`
	Name                    string `json:"name"`
	ModelType               string `json:"modelType"`
	Deleted                 bool   `json:"deleted"`
	RemovedChildCount       int    `json:"removedChildCount"`
	AffectedDiagramCount    int    `json:"affectedDiagramCount"`
	RemovedDiagramViewCount int    `json:"removedDiagramViewCount"`
}

// DiagramDeletion mirrors the JSON response for DELETE /diagrams/{id}.
type DiagramDeletion struct {
	ID                    string `json:"id"`
	Name                  string `json:"name"`
	DiagramType           string `json:"diagramType"`
	Deleted               bool   `json:"deleted"`
	RemovedShapeCount     int    `json:"removedShapeCount"`
	RemovedConnectorCount int    `json:"removedConnectorCount"`
}

// CreateDiagramRequest is the JSON request body for POST /diagrams.
type CreateDiagramRequest struct {
	DiagramType   string `json:"diagramType"`
	Name          string `json:"name"`
	Documentation string `json:"documentation,omitempty"`
}

// LinkSubdiagramRequest is the JSON request body for POST /elements/{id}/subdiagrams.
type LinkSubdiagramRequest struct {
	DiagramID string `json:"diagramId"`
}

// SubdiagramLink mirrors the JSON response for POST /elements/{id}/subdiagrams.
type SubdiagramLink struct {
	ElementID     string `json:"elementId"`
	DiagramID     string `json:"diagramId"`
	DiagramName   string `json:"diagramName"`
	DiagramType   string `json:"diagramType"`
	AlreadyLinked bool   `json:"alreadyLinked"`
}

// UpdateDiagramElementRequest is the JSON request body for PATCH /diagrams/{diagramId}/elements/{shapeId}.
type UpdateDiagramElementRequest struct {
	X                      *int    `json:"x,omitempty"`
	Y                      *int    `json:"y,omitempty"`
	Width                  *int    `json:"width,omitempty"`
	Height                 *int    `json:"height,omitempty"`
	ParentDiagramElementID *string `json:"parentDiagramElementId,omitempty"`
	Collapsed              *bool   `json:"collapsed,omitempty"`
	BlackBox               *bool   `json:"blackBox,omitempty"`
}

// LayoutDiagramRequest is the JSON request body for POST /diagrams/{id}/layout.
type LayoutDiagramRequest struct {
	LayoutType  string `json:"layoutType,omitempty"`
	Orientation string `json:"orientation,omitempty"`
}

// DiagramLayoutResult mirrors the JSON response for POST /diagrams/{id}/layout.
type DiagramLayoutResult struct {
	DiagramID    string `json:"diagramId"`
	LayoutType   string `json:"layoutType"`
	Orientation  string `json:"orientation"`
	ElementCount int    `json:"elementCount"`
}

// ExportDiagramImageOptions controls query parameters for GET /diagrams/{id}/export.
type ExportDiagramImageOptions struct {
	Format string
	Scale  *float64
}

// DiagramImageExport mirrors the JSON response for GET /diagrams/{id}/export.
type DiagramImageExport struct {
	DiagramID  string `json:"diagramId"`
	Format     string `json:"format"`
	MimeType   string `json:"mimeType"`
	Width      *int   `json:"width,omitempty"`
	Height     *int   `json:"height,omitempty"`
	DataBase64 string `json:"dataBase64,omitempty"`
	SVG        string `json:"svg,omitempty"`
}

// BpmnXmlExport mirrors io.github.venth.vpmcp.domain.BpmnXmlExportDto returned
// by GET /diagrams/{id}/bpmn-xml.
type BpmnXmlExport struct {
	DiagramID           string `json:"diagramId"`
	Format              string `json:"format"`
	MimeType            string `json:"mimeType"`
	IncludeVpExtensions bool   `json:"includeVpExtensions"`
	XML                 string `json:"xml"`
}

// DiagramViolation mirrors io.github.venth.vpmcp.domain.DiagramViolationDto.
type DiagramViolation struct {
	RuleID           string `json:"ruleId"`
	Severity         string `json:"severity"`
	Category         string `json:"category"`
	Message          string `json:"message"`
	Rationale        string `json:"rationale"`
	Suggestion       string `json:"suggestion"`
	DiagramElementID string `json:"diagramElementId,omitempty"`
	ModelElementID   string `json:"modelElementId,omitempty"`
	ElementName      string `json:"elementName,omitempty"`
	ElementType      string `json:"elementType,omitempty"`
}

// ValidationSummary mirrors io.github.venth.vpmcp.domain.ValidationSummaryDto.
type ValidationSummary struct {
	TotalCount     int `json:"totalCount"`
	ErrorCount     int `json:"errorCount"`
	WarningCount   int `json:"warningCount"`
	InfoCount      int `json:"infoCount"`
	FilteredCount  int `json:"filteredCount"`
	RulesEvaluated int `json:"rulesEvaluated"`
}

// DiagramValidationResult mirrors io.github.venth.vpmcp.domain.DiagramValidationResultDto.
type DiagramValidationResult struct {
	DiagramID   string             `json:"diagramId"`
	DiagramName string             `json:"diagramName"`
	DiagramType string             `json:"diagramType"`
	Valid       bool               `json:"valid"`
	Summary     ValidationSummary  `json:"summary"`
	Violations  []DiagramViolation `json:"violations"`
}

// ProjectInfo mirrors io.github.venth.vpmcp.domain.ProjectInfoDto.
type ProjectInfo struct {
	ProjectName         string         `json:"project_name"`
	HasProjectFile      bool           `json:"has_project_file"`
	ProjectFileName     string         `json:"project_file_name,omitempty"`
	Dirty               bool           `json:"dirty"`
	DiagramCount        int            `json:"diagram_count"`
	DiagramCountsByType map[string]int `json:"diagram_counts_by_type"`
	ModelElementCount   int            `json:"model_element_count"`
	VpEdition           string         `json:"vp_edition,omitempty"`
	Capabilities        *Capabilities  `json:"capabilities,omitempty"`
}

// ListPackagesOptions controls query parameters for GET /packages.
type ListPackagesOptions struct {
	RootElementID string
	MaxDepth      int
}

// PackageNode mirrors io.github.venth.vpmcp.domain.PackageNodeDto.
type PackageNode struct {
	ID                string        `json:"id"`
	Name              string        `json:"name"`
	ModelType         string        `json:"model_type"`
	ParentID          string        `json:"parent_id,omitempty"`
	ChildElementCount int           `json:"child_element_count"`
	DiagramViewCount  int           `json:"diagram_view_count"`
	TruncatedChildren bool          `json:"truncated_children"`
	Children          []PackageNode `json:"children"`
}

// PackageList mirrors io.github.venth.vpmcp.domain.PackageListDto.
type PackageList struct {
	RootElementID string        `json:"root_element_id,omitempty"`
	MaxDepth      int           `json:"max_depth"`
	Truncated     bool          `json:"truncated"`
	Packages      []PackageNode `json:"packages"`
}

// GetModelTreeOptions controls query parameters for GET /model-tree.
type GetModelTreeOptions struct {
	RootElementID  string
	MaxDepth       int
	Types          []string
	OffDiagramOnly bool
	MaxNodes       int
}

// ModelTreeNode mirrors io.github.venth.vpmcp.domain.ModelTreeNodeDto.
type ModelTreeNode struct {
	ID                string          `json:"id"`
	Name              string          `json:"name"`
	ModelType         string          `json:"model_type"`
	ParentID          string          `json:"parent_id,omitempty"`
	DiagramViewCount  int             `json:"diagram_view_count"`
	ChildCount        int             `json:"child_count"`
	TruncatedChildren bool            `json:"truncated_children"`
	MatchesFilter     *bool           `json:"matches_filter,omitempty"`
	Children          []ModelTreeNode `json:"children"`
}

// ModelTree mirrors io.github.venth.vpmcp.domain.ModelTreeDto.
type ModelTree struct {
	RootElementID string          `json:"root_element_id,omitempty"`
	MaxDepth      int             `json:"max_depth"`
	MaxNodes      int             `json:"max_nodes"`
	ReturnedNodes int             `json:"returned_nodes"`
	Truncated     bool            `json:"truncated"`
	Nodes         []ModelTreeNode `json:"nodes"`
}

// FindOrphanElementsOptions controls query parameters for GET /orphans.
type FindOrphanElementsOptions struct {
	RootElementID     string
	Types             []string
	IncludeDuplicates *bool
	DuplicateScope    string
}

// OrphanElement mirrors io.github.venth.vpmcp.domain.OrphanElementDto.
type OrphanElement struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	ModelType   string `json:"model_type"`
	ParentID    string `json:"parent_id,omitempty"`
	ParentName  string `json:"parent_name,omitempty"`
	PackagePath string `json:"package_path"`
}

// DuplicateElementRef mirrors io.github.venth.vpmcp.domain.DuplicateElementRefDto.
type DuplicateElementRef struct {
	ID               string `json:"id"`
	Name             string `json:"name"`
	ModelType        string `json:"model_type"`
	ParentID         string `json:"parent_id,omitempty"`
	PackagePath      string `json:"package_path"`
	DiagramViewCount int    `json:"diagram_view_count"`
}

// DuplicateGroup mirrors io.github.venth.vpmcp.domain.DuplicateGroupDto.
type DuplicateGroup struct {
	Name      string                `json:"name"`
	ModelType string                `json:"model_type"`
	ScopeKey  string                `json:"scope_key"`
	Elements  []DuplicateElementRef `json:"elements"`
}

// OrphanAuditResult mirrors io.github.venth.vpmcp.domain.OrphanAuditResultDto.
type OrphanAuditResult struct {
	ScannedCount    int               `json:"scanned_count"`
	OrphanCount     int               `json:"orphan_count"`
	Orphans         []OrphanElement   `json:"orphans"`
	DuplicateGroups *[]DuplicateGroup `json:"duplicate_groups,omitempty"`
}

// ProjectSaveResult mirrors io.github.venth.vpmcp.domain.ProjectSaveResultDto.
type ProjectSaveResult struct {
	Saved       bool   `json:"saved"`
	WasDirty    bool   `json:"was_dirty"`
	Dirty       bool   `json:"dirty"`
	ProjectName string `json:"project_name"`
}

// GetTraceabilityOptions controls query parameters for GET /elements/{id}/traceability.
type GetTraceabilityOptions struct {
	Direction string
	MaxDepth  int
	LinkKinds []string
	MaxNodes  int
}

// TraceabilityNode mirrors io.github.venth.vpmcp.domain.TraceabilityNodeDto.
type TraceabilityNode struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	ModelType   string `json:"model_type"`
	PackagePath string `json:"package_path"`
	Depth       int    `json:"depth"`
}

// TraceabilityLink mirrors io.github.venth.vpmcp.domain.TraceabilityLinkDto.
type TraceabilityLink struct {
	Kind             string `json:"kind"`
	SourceID         string `json:"source_id"`
	TargetID         string `json:"target_id"`
	RelationshipID   string `json:"relationship_id,omitempty"`
	Name             string `json:"name,omitempty"`
	Stereotype       string `json:"stereotype,omitempty"`
	RelationshipType string `json:"relationship_type,omitempty"`
}

// TraceabilityGraph mirrors io.github.venth.vpmcp.domain.TraceabilityGraphDto.
type TraceabilityGraph struct {
	RootElementID string             `json:"root_element_id"`
	Direction     string             `json:"direction"`
	MaxDepth      int                `json:"max_depth"`
	Truncated     bool               `json:"truncated"`
	Nodes         []TraceabilityNode `json:"nodes"`
	Links         []TraceabilityLink `json:"links"`
}

// CreateTraceabilityLinkRequest is the JSON request body for POST /traceability-links.
type CreateTraceabilityLinkRequest struct {
	SourceID      string `json:"source_id"`
	TargetID      string `json:"target_id"`
	Kind          string `json:"kind"`
	Name          string `json:"name,omitempty"`
	Documentation string `json:"documentation,omitempty"`
}

// CreateTraceabilityLinkResult mirrors io.github.venth.vpmcp.domain.CreateTraceabilityLinkResultDto.
type CreateTraceabilityLinkResult struct {
	Created        bool   `json:"created"`
	AlreadyExists  bool   `json:"already_exists"`
	Kind           string `json:"kind"`
	SourceID       string `json:"source_id"`
	TargetID       string `json:"target_id"`
	RelationshipID string `json:"relationship_id,omitempty"`
}

// DeleteTraceabilityLinkRequest holds query parameters for DELETE /traceability-links.
type DeleteTraceabilityLinkRequest struct {
	SourceID       string
	TargetID       string
	Kind           string
	RelationshipID string
}

// DeleteTraceabilityLinkResult mirrors io.github.venth.vpmcp.domain.DeleteTraceabilityLinkResultDto.
type DeleteTraceabilityLinkResult struct {
	Deleted        bool   `json:"deleted"`
	Kind           string `json:"kind"`
	SourceID       string `json:"source_id"`
	TargetID       string `json:"target_id"`
	RelationshipID string `json:"relationship_id,omitempty"`
}

// BatchOperation represents a single constructive step inside POST /batch.
type BatchOperation struct {
	Op     string         `json:"op"`
	Alias  string         `json:"alias,omitempty"`
	Params map[string]any `json:"params"`
}

// BatchMutateRequest is the JSON request body for POST /batch.
type BatchMutateRequest struct {
	DryRun     bool             `json:"dry_run,omitempty"`
	Operations []BatchOperation `json:"operations"`
}

// BatchOperationResult mirrors io.github.venth.vpmcp.domain.BatchOperationResultDto.
type BatchOperationResult struct {
	StepIndex int            `json:"step_index"`
	Op        string         `json:"op"`
	Alias     string         `json:"alias,omitempty"`
	ID        string         `json:"id,omitempty"`
	Result    map[string]any `json:"result"`
}

// BatchMutateResult mirrors io.github.venth.vpmcp.domain.BatchMutateResultDto.
type BatchMutateResult struct {
	DryRun         bool                   `json:"dry_run"`
	Validated      bool                   `json:"validated"`
	OperationCount int                    `json:"operation_count"`
	ExecutedCount  int                    `json:"executed_count"`
	Aliases        map[string]string      `json:"aliases"`
	Results        []BatchOperationResult `json:"results"`
}

type errorPayload struct {
	Status           int      `json:"status"`
	Error            string   `json:"error"`
	Code             string   `json:"code"`
	Message          string   `json:"message"`
	FailedStepIndex  *int     `json:"failed_step_index"`
	Op               string   `json:"op"`
	DryRun           *bool    `json:"dry_run"`
	RolledBack       *bool    `json:"rolled_back"`
	RollbackWarnings []string `json:"rollback_warnings"`
}
