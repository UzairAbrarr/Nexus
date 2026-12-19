package com.nexus.agents;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.CoolingChange;
import com.nexus.model.DataCenter;
import com.nexus.model.EventLevel;
import com.nexus.model.EventLog;
import com.nexus.model.MigrationResult;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * The action-control layer (step 6/7 of the workflow). Agents never touch the {@link DataCenter} directly: they hand
 * an {@link ActionRequest} to this controller, which checks preconditions and safety limits and either commits the
 * action (through the ADT's validated, lock-protected operations) or rejects it with a reason. Every outcome is
 * written to the audit {@link EventLog}.
 *
 * <p>Thread-safe: counters are atomic; all state changes go through {@link DataCenter}, which serialises them.</p>
 */
public final class ActionController {
    private final DataCenter dc;
    private final EventLog log;
    private final AtomicLong approved = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private final Map<String, LongAdder> reasons = new ConcurrentHashMap<>();
    private final Map<String, Long> lastRejectLogged = new ConcurrentHashMap<>();

    /**
     * @param dc  the data center to control, non-null
     * @param log the audit log, non-null
     */
    public ActionController(DataCenter dc, EventLog log) {
        this.dc = java.util.Objects.requireNonNull(dc);
        this.log = java.util.Objects.requireNonNull(log);
    }

    /**
     * Validates and executes one request.
     *
     * @param r         the request, non-null
     * @param agentName name of the executing agent (for the audit trail), non-null
     * @return the outcome; never null, never throws for invalid requests (they are rejected)
     */
    public ActionOutcome execute(ActionRequest r, String agentName) {
        String via = r.policy().isEmpty() ? "" : " · " + r.policy();
        try {
            switch (r.kind()) {
                case INCREASE_COOLING, DECREASE_COOLING -> {
                    double delta = r.kind() == ActionKind.INCREASE_COOLING ? r.amount() : -r.amount();
                    CoolingChange c = dc.adjustCooling(r.targetId(), delta);
                    if (!c.changed()) return reject(r, agentName, "cooling already at its limit");
                    return approve(r, agentName, "Zone " + r.targetId() + " cooling " + Math.round(c.oldLevel()) + "% → "
                            + Math.round(c.newLevel()) + "%" + via, EventLevel.ACTION);
                }
                case SET_COOLING -> {
                    CoolingChange c = dc.setCooling(r.targetId(), r.amount());
                    if (!c.changed()) return reject(r, agentName, "cooling already at that level");
                    return approve(r, agentName, "Zone " + r.targetId() + " cooling set " + Math.round(c.oldLevel()) + "% → "
                            + Math.round(c.newLevel()) + "%" + via, EventLevel.ACTION);
                }
                case MIGRATE -> {
                    MigrationResult m = dc.migrateOne(r.targetId());
                    if (!m.moved()) return reject(r, agentName, m.reason());
                    return approve(r, agentName, m.reason() + " (route " + String.join("→", m.route()) + ")" + via, EventLevel.ACTION);
                }
                case THROTTLE -> {
                    double old = dc.setThrottle(r.targetId(), r.amount());
                    if (Math.abs(old - r.amount()) < 1e-9) return reject(r, agentName, "throttle unchanged");
                    return approve(r, agentName, r.targetId() + " CPU capped " + Math.round(old) + "% → " + Math.round(r.amount()) + "%" + via, EventLevel.ACTION);
                }
                case UNTHROTTLE -> {
                    double old = dc.setThrottle(r.targetId(), 100);
                    if (Math.abs(old - 100) < 1e-9) return reject(r, agentName, "server not throttled");
                    return approve(r, agentName, r.targetId() + " throttle released (" + Math.round(old) + "% → 100%)" + via, EventLevel.ACTION);
                }
                case RESTART_SERVER -> {
                    dc.restartServer(r.targetId());
                    return approve(r, agentName, r.targetId() + " restart initiated" + via, EventLevel.ACTION);
                }
                case RESTART_COOLING -> {
                    dc.restoreCooling(r.targetId());
                    return approve(r, agentName, "Zone " + r.targetId() + " cooling unit restored via backup loop" + via, EventLevel.ACTION);
                }
                case ALERT -> {
                    return approve(r, agentName, "Policy alert (" + r.targetId() + "): " + r.message() + via, EventLevel.WARN);
                }
            }
            return reject(r, agentName, "unsupported action");
        } catch (IllegalStateException | IllegalArgumentException ex) {
            return reject(r, agentName, ex.getMessage());
        }
    }

    private ActionOutcome approve(ActionRequest r, String agent, String detail, EventLevel level) {
        approved.incrementAndGet();
        log.append(r.tick(), level, agent, r.targetId(), detail);
        return new ActionOutcome(r, true, detail, agent);
    }

    /**
     * Records a rejection (also used by agents for their own pre-checks).
     *
     * @param r      the rejected request
     * @param agent  rejecting agent
     * @param reason explanation, non-null
     * @return a rejected outcome
     */
    public ActionOutcome reject(ActionRequest r, String agent, String reason) {
        rejected.incrementAndGet();
        reasons.computeIfAbsent(category(reason), k -> new LongAdder()).increment();
        String key = r.kind() + "|" + r.targetId() + "|" + category(reason);
        Long prev = lastRejectLogged.get(key);
        if (prev == null || r.tick() - prev >= 6) {
            lastRejectLogged.put(key, r.tick());
            log.append(r.tick(), EventLevel.REJECTED, agent, r.targetId(), "Rejected " + r.kind() + ": " + reason
                    + (r.policy().isEmpty() ? "" : " · " + r.policy()));
        }
        return new ActionOutcome(r, false, reason, agent);
    }

    private static String category(String reason) {
        String s = reason == null ? "" : reason.toLowerCase();
        if (s.contains("cooldown")) return "migration cooldown";
        if (s.contains("no eligible")) return "no eligible migration target";
        if (s.contains("outside")) return "safety limit violated";
        if (s.contains("cooling unit has failed")) return "cooling unit failed";
        if (s.contains("not failed")) return "target not failed";
        if (s.contains("must stay down")) return "restart too early";
        if (s.contains("no workloads")) return "nothing to migrate";
        if (s.contains("rebooting") || s.contains("is failed") || s.contains("is reboot")) return "server not online";
        if (s.contains("already") || s.contains("unchanged") || s.contains("not throttled")) return "no effect (already at target)";
        if (s.contains("conflict")) return "conflicting action suppressed";
        if (s.contains("one migration")) return "one migration per server per tick";
        return "other";
    }

    /** @return total approved actions since last reset */
    public long approvedCount() { return approved.get(); }

    /** @return total rejected actions since last reset */
    public long rejectedCount() { return rejected.get(); }

    /** @return rejection reasons sorted by frequency (descending); unmodifiable snapshot */
    public Map<String, Long> reasonCounts() {
        Map<String, Long> out = new LinkedHashMap<>();
        reasons.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<String, LongAdder> e) -> e.getValue().sum()).reversed())
                .forEach(e -> out.put(e.getKey(), e.getValue().sum()));
        return java.util.Collections.unmodifiableMap(out);
    }

    /** Resets counters (used when the simulation is reset). */
    public void reset() {
        approved.set(0); rejected.set(0); reasons.clear(); lastRejectLogged.clear();
    }
}
