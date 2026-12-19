package com.nexus;

import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.ServerStatus;
import com.nexus.model.SimNote;
import com.nexus.model.TelemetryRecord;
import com.nexus.dsl.ParseResult;
import com.nexus.sim.EventInjector;
import com.nexus.sim.InjectionType;
import com.nexus.sim.SimulationEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end tests of the full pipeline: environment -> snapshot -> policies -> agents -> validated commits -> feedback. */
class SimulationIntegrationTest {

    private static SimulationEngine engine() {
        return new SimulationEngine(42, 1000, false);
    }

    private static void steps(SimulationEngine e, int n) {
        for (int i = 0; i < n; i++) e.step();
    }

    @Test
    @DisplayName("normal operation: stays healthy, eco policy trims cooling, nothing fails")
    void normalOperation() {
        try (SimulationEngine e = engine()) {
            steps(e, 60);
            DataCenterSnapshot s = e.dataCenter().snapshot();
            assertEquals(60, s.tick());
            assertEquals(10, s.count(ServerStatus.ONLINE));
            assertTrue(s.maxTemp() < 70, "max temp " + s.maxTemp());
            assertTrue(e.controller().approvedCount() > 0);
            assertTrue(s.zones().stream().allMatch(z -> z.coolingLevel() < 45), "eco policy should have reduced cooling");
        }
    }

    @Test
    @DisplayName("cooling failure: detected, failed over by policy, zone recovers and no server is lost")
    void coolingFailureRecovery() {
        try (SimulationEngine e = engine()) {
            steps(e, 10);
            e.inject(InjectionType.COOLING_FAILURE, "A");
            assertTrue(e.dataCenter().snapshot().zone("A").orElseThrow().coolingFailed());
            int recoveredAt = -1;
            for (int i = 1; i <= 25; i++) {
                e.step();
                if (!e.dataCenter().snapshot().zone("A").orElseThrow().coolingFailed()) { recoveredAt = i; break; }
            }
            assertTrue(recoveredAt > 0 && recoveredAt <= 12, "recovered after " + recoveredAt + " ticks");
            steps(e, 25);
            assertEquals(10, e.dataCenter().snapshot().count(ServerStatus.ONLINE));
            assertTrue(e.eventLog().recent(300).stream().anyMatch(ev -> ev.message().contains("FAILED")));
        }
    }

    @Test
    @DisplayName("server failure: workloads are evacuated, server restarted and returns to service")
    void serverFailureRecovery() {
        try (SimulationEngine e = engine()) {
            steps(e, 5);
            e.inject(InjectionType.SERVER_FAILURE, "S04");
            steps(e, 4);
            assertEquals(0, e.dataCenter().workloadsOf("S04").size(), "workloads should have been evacuated");
            steps(e, 12);
            assertEquals(ServerStatus.ONLINE, e.dataCenter().snapshot().server("S04").orElseThrow().status());
            long total = e.dataCenter().snapshot().servers().stream().mapToInt(TelemetryRecord::workloadCount).sum();
            assertEquals(30, total);
        }
    }

    @Test
    @DisplayName("hot spot: migration and extra cooling are triggered, server is not lost")
    void hotSpot() {
        try (SimulationEngine e = engine()) {
            steps(e, 5);
            e.inject(InjectionType.SPIKE, "S01");
            steps(e, 15);
            assertEquals(ServerStatus.ONLINE, e.dataCenter().snapshot().server("S01").orElseThrow().status());
            assertTrue(e.eventLog().recent(300).stream().anyMatch(ev -> ev.message().contains("moved")), "a workload should have been migrated");
        }
    }

    @Test
    @DisplayName("an invalid policy script is rejected, the old policies stay active and the simulation keeps running")
    void invalidPolicyKeepsRunning() {
        try (SimulationEngine e = engine()) {
            long version = e.policy().version();
            ParseResult r = e.applyPolicy("policy Broken on server when temp > then explode;");
            assertFalse(r.ok());
            assertEquals(version, e.policy().version());
            steps(e, 3);
            assertEquals(3, e.dataCenter().tick());
            ParseResult good = e.applyPolicy("policy Hold priority 50 on zone when cooling < 80 then set cooling to 80;");
            assertTrue(good.ok());
            assertEquals(version + 1, e.policy().version());
            steps(e, 2);
            assertEquals(80, e.dataCenter().snapshot().zone("B").orElseThrow().coolingLevel(), 1e-9);
        }
    }

    @Test
    @DisplayName("conflicting requests in one tick: raising cooling wins, lowering is suppressed and audited")
    void conflictResolution() {
        try (SimulationEngine e = engine()) {
            e.applyPolicy("""
                    policy Up priority 10 on zone when cooling > 0 then increase cooling by 5;
                    policy Down priority 5 on zone when cooling > 0 then decrease cooling by 5;
                    """);
            double before = e.dataCenter().snapshot().zone("A").orElseThrow().coolingLevel();
            e.step();
            assertEquals(before + 5, e.dataCenter().snapshot().zone("A").orElseThrow().coolingLevel(), 1e-9);
            assertTrue(e.controller().reasonCounts().containsKey("conflicting action suppressed"));
        }
    }

    @Test
    @DisplayName("operator commands use the same validation as agent actions")
    void operatorCommands() {
        try (SimulationEngine e = engine()) {
            assertTrue(e.command(ActionKind.INCREASE_COOLING, "A", 10).approved());
            ActionOutcome bad = e.command(ActionKind.THROTTLE, "S01", 5);
            assertFalse(bad.approved());
            assertTrue(bad.detail().contains("outside"));
        }
    }

    @Test
    @DisplayName("scheduler: start runs ticks in the background, pause freezes them, resume continues")
    void schedulerControl() throws Exception {
        try (SimulationEngine e = new SimulationEngine(1, 20, false)) {
            e.start();
            Thread.sleep(500);
            long t1 = e.dataCenter().tick();
            assertTrue(t1 >= 3, "ticks: " + t1);
            e.pause();
            Thread.sleep(150);
            long t2 = e.dataCenter().tick();
            Thread.sleep(200);
            assertEquals(t2, e.dataCenter().tick());
            e.resume();
            Thread.sleep(300);
            assertTrue(e.dataCenter().tick() > t2);
            e.stop();
            assertEquals(SimulationEngine.RunState.STOPPED, e.state());
        }
    }

    @Test
    @DisplayName("reset returns to tick 0 but keeps the active policies")
    void reset() {
        try (SimulationEngine e = engine()) {
            steps(e, 10);
            long v = e.policy().version();
            e.reset();
            assertEquals(0, e.dataCenter().tick());
            assertEquals(0, e.controller().approvedCount());
            assertEquals(v, e.policy().version());
        }
    }

    @Test
    @DisplayName("random events are repeatable: the same seed produces the same event sequence")
    void injectorDeterministic() {
        List<String> a = events(77), b = events(77), c = events(78);
        assertEquals(a, b);
        assertFalse(a.isEmpty());
        assertFalse(a.equals(c));
    }

    private static List<String> events(long seed) {
        DataCenter dc = new DataCenter(seed);
        EventInjector inj = new EventInjector(dc, seed, 0.2);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            dc.advance();
            for (SimNote n : inj.maybeInject()) out.add(i + ":" + n.message());
        }
        return out;
    }

    // Partitions of minGapTicks: 0 (no spacing) | > 0 (events at least N ticks apart) | < 0 (rejected)
    @Test
    @DisplayName("event gap > 0: two random events are never closer than the gap")
    void injectorRespectsGap() {
        DataCenter dc = new DataCenter(5);
        EventInjector inj = new EventInjector(dc, 5, 1.0, 10);
        List<Integer> ticks = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            dc.advance();
            if (!inj.maybeInject().isEmpty()) ticks.add(i);
        }
        assertTrue(ticks.size() >= 5, "events still happen: " + ticks);
        for (int i = 1; i < ticks.size(); i++) assertTrue(ticks.get(i) - ticks.get(i - 1) >= 10, "gap violated: " + ticks);
    }

    @Test
    @DisplayName("event gap 0: with probability 1 an event can happen on consecutive ticks")
    void injectorNoGap() {
        DataCenter dc = new DataCenter(5);
        EventInjector inj = new EventInjector(dc, 5, 1.0, 0);
        int count = 0;
        for (int i = 0; i < 5; i++) { dc.advance(); if (!inj.maybeInject().isEmpty()) count++; }
        assertTrue(count >= 4, "expected an event nearly every tick, got " + count);
    }

    @Test
    @DisplayName("event gap < 0 is rejected")
    void injectorNegativeGap() {
        assertThrows(IllegalArgumentException.class, () -> new EventInjector(new DataCenter(1), 1, 0.5, -1));
    }

    @Test
    @DisplayName("long chaos run with random events: invariant never violated, system keeps functioning")
    void chaosRun() {
        try (SimulationEngine e = new SimulationEngine(2024, 1000, true)) {
            steps(e, 400);
            DataCenterSnapshot s = e.dataCenter().snapshot();
            assertEquals(400, s.tick());
            assertTrue(s.count(ServerStatus.ONLINE) >= 5);
            assertEquals(30, s.servers().stream().mapToInt(TelemetryRecord::workloadCount).sum()
                    - (int) e.dataCenter().serverIds().stream().flatMap(id -> e.dataCenter().workloadsOf(id).stream()).filter(w -> w.burst()).count());
            assertTrue(e.controller().approvedCount() > 20);
        }
    }
}
