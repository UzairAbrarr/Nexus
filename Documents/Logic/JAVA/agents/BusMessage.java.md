# BusMessage (record)

**File:** `src/main/java/com/agents/BusMessage.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Observation published on the EventBus.

## Fields
| Field | Meaning |
|---|---|
| `tick` | tick |
| `topic` | THERMAL_WARNING, THERMAL_CRITICAL, SERVER_OFFLINE, SERVER_RECOVERED, COOLING_FAILURE, COOLING_RESTORED, RACK_POWER(_OK), DC_POWER(_OK) |
| `level` | EventLevel |
| `subject` | entity id |
| `zoneId` | zone |
| `text` | message |

## Construction rules
- No extra validation beyond Java's record semantics.

## Used by
Monitoring/Power agents (publish), CoolingAgent.react, MonitoringAgent.consume.

## Concepts
- Immutability – Java record, final fields, no setters.
