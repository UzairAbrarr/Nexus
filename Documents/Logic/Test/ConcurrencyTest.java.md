# ConcurrencyTest – thread safety (5)

```
noLostUpdates:   6 threads x 10 x adjustCooling(+1) from a known level -> exactly +60
stress:          threads migrate, change cooling, throttle concurrently -> RI holds, 30 workloads total
atomicVisibility: reader threads take snapshots during migrations -> always exactly 30 workloads
eventLogConcurrent: concurrent append -> unique, strictly increasing seq
busConcurrent:   concurrent publish -> drained count == published count
```
Run with assertions so every operation also checks the RI.
