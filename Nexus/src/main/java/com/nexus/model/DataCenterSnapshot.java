package com.nexus.model;

import java.util.List;
import java.util.Optional;

/**
 * Immutable, internally consistent picture of the whole data center at one tick.
 * Agents and the policy engine only ever read snapshots, never the live ADT, which is the
 * main shared-memory safety argument of the design: a snapshot cannot change after creation.
 *
 * @param tick            simulation tick of the snapshot
 * @param servers         server telemetry (unmodifiable copy)
 * @param zones           zone telemetry (unmodifiable copy)
 * @param racks           rack telemetry (unmodifiable copy)
 * @param totalPowerWatts servers + cooling power
 */
public record DataCenterSnapshot(long tick, List<TelemetryRecord> servers, List<ZoneTelemetry> zones,
                                 List<RackTelemetry> racks, double totalPowerWatts) {
    /** @throws NullPointerException if a list is null */
    public DataCenterSnapshot {
        servers = List.copyOf(servers);
        zones = List.copyOf(zones);
        racks = List.copyOf(racks);
    }

    /** @return the server with this id, if present */
    public Optional<TelemetryRecord> server(String id) {
        return servers.stream().filter(s -> s.serverId().equals(id)).findFirst();
    }

    /** @return the zone with this id, if present */
    public Optional<ZoneTelemetry> zone(String id) {
        return zones.stream().filter(z -> z.zoneId().equals(id)).findFirst();
    }

    /** @return the rack with this id, if present */
    public Optional<RackTelemetry> rack(String id) {
        return racks.stream().filter(r -> r.rackId().equals(id)).findFirst();
    }

    /** @return mean temperature of ONLINE servers, or ambient if none are online */
    public double avgTemp() {
        return servers.stream().filter(s -> s.status() == ServerStatus.ONLINE)
                .mapToDouble(TelemetryRecord::temperature).average().orElse(Thresholds.AMBIENT_C);
    }

    /** @return hottest server temperature (ambient if there are no servers) */
    public double maxTemp() {
        return servers.stream().mapToDouble(TelemetryRecord::temperature).max().orElse(Thresholds.AMBIENT_C);
    }

    /** @return mean CPU utilization of ONLINE servers, 0 if none */
    public double avgCpu() {
        return servers.stream().filter(s -> s.status() == ServerStatus.ONLINE)
                .mapToDouble(TelemetryRecord::cpu).average().orElse(0);
    }

    /** @return number of servers with the given status */
    public long count(ServerStatus status) {
        return servers.stream().filter(s -> s.status() == status).count();
    }
}
