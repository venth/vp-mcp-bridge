# Contributing to vp-mcp-bridge

Thank you for your interest in contributing to `vp-mcp-bridge`! This guide covers local environment setup, engineering conventions, verification checks, and licensing requirements.

## Prerequisites

- **JDK 17+** (Maven Wrapper `./mvnw` is included). Note that the compiled plugin targets **Java 11** bytecode compatibility to run inside Visual Paradigm 18.1's bundled JRE 11.
- **Go 1.24+** (for `mcp-server/`).
- **Visual Paradigm Desktop 18.1** installed locally (required to compile the Java plugin against `openapi.jar` and to run E2E tests).

## Local Environment Setup

1. **Configure local Visual Paradigm paths (optional if auto-detected):**

   Copy `.env.local.example` to `.env.local` (gitignored) and set `VP_HOME` (or override individual variables such as `VP_OPENAPI_JAR`, `VP_JAVA_BIN`, `VP_PLUGINS_DIR`, `VP_E2E_BASE_URL`, or `VP_E2E_PROJECT`):

   ```bash
   cp .env.local.example .env.local
   ```

   On macOS and Linux, the helper scripts automatically detect standard Visual Paradigm installation paths when `VP_HOME` is not explicitly set.

2. **Build the local Visual Paradigm Open API index:**

   ```bash
   ./scripts/build-vp-api-index.sh
   ```

   This generates `.vp-api-index/` (gitignored) from your local `openapi.jar` so you can quickly search public Visual Paradigm Open API signatures without repeatedly running `javap`.

## Engineering Conventions

- **Hexagonal (Ports & Adapters) Architecture:**
  - Enforced automatically by `ArchitectureBoundaryTest`.
  - Keep all `com.vp.*`, `java.awt.*`, and `javax.swing.*` imports strictly inside `io.github.venth.vpmcp.adapter`.
  - Pure Java 11 packages (`domain`, `ports`, `sanitizer`, `http`) must remain independent of Visual Paradigm and Swing APIs.
  - **Never use `com.sun.net.httpserver`:** Visual Paradigm 18.1's bundled JRE 11 does not include the `jdk.httpserver` module.
- **Swing EDT Isolation:**
  - All Visual Paradigm Open API read and write calls must run on the Swing Event Dispatch Thread (EDT) via `EdtExecutor`.
- **Test-Driven Development (TDD) & Quirks Documentation:**
  - Add or update unit tests (and E2E tests where applicable) alongside every behavioral change.
  - Read [docs/vp-18-quirks.md](docs/vp-18-quirks.md) before modifying adapter or headless E2E code, and document any newly discovered Visual Paradigm 18.1 Open API quirks or workarounds there.

## Verification Checklist

Before opening a pull request, run all applicable checks locally:

1. **Shell scripts:**
   ```bash
   bash -n scripts/*.sh
   ```
   If `shellcheck` is installed, also run:
   ```bash
   shellcheck scripts/*.sh
   ```
2. **Java plugin (formatting, compilation, unit tests, SpotBugs, architecture tests):**
   ```bash
   ./mvnw -B -q spotless:apply verify
   ```
3. **Go MCP server (formatting, vet, race-enabled unit tests):**
   ```bash
   cd mcp-server && gofmt -l . && go vet ./... && go test -race -count=1 ./...
   ```
4. **Go E2E test compilation:**
   ```bash
   cd mcp-server && go vet -tags=e2e ./e2e/... && go test -tags=e2e -c ./e2e/...
   ```
   *(Remove the compiled `e2e.test` binary afterward if generated in the working directory.)*
5. **Headless E2E tests (when changing plugin, adapter, HTTP API, or MCP tools):**
   ```bash
   ./scripts/deploy-plugin.sh
   ./scripts/run-e2e.sh --headless
   ```
6. **Opt-in live regression suite (before releases, against a running Visual Paradigm 18.1 instance with the deployed plugin):**
   ```bash
   cd mcp-server && go test -tags=live -v -count=1 ./e2e -run TestRegression_
   ```
   *(Temporary test diagrams use the `[MCP-REG]` prefix and created model elements are removed via `t.Cleanup`; avoid saving the temporary empty diagrams if running against a working `.vpp` project.)*

## Licensing & IP Hygiene

- All contributions are licensed under the [Apache License, Version 2.0](LICENSE).
- **Never commit proprietary or machine-specific artifacts:**
  - Do not commit `openapi.jar`, `.vp-api-index/`, `.env.local`, or any files extracted from a Visual Paradigm installation.
  - Do not commit private `.vpp` project files, local filesystem paths, or personal email addresses in tracked files.
