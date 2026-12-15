# SimulationEngine – orchestration

## Purpose
Owns all components and runs the six-stage tick pipeline; lifecycle and operator entry points.

## State
DataCenter, EventLog(800), EventBus, ActionController, 5 agents, PolicyEngine.Stats, EventInjector(prob 0.25, gap 10),
thread pool (4), scheduler (1), `stepLock`, volatile state/tickMillis/autoEvents/policy, stage timings, history (180).

## step()  – synchronized(stepLock)
```
1 physics:    notes = dc.advance(); if autoEvents: notes += injector.maybeInject(); log notes
2 snapshot:   snap = dc.snapshot()
3 evaluate:   tasks = [ZoneAgentWorker(A, global), (B), (C), monitoring.observe, power.observe, recovery.observe]
              results = pool.invokeAll(tasks, 5 s)       // failed task -> WARN, continue
4 merge:      msgs = bus.drain(); monitoring.consume(msgs, log); requests += cooling.react(msgs, tick)
              merged = mergeAndResolve(requests)
5 dispatch:   latch = CountDownLatch(n); for r: agents[r.kind.owner].submit(Job(r, latch, sink)); latch.await(5 s)
6 feedback:   history.add(HistoryPoint(...)); record stage timings (EMA)
```

## mergeAndResolve
```
sort by priority desc; zonesRaised = zones with INCREASE/SET
for r: skip duplicates by key; if DECREASE and zone in zonesRaised -> reject "conflicting action suppressed"
```

## Control
start (scheduleWithFixedDelay tickSafe), pause/resume (flag), stop, setTickMillis (reschedule),
setAutoEvents, setEventGapTicks(0..600), reset (reinitialize, reseed, clear logs/stats, keep policies),
applyPolicy(text) (swap only if ok, version+1), inject(type, target) (+ markInjected), command(kind, target, amount)
(through ActionController with priority 1000, source "Operator"), close().

## Concepts
Concurrency (pool, scheduler, latch), message passing, conflict resolution, hot-swappable code as data.
**Tests:** `SimulationIntegrationTest`.
