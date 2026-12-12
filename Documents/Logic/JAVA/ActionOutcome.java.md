# ActionOutcome (record)

**File:** `src/main/java/com/model/ActionOutcome.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Result of executing a request.

## Fields
| Field | Meaning |
|---|---|
| `request` | the request |
| `approved` | committed? |
| `detail` | effect or rejection reason |
| `agent` | executing agent |

## Construction rules
- No extra validation beyond Java's record semantics.

## Used by
Agent (sink), SimulationEngine (history counts), NexusServer (operator command response).

## Concepts
- Immutability – Java record, final fields, no setters.
