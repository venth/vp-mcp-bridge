# UML Modeling Guide (`vp://guides/uml`)

For creating 3+ elements or relationships at once, prefer `vp_batch_mutate` (see `vp://guides/batch-and-layout`).

## Core UML & Class Diagrams

- **Element types:** `Package`, `Class`, `Interface`, `Actor`, `UseCase`, `Attribute` (requires `parent_id`), `Operation` (requires `parent_id`), `NOTE`.
- **Relationships:** `Association`, `Dependency`, `Generalization` (`subtype -> supertype`), `Realization` (`implementer -> interface`), `Usage`.
- **`attribute` sub-object (`Attribute`):**
  - `visibility`: `public`, `private`, `protected`, `package`
  - `type` / `type_id` (mutually exclusive): textual type name or classifier element ID; pass `type: ""` on update to clear (not `type_id: ""`)
  - `multiplicity` (e.g. `1`, `0..1`, `0..*`, `1..*`), `initial_value`, `is_static` (`""` clears textual fields on update)
- **`operation` sub-object (`Operation`):**
  - `visibility`: `public`, `private`, `protected`, `package`
  - `return_type` / `return_type_id` (mutually exclusive); pass `return_type: ""` on update to clear (not `return_type_id: ""`)
  - `is_static`, `is_abstract`
  - `parameters`: full-list replacement on update (omit to preserve, pass `[]` to clear). Each item: `name`, `type`/`type_id` (mutually exclusive), `direction` (`in`, `out`, `inout`), `multiplicity`, `default_value`.

## Sequence Diagrams (`InteractionDiagram` / `SequenceDiagram`)

- **Lifelines:** `model_type: "InteractionLifeLine"` with optional `base_classifier_id` (`Class`, `Interface`, `Component`, `Actor`). On `vp_update_element`, pass `base_classifier_id: ""` to detach. Placing a lifeline/actor without explicit `height` defaults to `300px` tall with `100px` horizontal spacing.
- **Messages & Automatic Geometry:** `relationship_type: "Message"` with:
  - `message_kind`: `synch` (default), `asynch`, `reply`, `create`, `destroy`, `send`
  - `operation_id`: `Operation` element ID (supported for `synch` and `asynch`). Omit `name` when `operation_id` is set — Visual Paradigm renders `name` + the bound operation signature together, so setting both produces doubled labels like `checkout checkout(...)`.
  - `guard`: optional guard expression
  - `message_y`: optional non-negative vertical Y coordinate on an `InteractionDiagram` (valid only for `Message` on `InteractionDiagram`). Omit `message_y` for automatic vertical stacking (`+50px` below the lowest existing message); self-messages (`from_id == to_id` on the same shape) automatically route as a 4-point loop (`55x30px`) with subsequent messages stepping below the loop's lower Y. Pass explicit `message_y` when inserting messages into an existing sequence diagram or aligning inside `CombinedFragment` operands.
  - **Lifeline Auto-Extension:** Creating a `Message` on an `InteractionDiagram` automatically extends all lifeline/actor heights to at least `bottomMessageY + 60px` without shifting `x`, `y`, or `width`.
- **No Auto-Layout (`HTTP 422`):** `vp_layout_diagram` rejects `InteractionDiagram` with `422` because Visual Paradigm 18.1 has no sequence-safe layout algorithm and generic layout corrupts lifeline order and message Y-stacking. Rely on automatic `Message` Y-stacking, explicit `message_y`, and `vp_update_diagram_element` for targeted lifeline or `CombinedFragment` adjustments.
- **Combined Fragments (`CombinedFragment`):** Use `vp_create_combined_fragment` (or batch op `create_combined_fragment`):
  - `diagram_id`, `operator` (`alt`, `opt`, `loop`, `par`, `break`, `critical`, `neg`, `assert`, `ignore`, `consider`, `strict`, `seq`), `operands` (1+ items with optional `name`, `guard`), optional `covered_lifeline_ids`, optional `x`, `y`, `width`, `height`, `name`, `documentation`.
- **Reading:** `vp_get_diagram` returns Sequence edges sorted chronologically top-to-bottom.

## Activity Diagrams (`ActivityDiagram`)

- **Element types:** `Action` (`ActivityAction`), `InitialNode`, `ActivityFinalNode`, `FlowFinalNode`, `DecisionNode`, `MergeNode`, `ForkNode`, `JoinNode`, `ActivityPartition`, `ObjectNode`.
- **Relationships:** `ControlFlow`, `ObjectFlow` (accept `guard` or `activity.guard`; passing `""` on update clears and deletes the underlying `IGuard` for `ObjectFlow` without orphans).
- **`activity` sub-object:**
  - `guard`: flow guard expression (`ControlFlow` / `ObjectFlow`)
  - `represents_id`: represented model element ID (`ActivityPartition`; `""` clears)

## State Machine Diagrams (`StateMachineDiagram` / `StateDiagram`)

- **Element types:** `State` (`State2`), `Region`, `InitialPseudoState`, `FinalState` (`FinalState2`), `ChoicePseudoState` (`Choice`), `JunctionPseudoState` (`Junction`), `ShallowHistoryPseudoState` (`ShallowHistory`), `DeepHistoryPseudoState` (`DeepHistory`), `TerminatePseudoState` (`Terminate`), `ForkPseudoState` (`Fork`), `JoinPseudoState` (`Join`).
- **Composite nesting:** Set `parent_id` on child `State`/`Region` and pass the container shape ID as `parent_diagram_element_id` when placing shapes.
- **`state_machine` sub-object:**
  - On `State`: `entry`, `do_activity`, `exit` (backed by `IActivity`; `""` clears and deletes without orphans).
  - On `Transition` (alias `Transition2`): `trigger` (`ITrigger`), `guard` (`IConstraintElement`), `effect` (`IActivity`), `kind` (`external` default, `internal`, `local`). Pass `""` on update to delete underlying sub-elements without orphans.

## Component Diagrams (`ComponentDiagram`)

- **Element types:** `Component`, `Port` (`parent_id`, when provided, must reference `Component`, `Class`, `Node`, or `Port`).
- **`component` sub-object:**
  - `Component`: `indirectly_instantiated` (boolean).
  - `Port`: `type_id` (classifier ID, supports `$ref:<alias>` in `vp_batch_mutate`) or `type` (textual fallback), mutually exclusive; `is_service`, `is_behavior`, `is_conjugated`, `multiplicity`, `visibility` (`public`, `private`, `protected`, `package`; pass `""` on update to clear to unspecified). Pass `""` on update to clear `type_id`/`type`, `multiplicity`, or `visibility`.
- **Relationships:**
  - `Realization`: provided interface
  - `Usage`: required interface
  - `Connector`: `Port`/`Component`/`Interface` wiring (VP 18.1 has no connector `kind` property)

## Deployment Diagrams (`DeploymentDiagram`)

Visual Paradigm 18.1 has no separate `Device` or `ExecutionEnvironment` model types — model them as `Node` with `stereotypes: ["device"]` or `["executionEnvironment"]`.

- **Element types & `deployment` sub-object:**
  - `Node`: `is_active` (boolean)
  - `Artifact`: `file_name` (e.g. `app.jar`)
  - `DeploymentSpecification`: `file_name`, `deployment_location`, `execution_location`
- **Relationships:**
  - `Deployment`: **must** be `Node -> Artifact` (`from_id` = `Node`, `to_id` = `Artifact`)
  - `Manifestation`: creates `IDependency` with stereotype `"manifest"` (typically `Artifact -> Component`)
  - `Association`: communication paths between `Node` elements
