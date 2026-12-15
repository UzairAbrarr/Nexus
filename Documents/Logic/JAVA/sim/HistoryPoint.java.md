# HistoryPoint (record)

**File:** `src/main/java/com/sim/HistoryPoint.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
One point of the rolling history used by the Backend charts.

## Fields
| Field | Meaning |
|---|---|
| `tick` | tick |
| `avgTemp, maxTemp` | °C |
| `powerWatts` | total |
| `avgCpu` | % |
| `approved, rejected` | actions this tick |
| `cooling` | per-zone levels (copied) |

## Construction rules
- `List.copyOf(cooling)`.

## Used by
SimulationEngine (bounded deque of 180), ApiState.

## Concepts
- Immutability – Java record, final fields, no setters.
