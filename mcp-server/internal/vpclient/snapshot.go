package vpclient

import (
	"context"
	"errors"
	"net/http"
	"net/url"
	"strconv"
	"strings"
)

// SnapshotOptions controls optional payload fields returned by GET /snapshot and
// GET /diagrams/{id}/snapshot. Nil pointers omit the query parameter so the Java
// bridge applies its default (true for both includeDocs and includeTaggedValues).
type SnapshotOptions struct {
	IncludeDocs         *bool
	IncludeTaggedValues *bool
}

// Reference ID fields across SnapshotWire for Slice 2 (internal/modeldiff) canonicalization:
//   - SnapshotScope.RootDiagramID
//   - SnapshotElement.ID, ParentID, ClassifierID, SubDiagramIDs
//   - SnapshotElement.Attributes[].ID, TypeElementID, TaggedValues[].ValueElementID
//   - SnapshotElement.Operations[].ID, ReturnTypeElementID, Parameters[].TypeElementID, TaggedValues[].ValueElementID
//   - SnapshotElement.TaggedValues[].ValueElementID
//   - SnapshotElement.CombinedFragment.Operands[].ID, CoveredLifelineIDs
//   - SnapshotElement.Bpmn.PoolID, ParentLaneID, CalledElementID, AttachedToID, MessageID
//   - SnapshotElement.Activity.PartitionID, RepresentsID, ContainedElementIDs
//   - SnapshotElement.Component.TypeID, OwnerID
//   - SnapshotElement.Requirement.ParentRequirementID
//   - SnapshotElement.TestCase.ModelID
//   - SnapshotRelationship.ID, SourceID, TargetID, TaggedValues[].ValueElementID
//   - SnapshotRelationship.Extend.ExtensionPointID
//   - SnapshotRelationship.Message.OperationID
//   - SnapshotRelationship.Bpmn.PoolID, ParentLaneID, CalledElementID, AttachedToID, MessageID
//   - SnapshotRelationship.Activity.PartitionID, RepresentsID, ContainedElementIDs
//   - SnapshotDiagram.ID
//   - SnapshotDiagram.Nodes[].NodeID, ElementID, ParentNodeID
//   - SnapshotDiagram.Edges[].EdgeID, RelationshipID, SourceNodeID, TargetNodeID

// SnapshotWire mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotWireDto.
type SnapshotWire struct {
	WireVersion        int                     `json:"wireVersion"`
	Scope              SnapshotScope           `json:"scope"`
	Metadata           SnapshotMetadata        `json:"metadata"`
	Elements           []SnapshotElement       `json:"elements"`
	Relationships      []SnapshotRelationship  `json:"relationships"`
	Diagrams           []SnapshotDiagram       `json:"diagrams"`
	ReferencedDiagrams []WireReferencedDiagram `json:"referencedDiagrams,omitempty"`
	Artifacts          map[string]any          `json:"artifacts"`
}

// WireReferencedDiagram mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotReferencedDiagramDto.
type WireReferencedDiagram struct {
	ID          string `json:"id"`
	DiagramType string `json:"diagramType"`
	Name        string `json:"name"`
}

// SnapshotScope mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotScopeDto.
type SnapshotScope struct {
	Kind          string `json:"kind"`
	RootDiagramID string `json:"rootDiagramId,omitempty"`
}

// SnapshotMetadata mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotMetadataDto.
type SnapshotMetadata struct {
	ProjectName   string `json:"projectName"`
	VpVersion     string `json:"vpVersion,omitempty"`
	PluginVersion string `json:"pluginVersion,omitempty"`
}

// SnapshotClassifierDetails mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotClassifierDetailsDto.
type SnapshotClassifierDetails struct {
	Visibility          string   `json:"visibility,omitempty"`
	IsAbstract          *bool    `json:"isAbstract,omitempty"`
	IsLeaf              *bool    `json:"isLeaf,omitempty"`
	IsActive            *bool    `json:"isActive,omitempty"`
	EnumerationLiterals []string `json:"enumerationLiterals,omitempty"`
}

// SnapshotAttribute mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotAttributeDto.
type SnapshotAttribute struct {
	ID            string        `json:"id"`
	Name          string        `json:"name"`
	Visibility    string        `json:"visibility,omitempty"`
	Type          string        `json:"type,omitempty"`
	TypeElementID string        `json:"typeElementId,omitempty"`
	Multiplicity  string        `json:"multiplicity,omitempty"`
	InitialValue  string        `json:"initialValue,omitempty"`
	Scope         string        `json:"scope,omitempty"`
	IsStatic      *bool         `json:"isStatic,omitempty"`
	IsReadOnly    *bool         `json:"isReadOnly,omitempty"`
	IsDerived     *bool         `json:"isDerived,omitempty"`
	Stereotypes   []string      `json:"stereotypes"`
	Documentation string        `json:"documentation,omitempty"`
	TaggedValues  []TaggedValue `json:"taggedValues,omitempty"`
}

// SnapshotOperation mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotOperationDto.
type SnapshotOperation struct {
	ID                  string        `json:"id"`
	Name                string        `json:"name"`
	Visibility          string        `json:"visibility,omitempty"`
	ReturnType          string        `json:"returnType,omitempty"`
	ReturnTypeElementID string        `json:"returnTypeElementId,omitempty"`
	Parameters          []Parameter   `json:"parameters,omitempty"`
	IsAbstract          *bool         `json:"isAbstract,omitempty"`
	IsStatic            *bool         `json:"isStatic,omitempty"`
	IsLeaf              *bool         `json:"isLeaf,omitempty"`
	IsQuery             *bool         `json:"isQuery,omitempty"`
	Scope               string        `json:"scope,omitempty"`
	Stereotypes         []string      `json:"stereotypes"`
	Documentation       string        `json:"documentation,omitempty"`
	TaggedValues        []TaggedValue `json:"taggedValues,omitempty"`
}

// SnapshotElement mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotElementDto.
type SnapshotElement struct {
	ID               string                     `json:"id"`
	ModelType        string                     `json:"modelType"`
	Name             string                     `json:"name"`
	ParentID         string                     `json:"parentId,omitempty"`
	Documentation    string                     `json:"documentation,omitempty"`
	Stereotypes      []string                   `json:"stereotypes"`
	TaggedValues     []TaggedValue              `json:"taggedValues,omitempty"`
	ClassifierID     string                     `json:"classifierId,omitempty"`
	SubDiagramIDs    []string                   `json:"subDiagramIds"`
	Classifier       *SnapshotClassifierDetails `json:"classifier,omitempty"`
	Attributes       []SnapshotAttribute        `json:"attributes,omitempty"`
	Operations       []SnapshotOperation        `json:"operations,omitempty"`
	CombinedFragment *CombinedFragmentDetails   `json:"combinedFragment,omitempty"`
	Bpmn             *BpmnDetails               `json:"bpmn,omitempty"`
	Activity         *ActivityDetails           `json:"activity,omitempty"`
	StateMachine     *StateMachineDetails       `json:"stateMachine,omitempty"`
	Component        *ComponentDetails          `json:"component,omitempty"`
	Deployment       *DeploymentDetails         `json:"deployment,omitempty"`
	Requirement      *RequirementDetails        `json:"requirement,omitempty"`
	TestCase         *TestCaseDetails           `json:"testCase,omitempty"`
}

// SnapshotAssociationEnd mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotAssociationEndDto.
type SnapshotAssociationEnd struct {
	Name            string `json:"name,omitempty"`
	Multiplicity    string `json:"multiplicity,omitempty"`
	AggregationKind string `json:"aggregationKind"`
	Navigable       *bool  `json:"navigable,omitempty"`
	Visibility      string `json:"visibility,omitempty"`
	IsLeaf          *bool  `json:"isLeaf,omitempty"`
}

// SnapshotExtendDetails mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotExtendDetailsDto.
type SnapshotExtendDetails struct {
	Condition          string `json:"condition,omitempty"`
	ExtensionPointID   string `json:"extensionPointId,omitempty"`
	ExtensionPointName string `json:"extensionPointName,omitempty"`
}

// SnapshotRelationship mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotRelationshipDto.
type SnapshotRelationship struct {
	ID            string                  `json:"id,omitempty"`
	ModelType     string                  `json:"modelType"`
	Name          string                  `json:"name"`
	SourceID      string                  `json:"sourceId,omitempty"`
	TargetID      string                  `json:"targetId,omitempty"`
	Stereotypes   []string                `json:"stereotypes"`
	Documentation string                  `json:"documentation,omitempty"`
	TaggedValues  []TaggedValue           `json:"taggedValues,omitempty"`
	IsDerived     *bool                   `json:"isDerived,omitempty"`
	FromEnd       *SnapshotAssociationEnd `json:"fromEnd,omitempty"`
	ToEnd         *SnapshotAssociationEnd `json:"toEnd,omitempty"`
	Extend        *SnapshotExtendDetails  `json:"extend,omitempty"`
	Bpmn          *BpmnDetails            `json:"bpmn,omitempty"`
	Activity      *ActivityDetails        `json:"activity,omitempty"`
	StateMachine  *StateMachineDetails    `json:"stateMachine,omitempty"`
	Message       *MessageDetails         `json:"message,omitempty"`
	Component     *ComponentEdgeSummary   `json:"component,omitempty"`
	Deployment    *DeploymentDetails      `json:"deployment,omitempty"`
}

// SnapshotDiagramNode mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramNodeDto.
type SnapshotDiagramNode struct {
	NodeID       string `json:"nodeId"`
	ElementID    string `json:"elementId,omitempty"`
	ShapeType    string `json:"shapeType"`
	ParentNodeID string `json:"parentNodeId,omitempty"`
	BlackBox     *bool  `json:"blackBox,omitempty"`
	Collapsed    *bool  `json:"collapsed,omitempty"`
}

// SnapshotDiagramEdge mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramEdgeDto.
type SnapshotDiagramEdge struct {
	EdgeID         string   `json:"edgeId"`
	RelationshipID string   `json:"relationshipId,omitempty"`
	ModelType      string   `json:"modelType"`
	SourceNodeID   string   `json:"sourceNodeId,omitempty"`
	TargetNodeID   string   `json:"targetNodeId,omitempty"`
	Name           string   `json:"name"`
	Stereotypes    []string `json:"stereotypes"`
	SequenceIndex  *int     `json:"sequenceIndex,omitempty"`
}

// SnapshotDiagram mirrors io.github.venth.vpmcp.domain.snapshot.SnapshotDiagramDto.
type SnapshotDiagram struct {
	ID            string                `json:"id"`
	DiagramType   string                `json:"diagramType"`
	Name          string                `json:"name"`
	Documentation string                `json:"documentation,omitempty"`
	ArtifactRef   string                `json:"artifactRef,omitempty"`
	Nodes         []SnapshotDiagramNode `json:"nodes"`
	Edges         []SnapshotDiagramEdge `json:"edges"`
}

// GetProjectSnapshot calls GET /snapshot with a 16 MB body limit and SnapshotTimeout.
func (c *Client) GetProjectSnapshot(ctx context.Context, opts SnapshotOptions) (*SnapshotWire, error) {
	var out SnapshotWire
	if err := c.doJSONWithLimitAndTimeout(
		ctx,
		http.MethodGet,
		"/snapshot",
		encodeSnapshotQuery(opts),
		nil,
		&out,
		maxSnapshotBodyBytes,
		SnapshotTimeout,
	); err != nil {
		return nil, err
	}
	normalizeSnapshotWire(&out)
	return &out, nil
}

// GetDiagramSnapshot calls GET /diagrams/{id}/snapshot with a 16 MB body limit and SnapshotTimeout.
func (c *Client) GetDiagramSnapshot(ctx context.Context, diagramID string, opts SnapshotOptions) (*SnapshotWire, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	var out SnapshotWire
	path := "/diagrams/" + url.PathEscape(id) + "/snapshot"
	if err := c.doJSONWithLimitAndTimeout(
		ctx,
		http.MethodGet,
		path,
		encodeSnapshotQuery(opts),
		nil,
		&out,
		maxSnapshotBodyBytes,
		SnapshotTimeout,
	); err != nil {
		return nil, err
	}
	normalizeSnapshotWire(&out)
	return &out, nil
}

func encodeSnapshotQuery(opts SnapshotOptions) url.Values {
	query := url.Values{}
	if opts.IncludeDocs != nil {
		query.Set("includeDocs", strconv.FormatBool(*opts.IncludeDocs))
	}
	if opts.IncludeTaggedValues != nil {
		query.Set("includeTaggedValues", strconv.FormatBool(*opts.IncludeTaggedValues))
	}
	return query
}

func normalizeSnapshotWire(out *SnapshotWire) {
	if out.Elements == nil {
		out.Elements = []SnapshotElement{}
	}
	for i := range out.Elements {
		if out.Elements[i].Stereotypes == nil {
			out.Elements[i].Stereotypes = []string{}
		}
		if out.Elements[i].SubDiagramIDs == nil {
			out.Elements[i].SubDiagramIDs = []string{}
		}
		for j := range out.Elements[i].Attributes {
			if out.Elements[i].Attributes[j].Stereotypes == nil {
				out.Elements[i].Attributes[j].Stereotypes = []string{}
			}
		}
		for j := range out.Elements[i].Operations {
			if out.Elements[i].Operations[j].Stereotypes == nil {
				out.Elements[i].Operations[j].Stereotypes = []string{}
			}
		}
	}
	if out.Relationships == nil {
		out.Relationships = []SnapshotRelationship{}
	}
	for i := range out.Relationships {
		if out.Relationships[i].Stereotypes == nil {
			out.Relationships[i].Stereotypes = []string{}
		}
	}
	if out.Diagrams == nil {
		out.Diagrams = []SnapshotDiagram{}
	}
	for i := range out.Diagrams {
		if out.Diagrams[i].Nodes == nil {
			out.Diagrams[i].Nodes = []SnapshotDiagramNode{}
		}
		if out.Diagrams[i].Edges == nil {
			out.Diagrams[i].Edges = []SnapshotDiagramEdge{}
		}
		for j := range out.Diagrams[i].Edges {
			if out.Diagrams[i].Edges[j].Stereotypes == nil {
				out.Diagrams[i].Edges[j].Stereotypes = []string{}
			}
		}
	}
	if out.Artifacts == nil {
		out.Artifacts = map[string]any{}
	}
}
