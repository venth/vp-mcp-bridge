# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.2.0] - 2026-12-24

### Added
- **Diagram Lifecycle, Geometry, Auto-Layout & Visual Export (Package 1)**:
  - `vp_create_diagram` — create new diagrams of supported Visual Paradigm types (including `ClassDiagram`, `InteractionDiagram`/`SequenceDiagram`, `UseCaseDiagram`, `ComponentDiagram`, `ActivityDiagram`, `BusinessProcessDiagram`/`BPMNDiagram`, `StateDiagram`, `DeploymentDiagram`, `PackageDiagram`, `ERDiagram`, etc.).
  - `vp_link_subdiagram` — idempotently attach an existing diagram as a drill-down sub-diagram on any model element.
  - `vp_update_diagram_element` — move, resize, reparent (or detach to root with `parent_diagram_element_id=""`), and toggle BPMN view states (`collapsed` on `BPSubProcess`, `black_box` on `BPPool`).
  - `vp_layout_diagram` — run Visual Paradigm's native auto-layout (`auto`, `hierarchical`, `orthogonal`, `organic`, `circular`, `tree`, `directed_tree`, etc., with optional orientation).
  - `vp_export_diagram_image` (Read-Only) — export diagrams to PNG (MCP `ImageContent`) or SVG markup with optional scale (`0.25–4.0`), available even in `--read-only` mode.
- **Rich UML Modeling for Class & Sequence Diagrams (Package 2)**:
  - Structured `attribute` and `operation` specifications (visibility, primitive or classifier-typed types, multiplicity, initial/default values, static/abstract flags, full-list `parameters` replacement without orphaned `Parameter` elements) in `vp_create_element` and `vp_update_element`.
  - `base_classifier_id` binding (and empty-string detach) on `InteractionLifeLine`.
  - `vp_create_combined_fragment` — create `CombinedFragment` frames (`alt`, `opt`, `loop`, `par`, `break`, etc.) with ordered guarded operands and covered lifelines on `InteractionDiagram`.
  - Rich `Message` relationships (`message_kind`, `operation_id` binding, `guard`) in `vp_create_relationship`.
- **BPMN 2.0 Full Read Support & Reference Fixture (Package 3)**:
  - Structured `bpmn` metadata on `vp_get_element` and lightweight `bpmn` node/edge summaries on `vp_get_diagram` and `vp_get_active_diagram` for Pools, Lanes (including nested ancestry), Tasks, SubProcesses, Call Activities, Events (Start, Intermediate, Boundary `attachedToId`, End), Gateways, SequenceFlows, and MessageFlows.
  - Reference `BusinessProcessDiagram` in `test-fixtures/sample.vpp` and `SampleFixtureGenerator` (gracefully skipped on Community Edition where `BusinessProcessDiagram` is edition-gated).
- **BPMN 2.0 Write Support — Containers, Activities, Events, Gateways & Flows (Packages 4–6)**:
  - Full authoring of `Pool`/`BPPool`, `Lane`/`BPLane`, `Task`/`BPTask`, `SubProcess`/`BPSubProcess`, `StartEvent`/`BPStartEvent`, `IntermediateEvent`/`BPIntermediateEvent` (standalone and Boundary Events via `attached_to_id` + `parent_diagram_element_id`), `EndEvent`/`BPEndEvent`, and `Gateway`/`BPGateway` in `vp_create_element` and `vp_update_element` with orphan-free sub-element cleanup.
  - Direct container/host placement via `parent_diagram_element_id` and BPMN view state controls (`collapsed`, `black_box`) in `vp_add_node_to_diagram` and `vp_update_diagram_element`.
  - `BPSequenceFlow`/`SequenceFlow` (plain, conditional `condition_expression`, `timeout`, `is_default`) and cross-pool `BPMessageFlow`/`MessageFlow` (with `message_name` backed by `IBPMessage`) in `vp_create_relationship`, plus partial updates and orphan-free `IBPMessage` cleanup (`message_name: ""`) in `vp_update_element`.
  - Full headless E2E BPMN 2.0 lifecycle verification (`vp_create_diagram` -> populate Pools, nested Lanes, Events, Boundary Event, Tasks, SubProcess, Gateways, SequenceFlows, MessageFlow -> `vp_layout_diagram` -> read-back -> `vp_export_diagram_image`).

### Notes
- BPMN 2.0 `BusinessProcessDiagram` authoring requires Visual Paradigm Standard Edition or higher; Community Edition cleanly skips BPMN E2E tests while all UML capabilities remain fully functional.

## [0.1.0] - 2026-04-12

### Added
- **Read-Only MCP Tools & Local REST Bridge**:
  - `vp_health` — verify bridge availability, Visual Paradigm runtime status, and active project info.
  - `vp_list_diagrams` — list diagrams in the open Visual Paradigm project.
  - `vp_get_active_diagram` — inspect the currently active diagram, including shapes, connectors, and optional bounds/documentation.
  - `vp_get_diagram` — inspect any diagram by ID with optional bounds and documentation.
  - `vp_get_element` — inspect a model element by ID with optional children, diagrams, relationships, scenarios, and tagged values.
  - `vp_search_elements` — search model elements by query, model type, stereotype, and pagination parameters.
- **Write MVP Tools & Read-Only Mode**:
  - `vp_create_element` — create new UML/model elements in the project.
  - `vp_update_element` — update element properties such as name and documentation.
  - `vp_delete_element` — delete a model element (with explicit confirmation guard).
  - `vp_create_relationship` — create relationships between model elements.
  - `vp_add_node_to_diagram` — place a model element as a shape node on a diagram with optional bounds.
  - `vp_remove_diagram_element` — remove a shape or view from a diagram without deleting the underlying model element.
  - `--read-only` flag on the `vp-mcp` MCP server to disable write tools and restrict sessions to read-only inspection.
- **Headless E2E Test Suite & Public Fixture**:
  - End-to-end Go test suite (`mcp-server/e2e`, build tag `e2e`) supporting both `--live` and `--headless` Visual Paradigm execution via `./scripts/run-e2e.sh`.
  - Deterministic public test fixture (`test-fixtures/sample.vpp`) and generator script (`scripts/generate-sample-fixture.sh`).
- **Developer Tooling & Portable Environment Scripts**:
  - Shared environment loader (`scripts/_vp-env.sh`) with `.env.local` support and OS auto-detection for macOS and Linux.
  - Local Visual Paradigm Open API index builder (`scripts/build-vp-api-index.sh`) for fast offline symbol search against `openapi.jar`.
  - GitHub Actions CI workflow (`.github/workflows/ci.yml`) covering Go formatting, vetting, race-enabled tests, E2E compilation checks, and shell script/repository hygiene checks.
