package com.nexus.routing;

import java.util.List;

/**
 * Immutable result of a route search.
 *
 * @param path   server ids from the source (inclusive) to the target (inclusive), unmodifiable copy
 * @param target the chosen target server
 * @param cost   sum of edge costs along the path
 * @param score  the caller-supplied score of the target
 */
public record Route(List<String> path, String target, double cost, double score) {
    /** Defensive copy of the path. */
    public Route { path = List.copyOf(path); }
}
