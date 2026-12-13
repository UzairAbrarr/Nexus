# TopologyRouter – recursive backtracking search

## Purpose
Find the best eligible migration target reachable from a source server within a cost budget.

## Contract
```
findBestRoute(topology, source, maxCost, eligible, score) : Optional<Route>
requires maxCost >= 0 (else IllegalArgumentException), non-null args
returns  the eligible node != source minimising score(node) + 3*cost, reachable with cost <= maxCost; empty if none
```

## Algorithm
```
findBestRoute:
    best = none; path = [source]; onPath = {source}
    explore(source, cost = 0, depth = 0)
    return best

explore(node, cost, depth):
    if cost > maxCost: return                              // BASE CASE 1: budget exhausted
    if node != source and eligible(node):                  // BASE CASE 2: goal reached
        total = score(node) + 3*cost
        if total < best.total: best = Route(copy(path), node, cost, score)
        return                                             // never expand past an eligible node
    for edge in neighbors(node):                           // RECURSIVE CASE
        if edge.to in onPath: continue                     // no cycles on the current path
        push edge.to; explore(edge.to, cost + edge.cost, depth + 1); pop   // backtrack
```

## Termination proof
1. A path never repeats a node (onPath) ⇒ depth ≤ |V|.
2. Every edge costs ≥ 1 (Topology RI) ⇒ cost grows by ≥ 1 per level; calls with cost > maxCost return at once ⇒ depth ≤ ⌊maxCost⌋ + 1.
3. Finite branching per node ⇒ finite number of calls. Backtracking restores state so sibling branches are independent.

## Statistics
Atomic counters: searches, recursive calls, max depth (shown in the Backend tab).

## Concepts
Recursion with base cases and termination guarantee. **Tests:** `TopologyRouterTest` (9 partitions).
