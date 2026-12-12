# HealthLevel (enum)

**File:** `src/main/java/com/model/HealthLevel.java.md`

## Purpose
Derived health used by monitoring and the UI.

## Values
- `NORMAL`
- `WARNING`
- `CRITICAL`
- `OFFLINE`

## classify(status, temp)
```
if status != ONLINE: OFFLINE
else if temp >= 85: CRITICAL
else if temp >= 70: WARNING
else NORMAL
```

## Used by
TelemetryRecord.health(), MonitoringAgent, ApiState.
