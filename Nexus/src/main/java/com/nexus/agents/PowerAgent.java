package com.nexus.agents;

import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.EventLevel;
import com.nexus.model.RackTelemetry;
import com.nexus.model.Thresholds;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks rack and data-center power against their limits and publishes limit violations. The corrective throttling
 * itself is expressed as DSL policies and executed (validated) by this agent when it receives THROTTLE / UNTHROTTLE requests.
 */
public final class PowerAgent extends Agent implements Observer {
    private final Map<String, Boolean> rackOver = new ConcurrentHashMap<>();
    private volatile boolean dcOver;

    /** @param controller shared action controller */
    public PowerAgent(ActionController controller) { super(AgentType.POWER, controller); }

    @Override
    public List<ActionRequest> observe(DataCenterSnapshot snap, EventBus bus) {
        long t = snap.tick();
        for (RackTelemetry r : snap.racks()) {
            boolean was = rackOver.getOrDefault(r.rackId(), false);
            boolean over = was ? r.powerWatts() > Thresholds.RACK_POWER_LIMIT_W * 0.92 : r.powerWatts() > Thresholds.RACK_POWER_LIMIT_W;
            rackOver.put(r.rackId(), over);
            if (over && !was)
                bus.publish(new BusMessage(t, "RACK_POWER", EventLevel.WARN, r.rackId(), r.zoneId(),
                        "Rack " + r.rackId() + " draws " + Math.round(r.powerWatts()) + " W (limit " + Math.round(Thresholds.RACK_POWER_LIMIT_W) + " W)"));
            else if (!over && was)
                bus.publish(new BusMessage(t, "RACK_POWER_OK", EventLevel.INFO, r.rackId(), r.zoneId(), "Rack " + r.rackId() + " power back within limit"));
        }
        boolean over = snap.totalPowerWatts() > Thresholds.DC_POWER_BUDGET_W;
        if (over != dcOver) {
            dcOver = over;
            bus.publish(new BusMessage(t, over ? "DC_POWER" : "DC_POWER_OK", over ? EventLevel.WARN : EventLevel.INFO, "DC", "",
                    over ? "Data center draws " + Math.round(snap.totalPowerWatts()) + " W, above budget " + Math.round(Thresholds.DC_POWER_BUDGET_W) + " W"
                         : "Data center power back within budget"));
        }
        return List.of();
    }
}
