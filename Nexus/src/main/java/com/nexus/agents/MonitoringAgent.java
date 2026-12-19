package com.nexus.agents;

import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.EventLevel;
import com.nexus.model.EventLog;
import com.nexus.model.HealthLevel;
import com.nexus.model.ServerStatus;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.ZoneTelemetry;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Observes telemetry, detects state transitions (normal &harr; warning &harr; critical &harr; offline, cooling failures) and
 * publishes them on the bus. It is also the single place where alerts become audit-log entries ({@link #consume}).
 */
public final class MonitoringAgent extends Agent implements Observer {
    private final Map<String, HealthLevel> lastHealth = new ConcurrentHashMap<>();
    private final Map<String, Boolean> lastCoolingFailed = new ConcurrentHashMap<>();

    /** @param controller shared action controller */
    public MonitoringAgent(ActionController controller) { super(AgentType.MONITORING, controller); }

    @Override
    public List<ActionRequest> observe(DataCenterSnapshot snap, EventBus bus) {
        long t = snap.tick();
        for (TelemetryRecord s : snap.servers()) {
            HealthLevel now = s.health();
            HealthLevel old = lastHealth.put(s.serverId(), now);
            if (old == null) old = HealthLevel.NORMAL;
            if (now == old) continue;
            String id = s.serverId();
            long temp = Math.round(s.temperature());
            switch (now) {
                case WARNING -> {
                    if (old == HealthLevel.NORMAL)
                        bus.publish(new BusMessage(t, "THERMAL_WARNING", EventLevel.WARN, id, s.zoneId(), id + " running hot: " + temp + "°C"));
                }
                case CRITICAL -> bus.publish(new BusMessage(t, "THERMAL_CRITICAL", EventLevel.CRITICAL, id, s.zoneId(), id + " CRITICAL: " + temp + "°C"));
                case OFFLINE -> {
                    if (s.status() == ServerStatus.FAILED)
                        bus.publish(new BusMessage(t, "SERVER_OFFLINE", EventLevel.CRITICAL, id, s.zoneId(), id + " went offline (failed)"));
                }
                case NORMAL -> bus.publish(new BusMessage(t, "SERVER_RECOVERED", EventLevel.INFO, id, s.zoneId(),
                        old == HealthLevel.OFFLINE ? id + " is back online" : id + " temperature back to normal (" + temp + "°C)"));
            }
        }
        for (ZoneTelemetry z : snap.zones()) {
            Boolean old = lastCoolingFailed.put(z.zoneId(), z.coolingFailed());
            boolean was = old != null && old;
            if (z.coolingFailed() && !was)
                bus.publish(new BusMessage(t, "COOLING_FAILURE", EventLevel.CRITICAL, z.zoneId(), z.zoneId(), z.name() + " cooling unit FAILED"));
            else if (!z.coolingFailed() && was)
                bus.publish(new BusMessage(t, "COOLING_RESTORED", EventLevel.INFO, z.zoneId(), z.zoneId(), z.name() + " cooling unit restored"));
        }
        return List.of();
    }

    /**
     * Turns bus messages into audit-log alerts.
     *
     * @param messages messages drained from the bus
     * @param log      audit log
     */
    public void consume(List<BusMessage> messages, EventLog log) {
        for (BusMessage m : messages) {
            log.append(m.tick(), m.level(), type.displayName(), m.subject(), m.text());
        }
    }
}
