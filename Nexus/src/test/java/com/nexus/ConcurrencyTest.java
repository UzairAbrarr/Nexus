package com.nexus;

import com.nexus.agents.BusMessage;
import com.nexus.agents.EventBus;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.EventLevel;
import com.nexus.model.EventLog;
import com.nexus.model.SimEvent;
import com.nexus.model.TelemetryRecord;
import com.nexus.model.ZoneTelemetry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Thread-safety evidence. These tests start many threads at the same instant (start latch) and verify that
 * (1) no update is lost, (2) a reader never observes a half-finished migration and (3) the representation invariant
 * still holds afterwards ({@code advance()} and {@code snapshot()} run {@code assert checkRep()}).
 */
class ConcurrencyTest {

    private static int totalWorkloads(DataCenterSnapshot s) {
        return s.servers().stream().mapToInt(TelemetryRecord::workloadCount).sum();
    }

    private static void runAll(List<Runnable> tasks) throws InterruptedException {
        CountDownLatch go = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (Runnable r : tasks) {
            Thread t = new Thread(() -> {
                try { go.await(); } catch (InterruptedException e) { return; }
                r.run();
            });
            threads.add(t);
            t.start();
        }
        go.countDown();
        for (Thread t : threads) t.join(30_000);
    }

    @Test
    @DisplayName("no lost updates: 6 threads x 10 increments of +1 cooling give exactly +60 (read-modify-write is atomic)")
    void noLostUpdates() throws Exception {
        DataCenter dc = new DataCenter(1);
        dc.setCooling("A", 10);
        List<Runnable> tasks = new ArrayList<>();
        for (int t = 0; t < 6; t++) tasks.add(() -> { for (int i = 0; i < 10; i++) dc.adjustCooling("A", 1); });
        runAll(tasks);
        assertEquals(70, dc.snapshot().zone("A").orElseThrow().coolingLevel(), 1e-9);
    }

    @Test
    @DisplayName("stress: concurrent migrations, cooling and throttle changes keep the invariant and conserve workloads")
    void stress() throws Exception {
        DataCenter dc = new DataCenter(5);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Runnable> tasks = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            final int seed = t;
            tasks.add(() -> {
                Random rnd = new Random(seed);
                try {
                    for (int i = 0; i < 400; i++) {
                        String sid = String.format("S%02d", 1 + rnd.nextInt(10));
                        switch (rnd.nextInt(5)) {
                            case 0 -> dc.migrateOne(sid);
                            case 1 -> dc.adjustCooling(String.valueOf("ABC".charAt(rnd.nextInt(3))), rnd.nextInt(21) - 10);
                            case 2 -> { try { dc.setThrottle(sid, 20 + rnd.nextInt(81)); } catch (IllegalStateException ignored) { } }
                            case 3 -> dc.snapshot();
                            default -> dc.advance();
                        }
                    }
                } catch (Throwable ex) {
                    errors.add(ex);
                }
            });
        }
        runAll(tasks);
        assertTrue(errors.isEmpty(), "unexpected failures (an AssertionError means the RI was violated): " + errors);
        DataCenterSnapshot s = dc.snapshot();
        assertEquals(30, totalWorkloads(s) - burstCount(dc));
        for (ZoneTelemetry z : s.zones()) assertTrue(z.coolingLevel() >= 10 && z.coolingLevel() <= 100);
    }

    private static int burstCount(DataCenter dc) {
        return (int) dc.serverIds().stream().flatMap(id -> dc.workloadsOf(id).stream()).filter(w -> w.burst()).count();
    }

    @Test
    @DisplayName("readers never see a half-finished migration (every snapshot holds exactly 30 workloads)")
    void atomicVisibility() throws Exception {
        DataCenter dc = new DataCenter(9);
        AtomicBoolean stop = new AtomicBoolean();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Runnable> tasks = new ArrayList<>();
        tasks.add(() -> {
            try {
                for (int i = 0; i < 1500; i++) dc.migrateOne(String.format("S%02d", 1 + i % 10));
            } catch (Throwable t) { errors.add(t); }
            stop.set(true);
        });
        for (int r = 0; r < 4; r++) tasks.add(() -> {
            try {
                while (!stop.get()) {
                    int n = totalWorkloads(dc.snapshot());
                    if (n != 30) errors.add(new AssertionError("torn read: " + n + " workloads"));
                }
            } catch (Throwable t) { errors.add(t); }
        });
        runAll(tasks);
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    @DisplayName("EventLog: concurrent appends get unique, strictly increasing sequence numbers")
    void eventLogConcurrent() throws Exception {
        EventLog log = new EventLog(300);
        List<Runnable> tasks = new ArrayList<>();
        for (int t = 0; t < 8; t++) tasks.add(() -> { for (int i = 0; i < 500; i++) log.append(i, EventLevel.INFO, "t", "", "m"); });
        runAll(tasks);
        assertEquals(4000, log.totalAppended());
        assertEquals(300, log.size());
        List<SimEvent> recent = log.recent(300);
        for (int i = 1; i < recent.size(); i++) assertTrue(recent.get(i - 1).seq() > recent.get(i).seq());
    }

    @Test
    @DisplayName("EventBus: no message is lost under concurrent publishing")
    void busConcurrent() throws Exception {
        EventBus bus = new EventBus();
        List<Runnable> tasks = new ArrayList<>();
        for (int t = 0; t < 8; t++) tasks.add(() -> { for (int i = 0; i < 1000; i++) bus.publish(new BusMessage(i, "X", EventLevel.INFO, "s", "A", "m")); });
        runAll(tasks);
        assertEquals(8000, bus.drain().size());
        assertEquals(8000, bus.publishedCount());
    }
}
