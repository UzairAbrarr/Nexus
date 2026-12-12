# DataCenter – central ADT

**Kind:** mutable abstract data type, thread-safe (monitor with ReentrantReadWriteLock)

## Purpose
The simulated data center: racks, servers, cooling zones and workloads plus physics. The **only** object whose state
can change, and only through validated operations.

## Representation (private)
```
Map<String, ServerNode> servers   // S01..S10 (LinkedHashMap keeps order)
Map<String, ZoneNode>   zones     // A, B, C
Map<String, RackNode>   racks     // R1..R5
Topology topology; long tick; Random rng; ReentrantReadWriteLock lock
ServerNode   {id, rackId, zoneId, status, temp, cpu, mem, power, throttle=100, downtime, rebootLeft, lastMigrateTick, workloads}
ZoneNode     {id, name, cooling=45, failed, failedTicks, failureLeft, rackIds, serverIds}
RackNode     {id, zoneId, serverIds}
WorkloadNode {id, name, cpu, mem, burst, burstLeft}
```

## Abstraction function
AF = a data center where each ServerNode is a server in rack `rackId`, cooled by zone `zoneId`, running exactly its
workloads at temperature `temp`; each ZoneNode is a cooling unit with output `cooling` %, out of service iff `failed`;
the clock reads `tick`.

## Representation invariant
RI1 maps non-empty, key == id · RI2 rack/zone references exist and agree · RI3 rack/zone member lists consistent ·
RI4 temp ∈ [-50,200], cpu/mem ∈ [0,100], throttle ∈ [20,100], power ≥ 0 · RI5 FAILED/REBOOTING ⇒ cpu == 0 ·
RI6 every workload on exactly one server · RI7 cooling ∈ [10,100], failedTicks == 0 when healthy · RI8 tick ≥ 0.

```
private boolean checkRep():
    count call
    check RI1..RI8, throw AssertionError("RIx: detail") on the first violation
    return true
```
Called as `assert checkRep()` at the start and end of every public operation.

## Construction
```
build(seed):
    zones A,B,C ; racks R1..R5 with zones [A,B,C,A,B]
    servers S01..S10, two per rack; 3 workloads each (W01..W30, cpu 10-17 %, mem 8-14 %)
    topology = Topology.of(serverToRack, RACK_LINKS, sameRack=1, crossRack=2)
    initial cpu = demand, power = 80 + 3.4*cpu, temp = 22 + 0.55*cpu - 0.28*45
```

## Physics – advance()
```
writeLock; assert checkRep
tick++
for each failed zone: failedTicks++; if --failureLeft <= 0: repaired, cooling = max(cooling, 50)
for each server s in zone z:
    coolEff = z.failed ? 0 : z.cooling
    drift normal workloads (gaussian), expire bursts
    ONLINE:    cpu = min(demand, throttle); power = 80 + 3.4*cpu
               target = 22 + 0.55*cpu - 0.28*coolEff + (z.failed ? 24 : 0)
               temp += (target - temp)*0.22 + noise
               if temp >= 98: FAILED (thermal trip), note CRITICAL
    REBOOTING: cpu 0, power 60, cool down; if --rebootLeft <= 0: ONLINE, throttle 100
    FAILED:    cpu 0, power 15, downtime++, cool down
assert checkRep; return unmodifiable notes
```

## Queries (read lock)
- `snapshot()` → new `DataCenterSnapshot` (TelemetryRecord per server, RackTelemetry, ZoneTelemetry, total power incl. cooling 20 + 8·cooling W).
- `workloadsOf(id)` → unmodifiable list of `Workload` records. `tick()`, `serverIds()`, `zoneIds()` (copies), `topology()` (immutable).

## Validated commands (write lock, contracts)
| Operation | Requires | Effect |
|---|---|---|
| setCooling(z, level) | z exists, 10 ≤ level ≤ 100, unit healthy | cooling = level |
| adjustCooling(z, d) | z exists, unit healthy | cooling = clamp(cooling + d, 10, 100) – atomic read-modify-write |
| setThrottle(s, cap) | 20 ≤ cap ≤ 100, s ONLINE | throttle = cap, cpu ≤ cap, return old |
| restartServer(s) | s FAILED, downtime ≥ 2 | REBOOTING, rebootLeft = 5 |
| restoreCooling(z) | unit failed | healthy, cooling ≥ 50 |
| migrateOne(s) | s exists | moves one workload atomically or returns rejection |
| injectSpike / injectSurge / failServer / failCooling | see Javadoc | environment faults |

## migrateOne (check-then-act inside one write lock)
```
reject if source REBOOTING, empty, or (ONLINE and tick - lastMigrateTick < 3)
for w in 3 largest workloads:
    route = TopologyRouter.findBestRoute(topology, source, 4,
              eligible = ONLINE && temp < 62 && demand + w.cpu <= 85 && rackPowerAfter <= 650,
              score    = 0.3*temp + 0.2*demand)
    if route: move w to route.target; set cooldown on both; assert checkRep; return moved
return rejected("no eligible target …")
```

## Concepts
ADT, AF, RI, checkRep, rep-exposure prevention (private nested nodes, copies), defensive contracts, shared-memory
concurrency (read/write lock), atomic check-then-act. **Tests:** `DataCenterTest`, `ConcurrencyTest`.
