# Roadmap

This document outlines the planned evolution of `vp-mcp-bridge` after the initial `v0.1.0` release. Priorities may adjust based on community feedback and Visual Paradigm Open API capabilities verified against local `openapi.jar` installations.

---

## v0.1.0 — Foundation (Released)

* **Read-Only Graph & Semantics:** Diagram listing and inspection (`vp_list_diagrams`, `vp_get_diagram`, `vp_get_active_diagram`), element details with where-used and sub-diagrams (`vp_get_element`), and repository search (`vp_search_elements`).
* **Write MVP:** Element CRUD, partial updates (documentation, stereotypes, tagged values), diagram node placement, core UML relationships, view-only removal, and explicit confirmation guard (`confirm=true`) for destructive model deletion.
* **Safety & Portability:** Loopback-only HTTP bridge on Swing EDT, `--read-only` / `VP_MCP_READ_ONLY` mode in the Go MCP server, cross-environment shell scripts (`_vp-env.sh`), local API indexing, and headless E2E test suite backed by a public `test-fixtures/sample.vpp`.

---

## v0.2.0 — Autonomous Diagramming, Rich UML & BPMN 2.0 (Completed)

**Milestone Goal:** Evolve `vp-mcp-bridge` from basic read/write inspection into an autonomous modeling bridge capable of creating and laying out new diagrams, visually inspecting results, authoring detailed UML contracts and sequence interactions, and reading/writing full BPMN 2.0 business processes—all verified end-to-end in headless mode.

### Package 1: Diagram Lifecycle, Layout & Visual Feedback
- **Goal & Outcome:** Agents are no longer limited to editing pre-existing canvases. They can spin up new diagrams from scratch, wire hierarchical subdiagrams, control element geometry and container nesting, apply Visual Paradigm's native auto-layout, and visually inspect diagrams as PNG or SVG (including in `--read-only` mode). This also establishes self-contained diagram creation for headless E2E tests.
- **Scope & MCP Tools:**
  - [x] `vp_create_diagram` (Write) — create new diagrams of supported VP diagram types.
  - [x] `vp_link_subdiagram` (Write) — attach an existing diagram as a subdiagram of a model element.
  - [x] `vp_update_diagram_element` (Write) — update visual bounds (`x`, `y`, `width`, `height`) and container parenting (`parent_diagram_element_id`).
  - [x] `vp_layout_diagram` (Write) — run Visual Paradigm's auto-layout with supported layout options.
  - [x] `vp_export_diagram_image` (Read-Only) — export diagrams to PNG (MCP `ImageContent`) or SVG without writing to arbitrary local filesystem paths.

### Package 2: Rich UML Modeling (Class & Sequence Diagrams)
- **Goal & Outcome:** Move beyond bare element stubs to semantically complete UML models. Agents can author full class contracts (visibility, typed attributes, operation signatures, parameters, multiplicity) and cohesive sequence diagrams where lifelines reference actual classifiers, control flow is structured with combined fragments, and messages bind to concrete operations.
- **Scope & MCP Tools:**
  - [x] Structured `Attribute` and `Operation` write and read support (visibility, types, parameters, multiplicity) across `vp_create_element`, `vp_update_element`, and `vp_get_element`.
  - [x] `Base Classifier` binding for `InteractionLifeLine` elements on Sequence Diagrams.
  - [x] `vp_create_combined_fragment` (Write) — `CombinedFragment` modeling (`alt`, `opt`, `loop`, operands, and guard conditions) with read support in `vp_get_diagram` and `vp_get_element`.
  - [x] Binding `Message` connectors directly to target `Operation` definitions.

### Package 3: BPMN 2.0 — Full Read Support & Reference Fixture
- **Goal & Outcome:** Give agents complete, single-call comprehension of existing BPMN 2.0 diagrams (including in `--read-only` mode) before adding BPMN write tools, verified against a rich reference BPMN diagram in the public test fixture.
- **Scope & Deliverables:**
  - [x] Extend `SampleFixtureGenerator` with a reference `BusinessProcessDiagram` covering all 8 core BPMN 2.0 constructs (including Boundary Events, Call Activity, nested lanes, and collapsed/expanded SubProcesses), gracefully skipping BPMN generation on Community Edition where `BusinessProcessDiagram` is edition-gated.
  - [x] Extend `vp_get_element` (`bpmn` details object) for all 8 core BPMN constructs (`Pool`, `Lane`, `Task`, `SubProcess`, `Event` with Boundary `attachedToId`, `Gateway`, `SequenceFlow`, `MessageFlow`) plus `Call Activity`, `loopType`, and `isForCompensation`.
  - [x] Extend `vp_get_diagram` and `vp_get_active_diagram` nodes and edges on `BusinessProcessDiagram` with lightweight BPMN summaries (`parentId`, `taskType`, `loopType`, `isForCompensation`, `collapsed`, `eventPosition`, `eventTrigger`, `attachedToId`, `gatewayType`, `conditionExpression`, `isDefault`).
  - [x] Add headless E2E read-only test coverage (`mcp-server/e2e/bpmn_read_e2e_test.go`, auto-skipping BPMN diagram assertions when running on a Community Edition fixture without BPMN diagrams while asserting zero `bpmn` noise on UML diagrams).

### Package 4: BPMN 2.0 — Containers & Activities (Write)
- **Goal & Outcome:** Enable agents to author the organizational backbone and typed activities of a BPMN 2.0 process—placing shapes directly into containers, controlling SubProcess collapsed/expanded presentation, and linking drill-down subdiagrams.
- **Scope & Deliverables:**
  - [x] Write support in `vp_create_element` / `vp_update_element` for `Pool`, `Lane`, `Task` (`task_type`, `loop_type`, `is_for_compensation`), and `SubProcess` (`sub_process_type`, `loop_type`, `ad_hoc`, `triggered_by_event`, `is_for_compensation`).
  - [x] Extend `vp_add_node_to_diagram` with optional `parent_diagram_element_id` for direct container placement (`Pool`, `Lane`, `SubProcess`, UML `Package`).
  - [x] Support `collapsed` view state control for `SubProcess` shapes via diagram view tools, plus verified SubProcess subdiagram drill-down via `vp_link_subdiagram`.
  - [x] Add headless E2E round-trip coverage (including orphan-free subtype updates and `--read-only` exclusion).

### Package 5: BPMN 2.0 — Events & Gateways (Write)
- **Goal & Outcome:** Enable agents to author process triggers, lifecycle boundaries, exception handling (Boundary Events), and branching logic using typed BPMN 2.0 Events and Gateways.
- **Scope & Deliverables:**
  - [x] Write support for `Event` (`start`, `intermediate`, `end`, event triggers, `interrupting`, `throwing`, and Boundary Event attachment via `attached_to_id`).
  - [x] Write support for `Gateway` (`exclusive`, `parallel`, `inclusive`, `event_based`, `complex`).
  - [x] Add headless E2E round-trip coverage (including trigger replacement without orphan sub-elements and `--read-only` exclusion).

### Package 6: BPMN 2.0 — Flows & `v0.2.0` Release Gate
- **Goal & Outcome:** Complete end-to-end BPMN 2.0 modeling by connecting activities, events, and gateways with conditional/default sequence flows and cross-pool message flows, validated through a full create -> populate -> layout -> export workflow and release readiness checks.
- **Scope & Deliverables:**
  - [x] Write support for `SequenceFlow` (`condition_expression`, `is_default`) and `MessageFlow` (cross-pool communication) in `vp_create_relationship` (and updates where appropriate).
  - [x] Full headless E2E BPMN 2.0 scenario (`vp_create_diagram` -> populate Pools/Lanes/Events/Tasks/SubProcess/Gateways/Flows -> `vp_layout_diagram` -> `vp_export_diagram_image`).
  - [x] Release gate: update `CHANGELOG.md`, `README.md`, `ROADMAP.md`, and `docs/vp-18-quirks.md`, and verify all Maven, Go, Bash, and headless E2E quality gates.

---

## v0.3.0 — Batch Workflows, Model Governance & Extended MCP Surface

The focus of `v0.3.0` shifts to reducing round-trips on larger models, auditing repository hygiene, and utilizing additional MCP protocol primitives.

### 1. Atomic Batch Mutations
* **`vp_batch_mutate`:** Execute multi-step authoring plans in a single MCP tool call using local temporary aliases (`$ref`) — e.g., creating multiple classes/tasks, placing them on a diagram, and wiring relationships in one EDT transaction pass.
* **Validation-First Execution:** Pre-validate type whitelists, parent compatibility, and `$ref` resolution before applying mutations.

### 2. Repository Navigation & Model Auditing (Read-Only)
* **`vp_get_model_tree` / `vp_list_packages`:** Navigate package hierarchies and inspect elements that exist in the model repository without appearing on any diagram.
* **`vp_find_orphan_elements`:** Detect unused repository elements and duplicate names across packages to assist with large-model cleanup.
* **Traceability Links:** Read and create `Transit` / `Trace` relationships across requirements, use cases, BPMN processes, and domain classes.
* **`vp_get_project_info` & `vp_save_project`:** Expose project metadata (name, diagram counts, dirty state) and optional explicit save triggers.

### 3. MCP Resources & Prompts
* **MCP Resources:** Expose read-only context URIs such as `vp://diagrams` and `vp://active-diagram` for clients supporting direct resource subscriptions.
* **MCP Prompts:** Provide reusable prompt templates (e.g., diagram review for modeling anti-patterns, BPMN-to-specification summary, domain model consistency check).

---

## Future / Backlog

* **Additional Modeling Notations:** ArchiMate, ERD, Deployment, and SysML diagram support based on verified `openapi.jar` coverage.
* **Windows Native Tooling:** PowerShell equivalents for helper scripts (`scripts/*.ps1`) and Windows Visual Paradigm installation auto-detection in the E2E harness.
* **Model Diffing:** Read-only comparison between two project snapshots to summarize structural changes in pull requests or design reviews.

---

## Guiding Constraints

All future milestones preserve the core invariants established in `v0.1.0`:
* **API Ground Truth:** Every Visual Paradigm integration is verified against the local `openapi.jar` — no speculative API calls and no proprietary VP binaries committed to the repository.
* **Clean Architecture:** Strict Hexagonal (Ports & Adapters) boundaries enforced by automated architecture tests, with all VP Open API calls isolated on the Swing EDT.
* **Safety First:** Loopback-only transport, explicit `--read-only` mode, and confirmation safeguards for destructive model operations.
* **Headless E2E Verification:** Every new modeling capability ships with unit tests and automated headless E2E coverage against public test fixtures.
