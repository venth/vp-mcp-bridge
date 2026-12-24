# Visual Paradigm 18.1 — Verified Open API Quirks and Nuances

This document records only facts verified against the current `vp-mcp-bridge` codebase, local `openapi.jar`, and E2E tests (live and headless) running on Visual Paradigm 18.1.

---

## 1. Threading (Swing EDT) and JRE Limitations

- **EDT Requirement:** All read and write operations against the Visual Paradigm Open API must execute on the Swing Event Dispatch Thread (EDT).
- **Package Isolation:** `io.github.venth.vpmcp.adapter` is the only package permitted to import `com.vp.*`, `java.awt.*`, and `javax.swing.*` (enforced by `ArchitectureBoundaryTest`; the `domain`, `ports`, `sanitizer`, and `http` packages remain pure Java 11).
- **EDT Timeout:** `EdtExecutor` (`io.github.venth.vpmcp.adapter.EdtExecutor`) executes tasks directly if the calling thread is already the EDT; otherwise it dispatches them via `SwingUtilities.invokeLater(...)` with a `5s` timeout (`CompletableFuture.get(5, TimeUnit.SECONDS)`). Exceeding the timeout (for example, when a modal dialog is open in the Visual Paradigm GUI) throws `VpGatewayTimeoutException`, mapped to HTTP `503 Service Unavailable`.
- **Plugin JRE Environment:** Visual Paradigm 18.1's bundled JRE is OpenJDK 11 (Temurin 11.0.16.1) and does **not** include the `jdk.httpserver` module (`com.sun.net.httpserver`). Consequently, `LoopbackHttpServer` uses only `java.net.ServerSocket` from `java.base`.

---

## 2. Headless Mode and the `Plugin.sh` Bug on macOS

- **Broken JRE Path in Stock `Plugin.sh`:** Visual Paradigm's `Contents/Resources/app/scripts/Plugin.sh` looks for the bundled JRE at the nonexistent path `../../jre.bundle/Contents/Home/jre/bin/java` instead of the actual VP 18.1 macOS path: `Contents/Resources/jre.bundle/Contents/Home/bin/java`.
- **Crash After Falling Back to System Java:** When none of the candidate paths exist, `Plugin.sh` falls back to the system `java` binary (e.g., Java 21) and passes the removed `-XX:MaxPermSize=256m` option, causing an immediate JVM startup failure. In addition, `Plugin.sh` sets `HEADLESS=false` by default.
- **Verified Workaround (`mcp-server/e2e/harness_test.go`):**
  - Invoke the bundled JRE 11 directly (`Contents/Resources/jre.bundle/Contents/Home/bin/java` on macOS, or the bundled `jre/bin/java` on Linux) with working directory `Contents/Resources/app/bin` (or `<VP_HOME>/bin`).
  - Omit `-XX:MaxPermSize=256m`, pass `-Djava.awt.headless=true`, and launch main class `com.vp.cmd.Plugin` with `-project <copy.vpp> -pluginid io.github.venth.vpmcp -pluginargs "..."` and the full Visual Paradigm classpath (`lib/vpplatform.jar`, `jniwrap.jar`, `winpack.jar`, `ormlib/orm*.jar`, `lib/lib01.jar`..`lib20.jar`).
- **No Single-Instance Lock:** A headless instance running on a temporary copy of a `.vpp` file and an ephemeral loopback port can run concurrently alongside an open Visual Paradigm Desktop GUI.
- **`VPPluginCommandLineSupport.invoke(String[])` Lifecycle:** In CLI mode, Visual Paradigm opens the project, invokes `VpBridgePlugin.invoke(String[])`, and **deterministically shuts down the JVM as soon as `invoke(...)` returns**. Therefore, `VpBridgePlugin.invoke(...)` starts `LoopbackHttpServer` and blocks the calling thread on a `CountDownLatch` until `POST /shutdown` (authenticated with the `X-VP-Bridge-Shutdown-Token` header) is called or `--timeout-seconds=...` expires, stopping the server in a `finally` block before returning control to Visual Paradigm.
- **Bootstrapping an Empty `.vpp` Project in Headless Mode (`scripts/generate-sample-fixture.sh`):** `com.vp.cmd.Plugin` requires an existing `.vpp` file passed via `-project` and cannot create a brand-new project from scratch. Verified two-step clean-room workaround:
  1. Create an empty `.vpp` file (0 diagrams) via `com.vp.cmd.ImportXML -project <target.vpp> -file <empty.xml>` using a minimal two-line XML file (`<?xml version="1.0" encoding="UTF-8"?>` + `<Project Name="vp-mcp-fixture" ExporterVersion="18.1"/>`).
  2. Run `com.vp.cmd.Plugin -project <target.vpp> -pluginid io.github.venth.vpmcp -pluginargs "--generate-fixture=<target.vpp>"`, which populates the model and diagrams on the Swing EDT via `SampleFixtureGenerator`, saves the project (`ProjectManager.saveProjectAs(File)` / `saveProject()`), and exits `invoke(...)` without starting the HTTP server.
  3. Pass `-Duser.name=vp-mcp` to both JVM invocations so Visual Paradigm does not embed the local OS username inside the generated `.vpp` project metadata.

---

## 3. Relationship Model

Visual Paradigm splits associations between model elements across three independent mechanisms (aggregated together in `VpApiGateway.extractRelationships(...)`):

1. **Simple Relationships (`ISimpleRelationship`):**
   - `IModelElement.toFromRelationshipArray()` — outgoing relationships (opposite end: `rel.getTo()`).
   - `IModelElement.toToRelationshipArray()` — incoming relationships (opposite end: `rel.getFrom()`).
2. **End Relationships (`IEndRelationship` / `IRelationshipEnd`):**
   - `IModelElement.toFromRelationshipEndArray()` and `toToRelationshipEndArray()`.
   - Relationship object: `end.getEndRelationship()`.
   - Opposite element: `end.getOppositeEnd().getModelElement()` (falling back to `rel.getTo()` / `rel.getFrom()`).
   - **Write Pitfall (`VpWriteApiGateway.attachRelationshipEndpoints`):** For `IEndRelationship`, after calling `rel.setFrom(...)` and `rel.setTo(...)`, verify that `getFromEnd().getModelElement()` and `getToEnd().getModelElement()` are populated (calling `setModelElement(...)` if `null`). If Visual Paradigm rejects the endpoints (throws an exception or leaves `getFrom() == null` / `getTo() == null`), delete the orphaned relationship via `rel.delete()`. Elements implementing `INoChildrenNoRelationshipBaseModelElement` cannot participate in relationships.
3. **Traceability (*Transit*) Relationships:**
   - Available only on `IHasChildrenBaseModelElement` via `getTransitFrom()` and `getTransitTo()`.
   - Returns a raw string of IDs separated by commas or semicolons (`[,;]`), which must be split and resolved via `IProject.getModelElementById(...)`.

---

## 4. Diagrams, Views, and Removing Elements from Diagrams

- **Where-Used Diagrams and Sub-Diagrams:**
  - Diagrams containing a view of an element: `IModelElement.getDiagramElements()` -> `IDiagramElement.getDiagramUIModel()`.
  - Sub-diagrams attached to an element: `IModelElement.toSubDiagramArray()`.
  - **`IInteractionActor` / `IInteractionLifeLine` Distinction in Where-Used:** On an `InteractionDiagram`, actor and lifeline shapes are backed by separate model elements (`IInteractionActor` / `IInteractionLifeLine`), while the reference to the underlying `IActor` / `IClass` is stored in `referencedActor` / `baseClassifier` (exposed in MCP as `classifierId`). As a result, `IActor.getDiagramElements()` and `IClass.getDiagramElements()` return only diagrams with direct views of that element (such as `UseCaseDiagram` or `ClassDiagram`) and do not include `InteractionDiagram`.
- **Write Transactions:** Every model or diagram mutation runs inside `IProject.startProjectTransaction()` / `IProjectTransaction.endTransaction()` on the EDT. The Visual Paradigm 18.1 Open API does not provide programmatic rollback or custom Undo labels.
- **Deleting a Model Element vs. Removing Only Its Diagram View:**
  - `IModelElement.delete()` deletes the element from the repository along with its entire child subtree and all views across all diagrams.
  - **`IDiagramUIModel.removeDiagramElement(...)` vs. `IBaseDiagramElement.deleteViewOnly()` Pitfall:** To remove only a visual view from a diagram while preserving the underlying model element, `VpWriteApiGateway.removeDiagramElementView(...)` uses `IBaseDiagramElement.deleteViewOnly()` exclusively rather than `IDiagramUIModel.removeDiagramElement(IDiagramElement)`.
  - **Critical `deleteViewOnly()` Ordering (verified in headless E2E tests):** Calling `deleteViewOnly()` requires manually cleaning up dependent views in strict order:
    1. Collect the target shape and its children recursively bottom-up (`toChildArray()`).
    2. Collect all attached connectors via BFS — checking both `toFromConnectorArray()` / `toToConnectorArray()` and a full scan of `diagram.toConnectorUIModelArray()` (comparing `getFromShape()`, `getToShape()`, `getFromConnector()`, and `getToConnector()`, which also catches connectors attached to other connectors).
    3. Collect child views attached to the connectors being removed bottom-up.
    4. Call `deleteViewOnly()` sequentially on: (a) connector children, (b) connectors in reverse BFS order, (c) child shapes, and finally the target shape.
- **Diagram Type Constants (`IDiagramTypeConstants`):** BPMN 2.0 diagrams use `IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM` (`"BusinessProcessDiagram"`), not `"BPMNDiagram"`. Sequence diagrams use `IDiagramTypeConstants.DIAGRAM_TYPE_INTERACTION_DIAGRAM` (`"InteractionDiagram"`). `CreateDiagramRequest.normalizeDiagramType(...)` maps friendly aliases (`BPMNDiagram`, `SequenceDiagram`) to these canonical constants.
- **`LayoutOption` Nested Classes Have Stripped `InnerClasses` Metadata in `openapi.jar`:** In Visual Paradigm 18.1's `openapi.jar`, `com/vp/plugin/diagram/LayoutOption.class` and its nested option types (`LayoutOption$Orientation`, `LayoutOption$Hierarchical`, `LayoutOption$DirectedTree`, etc.) omit the `InnerClasses` bytecode attribute. Consequently, `javac` fails to resolve `LayoutOption.Orientation` or `LayoutOption.Hierarchical` using dot notation; adapter code (`VpWriteApiGateway`) must import and reference the binary `$` class names directly (`LayoutOption$Orientation`, `LayoutOption$Hierarchical`, `LayoutOption$DirectedTree`).
- **Headless Diagram Layout & Image Export:** Both `DiagramManager.autoLayout(diagram)` / `layout(diagram, LAYOUT_*)` / `openAndLayoutDiagram(diagram, LayoutOption)` and `ModelConvertionManager.exportDiagramAsImage(diagram, tempFile, ExportDiagramAsImageOption)` (with `IMAGE_TYPE_PNG` and `IMAGE_TYPE_SVG`, plus `setScale(float)`) succeed in `-Djava.awt.headless=true` mode without opening the diagram in a GUI window first. `VpApiGateway.exportDiagramImage(...)` always exports to a unique `Files.createTempFile(...)` path and deletes it in a `finally` block.

---

## 5. Semantics, Labels, and Documentation Content

- **Labels on `InteractionDiagram` (`ModelLabelResolver`):**
  - Anonymous lifelines (`InteractionLifeLine`) and instances often have an empty `getName()`, while their classifier type is stored in a model property via `getModelPropertyByName(...)` (checked in order: `baseClassifier`, `referencedActor`, `classifier`, `type`). `ModelLabelResolver` formats this into `: ClassName` (or `name : ClassName`) and extracts `classifierId`; when both name and classifier are absent, it falls back to `IShapeUIModel.getCustomText()`.
  - **Avoiding `Actor : Actor` Duplication:** If `getName()` equals the classifier name or already contains `: <Classifier>`, the classifier suffix is not appended again.
  - **Edge Ordering:** `VpApiGateway.extractEdges(...)` sorts connectors chronologically from top to bottom by the first point of the polyline (`IConnectorUIModel.getPoints()[0]`: ascending `y`, then `x`, then `id`).
- **Messages (`IMessage` in `SemanticDetailExtractor`):**
  - Determining the message kind (`synch`, `asynch`, `reply`, `create`, `destroy`, `send`) requires checking both `IMessage.isAsynchronous()` / `IMessage.getType()` (`TYPE_CREATE_MESSAGE`) and the concrete runtime type of `IMessage.getActionType()` (`IActionTypeCall`, `IActionTypeReturn`, `IActionTypeCreate`, `IActionTypeDestroy`, `IActionTypeSend`, `IActionTypeTerminate`, `IActionTypeUninterpreted`).
  - The guard condition comes from `getRecurrenceCondition()` on the concrete `IActionType*`, and the invoked operation comes from `IActionTypeCall.getOperation()` (with fallbacks to `getTextReferenceAsElement()`, `getTextReferenceAsModel()`, `getTextReferenceAsText()`, and `getTextReferenceAsString()`).
- **Flow of Events on `IUseCase` (`UseCaseFlowExtractor`, `SampleFixtureGenerator`):**
  - A `UseCaseDescriptionDiagram` returns empty `nodes` — the actual scenario and flow-of-events content is anchored on the `IUseCase` model element:
    - Scenarios and steps: `IUseCase.toStepContainerArray()` -> `IStep` / `IExtension` (text from `getStepWithReferencedModels()` with fallback to `getName()`).
    - Tabular Flow of Events: `IUseCase.getUseCaseDescription()` and `IUseCase.toAlternativeUseCaseDescriptionArray()` -> `toFlowOfEventItemContainerArray()` -> `toFlowOfEventItemArray()` (sorted by `getSequenceNumber()`).
    - Extension points: children of `IUseCase.toChildArray()` that are instances of `IExtensionPoint`.
  - **Writable Flow of Events API (No Reflection Needed):** Populating scenarios and tabular Flow of Events programmatically is supported directly through `IModelElementFactory` (`createStepContainer()`, `createStep()`, `createUseCaseDescriptionItemContainer()`, `createFlowOfEventItemContainer()`, `createFlowOfEventItem()`) and attached via `IUseCase.addStepContainer(...)` and `IUseCase.setUseCaseDescription(...)` (using `IStep.TYPE_NORMAL` / `TYPE_SYSTEM_RESPONSE` and `IFlowOfEventItem.EVENT_TYPE_INPUT` / `EVENT_TYPE_RESPONSE`).
- **Tagged Values (`SemanticDetailExtractor`, `VpWriteApiGateway`):**
  - `IModelElement.getTaggedValues()` returns an `ITaggedValueContainer` that may be `null` (when writing, create one via `IModelElementFactory.createTaggedValueContainer()` and attach it via `element.setTaggedValues(...)`).
  - Reading a value depends on `ITaggedValue.getType()`: use `getHtmlValue()` for `TYPE_HTML`, `getValueAsElement()` / `getValueAsModel()` for `TYPE_MODEL_ELEMENT`, and `getValueAsText()` / `getValueAsString()` / `getValue()` for other types.
- **Plain vs. HTML Documentation:** `getDocumentation()` can be empty even when HTML documentation is populated. Note the inconsistent capitalization in the Open API: `IModelElement.getHTMLDocumentation()` vs. `IDiagramUIModel.getHtmlDocumentation()`. When writing plain-text documentation (`setDocumentation(...)`), clear `setHTMLDocumentation("")` so stale HTML content is not left behind.
- **Looking Up Child Elements via `IProject.getModelElementById(String)` (`VpApiGateway`, `VpWriteApiGateway`):** In Visual Paradigm 18.1, `IProject.getModelElementById(id)` can return `null` for nested child elements of a class (such as `IAttribute` and `IOperation` instances returned by `IClass.toChildArray()`). For this reason, both `VpApiGateway.findModelElementById(...)` and `VpWriteApiGateway.findModelElementById(...)` fall back to traversing `project.allLevelModelElementIterator()` along with `toChildArray()` subtrees for all element, parent, type, base-classifier, covered-lifeline, and operation lookups.
- **Replacing `IParameter` Lists on `IOperation` (`VpWriteApiGateway.applyOperationSpec`):** When performing a full-list parameter replacement on an `IOperation`, call both `IOperation.removeParameter(oldParam)` and `oldParam.delete()` before adding the replacement `IParameter` instances. Verified in headless E2E (`vp_search_elements` with `model_type: "Parameter"`) to prevent orphaned `Parameter` elements from remaining in the project repository.
- **Detaching Classifier & Type References (`VpWriteApiGateway`):** To cleanly detach a classifier reference on `IInteractionLifeLine` or clear a classifier-typed `IAttribute` / `IOperation` return type, clear both the model-element reference and string representation (`setBaseClassifier((IModelElement) null)` + `setBaseClassifier("")`, and equivalently for `IAttribute.setType(...)` and `IOperation.setReturnType(...)`).
- **Creating `ICombinedFragment` with Operands on `InteractionDiagram` (`VpWriteApiGateway.createCombinedFragment`):** Attach the new `ICombinedFragment` to `((IInteractionDiagramUIModel) diagram).getRootFrame(true).addCombinedFragment(fragment)`, remove and delete any pre-existing default operands (`toOperandArray()` / `toInteractionOperandArray()`) before adding the requested `IInteractionOperand` instances (with `IInteractionConstraint` guards via `setGuard(...)`), create the fragment shape via `DiagramManager.createDiagramElement(diagram, fragment)`, and ensure each operand has a diagram shape nested as a child of the fragment shape (`fragmentShape.addChild(...)`) so both `vp_get_diagram` and `vp_get_element` observe the exact ordered operands and guards without stray blank operands.

---

## 6. BPMN 2.0 Open API & Edition Quirks (`BpmnDetailExtractor`, `SampleFixtureGenerator`)

- **Edition-Gated `BusinessProcessDiagram` Creation:** In Visual Paradigm 18.1 Community Edition (verified in headless CLI mode both with and without `-Duser.name=vp-mcp`), calling `DiagramManager.createDiagram(IDiagramTypeConstants.DIAGRAM_TYPE_BUSINESS_PROCESS_DIAGRAM)` (`"BusinessProcessDiagram"`) throws `java.lang.UnsupportedOperationException: BusinessProcessDiagram is not supported.` BPMN 2.0 diagram authoring requires Visual Paradigm Standard Edition or higher (verified live in headless CLI mode on Trial edition). `SampleFixtureGenerator` catches `UnsupportedOperationException` on the initial BPMN diagram creation and skips the BPMN reference diagrams cleanly while preserving the 3 UML diagrams.
- **`IBPPool.setBlackBox(boolean)` Throws at Runtime (`Replaced by IBPPoolUIModel.blackBox`):** Although `IBPPool` still declares `isBlackBox()` / `setBlackBox(boolean)` in `openapi.jar`, calling `IBPPool.setBlackBox(boolean)` at VP 18.1 runtime throws an exception with message `"Replaced by IBPPoolUIModel.blackBox"`. Black-box state must be written and read on the diagram view `IBPPoolUIModel` via `setBlackBox(int)` / `getBlackBox()` using `IBPPoolUIModel.BLACK_BOX_YES`, `IBPPoolUIModel.BLACK_BOX_NO`, and `IBPPoolUIModel.BLACK_BOX_FOLLOW_MODEL_ELEMENT`. `BpmnDetailExtractor.resolvePoolBlackBox(...)` reads the `IBPPoolUIModel` shape directly when available (or scans `pool.getDiagramElements()` during model-only `vp_get_element` lookups) and only falls back to `pool.isBlackBox()` inside a `RuntimeException` guard.
- **`IBPPool` Multi-Instance:** `IBPPool` has no direct `isMultiInstance()` method; participant multiplicity lives on `IBPPool.getParticipant()` (`IBPParticipant`) -> `getMultiplicity()` (`IBPParticipantMultiplicity.getMinimum()` / `getMaximum()`).
- **`IBPCallActivity` Limitations in VP 18.1 `openapi.jar`:** `IBPCallActivity` exposes `getCalledElement()` / `setCalledElement(IModelElement)` (verified at runtime to persist and resolve `calledElementId` / `calledElementName`) and view-only `IBPCallActivityUIModel.isExpanded()` / `setExpanded(boolean)`, but does **not** define `getLoopType()` or `isCompensation()` (unlike `IBPTask` and `IBPSubProcess`).
- **Event Triggers vs. Results & Conditional Mapping:** `IBPStartEvent` and `IBPIntermediateEvent` expose `getTrigger()`, whereas `IBPEndEvent` exposes `getResult()`. Visual Paradigm represents BPMN Conditional events as `IBPRuleTrigger` (verified at runtime and mapped to `"conditional"` in `BpmnDetailExtractor`), and `null` trigger/result maps to `"none"`.
- **Boundary Event Attachment & Interrupting Flags (Verified at Runtime):** Boundary events are `IBPIntermediateEvent` instances attached via `setTarget(host)` + `host.addBPIntermediateEvent(event)` + `hostShape.addChild(eventShape)` (with container/shape parent fallback in `BpmnDetailExtractor`). Trigger sub-objects (`IBPTimerTrigger`, `IBPMessageTrigger`, `IBPEscalationTrigger`, `IBPRuleTrigger`, `IBPSignalTrigger`) define both `isInterrupting()` and `isCancelActivity()`; `BpmnDetailExtractor` reads `isCancelActivity()` for boundary events and `isInterrupting()` for start events. Verified in headless E2E that `setCancelActivity(false)` persists and reads back as `interrupting: false` with `attachedToId`.
- **SubProcess Ad-Hoc, Collapsed State & Nested Lanes (Verified at Runtime):** Ad-hoc status is represented as a child model object (`IBPSubProcess.getAdHocSubProcess() != null`, `IBPAdHocSubProcess`) rather than a boolean flag. Collapsed/expanded presentation (`IBPSubProcessUIModel.setExpanded(boolean)` / `isExpanded()`, exposed in MCP JSON as `collapsed: !isExpanded()`) works reliably in headless mode and persists across save/reopen, as do nested lanes (`IBPPool.addBPLane(...)` -> `IBPLane.addBPLane(...)` with matching `addChild(...)` on shapes), `IBPSequenceFlow` `CONDITION_TYPE_EXPRESSION` / `CONDITION_TYPE_DEFAULT`, `IBPMessageFlow.setMessage(IBPMessage)`, and headless PNG export of `BusinessProcessDiagram`.

---

## 7. Document Maintenance Rule

Whenever a new Open API surprise, inconsistency, or workaround is verified in E2E tests (live or headless) or in `openapi.jar`, add a short, concrete entry to the appropriate section of this file, citing the verified class/method names and the corresponding implementation in this repository.
