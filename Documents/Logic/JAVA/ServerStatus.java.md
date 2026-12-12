# ServerStatus (enum)

**File:** `src/main/java/com/model/ServerStatus.java.md`

## Purpose
Lifecycle of a server.

## Values
- `ONLINE`
- `REBOOTING`
- `FAILED`

Transitions: see state machine in Document 05.

## Used by
DataCenter, TelemetryRecord, policies (`status == FAILED`).
