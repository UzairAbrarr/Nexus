package com.nexus;

import com.nexus.routing.Route;
import com.nexus.routing.Topology;
import com.nexus.routing.TopologyRouter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests of the recursive search: base cases, termination on cyclic graphs, optimality and budget handling. */
class TopologyRouterTest {

    /** Racks r1-r2-r3 in a line (r1-r3 not linked); two servers in each rack. */
    private static Topology line() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("a1", "r1"); m.put("a2", "r1"); m.put("b1", "r2"); m.put("b2", "r2"); m.put("c1", "r3"); m.put("c2", "r3");
        return Topology.of(m, List.of(new String[]{"r1", "r2"}, new String[]{"r2", "r3"}), 1.0, 2.0);
    }

    @Test
    @DisplayName("base case: no eligible node anywhere -> empty")
    void noneEligible() {
        assertTrue(TopologyRouter.findBestRoute(line(), "a1", 10, id -> false, id -> 0).isEmpty());
    }

    @Test
    @DisplayName("base case: budget 0 allows no hops at all")
    void zeroBudget() {
        assertTrue(TopologyRouter.findBestRoute(line(), "a1", 0, id -> true, id -> 0).isEmpty());
    }

    @Test
    @DisplayName("base case: the source itself is never returned")
    void neverSource() {
        Optional<Route> r = TopologyRouter.findBestRoute(line(), "a1", 10, id -> true, id -> 0);
        assertTrue(r.isPresent());
        assertFalse(r.get().target().equals("a1"));
    }

    @Test
    @DisplayName("prefers the cheaper route when scores are equal (same-rack neighbour, cost 1)")
    void prefersNear() {
        Route r = TopologyRouter.findBestRoute(line(), "a1", 10, id -> true, id -> 0).orElseThrow();
        assertEquals("a2", r.target());
        assertEquals(1.0, r.cost(), 1e-9);
        assertEquals(List.of("a1", "a2"), r.path());
    }

    @Test
    @DisplayName("a much better score can outweigh distance")
    void scoreOutweighsDistance() {
        Route r = TopologyRouter.findBestRoute(line(), "a1", 10, id -> true, id -> id.equals("b1") ? 0 : 50).orElseThrow();
        assertEquals("b1", r.target());
        assertEquals(2.0, r.cost(), 1e-9);
    }

    @Test
    @DisplayName("multi-hop route across racks respects the budget")
    void multiHop() {
        Route far = TopologyRouter.findBestRoute(line(), "a1", 10, id -> id.startsWith("c"), id -> 0).orElseThrow();
        assertEquals(4.0, far.cost(), 1e-9);                       // a1 -> b? (2) -> c? (2)
        assertEquals(3, far.path().size());
        assertTrue(TopologyRouter.findBestRoute(line(), "a1", 3.9, id -> id.startsWith("c"), id -> 0).isEmpty());
    }

    @Test
    @DisplayName("terminates on cyclic graphs (fully connected) and visits no node twice on a path")
    void cyclesTerminate() {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < 6; i++) m.put("s" + i, "r" + (i % 3));
        Topology full = Topology.of(m, List.of(new String[]{"r0", "r1"}, new String[]{"r1", "r2"}, new String[]{"r0", "r2"}), 1.0, 1.0);
        Optional<Route> r = TopologyRouter.findBestRoute(full, "s0", 6, id -> id.equals("s5"), id -> 0);
        assertTrue(r.isPresent());
        assertEquals(r.get().path().size(), Set.copyOf(r.get().path()).size());
    }

    @Test
    @DisplayName("negative budget is a precondition violation")
    void negativeBudget() {
        assertThrows(IllegalArgumentException.class, () -> TopologyRouter.findBestRoute(line(), "a1", -1, id -> true, id -> 0));
    }

    @Test
    @DisplayName("topology invariants: symmetric edges, costs >= 1")
    void topologyInvariant() {
        Topology t = line();
        for (String n : t.nodes()) {
            for (Topology.Edge e : t.neighbors(n)) {
                assertTrue(e.cost() >= 1);
                assertTrue(t.neighbors(e.to()).stream().anyMatch(b -> b.to().equals(n) && b.cost() == e.cost()));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> Topology.of(new LinkedHashMap<>(), List.of(), 0.5, 1));
        assertThrows(UnsupportedOperationException.class, () -> t.nodes().clear());
    }
}
