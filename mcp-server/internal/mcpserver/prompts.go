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
			"1. Call `vp_validate_diagram` with `diagram_id: %q` first to gather deterministic UML / BPMN 2.0 notation and structural violations, and call `vp_get_diagram` with `diagram_id: %q` to load the diagram graph (nodes, containers, edges, and domain summaries).",
			diagramID,
			diagramID,
		)
	} else {
		targetStep = "1. Call `vp_get_active_diagram` to identify the currently active diagram and obtain its `id` (if no diagram is active, call `vp_list_diagrams` and ask which diagram to review), then call `vp_validate_diagram` on that `diagram_id` first to gather deterministic UML / BPMN 2.0 notation and structural violations."
	}

	text := strings.Join([]string{
		"Perform a structured, strictly read-only modeling review of the target Visual Paradigm diagram combining deterministic linter findings with semantic architectural analysis.",
		"",
		"### Inspection Workflow (Read-Only)",
		targetStep,
		"2. Report or reference the deterministic `vp_validate_diagram` findings concisely (using their rule IDs, rationales, and suggestions) without re-deriving mechanical syntax checks.",
		"3. Call `vp_get_element` on key elements of interest (e.g., classes with attributes/operations, lifelines, use cases, gateways, boundary events, subprocesses, or flows) to verify semantic details, documentation, and relationships.",
		"4. Optionally call `vp_export_diagram_image` (format: `png`) to visually inspect layout clarity, overlapping shapes, crossing connectors, or unreadable labels.",
		"5. Do NOT modify the model or invoke write tools unless the user explicitly asks you to apply changes after reviewing your findings.",
		"",
		"### Semantic Focus Areas (Beyond Deterministic Linter Rules)",
		"- Focus your analysis on higher-level business logic, domain modeling fidelity, naming clarity, modularity, responsibility boundaries, and architectural semantics rather than re-deriving mechanical notation checks already handled by `vp_validate_diagram`.",
		"- **BPMN 2.0 (`BusinessProcessDiagram`):** Business process clarity, meaningful task/event/lane naming, coherent responsibility boundaries across pools/lanes, appropriate exception-handling semantics, and end-to-end process completeness.",
		"- **UML (`ClassDiagram`, `InteractionDiagram`, `UseCaseDiagram`, `ActivityDiagram`, `StateMachineDiagram`, `ComponentDiagram`, `DeploymentDiagram`, etc.):** Domain abstraction quality, cohesive responsibilities (avoiding god classes or anaemic placeholders), meaningful operation/attribute contracts, clean dependency direction, and accurate behavioral/architectural semantics.",
		"",
		"### Required Output Format",
		"Summarize deterministic `vp_validate_diagram` rule violations concisely alongside your semantic review, grouping findings by severity (`High`, `Medium`, `Low`). For every finding, report:",
		"- **Affected Element(s) / Flow(s):** Name, type, and ID (plus rule ID for linter findings).",
		"- **Why It Violates UML / BPMN 2.0 or Architectural Conventions:** Clear explanation or rule rationale.",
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
