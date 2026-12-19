package com.nexus.routing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Recursive search over a {@link Topology} used by the workload agent to find the best migration target.
 *
 * <h2>Algorithm</h2>
 * {@code explore(node, path, cost)} is a depth-first backtracking recursion.
 * <ul>
 *   <li><b>Base case 1 (budget):</b> if {@code cost > maxCost}, return.</li>
 *   <li><b>Base case 2 (goal):</b> if {@code node} is not the source and is eligible, record it as a candidate
 *       (keeping the one with the lowest {@code score + 3*cost}) and return -- we never expand past an eligible node.</li>
 *   <li><b>Recursive case:</b> for every neighbour not already on the current path, recurse with
 *       {@code cost + edge.cost}.</li>
 * </ul>
 *
 * <h2>Termination proof</h2>
 * The current path never contains a repeated node (the {@code onPath} set), so its length is at most |V|.
 * Additionally every edge costs at least 1 (class invariant of {@link Topology}), so each recursive call
 * increases {@code cost} by at least 1 and calls with {@code cost > maxCost} return immediately. The recursion depth is
 * therefore bounded by {@code min(|V|, floor(maxCost) + 1)}, and since each node has finitely many neighbours the
 * total number of calls is finite. Backtracking removes the node from {@code onPath} on return, so sibling branches
 * are explored independently.
 */
public final class TopologyRouter {
    private TopologyRouter() { }

    private static final AtomicLong SEARCHES = new AtomicLong();
    private static final AtomicLong CALLS = new AtomicLong();
    private static final AtomicInteger MAX_DEPTH = new AtomicInteger();

    /** Counters for the dashboard: {searches, recursive calls, deepest recursion seen}. */
    public static long[] stats() {
        return new long[]{SEARCHES.get(), CALLS.get(), MAX_DEPTH.get()};
    }

    private static final class Best {
        Route route;
        double total = Double.POSITIVE_INFINITY;
    }

    /**
     * Finds the eligible server with the best combined (score + 3*cost) reachable from {@code source}.
     *
     * @param topology non-null topology
     * @param source   start node; need not be eligible and is never returned as a target
     * @param maxCost  maximum total path cost, &gt;= 0
     * @param eligible predicate deciding whether a node is an acceptable target, non-null
     * @param score    lower is better, non-null
     * @return the best route or empty if no eligible node is reachable within budget
     * @throws IllegalArgumentException if maxCost &lt; 0
     */
    public static Optional<Route> findBestRoute(Topology topology, String source, double maxCost,
                                                Predicate<String> eligible, ToDoubleFunction<String> score) {
        if (maxCost < 0) throw new IllegalArgumentException("maxCost < 0");
        SEARCHES.incrementAndGet();
        Best best = new Best();
        List<String> path = new ArrayList<>();
        Set<String> onPath = new HashSet<>();
        path.add(source);
        onPath.add(source);
        explore(topology, source, source, path, onPath, 0.0, maxCost, eligible, score, best, 0);
        return Optional.ofNullable(best.route);
    }

    private static void explore(Topology t, String source, String node, List<String> path, Set<String> onPath,
                                double cost, double maxCost, Predicate<String> eligible,
                                ToDoubleFunction<String> score, Best best, int depth) {
        CALLS.incrementAndGet();
        MAX_DEPTH.accumulateAndGet(depth, Math::max);
        if (cost > maxCost) return;                                   // base case 1: budget exhausted
        if (!node.equals(source) && eligible.test(node)) {            // base case 2: goal reached
            double s = score.applyAsDouble(node);
            double total = s + 3.0 * cost;
            if (total < best.total) {
                best.total = total;
                best.route = new Route(path, node, cost, s);
            }
            return;
        }
        for (Topology.Edge e : t.neighbors(node)) {                   // recursive case
            if (onPath.contains(e.to())) continue;
            path.add(e.to());
            onPath.add(e.to());
            explore(t, source, e.to(), path, onPath, cost + e.cost(), maxCost, eligible, score, best, depth + 1);
            onPath.remove(e.to());                                    // backtrack
            path.remove(path.size() - 1);
        }
    }
}
