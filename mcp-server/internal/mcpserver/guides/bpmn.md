# BPMN 2.0 Modeling Guide (`vp://guides/bpmn`)

Authoring BPMN 2.0 `BusinessProcessDiagram` (alias `BPMNDiagram`) models requires Visual Paradigm Standard, Professional, or Enterprise Edition. For 3+ elements or flows, prefer `vp_batch_mutate` (see `vp://guides/batch-and-layout`).

## Element & Flow Types

| Category | `model_type` / `relationship_type` | Aliases & Notes |
| --- | --- | --- |
| Pool | `BPPool` | `Pool` |
| Lane | `BPLane` | `Lane`; requires `parent_id` referencing a `BPPool` or `BPLane` |
| Task | `BPTask` | `Task` |
| Sub-Process | `BPSubProcess` | `SubProcess` |
| Start Event | `BPStartEvent` | `StartEvent` |
| Intermediate Event | `BPIntermediateEvent` | `IntermediateEvent` (supports Boundary attachment) |
| End Event | `BPEndEvent` | `EndEvent` |
| Gateway | `BPGateway` | `Gateway` |
| Sequence Flow | `BPSequenceFlow` | `SequenceFlow` |
| Message Flow | `BPMessageFlow` | `MessageFlow` |

## `bpmn` Sub-Object Properties

### Tasks (`BPTask`) & Sub-Processes (`BPSubProcess`)

- `task_type` (`BPTask` only): `none`, `service`, `user`, `script`, `manual`, `send`, `receive`, `business_rule`
- `sub_process_type` (`BPSubProcess` only): `none`, `embedded`, `independent`, `reference`
- `loop_type` (`BPTask`, `BPSubProcess`): `none`, `standard`, `mi_parallel`, `mi_sequential`
- `is_for_compensation` (`BPTask`, `BPSubProcess`): boolean
- `ad_hoc`, `triggered_by_event`, `is_transaction` (`BPSubProcess` only): boolean

### Events (`event_trigger`, `interrupting`, `throwing`, `attached_to_id`)

| Event Type | Valid `event_trigger` values | `interrupting` valid on | `throwing` valid on | `attached_to_id` |
| --- | --- | --- | --- | --- |
| `BPStartEvent` | `none`, `message`, `timer`, `error`, `escalation`, `compensation`, `conditional`, `signal`, `multiple`, `parallel_multiple` | `message`, `timer`, `escalation`, `conditional`, `signal`, `multiple`, `parallel_multiple` | Invalid | Invalid |
| `BPIntermediateEvent` | `none`, `message`, `timer`, `error`, `escalation`, `cancel`, `compensation`, `conditional`, `link`, `signal`, `multiple`, `parallel_multiple` | `message`, `timer`, `escalation`, `conditional`, `signal`, `multiple`, `parallel_multiple` | `message`, `escalation`, `compensation`, `link`, `signal`, `multiple` | Optional host `BPTask`, `BPSubProcess`, or `BPCallActivity` |
| `BPEndEvent` | `none`, `message`, `error`, `escalation`, `cancel`, `compensation`, `link`, `signal`, `multiple`, `terminate` | Invalid | Invalid | Invalid |

**Boundary Events:** Pass `bpmn.attached_to_id` on `vp_create_element` (do not pass a different `parent_id`). To render attached on a diagram, pass the host shape ID as `parent_diagram_element_id` in `vp_add_node_to_diagram`.

### Gateways (`BPGateway`)

- `gateway_type`: `none`, `exclusive`, `parallel`, `inclusive`, `event_based`, `complex`
- `gateway_direction`: `unspecified`, `converging`, `diverging`, `mixed`

### Flows (`BPSequenceFlow`, `BPMessageFlow`)

- `BPSequenceFlow`:
  - `condition_type`: `none`, `expression`, `default`, `timeout`
  - `condition_expression`: string (non-empty implies `condition_type="expression"` if omitted)
  - `is_default`: boolean (`true` implies `condition_type="default"` if omitted)
- `BPMessageFlow`:
  - `message_name`: string backed by `IBPMessage`

## Diagram View States

Configure view-only states via `vp_add_node_to_diagram` or `vp_update_diagram_element` (not `vp_update_element`):

- `collapsed` (boolean): valid only on `BPSubProcess` shapes.
- `black_box` (boolean): valid only on `BPPool` shapes.
- `parent_diagram_element_id` (string): container shape ID (`BPPool`, `BPLane`, `BPSubProcess`) or host shape ID (`BPTask`, `BPSubProcess`, `BPCallActivity`) for Boundary Events.

## Orphan-Free Clearing (`vp_update_element`)

- Omitted fields remain unchanged.
- `"none"` clears `task_type`, `sub_process_type`, `loop_type`, `event_trigger`, `gateway_type`, and `condition_type`.
- `false` clears `ad_hoc`, `is_default`, and boolean markers.
- `""` detaches a Boundary Event (`attached_to_id=""`), clears `condition_expression`, or detaches and deletes the attached `IBPMessage` (`message_name=""`).

## Examples

```json
// 1. Service Task inside a Lane
{
  "model_type": "BPTask",
  "name": "Charge Card",
  "parent_id": "elem_lane_01",
  "bpmn": { "task_type": "service", "loop_type": "none" }
}

// 2. Non-interrupting Boundary Timer Event + visual attachment
{
  "model_type": "BPIntermediateEvent",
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

// 3. Conditional & default SequenceFlow
{
  "relationship_type": "BPSequenceFlow",
  "from_id": "elem_gw_01",
  "to_id": "elem_sub_01",
  "name": "approved",
  "diagram_id": "diag_bpmn_01",
  "bpmn": { "condition_expression": "approved == true" }
}
{
  "relationship_type": "BPSequenceFlow",
  "from_id": "elem_gw_01",
  "to_id": "elem_task_review",
  "name": "fallback",
  "diagram_id": "diag_bpmn_01",
  "bpmn": { "is_default": true }
}

// 4. Cross-pool MessageFlow backed by IBPMessage
{
  "relationship_type": "BPMessageFlow",
  "from_id": "elem_pool_customer",
  "to_id": "elem_start_01",
  "name": "Submit Order",
  "diagram_id": "diag_bpmn_01",
  "bpmn": { "message_name": "Order Request" }
}
```
