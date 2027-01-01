# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.5.0] - 2027-01-01

### Added
- **Semantic Model Diffing (`snapshot` & `diff` CLI + Go Library)**:
  - Added `vp-mcp-bridge snapshot` and `vp-mcp-bridge diff` CLI subcommands (`--mode=project` and `--mode=golden`, deterministic exit codes `0` identical / `1` semantic diff / `2` error) to capture geometry-noise-free project or diagram snapshots and compare them semantically.
  - Added read-only bridge endpoints `GET /snapshot` and `GET /diagrams/{id}/snapshot` (`schemaVersion: 1`, with `referencedDiagrams` for diagram-scoped snapshots and strict 0-diff parity across all `31/31` fixture diagrams) alongside the extracted `ReadRequestHandler`.
  - Added reusable Go `internal/modeldiff` canonicalization and semantic diffing library (strict `ValidateWire`, resilient `Canonicalize` with ID-free `~dangling` sentinels, Myers/LCS sequence alignment, and `AssertMatchesGoldenSnapshot`).
- **Runtime Capabilities & Startup Diagnostics**:
  - Surfaced structured runtime `capabilities` (`edition_tier`, `diagram_types`, `export_formats`, `resolution_source`) consistently across `GET /health`, `vp_get_project_info` / `vp://project`, and `vp-mcp-bridge doctor`, so AI agents, CLI diagnostics, and tests query concrete runtime support instead of parsing raw edition strings.
  - Announced plugin startup, version, loopback bridge URL, and resolved edition/capabilities cleanly in `vp.log` (and Message Pane when available, headless-safe).
- **Diagram Deletion & Sequence Diagram Ergonomics**:
  - Added `vp_delete_diagram` (Write, requires `confirm=true`) — deletes a diagram canvas while preserving shared models on structural diagrams (e.g. `ClassDiagram`), cascading diagram-local models on `InteractionDiagram`, and detaching `subDiagram` links cleanly.
  - Added Sequence `Message` auto-stacking with optional `message_y`, 4-point self-message routing, default `300px` lifeline height with automatic lifeline height extension, and explicit `HTTP 422` rejection in `vp_layout_diagram` on `InteractionDiagram`.
- **Golden Specification Live Verification & BPMN 2.0 XML Export**:
  - Added opt-in `//go:build live` Golden Specification suite (`TestGolden*`) covering UML 2.5 Order Processing (`ClassDiagram` + `InteractionDiagram`), SysML Braking Safety Requirements (`RequirementDiagram` + multi-hop traceability), and OMG *BPMN 2.0 by Example* (*Pizza Collaboration*), verified simultaneously against the built-in linter, `modeldiff` (`ModeGolden`), a pure-Go SVG geometric invariants oracle (full 2D affine transform composition, local clip-path support, truncation/overlap/containment checks), and offline OMG `BPMN20.xsd` validation via `scripts/fetch-omg-bpmn-xsd.sh` + `xmllint --nonet`.
  - Added fail-closed `sandbox.vpp` live test guard (`scripts/init-sandbox-vpp.sh`, `GET /health` `sandbox` flag), capability-driven edition skipping, and `VP_LIVE_KEEP=1` visual inspection mode.
  - Added read-only `GET /diagrams/{id}/bpmn-xml` endpoint (`BpmnXmlExportService`, `vpclient.ExportBpmnXML`) and `BpmnConnectorGeometrySupport` so API-created BPMN connectors emit OMG `DI.xsd`-compliant waypoints in headless and live exports.

### Changed
- **Consistent Edition-Gating & Deletion Field Naming**:
  - Standardized `HTTP 422` mapping for edition-gated `UnsupportedOperationException` errors across single endpoints and aligned wire casing for shared `capabilities` across `/health` and `/project`.
  - Renamed `removedDiagramCount` -> `affectedDiagramCount` on element deletion responses.
  - Isolated headless E2E plugin execution under a temporary `-Duser.home` so headless runs never touch the user's live Visual Paradigm Desktop plugins directory.

### Fixed
- **Safe Repository Cleanup & Generalization Cycle Prevention**:
  - Added `ElementDeletionSupport` to clean up incident relationships before `IModelElement.delete()`, preventing dangling relationship references and enabling strict 0-violation `ValidateWire` snapshots (removing `snapshot_allowlist.go`).
  - Added creation-time `HTTP 409` `IGeneralization` cycle detection (1/2/N-cycles) across single-endpoint, batch `dry_run: true`, and batch `dry_run: false` paths.

## [0.4.2] - 2026-12-29

### Added
- **Undockable Non-Modal Linter Window (`adapter.ui`)**: Extracted `LintPanelHostController`, `SwingLintWindowHost` (`alwaysOnTop=false`, `DO_NOTHING_ON_CLOSE`, minimum window dimensions, in-session bounds memory), and `VpMessagePaneHost` so architects can toggle linter results between Visual Paradigm's Message Pane and a separate movable window without macOS JIDE floating-pane quirks, hiding the redundant in-pane `Close` button while undocked and wiring idempotent EDT-safe `dispose()` teardown into `VpPluginRuntime` on plugin unload.
- **Opt-In Live Visual Regression Suite (`//go:build live`)**: Added `mcp-server/e2e/regression_live_test.go` (excluded from default CI) guarding BPMN SVG captions, `Requirement` vertical bounds, and `InteractionDiagram` `Activation` parent resolution against live Visual Paradigm 18.1.
- **Architecture Spikes, Seam Review & Agent Navigation Docs**:
  - Added verified Visual Paradigm 18.1 Enterprise Decision Tables (`IDTB*` / `IDM*`), headless `ModelConvertionManager.exportBPMN`, and edition-introspection spike report (`docs/spikes/decision-tables.md`).
  - Added Semantic Model Diffing & Canonical Snapshot (`schemaVersion: 1`) spike report (`docs/spikes/model-diffing.md`).
  - Added `v0.4.2` Seam-Level Architectural Review (`docs/reviews/v0.4.2-seam-review.md`), updated `docs/vp-18-quirks.md`, and added a concise `Package Map` to `AGENTS.md`.

### Changed
- **MCP Ergonomics Polish**: Strengthened first-sentence `vp_batch_mutate` nudges on single-write tools, added `Activation` diagram-only (`404`) guidance across `vp_get_diagram`, `vp_get_element`, and `ServerOptions.Instructions`, and omitted write/batching instructions in `--read-only` mode (guarded by `schema_budget_test.go`).

### Fixed
- **API-Created Shape & Connector Captions (`CaptionResetHelper`)**: Reset uninitialized `0x0` `ICaptionUIModel` bounds and deferred reset flags across node creation, diagram element updates, connector creation, label-affecting element updates (`name`, stereotypes, `baseClassifierId`), and post-layout (preserving `IBPPoolUIModel` and `IBPLaneUIModel` vertical swimlane headers).
- **`Requirement` Shape Vertical Clipping**: Enforced a `240px` minimum default height when `height` is omitted on `vp_add_node_to_diagram` for `Requirement` elements to prevent attribute clipping under macOS font metrics while honoring explicit `height` values verbatim.

## [0.4.1] - 2026-12-26

### Added
- **One-Command MCP Client Configuration (`configure-client`)**: Added `vp-mcp-bridge configure-client --client <antigravity|claude-desktop|claude-code|cursor>` (with `--config-path`, `--dry-run`, `--read-only`, and `--bridge-url`) performing non-destructive atomic JSON merges, symlink-preserving writes, and absolute binary path resolution for macOS GUI clients.
- **Contributor Setup & Automated Release Publishing**: Added `scripts/link-mcp.sh` to build the local Go binary and link it into Antigravity in one step, and `scripts/publish-release.sh` for end-to-end release pre-flight checks, packaging, Homebrew Portable Ruby (`--disable-gems`) formula validation, tagging, GitHub Releases, and `--tap-dir` Homebrew tap updates.
- **Embedded Notation & Batching MCP Guides (`vp://guides/*`)**: Added 4 static embedded markdown resources (`vp://guides/bpmn`, `vp://guides/uml`, `vp://guides/requirements`, `vp://guides/batch-and-layout`, `text/markdown`, zero HTTP calls, available in both default and `--read-only` modes).

### Changed
- **Slimmer MCP Tool Schemas & Batching Nudges**: Reduced `tools/list` payload size by ~27.5% (`103.5 KB` -> `75.0 KB`, largest single tool `-52%`) by moving verbose notation examples into `vp://guides/*` and adding explicit `vp_batch_mutate` nudges to single-write tools (`vp_create_element`, `vp_add_node_to_diagram`, `vp_create_relationship`).
- **Aligned Diagnostics & Client Documentation**: Aligned `vp-mcp-bridge doctor` config snippets with `configure-client` output and documented MCP client differences (such as Antigravity prompt handling and the direct `vp_validate_diagram` -> `vp_get_diagram` fallback workflow) in `README.md`.
- **Adapter Modularization**: Split `VpWriteApiGateway` (`6,985` -> `330` lines across `adapter.write`) and `BatchMutationExecutor` (`4,280` -> `206` lines across `adapter.batch`) into cohesive per-notation delegates, removing both from `LEGACY_LINE_COUNT_RATCHET` and lowering the `SampleFixtureGenerator` ratchet (`1,167` -> `1,039`).

### Fixed
- **Sequence Diagram `Activation` `parentId` Export**: Resolved `InteractionDiagram` `Activation` `parentId` export in `vp_get_diagram` and `vp_get_active_diagram` via Visual Paradigm 18.1 ownership APIs (`PROP_ACTIVATIONS` and `IMessage` endpoint fallbacks, including model-less `IInteractionActor` activations), eliminating false-positive `UML-SEQ-001` linter warnings on real sequence diagrams; documented the quirk in `docs/vp-18-quirks.md`.

## [0.4.0] - 2026-12-26

### Added
- **Turnkey Installation, CLI Diagnostics & Homebrew Distribution (Package 6)**:
  - Install with one command via Homebrew (`brew install venth/tap/vp-mcp-bridge`), install/upgrade the Visual Paradigm plugin atomically with `vp-mcp-bridge install-plugin` (including `--dry-run`, `--vp-dir`, `--plugins-dir`, `--plugin-archive`, and Visual Paradigm 18.1+ verification), and self-diagnose setups with `vp-mcp-bridge doctor` (checks CLI version, VP 18.1+ installation, on-disk plugin files, loopback bridge health, stale running plugin mismatch warnings, and prints a ready-to-paste MCP client JSON config snippet).
  - Added `vp-mcp-bridge version` (`--version` / `-v`), release packaging script (`scripts/package-release.sh`) producing SHA-256 checksummed plugin and cross-compiled macOS/Linux CLI archives (`darwin/arm64`, `darwin/amd64`, `linux/amd64`, `linux/arm64`), and Homebrew Tap formula template (`packaging/homebrew/vp-mcp-bridge.rb.tmpl`).
  - Added optional `pluginVersion` (sourced from Maven-filtered metadata) and `vpVersion` fields to `GET /health` so `doctor` and clients can detect stale running plugin versions after upgrades.
  - Updated `scripts/deploy-plugin.sh` to replace `plugin.xml` and `vp-mcp-bridge.jar` atomically (`tmp` + `mv`).
- **One-Click Diagram Validation Inside Visual Paradigm (Package 5)**:
  - Added **Tools -> Lint Active Diagram** menu/toolbar action and diagram context-menu **Lint Diagram** action backed by the shared deterministic linter engine on the Swing EDT.
  - Non-blocking results panel displaying violations, rule rationales, and click-to-highlight navigation directly to offending diagram elements.
- **Deterministic UML & BPMN 2.0 Linter in MCP (Package 4)**:
  - `vp_validate_diagram` (Read-Only) — runs deterministic structural and notation rules across UML and BPMN 2.0 diagrams, returning severity, rule ID, affected IDs, rationale, and remediation suggestions (also wired into the `vp_review_diagram` MCP prompt).
- **Requirements & Test Cases (Package 3)**:
  - Full read/write support for `Requirement`, `RequirementDerive`, and `TestCase` (`requirement` and recursive `test_case` steps) integrated with `vp_get_traceability`, `vp_create_traceability_link`, `vp_delete_traceability_link`, and `vp_batch_mutate`.
- **Rich Structural & Behavioral UML (Packages 1–2)**:
  - Full read/write modeling and batch mutation support for `ActivityDiagram` (actions, control/object nodes, swimlane partitions, control/object flows), `StateMachineDiagram` (states with `entry`/`do_activity`/`exit`, composite nesting, pseudo-states, transitions with `trigger`/`guard`/`effect`), `ComponentDiagram` (components, ports, provided/required interfaces), and `DeploymentDiagram` (nodes, artifacts, deployment specs, manifestations).

### Changed
- **Binary Rename (`vp-mcp` -> `vp-mcp-bridge`)**: Renamed the Go CLI/MCP server package and binary from `cmd/vp-mcp` (`vp-mcp`) to `cmd/vp-mcp-bridge` (`vp-mcp-bridge`) while preserving 100% backward-compatible default stdio MCP server invocation (`vp-mcp-bridge [--read-only]`). Homebrew installations also provide a `vp-mcp` compatibility symlink pointing to `vp-mcp-bridge`.

## [0.3.0] - 2026-12-24

### Added
- **Repository Navigation, Orphan Auditing & Project State (Package 1)**:
  - `vp_get_project_info` (Read-Only) — inspect active project metadata (name, backing file status with safe basename only, dirty/unsaved state, diagram counts by type, total model element count, and Visual Paradigm edition).
  - `vp_list_packages` (Read-Only) — traverse the package/container (`Package`, `Model`, `Subsystem`) hierarchy skeleton with depth control.
  - `vp_get_model_tree` (Read-Only) — traverse the hierarchical model repository including off-diagram elements, supporting `types`, `off_diagram_only`, `max_depth`, and `max_nodes` caps.
  - `vp_find_orphan_elements` (Read-Only) — audit repository hygiene by detecting unused off-diagram elements (excluding VP internal metadata, relationships, structural sub-elements, and containers) and duplicate element names (`same_package` or `global` scope).
  - `vp_save_project` (Write) — explicitly save the open project in place to its backing `.vpp` file without triggering blocking GUI dialogs.
- **Traceability Links — `Transit` & UML `Trace` (Package 2)**:
  - `vp_get_traceability` (Read-Only) — traverse upstream and/or downstream `transit` (VP Model Transitor) and UML `trace` relationships up to `max_depth` hops with cycle protection and node caps.
  - `vp_create_traceability_link` (Write) — idempotently create cross-notation `transit` or UML `«trace»` links between any two model elements.
  - `vp_delete_traceability_link` (Write) — remove `transit` or `trace` links (with optional `relationship_id` disambiguation) without deleting either endpoint element.
  - Extended `vp_get_element` with an optional 1-hop `traceability` summary when direct `transit` or `trace` links exist.
- **Atomic Batch Mutations (Package 3)**:
  - `vp_batch_mutate` (Write) — upfront Phase 1 read-only validation (supporting `dry_run=true`) and single-EDT execution of 1–100 constructive operations with local `$ref:<alias>` substitution and reverse-order compensation on mid-batch runtime failure. Destructive operations and `save_project` are rejected.
- **MCP Resources & Prompts (Package 4)**:
  - **4 Static MCP Resources (`application/json`):** `vp://project`, `vp://diagrams`, `vp://active-diagram`, and `vp://packages`.
  - **2 MCP Resource Templates (`application/json`):** `vp://diagrams/{id}` and `vp://elements/{id}`.
  - **3 Read-Only MCP Prompts:** `vp_review_diagram`, `vp_bpmn_to_spec`, and `vp_domain_consistency_check`.
  - All MCP Resources and Prompts are read-only and remain registered in both default and `--read-only` / `VP_MCP_READ_ONLY` modes.
- **Documentation & VP 18.1 Quirks**:
  - Documented verified Visual Paradigm 18.1 Open API quirks in `docs/vp-18-quirks.md` covering internal project metadata filtering, same-package name disambiguation, headless `saveProject()` and `isModified()`, `ITransitProperty` symmetry, UML `«trace»` representation, single-EDT batch re-entrancy, and reverse-order compensation.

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
