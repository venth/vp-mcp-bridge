# Batch Mutation & Layout Guide (`vp://guides/batch-and-layout`)

For multi-element diagrams (**3+ elements or links**), prefer `vp_batch_mutate` instead of issuing sequential single-write calls.

## `vp_batch_mutate`

Validates upfront (Phase 1) and executes **1 to 100** constructive operations in a single Swing EDT pass (Phase 2) with reverse-order compensation on mid-batch runtime failure. Destructive operations (`delete_element`, `remove_diagram_element`, `delete_traceability_link`) and `save_project` are rejected.

### Supported Operations (`op`)

- `create_diagram` (bindable alias)
- `create_element` (bindable alias)
- `update_element`
- `add_node_to_diagram` (bindable alias)
- `update_diagram_element`
- `create_relationship` (bindable alias)
- `create_combined_fragment` (bindable alias)
- `link_subdiagram`
- `create_traceability_link` (bindable alias only when `kind="trace"`; rejected for `kind="transit"`)
- `layout_diagram` (alias not allowed)

### Aliases & `$ref:<alias>` Substitution

- Alias pattern: `^[A-Za-z][A-Za-z0-9_-]{0,63}$`, unique within the batch.
- Later steps reference earlier aliases via `"$ref:<alias>"` in any scalar ID field, nested ID field (e.g. `component.type_id`), or ID array (e.g. `covered_lifeline_ids`).
- Step `params` always use `snake_case` matching the corresponding single tool.

### Dry Run & Compensation

- `dry_run: true` runs full Phase 1 read-only validation against the live project without modifying anything.
- On runtime failure in Phase 2, prior operations are compensated in reverse order. Visual Paradigm 18.1 does not expose programmatic Undo/rollback, so save/back up your `.vpp` file before large mutations.

## Container & Host Parenting (`parent_diagram_element_id`)

In `vp_add_node_to_diagram` and `vp_update_diagram_element`:

- Pass a container shape ID on the same diagram to nest inside: `Requirement`, `Component`, `Node`, `Artifact`, `DeploymentSpecification`, `ActivityPartition`, composite `State`, `Region`, `BPPool`, `BPLane`, `BPSubProcess`, or UML `Package`.
- For a Boundary `BPIntermediateEvent`, pass the host `BPTask`, `BPSubProcess`, or `BPCallActivity` shape ID.
- On `vp_update_diagram_element`: omit `parent_diagram_element_id` to leave unchanged, or pass `""` to detach back to the diagram root.
- Nesting synchronizes model parenting for nested `Requirement`, `Port`, nested `Component`, `Node`, `Artifact`, and `DeploymentSpecification` shapes.

## `vp_layout_diagram` UX Safety Rule

- **Safe** on newly created diagrams to eliminate overlaps and arrange shapes cleanly.
- **Never** run `vp_layout_diagram` on pre-existing human-curated diagrams without explicit user confirmation, because it repositions manual layouts.
- **`InteractionDiagram` (Sequence) rejected (`HTTP 422`):** Visual Paradigm 18.1 has no sequence-safe auto-layout algorithm, and generic layout corrupts lifeline order and message vertical stacking. For sequence diagrams, omit `layout_diagram` and rely on automatic `Message` Y-stacking (including 4-point self-message loops and lifeline auto-extension), optional `message_y` in `create_relationship` (for inserting messages or placing inside `CombinedFragment` operands), and `update_diagram_element` for targeted lifeline/fragment adjustments.
- Supported `layout_type`: `auto` (default), `hierarchical`, `orthogonal`, `organic`, `circular`, `tree`, `compact`, `balloon_tree`, `compact_tree`, `directed_tree`, `hv_tree`, `smart_organic`.
- Supported `orientation` (`hierarchical` and `directed_tree`): `top_to_bottom`, `bottom_to_top`, `left_to_right`, `right_to_left`.

## Example

```json
{
  "dry_run": false,
  "operations": [
    {
      "op": "create_diagram",
      "alias": "diag",
      "params": { "diagram_type": "ClassDiagram", "name": "Orders" }
    },
    {
      "op": "create_element",
      "alias": "order",
      "params": { "model_type": "Class", "name": "Order" }
    },
    {
      "op": "create_element",
      "alias": "item",
      "params": { "model_type": "Class", "name": "OrderItem" }
    },
    {
      "op": "add_node_to_diagram",
      "alias": "order_shape",
      "params": { "diagram_id": "$ref:diag", "model_element_id": "$ref:order" }
    },
    {
      "op": "add_node_to_diagram",
      "alias": "item_shape",
      "params": { "diagram_id": "$ref:diag", "model_element_id": "$ref:item" }
    },
    {
      "op": "create_relationship",
      "params": {
        "relationship_type": "Association",
        "from_id": "$ref:order",
        "to_id": "$ref:item",
        "name": "items",
        "diagram_id": "$ref:diag",
        "from_shape_id": "$ref:order_shape",
        "to_shape_id": "$ref:item_shape"
      }
    },
    {
      "op": "layout_diagram",
      "params": {
        "diagram_id": "$ref:diag",
        "layout_type": "hierarchical",
        "orientation": "top_to_bottom"
      }
    }
  ]
}
```
