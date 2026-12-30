// Package modeldiff provides pure Go validation, deterministic canonicalization,
// and dual-mode semantic diffing for Visual Paradigm snapshots.
package modeldiff

import (
	"bytes"
	"encoding/json"
	"fmt"
	"sort"
)

const (
	// SchemaVersion is the supported canonical snapshot schema version.
	SchemaVersion = 1

	// DanglingRef is the ID-free sentinel emitted when a wire payload contains
	// an unresolvable cross-entity reference ID during resilient canonicalization.
	DanglingRef = "~dangling"
)

// WireViolation describes a single structural or referential invariant violation
// detected in a raw vpclient.SnapshotWire payload.
type WireViolation struct {
	Code    string `json:"code"`
	Path    string `json:"path"`
	Message string `json:"message"`
}

func (v WireViolation) String() string {
	return fmt.Sprintf("[%s] %s: %s", v.Code, v.Path, v.Message)
}

// ProjectionViolation describes a mismatch between a project-scoped wire snapshot
// and a diagram-scoped wire snapshot projected onto that diagram's closed element set.
type ProjectionViolation struct {
	Code    string `json:"code"`
	Path    string `json:"path"`
	Message string `json:"message"`
}

func (v ProjectionViolation) String() string {
	return fmt.Sprintf("[%s] %s: %s", v.Code, v.Path, v.Message)
}

// CanonicalizeOptions configures canonicalization and snapshot normalization.
type CanonicalizeOptions struct {
	// StripIDs omits all vpId fields from the resulting canonical snapshot.
	StripIDs bool
	// IgnoreDocumentation strips documentation fields from elements, members, relationships, and diagrams.
	IgnoreDocumentation bool
	// IgnoreTaggedValues strips taggedValues from elements, members, and relationships.
	IgnoreTaggedValues bool
}

// CanonicalizeResult holds the canonical snapshot and any non-fatal warnings
// (for example, dangling reference IDs rewritten to DanglingRef).
type CanonicalizeResult struct {
	Snapshot Snapshot
	Warnings []string
}

// CompareMode selects the matching semantics used by Compare.
type CompareMode string

const (
	// ModeProject anchors matching on vpId first, falls back to exact semantic keys,
	// and applies a bounded rename heuristic inside identical (parentKey, modelType).
	ModeProject CompareMode = "project"

	// ModeGolden strips all vpIds and enforces 100% ID-independent exact semantic matching.
	ModeGolden CompareMode = "golden"
)

// CompareOptions configures semantic comparison between two canonical snapshots.
type CompareOptions struct {
	Mode                CompareMode
	IgnoreDocumentation bool
	IgnoreTaggedValues  bool
	// DiagramFilter restricts comparison to a single diagram matching key or name
	// along with its referenced elements, relationships, and artifact.
	DiagramFilter string
}

// ChangeKind classifies a single semantic difference.
type ChangeKind string

const (
	ChangeAdded     ChangeKind = "ADDED"
	ChangeRemoved   ChangeKind = "REMOVED"
	ChangeModified  ChangeKind = "MODIFIED"
	ChangeRenamed   ChangeKind = "RENAMED"
	ChangeMoved     ChangeKind = "MOVED"
	ChangeReordered ChangeKind = "REORDERED"
)

// DiffChange represents one deterministic difference record.
type DiffChange struct {
	Section   string     `json:"section"`
	EntityKey string     `json:"entityKey"`
	Kind      ChangeKind `json:"kind"`
	Inferred  bool       `json:"inferred,omitempty"`
	FieldPath string     `json:"fieldPath,omitempty"`
	Before    string     `json:"before,omitempty"`
	After     string     `json:"after,omitempty"`
}

// DiffSummary aggregates change counts by kind.
type DiffSummary struct {
	Added     int `json:"added"`
	Removed   int `json:"removed"`
	Modified  int `json:"modified"`
	Renamed   int `json:"renamed"`
	Moved     int `json:"moved"`
	Reordered int `json:"reordered"`
	Total     int `json:"total"`
}

// DiffReport is the structured result returned by Compare.
type DiffReport struct {
	Equal      bool         `json:"equal"`
	Mode       CompareMode  `json:"mode"`
	BeforeHash string       `json:"beforeHash"`
	AfterHash  string       `json:"afterHash"`
	Summary    DiffSummary  `json:"summary"`
	Changes    []DiffChange `json:"changes"`
}

// Snapshot is the canonical schemaVersion: 1 semantic snapshot.
type Snapshot struct {
	SchemaVersion int            `json:"schemaVersion"`
	ContentHash   string         `json:"contentHash,omitempty"`
	Scope         Scope          `json:"scope"`
	Metadata      Metadata       `json:"metadata"`
	Elements      []Element      `json:"elements,omitempty"`
	Relationships []Relationship `json:"relationships,omitempty"`
	Diagrams      []Diagram      `json:"diagrams,omitempty"`
	Artifacts     *Artifacts     `json:"artifacts,omitempty"`
}

// Scope describes whether the snapshot covers a project or a single diagram.
type Scope struct {
	Kind           string `json:"kind"`
	RootDiagramKey string `json:"rootDiagramKey,omitempty"`
}

// Metadata contains informational, non-hashed export metadata without timestamps or paths.
type Metadata struct {
	ProjectName   string `json:"projectName,omitempty"`
	VpVersion     string `json:"vpVersion,omitempty"`
	PluginVersion string `json:"pluginVersion,omitempty"`
}

// TaggedValue is a canonical typed tagged value with semantic target reference.
type TaggedValue struct {
	Name       string `json:"name"`
	Value      string `json:"value,omitempty"`
	Type       string `json:"type,omitempty"`
	TargetKey  string `json:"targetKey,omitempty"`
	Stereotype string `json:"stereotype,omitempty"`
}

// Parameter is an ordered canonical operation parameter.
type Parameter struct {
	Name         string `json:"name"`
	Type         string `json:"type,omitempty"`
	TypeKey      string `json:"typeKey,omitempty"`
	Direction    string `json:"direction,omitempty"`
	Multiplicity string `json:"multiplicity,omitempty"`
	DefaultValue string `json:"defaultValue,omitempty"`
}

// ClassifierDetails holds canonical UML classifier modifiers and ordered enum literals.
type ClassifierDetails struct {
	Visibility          string   `json:"visibility,omitempty"`
	IsAbstract          bool     `json:"isAbstract,omitempty"`
	IsLeaf              bool     `json:"isLeaf,omitempty"`
	IsActive            bool     `json:"isActive,omitempty"`
	EnumerationLiterals []string `json:"enumerationLiterals,omitempty"`
}

// Attribute holds a canonical UML attribute owned by a classifier.
type Attribute struct {
	VpID          string        `json:"vpId,omitempty"`
	Name          string        `json:"name"`
	Visibility    string        `json:"visibility,omitempty"`
	Type          string        `json:"type,omitempty"`
	TypeKey       string        `json:"typeKey,omitempty"`
	Multiplicity  string        `json:"multiplicity,omitempty"`
	InitialValue  string        `json:"initialValue,omitempty"`
	Scope         string        `json:"scope,omitempty"`
	IsStatic      bool          `json:"isStatic,omitempty"`
	IsReadOnly    bool          `json:"isReadOnly,omitempty"`
	IsDerived     bool          `json:"isDerived,omitempty"`
	Stereotypes   []string      `json:"stereotypes,omitempty"`
	Documentation string        `json:"documentation,omitempty"`
	TaggedValues  []TaggedValue `json:"taggedValues,omitempty"`
}

// Operation holds a canonical UML operation owned by a classifier.
type Operation struct {
	VpID          string        `json:"vpId,omitempty"`
	Name          string        `json:"name"`
	Visibility    string        `json:"visibility,omitempty"`
	ReturnType    string        `json:"returnType,omitempty"`
	ReturnTypeKey string        `json:"returnTypeKey,omitempty"`
	Parameters    []Parameter   `json:"parameters,omitempty"`
	IsAbstract    bool          `json:"isAbstract,omitempty"`
	IsStatic      bool          `json:"isStatic,omitempty"`
	IsLeaf        bool          `json:"isLeaf,omitempty"`
	IsQuery       bool          `json:"isQuery,omitempty"`
	Scope         string        `json:"scope,omitempty"`
	Stereotypes   []string      `json:"stereotypes,omitempty"`
	Documentation string        `json:"documentation,omitempty"`
	TaggedValues  []TaggedValue `json:"taggedValues,omitempty"`
}

// CombinedFragmentOperand is an ordered canonical operand of a CombinedFragment.
type CombinedFragmentOperand struct {
	Name  string `json:"name,omitempty"`
	Guard string `json:"guard,omitempty"`
}

// CombinedFragmentDetails holds canonical CombinedFragment metadata.
type CombinedFragmentDetails struct {
	Operator            string                    `json:"operator,omitempty"`
	Operands            []CombinedFragmentOperand `json:"operands,omitempty"`
	CoveredLifelineKeys []string                  `json:"coveredLifelineKeys,omitempty"`
}

// BpmnDetails holds canonical BPMN 2.0 metadata with semantic key references.
type BpmnDetails struct {
	ElementKind         string `json:"elementKind,omitempty"`
	BlackBox            bool   `json:"blackBox,omitempty"`
	MultiInstance       bool   `json:"multiInstance,omitempty"`
	PoolKey             string `json:"poolKey,omitempty"`
	ParentLaneKey       string `json:"parentLaneKey,omitempty"`
	TaskType            string `json:"taskType,omitempty"`
	SubProcessType      string `json:"subProcessType,omitempty"`
	LoopType            string `json:"loopType,omitempty"`
	AdHoc               bool   `json:"adHoc,omitempty"`
	TriggeredByEvent    bool   `json:"triggeredByEvent,omitempty"`
	IsTransaction       bool   `json:"isTransaction,omitempty"`
	IsForCompensation   bool   `json:"isForCompensation,omitempty"`
	CalledElementKey    string `json:"calledElementKey,omitempty"`
	CalledElementName   string `json:"calledElementName,omitempty"`
	EventPosition       string `json:"eventPosition,omitempty"`
	EventTrigger        string `json:"eventTrigger,omitempty"`
	Interrupting        *bool  `json:"interrupting,omitempty"`
	Throwing            *bool  `json:"throwing,omitempty"`
	AttachedToKey       string `json:"attachedToKey,omitempty"`
	GatewayType         string `json:"gatewayType,omitempty"`
	GatewayDirection    string `json:"gatewayDirection,omitempty"`
	ConditionType       string `json:"conditionType,omitempty"`
	ConditionExpression string `json:"conditionExpression,omitempty"`
	IsDefault           bool   `json:"isDefault,omitempty"`
	MessageKey          string `json:"messageKey,omitempty"`
	MessageName         string `json:"messageName,omitempty"`
}

// ActivityDetails holds canonical UML Activity metadata with semantic key references.
type ActivityDetails struct {
	PartitionKey         string   `json:"partitionKey,omitempty"`
	RepresentsKey        string   `json:"representsKey,omitempty"`
	ContainedElementKeys []string `json:"containedElementKeys,omitempty"`
	Guard                string   `json:"guard,omitempty"`
}

// StateMachineDetails holds canonical UML State / Transition metadata.
type StateMachineDetails struct {
	Entry           string `json:"entry,omitempty"`
	DoActivity      string `json:"doActivity,omitempty"`
	Exit            string `json:"exit,omitempty"`
	PseudoStateKind string `json:"pseudoStateKind,omitempty"`
	IsComposite     bool   `json:"isComposite,omitempty"`
	Trigger         string `json:"trigger,omitempty"`
	Guard           string `json:"guard,omitempty"`
	Effect          string `json:"effect,omitempty"`
	Kind            string `json:"kind,omitempty"`
}

// ComponentDetails holds canonical UML Port / Component metadata.
type ComponentDetails struct {
	IsService              bool   `json:"isService,omitempty"`
	IsBehavior             bool   `json:"isBehavior,omitempty"`
	IsConjugated           bool   `json:"isConjugated,omitempty"`
	TypeKey                string `json:"typeKey,omitempty"`
	TypeName               string `json:"typeName,omitempty"`
	OwnerKey               string `json:"ownerKey,omitempty"`
	Multiplicity           string `json:"multiplicity,omitempty"`
	Visibility             string `json:"visibility,omitempty"`
	IndirectlyInstantiated bool   `json:"indirectlyInstantiated,omitempty"`
}

// ComponentEdgeDetails holds canonical Component connector edge kind metadata.
type ComponentEdgeDetails struct {
	Kind string `json:"kind,omitempty"`
}

// DeploymentDetails holds canonical UML Deployment metadata.
type DeploymentDetails struct {
	FileName           string `json:"fileName,omitempty"`
	DeploymentLocation string `json:"deploymentLocation,omitempty"`
	ExecutionLocation  string `json:"executionLocation,omitempty"`
	IsActive           bool   `json:"isActive,omitempty"`
	IsManifestation    bool   `json:"isManifestation,omitempty"`
}

// RequirementDetails holds canonical SysML/VP Requirement metadata.
type RequirementDetails struct {
	RequirementID        string `json:"requirementId,omitempty"`
	Text                 string `json:"text,omitempty"`
	Source               string `json:"source,omitempty"`
	Kind                 string `json:"kind,omitempty"`
	VerifyMethod         string `json:"verifyMethod,omitempty"`
	Risk                 string `json:"risk,omitempty"`
	ParentRequirementKey string `json:"parentRequirementKey,omitempty"`
}

// TestCaseStep holds an ordered recursive canonical TestCase step.
type TestCaseStep struct {
	Name            string         `json:"name,omitempty"`
	Procedure       string         `json:"procedure,omitempty"`
	ExpectedResults string         `json:"expectedResults,omitempty"`
	Steps           []TestCaseStep `json:"steps,omitempty"`
}

// TestCaseDetails holds canonical TestCase metadata.
type TestCaseDetails struct {
	ModelKey  string         `json:"modelKey,omitempty"`
	ModelName string         `json:"modelName,omitempty"`
	Steps     []TestCaseStep `json:"steps,omitempty"`
}

// Element holds a canonical model element with inline owned features.
type Element struct {
	Key              string                   `json:"key"`
	VpID             string                   `json:"vpId,omitempty"`
	ModelType        string                   `json:"modelType"`
	Name             string                   `json:"name,omitempty"`
	ParentKey        string                   `json:"parentKey,omitempty"`
	Documentation    string                   `json:"documentation,omitempty"`
	Stereotypes      []string                 `json:"stereotypes,omitempty"`
	TaggedValues     []TaggedValue            `json:"taggedValues,omitempty"`
	ClassifierKey    string                   `json:"classifierKey,omitempty"`
	SubDiagramKeys   []string                 `json:"subDiagramKeys,omitempty"`
	Classifier       *ClassifierDetails       `json:"classifier,omitempty"`
	Attributes       []Attribute              `json:"attributes,omitempty"`
	Operations       []Operation              `json:"operations,omitempty"`
	CombinedFragment *CombinedFragmentDetails `json:"combinedFragment,omitempty"`
	Bpmn             *BpmnDetails             `json:"bpmn,omitempty"`
	Activity         *ActivityDetails         `json:"activity,omitempty"`
	StateMachine     *StateMachineDetails     `json:"stateMachine,omitempty"`
	Component        *ComponentDetails        `json:"component,omitempty"`
	Deployment       *DeploymentDetails       `json:"deployment,omitempty"`
	Requirement      *RequirementDetails      `json:"requirement,omitempty"`
	TestCase         *TestCaseDetails         `json:"testCase,omitempty"`
}

// AssociationEnd holds canonical UML AssociationEnd metadata.
type AssociationEnd struct {
	Name            string `json:"name,omitempty"`
	Multiplicity    string `json:"multiplicity,omitempty"`
	AggregationKind string `json:"aggregationKind,omitempty"`
	Navigable       *bool  `json:"navigable,omitempty"`
	Visibility      string `json:"visibility,omitempty"`
	IsLeaf          bool   `json:"isLeaf,omitempty"`
}

// ExtendDetails holds canonical Use Case Extend relationship metadata.
type ExtendDetails struct {
	Condition          string `json:"condition,omitempty"`
	ExtensionPointName string `json:"extensionPointName,omitempty"`
}

// MessageDetails holds canonical Sequence Diagram Message metadata.
type MessageDetails struct {
	MessageKind    string `json:"messageKind,omitempty"`
	SequenceNumber string `json:"sequenceNumber,omitempty"`
	Guard          string `json:"guard,omitempty"`
	OperationKey   string `json:"operationKey,omitempty"`
	OperationName  string `json:"operationName,omitempty"`
}

// Relationship holds a canonical model relationship or traceability link.
type Relationship struct {
	Key           string                `json:"key"`
	VpID          string                `json:"vpId,omitempty"`
	ModelType     string                `json:"modelType"`
	Name          string                `json:"name,omitempty"`
	SourceKey     string                `json:"sourceKey,omitempty"`
	TargetKey     string                `json:"targetKey,omitempty"`
	Stereotypes   []string              `json:"stereotypes,omitempty"`
	Documentation string                `json:"documentation,omitempty"`
	TaggedValues  []TaggedValue         `json:"taggedValues,omitempty"`
	IsDerived     bool                  `json:"isDerived,omitempty"`
	FromEnd       *AssociationEnd       `json:"fromEnd,omitempty"`
	ToEnd         *AssociationEnd       `json:"toEnd,omitempty"`
	Extend        *ExtendDetails        `json:"extend,omitempty"`
	Bpmn          *BpmnDetails          `json:"bpmn,omitempty"`
	Activity      *ActivityDetails      `json:"activity,omitempty"`
	StateMachine  *StateMachineDetails  `json:"stateMachine,omitempty"`
	Message       *MessageDetails       `json:"message,omitempty"`
	Component     *ComponentEdgeDetails `json:"component,omitempty"`
	Deployment    *DeploymentDetails    `json:"deployment,omitempty"`
}

// DiagramNode holds a canonical diagram view node with view-backed semantics only.
type DiagramNode struct {
	NodeKey       string `json:"nodeKey"`
	ElementKey    string `json:"elementKey,omitempty"`
	ShapeType     string `json:"shapeType"`
	ParentNodeKey string `json:"parentNodeKey,omitempty"`
	BlackBox      bool   `json:"blackBox,omitempty"`
	Collapsed     bool   `json:"collapsed,omitempty"`
}

// DiagramEdge holds a canonical diagram edge projection.
type DiagramEdge struct {
	ModelType       string   `json:"modelType"`
	RelationshipKey string   `json:"relationshipKey,omitempty"`
	SourceNodeKey   string   `json:"sourceNodeKey,omitempty"`
	TargetNodeKey   string   `json:"targetNodeKey,omitempty"`
	Name            string   `json:"name,omitempty"`
	Stereotypes     []string `json:"stereotypes,omitempty"`
	SequenceIndex   *int     `json:"sequenceIndex,omitempty"`
}

// Diagram holds a canonical diagram projection.
type Diagram struct {
	Key           string        `json:"key"`
	VpID          string        `json:"vpId,omitempty"`
	DiagramType   string        `json:"diagramType"`
	Name          string        `json:"name,omitempty"`
	Documentation string        `json:"documentation,omitempty"`
	ArtifactRef   string        `json:"artifactRef,omitempty"`
	Nodes         []DiagramNode `json:"nodes,omitempty"`
	Edges         []DiagramEdge `json:"edges,omitempty"`
}

// DecisionTableEntry is a condition or action column/row in a DecisionTable artifact.
type DecisionTableEntry struct {
	Index       int    `json:"index"`
	Name        string `json:"name,omitempty"`
	Description string `json:"description,omitempty"`
	Filter      string `json:"filter,omitempty"`
}

// DecisionTableCell holds a single condition or action cell value within a rule.
type DecisionTableCell struct {
	Value       string `json:"value,omitempty"`
	Description string `json:"description,omitempty"`
}

// DecisionTableRule holds an ordered rule in a DecisionTable artifact.
type DecisionTableRule struct {
	Index           int                          `json:"index"`
	Name            string                       `json:"name,omitempty"`
	Description     string                       `json:"description,omitempty"`
	ConditionValues map[string]DecisionTableCell `json:"conditionValues,omitempty"`
	ActionValues    map[string]DecisionTableCell `json:"actionValues,omitempty"`
}

// DecisionTable represents a canonical IDTB* Decision Table artifact.
type DecisionTable struct {
	Key        string               `json:"key"`
	VpID       string               `json:"vpId,omitempty"`
	DiagramKey string               `json:"diagramKey,omitempty"`
	Name       string               `json:"name,omitempty"`
	Conditions []DecisionTableEntry `json:"conditions,omitempty"`
	Actions    []DecisionTableEntry `json:"actions,omitempty"`
	Rules      []DecisionTableRule  `json:"rules,omitempty"`
}

// UseCaseFlowArtifact is the reserved canonical artifact container for Use Case flows.
type UseCaseFlowArtifact struct {
	Key              string          `json:"key"`
	VpID             string          `json:"vpId,omitempty"`
	OwningUseCaseKey string          `json:"owningUseCaseKey,omitempty"`
	PreConditions    string          `json:"preConditions,omitempty"`
	PostConditions   string          `json:"postConditions,omitempty"`
	ExtensionPoints  json.RawMessage `json:"extensionPoints,omitempty"`
	Scenarios        json.RawMessage `json:"scenarios,omitempty"`
	Flows            json.RawMessage `json:"flows,omitempty"`
}

// BusinessRuleArtifact is the reserved canonical artifact container for Business Rules.
type BusinessRuleArtifact struct {
	Key              string `json:"key"`
	VpID             string `json:"vpId,omitempty"`
	DiagramKey       string `json:"diagramKey,omitempty"`
	Name             string `json:"name,omitempty"`
	RuleText         string `json:"ruleText,omitempty"`
	RuleType         string `json:"ruleType,omitempty"`
	EnforcementLevel string `json:"enforcementLevel,omitempty"`
	Documentation    string `json:"documentation,omitempty"`
}

// Artifacts holds forward-compatible structured non-graph artifacts.
// Unknown top-level keys under artifacts are preserved in Extra across JSON round-trips
// and included in contentHash computation.
type Artifacts struct {
	DecisionTables []DecisionTable            `json:"decisionTables,omitempty"`
	UseCaseFlows   []UseCaseFlowArtifact      `json:"useCaseFlows,omitempty"`
	BusinessRules  []BusinessRuleArtifact     `json:"businessRules,omitempty"`
	Extra          map[string]json.RawMessage `json:"-"`
}

// IsEmpty reports whether the artifacts container holds no entries or extra keys.
func (a *Artifacts) IsEmpty() bool {
	if a == nil {
		return true
	}
	return len(a.DecisionTables) == 0 &&
		len(a.UseCaseFlows) == 0 &&
		len(a.BusinessRules) == 0 &&
		len(a.Extra) == 0
}

// MarshalJSON writes Artifacts with sorted top-level keys and preserved Extra entries.
func (a Artifacts) MarshalJSON() ([]byte, error) {
	fields := make(map[string]json.RawMessage)
	if len(a.DecisionTables) > 0 {
		raw, err := json.Marshal(a.DecisionTables)
		if err != nil {
			return nil, err
		}
		fields["decisionTables"] = raw
	}
	if len(a.UseCaseFlows) > 0 {
		raw, err := json.Marshal(a.UseCaseFlows)
		if err != nil {
			return nil, err
		}
		fields["useCaseFlows"] = raw
	}
	if len(a.BusinessRules) > 0 {
		raw, err := json.Marshal(a.BusinessRules)
		if err != nil {
			return nil, err
		}
		fields["businessRules"] = raw
	}
	for k, v := range a.Extra {
		if k == "decisionTables" || k == "useCaseFlows" || k == "businessRules" {
			continue
		}
		norm, err := canonicalizeRawJSON(v)
		if err != nil {
			return nil, fmt.Errorf("artifacts.%s: %w", k, err)
		}
		fields[k] = norm
	}

	keys := make([]string, 0, len(fields))
	for k := range fields {
		keys = append(keys, k)
	}
	sort.Strings(keys)

	var buf bytes.Buffer
	buf.WriteByte('{')
	for i, k := range keys {
		if i > 0 {
			buf.WriteByte(',')
		}
		kb, err := json.Marshal(k)
		if err != nil {
			return nil, err
		}
		buf.Write(kb)
		buf.WriteByte(':')
		buf.Write(fields[k])
	}
	buf.WriteByte('}')
	return buf.Bytes(), nil
}

// UnmarshalJSON decodes known artifact families while preserving any unknown keys in Extra.
func (a *Artifacts) UnmarshalJSON(data []byte) error {
	trimmed := bytes.TrimSpace(data)
	if len(trimmed) == 0 || bytes.Equal(trimmed, []byte("null")) {
		*a = Artifacts{}
		return nil
	}
	var rawMap map[string]json.RawMessage
	if err := json.Unmarshal(trimmed, &rawMap); err != nil {
		return err
	}
	var out Artifacts
	for k, v := range rawMap {
		switch k {
		case "decisionTables":
			if err := json.Unmarshal(v, &out.DecisionTables); err != nil {
				return fmt.Errorf("artifacts.decisionTables: %w", err)
			}
		case "useCaseFlows":
			if err := json.Unmarshal(v, &out.UseCaseFlows); err != nil {
				return fmt.Errorf("artifacts.useCaseFlows: %w", err)
			}
		case "businessRules":
			if err := json.Unmarshal(v, &out.BusinessRules); err != nil {
				return fmt.Errorf("artifacts.businessRules: %w", err)
			}
		default:
			if out.Extra == nil {
				out.Extra = make(map[string]json.RawMessage)
			}
			norm, err := canonicalizeRawJSON(v)
			if err != nil {
				return fmt.Errorf("artifacts.%s: %w", k, err)
			}
			out.Extra[k] = norm
		}
	}
	*a = out
	return nil
}

func canonicalizeRawJSON(raw json.RawMessage) (json.RawMessage, error) {
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 {
		return json.RawMessage("null"), nil
	}
	dec := json.NewDecoder(bytes.NewReader(trimmed))
	dec.UseNumber()
	var v any
	if err := dec.Decode(&v); err != nil {
		return nil, err
	}
	var buf bytes.Buffer
	if err := writeCanonicalValue(&buf, v); err != nil {
		return nil, err
	}
	return json.RawMessage(buf.Bytes()), nil
}

func writeCanonicalValue(buf *bytes.Buffer, v any) error {
	switch val := v.(type) {
	case nil:
		buf.WriteString("null")
	case bool:
		if val {
			buf.WriteString("true")
		} else {
			buf.WriteString("false")
		}
	case json.Number:
		buf.WriteString(val.String())
	case string:
		b, err := json.Marshal(val)
		if err != nil {
			return err
		}
		buf.Write(b)
	case []any:
		buf.WriteByte('[')
		for i, item := range val {
			if i > 0 {
				buf.WriteByte(',')
			}
			if err := writeCanonicalValue(buf, item); err != nil {
				return err
			}
		}
		buf.WriteByte(']')
	case map[string]any:
		keys := make([]string, 0, len(val))
		for k := range val {
			keys = append(keys, k)
		}
		sort.Strings(keys)
		buf.WriteByte('{')
		for i, k := range keys {
			if i > 0 {
				buf.WriteByte(',')
			}
			kb, err := json.Marshal(k)
			if err != nil {
				return err
			}
			buf.Write(kb)
			buf.WriteByte(':')
			if err := writeCanonicalValue(buf, val[k]); err != nil {
				return err
			}
		}
		buf.WriteByte('}')
	default:
		b, err := json.Marshal(val)
		if err != nil {
			return err
		}
		var reparsed any
		dec := json.NewDecoder(bytes.NewReader(b))
		dec.UseNumber()
		if err := dec.Decode(&reparsed); err != nil {
			return err
		}
		return writeCanonicalValue(buf, reparsed)
	}
	return nil
}
