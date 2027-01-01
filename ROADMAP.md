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

## v0.3.0 — Batch Workflows, Model Governance & Extended MCP Surface (Completed)

**Milestone Goal:** Reduce round-trips on larger models, enable repository-wide hygiene and traceability auditing, and expose read-only MCP Resources and Prompts alongside the existing tool surface—all verified end-to-end in headless mode.

### Package 1: Repository Navigation, Orphan Auditing & Project State
- **Goal & Outcome:** Give agents full visibility into the model repository beyond open diagrams—including package hierarchies, off-diagram elements, unused orphans, duplicate names, project metadata, and explicit in-place saving.
- **Scope & MCP Tools:**
  - [x] `vp_get_project_info` (Read-Only) — project name, backing file status (basename only), dirty state, diagram counts by type, total element count, and VP edition.
  - [x] `vp_list_packages` (Read-Only) — fast package/container hierarchy skeleton with configurable `max_depth`.
  - [x] `vp_get_model_tree` (Read-Only) — hierarchical repository tree including off-diagram elements, type filtering, `off_diagram_only`, and node caps.
  - [x] `vp_find_orphan_elements` (Read-Only) — unused off-diagram element audit (filtering VP internal metadata) and duplicate name detection (`same_package` / `global`).
  - [x] `vp_save_project` (Write) — explicit in-place project save (`ProjectManager.saveProject()`) with pre-check to prevent blocking GUI dialogs.

### Package 2: Traceability Links (`Transit` & UML `Trace`)
- **Goal & Outcome:** Enable cross-notation traceability across requirements, use cases, BPMN processes, and domain classes using both Visual Paradigm Model Transitor (`transit`) and UML `«trace»` (`trace`) relationships.
- **Scope & MCP Tools:**
  - [x] `vp_get_traceability` (Read-Only) — multi-hop upstream/downstream traceability traversal with cycle protection and node caps.
  - [x] `vp_create_traceability_link` (Write) — idempotent creation of `transit` and UML `«trace»` links.
  - [x] `vp_delete_traceability_link` (Write) — link removal (with optional `relationship_id` disambiguation) preserving both endpoint elements.
  - [x] Extend `vp_get_element` with a 1-hop `traceability` summary when direct `transit` or `trace` links exist.

### Package 3: Atomic Batch Mutations (`vp_batch_mutate`)
- **Goal & Outcome:** Execute multi-step constructive authoring plans in a single MCP tool call and Swing EDT pass with local alias substitution (`$ref:<alias>`), read-only `dry_run` pre-validation, and reverse-order compensation on runtime failure.
- **Scope & Deliverables:**
  - [x] `vp_batch_mutate` (Write) — validate upfront (Phase 1) and execute 1–100 constructive operations atomically with `$ref:<alias>` resolution, `dry_run=true` support, and reverse-order rollback on mid-batch failure.
  - [x] Reject destructive operations and `save_project` inside batches.
  - [x] Headless E2E verification covering `dry_run` (zero mutation / `isModified == false`), multi-step `$ref` chaining, and mid-batch rollback leaving zero lingering diagrams or orphans.

### Package 4: MCP Resources, Prompts & `v0.3.0` Release Gate
- **Goal & Outcome:** Expose read-only MCP Resources, Resource Templates, and structured MCP Prompts (available in both default and `--read-only` modes), bump release metadata to `0.3.0`, and pass the full release gate.
- **Scope & Deliverables:**
  - [x] **4 Static MCP Resources (`application/json`):** `vp://project`, `vp://diagrams`, `vp://active-diagram`, `vp://packages`.
  - [x] **2 MCP Resource Templates (`application/json`):** `vp://diagrams/{id}`, `vp://elements/{id}`.
  - [x] **3 Read-Only MCP Prompts:** `vp_review_diagram`, `vp_bpmn_to_spec`, `vp_domain_consistency_check`.
  - [x] Release gate: bump active versions to `0.3.0`, update `CHANGELOG.md`, `README.md`, and `ROADMAP.md`, and verify all Maven, Go, Bash, and headless E2E quality gates.

---

## v0.4.0 — Complete UML, Built-In Linter & Turnkey Distribution (Completed)

**Milestone Goal:** Complete core behavioral and structural Rich UML coverage, add Requirements & Test Cases for end-to-end traceability, ship a deterministic notation linter with architectural explanations across both MCP and the Visual Paradigm UI, and deliver zero-friction installation via Homebrew and a built-in CLI installer.

### Package 1: Behavioral Rich UML (Activity & State Machine Diagrams)
- **Goal & Outcome:** Enable full read/write modeling for Activity and State Machine diagrams within the existing MCP tool surface (including swimlane partitions, composite states, internal behaviors, triggers/guards/effects, and atomic `vp_batch_mutate` support).
- **Scope & Deliverables:**
  - [x] Diagram creation and read/write support for `ActivityDiagram` (`Action`, `InitialNode`, `ActivityFinalNode`, `FlowFinalNode`, `DecisionNode`, `MergeNode`, `ForkNode`, `JoinNode`, `ActivityPartition`, `ObjectNode`, `ControlFlow`, `ObjectFlow`).
  - [x] Diagram creation and read/write support for `StateMachineDiagram` (`State` with `entry`/`do_activity`/`exit` and composite nesting, pseudo-states, `FinalState`, `Transition` with `trigger`/`guard`/`effect`, and `Region` where required by VP 18.1).
  - [x] Context-scoped read projections (`activity` / `stateMachine`) with zero noise on other diagram types, plus `vp_batch_mutate` validation, `dry_run`, `$ref`, and orphan-free rollback.
  - [x] Headless E2E verification (`mcp-server/e2e/activity_state_e2e_test.go`) covering round-trips, orphan-free behavior/guard updates, batch rollback, and `--read-only` mode.

### Package 2: Structural Rich UML (Component & Deployment Diagrams)
- **Goal & Outcome:** Complete core UML structural modeling with components, ports, provided/required interfaces, deployment nodes, artifacts, and deployment/manifestation links.
- **Scope & Deliverables:**
  - [x] Read/write support for `ComponentDiagram` and `DeploymentDiagram` elements, container nesting, and relationships across existing CRUD, view, and `vp_batch_mutate` tools.
  - [x] Context-scoped read projections with zero noise on other diagram types and headless E2E round-trip verification.

### Package 3: Requirements & Test Cases
- **Goal & Outcome:** Extend end-to-end modeling and traceability from business requirements down to architecture, processes, and verification test cases.
- **Scope & Deliverables:**
  - [x] Read/write support for `Requirement`, `RequirementDerive`, and `TestCase` (`IRequirement`, `IRequirementDerive`, `ITestCase`).
  - [x] Integration with existing traceability traversal and linking (`vp_get_traceability`, `vp_create_traceability_link`, `vp_delete_traceability_link`) and headless E2E verification.

### Package 4: Built-In Deterministic UML & BPMN 2.0 Linter (Core + MCP)
- **Goal & Outcome:** Offload mechanical notation checks from LLMs to a fast, deterministic, domain-pure rule engine inside the plugin that reports structural/notation violations alongside clear explanations of *why* each rule exists (without risky auto-rewrites).
- **Scope & Deliverables:**
  - [x] Pure-domain validation engine (zero `com.vp.*` / Swing coupling) covering core UML and BPMN 2.0 notation rules with severity, rule ID, affected element/diagram IDs, and human-readable rationale.
  - [x] `vp_validate_diagram` (Read-Only) — run deterministic validation on a target diagram (available in both default and `--read-only` modes).
  - [x] Integrate `vp_validate_diagram` guidance into the `vp_review_diagram` MCP prompt so AI reviews focus on business and architectural semantics.
  - [x] Unit tests for every rule plus headless E2E verification against valid and intentionally flawed diagrams.

### Package 5: One-Click Diagram Validation Inside Visual Paradigm
- **Goal & Outcome:** Human architects can validate the active diagram with one click inside Visual Paradigm — no MCP client required — and see each violation with an inline explanation and click-to-highlight navigation to the offending element (powered by the same deterministic linter engine).
- **Scope & Deliverables:**
  - [x] Visual Paradigm menu/toolbar action on the active diagram running the shared linter engine on the Swing EDT.
  - [x] Non-blocking results panel/dialog displaying violations, rule explanations, and direct click-to-select navigation to the offending diagram element.
  - [x] Preserve headless stability and `ArchitectureBoundaryTest` isolation (`javax.swing.*` / `com.vp.*` strictly inside the adapter layer).

### Package 6: One-Command Installation (Homebrew) & CLI Diagnostics + `v0.4.0` Release Gate
- **Goal & Outcome:** Users install everything with one command (`brew install`) and self-diagnose setup with `doctor` — including ready-to-paste MCP client configuration output — without manual JDK/Maven/Go setup. The release gate adds a live AI + linter ergonomics check to catch misleading tool descriptions or error messages before tagging.
- **Scope & Deliverables:**
  - [x] Go CLI subcommands `vp-mcp-bridge install-plugin` (supporting `--dry-run`, `--vp-dir`, and VP 18.1+ compatibility checks against the bundled plugin archive) and `vp-mcp-bridge doctor` (local installation, plugin version, loopback bridge health diagnostics, and ready-to-paste MCP client config output).
  - [x] Release packaging script producing the pre-compiled plugin bundle (`plugin.xml`, compiled JAR with `provided`-scoped VP API, compatibility manifest, checksums) alongside cross-compiled Go binaries for GitHub Releases and a Homebrew Tap formula (`brew install venth/tap/vp-mcp-bridge`).
  - [x] Release gate: bump active versions to `0.4.0`, update `CHANGELOG.md`, `README.md`, `ROADMAP.md`, and `docs/vp-18-quirks.md`, and pass all Maven, Go, Bash, and headless E2E quality gates.
  - [x] Live AI + `vp_validate_diagram` ergonomics check (2–3 realistic modeling-and-linting scenarios) recorded as part of the release gate — verified 2026-12-26 (3/3 pass): BPMN 2.0 two-pool collaboration with expanded sub-process (`11` rules, `0/0/0`, single 62-op `vp_batch_mutate`), UML State Machine with composite state and guards (`6` rules, `0/0/0`, `filteredCount: 0`), and read-only review on a real `InteractionDiagram` (`5` rules, `0/0/0`, unnamed `reply` messages accepted without false positives). Published as `v0.4.0` via GitHub Releases and `venth/homebrew-tap`.

---

## v0.4.1 — Adapter Modularization, Client DX & AI Ergonomics (Completed)

**Milestone Goal:** Pay down adapter size debt so future notations stay easy to add, streamline local and end-user MCP client setup, and apply concrete ergonomics and release-automation lessons from the `v0.4.0` release gate.

### Architecture & Maintenance Hygiene
- [x] Split oversized adapter classes (`VpWriteApiGateway`, `BatchMutationExecutor`) into per-notation delegates registered by thin coordinators, and lower the `ArchitectureBoundaryTest` line-count ratchet accordingly.
- [x] Investigate `InteractionDiagram` `Activation` `parentId` export in `vp_get_diagram` (observed as `""` on real VP 18.1 diagrams during `v0.4.0` P6b review).

### AI Ergonomics & MCP Surface (guided by `v0.4.0` P6b findings)
- [x] Follow-up MCP schema slimming and `vp://guides/*` resources, including explicit `vp_batch_mutate` nudging in single-write tool descriptions (`vp_create_element`, `vp_add_node_to_diagram`, `vp_create_relationship`) to avoid 30+ sequential calls on multi-element diagrams.
- [x] Document MCP client differences in `README.md` (e.g., clients such as Antigravity not auto-exposing MCP Prompts like `vp_review_diagram`, and the direct `vp_validate_diagram` -> `vp_get_diagram` fallback workflow).

### Client DX & Release Automation
- [x] Add `vp-mcp-bridge configure-client --client <antigravity|claude-desktop|claude-code|cursor>` (with `--config-path`, `--dry-run`, `--read-only`, and `--bridge-url`) performing non-destructive atomic JSON merges and resolving the absolute binary path (e.g., `/opt/homebrew/bin/vp-mcp-bridge`) for macOS GUI clients.
- [x] Add an idempotent contributor helper `scripts/link-mcp.sh` to build the local Go binary and atomically link it in `~/.gemini/config/mcp_config.json` after cloning.
- [x] Add `scripts/publish-release.sh` (pre-flight checks, `--dry-run`, tagging, `gh release create`, and `venth/homebrew-tap` updates) validating the rendered Homebrew formula with Homebrew's Portable Ruby (`$(brew --repository)/Library/Homebrew/vendor/portable-ruby/current/bin/ruby`) and falling back to `/usr/bin/ruby` so legacy RVM rubies in `PATH` do not fail on `<<~EOS`.

---

## v0.4.2 — Visual Correctness, UI Ergonomics, Enterprise Spikes & Architectural Readiness (Completed)

**Milestone Goal:** Lock in diagram rendering correctness with an automated live regression suite, finish the macOS-friendly undockable linter panel, maximize the active VP 18.1 Enterprise window with targeted API spikes before `v0.5.0`, and run an evidence-based seam review so the next major release builds on clean foundations.

### Package 1: Live AI Ergonomics Gate, Caption/Bounds Fixes & Opt-In Live Regression Suite *(Completed)*
- **Goal & Outcome:** Validate `v0.4.1` schema slimming on live VP 18.1, fix real rendering defects discovered during live testing (`0x0` `ICaptionUIModel` on API-created BPMN shapes/connectors and vertical clipping on `Requirement` shapes), strengthen lazy-loading MCP ergonomics, and establish a permanent `//go:build live` regression suite (`1 quirk -> 1 test`).
- **Scope & Deliverables:**
  - [x] Run live AI ergonomics gate on `v0.4.1` (BPMN 2.0 authoring, read-only `InteractionDiagram` audit verifying `Activation.parentId` / zero false `UML-SEQ-001`, and Requirements diagram creation).
  - [x] Add `CaptionResetHelper` in `adapter.write` (preserving `IBPPoolUIModel` / `IBPLaneUIModel` vertical headers) wired across node creation, diagram element updates, connector creation, label-affecting element updates (`name`, stereotypes, `baseClassifierId`), and post-layout.
  - [x] Enforce `Requirement` minimum default height (`240px` when omitted) to prevent vertical clipping under macOS font metrics, and document both quirks in `docs/vp-18-quirks.md`.
  - [x] Strengthen MCP ergonomics: first-sentence `vp_batch_mutate` nudges on single-write tools, `Activation` diagram-only (`404`) guidance across tools and `ServerOptions.Instructions` (omitting batch guidance in `--read-only` mode), guarded by `schema_budget_test.go`.
  - [x] Seed `mcp-server/e2e/regression_live_test.go` (`//go:build live`, excluded from default CI) covering BPMN SVG captions, Requirement vertical bounds, and Sequence activations, verified Red on `v0.4.1` and Green on patched VP 18.1.

### Package 2: Undockable Linter Panel (`adapter.ui`) *(Completed)*
- **Goal & Outcome:** Allow architects to toggle linter results between Visual Paradigm's Message Pane and a plugin-owned non-modal `JFrame` (`alwaysOnTop=false`), eliminating macOS JIDE floating-pane quirks (non-draggable, forced always-on-top, lingering empty Message window on close) while keeping `LintResultsView.java` under the 600-line architecture limit.
- **Scope & Deliverables:**
  - [x] Extract window hosting and state transitions into `LintPanelHostController`, `SwingLintWindowHost` (`alwaysOnTop=false`, `DO_NOTHING_ON_CLOSE`, in-session bounds memory), and `VpMessagePaneHost` in `adapter.ui`, keeping `LintResultsView.java < 600` lines with zero ratchet additions.
  - [x] Ensure closing the undocked `JFrame` via system `X` captures bounds, closes cleanly without opening Message Pane, and resets to `DOCKED` for the next lint run; wire idempotent `dispose()` into plugin unload teardown.
  - [x] Cover state transitions and Swing window invariants with headless/non-headless unit tests, verify live on macOS VP 18.1, and document the JIDE quirk in `docs/vp-18-quirks.md`.

### Package 3: Spike — VP Decision Tables (`IDTB*` / `IDM*`) & Enterprise API Reconnaissance *(Time-Sensitive)* *(Completed)*
- **Goal & Outcome:** Verify Visual Paradigm 18.1 Enterprise Open API capabilities while an Enterprise license is active, leaving clear architectural decisions on `main` with zero half-baked production code.
- **Scope & Deliverables:**
  - [x] Audit `.vp-api-index/` and run a disposable runtime spike on live VP 18.1 Enterprise for Decision Tables (`IDTB*` / `IDM*`) covering read, write, layout, and diagram export behavior.
  - [x] Read-only reconnaissance: check programmatic BPMN 2.0 XML / XMI export support in VP Open API (to evaluate independent OMG XSD validation for `v0.5.0` Golden Live Tests).
  - [x] Check how VP 18.1 Open API exposes edition/license introspection and record a verified capability matrix (Enterprise vs. Community Edition) for supported diagram types and exports, establishing the contract for `v0.5.0` runtime capabilities discovery.
  - [x] Deliverables on `main`: `docs/spikes/decision-tables.md` + new entries in `docs/vp-18-quirks.md`.

### Package 4: Spike — Semantic Model Diffing & Canonical Snapshot Contract *(Completed)*
- **Goal & Outcome:** Design a geometry-noise-free canonical snapshot format and semantic diff engine that serves two goals simultaneously: user-facing model diffing in `v0.5.0` and a reusable `assertSemanticEqual` oracle for automated Golden Live Tests.
- **Scope & Deliverables:**
  - [x] Evaluate snapshot sources (lightweight canonical JSON snapshot vs. two `.vpp` projects), stable element identity matching, geometry-noise suppression, and CLI / read-only MCP tool contracts.
  - [x] Define canonical semantic graph normalization rules so test suites can assert expected model state deterministically without brittle ID or pixel matching.
  - [x] Deliverables on `main`: `docs/spikes/model-diffing.md` + finalized `v0.5.0` implementation breakdown in `ROADMAP.md`.

### Package 5: Seam-Level Architectural Review & `v0.4.2` Release Gate *(Completed)*
- **Goal & Outcome:** Capture objective architectural metrics before starting `v0.5.0` features, then ship `v0.4.2` cleanly.
- **Scope & Deliverables:**
  - [x] Commit `docs/seam-review-checklist.md` covering 5 architectural seams (package cohesion soft tolerance `~15–20` files, hexagonal/EDT/ratchet boundaries, `adapter.write` <-> `BatchSnapshotManager` rollback symmetry, Java HTTP <-> Go MCP contract drift, and `vp-18-quirks.md` automated guard coverage).
  - [x] Execute a fresh-session, read-only Seam-Level Architectural Review on HEAD and record concrete structural decisions for `v0.5.0`.
  - [x] Release gate: bump active versions to `0.4.2`, update `CHANGELOG.md`, `README.md`, and `ROADMAP.md`, pass Maven, Go, Bash, headless E2E, and `-tags=live` regression gates, and publish via `scripts/publish-release.sh`.

---

## v0.5.0 — Semantic Diffing, Runtime Capabilities & Golden Live Verification (Released)

**Milestone Goal:** Elevate end-to-end model correctness and verification rigor with semantic model diffing (`snapshot`/`diff` CLI + Go library), structured runtime capabilities discovery, sequence diagram ergonomics and safe repository cleanup, and an automated Golden Specification live verification suite backed by SVG geometric invariants and offline OMG BPMN 2.0 XSD validation.

### Package 1: Semantic Model Diffing (CLI + Go Library) *(Completed)*
- [x] Java read-only snapshot wire endpoints (`GET /snapshot`, `GET /diagrams/{id}/snapshot`, `schemaVersion: 1`, `ReadRequestHandler` extraction) per `docs/spikes/model-diffing.md`.
- [x] Go `internal/modeldiff` library (strict `ValidateWire`, resilient `Canonicalize` with ID-free `~dangling` sentinel, dual-mode `--mode=project` / `--mode=golden` diff engine, Myers/LCS sequence alignment, and formatters).
- [x] Go CLI `vp-mcp-bridge snapshot` / `diff` (exit codes `0`/`1`/`2`), `AssertMatchesGoldenSnapshot`, and server-vs-client projection parity E2E (`31/33` strict `0`-diff parity on `sample.vpp`; remaining `2/33` out-of-scope `subDiagramIds` scheduled for Package 2b).

### Package 2: Runtime Capabilities & Plugin Startup Diagnostics *(Completed)*
- [x] Expose structured runtime `capabilities` (available diagram types, export formats, edition/license limits) via `/health`, `vp_get_project_info` / `vp://project`, and `vp-mcp-bridge doctor`, so AI agents, CLI tools, and tests query concrete capabilities instead of guessing from raw edition strings.
- [x] Announce plugin startup, version, bridge loopback URL, and detected edition/capabilities cleanly in the Visual Paradigm Message Pane / `vp.log` (GUI-safe and headless-safe; startup timing caveat documented in `docs/vp-18-quirks.md`) so architects immediately see that the bridge is active.
- [x] Resolve `v0.4.2` seam-review `F6` cleanup: consistent HTTP `422` mapping for edition-gated `UnsupportedOperationException` on single endpoints and consistent wire casing for shared `capabilities` across `/health` and `/project`.

### Package 2b (Pre-P3 Gate): Sequence Geometry, Safe Deletion & Snapshot Parity *(Completed)*
- [x] Sequence diagram ergonomics: `Message` auto-stacking, optional `message_y`, 4-point self-message routing, default 300px lifeline height with automatic lifeline extension, and explicit `HTTP 422` rejection in `vp_layout_diagram` on `InteractionDiagram`.
- [x] `vp_delete_diagram(confirm=true)` (preserving shared models on `ClassDiagram` vs. local cascade on `InteractionDiagram` and detaching `subDiagram` links) and diagram cleanup in `rich_uml_e2e_test.go`.
- [x] Safe cascading element deletion via `ElementDeletionSupport`: explicit incident relationship cleanup before `IModelElement.delete()`, creation-time `HTTP 409` `IGeneralization` cycle guard (1/2/N-cycles across single + batch `dry_run: true/false`), verified `docs/vp-18-quirks.md` updates, and removal of `snapshot_allowlist.go` (strict `0` `ValidateWire` violations).
- [x] Hard rename `removedDiagramCount` -> `affectedDiagramCount`.
- [x] Emit `referencedDiagrams` in diagram-scoped snapshot exports with strict `0`-diff parity across all `31/31` fixture diagrams, plus isolated temp `user.home` headless E2E plugin loading.

### Package 3: Golden Specification Live Verification Suite (`//go:build live`) *(Completed)*
- [x] Fail-closed `sandbox.vpp` guard (`scripts/init-sandbox-vpp.sh`, `GET /health` `sandbox` flag), capability-driven edition skipping, and `VP_LIVE_KEEP=1` visual inspection toggle.
- [x] Pure-Go SVG Geometric Invariants Oracle (`svg_parse.go` + `svg_invariants.go`) with full 2D affine transform composition (`translate`, `rotate`, `scale`, `matrix`, `skewX`/`skewY`), ellipsis truncation detection, sibling-overlap, container-containment, and Requirement clipping checks.
- [x] Read-only pass-through `GET /diagrams/{id}/bpmn-xml` endpoint (`BpmnXmlExportService`, Go `vpclient.ExportBpmnXML`, zero MCP tool surface growth) + `BpmnConnectorGeometrySupport` for OMG `DI.xsd`-compliant BPMN edge waypoints.
- [x] Offline OMG BPMN 2.0 XSD fetcher (`scripts/fetch-omg-bpmn-xsd.sh`) and `xmllint --nonet` validator (`bpmn_xsd_oracle.go`).
- [x] Canonical `//go:build live` Golden Specification tests verified against linter, `modeldiff` (`ModeGolden`), SVG geometric invariants, and OMG `BPMN20.xsd`: UML 2.5 Order Processing (`ClassDiagram` + `InteractionDiagram`), SysML Braking Safety Requirements (`RequirementDiagram` + multi-hop traceability), and OMG *BPMN 2.0 by Example* *Pizza Collaboration* (`golden_bpmn_live_test.go`).

---

## Future / Backlog

Prioritized backlog based on verified Visual Paradigm 18.1 `openapi.jar` capabilities:

1. **Geometric Layout Lint Rules (`LAYOUT-*`):** Pure-domain bounds checks in the built-in linter (overlapping sibling shapes, shapes overflowing `Pool`/`Lane` containers, undersized `Requirement` boxes) giving AI agents millisecond layout feedback without multi-pass PNG export loops.
2. **Guide Discoverability, Agent Skill & Actionable Error Standard (`vp_get_guide` + `SKILL.md`):**
   - Standardize validation and guard error messages (`400`/`409`/`422`) across HTTP/MCP boundaries so every rejection states both the concrete cause (e.g., cycle path, edition limit, unsupported diagram layout) and a suggested next action (including relevant `vp_get_guide` topic pointers where applicable), retrofitting legacy handlers for consistency.
   - Add a lightweight read-only `vp_get_guide(topic)` tool mirroring `vp://guides/*` and mention available guide topics in `ServerOptions.Instructions` so MCP clients that do not auto-surface MCP Resources (e.g., Antigravity) reliably fetch notation guides on demand.
   - Ship a thin, workflow-focused `skills/visual-paradigm/SKILL.md` in the repository (topic trigger, high-level modeling/linting conventions, and pointers to `vp_get_guide` / `vp://guides/*` — keeping detailed notation specs single-sourced in the Go server).
3. **VP Decision Tables (`IDTB*` / `IDM*`):** Read/write modeling support strictly scoped to the API surface verified in `docs/spikes/decision-tables.md`.
4. **Spike — Use Case Details (Flow of Events) & Business Rules (`BusinessRuleEditorDiagram`):** Audit `.vp-api-index/` and run a disposable VP 18.1 Enterprise probe for structured Use Case scenario flows (main/alternative/exception flows, pre/post-conditions) and Business Rules (creation, linking to Use Cases / Requirements / BPMN tasks, and CE vs. EE capability gating), delivering `docs/spikes/use-case-details-and-business-rules.md`.
5. **Seam Hygiene, Rollback Symmetry & Cross-Language Guardrails:**
   - Resolve remaining structural and rollback findings from `docs/reviews/v0.4.2-seam-review.md`: fix `BatchDiagramStepExecutor` pre-existing model containment rollback (`F3`), restore `CaptionResetHelper` symmetry in `BatchSnapshotManager` (`F4`), evaluate complex `update_element` rollback (`attribute`/`operation`/`bpmn`), and tighten hexagonal package-direction assertions in `ArchitectureBoundaryTest` (`F11`). (`F9` is delivered in `v0.5.0` Package 2b.)
   - Introduce a shared Java unit-test state-invariance helper (`FakeVpProjectSnapshot.assertUnchanged(...)`) covering write-failure and batch-rollback tests.
   - Add Java `VpOpenApiGuardrailsTest` (separated from `ArchitectureBoundaryTest`): ban `IdentityHashMap` on VP objects, and enforce Single Quirk Gateways for `getHTMLDocumentation()`, `PROP_TRANSIT_*`, and `IModelElement.delete()` via `ElementDeletionSupport`.
   - Add Go (`mcp-server`) guardrails: static `arch_test.go` (strict internal DAG including `internal/mcpserver` !-> `internal/modeldiff`, ban `time.Now`/`math/rand` in `modeldiff`, ban `os.Exit` outside `cmd/`, skip `bin/`, soft line-count ratchet `<= 750` lines for new production Go files with frozen ceilings for existing large files) plus reflective `contract_test.go` in `internal/modeldiff` (adversarial ID/order invariance, `BeforeHash != AfterHash <=> !Equal`, reflective `StripIDs`/`IgnoreDocumentation`/`\r` scan).
6. **ArchiMate (3.x / 4):** Dedicated element and relationship interfaces (selecting target version per diagram).
7. **Physical ERD:** `IDBTable`, `IDBColumn`, `IDBForeignKey`, `IDBIndex`.
8. **Windows Native Tooling:** PowerShell equivalents for helper scripts (`scripts/*.ps1`) and Windows Visual Paradigm installation auto-detection in the E2E harness.
9. **Sequence Diagram In-Place Message Repositioning:** Extend `vp_update_diagram_element` (and batch updates) to support vertical `y` repositioning of existing `IMessageUIModel` connectors on `InteractionDiagram` via `IConnectorUIModel.clearPoints()` + `addPoint(...)` (preserving 4-point self-message loops and auto-extending lifelines) without delete-and-recreate.

---

## Guiding Constraints

All future milestones preserve the core invariants established in `v0.1.0`:
* **API Ground Truth:** Every Visual Paradigm integration is verified against the local `openapi.jar` — no speculative API calls and no proprietary VP binaries committed to the repository.
* **Clean Architecture:** Strict Hexagonal (Ports & Adapters) boundaries enforced by automated architecture tests, with all VP Open API calls isolated on the Swing EDT.
* **Safety First:** Loopback-only transport, explicit `--read-only` mode, and confirmation safeguards for destructive model operations.
* **Headless E2E & Live Regression Verification:** Every new modeling capability ships with unit tests and automated headless E2E coverage against public test fixtures, complemented by opt-in `-tags=live` regression checks against Visual Paradigm 18.1.
