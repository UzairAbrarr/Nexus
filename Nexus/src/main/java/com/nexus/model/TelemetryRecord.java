package com.nexus.model;

import java.util.Objects;

/**
 * Immutable telemetry sample of one server at one simulation tick.
 * All fields are primitives or immutable objects, so no defensive copying is required
 * and instances can be shared freely between agent threads.
 *
 * @param tick          simulation tick, &gt;= 0
 * @param serverId      server id, non-blank
 * @param rackId        rack id, non-blank
 * @param zoneId        cooling zone id, non-blank
 * @param temperature   Celsius, -50..200
 * @param cpu           CPU utilization percent, 0..100
 * @param memory        memory utilization percent, 0..100
 * @param powerWatts    electrical power draw, &gt;= 0
 * @param workloadCount number of workloads currently assigned, &gt;= 0
 * @param throttleCap   CPU cap in percent, 0..100 (100 = not throttled)
 * @param downtime      consecutive ticks spent FAILED (0 when not failed), &gt;= 0
 * @param status        lifecycle status, non-null
 */
public record TelemetryRecord(long tick, String serverId, String rackId, String zoneId,
                              double temperature, double cpu, double memory, double powerWatts,
                              int workloadCount, double throttleCap, int downtime, ServerStatus status) {
    /**
     * Canonical constructor enforcing the value ranges documented on the record components.
     *
     * @throws NullPointerException     if a reference argument is null
     * @throws IllegalArgumentException if any numeric argument is outside its documented range
     */
    public TelemetryRecord {
        Objects.requireNonNull(serverId, "serverId");
        Objects.requireNonNull(rackId, "rackId");
        Objects.requireNonNull(zoneId, "zoneId");
        Objects.requireNonNull(status, "status");
        if (tick < 0) throw new IllegalArgumentException("tick < 0");
        if (serverId.isBlank() || rackId.isBlank() || zoneId.isBlank()) throw new IllegalArgumentException("blank id");
        if (!(temperature >= -50 && temperature <= 200)) throw new IllegalArgumentException("temperature out of range: " + temperature);
        if (!(cpu >= 0 && cpu <= 100)) throw new IllegalArgumentException("cpu out of range: " + cpu);
        if (!(memory >= 0 && memory <= 100)) throw new IllegalArgumentException("memory out of range: " + memory);
        if (!(powerWatts >= 0)) throw new IllegalArgumentException("power < 0: " + powerWatts);
        if (workloadCount < 0) throw new IllegalArgumentException("workloadCount < 0");
        if (!(throttleCap >= 0 && throttleCap <= 100)) throw new IllegalArgumentException("throttleCap out of range: " + throttleCap);
        if (downtime < 0) throw new IllegalArgumentException("downtime < 0");
    }

    /** @return derived health classification of this sample */
    public HealthLevel health() {
        return HealthLevel.classify(status, temperature);
    }
}
