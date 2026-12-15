# ActionController – safety layer

## Purpose
The only path to change the data center. Validates each request, commits it through a validated ADT operation, audits
the result and keeps rejection statistics.

## Logic
```
execute(r, agent):
    try switch r.kind:
        INCREASE/DECREASE_COOLING -> c = dc.adjustCooling(zone, ±amount); if !changed reject "cooling already at its limit"
        SET_COOLING               -> c = dc.setCooling(zone, amount);     if !changed reject
        MIGRATE                   -> m = dc.migrateOne(server); if !moved reject(m.reason)
        THROTTLE                  -> old = dc.setThrottle(server, amount); if old == amount reject "throttle unchanged"
        UNTHROTTLE                -> old = dc.setThrottle(server, 100);    if old == 100 reject "server not throttled"
        RESTART_SERVER            -> dc.restartServer(server)
        RESTART_COOLING           -> dc.restoreCooling(zone)
        ALERT                     -> approve (logged as WARN)
    catch IllegalState/IllegalArgument ex -> reject(ex.message)
approve: approved++; log ACTION; return outcome(true)
reject(r, agent, reason):
    rejected++; reasons[category(reason)]++
    log REJECTED at most once per 6 ticks per (kind, target, category)
category: maps message text to "migration cooldown", "safety limit violated", "cooling unit failed", …
```

## Thread safety
Atomic counters, `ConcurrentHashMap<String, LongAdder>`; state changes serialised by DataCenter's lock.
Validation + commit is atomic because the precondition check happens inside the ADT's write lock.

## Concepts
Defensive design, safety invariants, atomic check-then-act. **Tests:** `ActionControllerTest`.
