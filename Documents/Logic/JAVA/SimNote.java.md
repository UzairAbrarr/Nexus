# SimNote (record)

**File:** `src/main/java/com/model/SimNote.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Notable occurrence inside a physics step (thermal trip, burst finished, repair, reboot done).

## Fields
| Field | Meaning |
|---|---|
| `level` | EventLevel |
| `target` | entity |
| `message` | text |

## Construction rules
- No extra validation beyond Java's record semantics.

## Used by
DataCenter.advance → SimulationEngine logs them.

## Concepts
- Immutability – Java record, final fields, no setters.
