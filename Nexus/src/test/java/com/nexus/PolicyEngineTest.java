package com.nexus;

import com.nexus.agents.ZoneAgentWorker;
import com.nexus.dsl.DefaultPolicies;
import com.nexus.dsl.PolicyEngine;
import com.nexus.dsl.PolicyParser;
import com.nexus.model.ActionKind;
import com.nexus.model.ActionRequest;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests of the DSL execution engine (AST interpreter) against immutable snapshots. */
class PolicyEngineTest {
    private DataCenter dc;
    private PolicyEngine.Stats stats;

    @BeforeEach
    void setUp() {
        dc = new DataCenter(1);
        stats = new PolicyEngine.Stats();
    }

    private List<ActionRequest> run(String script, String zone, boolean global) {
        var r = PolicyParser.parse(script);
        assertTrue(r.ok(), r.diagnostics().toString());
        return PolicyEngine.evaluate(r.program(), dc.snapshot(), zone, global, stats);
    }

    private static boolean has(List<ActionRequest> l, ActionKind k, String target) {
        return l.stream().anyMatch(r -> r.kind() == k && r.targetId().equals(target));
    }

    @Test
    @DisplayName("healthy data center: default policies only try to save energy (eco) - no emergency actions")
    void healthy() {
        DataCenterSnapshot snap = dc.snapshot();
        var prog = PolicyParser.parse(DefaultPolicies.TEXT).program();
        List<ActionRequest> all = new ArrayList<>();
        for (String z : List.of("A", "B", "C")) all.addAll(PolicyEngine.evaluate(prog, snap, z, z.equals("A"), stats));
        assertTrue(all.stream().allMatch(r -> r.kind() == ActionKind.DECREASE_COOLING), all.toString());
    }

    @Test
    @DisplayName("hot server triggers migration + alert; its zone gets more cooling")
    void hotServer() {
        dc.injectSpike("S01", 50);
        List<ActionRequest> a = run(DefaultPolicies.TEXT, "A", true);
        assertTrue(has(a, ActionKind.MIGRATE, "S01"), a.toString());
        assertTrue(has(a, ActionKind.INCREASE_COOLING, "A"));
        assertTrue(a.stream().anyMatch(r -> r.kind() == ActionKind.ALERT && r.targetId().equals("S01")));
        assertTrue(run(DefaultPolicies.TEXT, "B", false).stream().noneMatch(r -> r.kind() == ActionKind.MIGRATE));
    }

    @Test
    @DisplayName("status comparison: failed server is evacuated")
    void failedServer() {
        dc.failServer("S04");
        assertTrue(has(run(DefaultPolicies.TEXT, "B", false), ActionKind.MIGRATE, "S04"));   // S04 sits in rack R2 / zone B
    }

    @Test
    @DisplayName("boolean operators: OR, NOT and parentheses")
    void booleans() {
        dc.injectSpike("S02", 45);
        String s = "policy P on server when not (temp < 60 or cpu > 99) then throttle to 50;";
        assertTrue(has(run(s, "A", false), ActionKind.THROTTLE, "S02"));
        assertFalse(has(run(s, "A", false), ActionKind.THROTTLE, "S01"));
    }

    @Test
    @DisplayName("applicability filter: unthrottle only for throttled servers, restart only for failed ones")
    void applicability() {
        assertTrue(run("policy P on server when temp > 0 then unthrottle, restart;", "A", false).isEmpty());
        dc.setThrottle("S01", 60);
        List<ActionRequest> a = run("policy P on server when temp > 0 then unthrottle;", "A", false);
        assertEquals(1, a.size());
        assertEquals("S01", a.get(0).targetId());
    }

    @Test
    @DisplayName("scopes: rack policy targets every server of the rack, datacenter policy only for the global worker")
    void scopes() {
        List<ActionRequest> r = run("policy P on rack when power > 0 then throttle to 70;", "A", false);
        assertEquals(4, r.size());                                   // zone A = racks R1 + R4 = 4 servers
        String dcPolicy = "policy P on datacenter when power > 0 then throttle to 70;";
        assertTrue(run(dcPolicy, "A", false).isEmpty());
        assertEquals(10, run(dcPolicy, "A", true).size());
    }

    @Test
    @DisplayName("alerts are rate limited per policy and entity")
    void alertRateLimit() {
        dc.injectSpike("S01", 50);
        String s = "policy P on server when temp > 72 then alert \"hot\";";
        assertEquals(1, run(s, "A", false).size());
        assertEquals(0, run(s, "A", false).size());       // same tick -> suppressed
    }

    @Test
    @DisplayName("statistics count evaluations, matches and emitted requests")
    void statsCounted() {
        dc.injectSpike("S01", 50);
        run("policy P on server when temp > 72 then migrate workload;", "A", false);
        assertEquals(4, stats.evals("P"));
        assertEquals(1, stats.matches("P"));
        assertEquals(1, stats.emitted("P"));
    }

    @Test
    @DisplayName("priorities are carried into the requests")
    void priorities() {
        dc.injectSpike("S01", 50);
        List<ActionRequest> a = run("policy P priority 42 on server when temp > 72 then migrate workload;", "A", false);
        assertEquals(42, a.get(0).priority());
    }

    @Test
    @DisplayName("zone workers evaluated in parallel give the same result as sequential evaluation")
    void parallelEqualsSequential() throws Exception {
        dc.injectSpike("S01", 50);
        dc.injectSpike("S05", 50);
        dc.failServer("S09");
        DataCenterSnapshot snap = dc.snapshot();
        var prog = PolicyParser.parse(DefaultPolicies.TEXT).program();
        List<String> seq = new ArrayList<>();
        for (String z : List.of("A", "B", "C")) PolicyEngine.evaluate(prog, snap, z, z.equals("A"), new PolicyEngine.Stats()).forEach(r -> seq.add(r.key()));
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Callable<List<ActionRequest>>> tasks = new ArrayList<>();
            for (String z : List.of("A", "B", "C")) tasks.add(new ZoneAgentWorker(prog, snap, z, z.equals("A"), new PolicyEngine.Stats()));
            List<String> par = new ArrayList<>();
            for (Future<List<ActionRequest>> f : pool.invokeAll(tasks)) f.get().forEach(r -> par.add(r.key()));
            assertEquals(seq, par);
        } finally {
            pool.shutdownNow();
        }
    }
}
