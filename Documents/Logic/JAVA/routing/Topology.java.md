# Topology – immutable network ADT

## Purpose
Graph of which servers can reach which in one network hop, with hop cost. Used by the recursive router.

## Representation / AF / RI
- `Map<String, List<Edge>> adj` (unmodifiable, built once); `record Edge(String to, double cost)`.
- AF: adj maps each server to its one-hop neighbours with cost (same rack = 1, linked racks = 2).
- RI: symmetric (a→b iff b→a, same cost); no self loops; cost ≥ 1; every edge target is a node.

## Factory
```
of(serverToRack, rackLinks, sameRackCost, crossRackCost):
    require costs >= 1
    for each pair (a, b), a != b:
        same rack           -> edge cost sameRackCost
        racks linked        -> edge cost crossRackCost
    return new Topology(copy into unmodifiable lists)   // constructor asserts checkRep
```
Rack links: R1–R2, R2–R3, R1–R4, R2–R4, R2–R5, R3–R5, R4–R5.

## Queries
`neighbors(node)` (empty list if unknown), `nodes()`.

## Concepts
Immutable ADT, RI (cost ≥ 1 is used in the router's termination proof). **Tests:** `TopologyRouterTest.topologyInvariant`.
