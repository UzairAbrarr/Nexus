# ZoneTelemetry (record)

**File:** `src/main/java/com/model/ZoneTelemetry.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Immutable telemetry of one cooling zone.

## Fields
| Field | Meaning |
|---|---|
| `zoneId, name` | id and display name |
| `coolingLevel` | 0..100 % |
| `coolingFailed, failedTicks` | failure state |
| `avgTemp, maxTemp` | over zone servers |
| `coolingPowerWatts` | 20 + 8·cooling (20 if failed) |
| `rackIds, serverIds` | copied lists |

## Construction rules
- coolingLevel range check; `List.copyOf` for id lists.

## Used by
Snapshot, PolicyEngine (zone entity), ApiState.

## Concepts
- Immutability – Java record, final fields, no setters.
