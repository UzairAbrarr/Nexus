# EventInjector – seeded fault generator

## Purpose
Generate abnormal events randomly (repeatable from a seed) or on request, at a human-readable pace.

## State
`DataCenter dc; Random rng (seed ^ 0x5DEECE66D); probabilityPerTick; volatile minGapTicks; ticksSinceLast`

## Logic
```
maybeInject():
    ticksSinceLast++
    if ticksSinceLast < minGapTicks: return []          // minimum gap (default 10 ticks = 10 s at 1x)
    if rng >= probability: return []
    type = SPIKE 32% | SURGE 32% | COOLING_FAILURE 16% | SERVER_FAILURE 20%
    if cooling failure but one zone already failed -> SPIKE
    if server failure but >= 2 servers failed      -> SURGE
    msg = inject(type, random target); ticksSinceLast = 0; return [WARN note]

inject(type, target):
    SPIKE          -> dc.injectSpike(id, 42..58 °C)
    SURGE          -> dc.injectSurge(id, 45..65 % cpu, 14..23 ticks)
    SERVER_FAILURE -> dc.failServer(id)
    COOLING_FAILURE-> dc.failCooling(zone, 28..43 ticks)    (random healthy zone if no target)
reseed(seed): new rng, ticksSinceLast = 0
setMinGapTicks(t): require t >= 0 ; markInjected(): ticksSinceLast = 0
```

## Concepts
Determinism for repeatable tests; pacing for usability (see BUG-03). **Tests:** injectorDeterministic, injectorRespectsGap, injectorNoGap, injectorNegativeGap.
