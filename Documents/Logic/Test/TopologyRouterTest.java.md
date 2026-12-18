# TopologyRouterTest – recursion (9)

- Base case: no eligible node → empty.
- Base case: budget 0 → no hop.
- Base case: source never returned.
- Equal scores → cheaper (same-rack) route.
- Much better score outweighs distance.
- Multi-hop route across racks within budget.
- Fully connected cyclic graph terminates, no node repeated on a path.
- Negative budget → IllegalArgumentException.
- Topology RI: symmetric, cost ≥ 1.
