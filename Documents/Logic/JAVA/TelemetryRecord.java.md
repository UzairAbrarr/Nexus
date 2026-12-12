# TelemetryRecord (record)

**File:** `src/main/java/com/model/TelemetryRecord.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Immutable sample of one server at one tick; what agents and policies read.

## Fields
| Field | Meaning |
|---|---|
| `tick` | ≥ 0 |
| `serverId, rackId, zoneId` | non-blank ids |
| `temperature` | °C, −50..200 |
| `cpu, memory` | %, 0..100 |
| `powerWatts` | ≥ 0 |
| `workloadCount` | ≥ 0 |
| `throttleCap` | 0..100 |
| `downtime` | ticks FAILED, ≥ 0 |
| `status` | ServerStatus |

## Construction rules
- Compact constructor: `requireNonNull` on references, blank-id check, range checks → `IllegalArgumentException`.
- `health()` → `HealthLevel.classify(status, temperature)`.

## Used by
DataCenterSnapshot, PolicyEngine, MonitoringAgent, ApiState.

## Concepts
- Immutability + defensive validation; boundary values tested in TelemetryRecordTest.
