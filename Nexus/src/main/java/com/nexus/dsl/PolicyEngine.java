package com.nexus.dsl;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionRequest;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.RackTelemetry;
import com.nexus.model.ServerStatus;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.Thresholds;
import com.nexus.model.ZoneTelemetry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * The DSL execution engine: interprets the {@link Ast} against an immutable {@link DataCenterSnapshot}
 * ("code as data") and produces {@link ActionRequest} messages for the agents.
 *
 * <p>The engine is a pure function of (program, snapshot): it holds no mutable state of its own, so any number of
 * {@code ZoneAgentWorker} threads can call it concurrently. Counters live in the thread-safe {@link Stats} object.</p>
 *
 * <p>Requests are <em>pre-filtered for applicability</em> (for example {@code unthrottle} is only emitted for servers that
 * are actually throttled). Safety validation still happens again, authoritatively, in the action controller.</p>
 */
public final class PolicyEngine {
    private PolicyEngine() { }

    /** Thread-safe per-policy counters shown in the Backend Logic tab. */
    public static final class Stats {
        private final Map<String, LongAdder> evals = new ConcurrentHashMap<>();
        private final Map<String, LongAdder> matches = new ConcurrentHashMap<>();
        private final Map<String, LongAdder> emitted = new ConcurrentHashMap<>();
        private final Map<String, Long> lastAlert = new ConcurrentHashMap<>();

        void eval(String p) { evals.computeIfAbsent(p, k -> new LongAdder()).increment(); }
        void match(String p) { matches.computeIfAbsent(p, k -> new LongAdder()).increment(); }
        void emit(String p) { emitted.computeIfAbsent(p, k -> new LongAdder()).increment(); }

        /** @return true if the alert for this key may be raised now (rate-limit of 8 ticks); atomic */
        boolean alertAllowed(String key, long tick) {
            boolean[] allowed = {false};
            lastAlert.compute(key, (k, last) -> {
                if (last == null || tick - last >= 8) { allowed[0] = true; return tick; }
                return last;
            });
            return allowed[0];
        }

        /** @return how many entities the policy was evaluated against */
        public long evals(String p) { LongAdder a = evals.get(p); return a == null ? 0 : a.sum(); }
        /** @return how many times its condition was true */
        public long matches(String p) { LongAdder a = matches.get(p); return a == null ? 0 : a.sum(); }
        /** @return how many action requests it produced */
        public long emitted(String p) { LongAdder a = emitted.get(p); return a == null ? 0 : a.sum(); }

        /** Clears all counters. */
        public void reset() { evals.clear(); matches.clear(); emitted.clear(); lastAlert.clear(); }
    }

    private record Entity(String label, Map<String, Object> metrics, List<String> serverIds, List<String> zoneIds) { }

    /**
     * Evaluates all policies for the entities of one cooling zone (and optionally the data-center-wide scope).
     *
     * @param program       parsed policies, non-null
     * @param snap          immutable snapshot, non-null
     * @param zoneId        the zone whose servers, racks and cooling unit are evaluated
     * @param includeGlobal whether {@code datacenter}-scope policies are evaluated by this call (exactly one worker should)
     * @param stats         counters, non-null
     * @return the requested actions in evaluation order; never null
     */
    public static List<ActionRequest> evaluate(Ast.Program program, DataCenterSnapshot snap, String zoneId,
                                               boolean includeGlobal, Stats stats) {
        List<ActionRequest> out = new ArrayList<>();
        Map<Scope, List<Entity>> cache = new LinkedHashMap<>();
        for (Ast.Policy p : program.policies()) {
            List<Entity> entities = cache.computeIfAbsent(p.scope(), sc -> entities(sc, snap, zoneId, includeGlobal));
            for (Entity e : entities) {
                stats.eval(p.name());
                if (!test(p.condition(), e)) continue;
                stats.match(p.name());
                int before = out.size();
                for (Ast.Action a : p.actions()) emit(p, a, e, snap, out, stats);
                for (int i = before; i < out.size(); i++) stats.emit(p.name());
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- condition evaluation
    private static boolean test(Ast.Expr expr, Entity e) {
        return switch (expr) {
            case Ast.And a -> test(a.left(), e) && test(a.right(), e);
            case Ast.Or o -> test(o.left(), e) || test(o.right(), e);
            case Ast.Not n -> !test(n.operand(), e);
            case Ast.Compare c -> compare(c, e.metrics().get(c.metric()));
        };
    }

    private static boolean compare(Ast.Compare c, Object actual) {
        if (actual instanceof Double d && c.value() instanceof Ast.NumberValue n) {
            double a = d, b = n.value();
            return switch (c.op()) {
                case GT -> a > b;
                case LT -> a < b;
                case GE -> a >= b;
                case LE -> a <= b;
                case EQ -> Math.abs(a - b) < 1e-9;
                case NE -> Math.abs(a - b) >= 1e-9;
            };
        }
        if (actual instanceof String s && c.value() instanceof Ast.TextValue t) {
            return switch (c.op()) {
                case EQ -> s.equalsIgnoreCase(t.value());
                case NE -> !s.equalsIgnoreCase(t.value());
                default -> false;
            };
        }
        return false;
    }

    // ---------------------------------------------------------------- action expansion
    private static void emit(Ast.Policy p, Ast.Action action, Entity e, DataCenterSnapshot snap,
                             List<ActionRequest> out, Stats stats) {
        long t = snap.tick();
        String src = "Policy Engine";
        switch (action) {
            case Ast.IncreaseCooling a -> {
                for (String zid : e.zoneIds()) {
                    ZoneTelemetry z = snap.zone(zid).orElseThrow();
                    if (!z.coolingFailed() && z.coolingLevel() < Thresholds.MAX_COOLING)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.INCREASE_COOLING, zid, a.amount(), "", src));
                }
            }
            case Ast.DecreaseCooling a -> {
                for (String zid : e.zoneIds()) {
                    ZoneTelemetry z = snap.zone(zid).orElseThrow();
                    if (!z.coolingFailed() && z.coolingLevel() > Thresholds.MIN_COOLING)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.DECREASE_COOLING, zid, a.amount(), "", src));
                }
            }
            case Ast.SetCooling a -> {
                for (String zid : e.zoneIds()) {
                    ZoneTelemetry z = snap.zone(zid).orElseThrow();
                    if (!z.coolingFailed() && Math.abs(z.coolingLevel() - a.level()) > 1e-6)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.SET_COOLING, zid, a.level(), "", src));
                }
            }
            case Ast.MigrateWorkload m -> {
                for (String sid : e.serverIds()) {
                    TelemetryRecord s = snap.server(sid).orElseThrow();
                    if (s.status() != ServerStatus.REBOOTING && s.workloadCount() > 0)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.MIGRATE, sid, 0, "", src));
                }
            }
            case Ast.Throttle a -> {
                for (String sid : e.serverIds()) {
                    TelemetryRecord s = snap.server(sid).orElseThrow();
                    if (s.status() == ServerStatus.ONLINE && s.throttleCap() > a.cap() + 1e-6)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.THROTTLE, sid, a.cap(), "", src));
                }
            }
            case Ast.Unthrottle u -> {
                for (String sid : e.serverIds()) {
                    TelemetryRecord s = snap.server(sid).orElseThrow();
                    if (s.status() == ServerStatus.ONLINE && s.throttleCap() < Thresholds.MAX_THROTTLE)
                        out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.UNTHROTTLE, sid, 0, "", src));
                }
            }
            case Ast.Restart r -> {
                if (p.scope() == Scope.ZONE) {
                    for (String zid : e.zoneIds()) {
                        if (snap.zone(zid).orElseThrow().coolingFailed())
                            out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.RESTART_COOLING, zid, 0, "", src));
                    }
                } else {
                    for (String sid : e.serverIds()) {
                        if (snap.server(sid).orElseThrow().status() == ServerStatus.FAILED)
                            out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.RESTART_SERVER, sid, 0, "", src));
                    }
                }
            }
            case Ast.Alert al -> {
                if (stats.alertAllowed(p.name() + "|" + e.label(), t))
                    out.add(new ActionRequest(t, p.name(), p.priority(), ActionKind.ALERT, e.label(), 0, al.text(), src));
            }
        }
    }

    // ---------------------------------------------------------------- entity construction
    private static List<Entity> entities(Scope scope, DataCenterSnapshot snap, String zoneId, boolean includeGlobal) {
        List<Entity> list = new ArrayList<>();
        switch (scope) {
            case SERVER -> {
                for (TelemetryRecord s : snap.servers()) if (s.zoneId().equals(zoneId)) list.add(serverEntity(s));
            }
            case ZONE -> snap.zone(zoneId).ifPresent(z -> list.add(zoneEntity(z, snap)));
            case RACK -> {
                for (RackTelemetry r : snap.racks()) if (r.zoneId().equals(zoneId)) list.add(rackEntity(r, snap));
            }
            case DATACENTER -> {
                if (includeGlobal) list.add(dcEntity(snap));
            }
        }
        return list;
    }

    private static Entity serverEntity(TelemetryRecord s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("temp", s.temperature());
        m.put("cpu", s.cpu());
        m.put("mem", s.memory());
        m.put("power", s.powerWatts());
        m.put("cap", s.throttleCap());
        m.put("downtime", (double) s.downtime());
        m.put("workloads", (double) s.workloadCount());
        m.put("status", s.status().name());
        return new Entity(s.serverId(), m, List.of(s.serverId()), List.of(s.zoneId()));
    }

    private static Entity zoneEntity(ZoneTelemetry z, DataCenterSnapshot snap) {
        double power = z.coolingPowerWatts();
        double cpu = 0; int n = 0;
        for (String sid : z.serverIds()) {
            TelemetryRecord s = snap.server(sid).orElseThrow();
            power += s.powerWatts();
            if (s.status() == ServerStatus.ONLINE) { cpu += s.cpu(); n++; }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("temp", z.avgTemp());
        m.put("maxtemp", z.maxTemp());
        m.put("cooling", z.coolingLevel());
        m.put("power", power);
        m.put("load", n == 0 ? 0.0 : cpu / n);
        m.put("downtime", (double) z.failedTicks());
        m.put("status", z.coolingFailed() ? "FAILED" : "OK");
        return new Entity(z.name(), m, z.serverIds(), List.of(z.zoneId()));
    }

    private static Entity rackEntity(RackTelemetry r, DataCenterSnapshot snap) {
        double failed = 0;
        for (String sid : r.serverIds()) if (snap.server(sid).orElseThrow().status() == ServerStatus.FAILED) failed++;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("temp", r.maxTemp());
        m.put("maxtemp", r.maxTemp());
        m.put("cpu", r.avgCpu());
        m.put("power", r.powerWatts());
        m.put("failed", failed);
        return new Entity("Rack " + r.rackId(), m, r.serverIds(), List.of(r.zoneId()));
    }

    private static Entity dcEntity(DataCenterSnapshot snap) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("temp", snap.avgTemp());
        m.put("maxtemp", snap.maxTemp());
        m.put("cpu", snap.avgCpu());
        m.put("power", snap.totalPowerWatts());
        m.put("failed", (double) snap.count(ServerStatus.FAILED));
        m.put("online", (double) snap.count(ServerStatus.ONLINE));
        List<String> sids = snap.servers().stream().map(TelemetryRecord::serverId).toList();
        List<String> zids = snap.zones().stream().map(ZoneTelemetry::zoneId).toList();
        return new Entity("Data Center", m, sids, zids);
    }
}
