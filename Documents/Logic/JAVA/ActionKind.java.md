# ActionKind (enum)

**File:** `src/main/java/com/model/ActionKind.java.md`

## Purpose
Kinds of control actions; each has exactly one owner agent.

## Values
- `INCREASE_COOLING, DECREASE_COOLING, SET_COOLING → COOLING`
- `MIGRATE → WORKLOAD`
- `THROTTLE, UNTHROTTLE → POWER`
- `RESTART_SERVER, RESTART_COOLING → RECOVERY`
- `ALERT → MONITORING`

`owner()` returns the AgentType; the engine dispatches each request to `agents.get(kind.owner())`.

## Used by
PolicyEngine, SimulationEngine.dispatch, ActionController.
