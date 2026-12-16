# PolicyEngine – DSL execution engine

## Purpose
Interpret the AST against an immutable snapshot and produce `ActionRequest`s. Pure function of its inputs.

## Logic
```
evaluate(program, snap, zoneId, includeGlobal, stats):
    out = []; cache entities per scope
    for policy p in program:
        for entity e in entities(p.scope, snap, zoneId, includeGlobal):
            stats.eval(p)
            if test(p.condition, e):
                stats.match(p)
                for action a in p.actions: emit(p, a, e)      // applicability filter
    return out

test(expr, e):   // recursive over sealed Expr
    And -> test(l) && test(r) ; Or -> test(l) || test(r) ; Not -> !test(x)
    Compare -> numeric compare (EQ with 1e-9 tolerance) or case-insensitive status compare

entities:
    server     -> each server of the zone  {temp,cpu,mem,power,cap,downtime,workloads,status}
    zone       -> the zone                 {temp(avg),maxtemp,cooling,power,load,downtime,status OK|FAILED}
    rack       -> each rack of the zone    {temp,maxtemp,cpu,power,failed}
    datacenter -> once, only if includeGlobal {temp,maxtemp,cpu,power,failed,online}

emit (only if it would have an effect):
    increase/decrease/set cooling -> zone not failed and level can change
    migrate   -> server not rebooting and has workloads
    throttle  -> ONLINE and cap > N ; unthrottle -> ONLINE and cap < 100
    restart   -> zone scope: RESTART_COOLING if failed ; else RESTART_SERVER if FAILED
    alert     -> if stats.alertAllowed(policy|entity, tick)   // 8-tick rate limit, atomic
```

## Stats (thread-safe)
`ConcurrentHashMap<String, LongAdder>` for evals / matches / emitted; `lastAlert.compute(...)` for the rate limit.

## Concepts
DSL execution engine, code as data, recursion over AST, stateless ⇒ parallel-safe. **Tests:** `PolicyEngineTest`.
