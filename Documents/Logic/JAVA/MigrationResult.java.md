# MigrationResult (record)

**File:** `src/main/java/com/model/MigrationResult.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Outcome of `DataCenter.migrateOne`.

## Fields
| Field | Meaning |
|---|---|
| `moved` | whether a workload moved |
| `reason` | summary or rejection |
| `workloadId, workloadName` | moved workload |
| `from, to` | servers |
| `route` | path from router (copied) |
| `cost` | route cost |

## Construction rules
- `List.copyOf(route)`; factory `rejected(from, reason)`.

## Used by
ActionController (MIGRATE).

## Concepts
- Immutability – Java record, final fields, no setters.
