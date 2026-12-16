# ApiState – JSON view builder

## Purpose
Read-only projection of the engine into maps/lists for JSON.

## state(engine)
- servers (id, rack, zone, temp, cpu, mem, power, cap, downtime, status, health, workloads[])
- zones (cooling, failed, failedTicks, avg/max temp, cooling power, racks, servers)
- racks (power, limit 650, maxTemp, avgCpu, servers)
- totals: power, IT power, budget, avg/max temp, avg CPU, online/failed/rebooting,
  thermalStress = min(100, ½·stress(avg) + ½·stress(max)) with stress(t) = (t−22)/(85−22)·100 clamped,
  PUE = total / IT power, active / critical incidents
- last 80 events; tick, state, tickMs, autoEvents, eventGap, seed, policy version/count, limits
- backend: stage timings, agents, policy stats, history arrays, rejection reasons, concept counters, concurrency counters

## policy(engine), parseResult(r, applied, engine)
Script text, version, AST (AstJson), diagnostics.
