# Roadmap

This document outlines the planned evolution of `vp-mcp-bridge` after the initial `v0.1.0` release. Priorities may adjust based on community feedback and Visual Paradigm Open API capabilities verified against local `openapi.jar` installations.

---

## v0.1.0 — Foundation (Current Baseline)

* **Read-Only Graph & Semantics:** Diagram listing and inspection (`vp_list_diagrams`, `vp_get_diagram`, `vp_get_active_diagram`), element details with where-used and sub-diagrams (`vp_get_element`), and repository search (`vp_search_elements`).
* **Write MVP:** Element CRUD, partial updates (documentation, stereotypes, tagged values), diagram node placement, core UML relationships, view-only removal, and explicit confirmation guard (`confirm=true`) for destructive model deletion.
* **Safety & Portability:** Loopback-only HTTP bridge on Swing EDT, `--read-only` / `VP_MCP_READ_ONLY` mode in the Go MCP server, cross-environment shell scripts (`_vp-env.sh`), local API indexing, and headless E2E test suite backed by a public `test-fixtures/sample.vpp`.

---

## v0.2.0 — Diagram Authoring, Visual Feedback & BPMN 2.0

The primary goal of `v0.2.0` is enabling end-to-end creation and visual refinement of both UML and BPMN 2.0 diagrams without manual setup in the GUI.

### 1. Diagram Lifecycle & Visual Layout
* **`vp_create_diagram`:** Create new diagrams (`ClassDiagram`, `InteractionDiagram`, `UseCaseDiagram`, `ComponentDiagram`, `BPMNDiagram`) directly in the project.
* **`vp_link_subdiagram`:** Attach existing diagrams as sub-diagrams to model elements (e.g., linking a Sequence or BPMN diagram to a `UseCase` or `SubProcess`).
* **`vp_update_diagram_element`:** Move, resize, and reparent shapes inside container shapes (e.g., placing classes inside packages or tasks inside BPMN lanes).
* **`vp_layout_diagram`:** Trigger automated diagram layout via Visual Paradigm's native layout APIs (where available in headless and GUI modes).
* **`vp_export_diagram_image`:** Render a diagram to PNG/SVG for multimodal visual self-checks (catching overlapping labels or tangled connectors after automated edits).

### 2. BPMN 2.0 Modeling Support (Read & Write)
* **Structural Containers:** Full read/write support for `Pool` and `Lane` hierarchies with explicit parent-child shape containment (`parentShapeId` / `childShapeIds`) so agents preserve swimlane ownership.
* **Flow Objects:** Creation and semantic extraction of `Task` (with task type markers), `SubProcess`, `StartEvent` / `IntermediateEvent` / `EndEvent`, and `Gateway` (`Exclusive`, `Parallel`, `Inclusive`).
* **Connecting Objects:** First-class support for `SequenceFlow` (including condition expressions / guards) and cross-pool `MessageFlow`, plus `DataObject` / `DataAssociation` where exposed by `openapi.jar`.
* **Validation:** Guardrails against invalid connections (e.g., preventing `SequenceFlow` across pool boundaries where `MessageFlow` is required).

### 3. Richer UML Write Semantics
* **Full Member Signatures:** Setting types, visibility, multiplicity, and initial values on `Attribute`, plus typed parameters and return types on `Operation`.
* **Sequence Diagram Authoring:** Assigning `Base Classifier` to `InteractionLifeLine`, creating `CombinedFragment` frames (`alt`, `opt`, `loop`) with guarded operands, and binding `IMessage` calls to target `IOperation` definitions.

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

