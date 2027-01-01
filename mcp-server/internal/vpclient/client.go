package vpclient

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const (
	// DefaultBaseURL is the default loopback address of the vp-mcp-bridge Java plugin.
	DefaultBaseURL = "http://127.0.0.1:19876"
	// DefaultTimeout exceeds the 5s EDT timeout in the Java plugin so HTTP 503 responses are received cleanly.
	DefaultTimeout = 10 * time.Second
	// SnapshotTimeout exceeds the 30s single-EDT snapshot export timeout in the Java plugin.
	SnapshotTimeout = 40 * time.Second
	// EnvBridgeURL is the environment variable overriding the plugin base URL.
	EnvBridgeURL = "VP_BRIDGE_URL"

	maxErrorBodyBytes    = 64 * 1024
	maxExportBodyBytes   = 16 * 1024 * 1024
	maxSnapshotBodyBytes = maxExportBodyBytes
)

// APIError represents a non-2xx HTTP response returned by the Visual Paradigm plugin.
type APIError struct {
	StatusCode       int
	ErrorLabel       string
	Message          string
	Code             string
	FailedStepIndex  *int
	Op               string
	DryRun           *bool
	RolledBack       *bool
	RollbackWarnings []string
}

func (e *APIError) Error() string {
	label := e.ErrorLabel
	if label == "" {
		label = http.StatusText(e.StatusCode)
	}
	var meta []string
	if e.FailedStepIndex != nil {
		meta = append(meta, fmt.Sprintf("step_index=%d", *e.FailedStepIndex))
	}
	if e.Op != "" {
		meta = append(meta, "op="+e.Op)
	}
	if e.Code != "" {
		meta = append(meta, "code="+e.Code)
	}
	if e.RolledBack != nil {
		meta = append(meta, fmt.Sprintf("rolled_back=%t", *e.RolledBack))
	}
	if len(e.RollbackWarnings) > 0 {
		meta = append(meta, "rollback_warnings=["+strings.Join(e.RollbackWarnings, "; ")+"]")
	}
	metaSuffix := ""
	if len(meta) > 0 {
		metaSuffix = " (" + strings.Join(meta, ", ") + ")"
	}
	if e.Message != "" {
		return fmt.Sprintf("vp-mcp-bridge HTTP %d %s%s: %s", e.StatusCode, label, metaSuffix, e.Message)
	}
	return fmt.Sprintf("vp-mcp-bridge HTTP %d %s%s", e.StatusCode, label, metaSuffix)
}

// UnavailableError indicates that the Visual Paradigm bridge plugin could not be reached.
type UnavailableError struct {
	BaseURL string
	Cause   error
}

func (e *UnavailableError) Error() string {
	return fmt.Sprintf(
		"Visual Paradigm is not running or the vp-mcp-bridge plugin is not listening at %s: %v",
		e.BaseURL,
		e.Cause,
	)
}

func (e *UnavailableError) Unwrap() error {
	return e.Cause
}

// BaseURLFromEnv returns VP_BRIDGE_URL if set and non-blank, otherwise DefaultBaseURL.
func BaseURLFromEnv() string {
	raw := strings.TrimSpace(os.Getenv(EnvBridgeURL))
	if raw == "" {
		return DefaultBaseURL
	}
	return strings.TrimRight(raw, "/")
}

// Client is a typed HTTP client for the local Visual Paradigm bridge plugin.
type Client struct {
	baseURL    string
	httpClient *http.Client
}

// NewClient creates a new Client targeting baseURL. If httpClient is nil, a default
// client with DefaultTimeout (10s) is used.
func NewClient(baseURL string, httpClient *http.Client) (*Client, error) {
	trimmed := strings.TrimRight(strings.TrimSpace(baseURL), "/")
	if trimmed == "" {
		trimmed = DefaultBaseURL
	}
	parsed, err := url.Parse(trimmed)
	if err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		return nil, fmt.Errorf("invalid VP bridge URL %q", baseURL)
	}
	if httpClient == nil {
		httpClient = &http.Client{Timeout: DefaultTimeout}
	}
	return &Client{
		baseURL:    trimmed,
		httpClient: httpClient,
	}, nil
}

// Health calls GET /health.
func (c *Client) Health(ctx context.Context) (*HealthStatus, error) {
	var out HealthStatus
	if err := c.getJSON(ctx, "/health", nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// ListDiagrams calls GET /diagrams.
func (c *Client) ListDiagrams(ctx context.Context) ([]DiagramSummary, error) {
	var out []DiagramSummary
	if err := c.getJSON(ctx, "/diagrams", nil, &out); err != nil {
		return nil, err
	}
	if out == nil {
		out = []DiagramSummary{}
	}
	return out, nil
}

// GetDiagram calls GET /diagrams/{id}?includeBounds=...&includeDocs=...
func (c *Client) GetDiagram(ctx context.Context, diagramID string, opts GetDiagramOptions) (*DiagramGraph, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	query := url.Values{}
	query.Set("includeBounds", strconv.FormatBool(opts.IncludeBounds))
	query.Set("includeDocs", strconv.FormatBool(opts.IncludeDocs))

	var out DiagramGraph
	path := "/diagrams/" + url.PathEscape(id)
	if err := c.getJSON(ctx, path, query, &out); err != nil {
		return nil, err
	}
	if out.Nodes == nil {
		out.Nodes = []Node{}
	}
	if out.Edges == nil {
		out.Edges = []Edge{}
	}
	return &out, nil
}

// GetActiveDiagram calls GET /diagrams/active?includeBounds=...&includeDocs=...
func (c *Client) GetActiveDiagram(ctx context.Context, includeBounds, includeDocs bool) (*DiagramGraph, error) {
	query := url.Values{}
	query.Set("includeBounds", strconv.FormatBool(includeBounds))
	query.Set("includeDocs", strconv.FormatBool(includeDocs))

	var out DiagramGraph
	if err := c.getJSON(ctx, "/diagrams/active", query, &out); err != nil {
		return nil, err
	}
	if out.Nodes == nil {
		out.Nodes = []Node{}
	}
	if out.Edges == nil {
		out.Edges = []Edge{}
	}
	return &out, nil
}

// GetElement calls GET /elements/{id} with optional query flags for children, relationships, diagrams, tagged values, and use case scenarios.
func (c *Client) GetElement(ctx context.Context, elementID string, opts GetElementOptions) (*ElementDetails, error) {
	id := strings.TrimSpace(elementID)
	if id == "" {
		return nil, errors.New("element_id must not be empty")
	}

	query := url.Values{}
	if opts.IncludeChildren {
		query.Set("includeChildren", "true")
	}
	if opts.IncludeRelationships {
		query.Set("includeRelationships", "true")
	}
	if opts.IncludeDiagrams {
		query.Set("includeDiagrams", "true")
	}
	if opts.IncludeTaggedValues {
		query.Set("includeTaggedValues", "true")
	}
	if opts.IncludeScenarios {
		query.Set("includeScenarios", "true")
	}

	var out ElementDetails
	path := "/elements/" + url.PathEscape(id)
	if err := c.getJSON(ctx, path, query, &out); err != nil {
		return nil, err
	}
	normalizeElementDetails(&out)
	return &out, nil
}

// SearchElements calls GET /elements/search with optional filter and pagination parameters.
func (c *Client) SearchElements(ctx context.Context, opts SearchElementsOptions) (*ElementSearchResult, error) {
	query := url.Values{}
	if q := strings.TrimSpace(opts.Query); q != "" {
		query.Set("q", q)
	}
	if mt := strings.TrimSpace(opts.ModelType); mt != "" {
		query.Set("modelType", mt)
	}
	if st := strings.TrimSpace(opts.Stereotype); st != "" {
		query.Set("stereotype", st)
	}
	if opts.Limit != 0 {
		query.Set("limit", strconv.Itoa(opts.Limit))
	}
	if opts.Offset != 0 {
		query.Set("offset", strconv.Itoa(opts.Offset))
	}

	var out ElementSearchResult
	if err := c.getJSON(ctx, "/elements/search", query, &out); err != nil {
		return nil, err
	}
	if out.Items == nil {
		out.Items = []ElementSummary{}
	}
	for i := range out.Items {
		if out.Items[i].Stereotypes == nil {
			out.Items[i].Stereotypes = []string{}
		}
	}
	return &out, nil
}

// UpdateElement calls PATCH /elements/{id}.
func (c *Client) UpdateElement(ctx context.Context, elementID string, req UpdateElementRequest) (*ElementDetails, error) {
	id := strings.TrimSpace(elementID)
	if id == "" {
		return nil, errors.New("element_id must not be empty")
	}

	var out ElementDetails
	path := "/elements/" + url.PathEscape(id)
	if err := c.doJSON(ctx, http.MethodPatch, path, nil, req, &out); err != nil {
		return nil, err
	}
	normalizeElementDetails(&out)
	return &out, nil
}

// CreateElement calls POST /elements.
func (c *Client) CreateElement(ctx context.Context, req CreateElementRequest) (*ElementDetails, error) {
	var out ElementDetails
	if err := c.doJSON(ctx, http.MethodPost, "/elements", nil, req, &out); err != nil {
		return nil, err
	}
	normalizeElementDetails(&out)
	return &out, nil
}

// AddNodeToDiagram calls POST /diagrams/{id}/nodes.
func (c *Client) AddNodeToDiagram(ctx context.Context, diagramID string, req AddDiagramNodeRequest) (*Node, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	var out Node
	path := "/diagrams/" + url.PathEscape(id) + "/nodes"
	if err := c.doJSON(ctx, http.MethodPost, path, nil, req, &out); err != nil {
		return nil, err
	}
	if out.Stereotypes == nil {
		out.Stereotypes = []string{}
	}
	return &out, nil
}

// CreateRelationship calls POST /relationships.
func (c *Client) CreateRelationship(ctx context.Context, req CreateRelationshipRequest) (*CreatedRelationship, error) {
	var out CreatedRelationship
	if err := c.doJSON(ctx, http.MethodPost, "/relationships", nil, req, &out); err != nil {
		return nil, err
	}
	if out.Stereotypes == nil {
		out.Stereotypes = []string{}
	}
	return &out, nil
}

// CreateCombinedFragment calls POST /combined-fragments.
func (c *Client) CreateCombinedFragment(ctx context.Context, req CreateCombinedFragmentRequest) (*CreatedCombinedFragment, error) {
	var out CreatedCombinedFragment
	if err := c.doJSON(ctx, http.MethodPost, "/combined-fragments", nil, req, &out); err != nil {
		return nil, err
	}
	if out.Operands == nil {
		out.Operands = []CombinedFragmentOperand{}
	}
	return &out, nil
}

// RemoveDiagramElement calls DELETE /diagrams/{diagramId}/elements/{shapeId}.
func (c *Client) RemoveDiagramElement(ctx context.Context, diagramID, shapeID string) (*DiagramElementRemoval, error) {
	dID := strings.TrimSpace(diagramID)
	if dID == "" {
		return nil, errors.New("diagram_id must not be empty")
	}
	sID := strings.TrimSpace(shapeID)
	if sID == "" {
		return nil, errors.New("shape_id must not be empty")
	}

	var out DiagramElementRemoval
	path := "/diagrams/" + url.PathEscape(dID) + "/elements/" + url.PathEscape(sID)
	if err := c.doJSON(ctx, http.MethodDelete, path, nil, nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// DeleteElement calls DELETE /elements/{id}?confirm=...
func (c *Client) DeleteElement(ctx context.Context, elementID string, confirm bool) (*ElementDeletion, error) {
	id := strings.TrimSpace(elementID)
	if id == "" {
		return nil, errors.New("element_id must not be empty")
	}

	query := url.Values{}
	query.Set("confirm", strconv.FormatBool(confirm))

	var out ElementDeletion
	path := "/elements/" + url.PathEscape(id)
	if err := c.doJSON(ctx, http.MethodDelete, path, query, nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// DeleteDiagram calls DELETE /diagrams/{id}?confirm=...
func (c *Client) DeleteDiagram(ctx context.Context, diagramID string, confirm bool) (*DiagramDeletion, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	query := url.Values{}
	query.Set("confirm", strconv.FormatBool(confirm))

	var out DiagramDeletion
	path := "/diagrams/" + url.PathEscape(id)
	if err := c.doJSON(ctx, http.MethodDelete, path, query, nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// CreateDiagram calls POST /diagrams.
func (c *Client) CreateDiagram(ctx context.Context, req CreateDiagramRequest) (*DiagramSummary, error) {
	var out DiagramSummary
	if err := c.doJSON(ctx, http.MethodPost, "/diagrams", nil, req, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// LinkSubdiagram calls POST /elements/{id}/subdiagrams.
func (c *Client) LinkSubdiagram(ctx context.Context, elementID string, req LinkSubdiagramRequest) (*SubdiagramLink, error) {
	id := strings.TrimSpace(elementID)
	if id == "" {
		return nil, errors.New("element_id must not be empty")
	}

	var out SubdiagramLink
	path := "/elements/" + url.PathEscape(id) + "/subdiagrams"
	if err := c.doJSON(ctx, http.MethodPost, path, nil, req, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// UpdateDiagramElement calls PATCH /diagrams/{diagramId}/elements/{shapeId}.
func (c *Client) UpdateDiagramElement(ctx context.Context, diagramID, diagramElementID string, req UpdateDiagramElementRequest) (*Node, error) {
	dID := strings.TrimSpace(diagramID)
	if dID == "" {
		return nil, errors.New("diagram_id must not be empty")
	}
	sID := strings.TrimSpace(diagramElementID)
	if sID == "" {
		return nil, errors.New("diagram_element_id must not be empty")
	}

	var out Node
	path := "/diagrams/" + url.PathEscape(dID) + "/elements/" + url.PathEscape(sID)
	if err := c.doJSON(ctx, http.MethodPatch, path, nil, req, &out); err != nil {
		return nil, err
	}
	if out.Stereotypes == nil {
		out.Stereotypes = []string{}
	}
	return &out, nil
}

// LayoutDiagram calls POST /diagrams/{id}/layout.
func (c *Client) LayoutDiagram(ctx context.Context, diagramID string, req LayoutDiagramRequest) (*DiagramLayoutResult, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	var out DiagramLayoutResult
	path := "/diagrams/" + url.PathEscape(id) + "/layout"
	if err := c.doJSON(ctx, http.MethodPost, path, nil, req, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// ExportDiagramImage calls GET /diagrams/{id}/export with optional format and scale parameters.
func (c *Client) ExportDiagramImage(ctx context.Context, diagramID string, opts ExportDiagramImageOptions) (*DiagramImageExport, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	query := url.Values{}
	if format := strings.TrimSpace(opts.Format); format != "" {
		query.Set("format", format)
	}
	if opts.Scale != nil {
		query.Set("scale", strconv.FormatFloat(*opts.Scale, 'f', -1, 64))
	}

	var out DiagramImageExport
	path := "/diagrams/" + url.PathEscape(id) + "/export"
	if err := c.doJSONWithLimit(ctx, http.MethodGet, path, query, nil, &out, maxExportBodyBytes); err != nil {
		return nil, err
	}
	return &out, nil
}

// ExportBpmnXML calls GET /diagrams/{id}/bpmn-xml?includeVpExtensions=...
func (c *Client) ExportBpmnXML(ctx context.Context, diagramID string, includeVpExtensions bool) (*BpmnXmlExport, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	query := url.Values{}
	query.Set("includeVpExtensions", strconv.FormatBool(includeVpExtensions))

	var out BpmnXmlExport
	path := "/diagrams/" + url.PathEscape(id) + "/bpmn-xml"
	if err := c.doJSONWithLimit(ctx, http.MethodGet, path, query, nil, &out, maxExportBodyBytes); err != nil {
		return nil, err
	}
	return &out, nil
}

// ValidateDiagram calls GET /diagrams/{id}/validate with optional minSeverity filter.
func (c *Client) ValidateDiagram(ctx context.Context, diagramID string, minSeverity string) (*DiagramValidationResult, error) {
	id := strings.TrimSpace(diagramID)
	if id == "" {
		return nil, errors.New("diagram_id must not be empty")
	}

	query := url.Values{}
	if sev := strings.TrimSpace(minSeverity); sev != "" {
		query.Set("minSeverity", sev)
	}

	var out DiagramValidationResult
	path := "/diagrams/" + url.PathEscape(id) + "/validate"
	if err := c.getJSON(ctx, path, query, &out); err != nil {
		return nil, err
	}
	if out.Violations == nil {
		out.Violations = []DiagramViolation{}
	}
	return &out, nil
}

func normalizeElementDetails(out *ElementDetails) {
	if out.ChildIDs == nil {
		out.ChildIDs = []string{}
	}
	if out.Stereotypes == nil {
		out.Stereotypes = []string{}
	}
	for i := range out.Children {
		if out.Children[i].Stereotypes == nil {
			out.Children[i].Stereotypes = []string{}
		}
	}
	if out.Traceability != nil {
		if out.Traceability.Upstream == nil {
			out.Traceability.Upstream = []ElementTraceabilityLink{}
		}
		if out.Traceability.Downstream == nil {
			out.Traceability.Downstream = []ElementTraceabilityLink{}
		}
	}
}

// GetProjectInfo calls GET /project.
func (c *Client) GetProjectInfo(ctx context.Context) (*ProjectInfo, error) {
	var out ProjectInfo
	if err := c.getJSON(ctx, "/project", nil, &out); err != nil {
		return nil, err
	}
	if out.DiagramCountsByType == nil {
		out.DiagramCountsByType = map[string]int{}
	}
	return &out, nil
}

// ListPackages calls GET /packages.
func (c *Client) ListPackages(ctx context.Context, opts ListPackagesOptions) (*PackageList, error) {
	query := url.Values{}
	if rootID := strings.TrimSpace(opts.RootElementID); rootID != "" {
		query.Set("rootElementId", rootID)
	}
	if opts.MaxDepth != 0 {
		query.Set("maxDepth", strconv.Itoa(opts.MaxDepth))
	}

	var out PackageList
	if err := c.getJSON(ctx, "/packages", query, &out); err != nil {
		return nil, err
	}
	if out.Packages == nil {
		out.Packages = []PackageNode{}
	}
	normalizePackageNodes(out.Packages)
	return &out, nil
}

// GetModelTree calls GET /model-tree.
func (c *Client) GetModelTree(ctx context.Context, opts GetModelTreeOptions) (*ModelTree, error) {
	query := url.Values{}
	if rootID := strings.TrimSpace(opts.RootElementID); rootID != "" {
		query.Set("rootElementId", rootID)
	}
	if opts.MaxDepth != 0 {
		query.Set("maxDepth", strconv.Itoa(opts.MaxDepth))
	}
	if len(opts.Types) > 0 {
		query.Set("types", strings.Join(opts.Types, ","))
	}
	if opts.OffDiagramOnly {
		query.Set("offDiagramOnly", "true")
	}
	if opts.MaxNodes != 0 {
		query.Set("maxNodes", strconv.Itoa(opts.MaxNodes))
	}

	var out ModelTree
	if err := c.getJSON(ctx, "/model-tree", query, &out); err != nil {
		return nil, err
	}
	if out.Nodes == nil {
		out.Nodes = []ModelTreeNode{}
	}
	normalizeModelTreeNodes(out.Nodes)
	return &out, nil
}

// FindOrphanElements calls GET /orphans.
func (c *Client) FindOrphanElements(ctx context.Context, opts FindOrphanElementsOptions) (*OrphanAuditResult, error) {
	query := url.Values{}
	if rootID := strings.TrimSpace(opts.RootElementID); rootID != "" {
		query.Set("rootElementId", rootID)
	}
	if len(opts.Types) > 0 {
		query.Set("types", strings.Join(opts.Types, ","))
	}
	if opts.IncludeDuplicates != nil {
		query.Set("includeDuplicates", strconv.FormatBool(*opts.IncludeDuplicates))
	}
	if scope := strings.TrimSpace(opts.DuplicateScope); scope != "" {
		query.Set("duplicateScope", scope)
	}

	var out OrphanAuditResult
	if err := c.getJSON(ctx, "/orphans", query, &out); err != nil {
		return nil, err
	}
	if out.Orphans == nil {
		out.Orphans = []OrphanElement{}
	}
	return &out, nil
}

// SaveProject calls POST /project/save.
func (c *Client) SaveProject(ctx context.Context) (*ProjectSaveResult, error) {
	var out ProjectSaveResult
	if err := c.doJSON(ctx, http.MethodPost, "/project/save", nil, nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// GetTraceability calls GET /elements/{id}/traceability.
func (c *Client) GetTraceability(ctx context.Context, elementID string, opts GetTraceabilityOptions) (*TraceabilityGraph, error) {
	id := strings.TrimSpace(elementID)
	if id == "" {
		return nil, errors.New("element_id must not be empty")
	}

	query := url.Values{}
	if dir := strings.TrimSpace(opts.Direction); dir != "" {
		query.Set("direction", dir)
	}
	if opts.MaxDepth != 0 {
		query.Set("maxDepth", strconv.Itoa(opts.MaxDepth))
	}
	if len(opts.LinkKinds) > 0 {
		query.Set("linkKinds", strings.Join(opts.LinkKinds, ","))
	}
	if opts.MaxNodes != 0 {
		query.Set("maxNodes", strconv.Itoa(opts.MaxNodes))
	}

	var out TraceabilityGraph
	path := "/elements/" + url.PathEscape(id) + "/traceability"
	if err := c.getJSON(ctx, path, query, &out); err != nil {
		return nil, err
	}
	if out.Nodes == nil {
		out.Nodes = []TraceabilityNode{}
	}
	if out.Links == nil {
		out.Links = []TraceabilityLink{}
	}
	return &out, nil
}

// CreateTraceabilityLink calls POST /traceability-links.
func (c *Client) CreateTraceabilityLink(ctx context.Context, req CreateTraceabilityLinkRequest) (*CreateTraceabilityLinkResult, error) {
	var out CreateTraceabilityLinkResult
	if err := c.doJSON(ctx, http.MethodPost, "/traceability-links", nil, req, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// DeleteTraceabilityLink calls DELETE /traceability-links.
func (c *Client) DeleteTraceabilityLink(ctx context.Context, req DeleteTraceabilityLinkRequest) (*DeleteTraceabilityLinkResult, error) {
	query := url.Values{}
	if s := strings.TrimSpace(req.SourceID); s != "" {
		query.Set("sourceId", s)
	}
	if t := strings.TrimSpace(req.TargetID); t != "" {
		query.Set("targetId", t)
	}
	if k := strings.TrimSpace(req.Kind); k != "" {
		query.Set("kind", k)
	}
	if r := strings.TrimSpace(req.RelationshipID); r != "" {
		query.Set("relationshipId", r)
	}

	var out DeleteTraceabilityLinkResult
	if err := c.doJSON(ctx, http.MethodDelete, "/traceability-links", query, nil, &out); err != nil {
		return nil, err
	}
	return &out, nil
}

// BatchMutate calls POST /batch to validate and atomically execute a batch of constructive mutations.
func (c *Client) BatchMutate(ctx context.Context, req BatchMutateRequest) (*BatchMutateResult, error) {
	var out BatchMutateResult
	if err := c.doJSON(ctx, http.MethodPost, "/batch", nil, req, &out); err != nil {
		return nil, err
	}
	if out.Aliases == nil {
		out.Aliases = map[string]string{}
	}
	if out.Results == nil {
		out.Results = []BatchOperationResult{}
	}
	return &out, nil
}

func normalizePackageNodes(nodes []PackageNode) {
	for i := range nodes {
		if nodes[i].Children == nil {
			nodes[i].Children = []PackageNode{}
		}
		normalizePackageNodes(nodes[i].Children)
	}
}

func normalizeModelTreeNodes(nodes []ModelTreeNode) {
	for i := range nodes {
		if nodes[i].Children == nil {
			nodes[i].Children = []ModelTreeNode{}
		}
		normalizeModelTreeNodes(nodes[i].Children)
	}
}

func (c *Client) getJSON(ctx context.Context, path string, query url.Values, target any) error {
	return c.doJSON(ctx, http.MethodGet, path, query, nil, target)
}

func (c *Client) doJSON(ctx context.Context, method, path string, query url.Values, reqBody any, target any) error {
	return c.doJSONWithLimit(ctx, method, path, query, reqBody, target, 0)
}

func (c *Client) doJSONWithLimit(ctx context.Context, method, path string, query url.Values, reqBody any, target any, maxResponseBytes int64) error {
	return c.doJSONWithLimitAndTimeout(ctx, method, path, query, reqBody, target, maxResponseBytes, 0)
}

func (c *Client) httpClientForMinTimeout(minTimeout time.Duration) *http.Client {
	if minTimeout <= 0 || c.httpClient.Timeout == 0 || c.httpClient.Timeout >= minTimeout {
		return c.httpClient
	}
	copyClient := *c.httpClient
	copyClient.Timeout = minTimeout
	return &copyClient
}

func (c *Client) doJSONWithLimitAndTimeout(ctx context.Context, method, path string, query url.Values, reqBody any, target any, maxResponseBytes int64, minTimeout time.Duration) error {
	endpoint := c.baseURL + path
	if len(query) > 0 {
		endpoint += "?" + query.Encode()
	}

	var bodyReader io.Reader
	if reqBody != nil {
		encoded, err := json.Marshal(reqBody)
		if err != nil {
			return fmt.Errorf("encode request for %s %s: %w", method, path, err)
		}
		bodyReader = bytes.NewReader(encoded)
	}

	req, err := http.NewRequestWithContext(ctx, method, endpoint, bodyReader)
	if err != nil {
		return fmt.Errorf("build request for %s %s: %w", method, path, err)
	}
	req.Header.Set("Accept", "application/json")
	if reqBody != nil {
		req.Header.Set("Content-Type", "application/json")
	}

	client := c.httpClientForMinTimeout(minTimeout)
	resp, err := client.Do(req)
	if err != nil {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		if isConnectionFailure(err) {
			return &UnavailableError{BaseURL: c.baseURL, Cause: err}
		}
		return fmt.Errorf("request to %s failed: %w", endpoint, err)
	}
	defer resp.Body.Close()

	if resp.StatusCode < http.StatusOK || resp.StatusCode >= http.StatusMultipleChoices {
		return decodeAPIError(resp)
	}

	if target != nil {
		if maxResponseBytes > 0 {
			body, err := io.ReadAll(io.LimitReader(resp.Body, maxResponseBytes+1))
			if err != nil {
				return fmt.Errorf("read response from %s: %w", path, err)
			}
			if int64(len(body)) > maxResponseBytes {
				return fmt.Errorf("response from %s exceeds maximum allowed size of %d bytes", path, maxResponseBytes)
			}
			if err := json.Unmarshal(body, target); err != nil {
				return fmt.Errorf("decode response from %s: %w", path, err)
			}
		} else if err := json.NewDecoder(resp.Body).Decode(target); err != nil {
			return fmt.Errorf("decode response from %s: %w", path, err)
		}
	}
	return nil
}

func decodeAPIError(resp *http.Response) error {
	body, _ := io.ReadAll(io.LimitReader(resp.Body, maxErrorBodyBytes))
	var payload errorPayload
	if err := json.Unmarshal(body, &payload); err == nil && (payload.Message != "" || payload.Error != "" || payload.Code != "") {
		return &APIError{
			StatusCode:       resp.StatusCode,
			ErrorLabel:       payload.Error,
			Message:          payload.Message,
			Code:             payload.Code,
			FailedStepIndex:  payload.FailedStepIndex,
			Op:               payload.Op,
			DryRun:           payload.DryRun,
			RolledBack:       payload.RolledBack,
			RollbackWarnings: payload.RollbackWarnings,
		}
	}
	return &APIError{
		StatusCode: resp.StatusCode,
		ErrorLabel: http.StatusText(resp.StatusCode),
		Message:    strings.TrimSpace(string(body)),
	}
}

func isConnectionFailure(err error) bool {
	if errors.Is(err, syscall.ECONNREFUSED) {
		return true
	}
	var opErr *net.OpError
	return errors.As(err, &opErr) && opErr.Op == "dial"
}
