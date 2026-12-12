# SimEvent (record)

**File:** `src/main/java/com/model/SimEvent.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
One immutable audit-log entry.

## Fields
| Field | Meaning |
|---|---|
| `seq` | assigned by EventLog, strictly increasing |
| `tick` | simulation tick |
| `epochMillis` | wall clock |
| `level` | EventLevel |
| `source` | component name |
| `target` | entity id or "" |
| `message` | text |

## Construction rules
- Null checks.

## Used by
EventLog, ApiState, UI event stream.

## Concepts
- Immutability – Java record, final fields, no setters.
