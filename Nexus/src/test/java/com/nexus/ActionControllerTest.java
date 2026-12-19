package com.nexus;

import com.nexus.agents.ActionController;
import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.DataCenter;
import com.nexus.model.EventLevel;
import com.nexus.model.EventLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests of the validation / commit layer: every unsafe request must be rejected with a reason and logged. */
class ActionControllerTest {
    private DataCenter dc;
    private EventLog log;
    private ActionController ctl;

    @BeforeEach
    void setUp() {
        dc = new DataCenter(3);
        log = new EventLog(100);
        ctl = new ActionController(dc, log);
    }

    private ActionOutcome run(ActionKind k, String target, double amount) {
        return ctl.execute(new ActionRequest(dc.tick(), "T", 1, k, target, amount, "", "test"), "Test Agent");
    }

    @Test
    @DisplayName("valid cooling increase is committed and audited")
    void coolingApproved() {
        ActionOutcome o = run(ActionKind.INCREASE_COOLING, "A", 10);
        assertTrue(o.approved(), o.detail());
        assertEquals(55, dc.snapshot().zone("A").orElseThrow().coolingLevel(), 1e-9);
        assertEquals(EventLevel.ACTION, log.recent(1).get(0).level());
    }

    @Test
    @DisplayName("cooling at the limit, unknown zone, failed unit and out-of-range set are rejected")
    void coolingRejected() {
        assertFalse(run(ActionKind.SET_COOLING, "A", 5).approved());
        assertFalse(run(ActionKind.SET_COOLING, "Z", 50).approved());
        run(ActionKind.SET_COOLING, "A", 100);
        assertFalse(run(ActionKind.INCREASE_COOLING, "A", 5).approved());
        dc.failCooling("B", 10);
        ActionOutcome o = run(ActionKind.INCREASE_COOLING, "B", 5);
        assertFalse(o.approved());
        assertTrue(o.detail().contains("failed"));
        assertEquals(4, ctl.rejectedCount());
    }

    @Test
    @DisplayName("throttle below the minimum is a safety violation; valid throttle / release work")
    void throttle() {
        assertFalse(run(ActionKind.THROTTLE, "S01", 10).approved());
        assertTrue(run(ActionKind.THROTTLE, "S01", 60).approved());
        assertFalse(run(ActionKind.THROTTLE, "S01", 60).approved());      // unchanged
        assertTrue(run(ActionKind.UNTHROTTLE, "S01", 0).approved());
        assertFalse(run(ActionKind.UNTHROTTLE, "S01", 0).approved());     // not throttled
    }

    @Test
    @DisplayName("restart is only allowed for failed servers after the minimum downtime")
    void restart() {
        assertFalse(run(ActionKind.RESTART_SERVER, "S01", 0).approved());
        dc.failServer("S01");
        assertFalse(run(ActionKind.RESTART_SERVER, "S01", 0).approved());  // too early
        dc.advance(); dc.advance();
        assertTrue(run(ActionKind.RESTART_SERVER, "S01", 0).approved());
        assertFalse(run(ActionKind.RESTART_COOLING, "A", 0).approved());   // not failed
        dc.failCooling("A", 20);
        assertTrue(run(ActionKind.RESTART_COOLING, "A", 0).approved());
    }

    @Test
    @DisplayName("migration is delegated to the atomic ADT operation")
    void migrate() {
        ActionOutcome o = run(ActionKind.MIGRATE, "S01", 0);
        assertTrue(o.approved(), o.detail());
        assertEquals(2, dc.workloadsOf("S01").size());
    }

    @Test
    @DisplayName("alerts are always approved")
    void alerts() {
        ActionOutcome o = ctl.execute(new ActionRequest(0, "P", 1, ActionKind.ALERT, "S01", 0, "hi", "x"), "Monitoring Agent");
        assertTrue(o.approved());
    }

    @Test
    @DisplayName("repeated identical rejections are counted every time but logged once per window")
    void rejectionLogRateLimit() {
        for (int i = 0; i < 5; i++) run(ActionKind.UNTHROTTLE, "S01", 0);
        assertEquals(5, ctl.rejectedCount());
        long rejectedEvents = log.recent(50).stream().filter(e -> e.level() == EventLevel.REJECTED).count();
        assertEquals(1, rejectedEvents);
        assertEquals(5L, ctl.reasonCounts().values().iterator().next().longValue());
    }

    @Test
    @DisplayName("reset clears counters")
    void reset() {
        run(ActionKind.INCREASE_COOLING, "A", 5);
        ctl.reset();
        assertEquals(0, ctl.approvedCount());
    }
}
