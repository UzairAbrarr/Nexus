package com.nexus.agents;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns cooling control. It executes cooling requests (clamping each step to a safe maximum) and reacts to
 * THERMAL_CRITICAL bus messages with an emergency boost, independent of the user's policies.
 */
public final class CoolingAgent extends Agent {
    /** Largest single cooling step an agent will perform, in percentage points. */
    public static final double MAX_STEP = 30;
    private final Map<String, Long> lastEmergency = new ConcurrentHashMap<>();

    /** @param controller shared action controller */
    public CoolingAgent(ActionController controller) { super(AgentType.COOLING, controller); }

    @Override
    protected ActionOutcome handle(ActionRequest r) {
        if ((r.kind() == ActionKind.INCREASE_COOLING || r.kind() == ActionKind.DECREASE_COOLING) && r.amount() > MAX_STEP) {
            r = new ActionRequest(r.tick(), r.policy(), r.priority(), r.kind(), r.targetId(), MAX_STEP, r.message(), r.source());
        }
        return super.handle(r);
    }

    /**
     * Reacts to bus messages: a critical server triggers an emergency cooling boost for its zone (at most once per 4 ticks per zone).
     *
     * @param messages messages drained from the bus
     * @param tick     current tick
     * @return emergency requests (possibly empty)
     */
    public List<ActionRequest> react(List<BusMessage> messages, long tick) {
        List<ActionRequest> out = new ArrayList<>();
        for (BusMessage m : messages) {
            if (!m.topic().equals("THERMAL_CRITICAL")) continue;
            Long last = lastEmergency.get(m.zoneId());
            if (last != null && tick - last < 4) continue;
            lastEmergency.put(m.zoneId(), tick);
            out.add(new ActionRequest(tick, "EmergencyCooling", 100, ActionKind.INCREASE_COOLING, m.zoneId(), 25, "", type.displayName() + " (emergency)"));
        }
        return out;
    }

    @Override
    public void resetStats() {
        super.resetStats();
        lastEmergency.clear();
    }
}
