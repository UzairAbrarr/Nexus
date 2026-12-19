package com.nexus.web;

import com.nexus.agents.Agent;
import com.nexus.dsl.Ast;
import com.nexus.dsl.AstJson;
import com.nexus.dsl.Diagnostic;
import com.nexus.dsl.ParseResult;
import com.nexus.dsl.PolicyEngine;
import com.nexus.dsl.PolicyParser;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.HealthLevel;
import com.nexus.model.RackTelemetry;
import com.nexus.model.ServerStatus;
import com.nexus.model.SimEvent;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.Thresholds;
import com.nexus.model.Workload;
import com.nexus.model.ZoneTelemetry;
import com.nexus.routing.TopologyRouter;
import com.nexus.sim.HistoryPoint;
import com.nexus.sim.SimulationEngine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds the JSON documents served to the browser. Pure read-only view of the engine. */
public final class ApiState {
    private ApiState() { }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static double stress(double t) {
        return Math.max(0, Math.min(100, (t - Thresholds.AMBIENT_C) / (Thresholds.CRITICAL_TEMP_C - Thresholds.AMBIENT_C) * 100));
    }

    /** @return the complete dashboard state of the simulation */
    public static Map<String, Object> state(SimulationEngine eng) {
        DataCenter dc = eng.dataCenter();
        DataCenterSnapshot snap = dc.snapshot();

        List<Object> servers = new ArrayList<>();
        int active = 0, critical = 0;
        for (TelemetryRecord s : snap.servers()) {
            List<Object> wl = new ArrayList<>();
            for (Workload w : dc.workloadsOf(s.serverId()))
                wl.add(map("id", w.id(), "name", w.name(), "cpu", w.cpuDemand(), "burst", w.burst()));
            HealthLevel h = s.health();
            if (h != HealthLevel.NORMAL) active++;
            if (h == HealthLevel.CRITICAL || s.status() == ServerStatus.FAILED) critical++;
            servers.add(map("id", s.serverId(), "rack", s.rackId(), "zone", s.zoneId(), "temp", s.temperature(),
                    "cpu", s.cpu(), "mem", s.memory(), "power", s.powerWatts(), "cap", s.throttleCap(),
                    "downtime", s.downtime(), "status", s.status(), "health", h, "workloads", wl));
        }
        List<Object> zones = new ArrayList<>();
        for (ZoneTelemetry z : snap.zones()) {
            if (z.coolingFailed()) { active++; critical++; }
            zones.add(map("id", z.zoneId(), "name", z.name(), "cooling", z.coolingLevel(), "failed", z.coolingFailed(),
                    "failedTicks", z.failedTicks(), "avgTemp", z.avgTemp(), "maxTemp", z.maxTemp(),
                    "coolingPower", z.coolingPowerWatts(), "racks", z.rackIds(), "servers", z.serverIds()));
        }
        List<Object> racks = new ArrayList<>();
        for (RackTelemetry r : snap.racks()) {
            if (r.powerWatts() > Thresholds.RACK_POWER_LIMIT_W) active++;
            racks.add(map("id", r.rackId(), "zone", r.zoneId(), "power", r.powerWatts(), "limit", Thresholds.RACK_POWER_LIMIT_W,
                    "maxTemp", r.maxTemp(), "avgCpu", r.avgCpu(), "servers", r.serverIds()));
        }
        double itPower = snap.servers().stream().mapToDouble(TelemetryRecord::powerWatts).sum();
        double avgT = snap.avgTemp(), maxT = snap.maxTemp();
        Map<String, Object> totals = map("power", snap.totalPowerWatts(), "itPower", itPower, "budget", Thresholds.DC_POWER_BUDGET_W,
                "avgTemp", avgT, "maxTemp", maxT, "avgCpu", snap.avgCpu(),
                "online", snap.count(ServerStatus.ONLINE), "failed", snap.count(ServerStatus.FAILED),
                "rebooting", snap.count(ServerStatus.REBOOTING),
                "thermalStress", Math.min(100, 0.5 * stress(avgT) + 0.5 * stress(maxT)),
                "pue", itPower <= 0 ? 0 : snap.totalPowerWatts() / itPower,
                "activeIncidents", active, "criticalIncidents", critical);

        List<Object> events = new ArrayList<>();
        for (SimEvent e : eng.eventLog().recent(80))
            events.add(map("seq", e.seq(), "tick", e.tick(), "time", e.epochMillis(), "level", e.level(), "source", e.source(),
                    "target", e.target(), "message", e.message()));

        return map("tick", snap.tick(), "state", eng.state(), "tickMs", eng.tickMillis(), "autoEvents", eng.autoEvents(),
                "eventGap", eng.eventGapTicks(),
                "seed", eng.seed(), "policyVersion", eng.policy().version(),
                "policyCount", eng.policy().program().policies().size(),
                "servers", servers, "zones", zones, "racks", racks, "totals", totals, "events", events,
                "backend", backend(eng, snap),
                "limits", map("warn", Thresholds.WARN_TEMP_C, "critical", Thresholds.CRITICAL_TEMP_C, "trip", Thresholds.TRIP_TEMP_C,
                        "rackPower", Thresholds.RACK_POWER_LIMIT_W, "minCooling", Thresholds.MIN_COOLING));
    }

    private static Map<String, Object> backend(SimulationEngine eng, DataCenterSnapshot snap) {
        List<Object> stages = new ArrayList<>();
        for (var m : eng.stageMetrics()) stages.add(map("name", m.name(), "last", m.lastMicros(), "avg", m.avgMicros()));

        List<Object> agents = new ArrayList<>();
        for (Agent a : eng.agentList())
            agents.add(map("name", a.type().displayName(), "type", a.type(), "thread", a.threadName(), "queue", a.queueDepth(),
                    "received", a.receivedCount(), "approved", a.approvedCount(), "rejected", a.rejectedCount(),
                    "busy", a.isBusy(), "last", a.lastAction()));

        PolicyEngine.Stats ps = eng.policyStats();
        List<Object> policies = new ArrayList<>();
        for (Ast.Policy p : eng.policy().program().policies())
            policies.add(map("name", p.name(), "scope", p.scope().keyword(), "priority", p.priority(), "text", Ast.format(p),
                    "evals", ps.evals(p.name()), "matches", ps.matches(p.name()), "emitted", ps.emitted(p.name())));

        List<HistoryPoint> h = eng.history();
        List<Object> ticks = new ArrayList<>(), avgT = new ArrayList<>(), maxT = new ArrayList<>(), pw = new ArrayList<>(),
                cpu = new ArrayList<>(), ok = new ArrayList<>(), bad = new ArrayList<>();
        List<List<Object>> cool = new ArrayList<>();
        for (int i = 0; i < snap.zones().size(); i++) cool.add(new ArrayList<>());
        for (HistoryPoint p : h) {
            ticks.add(p.tick()); avgT.add(p.avgTemp()); maxT.add(p.maxTemp()); pw.add(p.powerWatts()); cpu.add(p.avgCpu());
            ok.add(p.approved()); bad.add(p.rejected());
            for (int i = 0; i < cool.size() && i < p.cooling().size(); i++) cool.get(i).add(p.cooling().get(i));
        }
        Map<String, Object> history = map("tick", ticks, "avgTemp", avgT, "maxTemp", maxT, "power", pw, "cpu", cpu,
                "approved", ok, "rejected", bad, "cooling", cool);

        List<Object> reasons = new ArrayList<>();
        eng.controller().reasonCounts().forEach((k, v) -> reasons.add(map("reason", k, "count", v)));

        long[] router = TopologyRouter.stats();
        long[] parser = PolicyParser.stats();
        Map<String, Object> concepts = map(
                "assertionsEnabled", DataCenter.assertionsEnabled(),
                "checkRepCalls", DataCenter.checkRepCalls(),
                "snapshots", DataCenter.snapshotsBuilt(),
                "routerSearches", router[0], "routerCalls", router[1], "routerMaxDepth", router[2],
                "parses", parser[0], "diagnostics", parser[1],
                "approved", eng.controller().approvedCount(), "rejected", eng.controller().rejectedCount(),
                "busMessages", eng.bus().publishedCount());
        Map<String, Object> concurrency = map("poolThreads", eng.poolSize(), "zoneWorkers", eng.zoneWorkerCount(),
                "agentThreads", eng.agentList().size(), "parallelTasks", eng.parallelTasks(), "steps", eng.stepsRun(),
                "readLocks", DataCenter.readLockCount(), "writeLocks", DataCenter.writeLockCount());
        List<Object> links = new ArrayList<>();
        for (String[] l : DataCenter.RACK_LINKS) links.add(List.of(l[0], l[1]));
        return map("stages", stages, "agents", agents, "policies", policies, "history", history, "reasons", reasons,
                "concepts", concepts, "concurrency", concurrency, "rackLinks", links);
    }

    /** @return JSON-ready description of a parse result (diagnostics + AST) */
    public static Map<String, Object> parseResult(ParseResult r, boolean applied, SimulationEngine eng) {
        List<Object> diags = new ArrayList<>();
        for (Diagnostic d : r.diagnostics()) diags.add(map("line", d.line(), "column", d.column(), "severity", d.severity(), "message", d.message()));
        return map("ok", r.ok(), "applied", applied, "diagnostics", diags, "micros", r.micros(),
                "policyCount", r.ok() ? r.program().policies().size() : 0,
                "ast", r.ok() ? AstJson.program(r.program()) : null,
                "version", eng.policy().version());
    }

    /** @return the active policy script and its AST */
    public static Map<String, Object> policy(SimulationEngine eng) {
        SimulationEngine.PolicyState ps = eng.policy();
        return map("text", ps.text(), "version", ps.version(), "policyCount", ps.program().policies().size(),
                "ast", AstJson.program(ps.program()));
    }
}
