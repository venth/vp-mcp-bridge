# Spike Report: Semantic Model Diffing & Canonical Snapshot Contract

**Status:** Completed (codebase read-side audit + `.vp-api-index/` verification; grounded in `docs/spikes/decision-tables.md` and `docs/vp-18-quirks.md`)
**Scope:** Package 4 of `v0.4.2` — documentation only (zero production code changes)

---

## 1. Executive Summary & Dual Use-Case Alignment

### 1.1 Why VP Open API Snapshots (No XMI)

As verified in `docs/spikes/decision-tables.md` §4 and recorded in `docs/vp-18-quirks.md` §15:
- `ModelConvertionManager.exportXMI(File, ...)` throws `java.awt.HeadlessException` inside `javax.swing.JDialog.<init>` under `-Djava.awt.headless=true` and therefore cannot run in headless CI or automated live tests.
- `ModelConvertionManager.exportBPMN(File, false, ...)` works headlessly, but covers only OMG BPMN 2.0 XML and excludes UML Class/Sequence/Use Case/Activity/State/Component/Deployment diagrams, SysML Requirements, Test Cases, Model Transitor (`Transit`) links, and `IDTB*` Decision Tables.
- `IDTB*` Decision Tables expose zero `IDiagramElement` / `IShapeUIModel` / `IConnectorUIModel` nodes, omit child rows/cells from `IProject.allLevelModelElementIterator()`, and export rasterized PNG-in-SVG.

Consequently, canonical snapshots MUST be exported directly from our own Visual Paradigm Open API read layer and canonicalized/diffed in Go.

### 1.2 One Canonical Snapshot Schema, Two Explicit Comparison Modes

Both target consumers share the exact same `schemaVersion: 1` snapshot format, while keeping their matching semantics strictly separated:

| Dimension | Mode A — Evolving Project / PR Design Review (`--mode=project`) | Mode B — Golden Specification Live Tests (`--mode=golden`) |
| :--- | :--- | :--- |
| **Primary input** | Two snapshots of the same evolving `.vpp` project (e.g., `before.json` vs. `after.json` or `--live`) | Expected golden fixture snapshot vs. freshly generated `//go:build live` snapshot |
| **VP ID stability** | `vpId` values often survive across edits | Every live/headless authoring run mints fresh random VP IDs |
| **Role of `vpId`** | Preserved as optional entity field for **Pass-1 anchoring** only; excluded from `contentHash` | **Completely stripped / ignored** — 100% ID-independent semantic equality |
| **Rename & move detection** | Reports `RENAMED`, `MOVED`, and `MODIFIED` cleanly via Pass-1 `vpId` match + bounded Pass-3 heuristic | **Disabled** — unexpected names fail golden assertions as `REMOVED` + `ADDED` |
| **Recreate tolerance** | Pass-2 falls back to Mode B semantic keys / structural fingerprints when an element is deleted & recreated | Exact semantic key + structural fingerprint + LCS sequence message alignment |
| **Optional tolerances** | Usually strict (`--ignore-docs` optional for noise reduction) | Supports `--ignore-docs` / `IgnoreDocumentation: true` when LLM prose varies while structure, names, types, guards, and flows must match |

---

## 2. Canonical Snapshot JSON Schema (`schemaVersion: 1`)

### 2.1 Top-Level Structure & Geometry-Free Boundary

```jsonc
{
  "schemaVersion": 1,
  "contentHash": "sha256:<64-lowercase-hex-chars>",
  "scope": {
    "kind": "project",          // "project" | "diagram"
    "rootDiagramKey": "..."     // present only when scope.kind == "diagram"
  },
  "metadata": {                 // informational only; ignored by diff engine; NO timestamps, NO local file paths
    "projectName": "...",
    "vpVersion": "18.1",
    "pluginVersion": "0.5.0"
  },
  "elements": [ ... ],          // deterministically sorted model elements with owned sub-features inline
  "relationships": [ ... ],     // deterministically sorted model relationships & traceability links
  "diagrams": [ ... ],          // deterministically sorted diagram projections (membership + view-backed semantics)
  "artifacts": {                // optional forward-compatible namespace for non-graph / structured artifacts
    "decisionTables": [ ... ],
    "useCaseFlows": [ ... ],
    "businessRules": [ ... ]    // reserved for v0.5.0 Package 7 spike
  }
}
```

**Key envelope rules:**
- `schemaVersion`: integer `1`. Breaking structural changes require incrementing this field.
- `contentHash`: `"sha256:<hex>"` computed strictly over canonical UTF-8 JSON (sorted object keys, no whitespace) of `{ "elements", "relationships", "diagrams", "artifacts" }` **with all `vpId` fields removed**. `metadata` and `scope` are excluded from the hash. Two snapshots with identical `contentHash` are guaranteed semantically equal in Mode B.
- `metadata`: intentionally excludes wall-clock timestamps, OS usernames, `.vpp` filesystem paths, and `IProject.isModified()` dirty flags so exporting the same unmodified project twice yields byte-identical output.
- `elements`: model elements with owned structural sub-features nested inline (`attributes`, `operations` with ordered `parameters`, ordered `enumerationLiterals`, `testCase.steps`, `combinedFragment.operands`).
- `relationships`: model-level relationships and traceability links: `Association`, `AssociationClass`, `Generalization`, `Realization`, `Usage`, `Dependency`, `Abstraction`, `Connector`, `Deployment`, `Include`, `Extend`, `BPSequenceFlow`, `BPMessageFlow`, `ControlFlow`, `ActivityObjectFlow`, `ObjectFlow`, `Transition2`, `Message`, `RequirementDerive`, `RQRefine`, `RQTrace`, `Satisfy`, `Verify`, `SysMLCopy`, `DTBDecisionTableAssociation`, and `Transit`.
- `diagrams`: diagram view membership (`nodes`, `edges`), diagram-scoped container nesting (`parentNodeKey`), and **only view-backed semantic properties** that Visual Paradigm 18.1 stores on `IDiagramElement` rather than `IModelElement`:
  - BPMN Pool `blackBox` (`IBPPoolUIModel.getBlackBox()`, since `IBPPool.setBlackBox(boolean)` throws at runtime — `docs/vp-18-quirks.md` §6),
  - BPMN SubProcess / CallActivity `collapsed` (`!isExpanded()`),
  - Sequence diagram chronological `sequenceIndex` on message edges + model-less `Activation` shapes on `IInteractionActor` (`docs/vp-18-quirks.md` §5),
  - `artifactRef` pointer for non-graph editor diagrams (`DTBDecisionTableEditorDiagram`, future `BusinessRuleEditorDiagram`).

**Explicitly excluded geometry & styling (zero layout noise):**
- `x`, `y`, `width`, `height` (`BoundsDto`),
- connector `points` / polyline waypoints,
- fill/line/text colors, fonts, `fontSize`,
- `IDTBDecisionTable.conditionActionWidth` and `IDTBRule.width`,
- `RequestResetCaption` / `RequestResetCaptionSize` / `Caption` bounds flags,
- viewport zoom, scroll offsets, active tab state.

Geometric and visual invariants remain the exclusive responsibility of `DiagramLinter` (`LAYOUT-*` rules) and SVG geometric assertions (`mcp-server/e2e/regression_live_test.go`).

### 2.2 Deterministic Canonicalization Rules

1. **String & whitespace normalization:**
   - Convert `\r\n` and `\r` to `\n`.
   - Strip control characters via `TextSanitizer` (existing Java adapter sanitizer).
   - For scalar identifiers and labels (`name`, `type`, `guard`, `multiplicity`, `stereotype`, `conditionExpression`, `requirementId`), call `trim()`.
   - For multiline prose (`documentation`, `requirement.text`, `testCase.steps[].procedure`, `expectedResults`, Use Case step text), trim trailing horizontal whitespace on each line and trim leading/trailing blank lines, preserving internal line breaks.
2. **Null, empty, and default elision:**
   - Omit fields equal to `null`, `""`, empty array `[]`, or empty object `{}`.
   - Normalize Visual Paradigm sentinel values to omitted: `"Unspecified"` / `"unspecified"` (covering `VISIBILITY_UNSPECIFIED`, `MULTIPLICITY_UNSPECIFIED`, `GATEWAY_DIRECTION_UNSPECIFIED`).
   - Omit default `false` boolean modifiers: `isAbstract`, `isStatic`, `isLeaf`, `isActive`, `isQuery`, `isReadOnly`, `isDerived`, `isCompensation`, `isTransaction`, `isAdHoc`, `isEventSubProcess`, `isMultiInstance`, `isDefault`, `blackBox`, `collapsed`, `isService`, `isBehavior`, `isConjugated`, `isIndirectlyInstantiated`.
   - Canonicalization normalizes incoming JSON before comparison so an explicit default value (e.g., `"isAbstract": false` or `"stereotypes": []`) and an omitted key compare strictly equal.
3. **Reference rewriting & ID stripping:**
   - Every cross-entity reference uses the target's deterministic **Semantic Key**, never a raw `vpId`: `parentKey`, `containerKey`, `classifierKey`, `typeKey`, `returnTypeKey`, `operationKey`, `calledElementKey`, `attachedToKey`, `representsKey`, `sourceKey`, `targetKey`, `sourceNodeKey`, `targetNodeKey`, `subDiagramKeys`, `coveredLifelineKeys`, `extensionPointUseCaseKey`, `diagramKey`, `artifactRef`.
   - Raw `vpId` is emitted solely as an optional `"vpId"` property on the entity itself (for Mode A Pass-1 matching). When `--strip-ids` or Mode B is active, every `"vpId"` property is stripped before serialization/comparison.
4. **Deterministic sorting vs. semantically ordered lists:**
   - **Lexicographically sorted (UTF-8 byte order):**
     - `elements` by `(containerKey, modelType, name, key)`
     - `stereotypes` deduplicated and sorted ascending
     - `taggedValues` by `(name, valueType, value, targetKey)`
     - `attributes` by `(name, type)`
     - `operations` by `(name, paramTypesSignature, returnType)`
     - `relationships` by `(modelType, sourceKey, targetKey, name, qualifierSignature, ordinal)`
     - `diagrams` by `(diagramType, name, key)`
     - `diagrams[].nodes` by `(parentNodeKey, shapeType, elementKey, nodeKey)`
     - non-sequence `diagrams[].edges` by `(modelType, sourceNodeKey, targetNodeKey, name, qualifierSignature, ordinal)`
     - `subDiagramKeys`, `coveredLifelineKeys`, `containedElementKeys` sorted ascending
     - `artifacts.<family>` arrays sorted by `key`
   - **Order-preserving (position is semantic):**
     - `operation.parameters[0..n-1]`
     - `enumerationLiterals[0..n-1]`
     - `combinedFragment.operands[0..n-1]`
     - `InteractionDiagram` message `edges[0..n-1]` (chronological order; see tie-breaker hazard in §2.3)
     - `testCase.steps[0..n-1]` (and recursive `subSteps`)
     - `useCaseFlows[].scenarios[].steps[0..n-1]`, `extensions[0..n-1]`, and `flows[].items[0..n-1]`
     - `decisionTables[].conditions[0..m-1]` (`C1..Cm`), `actions[0..k-1]` (`A1..Ak`), and `rules[0..n-1]` (`R1..Rn`)

### 2.3 Audit of Existing Java Read DTOs vs. Semantic Completeness (`v0.5.0` Gap Analysis)

#### Part A — Semantic Properties Already Exposed Today

| Area / Extractor | Existing DTO(s) | Semantic Coverage Already Extracted |
| :--- | :--- | :--- |
| Core element & hierarchy (`VpApiGateway`) | `ElementDetailsDto`, `NodeDto`, `EdgeDto` | `id`, `name`, `modelType`, `parentId`, `childIds`, `stereotypes` (nodes/elements), `documentation` (plain + HTML fallback), `classifierId`, `subDiagramIds` (nodes/elements) |
| Rich UML (`SemanticDetailExtractor`) | `AttributeDetailsDto`, `OperationDetailsDto`, `ParameterDto`, `TaggedValueDto`, `MessageDetailsDto`, `CombinedFragmentDetailsDto` | Attribute visibility/type/multiplicity/initialValue/scope/isStatic/isReadOnly/isDerived; Operation visibility/returnType/isAbstract/isStatic/isLeaf/isQuery/parameters (name, type, direction, multiplicity, defaultValue); Tagged values (typed + stereotype); Message kind/sequenceNumber/guard/operation; CombinedFragment operator/operands/guards/coveredLifelines |
| BPMN 2.0 (`BpmnDetailExtractor`) | `BpmnDetailsDto`, `BpmnNodeSummaryDto`, `BpmnEdgeSummaryDto` | Pool `blackBox` (view-backed) & `multiInstance`; Lane ancestry; 8 task types + loop type (`standard`, `mi_parallel`, `mi_sequential`) + compensation; SubProcess type/loop/adHoc/eventSubProcess/transaction/collapsed; CallActivity `calledElement` + collapsed; 11 event triggers / 9 results + `interrupting` / `throwing` / `attachedToId`; 5 gateway types + direction; SequenceFlow conditionType/expression/default; MessageFlow message name |
| Activity (`ActivityDetailExtractor`) | `ActivityDetailsDto`, `ActivityNodeSummaryDto`, `ActivityEdgeSummaryDto` | Partition `representsId` & `containedElementIds`; node kinds (`action`, `initial`, `activity_final`, `flow_final`, `decision`, `merge`, `fork`, `join`, `partition`, `object`); ControlFlow / ActivityObjectFlow / legacy ObjectFlow guards |
| State Machine (`StateMachineDetailExtractor`) | `StateMachineDetailsDto`, `StateMachineNodeSummaryDto`, `StateMachineEdgeSummaryDto` | State entry/do/exit/isComposite; 9 pseudostate kinds; Transition trigger/guard/effect/kind (`external`, `local`, `internal`) |
| Component (`ComponentDetailExtractor`) | `ComponentDetailsDto`, `ComponentNodeSummaryDto`, `ComponentEdgeSummaryDto` | Port service/behavior/conjugated/type/multiplicity/visibility/owner; Component `indirectlyInstantiated`; edge kinds (`connector`, `provided_interface`, `required_interface`) |
| Deployment (`DeploymentDetailExtractor`) | `DeploymentDetailsDto`, `DeploymentNodeSummaryDto`, `DeploymentEdgeSummaryDto` | Node `isActive`; Artifact `fileName`; DeploymentSpecification `fileName`/`deploymentLocation`/`executionLocation`; `«manifest»` flag on Dependency |
| Requirements & Test Cases (`RequirementDetailExtractor`) | `RequirementDetailsDto`, `RequirementNodeSummaryDto`, `TestCaseDetailsDto`, `TestCaseNodeSummaryDto`, `TestCaseStepDto` | Requirement `requirementId`/`text`/`source`/`kind`/`verifyMethod`/`risk`/`parentRequirementId`; TestCase linked `model` + recursive `steps` (`name`, `procedure`, `expectedResults`) |
| Traceability (`TraceabilityService`) | `ElementTraceabilityDto`, `TraceabilityGraphDto` | `Transit` (`transitFrom`/`transitTo`), `«trace»` (`IDependency`/`IAbstraction`), `IRQTrace`, `RequirementDerive`, `RQRefine`, `Satisfy`, `Verify`, `SysMLCopy`, `TestCase.model` |
| Use Case Flows (`UseCaseFlowExtractor`) | `UseCaseDetailsDto`, `UseCaseScenarioDto`, `UseCaseStepDto`, `UseCaseExtensionDto`, `UseCaseFlowDto`, `UseCaseFlowItemDto`, `UseCaseExtensionPointDto` | Pre/post-conditions; scenarios + linked Activity/Sequence diagram IDs; recursive steps/extensions; tabular flows sorted by `sequenceNumber`; extension points |

#### Part B — Missing Semantic Fields & Read Hazards to Close in `v0.5.0`

All Visual Paradigm 18.1 signatures below were verified directly in `.vp-api-index/api-flat.txt`:

| # | Priority | Gap / Hazard | Verified VP 18.1 API / Code Location | Required `v0.5.0` Fix |
| :--- | :--- | :--- | :--- | :--- |
| 1 | **High** | **UML `IAssociationEnd` metadata missing:** `EdgeDto` and `ModelRelationshipDto` omit `fromEnd`/`toEnd`. Plain association, shared aggregation, composite aggregation, multiplicities, role names, and navigability are currently indistinguishable. | `IAssociationEnd`: `getName()`, `getMultiplicity()`, `getAggregationKind()` (`none` / `shared` / `composite`), `getNavigable()`, `getVisibility()`, `isLeaf()`; `IAssociation.isDerived()` | Add `AssociationEndDetailExtractor` emitting `fromEnd`, `toEnd`, and `isDerived` on snapshot relationships/edges (and optionally on interactive DTOs later). |
| 2 | **High** | **Classifier modifiers & Enumeration literals missing on `IClass`:** Abstract classes, final/leaf classes, active classes, classifier visibility, and enum literals are omitted. | `IClass.isAbstract()`, `isLeaf()`, `isActive()`, `getVisibility()`, `toEnumerationLiteralArray()` | Add `ClassifierDetailExtractor` extracting modifiers and ordered `enumerationLiterals[]` (`IEnumerationLiteral.getName()`). |
| 3 | **Medium-High** | **Connector `stereotypes` missing on `EdgeDto`:** Unlike `NodeDto` and `ModelRelationshipDto`, `EdgeDto` (`domain/EdgeDto.java`) has no `List<String> stereotypes` field, dropping edge stereotypes other than `«manifest»`. | `IModelElement.toStereotypeModelArray()` on connector model elements | Include sorted `stereotypes[]` on snapshot `relationships[]` and `diagrams[].edges[]`. |
| 4 | **Medium** | **Use Case `IExtend` condition & extension point missing:** `Extend` edges lose their condition and referenced extension point name. | `IExtend.getCondition()`, `IExtend.getExtensionPoint()` | Extract `condition` and `extensionPointName` on `Extend` relationships in snapshot export. |
| 5 | **Critical** | **Interactive 50-item truncation caps:** Existing read services silently truncate at `MAX_CHILDREN_SUMMARY = 50`, `MAX_RELATIONSHIPS = 50` (`VpApiGateway.java:99-102`), `MAX_TAGGED_VALUES = 50` (`SemanticDetailExtractor.java:36`), and `DEFAULT_MAX_SCENARIOS = 50` (`UseCaseFlowExtractor.java:32`). | Existing constants in read adapters | `SnapshotExportService` must extract **unbounded** collections (guarded only by a high safety ceiling, e.g., `10,000` items, failing loudly with an error instead of silently truncating). |
| 6 | **Critical** | **Non-deterministic Sequence edge tie-breaker:** `VpApiGateway.extractEdges` sorts edges by `(sortY, sortX, edge.getId())` (`VpApiGateway.java:964`), which depends on random VP connector IDs when two messages share `y` or lack layout coordinates. | `VpApiGateway.java:961-964` | In snapshot export, break `(sortY, sortX)` ties semantically by `(sourceNodeKey, targetNodeKey, messageKind, name, guard)`. |
| 7 | **Low / Optional** | **BPMN event trigger/result detail payloads:** Trigger/result kinds (`timer`, `error`, `escalation`, `signal`, `message`, `conditional`) are extracted, while sub-fields are not yet included. | `IBPTimerTrigger` (`getTimeDuration()`, `getTimeCycle()`, `getTimeDate()`), `IBPErrorTrigger`/`Result.getErrorCode()`, `IBPEscalationTrigger`/`Result.getEscalationCode()`, `IBPSignalTrigger`/`Result.getSignal()` | Defer until corresponding write support lands; add cleanly under optional `bpmn.eventDefinition` without breaking `schemaVersion: 1`. |
| 8 | **Planned (`v0.5.0`)** | **Decision Tables (`IDTB*`):** Not yet extracted; zero diagram nodes and excluded from `allLevelModelElementIterator()` child indexing. | `IDTBDecisionTableEditorDiagramUIModel.getDecisionTableModelAddress()` -> `IProject.getModelElementByAddress(...)` | Add `DecisionTableDetailExtractor` populating `artifacts.decisionTables[]` (see §2.4). |

### 2.4 Forward-Compatible Extensibility (`artifacts` Namespace)

Non-graph, tabular, and structured document artifacts live under the optional top-level `artifacts` object so new VP notations slot into `schemaVersion: 1` without distorting `elements`/`relationships`/`diagrams` or breaking existing snapshot consumers:

- **`artifacts.decisionTables` (`IDTB*`, planned `v0.5.0` Package 6):**
  - Derived from `IDTBDecisionTable` linked via `IDTBDecisionTableEditorDiagramUIModel.getDecisionTableModelAddress()`.
  - Shape: `{ key, vpId?, diagramKey, name, conditions: [{ index, name, description?, filter? }], actions: [{ index, name, description?, filter? }], rules: [{ index, name?, description?, conditionValues: { "<condIndex>": { value, description? } }, actionValues: { "<actIndex>": { value, description? } } }] }`.
  - Note: cell `value` maps to `IDTB*.getName()` (which VP renders visually); visual `fontSize`, `conditionActionWidth`, and `rule.width` are excluded (`docs/spikes/decision-tables.md` §3.2).
  - Cross-references from BPMN tasks or Requirements via `subDiagramKeys`, `IDTBDecisionTableAssociation`, or `Transit` work identically to standard diagrams.
- **`artifacts.useCaseFlows` (planned alongside `v0.5.0` Use Case details):**
  - Canonical projection of `UseCaseDetailsDto`: `{ key, owningUseCaseKey, preConditions?, postConditions?, extensionPoints: [{ index, name }], scenarios: [{ index, name, activityDiagramKey?, sequenceDiagramKey?, steps: [...], extensions: [...] }], flows: [{ index, name, inputHeader?, responseHeader?, items: [{ sequenceNumber, eventType, value }] }] }`.
  - Strips transient `IStep.getId()`, `IExtension.getId()`, and `IStepContainer.getId()`, and rewrites diagram/use-case IDs to semantic keys.
- **`artifacts.businessRules` (reserved slot for `v0.5.0` Package 7 spike):**
  - Static check in `.vp-api-index/api-flat.txt` confirms `IBusinessRuleEditorDiagramUIModel.getBusinessRuleModelId()` and `IBusinessRule` (`getRuleText()`, `getType()`, `getEnforcementLevel()`).
  - Reserved shape: `{ key, vpId?, diagramKey?, name, ruleText?, ruleType?, enforcementLevel?, documentation? }`.
- **Forward-compatibility parser contract:** `schemaVersion: 1` readers MUST tolerate unknown keys under `artifacts` (storing them in an opaque `ExtraArtifacts` map or skipping them with an informational notice) rather than failing JSON deserialization.

### 2.5 Concrete JSON Example (`schemaVersion: 1`)

The compact example below shows a single snapshot combining UML `Class`/`Association` (with `fromEnd`/`toEnd` multiplicities and `composite` aggregation), a BPMN diagram (with an unnamed `BPGateway` and `subDiagramKeys` link), and an `IDTB*` Decision Table under `artifacts.decisionTables`:

```json
{
  "schemaVersion": 1,
  "contentHash": "sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
  "scope": { "kind": "project" },
  "metadata": { "projectName": "LoanPlatform", "vpVersion": "18.1", "pluginVersion": "0.5.0" },
  "elements": [
    {
      "key": "Package:lending",
      "vpId": "pkg_1a2b",
      "modelType": "Package",
      "name": "lending"
    },
    {
      "key": "Package:lending/Class:LoanApplication",
      "vpId": "cls_3c4d",
      "modelType": "Class",
      "name": "LoanApplication",
      "parentKey": "Package:lending",
      "attributes": [
        { "name": "amount", "visibility": "private", "type": "Decimal" },
        { "name": "creditScore", "visibility": "private", "type": "int" }
      ],
      "operations": [
        {
          "name": "isEligible",
          "visibility": "public",
          "returnType": "boolean",
          "parameters": [{ "name": "minScore", "type": "int", "direction": "in" }]
        }
      ]
    },
    {
      "key": "Package:lending/Class:Applicant",
      "vpId": "cls_5e6f",
      "modelType": "Class",
      "name": "Applicant",
      "parentKey": "Package:lending"
    },
    {
      "key": "BPPool:Underwriting",
      "vpId": "pool_7g8h",
      "modelType": "BPPool",
      "name": "Underwriting"
    },
    {
      "key": "BPPool:Underwriting/BPStartEvent:~fp(start:none:out=BPTask:Evaluate_Credit)",
      "vpId": "ev_9i0j",
      "modelType": "BPStartEvent",
      "bpmn": { "eventRole": "start", "eventTrigger": "none" },
      "parentKey": "BPPool:Underwriting"
    },
    {
      "key": "BPPool:Underwriting/BPTask:Evaluate_Credit",
      "vpId": "tsk_1k2l",
      "modelType": "BPTask",
      "name": "Evaluate Credit",
      "parentKey": "BPPool:Underwriting",
      "bpmn": { "taskType": "business_rule" },
      "subDiagramKeys": ["DTBDecisionTableEditorDiagram:Loan_Approval_Rules"]
    },
    {
      "key": "BPPool:Underwriting/BPGateway:~fp(exclusive:in=BPTask:Evaluate_Credit)",
      "vpId": "gw_3m4n",
      "modelType": "BPGateway",
      "parentKey": "BPPool:Underwriting",
      "bpmn": { "gatewayType": "exclusive", "gatewayDirection": "diverging" }
    }
  ],
  "relationships": [
    {
      "key": "Association|Package:lending/Class:LoanApplication|Package:lending/Class:Applicant||",
      "vpId": "rel_5o6p",
      "modelType": "Association",
      "sourceKey": "Package:lending/Class:LoanApplication",
      "targetKey": "Package:lending/Class:Applicant",
      "fromEnd": { "multiplicity": "1", "aggregationKind": "composite" },
      "toEnd": { "name": "applicant", "multiplicity": "1", "navigable": true }
    },
    {
      "key": "BPSequenceFlow|BPPool:Underwriting/BPTask:Evaluate_Credit|BPPool:Underwriting/BPGateway:~fp(exclusive:in=BPTask:Evaluate_Credit)||",
      "vpId": "sf_7q8r",
      "modelType": "BPSequenceFlow",
      "sourceKey": "BPPool:Underwriting/BPTask:Evaluate_Credit",
      "targetKey": "BPPool:Underwriting/BPGateway:~fp(exclusive:in=BPTask:Evaluate_Credit)"
    }
  ],
  "diagrams": [
    {
      "key": "BusinessProcessDiagram:Loan_Process",
      "vpId": "diag_9s0t",
      "diagramType": "BusinessProcessDiagram",
      "name": "Loan Process",
      "nodes": [
        { "nodeKey": "n1", "elementKey": "BPPool:Underwriting", "shapeType": "BPPool" },
        { "nodeKey": "n2", "elementKey": "BPPool:Underwriting/BPStartEvent:~fp(start:none:out=BPTask:Evaluate_Credit)", "shapeType": "BPStartEvent", "parentNodeKey": "n1" },
        { "nodeKey": "n3", "elementKey": "BPPool:Underwriting/BPTask:Evaluate_Credit", "shapeType": "BPTask", "parentNodeKey": "n1" },
        { "nodeKey": "n4", "elementKey": "BPPool:Underwriting/BPGateway:~fp(exclusive:in=BPTask:Evaluate_Credit)", "shapeType": "BPGateway", "parentNodeKey": "n1" }
      ],
      "edges": [
        { "modelType": "BPSequenceFlow", "sourceNodeKey": "n2", "targetNodeKey": "n3" },
        { "modelType": "BPSequenceFlow", "sourceNodeKey": "n3", "targetNodeKey": "n4" }
      ]
    },
    {
      "key": "DTBDecisionTableEditorDiagram:Loan_Approval_Rules",
      "vpId": "diag_1u2v",
      "diagramType": "DTBDecisionTableEditorDiagram",
      "name": "Loan Approval Rules",
      "artifactRef": "decisionTables:Loan_Approval_Rules"
    }
  ],
  "artifacts": {
    "decisionTables": [
      {
        "key": "decisionTables:Loan_Approval_Rules",
        "vpId": "dtb_3w4x",
        "diagramKey": "DTBDecisionTableEditorDiagram:Loan_Approval_Rules",
        "name": "Loan Approval Rules",
        "conditions": [{ "index": 0, "name": "Credit Score" }],
        "actions": [{ "index": 0, "name": "Decision" }],
        "rules": [
          { "index": 0, "name": "R1", "conditionValues": { "0": { "value": ">= 700" } }, "actionValues": { "0": { "value": "Approve" } } },
          { "index": 1, "name": "R2", "conditionValues": { "0": { "value": "< 700" } }, "actionValues": { "0": { "value": "Decline" } } }
        ]
      }
    ]
  }
}
```

*(Note: in canonical wire output, `~fp(...)` is a deterministic hex digest; readable placeholder text is shown above for clarity. `contentHash` above is illustrative.)*

---

## 3. Identity, Matching & Structural Diff Semantics

### 3.1 Scoped Semantic Keys for Named Elements

Every named element receives a typed, hierarchical container path:

```text
<ContainerType>:<EscapedName>/<ContainerType>:<EscapedName>/.../<ModelType>:<EscapedName>
```

Examples:
- `Package:lending/Class:LoanApplication`
- `BPPool:Underwriting/BPLane:Automated/BPTask:Evaluate Credit`
- `Package:billing/Component:InvoiceService/Port:restApi`

**Escaping & natural qualifiers:**
- Percent-encode `/` (`%2F`), `:` (`%3A`), `%` (`%25`), and `|` (`%7C`) inside individual name segments.
- **`Operation` overloading:** append normalized parameter type list — `.../<Owner>/Operation:<name>(<paramType1>,<paramType2>)`.
- **`Requirement` IDs:** when `requirement.requirementId` is non-empty, append `[reqId=<escapedId>]` so requirements remain strongly anchored across prose/title edits.
- **Same-container duplicate names:** sort colliding elements by their 1-hop structural fingerprint (see §3.2) and append deterministic `#1`, `#2`, ... ordinals.

### 3.2 Anonymous Element Matching (Deterministic 1-Hop Structural Fingerprint)

Unnamed BPMN Start/Intermediate/End Events, unnamed Gateways, UML Activity/State Machine Initial/Final/Fork/Join/Decision/Merge/Choice/Junction nodes, anonymous Sequence Lifelines (`: Classifier`), CombinedFragments, and model-less Actor `Activation` shapes cannot be keyed by name. They are keyed by a two-round Weisfeiler-Lehman-style structural fingerprint computed strictly over geometry-free attributes:

1. **Round 0 (`F0` — Intrinsic signature):**
   ```text
   (containerKey, modelType, shapeType, sortedStereotypes, subKindDescriptor)
   ```
   Examples of `subKindDescriptor`:
   - BPMN event: `start:timer:interrupting`, `intermediate:message:boundary:attachedTo=<hostKey>`, `end:terminate`
   - BPMN gateway: `exclusive:diverging`
   - Activity/State pseudostate: `initial`, `final`, `decision`, `choice`
   - Anonymous Lifeline: `classifier=<classifierKey>`
   - CombinedFragment: `operator=<alt>:guards=[<g1>|<g2>]:covered=[<sortedLifelineKeys>]`
2. **Round 1 (`F1` — 1-hop incident edge neighborhood):**
   Hash `F0` together with:
   - Sorted multiset of incoming edges: `(modelType, peerF0OrNamedKey, name, guardOrCondition, messageKind)`
   - Sorted multiset of outgoing edges: `(modelType, peerF0OrNamedKey, name, guardOrCondition, messageKind)`
3. **Sequence `Activation` shapes:**
   Because `IInteractionActor` activations lose `getModelElement()` after save/reopen (`docs/vp-18-quirks.md` §5), snapshot node keys for `Activation` shapes are derived as:
   ```text
   (ownerLifelineOrActorNodeKey, "Activation", firstIncidentMessageIndex)
   ```
4. **True automorphism tie-break:**
   If two anonymous nodes share identical `F1` (e.g., symmetric parallel branches), compute a 2-hop hash `F2` over peers' `F1` values; if still tied (genuinely isomorphic twins), assign canonical ordinals `#1..#k` after sorting remaining attributes. Isomorphic twins compare with zero diff under any consistent bijection.

### 3.3 Relationships, Parallel Edges & Sequence Messages

- **Standard graph relationships:** matched by:
  ```text
  (modelType, sourceKey, targetKey, name, qualifierSignature, sortedStereotypes)
  ```
  where `qualifierSignature` captures semantic edge qualifiers (`conditionType`/`conditionExpression`/`isDefault` for `BPSequenceFlow`; `messageName` for `BPMessageFlow`; `guard` for `ControlFlow`/`ObjectFlow`; `trigger`/`guard`/`effect`/`kind` for `Transition2`; `fromEnd`/`toEnd` multiplicity, aggregation, role, and navigability for `Association`; `condition`/`extensionPointName` for `Extend`). Parallel edges with identical keys receive deterministic multiset ordinals `#1..#k`.
- **Sequence diagram `Message` edges:** matched via **Myers / LCS sequence diff** over the chronologically ordered list of tuples `(sourceNodeKey, targetNodeKey, messageKind, labelOrOperationKey, guard)`. Inserting or deleting 1 message in a 15-message interaction reports `1 ADDED` / `1 REMOVED` (and genuine swaps report `REORDERED`) rather than cascading index diffs across messages `2..15`.

### 3.4 Mode A vs. Mode B Matching Pipeline & Rename Heuristic

- **Mode A (`--mode=project`):**
  1. **Pass 1 (`vpId` anchor):** Match unpaired entities in `before` and `after` sharing identical non-empty `vpId` and compatible `modelType` (same type, or allowed in-place refinement such as `BPTask` task-type change). Emit `UNCHANGED`, `RENAMED`, `MOVED`, or `MODIFIED` with field-level property deltas.
  2. **Pass 2 (Semantic fallback):** Match remaining unpaired entities using exact Mode B semantic keys / structural fingerprints. Eliminates false `REMOVED` + `ADDED` pairs when an agent or user deleted and recreated an identical element with a new random VP ID.
  3. **Pass 3 (Bounded rename heuristic):** Among still-unpaired elements sharing identical `(containerKey, modelType)`:
     - Match immediately if both carry the same non-empty `requirement.requirementId`.
     - Otherwise, require **at least 2** owned structural members or incident edges and Jaccard similarity `>= 0.80` with a unique strict maximum (no ties). Report as `RENAMED (inferred)`.
     - Bare leaf nodes (e.g., two unrelated empty classes or tasks) are never heuristically paired — they remain explicit `REMOVED` + `ADDED`.
- **Mode B (`--mode=golden`):**
  1. Strip all `vpId` fields up front.
  2. Run **only** exact Semantic Key + `F1`/`F2` Structural Fingerprint + LCS Sequence Message alignment.
  3. Zero `vpId` anchoring and zero fuzzy rename guessing: any unexpected element name, missing guard, or wrong aggregation kind fails the golden assertion cleanly.

### 3.5 Noise-Suppression & Ignore Rules

**Always ignored (built into canonicalizer):**
- Visual Paradigm internal lookup/config models (reusing `RepositoryNavigationService.EXCLUDED_ORPHAN_TYPES` + internal project metadata families such as `ProjectFormat`, `ProjectFillColorModel`, `ViewpointLookup`, `PM*Container`, `BMM*Container`, `StyleSetContainer`, `UeXcelerInfo`, `ApiProfile`, `GenericModel`).
- Already-inlined internal sub-models (`IBP*Trigger`, `IBP*Result`, `IBPLoop*`, `IBPGateway*`, `IActionType*`, `IConstraintElement`, `ITrigger`, `IGuard`, `IStep`, `IDTBRuleConditionValue`, `IDTBRuleActionValue`).
- Raw VP IDs/addresses (`vpId`, `diagramId`, `address`), timestamps, `qualityScore`/`qualityReason`, `.vpp` paths, dirty flags.
- Geometry/styling (`bounds`, `points`, colors, fonts, `fontSize`, `conditionActionWidth`, `IDTBRule.width`, caption reset flags).
- Default / empty / `"Unspecified"` sentinel values.

**Configurable caller flags (`CompareOptions`):**
- `IgnoreDocumentation` (`--ignore-docs`): ignores `documentation` prose diffs (recommended for Mode B LLM-authored golden tests).
- `IgnoreTaggedValues` (`--ignore-tagged-values`): ignores `taggedValues` diffs when custom profiles add environment metadata.
- `DiagramFilter` (`--diagram <key-or-name>`): restricts comparison to a single diagram and its referenced entities/artifacts.

---

## 4. Java vs. Go Responsibility Split & Interface Contracts

### 4.1 Architecture Boundary & Line-Count Ratchet Constraints

`ArchitectureBoundaryTest.java` enforces a strict `600`-line ceiling on all new production Java files and freezes legacy monoliths at their current sizes:
- `LoopbackHttpServer.java`: `1,415 / 1,415` (**0 lines headroom**)
- `VpApiGateway.java`: `1,422 / 1,425` (**3 lines headroom**)
- `RepositoryNavigationService.java`: `1,163 / 1,163` (**0 lines headroom**)
- `ElementDetailsDto.java`: `861 / 861` (**0 lines headroom**)

Consequently, snapshot extraction **must** be modularized into new focused classes rather than growing existing monoliths:

| Layer | Responsibility | Key Contracts / Packages |
| :--- | :--- | :--- |
| **Java Plugin (Thin EDT Extractor)** | Single-EDT atomic export of raw semantic snapshot (reusing existing per-notation `*DetailExtractor`s + new `AssociationEndDetailExtractor`, `ClassifierDetailExtractor`, and later `DecisionTableDetailExtractor`). No diffing logic in Java. | `io.github.venth.vpmcp.domain.snapshot.*` (pure Java 11 DTOs)<br>`io.github.venth.vpmcp.adapter.snapshot.SnapshotExportService`<br>Extract `ReadRequestHandler` from `LoopbackHttpServer` (mirroring `WriteRequestHandler`) to shrink `LoopbackHttpServer.java` well below 1,415 lines |
| **Java HTTP Endpoints** | Read-only snapshot export over loopback HTTP in a **single `EdtExecutor.supply(...)` call** (avoids N+1 requests and mid-export tearing). | `GET /snapshot?includeDocs=true&includeTaggedValues=true` (project scope)<br>`GET /diagrams/{id}/snapshot?includeDocs=true&includeTaggedValues=true` (diagram + transitive closure of referenced elements, relationships, and bound `IDTB*` artifact) |
| **Go Client (`internal/vpclient`)** | Typed HTTP fetch with raised response size limit (e.g., `16 MB` via `doJSONWithLimit`). | `GetProjectSnapshot(ctx, opts)`<br>`GetDiagramSnapshot(ctx, diagramID, opts)` |
| **Go Diff Library (`internal/modeldiff`)** | Pure Go canonicalization, `contentHash`, semantic key generation, Weisfeiler-Lehman 1-hop fingerprinting, LCS sequence alignment, Mode A & Mode B diffing, and formatting. Zero JVM / running-VP dependency. | `Snapshot`, `Canonicalize`, `Compare`, `ModeProject`, `ModeGolden`, `CompareOptions`, `DiffReport`, `FormatText`, `FormatMarkdown`, `FormatJSON` — directly importable by `internal/cli` and `e2e` (`//go:build live`) |
| **Go CLI (`cmd/vp-mcp-bridge`)** | Offline file-to-file diffing and live snapshot export with CI-friendly exit codes. | `vp-mcp-bridge snapshot [--diagram <id-or-name>] [--strip-ids] [--exclude-docs] [--exclude-tagged-values] [-o <file>] [--bridge-url <url>]` (`0` ok, `1` bridge/IO error, `2` usage)<br>`vp-mcp-bridge diff <before.json> <after.json \| --live> [--mode project\|golden] [--format text\|markdown\|json] [--diagram <name>] [--ignore-docs] [--ignore-tagged-values] [--no-exit-code]` (`0` equal, `1` differences found, `2` error) |

### 4.2 Read-Only MCP Surface & `schema_budget_test.go` Impact Evaluation

Current baseline measured in `mcp-server/internal/mcpserver/schema_budget_test.go`:
- Total `tools/list` serialized size: **`75,047` bytes** across 28 tools (ceiling `79,143` bytes -> **`4,096` bytes headroom**).
- Largest single tool: **`vp_update_element` at `9,417` bytes** (ceiling `10,441` bytes -> **`1,024` bytes headroom**).

**Evaluation of `vp_export_snapshot` / `vp_diff_snapshot` MCP tools vs. CLI-first:**
1. **Budget contention:** `v0.5.0` Decision Tables (`vp_get_decision_table` + `vp_set_decision_table`) are already projected to consume `~1.5–2.2 KB` of the `4,096`-byte headroom (`docs/spikes/decision-tables.md` §3.2), and future Use Case / Business Rule tools will compete for the remainder.
2. **Context window & trust boundary:** Streaming full project snapshots (`50–500 KB`) directly into LLM context via MCP degrades tool ergonomics, while accepting host filesystem paths in a `vp_diff_snapshot` MCP tool would widen the MCP server's local-file trust boundary unnecessarily.
3. **Consumer alignment:** Both primary consumers — PR/CI design reviews and `//go:build live` Golden Specification Tests — naturally consume the CLI and Go package `internal/modeldiff`. Shell-capable coding agents can invoke `vp-mcp-bridge snapshot` and `vp-mcp-bridge diff` directly.

**Recommendation:** Keep `v0.5.0` **strictly CLI-first and Go-library-first (`0` new MCP tools, `0` bytes added to `tools/list`)**. If pure GUI MCP clients without shell access later need in-session change review (`v0.6.0+`), evaluate a compact, zero-path `vp_diff_project_changes` tool (~450 bytes) backed by an in-memory baseline checkpoint.

---

## 5. Implementation Plan for `v0.5.0` (Vertical Slices)

Break `v0.5.0` Model Diffing into 3 small, independently mergeable TDD PR slices:

### Slice 1 — Java Semantic Read Gap Closure & `/snapshot` HTTP Endpoints
- **Scope:**
  - Add `AssociationEndDetailExtractor`, `ClassifierDetailExtractor`, `IExtend` details, and connector `stereotypes` (closing gaps #1–#4 in §2.3).
  - Add `io.github.venth.vpmcp.domain.snapshot.*` and `SnapshotExportService` (unbounded extraction with high safety guard + semantic sequence-edge tie-breaker, closing hazards #5–#6).
  - Extract `ReadRequestHandler` from `LoopbackHttpServer` and expose `GET /snapshot` and `GET /diagrams/{id}/snapshot`.
  - Add `GetProjectSnapshot` / `GetDiagramSnapshot` in `mcp-server/internal/vpclient`.
- **Verification:** Java unit tests covering association ends/aggregation, enum literals, `Extend` condition, >50-item non-truncation, deterministic sequence tie-breaking, `ArchitectureBoundaryTest` (all new files `<= 600` lines; `LoopbackHttpServer.java` reduced), and headless E2E round-trip returning valid `schemaVersion: 1` JSON.

### Slice 2 — Go Canonicalizer & Dual-Mode Diff Engine (`internal/modeldiff`)
- **Scope:**
  - Implement `schemaVersion: 1` structs (with forward-compatible unknown `artifacts` preservation), `Canonicalize`, `ContentHash`, scoped semantic key builder, `F0`/`F1`/`F2` anonymous node fingerprinting, Myers/LCS sequence message alignment, Mode A (`ModeProject`) & Mode B (`ModeGolden`) `Compare`, `artifacts.decisionTables` diffing, and `FormatText` / `FormatMarkdown` / `FormatJSON` formatters.
- **Verification:** Pure Go unit & golden fixture tests including:
  - **Determinism & shuffle invariance:** randomly shuffling every array (`elements`, `relationships`, `diagrams`, `nodes`, `edges`, `attributes`, `operations`, `stereotypes`, `taggedValues`) and randomizing all `vpId` values across multiple seeds produces byte-identical canonical JSON, identical `contentHash`, and `0` diff.
  - **Anonymous & duplicate nodes:** unnamed BPMN events/gateways, duplicate names in same/sibling packages, isomorphic twin branches, and model-less Actor `Activation` shapes.
  - **Mode A vs. Mode B matrix:** in-place rename, delete-and-recreate, bounded heuristic rename (`>= 0.80` Jaccard vs. bare leaf non-pairing), sequence message insert/delete/swap, `IgnoreDocumentation`.

### Slice 3 — Go CLI (`snapshot`, `diff`) & Golden Live Test Oracle
- **Scope:**
  - Register `snapshot` and `diff` subcommands in `mcp-server/cmd/vp-mcp-bridge/main.go` and `internal/cli` with exit codes `0` / `1` / `2` and `--no-exit-code`.
  - Add `AssertMatchesGoldenSnapshot(t, got, goldenPath, opts)` helper in `mcp-server/e2e/` and wire into `//go:build live` Golden Specification Tests.
- **Verification:** CLI flag/exit-code tests in `internal/cli`, headless E2E test (`snapshot` twice -> `diff` exits `0`; mutate `Association` aggregation or BPMN guard -> `diff` exits `1` with expected delta), and confirm `schema_budget_test.go` passes completely unchanged (`28` tools, `75,047` bytes).

---

## 6. Explicit Non-Goals (`v0.5.0`)

- **3-way semantic merge** (`base` / `ours` / `theirs`) or conflict resolution for `.vpp` projects.
- **Patch / apply back into `.vpp`** (applying snapshot or diff files directly into Visual Paradigm; `vp_batch_mutate` remains the sole authoring surface).
- **Geometric, layout, or visual styling diffing** (`x`, `y`, `width`, `height`, waypoints, colors, fonts, pixel diffs — owned by `DiagramLinter` `LAYOUT-*` rules and SVG geometric tests).
- **Headless XMI export** (`ModelConvertionManager.exportXMI` fails with `HeadlessException`).
- **Adding snapshot or diff tools to MCP `tools/list`** in `v0.5.0` (deferred for `v0.6.0+` reassessment).
