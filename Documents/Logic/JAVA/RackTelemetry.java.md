# RackTelemetry (record)

**File:** `src/main/java/com/model/RackTelemetry.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Immutable telemetry of one rack.

## Fields
| Field | Meaning |
|---|---|
| `rackId, zoneId` | ids |
| `powerWatts` | sum of server power |
| `maxTemp, avgCpu` | aggregates |
| `serverIds` | copied list |

## Construction rules
- `List.copyOf(serverIds)`.

## Used by
Snapshot, PolicyEngine (rack entity), PowerAgent.

## Concepts
- Immutability – Java record, final fields, no setters.
