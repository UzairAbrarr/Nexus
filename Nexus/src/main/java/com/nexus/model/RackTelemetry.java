package com.nexus.model;

import java.util.List;
import java.util.Objects;

/**
 * Immutable telemetry of one rack.
 *
 * @param rackId     rack id
 * @param zoneId     the single cooling zone serving this rack
 * @param powerWatts summed server power
 * @param maxTemp    hottest server in the rack
 * @param avgCpu     mean CPU utilization of the rack's servers
 * @param serverIds  servers in the rack (unmodifiable copy)
 */
public record RackTelemetry(String rackId, String zoneId, double powerWatts, double maxTemp, double avgCpu, List<String> serverIds) {
    /** @throws NullPointerException if a reference argument is null */
    public RackTelemetry {
        Objects.requireNonNull(rackId); Objects.requireNonNull(zoneId);
        serverIds = List.copyOf(serverIds);
    }
}
