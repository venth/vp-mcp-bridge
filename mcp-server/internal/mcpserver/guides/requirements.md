# Requirements & Traceability Guide (`vp://guides/requirements`)

For multi-element requirement hierarchies or traceability matrices, prefer `vp_batch_mutate` (see `vp://guides/batch-and-layout`).

## Element Types

### `Requirement`

- **Containment:** Nest child requirements via `parent_id` referencing a `Requirement`, `Package`, or `Model` (not as a relationship). `UseCase` is rejected as `parent_id` — use `RQRefine` instead.
- **Default Diagram Height:** When placing a `Requirement` via `vp_add_node_to_diagram` (or `add_node_to_diagram` in `vp_batch_mutate`) without an explicit `height`, the bridge enforces a minimum height of `240px` so standard fields (`Text`, `ID`, `source`, `kind`, `verify_method`, `risk`) do not clip vertically. If passing explicit bounds, use `height >= 240`.
- **`requirement` sub-object** (pass `""` on update to clear any field):
  - `requirement_id`: identifier (e.g. `REQ-001`)
  - `text`: specification text
  - `source`: origin/source
  - `kind`: category (e.g. `Functional`, `Security`, `Performance`)
  - `verify_method`: e.g. `Analysis`, `Demonstration`, `Inspection`, `Test`
  - `risk`: e.g. `High`, `Medium`, `Low`

### `TestCase`

- **Ownership:** Use `parent_id` for package/container ownership. Link to a `Requirement` via a `Verify` relationship (`TestCase -> Requirement`) — there is no write-side `model_id` field on `TestCase`.
- **`test_case.steps`:** Ordered list of steps supporting recursive sub-steps (max nesting depth `10`):
  - Fields per step: optional `name`, `procedure`, `expected_results`, `steps` (nested array of step objects).
  - On `vp_update_element`: omit `steps` to preserve existing steps; pass an array to replace atomically; pass `[]` to clear all steps (recursively deleting removed `TestCaseStep` instances).

## Verified VP 18.1 Relationship Directions

| `relationship_type` | Required Direction (`from_id -> to_id`) | Notes |
| --- | --- | --- |
| `RequirementDerive` | `Derived Requirement -> Source Requirement` | Derived requirement (`stereotypes: ["deriveReqt"]` renders `<<deriveReqt>>`) |
| `RQRefine` | `UseCase -> Requirement` | Use case refines requirement |
| `RQTrace` | `Class -> Requirement` | Reversed `Requirement -> Class` fails with `409 Conflict` |
| `Satisfy` | `Component -> Requirement` | Design satisfies requirement (`stereotypes: ["satisfy"]` renders `<<satisfy>>`) |
| `Verify` | `TestCase -> Requirement` | Test verifies requirement (`stereotypes: ["verify"]` renders `<<verify>>`) |
| `SysMLCopy` | `Requirement -> Requirement` | Copy relationship |

## Traceability Traversal (`vp_get_traceability`)

Optional `link_kinds` filters traversal (defaults to all three):

- `'transit'`: Visual Paradigm Model Transitor links
- `'trace'`: UML `<<trace>>` and `RQTrace` relationships
- `'requirement'`: `RequirementDerive`, `RQRefine`, `Satisfy`, `Verify`, `SysMLCopy`, and `TestCase.getModel` links

Use `direction` (`upstream`, `downstream`, or `both` default), `max_depth` (`1–5`, default `1`), and `max_nodes` (`1–1000`, default `200`).

## Examples

```json
// 1. Create Requirement
{
  "model_type": "Requirement",
  "name": "MFA Login",
  "requirement": {
    "requirement_id": "REQ-001",
    "text": "Users must authenticate with MFA.",
    "source": "Security",
    "kind": "Functional",
    "verify_method": "Test",
    "risk": "High"
  }
}

// 2. Create TestCase with nested sub-steps
{
  "model_type": "TestCase",
  "name": "Login MFA Test",
  "test_case": {
    "steps": [
      {
        "name": "Authenticate",
        "procedure": "Submit username and password",
        "expected_results": "MFA challenge displayed",
        "steps": [
          {
            "name": "Verify TOTP",
            "procedure": "Enter valid 6-digit code",
            "expected_results": "Session established"
          }
        ]
      }
    ]
  }
}

// 3. Link TestCase -> Requirement via Verify
{
  "relationship_type": "Verify",
  "from_id": "elem_tc_01",
  "to_id": "elem_req_01"
}
```
