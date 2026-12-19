package com.nexus;

import com.nexus.model.CoolingChange;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.MigrationResult;
import com.nexus.model.ServerStatus;
import com.nexus.model.SimNote;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.Workload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * White-box tests of the {@link DataCenter} ADT: representation invariant (checkRep is invoked through
 * {@code assert} inside every public method, so any violation raises AssertionError), rep-exposure audit,
 * immutability of snapshots and boundary values of the validated commands.
 */
class DataCenterTest {
    private DataCenter dc;

    @BeforeEach
    void setUp() {
        dc = new DataCenter(7);
    }

    private static int totalWorkloads(DataCenterSnapshot s) {
        return s.servers().stream().mapToInt(TelemetryRecord::workloadCount).sum();
    }

    @Test
    @DisplayName("initial model: 5 racks, 10 servers, 3 zones, 30 workloads")
    void initialModel() {
        DataCenterSnapshot s = dc.snapshot();
        assertEquals(10, s.servers().size());
        assertEquals(5, s.racks().size());
        assertEquals(3, s.zones().size());
        assertEquals(30, totalWorkloads(s));
        assertEquals(0, s.tick());
    }

    @Test
    @DisplayName("assertions are enabled so that checkRep() is really executed")
    void assertionsOn() {
        assertTrue(DataCenter.assertionsEnabled(), "run tests with -ea (surefire does this by default)");
        long before = DataCenter.checkRepCalls();
        dc.snapshot();
        assertTrue(DataCenter.checkRepCalls() > before);
    }

    @Test
    @DisplayName("invariant holds over many physics steps and random commands")
    void invariantOverTime() {
        for (int i = 0; i < 300; i++) {
            dc.advance();
            if (i % 17 == 0) dc.injectSpike("S0" + (1 + i % 9), 40);
            if (i % 23 == 0) dc.injectSurge("S0" + (1 + i % 9), 60, 10);
            if (i % 29 == 0) dc.adjustCooling("A", 7);
        }
        assertEquals(300, dc.snapshot().tick());
    }

    @Test
    @DisplayName("rep exposure: snapshot and query results cannot modify the ADT")
    void repExposure() {
        DataCenterSnapshot s = dc.snapshot();
        assertThrows(UnsupportedOperationException.class, () -> s.servers().clear());
        assertThrows(UnsupportedOperationException.class, () -> s.zones().remove(0));
        assertThrows(UnsupportedOperationException.class, () -> s.racks().clear());
        assertThrows(UnsupportedOperationException.class, () -> s.zones().get(0).serverIds().add("S99"));
        List<Workload> w = dc.workloadsOf("S01");
        assertThrows(UnsupportedOperationException.class, () -> w.clear());
        assertThrows(UnsupportedOperationException.class, () -> dc.serverIds().clear());
        assertThrows(UnsupportedOperationException.class, () -> dc.topology().nodes().clear());
        assertEquals(3, dc.workloadsOf("S01").size());
    }

    @Test
    @DisplayName("snapshots are frozen: later mutation does not change an earlier snapshot")
    void snapshotImmutable() {
        DataCenterSnapshot before = dc.snapshot();
        double coolingBefore = before.zones().get(0).coolingLevel();
        dc.setCooling("A", 90);
        dc.injectSpike("S01", 30);
        dc.advance();
        assertEquals(coolingBefore, before.zones().get(0).coolingLevel(), 1e-9);
        assertEquals(0, before.tick());
        assertNotSame(before, dc.snapshot());
    }

    @Test
    @DisplayName("cooling limits: boundary values 10 and 100 accepted, just outside rejected")
    void coolingBoundaries() {
        dc.setCooling("A", 10);
        dc.setCooling("A", 100);
        assertThrows(IllegalArgumentException.class, () -> dc.setCooling("A", 9.99));
        assertThrows(IllegalArgumentException.class, () -> dc.setCooling("A", 100.01));
        assertThrows(IllegalArgumentException.class, () -> dc.setCooling("Z", 50));
        CoolingChange c = dc.adjustCooling("B", 1000);
        assertEquals(100, c.newLevel(), 1e-9);
        assertFalse(dc.adjustCooling("B", 5).changed());
        assertEquals(10, dc.adjustCooling("B", -1000).newLevel(), 1e-9);
    }

    @Test
    @DisplayName("a failed cooling unit rejects commands until restored")
    void coolingFailure() {
        dc.failCooling("A", 30);
        assertThrows(IllegalStateException.class, () -> dc.setCooling("A", 60));
        assertThrows(IllegalStateException.class, () -> dc.adjustCooling("A", 5));
        assertThrows(IllegalStateException.class, () -> dc.failCooling("A", 5));
        dc.restoreCooling("A");
        dc.setCooling("A", 60);
        assertThrows(IllegalStateException.class, () -> dc.restoreCooling("A"));
    }

    @Test
    @DisplayName("loss of cooling heats the zone up")
    void coolingFailureHeats() {
        double before = dc.snapshot().zone("A").orElseThrow().maxTemp();
        dc.failCooling("A", 100);
        for (int i = 0; i < 30; i++) dc.advance();
        assertTrue(dc.snapshot().zone("A").orElseThrow().maxTemp() > before + 15);
    }

    @Test
    @DisplayName("throttle boundaries and state checks")
    void throttle() {
        assertEquals(100, dc.setThrottle("S01", 20), 1e-9);
        dc.setThrottle("S01", 100);
        assertThrows(IllegalArgumentException.class, () -> dc.setThrottle("S01", 19.9));
        assertThrows(IllegalArgumentException.class, () -> dc.setThrottle("S01", 100.1));
        dc.failServer("S02");
        assertThrows(IllegalStateException.class, () -> dc.setThrottle("S02", 50));
    }

    @Test
    @DisplayName("migration keeps every workload on exactly one server")
    void migrationConserves() {
        MigrationResult r = dc.migrateOne("S01");
        assertTrue(r.moved(), r.reason());
        assertEquals(2, dc.workloadsOf("S01").size());
        assertEquals(30, totalWorkloads(dc.snapshot()));
        assertEquals("S01", r.route().get(0));
        assertEquals(r.to(), r.route().get(r.route().size() - 1));
    }

    @Test
    @DisplayName("migration cooldown and unknown / empty sources")
    void migrationRules() {
        assertTrue(dc.migrateOne("S01").moved());
        MigrationResult again = dc.migrateOne("S01");
        assertFalse(again.moved());
        assertTrue(again.reason().contains("cooldown"));
        assertThrows(IllegalArgumentException.class, () -> dc.migrateOne("S99"));
    }

    @Test
    @DisplayName("no migration target when every other server is hot")
    void noTarget() {
        for (int i = 2; i <= 10; i++) dc.injectSpike(String.format("S%02d", i), 60);
        MigrationResult r = dc.migrateOne("S01");
        assertFalse(r.moved());
        assertTrue(r.reason().contains("no eligible"));
    }

    @Test
    @DisplayName("server failure, minimum downtime, reboot and return to service")
    void failureAndRestart() {
        dc.failServer("S03");
        assertThrows(IllegalStateException.class, () -> dc.restartServer("S03"));   // downtime 0 < minimum
        dc.advance(); dc.advance();
        dc.restartServer("S03");
        assertEquals(ServerStatus.REBOOTING, dc.snapshot().server("S03").orElseThrow().status());
        for (int i = 0; i < 6; i++) dc.advance();
        assertEquals(ServerStatus.ONLINE, dc.snapshot().server("S03").orElseThrow().status());
        assertThrows(IllegalStateException.class, () -> dc.restartServer("S03"));
    }

    @Test
    @DisplayName("hardware thermal protection trips an overheated server")
    void thermalTrip() {
        dc.injectSpike("S05", 95);
        List<SimNote> notes = dc.advance();
        assertEquals(ServerStatus.FAILED, dc.snapshot().server("S05").orElseThrow().status());
        assertTrue(notes.stream().anyMatch(n -> n.message().contains("Thermal protection")));
    }

    @Test
    @DisplayName("burst workloads expire")
    void burstExpires() {
        dc.injectSurge("S01", 50, 3);
        assertEquals(4, dc.workloadsOf("S01").size());
        for (int i = 0; i < 4; i++) dc.advance();
        assertEquals(3, dc.workloadsOf("S01").size());
    }

    @Test
    @DisplayName("reinitialize restores the initial state")
    void reinitialize() {
        for (int i = 0; i < 20; i++) dc.advance();
        dc.failServer("S01");
        dc.reinitialize(7);
        assertEquals(0, dc.snapshot().tick());
        assertEquals(10, dc.snapshot().count(ServerStatus.ONLINE));
    }
}
