# Spike Report: VP 18.1 Decision Tables & Enterprise API Reconnaissance

**Status:** Completed (static `.vp-api-index/` / `openapi.jar` audit + disposable headless runtime probe on Visual Paradigm Enterprise 18.1, build `20260914`, evaluation license)
**Scope:** Package 3 of `v0.4.2` — documentation only (zero production code changes)

---

## 1. Executive Verdict

**Verdict: Scoped Go for `v0.5.0` (VP `IDTB*` Decision Tables via compact dedicated read/write tools; defer `IDM*` Decision Model Diagrams).**

**Why Scoped Go (not blanket Go):**
- Visual Paradigm 18.1 exposes a **complete, writable, headless-safe** Open API for Decision Tables (`IDTB*`: table, conditions, actions, rules, rule-condition cells, rule-action cells, and cross-notation linking via sub-diagrams, `IDTBDecisionTableAssociation`, `IDTBDecisionTableUIModel`, and `ITransitProperty`).
- **However, Decision Tables are NOT shape/connector diagrams.** `DTBDecisionTableEditorDiagram` reports zero `IDiagramElement` / `IShapeUIModel` / `IConnectorUIModel` entries, requires manual model creation + bidirectional address linkage, pre-seeds blank default rows/columns on creation, omits child rows/cells from `allLevelModelElementIterator()`, and exports SVG as a rasterized PNG wrapped in `<image xlink:href="data:image/png;base64,..."/>` (zero `<text>` nodes).
- **No OMG DMN semantics exist.** Neither `IDTB*` nor `IDM*` exposes DMN hit policies (`UNIQUE`, `FIRST`, `COLLECT`, etc.), aggregation operators, or FEEL expressions. The only DMN constant in `openapi.jar` is `ICMMNDecision.IMPLEMENTATION_TYPE_HTTP___WWW_OMG_ORG_SPEC_CMMN_DECISION_TYPE_DMN1`.
- **Huge Golden Live Test win:** `ModelConvertionManager.exportBPMN(File, boolean, IBusinessProcessDiagramUIModel[])` works **100% headlessly in 2 ms with zero modal dialogs**, producing well-formed OMG BPMN 2.0 XML (`flag=false` strips proprietary `vp:` extensions). In contrast, `ModelConvertionManager.exportXMI(File, int)` throws `java.awt.HeadlessException` (opens a Swing `JDialog`).

---

## 2. Verified VP 18.1 Open API Surface

### 2.1 Two Distinct Decision-Modeling Subsystems

Visual Paradigm 18.1 contains two separate decision subsystems (plus Business Rules):

| Aspect | `IDTB*` Decision Tables *(recommended for `v0.5.0`)* | `IDM*` Decision Model Diagram *(TDM, defer)* |
| :--- | :--- | :--- |
| Diagram UI model | `IDTBDecisionTableEditorDiagramUIModel extends IDiagramUIModel` | `IDecisionModelDiagramUIModel extends IDefaultPackageDiagramUIModel` |
| Diagram constant | `DIAGRAM_TYPE_DTB_DECISION_TABLE_EDITOR_DIAGRAM = "DTBDecisionTableEditorDiagram"` | `DIAGRAM_TYPE_DECISION_MODEL_DIAGRAM = "DecisionModelDiagram"` |
| `SHAPETYPE_*` constants | None (custom tabular editor) | `DMBusinessDecision`, `DMRuleFamily`, `DMInfluence`, `DMDecisionRuleFamilyRelationship` |
| Tabular model root | `IDTBDecisionTable` (standalone, linked via `decisionTableModelAddress` / `diagramId`) | `IDMRuleFamily` (shape placed on diagram canvas) |
| Export format | PNG (crisp grid) / SVG (**embedded base64 PNG**, `textNodes=0`) | PNG / **vector SVG** (shapes need `CaptionResetHelper`) |
| Runtime probe status | Full round-trip + links verified | 3-element diagram creation + export verified |

> **Note:** `DTBDecisionTableOverview` does **not** exist in Visual Paradigm 18.1 `openapi.jar`.

### 2.2 `IDTB*` Interfaces, Constants & Data Hierarchy

**Diagram & UI constants:**
- `IDiagramTypeConstants.DIAGRAM_TYPE_DTB_DECISION_TABLE_EDITOR_DIAGRAM` = `"DTBDecisionTableEditorDiagram"`
  - `IDTBDecisionTableEditorDiagramUIModel.getDecisionTableModelAddress()` / `setDecisionTableModelAddress(String)` (`PROPERTY_DECISION_TABLE_MODEL_ADDRESS`)
- `IShapeTypeConstants.SHAPE_TYPE_DTB_DECISION_TABLE` = `"DTBDecisionTable"` (`IDTBDecisionTableUIModel extends IShapeUIModel`)
- `IShapeTypeConstants.SHAPE_TYPE_DTB_DECISION_TABLE_ASSOCIATION` = `"DTBDecisionTableAssociation"` (`IDTBDecisionTableAssociationUIModel extends IConnectorUIModel`)

**Model interfaces & `IModelElementFactory` constants/methods:**

| Model Type Constant | Value | Factory Method | Key Properties / Methods |
| :--- | :--- | :--- | :--- |
| `MODEL_TYPE_DTB_DECISION_TABLE` | `"DTBDecisionTable"` | `createDTBDecisionTable()` | `diagramId`, `fontSize`, `conditionActionWidth`, `conditions`, `actions`, `rules`, `ruleConditionValues`, `ruleActionValues` |
| `MODEL_TYPE_DTB_CONDITION` | `"DTBCondition"` | `createDTBCondition()` | `name`, `description` / `HTMLDescription`, `filter` |
| `MODEL_TYPE_DTB_ACTION` | `"DTBAction"` | `createDTBAction()` | `name`, `description` / `HTMLDescription`, `filter` |
| `MODEL_TYPE_DTB_RULE` | `"DTBRule"` | `createDTBRule()` | `name`, `description` / `HTMLDescription`, `width` |
| `MODEL_TYPE_DTB_RULE_CONDITION_VALUE` | `"DTBRuleConditionValue"` | `createDTBRuleConditionValue()` | `rule` (`IDTBRule`), `condition` (`IDTBCondition`), `name`, `description` / `HTMLDescription` |
| `MODEL_TYPE_DTB_RULE_ACTION_VALUE` | `"DTBRuleActionValue"` | `createDTBRuleActionValue()` | `rule` (`IDTBRule`), `action` (`IDTBAction`), `name`, `description` / `HTMLDescription` |
| `MODEL_TYPE_DTB_DECISION_TABLE_ASSOCIATION` | `"DTBDecisionTableAssociation"` | `createDTBDecisionTableAssociation()` | Simple relationship (`IHasRelationshipBaseSimpleRelationship`) |

**Model hierarchy:**

```text
IDTBDecisionTableEditorDiagramUIModel (type = "DTBDecisionTableEditorDiagram")
  <-- decisionTableModelAddress / IProject.getModelElementByAddress(addr) -->
  <-- IDTBDecisionTable.diagramId                                          -->
IDTBDecisionTable (extends INoChildrenBaseModelElement)
  ├── IDTBCondition[]             (rows: C1, C2, ...)
  ├── IDTBAction[]                (rows: A1, A2, ...)
  ├── IDTBRule[]                  (columns: 1, 2, ...)
  ├── IDTBRuleConditionValue[]    (cell entries referencing rule + condition)
  └── IDTBRuleActionValue[]       (cell entries referencing rule + action)
```

*(For reference, `IDM*` uses `IDMBusinessDecision`, `IDMRuleFamily`, `IDMCondition`, `IDMBusinessLogicInstance`, `IDMConditionCell`, `IDMSubConditionCell`, `IDMConclusionValue`, `IDMInfluence`, and `IDMDecisionRuleFamilyRelationship`, with `createDM*()` factory methods and `MODEL_TYPE_DM_*` constants.)*

### 2.3 Confirmed Runtime Probe Results (Headless VP 18.1 Enterprise)

Tested against a disposable copy of `test-fixtures/sample.vpp` under `-Djava.awt.headless=true` on `Visual Paradigm Enterprise` `18.1` (build `20260914`, evaluation license):

1. **No auto-created table on diagram creation:** `diagramManager.createDiagram("DTBDecisionTableEditorDiagram")` returns a diagram with `getDecisionTableModelAddress() == ""` and zero `IDTBDecisionTable` instances in the project. The caller must call `factory.createDTBDecisionTable()`, `table.setDiagramId(diagram.getId())`, and `diagram.setDecisionTableModelAddress(table.getAddress())`.
2. **Default stub row/column/rule seeded automatically:** Calling `createDTBDecisionTable()` pre-populates **1 default `IDTBCondition` (`name="Condition"`), 1 default `IDTBAction` (`name="Action"`), 1 default `IDTBRule` (`name="Rule"`, `width=0`), 1 blank `IDTBRuleConditionValue`, and 1 blank `IDTBRuleActionValue`**. When the probe appended 2 conditions, 1 action, and 2 rules without deleting those defaults, read-back returned `3` conditions, `2` actions, `3` rules, `5` condition values, and `3` action values (visible in PNG as blank `C1.`, `A1.`, and rule column `1`).
3. **Zero diagram elements:** `toDiagramElementArray()`, `toShapeUIModelArray()`, `toConnectorUIModelArray()`, and `table.getDiagramElements()` all return length `0` both before and after populating the table.
4. **Diagram listing & read-back:** `project.toDiagramArray()` reports the created diagram cleanly (`type="DTBDecisionTableEditorDiagram"`, `name="Loan Approval Rules"`). `project.getModelElementByAddress(diagram.getDecisionTableModelAddress())` returns the exact `IDTBDecisionTable`, and all `toConditionArray()`, `toActionArray()`, `toRuleArray()`, `toRuleConditionValueArray()`, and `toRuleActionValueArray()` arrays round-trip accurately with `name`, `description`, `filter`, `width`, `rule`, `condition`, and `action` preserved.
5. **Repository indexing & orphan-audit hazard:** `project.allLevelModelElementIterator()` indexes **only** `{DTBDecisionTable=1}`; child `IDTBCondition`, `IDTBAction`, `IDTBRule`, `IDTBRuleConditionValue`, and `IDTBRuleActionValue` elements do not appear at top level. Crucially, because `DTBDecisionTable.getDiagramElements().length == 0` when bound solely to a `DTBDecisionTableEditorDiagram`, `RepositoryNavigationService.findOrphanElements(...)` will falsely flag valid Decision Tables as orphans unless exempted by checking active `DTBDecisionTableEditorDiagram.getDecisionTableModelAddress()` / `IDTBDecisionTable.getDiagramId()` references.
6. **`autoLayout`:** `diagramManager.autoLayout(dtbDiagram)` returns without throwing (effective no-op because the diagram has zero shapes).
7. **PNG & SVG export behavior:**
   - **PNG:** Succeeds (`355x208`, `20,784` bytes, non-blank grid). Cell `name` values (`>= 700`, `< 700`, `< 35%`, `>= 35%`, `Approve`, `Decline`) render visibly; `description` values (`DESC_R1_C1`, etc.) are **not** rendered in cells. **Surprise:** In default headless export (without calling `setConditionActionWidth(...)`), condition/action header labels (`Credit Score`, `DTI Ratio`, `Decision`) did not appear — only numbered stubs `C1.`, `C2.`, `C3.`, `A1.`, `A2.` rendered. Testing `setConditionActionWidth(...)` and GUI display should be a Day-1 verification item during `v0.5.0` implementation.
   - **SVG:** Succeeds (`17,569` bytes), **but Batik wraps a rasterized PNG inside `<image xlink:href="data:image/png;base64,..."/>`** with `0` `<text>` nodes. SVG text/geometry inspection cannot be used on `DTBDecisionTableEditorDiagram`.
8. **Cross-notation linking results:**

| Link Pattern | Runtime Result | Notes |
| :--- | :--- | :--- |
| `IBPBusinessRuleTask.setImplementation(dtbTable)` | **Wrapped (`IBPImplOther`)** | Does not throw, but `getImplementation()` returns `modelType="BPImplOther"` (not `DTBDecisionTable`), and `exportBPMN` writes `implementation="##unspecified"`. Avoid relying on this for semantic back-links. |
| `bpTask.addSubDiagram(dtbDiag)` | **OK** (`count=1`) | Clean drill-down via existing `vp_link_subdiagram`. |
| `req.addSubDiagram(dtbDiag)` | **OK** (`count=1`) | Clean drill-down via existing `vp_link_subdiagram`. |
| `IDTBDecisionTableAssociation` (`BPTask -> DTB`, `DTB -> BPTask`, `Req -> DTB`) | **OK** | Both directions accepted with non-null endpoints. |
| `createDiagramElement(bpd / reqDiag, dtbTable)` | **OK** (`IDTBDecisionTableUIModel`) | Places a `DTBDecisionTable` shape (`shapeType="DTBDecisionTable"`) onto standard BPMN/Requirement diagrams. |
| `ITransitProperty` (`transitTo` from `BPTask` / `Req` -> `DTB`) | **OK** (`forward=true, inverse=true`) | Automatic inverse `transitFrom` sync; works cleanly with existing `vp_create_traceability_link` / `vp_get_traceability`. |

9. **`IDM*` Decision Model Diagram spot check:** Creates cleanly with 3 diagram elements (`DMBusinessDecision`, `DMRuleFamily`, `DMDecisionRuleFamilyRelationship`) and exports **true vector SVG** (`<path>`, `<line>`, `<polygon>`, `<g data='{"name":"Eligibility","modelType":"DMRuleFamily"}'>`). Shape text labels were empty in headless export without `CaptionResetHelper` — confirming the existing `0x0` `ICaptionUIModel` quirk extends to `IDM*` shapes as well.

---

## 3. Proposed `v0.5.0` Architecture & MCP Contract Recommendation

### 3.1 Schema Budget Constraint

Current baseline (`mcp-server/internal/mcpserver/schema_budget_test.go`):
- `tools/list` total: **`75,047` bytes** across 28 tools (ceiling `79,143` bytes -> **`4,096` bytes** headroom).
- Largest single tool: **`vp_update_element` at `9,417` bytes** (ceiling `10,441` bytes -> **`1,024` bytes** headroom).

Adding nested Decision Table fields (`conditions`, `actions`, `rules`, `condition_values`, `action_values`) into `vp_create_element` or `vp_update_element` would immediately blow past the per-tool ceiling and create awkward partial-update semantics because cells form a 2D matrix rather than a flat element property bag.

### 3.2 Recommended Contract & Adapter Design

1. **Diagram discovery & creation (reuse existing tools):**
   - Add `"DTBDecisionTableEditorDiagram"` (with friendly alias `"DecisionTable"`) to `CreateDiagramRequest` / `DiagramWriteDelegate`. On creation, auto-instantiate and bidirectionally bind `IDTBDecisionTable` (removing the blank default stub condition/action/rule or exposing a clean empty table).
   - Keep `vp_list_diagrams` and `vp_link_subdiagram` working unchanged.
   - In `vp_get_diagram`, return a compact `decisionTable` summary (or `tableId`, `conditionCount`, `actionCount`, `ruleCount`) instead of empty `nodes`/`edges` (or leave `nodes`/`edges` empty and point callers to `vp_get_decision_table`).
   - Support `vp_export_diagram_image` with PNG (and document that SVG is raster-embedded for Decision Tables).
2. **Compact dedicated read/write tools (keep schemas lean, put examples in `vp://guides/decision-tables`):**
   - **`vp_get_decision_table` (Read-Only):** Input `{ diagram_id }` (or `{ id }`). Returns `{ diagramId, tableId, name, conditions: [{id, name, description, filter}], actions: [...], rules: [{id, name, description, width, conditionValues: {conditionId: {id, value, description}}, actionValues: {actionId: {id, value, description}}}] }` (mapping cell `value` <-> `IDTB*.name` since `name` is what VP renders visually).
   - **`vp_set_decision_table` (Write, full-replace matrix):** Input `{ diagram_id, name?, conditions, actions, rules }` using compact row/column definitions (names or IDs) rather than verbose cell-by-cell CRUD. Full replacement inside one EDT transaction guarantees orphan-free deletion of removed `IDTBCondition` / `IDTBAction` / `IDTBRule` / cell objects and avoids multi-call drift.
   - Estimate: ~1.5–2.2 KB combined in `tools/list` (comfortably within the `4,096`-byte headroom if verbose examples live in `vp://guides/decision-tables`).
   - Cross-notation links reuse existing `vp_link_subdiagram` and `vp_create_traceability_link` (`transit`).
3. **Modular Java adapter (extend-by-delegation, zero monolith growth):**
   - Add dedicated `DecisionTableDetailExtractor` (read), `DecisionTableWriteDelegate` (write + orphan-free cell cleanup), and register `"DTBDecisionTable"` in `RepositoryNavigationService` (exempt tables referenced by a live `DTBDecisionTableEditorDiagram` from orphan reporting).
   - Keep `DiagramWriteDelegate` / `VpApiGateway` thin and preserve the 600-line `ArchitectureBoundaryTest` limit.
4. **Explicit Non-Goals for `v0.5.0`:**
   - OMG DMN hit policies (`UNIQUE`/`FIRST`/`COLLECT`), rule priority/evaluation engines, or FEEL expression parsing (not present in VP 18.1 Open API).
   - `IDM*` Decision Model Diagrams (separate notation; evaluate only if user demand emerges).
   - Relying on `IBPBusinessRuleTask.setImplementation(dtbTable)` (wraps into `IBPImplOther` and exports as `implementation="##unspecified"`).
   - SVG geometric/text linting on `DTBDecisionTableEditorDiagram` (rasterized SVG).
   - Custom Swing grid styling, cell merging, or HTML cell formatting beyond plain `name`/`description`.

---

## 4. Programmatic BPMN 2.0 XML / XMI Export Finding

| Export API | Headless Safe? | Probe Result | Output Details |
| :--- | :--- | :--- | :--- |
| `ModelConvertionManager.exportBPMN(file, false, diagrams)` | **Yes** (no dialog) | **OK (`2 ms`, `3,549` bytes)** | Pure OMG BPMN 2.0 XML (`xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"`, `bpmndi`, `omgdc`, `omgdi`, `xsi:schemaLocation="... BPMN20.xsd"`). Zero `vp:` extensions. Well-formed (`xmllint --noout`). |
| `ModelConvertionManager.exportBPMN(file, true, diagrams)` | **Yes** (no dialog) | **OK (`34 ms`, `28,104` bytes)** | Same OMG BPMN 2.0 XML plus `<extensionElements><vp:Extensions>...</vp:Extensions></extensionElements>` (`xmlns:vp="http://www.visual-paradigm.com/bpmn/vpspecificcontent"`). Well-formed. |
| `ModelConvertionManager.exportXMI(file, EXPORT_XMI_2_1)` | **No** | **FAIL (`HeadlessException`)** | Throws `java.awt.HeadlessException` inside `javax.swing.JDialog.<init>` even without `showExportXMIDialog`. |
| `ModelConvertionManager.exportXMI(file, EXPORT_XMI_2_1_FOR_UML2)` | **No** | **FAIL (`HeadlessException`)** | Same `HeadlessException` inside `JDialog.<init>`. |
| `ModelConvertionManager.exportXML(file, ExportXMLOption)` | Not probed | VP-proprietary XML | Available programmatically (and used via `com.vp.cmd.ImportXML` for fixture bootstrapping); not an OMG standard schema. |
| CLI `ExportBPMN.sh` / `ExportXMI.sh` | Same macOS JRE path bug | Not invoked | Scripts invoke `com.vp.cmd.ExportBPMN` / `com.vp.cmd.ExportXMI` with the broken JRE lookup path and `-XX:MaxPermSize=256m` documented in `docs/vp-18-quirks.md` §2. |

**Verdict for `v0.5.0` Golden Live Tests (OMG XSD Validation):**
- **YES for BPMN 2.0 XSD validation:** `ModelConvertionManager.exportBPMN(tempFile, false, new IBusinessProcessDiagramUIModel[]{diagram})` is fast (`2 ms`), headless-safe, and emits clean OMG BPMN 2.0 XML with DI bounds (`<omgdc:Bounds>`) and waypoints (`<omgdi:waypoint>`).
- **Important caveats to verify in `v0.5.0`:**
  1. This spike checked XML well-formedness (`xmllint --noout`) only — **official OMG `BPMN20.xsd` validation was not yet run**. Notice VP emitted an extra empty diagram-level `<process id="ID_..." isExecutable="false" name="Loan Process"/>` alongside the pool's `<process>` and wrote `implementation="##unspecified"` on the Business Rule Task even after `setImplementation(dtbTable)`.
  2. Do **not** rely on `exportXMI` in headless CI; use the semantic snapshot/diff oracle (Package 4 spike) for UML XMI-free Golden Live Tests.
  3. Whether `exportBPMN` is gated on Community Edition was not tested on a CE license in this run (it requires `BusinessProcessDiagram`, which is already CE-gated).

---

## 5. Edition-Gating Matrix (CE vs. EE) & Runtime Capabilities Contract

### 5.1 Edition Introspection APIs

- `ApplicationManager.instance().getProductInfo()` -> `VPProductInfo`:
  - `getName()` = `"Visual Paradigm Enterprise"`
  - `getShortName()` = `"Visual Paradigm Enterprise"`
  - `getVersion()` = `"18.1"`
  - `getBuildNumber()` = `"20260914"`
- `IDiagramUIModel.isSupportedInProductEdition()` — available **after** creating/opening a diagram instance (returned `true` for all 12 tested types on Enterprise 18.1).
- **Missing API:** `DiagramManager` has **no** `isDiagramTypeSupported(String)` predicate. Checking support before authoring requires either a edition/capability probe table or a dry `createDiagram` + immediate `delete()` inside a startup check (avoiding mutating `IProject.isModified()` if run lazily or only during probe/init).

### 5.2 Capability Matrix

Legend: **Verified** = confirmed directly at runtime in VP 18.1; **Inferred** = inferred from VP documentation/edition tiering, not yet runtime-tested on a CE license on this machine.

| Capability / Diagram Type (`IDiagramTypeConstants`) | Enterprise / Trial 18.1 (Verified) | Community Edition 18.1 | `regression_live_test.go` / `v0.5.0` Golden Test Behavior |
| :--- | :--- | :--- | :--- |
| `ClassDiagram` | Supported (`isSupportedInProductEdition=true`) | Supported *(Verified via `SampleFixtureGenerator`)* | Always run |
| `InteractionDiagram` (Sequence) | Supported (`isSupportedInProductEdition=true`) | Supported *(Verified via `SampleFixtureGenerator`)* | Always run |
| `UseCaseDiagram` | Supported (`isSupportedInProductEdition=true`) | Supported *(Verified via `SampleFixtureGenerator`)* | Always run |
| `ActivityDiagram` | Supported (`isSupportedInProductEdition=true`) | Supported *(Inferred)* | Guard via capability flag (`UnsupportedOperationException` skip) |
| `StateDiagram` (State Machine) | Supported (`isSupportedInProductEdition=true`) | Supported *(Inferred)* | Guard via capability flag |
| `ComponentDiagram` | Supported (`isSupportedInProductEdition=true`) | Supported *(Inferred)* | Guard via capability flag |
| `DeploymentDiagram` | Supported (`isSupportedInProductEdition=true`) | Supported *(Inferred)* | Guard via capability flag |
| `RequirementDiagram` | Supported (`isSupportedInProductEdition=true`) | Edition-gated *(Throws `UnsupportedOperationException` on editions without SysML Requirements; guarded in E2E)* | Skip when capability unavailable |
| `BusinessProcessDiagram` (BPMN 2.0) | Supported (`isSupportedInProductEdition=true`) | **Not supported** *(Verified: throws `UnsupportedOperationException: BusinessProcessDiagram is not supported.`)* | Skip when capability unavailable |
| `DTBDecisionTableEditorDiagram` | Supported (`isSupportedInProductEdition=true`) | **Not supported** *(Inferred — Business Rules/Decision Table is Modeler/Standard+)* | Skip when capability unavailable |
| `DecisionModelDiagram` (`IDM*`) | Supported (`isSupportedInProductEdition=true`) | **Not supported** *(Inferred — Enterprise/Standard+)* | Deferred (out of `v0.5.0` scope) |
| `BusinessRuleEditorDiagram` | Supported (`isSupportedInProductEdition=true`) | **Not supported** *(Inferred)* | Deferred (out of `v0.5.0` scope) |
| `exportDiagramAsImage` (PNG / SVG) | Supported (headless-safe; evaluation watermark when unlicensed) | Supported (watermarked) | Always run (note: raster SVG for `DTBDecisionTableEditorDiagram`) |
| `exportBPMN(file, false, ...)` | Supported (**headless-safe, 2 ms**) | Not supported (requires BPMN / Standard+) | Skip when capability unavailable |
| `exportXMI(file, ...)` | **Fails headless** (`HeadlessException` via `JDialog`) | Fails headless / gated | Do not use in headless tests |

### 5.3 Contract Input for `v0.5.0` Runtime Capabilities Discovery

Expose structured capabilities on `/health`, `vp_get_project_info` / `vp://project`, and `vp-mcp-bridge doctor` rather than forcing tests/agents to parse raw `vpEdition` strings:
- `edition` (`name`, `version`, `buildNumber` from `VPProductInfo`)
- `supportedDiagrams`: map/list of supported canonical diagram type strings (derived conservatively from edition metadata + catching `UnsupportedOperationException` on demand — avoiding dirtying `IProject.isModified()` on startup)
- `exports`: `{ imagePng: true, imageSvg: true, bpmnXml: <bool>, xmiHeadless: false }`
- Live test suites (`regression_live_test.go` and `v0.5.0` Golden Live Tests) check `capabilities` up front and call `t.Skipf(...)` cleanly when a required diagram type or `bpmnXml` export is unavailable.
