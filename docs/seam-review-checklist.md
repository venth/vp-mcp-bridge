# Seam-Level Architectural Review Checklist

Run this review **read-only** in a fresh session (preferably on a different model than the implementer) at the end of a milestone or minor release cycle — before starting the next major feature set.

## Operating Rules
- **Strictly read-only:** Do not edit files, run formatters, or modify git state.
- **Evidence-based only:** Back every finding with concrete data (`file:line`, package file counts, import checks, or diff evidence). Omit generic textbook advice.
- **Severity calibration:** Classify findings as `Blocker`, `Major`, `Minor`, or `Architectural Note`. Package-cohesion and soft-tolerance observations are always `Minor` or `Architectural Note`, never `Blocker`.

## Seams to Inspect

### 1. Package Cohesion & Tolerance Seam (Java & Go)
- Collect file counts and max file line counts per package across `src/main/java` and `mcp-server/internal`.
- Flag a package exceeding soft tolerance (`~15–20` source files) **only if** it mixes `>= 2` independent domain responsibilities that can be split vertically (by feature/notation/workflow, never by technical stereotype such as `dto` or `validator`).
- Check two anti-patterns:
  1. Generic bucket packages (`util`, `utils`, `helper`, `helpers`, `common`, `misc`).
  2. Encapsulation regressions: explicitly note whether splitting a crowded package would force `package-private` classes to become `public` (if so, prefer keeping the package intact).

### 2. Hexagonal, Threading & Ratchet Seam (`domain` <-> `adapter.*` <-> VP API / Swing EDT)
- Audit `ArchitectureBoundaryTest.java` for blind spots (VP-specific constants, exception types, or mutable UI state leaking across boundaries).
- Verify EDT discipline across `adapter.ui` (including external `JFrame` lifecycles and plugin unload teardown) and `EdtExecutor` usage.
- Check `LEGACY_LINE_COUNT_RATCHET` and flag any non-ratcheted source file `>= 540` lines (approaching the 600-line ceiling) as an early-warning pressure point.

### 3. Write / Batch / Rollback Symmetry Seam (`adapter.write` <-> `adapter.batch`)
- Compare write-path invariants (e.g., `CaptionResetHelper`, default shape bounds, reparenting, BPMN/UML/Requirements spec appliers) against `BatchMutationExecutor` and `BatchSnapshotManager`.
- Check whether rollback restores both semantic model state and visual/caption state consistently without silent drift.

### 4. Java HTTP Bridge <-> Go MCP Contract Seam
- Cross-check HTTP routes, status codes (`400`/`404`/`409`/`500`), and JSON DTO fields between Java HTTP handlers and Go `vpclient` types for drift or dead fields.
- Verify `--read-only` consistency across tool registration, `ServerOptions.Instructions`, and resource exposure.
- Check serialized `tools/list` byte budget and flag overly verbose schemas or high-friction tool descriptions.

### 5. VP 18.1 Quirks, Test Pyramid & Agent Ergonomics Seam
- Cross-check `docs/vp-18-quirks.md` against unit invariants and `mcp-server/e2e/regression_live_test.go`: list any documented VP 18.1 quirk lacking an automated guard (unit or `-tags=live`).
- Flag mock-heavy tests that could silently mask real Visual Paradigm Open API behavior.
- Check `AGENTS.md`: note if its size or missing navigation cues (e.g., a compact package map) causes unnecessary exploratory tool calls.

## Required Output Format
1. **Package Density Snapshot:** Table with columns `Package | Files | Max Lines | Verdict (OK / Watch / Split candidate)`.
2. **Findings by Seam:** Grouped by severity (`Blocker` / `Major` / `Minor` / `Architectural Note`), each with `file:line` evidence and a minimal, actionable recommendation.
3. **Top 3 Pre-Next-Milestone Decisions:** The 3 highest-leverage structural moves — or explicit "leave as-is" recommendations — before the next release cycle.
