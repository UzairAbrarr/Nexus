package com.nexus.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable network topology between servers -- an abstract data type used by the recursive router.
 *
 * <p><b>AF:</b> adj maps each server id to the servers it can reach in one network hop, with the hop cost.
 * Servers in the same rack are cheap neighbours; servers in racks joined by an uplink are more expensive.</p>
 * <p><b>RI:</b> adjacency is symmetric (a-&gt;b iff b-&gt;a with equal cost); no self loops; every edge cost &gt;= 1;
 * every edge target is itself a node.</p>
 * <p><b>Rep exposure:</b> all collections are copied into unmodifiable form during construction and never leaked mutably.</p>
 */
public final class Topology {
    /** One directed edge of the adjacency list. */
    public record Edge(String to, double cost) { }

    private final Map<String, List<Edge>> adj;

    private Topology(Map<String, List<Edge>> adj) {
        Map<String, List<Edge>> copy = new LinkedHashMap<>();
        adj.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        this.adj = Collections.unmodifiableMap(copy);
        assert checkRep();
    }

    private boolean checkRep() {
        for (var entry : adj.entrySet()) {
            for (Edge e : entry.getValue()) {
                if (e.to().equals(entry.getKey())) throw new AssertionError("RI: self loop");
                if (e.cost() < 1.0) throw new AssertionError("RI: edge cost < 1");
                List<Edge> back = adj.get(e.to());
                if (back == null) throw new AssertionError("RI: dangling edge");
                boolean symmetric = back.stream().anyMatch(b -> b.to().equals(entry.getKey()) && b.cost() == e.cost());
                if (!symmetric) throw new AssertionError("RI: asymmetric edge");
            }
        }
        return true;
    }

    /**
     * Builds a topology from rack membership and rack-to-rack uplinks.
     *
     * @param serverToRack  server id to rack id (iteration order is preserved), non-null
     * @param rackLinks     pairs {rackA, rackB} of racks joined by an uplink, non-null
     * @param sameRackCost  cost of a hop inside a rack, &gt;= 1
     * @param crossRackCost cost of a hop across an uplink, &gt;= 1
     * @return the immutable topology
     * @throws IllegalArgumentException if a cost is &lt; 1
     */
    public static Topology of(Map<String, String> serverToRack, List<String[]> rackLinks, double sameRackCost, double crossRackCost) {
        if (sameRackCost < 1 || crossRackCost < 1) throw new IllegalArgumentException("edge cost must be >= 1");
        Map<String, List<Edge>> adj = new LinkedHashMap<>();
        serverToRack.keySet().forEach(s -> adj.put(s, new ArrayList<>()));
        for (var a : serverToRack.entrySet()) {
            for (var b : serverToRack.entrySet()) {
                if (a.getKey().equals(b.getKey())) continue;
                if (a.getValue().equals(b.getValue())) {
                    adj.get(a.getKey()).add(new Edge(b.getKey(), sameRackCost));
                } else if (linked(rackLinks, a.getValue(), b.getValue())) {
                    adj.get(a.getKey()).add(new Edge(b.getKey(), crossRackCost));
                }
            }
        }
        return new Topology(adj);
    }

    private static boolean linked(List<String[]> links, String r1, String r2) {
        for (String[] l : links) {
            if ((l[0].equals(r1) && l[1].equals(r2)) || (l[0].equals(r2) && l[1].equals(r1))) return true;
        }
        return false;
    }

    /**
     * @param node server id
     * @return unmodifiable list of outgoing edges; empty if the node is unknown
     */
    public List<Edge> neighbors(String node) {
        return adj.getOrDefault(node, List.of());
    }

    /** @return unmodifiable set of all node ids */
    public Set<String> nodes() {
        return adj.keySet();
    }
}
