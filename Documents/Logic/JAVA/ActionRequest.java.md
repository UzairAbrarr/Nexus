# ActionRequest (record)

**File:** `src/main/java/com/model/ActionRequest.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Immutable command message from the policy engine / an agent / the operator to the owning agent (message passing).

## Fields
| Field | Meaning |
|---|---|
| `tick` | creation tick |
| `policy` | producing policy or rule |
| `priority` | higher runs first |
| `kind` | ActionKind |
| `targetId` | server / zone / label |
| `amount` | numeric parameter |
| `message` | alert text |
| `source` | who produced it |

## Construction rules
- Null checks.
- `key()` = kind|target|amount|message → used to de-duplicate in the merge stage.

## Used by
PolicyEngine, agents, SimulationEngine.mergeAndResolve, ActionController.

## Concepts
- Message passing with immutable messages.
