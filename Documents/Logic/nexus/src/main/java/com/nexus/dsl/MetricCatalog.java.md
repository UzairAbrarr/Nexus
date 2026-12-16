# MetricCatalog – valid metrics per scope

## Purpose
Single source of truth for which metrics each scope supports and whether they are textual.

| Scope | Metrics (text metrics marked *) |
|---|---|
| server | temp, cpu, mem, power, cap, downtime, workloads, status* |
| zone | temp, maxtemp, cooling, power, load, downtime, status* |
| rack | temp, maxtemp, cpu, power, failed |
| datacenter | temp, maxtemp, cpu, power, failed, online |

Operations: `isValid(scope, metric)`, `isText(scope, metric)`, `metrics(scope)` (unmodifiable).
Must stay consistent with the entity maps built in `PolicyEngine`.
