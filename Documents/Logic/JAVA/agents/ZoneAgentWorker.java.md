# ZoneAgentWorker – per-zone evaluation task

## Purpose
`Callable<List<ActionRequest>>` that runs the PolicyEngine for one zone on a pool thread.

## Logic
```
ZoneAgentWorker(program, snapshot, zoneId, includeGlobal, stats)   // all immutable except thread-safe stats
call(): return PolicyEngine.evaluate(program, snapshot, zoneId, includeGlobal, stats)
```
Three workers per tick (A, B, C); worker A also evaluates datacenter-scope policies.
**Tests:** `PolicyEngineTest.parallelEqualsSequential`.
