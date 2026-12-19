package com.nexus.model;

import java.util.List;
import java.util.Objects;

/**
 * Immutable telemetry of one cooling zone. Id lists are defensively copied on construction.
 *
 * @param zoneId            zone id
 * @param name              display name
 * @param coolingLevel      commanded cooling output in percent, 0..100
 * @param coolingFailed     true if the cooling unit is currently failed
 * @param failedTicks       consecutive ticks the cooling unit has been failed
 * @param avgTemp           average temperature of ONLINE servers in the zone (ambient if none)
 * @param maxTemp           maximum server temperature in the zone
 * @param coolingPowerWatts power drawn by the cooling unit
 * @param rackIds           racks served by the zone (unmodifiable copy)
 * @param serverIds         servers in the zone (unmodifiable copy)
 */
public record ZoneTelemetry(String zoneId, String name, double coolingLevel, boolean coolingFailed, int failedTicks,
                            double avgTemp, double maxTemp, double coolingPowerWatts,
                            List<String> rackIds, List<String> serverIds) {
    /**
     * @throws NullPointerException     if any reference argument (or list element) is null
     * @throws IllegalArgumentException if coolingLevel is outside 0..100
     */
    public ZoneTelemetry {
        Objects.requireNonNull(zoneId); Objects.requireNonNull(name);
        if (!(coolingLevel >= 0 && coolingLevel <= 100)) throw new IllegalArgumentException("coolingLevel out of range");
        rackIds = List.copyOf(rackIds);
        serverIds = List.copyOf(serverIds);
    }
}
