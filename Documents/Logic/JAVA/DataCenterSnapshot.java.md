# DataCenterSnapshot (record)

**File:** `src/main/java/com/model/DataCenterSnapshot.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Consistent, frozen picture of the whole data center at one tick. Agents only ever read snapshots – the main shared-memory safety argument.

## Fields
| Field | Meaning |
|---|---|
| `tick` | tick of the snapshot |
| `servers` | List<TelemetryRecord> |
| `zones` | List<ZoneTelemetry> |
| `racks` | List<RackTelemetry> |
| `totalPowerWatts` | servers + cooling |

## Construction rules
- `List.copyOf` on all lists (defensive copy, rejects nulls).
- Helpers: `server(id)`, `zone(id)`, `rack(id)` → Optional; `avgTemp()` and `avgCpu()` over ONLINE servers; `maxTemp()`; `count(status)`.

## Used by
SimulationEngine, ZoneAgentWorker, observers, ApiState.

## Concepts
- Immutability; lock-free sharing between threads.
