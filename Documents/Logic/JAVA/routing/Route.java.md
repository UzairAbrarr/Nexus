# Route (record)

**File:** `src/main/java/com/routing/Route.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Result of a route search.

## Fields
| Field | Meaning |
|---|---|
| `path` | source … target (copied) |
| `target` | chosen server |
| `cost` | sum of edge costs |
| `score` | caller score of target |

## Construction rules
- `List.copyOf(path)` – the router keeps mutating its working path, so the record must copy it.

## Used by
DataCenter.migrateOne, MigrationResult.

## Concepts
- Immutability – Java record, final fields, no setters.
