package com.nexus.agents;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns workload migration. Target selection uses the recursive topology search inside {@code DataCenter.migrateOne}
 * (atomic with the move). This agent adds a fairness rule: at most one migration per source server per tick.
 */
public final class WorkloadAgent extends Agent {
    private final Map<String, Long> lastMigrationTick = new ConcurrentHashMap<>();

    /** @param controller shared action controller */
    public WorkloadAgent(ActionController controller) { super(AgentType.WORKLOAD, controller); }

    @Override
    protected ActionOutcome handle(ActionRequest r) {
        if (r.kind() == ActionKind.MIGRATE) {
            Long prev = lastMigrationTick.put(r.targetId(), r.tick());
            if (prev != null && prev == r.tick())
                return controller.reject(r, type.displayName(), "one migration per server per tick");
        }
        return super.handle(r);
    }

    @Override
    public void resetStats() {
        super.resetStats();
        lastMigrationTick.clear();
    }
}
