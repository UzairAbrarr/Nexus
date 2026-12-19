package com.nexus.agents;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.ServerStatus;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.ZoneTelemetry;

import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates recovery from server and cooling failures. Policies normally trigger recoveries; as a safety net this
 * agent proposes its own restart if a failure has lasted suspiciously long (no matching policy active).
 */
public final class RecoveryAgent extends Agent implements Observer {
    /** Ticks a cooling unit may stay failed before the agent forces a failover. */
    public static final int COOLING_SAFETY_NET_TICKS = 12;
    /** Ticks a server may stay failed before the agent forces a restart. */
    public static final int SERVER_SAFETY_NET_TICKS = 30;

    /** @param controller shared action controller */
    public RecoveryAgent(ActionController controller) { super(AgentType.RECOVERY, controller); }

    @Override
    public List<ActionRequest> observe(DataCenterSnapshot snap, EventBus bus) {
        List<ActionRequest> out = new ArrayList<>();
        for (ZoneTelemetry z : snap.zones()) {
            if (z.coolingFailed() && z.failedTicks() >= COOLING_SAFETY_NET_TICKS)
                out.add(new ActionRequest(snap.tick(), "RecoverySafetyNet", 90, ActionKind.RESTART_COOLING, z.zoneId(), 0, "", type.displayName()));
        }
        for (TelemetryRecord s : snap.servers()) {
            if (s.status() == ServerStatus.FAILED && s.downtime() >= SERVER_SAFETY_NET_TICKS)
                out.add(new ActionRequest(snap.tick(), "RecoverySafetyNet", 90, ActionKind.RESTART_SERVER, s.serverId(), 0, "", type.displayName()));
        }
        return out;
    }
}
