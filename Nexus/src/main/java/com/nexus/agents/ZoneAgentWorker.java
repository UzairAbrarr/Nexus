package com.nexus.agents;

import com.nexus.dsl.Ast;
import com.nexus.dsl.PolicyEngine;
import com.nexus.model.ActionRequest;
import com.nexus.model.DataCenterSnapshot;

import java.util.List;
import java.util.concurrent.Callable;

/**
 * One task per cooling zone per tick: evaluates every active policy against the zone's servers, racks and cooling unit
 * on a pool thread. All inputs are immutable (snapshot, AST) so zone workers run truly in parallel without locks.
 */
public final class ZoneAgentWorker implements Callable<List<ActionRequest>> {
    private final Ast.Program program;
    private final DataCenterSnapshot snapshot;
    private final String zoneId;
    private final boolean includeGlobal;
    private final PolicyEngine.Stats stats;

    /**
     * @param program       immutable AST
     * @param snapshot      immutable snapshot
     * @param zoneId        zone this worker is responsible for
     * @param includeGlobal whether this worker also evaluates datacenter-scope policies
     * @param stats         shared thread-safe counters
     */
    public ZoneAgentWorker(Ast.Program program, DataCenterSnapshot snapshot, String zoneId, boolean includeGlobal, PolicyEngine.Stats stats) {
        this.program = program;
        this.snapshot = snapshot;
        this.zoneId = zoneId;
        this.includeGlobal = includeGlobal;
        this.stats = stats;
    }

    @Override
    public List<ActionRequest> call() {
        return PolicyEngine.evaluate(program, snapshot, zoneId, includeGlobal, stats);
    }

    /** @return the zone id handled by this worker */
    public String zoneId() { return zoneId; }
}
