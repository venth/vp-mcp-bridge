# vp-mcp-bridge

A local loopback bridge and [Model Context Protocol (MCP)](https://modelcontextprotocol.io/) server for **Visual Paradigm Desktop 18.1+**, enabling AI assistants and architects to inspect, author, trace, and deterministically validate UML, BPMN 2.0, Requirements, and Test Case models directly inside Visual Paradigm.

`vp-mcp-bridge` consists of two components:

1. **Java Plugin (`vp-mcp-bridge.jar`)** — Runs inside Visual Paradigm Desktop, exposes a loopback-only (`127.0.0.1:19876`) JSON HTTP API marshaled onto the Swing Event Dispatch Thread (EDT), and provides one-click UML/BPMN diagram linting directly in the Visual Paradigm UI.
2. **Go CLI & MCP Server (`vp-mcp-bridge`)** — Runs as a stdio MCP server by default (with `--read-only` support), and includes `install-plugin`, `configure-client`, `doctor`, `snapshot`, `diff`, and `version` subcommands for turnkey setup, diagnostics, and semantic model diffing.

## Installation (Recommended: Homebrew)

Requires **Visual Paradigm Desktop 18.1+**.

```bash
brew install venth/tap/vp-mcp-bridge
vp-mcp-bridge install-plugin
```

1. **Restart Visual Paradigm Desktop** if it is currently running so it loads the newly installed plugin.
2. Verify your installation and get a ready-to-paste MCP client configuration snippet:

```bash
vp-mcp-bridge doctor
```

> **Compatibility symlink:** Homebrew installs `vp-mcp-bridge` and also links `vp-mcp` -> `vp-mcp-bridge` for existing MCP client configurations.
> **Dry run / custom paths:** `vp-mcp-bridge install-plugin` supports `--dry-run`, `--vp-dir`, `--plugins-dir`, and `--plugin-archive`, and replaces plugin files atomically so a running Visual Paradigm JVM is never corrupted.

Prefer compiling locally? See [Build from Source](#build-from-source) below.

## Architecture Overview

```text
MCP Client (IDE / CLI)
   │  stdio (MCP)
   ▼
vp-mcp-bridge (Go CLI & MCP Server)
   │  HTTP over 127.0.0.1:19876 (loopback only, rejects Origin header)
   ▼
vp-mcp-bridge.jar (Visual Paradigm Java Plugin + UI Linter)
   │  Swing EDT (EdtExecutor)
   ▼
Visual Paradigm Open API (active project repository & diagrams)
```

## MCP Tools (29 Total: 13 Read-Only, 16 Write)

### Read-Only Tools (13)

All 13 read-only tools remain available in both default mode and `--read-only` / `VP_MCP_READ_ONLY` mode.

| Tool | Description |
| --- | --- |
| `vp_health` | Check whether Visual Paradigm Desktop and the `vp-mcp-bridge` plugin are reachable, which project is currently open, and report running `pluginVersion`, `vpVersion`, and structured runtime `capabilities`. |
| `vp_get_project_info` | Inspect active project metadata: name, backing file status (safe basename only), dirty/unsaved state, diagram count and counts by type, total model element count, Visual Paradigm edition, and runtime `capabilities`. |
| `vp_list_packages` | Return a fast structural hierarchy of container elements (`Package`, `Model`, `Subsystem`) in the repository with optional `root_element_id` and `max_depth` (`1–20`, default `5`). |
| `vp_get_model_tree` | Traverse the hierarchical model repository tree including off-diagram elements. Supports `root_element_id`, `max_depth` (`1–10`, default `3`), `types`, `off_diagram_only`, and `max_nodes` (`1–2000`, default `500`). |
| `vp_find_orphan_elements` | Audit repository hygiene by finding model elements with zero diagram views (excluding VP internal metadata, relationships, structural sub-elements, and containers) and duplicate element names (`same_package` or `global` scope). |
| `vp_get_traceability` | Traverse upstream and/or downstream traceability links (`transit` via VP Model Transitor and UML `trace` relationships) from `element_id` up to `max_depth` (`1–5`, default `1`) hops with cycle protection and `max_nodes` cap. |
| `vp_list_diagrams` | List all diagrams (`id`, `name`, `type`) in the active Visual Paradigm project. |
| `vp_get_active_diagram` | Read the semantic graph (`nodes`, containers via `parentId`, `edges`) of the currently open/active diagram with context-scoped notation metadata (`bpmn`, `activity`, `stateMachine`, `component`, `deployment`, `requirement`, `testCase`). Supports optional `include_bounds` and `include_docs` flags (both `false` by default). |
| `vp_get_diagram` | Read the semantic graph of a specific diagram by `diagram_id`. For `InteractionDiagram`, edges are sorted chronologically from top to bottom. Includes context-scoped notation metadata (`bpmn`, `activity`, `stateMachine`, `component`, `deployment`, `requirement`, `testCase`) with zero cross-notation noise. Supports optional `include_bounds` and `include_docs`. |
| `vp_get_element` | Read full details of a model element by `element_id` (name, `modelType`, `parentId`, `childIds`, stereotypes, cleaned documentation, structured UML/BPMN/Requirements/TestCase details, optional 1-hop `traceability` summary when direct `transit`/`trace` links exist, `classifierId`, and by default resolved children, model relationships, where-used diagrams, sub-diagrams, tagged values, and use case scenarios/flows). |
| `vp_search_elements` | Search model elements across the entire project repository without opening diagrams. Supports `q` (name substring), `model_type`, `stereotype`, `limit` (`1–200`, default `50`), and `offset` pagination. |
| `vp_export_diagram_image` | Export a diagram (`diagram_id`) as a visual image (`format`: `png` default or `svg`; optional `scale`: `0.25–4.0`, default `1.0`) for multimodal visual inspection without writing to arbitrary local paths. Returns MCP `ImageContent` (`image/png`) for PNG or SVG markup text for SVG. |
| `vp_validate_diagram` | Run the deterministic built-in UML & BPMN 2.0 linter on `diagram_id` (with optional `min_severity`: `info`, `warning`, `error`), returning structured violations with rule ID, severity, affected element/shape IDs, architectural rationale, and remediation suggestion. Also available directly inside Visual Paradigm via **Tools -> Lint Active Diagram** and the diagram context menu. |

### Write Tools (16)

Write tools mutate the currently open Visual Paradigm project inside a Visual Paradigm project transaction on the Swing EDT. **All 16 write tools are excluded in `--read-only` / `VP_MCP_READ_ONLY` mode.**

| Tool | Description |
| --- | --- |
| `vp_create_diagram` | Create a new diagram canvas (`diagram_type`, `name`, optional `documentation`) in the active project so agents can author diagrams from scratch. Supports `ClassDiagram`, `InteractionDiagram` (alias `SequenceDiagram`), `UseCaseDiagram`, `ComponentDiagram`, `ActivityDiagram`, `StateDiagram`, `DeploymentDiagram`, `PackageDiagram`, `CompositeStructureDiagram`, `CommunicationDiagram`, `TimingDiagram`, `BusinessProcessDiagram` (alias `BPMNDiagram`), and `ERDiagram`. |
| `vp_link_subdiagram` | Attach an existing diagram (`diagram_id`) as a drill-down sub-diagram of a model element (`element_id`). Safe and idempotent if already linked (`alreadyLinked: true`). |
| `vp_update_diagram_element` | Move, resize, reparent, or toggle BPMN view states on a visual shape (`diagram_id`, `diagram_element_id`) by setting any combination of `x`, `y`, `width`, `height`, `parent_diagram_element_id` (omit to leave parent unchanged, pass `""` to detach to diagram root, or pass a container shape ID to nest inside a `Pool`, `Lane`, `SubProcess`, `Package`, or `Component`), `collapsed` (`BPSubProcess` shapes only), or `black_box` (`BPPool` shapes only). |
| `vp_layout_diagram` | Run Visual Paradigm's native auto-layout on a diagram (`diagram_id`) with optional `layout_type` (`auto` default, `hierarchical`, `orthogonal`, `organic`, `circular`, `tree`, `compact`, `balloon_tree`, `compact_tree`, `directed_tree`, `hv_tree`, `smart_organic`) and optional `orientation` (`top_to_bottom`, `left_to_right`, `bottom_to_top`, `right_to_left` for `hierarchical` and `directed_tree`). |
| `vp_update_element` | Update an existing model element's `name`, `documentation` (pass `""` to clear), stereotypes (`add_stereotypes`, `remove_stereotypes`), tagged values (`set_tagged_values`, `remove_tagged_values`), structured `attribute` or `operation` signatures (with full-list `parameters` replacement when provided), `base_classifier_id` on an `InteractionLifeLine` (pass `""` to detach), or partial BPMN 2.0 `bpmn` properties on `BPTask` (`task_type`, `loop_type`, `is_for_compensation`), `BPSubProcess` (`sub_process_type`, `loop_type`, `ad_hoc`, `triggered_by_event`, `is_transaction`, `is_for_compensation`), Events (`event_trigger`, in-place `interrupting` / `throwing`, Boundary Event `attached_to_id` with `""` to detach), `BPGateway` (`gateway_type`, `gateway_direction`), `BPSequenceFlow` (`condition_type`, `condition_expression`, `is_default`), and `BPMessageFlow` (`message_name`, with `""` detaching and deleting the attached `IBPMessage`), with `"none"` / `false` / `""` performing orphan-free cleanup. |
| `vp_create_element` | Create a new UML (`Package`, `Class`, `Interface`, `Actor`, `UseCase`, `Component`, `Attribute`, `Operation`, `InteractionLifeLine`, `NOTE`) or BPMN 2.0 (`BPPool`/`Pool`, `BPLane`/`Lane` requiring `parent_id`, `BPTask`/`Task`, `BPSubProcess`/`SubProcess`, `BPStartEvent`/`StartEvent`, `BPIntermediateEvent`/`IntermediateEvent`, `BPEndEvent`/`EndEvent`, `BPGateway`/`Gateway`) model element with optional `name`, `parent_id`, `documentation`, `stereotypes`, structured `attribute` / `operation` sub-objects, `base_classifier_id`, or BPMN 2.0 `bpmn` sub-object. |
| `vp_add_node_to_diagram` | Place an existing model element as a visual shape/node on a diagram (`diagram_id`, `model_element_id`), with optional `x`, `y`, `width`, `height` bounds (auto-placed when omitted), optional `parent_diagram_element_id` for direct container or host attachment (`Pool`, `Lane`, `SubProcess`, UML `Package`, or host `Task`/`SubProcess`/`CallActivity` shape for Boundary Events), and optional BPMN view states (`collapsed` for `BPSubProcess`, `black_box` for `BPPool`). |
| `vp_create_relationship` | Create a UML (`Association`, `Dependency`, `Generalization`, `Realization`, `Usage`, `Message`) or BPMN 2.0 (`BPSequenceFlow`/`SequenceFlow`, `BPMessageFlow`/`MessageFlow`) relationship between `from_id` and `to_id`, optionally drawing a visual connector on `diagram_id` (with optional `from_shape_id` / `to_shape_id` disambiguation). For `Message`, supports `message_kind` (`synch` default, `asynch`, `reply`, `create`, `destroy`, `send`), `operation_id`, and `guard`. For BPMN flows, supports the `bpmn` sub-object (`condition_type`, `condition_expression`, `is_default` for `SequenceFlow`; `message_name` for `MessageFlow`). |
| `vp_create_combined_fragment` | Create a UML `CombinedFragment` (`operator`: `alt`, `opt`, `loop`, `par`, `break`, `critical`, `neg`, `assert`, `ignore`, `consider`, `strict`, `seq`) with ordered `operands` (`name`, `guard`), optional `covered_lifeline_ids`, optional bounds (`x`, `y`, `width`, `height`), and place it on a target `InteractionDiagram` (`diagram_id`) in a single EDT transaction. |
| `vp_remove_diagram_element` | Remove a visual shape or connector (`shape_id`) from a specific diagram (`diagram_id`) without deleting the underlying model element from the repository. |
| `vp_delete_diagram` | Permanently delete a diagram canvas (`diagram_id`) from the project, preserving shared models on structural diagrams (e.g. `ClassDiagram`), cascading diagram-local models on `InteractionDiagram`, and detaching `subDiagram` links. **Requires `confirm=true`.** |
| `vp_delete_element` | Permanently delete a model element, its child elements, and all of its diagram views from the project repository. **Requires `confirm=true`.** When `confirm` is omitted or `false`, the call is rejected with an impact summary reporting the number of child elements and diagram views that would be affected. |
| `vp_save_project` | Explicitly save the currently open Visual Paradigm project in place to its backing `.vpp` file. Fails cleanly without opening a dialog if the project has no backing file. |
| `vp_create_traceability_link` | Idempotently create a `transit` (VP Model Transitor) or `trace` (UML `«trace»` dependency relationship) traceability link from `source_id` (upstream) to `target_id` (downstream). |
| `vp_delete_traceability_link` | Remove an existing `transit` or `trace` traceability link between `source_id` and `target_id` without deleting either endpoint element (supports optional `relationship_id` disambiguation for `trace`). |
| `vp_batch_mutate` | Validate upfront (supporting `dry_run=true`) and execute 1–100 constructive modeling operations in a single Swing EDT pass with local `$ref:<alias>` substitution and reverse-order compensation on runtime failure. Destructive operations and `save_project` are rejected. |

> **Note on Undo / Transactions:** Each write operation executes inside `IProject.startProjectTransaction()` / `endTransaction()` on the Swing EDT. Visual Paradigm 18.1's Open API does not expose a programmatic rollback or custom Undo label API, so save and back up your `.vpp` project before running bulk mutations.
>
> **Note on Visual Paradigm Editions (BPMN 2.0):** Authoring BPMN 2.0 `BusinessProcessDiagram` models requires **Visual Paradigm Standard, Professional, or Enterprise Edition**. On Community Edition, UML tools work in full and BPMN 2.0 E2E tests are cleanly skipped.

#### BPMN 2.0 Events & Gateways Examples (`snake_case` MCP Inputs)

Create a non-interrupting Boundary Timer Event attached to a `Task` and place it onto the host shape:

```json
// vp_create_element
{
  "model_type": "IntermediateEvent",
  "name": "SLA Timeout",
  "bpmn": {
    "event_trigger": "timer",
    "interrupting": false,
    "attached_to_id": "elem_task_01"
  }
}

// vp_add_node_to_diagram
{
  "diagram_id": "diag_bpmn_01",
  "model_element_id": "elem_boundary_01",
  "parent_diagram_element_id": "shape_task_01",
  "x": 410,
  "y": 175
}
```

Detach a Boundary Event from its host (moving it back to the enclosing container without deleting it) or configure a diverging Exclusive Gateway:

```json
// vp_update_element (detach boundary event)
{
  "element_id": "elem_boundary_01",
  "bpmn": {
    "attached_to_id": ""
  }
}

// vp_create_element (Gateway)
{
  "model_type": "Gateway",
  "name": "Payment Approved?",
  "parent_id": "elem_lane_01",
  "bpmn": {
    "gateway_type": "exclusive",
    "gateway_direction": "diverging"
  }
}
```

#### BPMN 2.0 Flows Examples (`snake_case` MCP Inputs)

Connect a diverging Gateway with conditional and default SequenceFlows, and connect a black-box Pool to a StartEvent with a MessageFlow:

```json
// vp_create_relationship (conditional SequenceFlow)
{
  "relationship_type": "SequenceFlow",
  "from_id": "elem_gw_01",
  "to_id": "elem_sub_01",
  "name": "approved",
  "diagram_id": "diag_bpmn_01",
  "bpmn": {
    "condition_expression": "approved == true"
  }
}

// vp_create_relationship (default SequenceFlow)
{
  "relationship_type": "SequenceFlow",
  "from_id": "elem_gw_01",
  "to_id": "elem_task_review",
  "name": "needs review",
  "diagram_id": "diag_bpmn_01",
  "bpmn": {
    "is_default": true
  }
}

// vp_create_relationship (cross-pool MessageFlow with IBPMessage)
{
  "relationship_type": "MessageFlow",
  "from_id": "elem_pool_customer",
  "to_id": "elem_start_01",
  "name": "Submit Order",
  "diagram_id": "diag_bpmn_01",
  "bpmn": {
    "message_name": "Order Request"
  }
}
```

Update or clear flow conditions and messages cleanly (without leaving orphaned `IBPMessage` elements):

```json
// vp_update_element (clear SequenceFlow condition)
{
  "element_id": "elem_sf_01",
  "bpmn": {
    "condition_type": "none"
  }
}

// vp_update_element (detach and delete IBPMessage on MessageFlow)
{
  "element_id": "elem_mf_01",
  "bpmn": {
    "message_name": ""
  }
}
```

## MCP Resources (10 Read-Only)

All MCP Resources and Resource Templates remain available in both default mode and `--read-only` / `VP_MCP_READ_ONLY` mode. The 4 live static resources and 2 templates return `application/json`; the 4 embedded `vp://guides/*` notation guides return `text/markdown` with zero Visual Paradigm HTTP calls.

| URI / Template | Kind | MIME Type | Description |
| --- | --- | --- | --- |
| `vp://project` | Static | `application/json` | Active project metadata, backing file status, dirty state, and element/diagram counts (`GET /project`). |
| `vp://diagrams` | Static | `application/json` | List of all diagrams in the active project (`GET /diagrams`). |
| `vp://active-diagram` | Static | `application/json` | Full semantic graph of the currently active diagram (`GET /diagrams/active`; returns a clean MCP error if no active diagram is open). |
| `vp://packages` | Static | `application/json` | Package hierarchy skeleton of the active project (`GET /packages`). |
| `vp://guides/bpmn` | Static | `text/markdown` | BPMN 2.0 element/flow types, `event_trigger` + `interrupting`/`throwing` matrices, Boundary Event attachment, view states, orphan-free clearing, and JSON examples. |
| `vp://guides/uml` | Static | `text/markdown` | UML Class, Sequence, Activity, State Machine, Component/Port, and Deployment types, sub-objects, and relationships. |
| `vp://guides/requirements` | Static | `text/markdown` | `Requirement` fields, `TestCase` recursive `test_case.steps`, verified VP 18.1 relationship directions, and `vp_get_traceability` `link_kinds`. |
| `vp://guides/batch-and-layout` | Static | `text/markdown` | `vp_batch_mutate` constructive ops, `$ref:<alias>` substitution, `dry_run`, container/host `parent_diagram_element_id` rules, and `vp_layout_diagram` UX safety. |
| `vp://diagrams/{id}` | Template | `application/json` | Full semantic graph of the diagram identified by `{id}` (`GET /diagrams/{id}`). |
| `vp://elements/{id}` | Template | `application/json` | Full details of the model element identified by `{id}`, including where-used diagrams, sub-diagrams, and 1-hop traceability summary (`GET /elements/{id}`). |

## MCP Prompts (3 Read-Only)

All MCP Prompts provide structured, strictly read-only inspection workflows grounded in the server's real tool names and remain available in both default mode and `--read-only` / `VP_MCP_READ_ONLY` mode.

| Prompt | Arguments | Description |
| --- | --- | --- |
| `vp_review_diagram` | `diagram_id` (optional) | Guided UML and BPMN 2.0 diagram review for modeling anti-patterns with convention explanations and concrete remediation advice (defaults to the active diagram). |
| `vp_bpmn_to_spec` | `diagram_id` (optional) | Guided extraction of a structured business process specification from a BPMN 2.0 diagram, covering participants, triggers, activities, gateways, boundary exceptions, message flows, and traceability. |
| `vp_domain_consistency_check` | `root_element_id` (optional) | Guided repository-wide domain consistency audit combining project metadata, package/model trees, orphan and duplicate detection, and traceability checks. |

> **MCP Client Differences:** Some MCP clients (such as Antigravity) do not automatically expose MCP Prompts like `vp_review_diagram`. In those clients, run the equivalent direct tool workflow: `vp_validate_diagram` → `vp_get_diagram` / `vp_get_active_diagram` → `vp_get_element`.

## Read-Only Mode

To prevent any model or diagram modifications, start `vp-mcp-bridge` in read-only mode using either the CLI flag or environment variable:

- **CLI flag:** `vp-mcp-bridge --read-only`
- **Environment variable:** `VP_MCP_READ_ONLY=true` (or `VP_MCP_READ_ONLY=1`)

In read-only mode, **write tools are not registered with the MCP server at all**—only the 13 read-only tools (including `vp_validate_diagram`), 10 MCP resources/templates, and 3 MCP prompts are exposed.

## MCP Client Configuration

### Automated Setup (Recommended)

Use `vp-mcp-bridge configure-client` to merge the server entry non-destructively and atomically into your client's JSON configuration file (resolving the absolute binary path automatically so macOS GUI clients can launch it reliably without relying on shell `PATH`):

```bash
vp-mcp-bridge configure-client --client <antigravity|claude-desktop|claude-code|cursor>
```

Supported flags:

- `--dry-run` — print the planned status and resulting JSON without modifying any file.
- `--read-only` — add `"args": ["--read-only"]` to disable all write tools.
- `--bridge-url <url>` — override `env.VP_BRIDGE_URL` (default: `http://127.0.0.1:19876`).
- `--config-path <path>` — override the default config file path.

### Manual JSON Configuration

Alternatively, configure your MCP client (e.g., Claude Desktop, Cursor, Antigravity, or another stdio-compatible client) manually (you can also run `vp-mcp-bridge doctor` to print this snippet):

#### Standard Mode (Read & Write)

```json
{
  "mcpServers": {
    "vp-mcp-bridge": {
      "command": "vp-mcp-bridge",
      "env": {
        "VP_BRIDGE_URL": "http://127.0.0.1:19876"
      }
    }
  }
}
```

#### Read-Only Mode

```json
{
  "mcpServers": {
    "vp-mcp-bridge": {
      "command": "vp-mcp-bridge",
      "args": ["--read-only"],
      "env": {
        "VP_BRIDGE_URL": "http://127.0.0.1:19876"
      }
    }
  }
}
```

## Configuration & Environment Variables

### Local Developer Environment (`.env.local`)

All helper scripts under `scripts/` load optional overrides from a gitignored `.env.local` file in the repository root. On both **macOS** and **Linux**, standard Visual Paradigm installation paths are auto-detected if `.env.local` is not present.

To customize paths for a non-standard installation, copy `.env.local.example` to `.env.local`:

```bash
cp .env.local.example .env.local
```

| Variable | Description |
| --- | --- |
| `VP_HOME` | Path to your Visual Paradigm installation (e.g., `/Applications/Visual Paradigm.app` on macOS or `/opt/Visual_Paradigm_18.1` on Linux). |
| `VP_OPENAPI_JAR` | Explicit path to Visual Paradigm's `openapi.jar` (derived from `VP_HOME` by default). |
| `VP_JAVA_BIN` | Explicit path to Visual Paradigm's bundled JRE 11 `java` binary (derived from `VP_HOME` by default). |
| `VP_PLUGINS_DIR` | Target directory where `deploy-plugin.sh` installs the plugin (auto-detected per OS by default). |
| `VP_E2E_BASE_URL` | Base URL for live E2E tests (default: `http://127.0.0.1:19876`). |
| `VP_E2E_PROJECT` | Default `.vpp` project path for headless E2E tests (defaults to `test-fixtures/sample.vpp`). |

### Runtime Environment Variables

| Variable | Component | Default | Description |
| --- | --- | --- | --- |
| `VP_BRIDGE_URL` | Go MCP server | `http://127.0.0.1:19876` | Base URL of the local Visual Paradigm plugin HTTP server. |
| `VP_MCP_READ_ONLY` | Go MCP server | `false` | Set to `true` or `1` to disable all write tools (can be overridden by `--read-only`). |
| `VP_MCP_PORT` / `VP_BRIDGE_PORT` | Java plugin | `19876` | Loopback port for the plugin HTTP server (or JVM property `-Dvp.bridge.port=...`). |

## Build from Source

### Prerequisites

- **JDK 17+** (Maven Wrapper `./mvnw` is included; plugin compiles for Java 11 bytecode compatibility)
- **Go 1.24+**
- **Visual Paradigm Desktop 18.1+** (for `openapi.jar` at compile time and runtime plugin execution)

### 1. Build and Verify the Java Plugin

Provide the path to your local Visual Paradigm `openapi.jar` via `-Dvp.openapi.jar` (or set `VP_OPENAPI_JAR` / `VP_HOME`):

```bash
./mvnw -B -q -Dvp.openapi.jar=/path/to/openapi.jar spotless:apply verify
```

On macOS with the default installation path (`/Applications/Visual Paradigm.app/Contents/Resources/app/bundled/openapi.jar`), `-Dvp.openapi.jar` can be omitted:

```bash
./mvnw -B -q spotless:apply verify
```

This builds the shaded plugin JAR at `target/vp-mcp-bridge.jar` and runs unit tests, Spotless formatting checks, SpotBugs static analysis, and architecture boundary tests.

### 2. Deploy the Plugin to Visual Paradigm

```bash
./scripts/deploy-plugin.sh
```

Restart Visual Paradigm Desktop if it is running, then verify with `vp-mcp-bridge doctor` or:

```bash
curl -s http://127.0.0.1:19876/health
```

### 3. Build the Go CLI & MCP Server

```bash
cd mcp-server
go build -o ../bin/vp-mcp-bridge ./cmd/vp-mcp-bridge
```

To build `bin/vp-mcp-bridge` and atomically configure Antigravity in one step (forwarding optional `configure-client` flags such as `--dry-run` or `--read-only`):

```bash
./scripts/link-mcp.sh
```

### 4. Package Release Archives & Homebrew Formula (Maintainers)

```bash
./scripts/package-release.sh
```

Produces `dist/v<version>/` containing the shaded plugin archive (`vp-mcp-bridge-plugin-<ver>.tar.gz`, verified free of `openapi.jar`), cross-compiled macOS/Linux CLI archives (`darwin`/`linux`, `arm64`/`amd64`), `checksums.txt`, and a rendered `vp-mcp-bridge.rb` Homebrew formula.

To run the full release pipeline (pre-flight checks, quality gates, packaging, Homebrew Portable Ruby formula validation, git tagging, GitHub Release creation, and Homebrew tap update):

```bash
./scripts/publish-release.sh <vX.Y.Z> [--dry-run] [--skip-tests] [--tap-dir <path>]
```

### 5. Local VP Open API Index & Quirks (Developers)

To inspect Visual Paradigm Open API signatures locally without repeatedly running `javap`, generate the gitignored `.vp-api-index/` from your local `openapi.jar`:

```bash
./scripts/build-vp-api-index.sh
```

Verified Visual Paradigm 18.1 Open API quirks, headless CLI workarounds, and adapter notes are documented in [docs/vp-18-quirks.md](docs/vp-18-quirks.md).

### Helper Scripts Reference

All scripts under `scripts/` load optional local path overrides from `.env.local` (see `.env.local.example`).

| Category | Script | Purpose |
| --- | --- | --- |
| **Environment** | `scripts/_vp-env.sh` | Shared VP installation/path resolver (**`source`-only**; not invoked directly). |
| **Build & Deploy** | `scripts/deploy-plugin.sh` | Build and atomically deploy `vp-mcp-bridge.jar` + `plugin.xml` to Visual Paradigm Desktop. |
| **Build & Deploy** | `scripts/link-mcp.sh` | Build `bin/vp-mcp-bridge` and atomically register it in `~/.gemini/config/mcp_config.json`. |
| **API & Docs** | `scripts/build-vp-api-index.sh` | Extract searchable `.vp-api-index/` signatures from local `openapi.jar` (gitignored). |
| **API & Docs** | `scripts/vp-api.sh` | Quick single-type `javap` / JavaDoc lookup against local `openapi.jar`. |
| **Fixtures & Testing** | `scripts/run-e2e.sh` | Run Go E2E suite in `--live` or isolated `--headless` mode against Visual Paradigm. |
| **Fixtures & Testing** | `scripts/generate-sample-fixture.sh` | Clean-room regenerate the public Apache 2.0 `test-fixtures/sample.vpp` fixture headlessly. |
| **Fixtures & Testing** | `scripts/init-sandbox-vpp.sh` | Create a gitignored `.cache/sandbox.vpp` marked `vp-mcp-bridge:sandbox` for live tests. |
| **Fixtures & Testing** | `scripts/fetch-omg-bpmn-xsd.sh` | Download the 5 official OMG BPMN 2.0 XSD files into `.cache/omg-bpmn-xsd/` for offline validation. |
| **Release** | `scripts/package-release.sh` | Build release archives (`plugin.tar.gz`, cross-compiled Go binaries), `checksums.txt`, and Homebrew formula. |
| **Release** | `scripts/publish-release.sh` | Run pre-flight checks, quality gates, tagging, GitHub Release creation, and Homebrew tap update. |

## End-to-End (E2E) Tests

The E2E suite exercises the real `bin/vp-mcp-bridge` stdio server against Visual Paradigm Desktop via `./scripts/run-e2e.sh`.

### Live Mode (Read-Only E2E)

Runs against a currently running Visual Paradigm GUI instance with a project open (write E2E tests are skipped by default):

```bash
./scripts/run-e2e.sh --live
```

### Live Mode with Write E2E Tests

Runs both read-only and write lifecycle E2E tests against the running Visual Paradigm GUI instance (creates uniquely named temporary elements/shapes and cleans them up):

```bash
./scripts/run-e2e.sh --live --allow-write
```

### Headless Mode (Isolated Copy of a `.vpp` Project)

Runs Visual Paradigm in headless CLI mode against a temporary copy of a `.vpp` project (the original `.vpp` file is never modified; write tests run automatically on the isolated copy).

With no path argument, headless mode automatically uses the bundled Apache 2.0 test fixture (`test-fixtures/sample.vpp`):

```bash
./scripts/run-e2e.sh --headless
```

You can also pass a custom `.vpp` project path:

```bash
./scripts/run-e2e.sh --headless /path/to/project.vpp
```

Pass `--vp-app /path/to/Visual Paradigm` if Visual Paradigm is installed in a non-default location, or `--url http://127.0.0.1:<port>` in live mode when using a custom port.

### Public Test Fixture (`test-fixtures/sample.vpp`)

The repository includes a self-contained, Apache 2.0–licensed sample project at `test-fixtures/sample.vpp` modeling an **Order Processing** domain with Class, Sequence (`InteractionDiagram`), and Use Case diagrams.

To regenerate `test-fixtures/sample.vpp` cleanly from scratch (after deploying the plugin):

```bash
./scripts/generate-sample-fixture.sh
```

### Live Visual & Golden Tests (`-tags=live`)

The opt-in `//go:build live` suite (`TestGolden*` and `TestRegression*`) verifies canonical UML 2.5, SysML Requirements, and OMG *BPMN 2.0 by Example* (*Pizza Collaboration*) diagrams against four oracles (built-in linter, `modeldiff` golden snapshots, pure-Go SVG geometric invariants, and offline OMG `BPMN20.xsd` validation) with a fail-closed sandbox guard:

1. **Prepare local sandbox & OMG BPMN 2.0 schemas (one-time, gitignored under `.cache/`):**
   ```bash
   ./scripts/init-sandbox-vpp.sh
   ./scripts/fetch-omg-bpmn-xsd.sh
   ```
2. **Run the golden suite** (open `.cache/sandbox.vpp` in Visual Paradigm Desktop or point `VP_MCP_URL` at an isolated headless instance running a temporary copy of `.cache/sandbox.vpp`):
   ```bash
   go test -C mcp-server -tags=live -v ./e2e -run TestGolden
   ```
   Set `VP_REQUIRE_BPMN_XSD=1` to fail instead of skip if `xmllint` or `.cache/omg-bpmn-xsd/` is missing.
3. **Keep generated diagrams for visual inspection** in Visual Paradigm Desktop (self-cleaning is enabled by default):
   ```bash
   VP_LIVE_KEEP=1 go test -C mcp-server -tags=live -v ./e2e -run TestGolden
   ```

## Continuous Integration (GitHub Actions)

The GitHub Actions workflow in [.github/workflows/ci.yml](.github/workflows/ci.yml) runs on every push and pull request with two jobs:

- **Go MCP Server (`go`):** checks `gofmt`, runs `go vet ./...`, runs unit tests with the race detector (`go test -race -count=1 ./...`), builds the `vp-mcp-bridge` binary, and verifies E2E test compilation (`go vet -tags=e2e ./e2e/...` and `go test -tags=e2e -c ./e2e/...`).
- **Scripts & Repository Hygiene (`scripts-and-hygiene`):** checks shell script syntax (`bash -n scripts/*.sh`), runs `shellcheck -x -S error scripts/*.sh` when available, and verifies that local/proprietary files (`.vp-api-index`, `.env.local`) are not tracked in Git.

> **Why the Java plugin build runs locally:** Compiling the Java plugin requires Visual Paradigm's proprietary `openapi.jar`, which cannot be redistributed on public CI runners. Run `./mvnw -B -q spotless:apply verify` and `./scripts/run-e2e.sh --headless` locally against your Visual Paradigm Desktop installation before opening a pull request.

## Documentation & Community

- [Security Policy](SECURITY.md) — Security model, safe usage guidelines, and vulnerability reporting.
- [Contributing Guide](CONTRIBUTING.md) — Development setup, architecture conventions, and PR checklist.
- [Visual Paradigm 18.1 Open API Quirks](docs/vp-18-quirks.md) — Verified Open API behaviors and workarounds.
- [Notice](NOTICE) — Attribution and trademark disclaimer.
- [License](LICENSE) — Apache License, Version 2.0.

## Roadmap

Completed releases (`v0.1.0` through `v0.5.0` — Rich UML, BPMN 2.0, Requirements & Test Cases, deterministic UML/BPMN linter in MCP and Visual Paradigm UI with undockable non-modal window, turnkey Homebrew + `configure-client` CLI distribution, semantic model diffing via `snapshot`/`diff`, structured runtime capabilities, safe repository cleanup, and Golden Specification live verification with OMG BPMN 2.0 XSD validation) plus upcoming priorities (layout linting, `vp_get_guide` + agent skill, VP Decision Tables, physical ERD, ArchiMate) are tracked in [ROADMAP.md](ROADMAP.md).


## License & Disclaimer

Licensed under the [Apache License, Version 2.0](LICENSE). See [NOTICE](NOTICE) for additional attribution and trademark information.

This is an independent community project and is not affiliated with, sponsored by, or endorsed by Visual Paradigm International Ltd.
