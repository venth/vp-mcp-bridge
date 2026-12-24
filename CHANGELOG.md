# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.0] - Unreleased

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
