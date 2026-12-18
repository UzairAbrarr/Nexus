# SimulationIntegrationTest – end-to-end (14)

- Normal operation healthy; eco trims cooling.
- Cooling failure detected → failover by policy → recovery, no server lost.
- Server failure → evacuation → restart → back in service.
- Hot spot → migration + extra cooling, server survives.
- Invalid policy rejected, old policies active, simulation running.
- Conflict: raise beats lower, suppression audited.
- Operator commands validated like agent actions.
- Scheduler start / pause / resume; reset keeps policies.
- Injector deterministic per seed; **gap partitions** > 0 (≥ 10 ticks apart), = 0 (consecutive allowed), < 0 (rejected).
- 400-tick chaos run: RI never violated, ≥ 5 servers online, workloads conserved, > 20 approved actions.
