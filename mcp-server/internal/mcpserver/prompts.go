package mcpserver

import (
	"context"
	"fmt"
	"strings"

	"github.com/modelcontextprotocol/go-sdk/mcp"
)

const (
	promptReviewDiagram          = "vp_review_diagram"
	promptBpmnToSpec             = "vp_bpmn_to_spec"
	promptDomainConsistencyCheck = "vp_domain_consistency_check"
)

func registerPrompts(server *mcp.Server) {
	server.AddPrompt(&mcp.Prompt{
		Name:        promptReviewDiagram,
		Title:       "Review Diagram for UML / BPMN 2.0 Anti-Patterns",
		Description: "Guide a read-only modeling review of a UML or BPMN 2.0 diagram to identify notation and structural anti-patterns, explain why each issue violates modeling conventions, and propose concrete remediations.",
		Arguments: []*mcp.PromptArgument{
			{
				Name:        "diagram_id",
				Title:       "Diagram ID",
				Description: "Optional Visual Paradigm diagram ID. Omit to review the currently active diagram via vp_get_active_diagram.",
				Required:    false,
			},
		},
	}, handleReviewDiagramPrompt)

	server.AddPrompt(&mcp.Prompt{
		Name:        promptBpmnToSpec,
		Title:       "Generate Business Process Specification from BPMN 2.0 Diagram",
		Description: "Guide read-only extraction of a structured business process specification from a BPMN 2.0 diagram, covering participants, triggers, activities, gateways, exception flows, message flows, and traceability.",
		Arguments: []*mcp.PromptArgument{
			{
				Name:        "diagram_id",
				Title:       "Diagram ID",
				Description: "Optional Visual Paradigm BPMN 2.0 diagram ID. Omit to inspect the currently active diagram via vp_get_active_diagram.",
				Required:    false,
			},
		},
	}, handleBpmnToSpecPrompt)

	server.AddPrompt(&mcp.Prompt{
		Name:        promptDomainConsistencyCheck,
		Title:       "Domain Model Consistency & Repository Audit",
		Description: "Guide a read-only repository-wide domain consistency audit combining project metadata, package hierarchy, model tree, orphan/duplicate detection, and traceability checks.",
		Arguments: []*mcp.PromptArgument{
			{
				Name:        "root_element_id",
				Title:       "Root Element ID",
				Description: "Optional root package or element ID to scope the audit. Omit to audit the entire project root.",
				Required:    false,
			},
		},
	}, handleDomainConsistencyCheckPrompt)
}

func handleReviewDiagramPrompt(_ context.Context, req *mcp.GetPromptRequest) (*mcp.GetPromptResult, error) {
	diagramID := promptArg(req, "diagram_id")

	var targetStep string
	if diagramID != "" {
		targetStep = fmt.Sprintf(
			"1. Call `vp_get_diagram` with `diagram_id: %q` to load the diagram graph (nodes, containers, edges, and BPMN summaries if applicable).",
			diagramID,
		)
	} else {
		targetStep = "1. Call `vp_get_active_diagram` to load the currently active diagram graph (if no diagram is active, call `vp_list_diagrams` and ask which diagram to review)."
	}

	text := strings.Join([]string{
		"Perform a structured, strictly read-only modeling review of the target Visual Paradigm diagram for UML and BPMN 2.0 anti-patterns.",
		"",
		"### Inspection Workflow (Read-Only)",
		targetStep,
		"2. Call `vp_get_element` on key elements of interest (e.g., classes with attributes/operations, lifelines, use cases, gateways, boundary events, subprocesses, or flows) to verify semantic details, documentation, and relationships.",
		"3. Optionally call `vp_export_diagram_image` (format: `png`) to visually inspect layout clarity, overlapping shapes, crossing connectors, or unreadable labels.",
		"4. Do NOT modify the model or invoke write tools unless the user explicitly asks you to apply changes after reviewing your findings.",
		"",
		"### What to Check",
		"- **BPMN 2.0 (`BusinessProcessDiagram`):** Missing start or end events, disconnected activities/events, sequence flows crossing pool boundaries (must use `MessageFlow` across pools), diverging exclusive/inclusive gateways missing condition expressions or a default flow, boundary events missing outgoing exception flows, unclear task/event naming, or unlabeled message flows.",
		"- **UML (`ClassDiagram`, `InteractionDiagram`, `UseCaseDiagram`, etc.):** Unbound `InteractionLifeLine` elements missing a `base_classifier_id`, messages not bound to operations where appropriate, cyclic dependencies, god classes or anaemic placeholders, missing documentation/stereotypes on key abstractions, or disconnected elements.",
		"",
		"### Required Output Format",
		"Group findings by severity (`High`, `Medium`, `Low`). For every finding, report:",
		"- **Affected Element(s) / Flow(s):** Name, type, and ID.",
		"- **Why It Violates UML / BPMN 2.0 Conventions:** Clear explanation of the semantic or notation rule violated.",
		"- **Concrete Remediation Advice:** Specific, actionable steps the modeler can take to fix the issue.",
	}, "\n")

	return &mcp.GetPromptResult{
		Description: "Structured read-only UML and BPMN 2.0 diagram review workflow.",
		Messages: []*mcp.PromptMessage{
			{
				Role:    mcp.Role("user"),
				Content: &mcp.TextContent{Text: text},
			},
		},
	}, nil
}

func handleBpmnToSpecPrompt(_ context.Context, req *mcp.GetPromptRequest) (*mcp.GetPromptResult, error) {
	diagramID := promptArg(req, "diagram_id")

	var targetStep string
	if diagramID != "" {
		targetStep = fmt.Sprintf(
			"1. Call `vp_get_diagram` with `diagram_id: %q` to load the BPMN 2.0 `BusinessProcessDiagram` graph (pools, lanes, tasks, subprocesses, events, gateways, sequence flows, and message flows).",
			diagramID,
		)
	} else {
		targetStep = "1. Call `vp_get_active_diagram` to load the currently active BPMN 2.0 diagram (if no diagram is active or the active diagram is not a `BusinessProcessDiagram`, call `vp_list_diagrams` to locate the target BPMN diagram)."
	}

	text := strings.Join([]string{
		"Generate a structured, implementation-ready business process specification from the target BPMN 2.0 diagram using read-only inspection tools only.",
		"",
		"### Inspection Workflow (Read-Only)",
		targetStep,
		"2. Call `vp_get_element` on key activities, subprocesses, events, gateways, and flows to capture full documentation, BPMN metadata (task types, loop/compensation markers, triggers/results, conditions, attached sub-diagrams), and tagged values.",
		"3. Call `vp_get_traceability` on key process elements (such as tasks, subprocesses, or start/end events) to discover upstream requirements/use cases and downstream domain or system components.",
		"4. Do NOT modify the model or invoke write tools.",
		"",
		"### Required Specification Sections",
		"1. **Process Overview & Scope:** Diagram name, ID, purpose, and linked sub-diagrams.",
		"2. **Participants (Pools & Lanes):** Internal pools, nested lanes (responsibilities/roles), and external black-box participants.",
		"3. **Start & End Triggers:** Start events (trigger types, interrupting behavior) and end events (results/outcomes).",
		"4. **Activities & Subprocesses:** Ordered tasks and subprocesses with task types (`user`, `service`, `script`, `manual`, `send`, `receive`, `business_rule`), loop/multi-instance/compensation markers, and drill-down sub-diagrams.",
		"5. **Gateways & Branching Conditions:** Gateway types (`exclusive`, `parallel`, `inclusive`, `event_based`, `complex`), directions, explicit condition expressions, and default branches.",
		"6. **Boundary Event Exception & Escalation Flows:** Attached host activities, trigger types, interrupting vs. non-interrupting semantics, and exception handling paths.",
		"7. **Cross-Pool Message Flows:** Messages exchanged across pool boundaries, sender/receiver endpoints, and message names.",
		"8. **Upstream & Downstream Traceability:** Summary of `transit` and `trace` links discovered via `vp_get_traceability`.",
	}, "\n")

	return &mcp.GetPromptResult{
		Description: "Structured read-only BPMN 2.0 to business process specification workflow.",
		Messages: []*mcp.PromptMessage{
			{
				Role:    mcp.Role("user"),
				Content: &mcp.TextContent{Text: text},
			},
		},
	}, nil
}

func handleDomainConsistencyCheckPrompt(_ context.Context, req *mcp.GetPromptRequest) (*mcp.GetPromptResult, error) {
	rootID := promptArg(req, "root_element_id")

	var scopeLine string
	var scopeArgs string
	if rootID != "" {
		scopeLine = fmt.Sprintf("Scope this audit to the subtree rooted at element ID %q.", rootID)
		scopeArgs = fmt.Sprintf("with `root_element_id: %q`", rootID)
	} else {
		scopeLine = "Scope this audit across the entire active Visual Paradigm project root."
		scopeArgs = "at the project root (omit `root_element_id`)"
	}

	text := strings.Join([]string{
		"Perform a structured, strictly read-only domain model consistency audit of the Visual Paradigm repository.",
		scopeLine,
		"",
		"### Inspection Workflow (Read-Only)",
		"1. Call `vp_get_project_info` to inspect overall project metadata, diagram counts by type, total model element count, and unsaved/dirty state.",
		fmt.Sprintf("2. Call `vp_list_packages` %s to map the package/container skeleton, then call `vp_get_model_tree` %s (including `off_diagram_only: true` where helpful) to inspect repository hierarchy and off-diagram elements.", scopeArgs, scopeArgs),
		fmt.Sprintf("3. Call `vp_find_orphan_elements` %s (checking both `same_package` and `global` duplicate scopes as needed) to detect unused off-diagram elements and duplicate element names.", scopeArgs),
		"4. Call `vp_get_element` and `vp_get_traceability` on representative domain elements, use cases, and BPMN tasks to verify structural completeness and end-to-end `transit`/`trace` traceability chains.",
		"5. Do NOT modify the model or invoke write tools unless the user explicitly approves follow-up cleanup actions.",
		"",
		"### Required Audit Report Sections",
		"1. **Repository Snapshot:** Project name, diagram inventory, package hierarchy, and element totals.",
		"2. **Structural Gaps & Off-Diagram Elements:** Unused/orphaned elements not shown on any diagram and packages with unbalanced or unclear organization.",
		"3. **Naming Inconsistencies & Duplicates:** Duplicate element names (same-package and cross-package) and inconsistent naming or stereotype conventions.",
		"4. **Traceability Chain Integrity:** Missing, one-sided, or broken upstream/downstream `transit` and `trace` links across requirements, use cases, processes, and domain classes.",
		"5. **Prioritized Recommendations:** Concrete, read-only cleanup and governance recommendations ranked by impact.",
	}, "\n")

	return &mcp.GetPromptResult{
		Description: "Structured read-only repository-wide domain consistency audit workflow.",
		Messages: []*mcp.PromptMessage{
			{
				Role:    mcp.Role("user"),
				Content: &mcp.TextContent{Text: text},
			},
		},
	}, nil
}

func promptArg(req *mcp.GetPromptRequest, name string) string {
	if req == nil || req.Params == nil || req.Params.Arguments == nil {
		return ""
	}
	return strings.TrimSpace(req.Params.Arguments[name])
}
