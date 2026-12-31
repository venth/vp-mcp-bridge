# Agent Instructions — vp-mcp-bridge

## Plan-First & Delta-Only Gate

Before modifying files, always complete read-only discovery (and `.vp-api-index/` verification for any `com.vp.*` usage). Whether you pause for human approval depends on how the task was specified:

1. **Orchestration Prompt with Frozen Contract (Auto-Proceed by Default):**
   - When the user supplies a structured orchestration prompt containing an explicit contract, scope, and branch name:
     - **Auto-Proceed (No Pause):** If Wave 0 confirms that the VP 18.1 Open API signatures, MCP/HTTP contract, and existing test assumptions align with the prompt—or require only minor internal adjustments that do not change public MCP schemas or scope—**do not stop for approval**. Create the feature branch and execute Waves 1–3 autonomously.
     - **Delta-Only Pause (Exceptions Only):** Stop and ask for approval **only** if Wave 0 discovers a genuine Tier 3 deviation: a missing or incompatible VP 18.1 API capability, a required public MCP schema change (adding, removing, or renaming tools/fields/enums), an unexpected conflict with existing fixtures/tests, or an ambiguous/destructive operation.
     - **Keep Escalations Short:** When pausing on a deviation, **do not** repeat the full plan, file ownership tables, or test checklists already in the prompt. Report only a concise **Delta Summary** (max 5 bullet points): what diverged, the verified fact from `.vp-api-index/` or logs, and one concrete recommended option.

2. **Ad-Hoc / Unspecified Multi-File Tasks:**
   - When no orchestration prompt or frozen contract was provided, pause after read-only discovery with a brief summary (goal, key risks, verification plan — max 10 lines) and wait for approval before editing files.

3. **Pre-Package Risk Recon:**
   - Before freezing a contract that touches an unverified VP Open API area, UI extension point, or distribution path, run a short read-only risk recon (index lookups, quirks, minimal spike). Include a brief UX safety check: could a new tool disrupt human-curated diagrams or silently no-op?

4. **Review Checkpoint:**
   - Because all changes stay isolated on a local feature branch (never `main`, never `git push`) and must pass all Quality Gates (Maven, Go, `ArchitectureBoundaryTest`, headless E2E), the primary review point for auto-proceed runs is the concise `Architect Handoff` report after all gates are green.

## Multi-Agent Orchestration & Scope Isolation

Structure non-trivial work into specialized roles with explicit Read/Write boundaries:

- **Explorer / Planner (Read-Only):** Inspects the codebase, `docs/vp-18-quirks.md`, and `.vp-api-index/`, and drafts the plan without modifying files.
- **Test Engineer / Implementer (Scoped Write, TDD):** Writes failing tests first and implements changes strictly within approved, disjoint write scopes.
- **Inspector / Verifier (Read-Only):** Audits diffs against requirements, architecture boundaries, and hygiene rules, and runs the [Quality Gates](#quality-gates).
- **Cross-Model Pre-Merge Reviewer (Read-Only):** Performs an independent, defect-only audit of `git diff main..HEAD` before merging to `main` (see [Cross-Model Pre-Merge Reviewer](#cross-model-pre-merge-reviewer)).

**Strict scope isolation:** Never modify or delete files outside the approved scope. If a file outside scope appears questionable or redundant, report it to the user instead of editing or deleting it silently.

**Model Selection & Quota Hygiene (when supported by the runtime):**
- When spawning sub-agents with selectable models, match model tier to task complexity instead of defaulting everything to the heaviest reasoning model:
  - **Fast / lightweight tier:** `Explorer / Planner` (index lookups, reading code/quirks), `Inspector / Verifier` (running Quality Gates, diff and hygiene audits), and mechanical boilerplate (Go MCP schema wiring, straightforward DTO/mapper code).
  - **Reasoning / flagship tier:** `Test Engineer / Implementer` work involving non-trivial domain logic, VP 18.1 Open API quirks, architectural design, or a second fix attempt before tripping the Circuit Breaker.
- Regardless of model tier, minimize token burn: query `.vp-api-index/api-flat.txt` with targeted `rg` patterns instead of loading large files, batch independent read-only tool calls in parallel, and avoid re-reading unchanged files across turns.

### Cross-Model Pre-Merge Reviewer

- **Cadence & Independence:** Run at most **1 full review** per feature package on `git diff main..HEAD` — plus at most **1 delta-only verification pass** if fixes are made — strictly **read-only**, in a fresh context window using a different model family than the primary implementer, after all automated [Quality Gates](#quality-gates) pass and immediately before the `Local Auto-Merge Gate` (recommended for non-trivial packages; optional for tiny doc/chore passes).
- **Narrow Defect-Only Mandate:** Audit strictly for real defects — contract/requirements fidelity, EDT/thread/lifecycle safety, rollback & orphan leaks, error-handling edge cases, and non-tautological tests. Style/formatting nitpicks (already enforced by Spotless/`gofmt`), naming preferences, speculative abstractions, and explicitly deferred backlog items (e.g., scheduled in `ROADMAP.md`) are **prohibited**.
- **Required Output:** Verdict (`APPROVE` | `APPROVE WITH MINOR NOTES` | `CHANGES REQUESTED`), at most 8 findings numbered `F1..F8` ordered `BLOCKER` -> `MAJOR` -> `MINOR` with exact `file:line`, a confidence tag — `[CODE-PROVEN]` (with a 1–2 line failing-test sketch) or `[API/GUI HYPOTHESIS]` (with a concrete manual VP GUI or `vp.log` verification probe) — concrete failure scenario, and minimal fix, plus a brief test-coverage reality check (what tests prove vs. what requires manual verification).
- **Feedback Loop & Triage Gate:**
  - **`APPROVE`:** Proceed directly to the `Local Auto-Merge Gate`.
  - **`APPROVE WITH MINOR NOTES`:** Do not block the merge; either resolve trivial Tier 1 items locally or record deferred `MINOR` notes under `Open Risks / Next Slice Notes` in the `Architect Handoff`.
  - **`CHANGES REQUESTED` (any `BLOCKER` or `MAJOR`):** Never pass the raw reviewer report directly to the implementer. Run a brief **Triage Gate** first (human/architect), tagging each finding `F#` as `ACCEPT` (real defect in scope), `REJECT` (false positive or out of scope, with a 1-line rationale), or `DEFER` (real but non-blocking; log in `Architect Handoff` or `ROADMAP.md`).
  - **Scoped Fix Pass (TDD):** Hand only the `ACCEPT` items (`Fix Brief`) to the implementer on the same feature branch. For each item: add a failing regression test first (when testable), apply the minimal fix without opportunistic refactoring, and re-run all applicable [Quality Gates](#quality-gates) under the standard [Circuit Breaker](#circuit-breaker--three-tier-escalation-protocol) (max 2 attempts per defect). If the regression test for a `[CODE-PROVEN]` finding passes immediately without code changes (defect cannot be reproduced), do not modify production code — report it back as a reviewer false positive.
  - **Delta-Only Verification (Max 1 Round):** After the Fix Pass is green, run at most **1** read-only delta check in the reviewer's model family (required after `BLOCKER` fixes; optional for isolated `MAJOR` fixes). Provide only `git show <fix-sha>` and the `ACCEPT` list (`F#`) — do **not** re-audit the full branch diff. The reviewer marks each `F#` as `RESOLVED` or `STILL OPEN / REGRESSION`. If any `BLOCKER` remains open after 1 delta round, stop the loop and escalate (Tier 3).

## Circuit Breaker & Three-Tier Escalation Protocol

- **Circuit Breaker:** Allow at most **2 automated fix iterations** for the same error or failing test. After 2 failed attempts, stop immediately and escalate to the user with concrete facts from logs/`openapi.jar`, hypotheses already ruled out, and actionable options.
- **Three-Tier Escalation Protocol (no silent assumptions on ambiguity):**
  - **Tier 1 (Local):** Minor details clearly governed by existing repository conventions — resolve locally.
  - **Tier 2 (Technical):** Non-trivial architectural trade-offs or undocumented Visual Paradigm 18.1 nuances — analyze and document verified findings (e.g., in `docs/vp-18-quirks.md`) before proceeding.
  - **Tier 3 (User):** Ambiguous requirements, public MCP contract changes, missing Visual Paradigm Open API capabilities, destructive operations, or a tripped Circuit Breaker — pause and escalate to the user.

## Working with Visual Paradigm Open API

Whenever a task touches the Visual Paradigm Open API (`com.vp.*`, `io.github.venth.vpmcp.adapter`, or headless E2E tests):

1. **Read known quirks first:** Check `docs/vp-18-quirks.md` before designing or changing adapter/E2E code so you do not rediscover already-solved Visual Paradigm 18.1 issues (Swing EDT, `Plugin.sh` headless bug, relationship models, `deleteViewOnly()` ordering, label resolution, `IUseCase` flows, tagged values).
2. **Use the local API index instead of repeated `vp-api.sh` calls:**
   - Check if `.vp-api-index/` exists. If not, build it once with:
     ```bash
     ./scripts/build-vp-api-index.sh
     ```
   - Search the generated index directly with `rg` or `grep`:
     - `.vp-api-index/classes.txt` — sorted public FQCNs,
     - `.vp-api-index/api-flat.txt` — single-line `<FQCN> | <signature>` entries (best for fast symbol lookups without losing the enclosing type name),
     - `.vp-api-index/api-signatures.txt` — full `javap -public` declarations for inspecting an entire interface or class.
3. **Treat `./scripts/vp-api.sh` as a supplemental tool:** Use it for a quick single-type lookup (including local JavaDoc snippets when available) or when the local index has not been built yet.
4. **Keep `docs/vp-18-quirks.md` up to date:** Every newly discovered Visual Paradigm 18.1 limitation, Open API quirk, or workaround verified in E2E tests must be documented in `docs/vp-18-quirks.md`.

## Quality Gates

Run all applicable checks before completing a task or creating a commit:

- **Java (plugin):** `./mvnw -B -q spotless:apply verify`
- **Go (`mcp-server/`):** `gofmt -l .` (must be empty), `go vet ./...`, `go test -race -count=1 ./...`, and `go vet -tags=e2e ./e2e/...`
- **Bash (`scripts/`):** `bash -n scripts/*.sh` (and `shellcheck -x -S error scripts/*.sh` when available)
- **Headless E2E:** `./scripts/run-e2e.sh` (when changes touch the adapter, HTTP bridge, or MCP tool behavior against Visual Paradigm)
- **Pre-Release AI Ergonomics Gate:** Before tagging a minor release (`v0.X.0`), run 2–3 realistic live AI modeling-and-linting scenarios (including `vp_validate_diagram`) alongside headless E2E to catch misleading tool descriptions or error messages.

### Java Write & Batch Verification Checklist

For any Java write or batch mutation change, verify all three invariants in unit tests:

- `VpWriteSupport.inTransaction(...)` does not roll back VP state on exception — every write-failure test must assert zero leaked/orphaned elements or relationships (not only restored bounds/fields).
- Every `POST /batch` rollback unit test must assert `failedStepIndex > 0`, prove step `k-1` actually mutated state before failure, and verify full state restoration afterward.
- Every new write validation/guard (`400`/`409`/`422`) must be tested across all 3 paths: single endpoint, `POST /batch` with `dry_run: true`, and `POST /batch` with `dry_run: false`.

## Repository Hygiene & Architecture Rules

- **License (Apache 2.0) & forbidden artifacts:** Never track or force-add ignored, proprietary, or generated local artifacts: `.env.local`, `.vp-api-index/` (signatures extracted from proprietary `openapi.jar`), `openapi.jar`, `bin/`, `target/`, `*.test`, or private `.vpp` files.
- **Local environment configuration:** Helper scripts under `scripts/` load optional overrides from a gitignored `.env.local` file (see `.env.local.example` and `scripts/_vp-env.sh`).
- **English-only & no private data:** Keep all tracked files (`scripts/`, `docs/`, `AGENTS.md`, `README.md`, source/tests) in English only, with no local machine/user paths (`/Users/`, `/home/`), personal emails, or private `.vpp` project names.
- **Architecture boundaries:** Keep `com.vp.*`, `java.awt.*`, and `javax.swing.*` strictly inside `io.github.venth.vpmcp.adapter`, and never use `com.sun.net.httpserver` (unavailable in the bundled VP JRE 11).
- **Modularity & Extend-by-Delegation:** A new notation, diagram family, or major domain capability must introduce dedicated per-notation delegates/extractors/handlers registered by a thin coordinator, not grow monolithic gateway/executor classes. `ArchitectureBoundaryTest` enforces a line-count ratchet on `src/main/java` (600-line default, legacy files frozen at their current size), and `mcp-server/internal/mcpserver/schema_budget_test.go` enforces a `tools/list` schema-size budget (move verbose guidance into `vp://guides/*` resources instead).

## Package Map

- `src/main/java/.../vpmcp/domain/` (`domain/linter/`): Pure Java 11 DTOs, request/spec value objects, and deterministic UML/BPMN linter (`DiagramLinter`).
- `src/main/java/.../vpmcp/ports/` & `sanitizer/`: Hexagonal port interfaces (`VpGateway`, `VpWriteGateway`), typed exceptions, and `TextSanitizer`.
- `src/main/java/.../vpmcp/http/`: Loopback `ServerSocket` HTTP server (`LoopbackHttpServer`, `WriteRequestHandler`, future `ReadRequestHandler`).
- `src/main/java/.../vpmcp/adapter/`: Plugin lifecycle (`VpBridgePlugin`, `VpPluginRuntime`), `EdtExecutor`, `VpApiGateway`, read `*DetailExtractor`s, `RepositoryNavigationService`, `TraceabilityService`, `VpWriteApiGateway`, `BatchMutationExecutor`.
- `src/main/java/.../vpmcp/adapter/write/`: Per-notation write delegates, `VpModelElementFactory*`, `VpParentAttachmentSupport`, `CaptionResetHelper`.
- `src/main/java/.../vpmcp/adapter/batch/`: Phase-1 validators, `$ref` resolver, `BatchStepExecutor`, `BatchDiagramStepExecutor`, `BatchSnapshotManager`.
- `src/main/java/.../vpmcp/adapter/ui/`: In-VP Swing linter panel (`LintResultsView`, `LintPanelHostController`, `SwingLintWindowHost`, `VpMessagePaneHost`, `DiagramNavigator`).
- `mcp-server/internal/vpclient/`: Typed Go HTTP client (`client.go`) and wire DTOs (`types.go`) talking to the Java loopback bridge.
- `mcp-server/internal/mcpserver/`: MCP tools (`server.go`), resources & embedded `guides/*.md` (`resources.go`), prompts (`prompts.go`), and `schema_budget_test.go`.
- `mcp-server/internal/cli/` & `clientconfig/`: Subcommands (`doctor`, `install-plugin`, `configure-client`) and atomic JSON config merging.
- `mcp-server/e2e/`: Headless VP E2E harness (`harness_test.go`, `*_e2e_test.go`) and opt-in `//go:build live` visual regression suite (`regression_live_test.go`).

## Local Git & Commit Policy

- **Dedicated Working Branch:** Develop and commit all implementation work on a dedicated feature branch (e.g., `feat/v0.3.0-p1-repo-audit`), never committing directly to `main`.
- **Allowed Operations & Commit Style:** `git status`, `git diff`, `git switch`/`git checkout -b`, `git add <explicit paths>`, small logical local checkpoint commits in English following Conventional Commits, and a final local `--no-ff` merge to `main` under the Auto-Merge Gate below.
- **Two-Level Naming Convention:**
  - Feature-branch checkpoint commits stay technical (Conventional Commits) for `git bisect`, diff review, and debugging.
  - Package titles in `ROADMAP.md`, `--no-ff` merge commit messages on `main`, and `CHANGELOG.md` entries lead with user/product value (what capability works now); implementation details go to sub-bullets and the `Architect Handoff`.
- **Green-Gate Checkpoints Only:** Create a commit only after all applicable [Quality Gates](#quality-gates) pass completely. Never commit non-compiling intermediate states (for example, when extending a Java port interface requires adapter changes to compile, commit the domain/port and adapter changes together once `./mvnw -B -q spotless:apply verify` passes).
- **Explicit Staging & Pre-Commit Audit:** Stage files explicitly with `git add <path>...`; never use blind `git add -A` or `git add .`. Before every commit, review `git status`, `git diff --cached --name-only` (or `--stat`), and the staged diff against [Repository Hygiene & Architecture Rules](#repository-hygiene--architecture-rules) (no forbidden artifacts such as `.vp-api-index/`, no temporary files, English-only text, and no local paths).
- **Local Auto-Merge Gate (End of Package Only):** After all commits on the feature branch are complete, `git status` is clean, every applicable Quality Gate (including headless E2E when required) has passed on the final commit, and any `CHANGES REQUESTED` cross-model review has been triaged and resolved:
  1. Switch to `main` and verify `git status` is clean.
  2. Run `git merge --no-ff <feature-branch> -m "merge: <package-summary>"`.
  3. If any merge conflict occurs, run `git merge --abort` immediately, switch back to the feature branch, and escalate (Tier 3).
  4. Do **not** delete the feature branch automatically; keep it as a local reference.
  5. Record the merge commit SHA on `main` in the `Architect Handoff` report.
- **Prohibited** (unless explicitly requested by the user in the current turn): `git push`, `git tag`, `git remote` modifications, `git reset --hard`, `git rebase`, `git commit --no-verify`, `git commit --amend` on shared or pre-existing commits, deleting branches, and any other history rewriting.

## Architect Handoff Report

After completing any non-trivial slice, package, or audit pass, end your final response with a concise `Architect Handoff` block so an architect/reviewer can sync state without re-auditing the whole repository:

- **Branch & Commits:** Active branch name and `git log --oneline` entries created in this session.
- **MCP Tools & HTTP Contract Delta:** Added or modified MCP tool names, read-only vs. write classification, HTTP method/path, and any field naming or schema conventions (`snake_case` vs. `camelCase`).
- **VP 18.1 Quirks Updated:** Short list of new or modified entries in `docs/vp-18-quirks.md` (or `none`).
- **Quality Gates:** Exact pass/fail status for Maven, Go, Bash, and headless E2E checks.
- **Cross-Model Review (if run):** Model family, verdict, triage counts (`ACCEPT`/`REJECT`/`DEFER`), and delta-check outcome (or `skipped`).
- **Open Risks / Next Slice Notes:** Known caveats or contract details the next package must account for.
