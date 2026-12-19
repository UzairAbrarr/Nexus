package com.nexus.model;

import java.util.Objects;

/**
 * Immutable view of a workload (a unit of compute demand) assigned to a server.
 *
 * @param id        unique workload id, non-blank
 * @param name      display name, non-blank
 * @param cpuDemand CPU demand in percent of one server, 0..100
 * @param memDemand memory demand in percent of one server, 0..100
 * @param burst     true if this is a temporary burst workload created by a surge event
 */
public record Workload(String id, String name, double cpuDemand, double memDemand, boolean burst) {
    /**
     * Canonical constructor.
     *
     * @throws NullPointerException     if id or name is null
     * @throws IllegalArgumentException if id/name is blank or a demand is outside 0..100
     */
    public Workload {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        if (id.isBlank() || name.isBlank()) throw new IllegalArgumentException("id and name must be non-blank");
        if (!(cpuDemand >= 0 && cpuDemand <= 100)) throw new IllegalArgumentException("cpuDemand out of range: " + cpuDemand);
        if (!(memDemand >= 0 && memDemand <= 100)) throw new IllegalArgumentException("memDemand out of range: " + memDemand);
    }
}
