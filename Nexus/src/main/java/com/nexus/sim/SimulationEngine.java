package com.nexus.sim;

import com.nexus.agents.Agent;
import com.nexus.agents.ActionController;
import com.nexus.agents.BusMessage;
import com.nexus.agents.CoolingAgent;
import com.nexus.agents.EventBus;
import com.nexus.agents.MonitoringAgent;
import com.nexus.agents.PowerAgent;
import com.nexus.agents.RecoveryAgent;
import com.nexus.agents.WorkloadAgent;
import com.nexus.agents.ZoneAgentWorker;
import com.nexus.dsl.Ast;
import com.nexus.dsl.DefaultPolicies;
import com.nexus.dsl.ParseResult;
import com.nexus.dsl.PolicyEngine;
import com.nexus.dsl.PolicyParser;
import com.nexus.model.ActionKind;
import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;
import com.nexus.model.DataCenter;
import com.nexus.model.DataCenterSnapshot;
import com.nexus.model.EventLevel;
import com.nexus.model.EventLog;
import com.nexus.model.SimNote;
import com.nexus.model.ZoneTelemetry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Orchestrates the whole system. One call to {@link #step()} executes the nine-step workflow of the proposal:
 *
 * <ol>
 *   <li><b>Scheduler tick</b> &ndash; physics update of the environment (+ injected events);</li>
 *   <li><b>Immutable snapshot</b> &ndash; telemetry is frozen into a {@link DataCenterSnapshot};</li>
 *   <li><b>Parallel policy evaluation</b> &ndash; one {@link ZoneAgentWorker} per cooling zone plus the observing agents run
 *       concurrently on a thread pool; they only read immutable data;</li>
 *   <li><b>Message bus &amp; merge</b> &ndash; observations are published / consumed, requests are ordered by priority,
 *       de-duplicated and conflicts are resolved;</li>
 *   <li><b>Agent dispatch, validation, commit</b> &ndash; each request is sent to the owning agent thread, which asks the
 *       {@link ActionController} to validate and commit it against the shared {@link DataCenter};</li>
 *   <li><b>Feedback</b> &ndash; results are logged and the next tick sees the effect of accepted actions.</li>
 * </ol>
 *
 * <p>{@code step()} is synchronised, so the scheduler thread and tests/API threads cannot interleave two ticks.</p>
 */
public final class SimulationEngine implements AutoCloseable {

    /** Run state of the scheduler. */
    public enum RunState { STOPPED, RUNNING, PAUSED }

    /** Policy text together with its parsed program. */
    public record PolicyState(String text, Ast.Program program, long version) { }

    /** Timing of one pipeline stage. */
    public record StageMetric(String name, long lastMicros, long avgMicros) { }

    /** Human readable names of the six measured pipeline stages. */
    public static final List<String> STAGE_NAMES = List.of(
            "Scheduler tick · physics", "Immutable snapshot", "Parallel policy evaluation",
            "Message bus & conflict merge", "Agent dispatch · validate · commit", "Feedback · history · log");

    private static final int HISTORY = 180;
    /** Default minimum gap between random events: 10 ticks = 10 s at 1x speed, so a human can follow each incident. */
    public static final int DEFAULT_EVENT_GAP_TICKS = 10;

    private final long seed;
    private final DataCenter dc;
    private final EventLog log = new EventLog(800);
    private final EventBus bus = new EventBus();
    private final ActionController controller;
    private final MonitoringAgent monitoring;
    private final CoolingAgent cooling;
    private final WorkloadAgent workload;
    private final PowerAgent power;
    private final RecoveryAgent recovery;
    private final Map<AgentType, Agent> agents = new EnumMap<>(AgentType.class);
    private final PolicyEngine.Stats policyStats = new PolicyEngine.Stats();
    private final EventInjector injector;

    private final ExecutorService pool;
    private final ScheduledExecutorService scheduler;
    private ScheduledFuture<?> future;

    private final Object stepLock = new Object();
    private volatile RunState state = RunState.STOPPED;
    private volatile long tickMillis;
    private volatile boolean autoEvents;
    private volatile PolicyState policy;
    private final long[] lastMicros = new long[STAGE_NAMES.size()];
    private final double[] avgMicros = new double[STAGE_NAMES.size()];
    private final Deque<HistoryPoint> history = new ArrayDeque<>();
    private final AtomicLong parallelTasks = new AtomicLong();
    private final AtomicLong stepsRun = new AtomicLong();
    private volatile int lastWorkerCount;

    /**
     * Creates the engine in STOPPED state. Agent threads are started immediately; the scheduler only when {@link #start()} is called.
     *
     * @param seed       random seed for repeatable simulations
     * @param tickMillis real time between ticks, &gt;= 10
     * @param autoEvents whether random abnormal events are generated
     * @throws IllegalArgumentException if tickMillis &lt; 10
     */
    public SimulationEngine(long seed, long tickMillis, boolean autoEvents) {
        if (tickMillis < 10) throw new IllegalArgumentException("tickMillis < 10");
        this.seed = seed;
        this.tickMillis = tickMillis;
        this.autoEvents = autoEvents;
        this.dc = new DataCenter(seed);
        this.controller = new ActionController(dc, log);
        this.monitoring = new MonitoringAgent(controller);
        this.cooling = new CoolingAgent(controller);
        this.workload = new WorkloadAgent(controller);
        this.power = new PowerAgent(controller);
        this.recovery = new RecoveryAgent(controller);
        for (Agent a : List.of(monitoring, cooling, workload, power, recovery)) {
            agents.put(a.type(), a);
            a.start();
        }
        this.injector = new EventInjector(dc, seed, 0.25, DEFAULT_EVENT_GAP_TICKS);
        this.pool = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "nexus-zone-worker-" + System.nanoTime() % 1000);
            t.setDaemon(true);
            return t;
        });
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "nexus-scheduler");
            t.setDaemon(true);
            return t;
        });
        ParseResult initial = PolicyParser.parse(DefaultPolicies.TEXT);
        if (!initial.ok()) throw new IllegalStateException("default policies invalid: " + initial.diagnostics());
        this.policy = new PolicyState(DefaultPolicies.TEXT, initial.program(), 1);
        log.append(0, EventLevel.INFO, "Simulation", "", "NEXUS ready: 5 racks, 10 servers, 3 cooling zones, " + initial.program().policies().size() + " policies loaded");
    }

    // ------------------------------------------------------------------------------------------ pipeline
    /**
     * Executes one full tick of the pipeline synchronously.
     *
     * @return the snapshot taken at the start of the decision phase (before this tick's actions were committed)
     * @post tick advanced by one; every request produced in this tick has been validated and either committed or rejected
     */
    public DataCenterSnapshot step() {
        synchronized (stepLock) {
            long t0 = System.nanoTime();
            List<SimNote> notes = new ArrayList<>(dc.advance());
            if (autoEvents) notes.addAll(injector.maybeInject());
            long tick = dc.tick();
            for (SimNote n : notes) log.append(tick, n.level(), "Simulation", n.target(), n.message());
            long t1 = System.nanoTime();

            DataCenterSnapshot snap = dc.snapshot();
            long t2 = System.nanoTime();

            PolicyState ps = policy;
            List<Callable<List<ActionRequest>>> tasks = new ArrayList<>();
            List<ZoneTelemetry> zones = snap.zones();
            for (int i = 0; i < zones.size(); i++) {
                tasks.add(new ZoneAgentWorker(ps.program(), snap, zones.get(i).zoneId(), i == 0, policyStats));
            }
            lastWorkerCount = zones.size();
            tasks.add(() -> monitoring.observe(snap, bus));
            tasks.add(() -> power.observe(snap, bus));
            tasks.add(() -> recovery.observe(snap, bus));
            List<ActionRequest> requests = new ArrayList<>();
            try {
                for (Future<List<ActionRequest>> f : pool.invokeAll(tasks, 5, TimeUnit.SECONDS)) {
                    try {
                        requests.addAll(f.get());
                    } catch (ExecutionException | CancellationException ex) {
                        log.append(tick, EventLevel.WARN, "Engine", "", "worker task failed: " + ex);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return snap;
            }
            parallelTasks.addAndGet(tasks.size());
            long t3 = System.nanoTime();

            List<BusMessage> messages = bus.drain();
            monitoring.consume(messages, log);
            requests.addAll(cooling.react(messages, tick));
            List<ActionRequest> merged = mergeAndResolve(requests, tick);
            long t4 = System.nanoTime();

            List<ActionOutcome> outcomes = dispatch(merged, tick);
            long t5 = System.nanoTime();

            int ok = 0, bad = 0;
            for (ActionOutcome o : outcomes) {
                if (o.request().kind() == ActionKind.ALERT) continue;
                if (o.approved()) ok++; else bad++;
            }
            List<Double> coolLevels = snap.zones().stream().map(ZoneTelemetry::coolingLevel).toList();
            synchronized (history) {
                history.addLast(new HistoryPoint(tick, snap.avgTemp(), snap.maxTemp(), snap.totalPowerWatts(), snap.avgCpu(), ok, bad, coolLevels));
                while (history.size() > HISTORY) history.removeFirst();
            }
            long t6 = System.nanoTime();
            rec(0, t1 - t0); rec(1, t2 - t1); rec(2, t3 - t2); rec(3, t4 - t3); rec(4, t5 - t4); rec(5, t6 - t5);
            stepsRun.incrementAndGet();
            return snap;
        }
    }

    private void rec(int stage, long nanos) {
        long micros = nanos / 1000;
        lastMicros[stage] = micros;
        avgMicros[stage] = avgMicros[stage] == 0 ? micros : avgMicros[stage] * 0.85 + micros * 0.15;
    }

    /** Sorts by priority, removes duplicates and resolves cooling conflicts (raising cooling beats lowering it). */
    private List<ActionRequest> mergeAndResolve(List<ActionRequest> requests, long tick) {
        List<ActionRequest> sorted = new ArrayList<>(requests);
        sorted.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
        Set<String> seen = new HashSet<>();
        Set<String> zonesRaised = new HashSet<>();
        for (ActionRequest r : sorted) {
            if (r.kind() == ActionKind.INCREASE_COOLING || r.kind() == ActionKind.SET_COOLING) zonesRaised.add(r.targetId());
        }
        List<ActionRequest> out = new ArrayList<>();
        for (ActionRequest r : sorted) {
            if (!seen.add(r.key())) continue;
            if (r.kind() == ActionKind.DECREASE_COOLING && zonesRaised.contains(r.targetId())) {
                controller.reject(r, "Policy Engine", "conflicting action suppressed: cooling is being raised in the same tick (safety first)");
                continue;
            }
            out.add(r);
        }
        return out;
    }

    private List<ActionOutcome> dispatch(List<ActionRequest> requests, long tick) {
        if (requests.isEmpty()) return List.of();
        CountDownLatch latch = new CountDownLatch(requests.size());
        ConcurrentLinkedQueue<ActionOutcome> sink = new ConcurrentLinkedQueue<>();
        for (ActionRequest r : requests) agents.get(r.kind().owner()).submit(new Agent.Job(r, latch, sink));
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) log.append(tick, EventLevel.WARN, "Engine", "", "agents did not finish in time (" + latch.getCount() + " pending)");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new ArrayList<>(sink);
    }

    // ------------------------------------------------------------------------------------------ scheduler control
    private void tickSafe() {
        if (state != RunState.RUNNING) return;
        try {
            step();
        } catch (Throwable t) {
            log.append(dc.tick(), EventLevel.WARN, "Engine", "", "tick failed: " + t);
        }
    }

    /** Starts (or restarts) periodic execution. */
    public synchronized void start() {
        state = RunState.RUNNING;
        if (future == null || future.isCancelled()) future = scheduler.scheduleWithFixedDelay(this::tickSafe, 0, tickMillis, TimeUnit.MILLISECONDS);
    }

    /** Pauses: ticks are skipped but the scheduler stays armed. */
    public synchronized void pause() { if (state == RunState.RUNNING) state = RunState.PAUSED; }

    /** Resumes after a pause (or starts if stopped). */
    public synchronized void resume() {
        if (state == RunState.PAUSED) state = RunState.RUNNING; else if (state == RunState.STOPPED) start();
    }

    /** Stops periodic execution; state is kept. */
    public synchronized void stop() {
        state = RunState.STOPPED;
        if (future != null) { future.cancel(false); future = null; }
    }

    /**
     * Changes the real-time tick period.
     *
     * @param millis new period, &gt;= 10
     * @throws IllegalArgumentException if millis &lt; 10
     */
    public synchronized void setTickMillis(long millis) {
        if (millis < 10) throw new IllegalArgumentException("tickMillis < 10");
        this.tickMillis = millis;
        if (future != null) {
            future.cancel(false);
            future = scheduler.scheduleWithFixedDelay(this::tickSafe, millis, millis, TimeUnit.MILLISECONDS);
        }
    }

    /** @param on whether random abnormal events are generated */
    public void setAutoEvents(boolean on) { this.autoEvents = on; }

    /**
     * Sets the minimum number of ticks between two random events.
     *
     * @param ticks gap in ticks, 0..600
     * @throws IllegalArgumentException if ticks is outside 0..600
     */
    public void setEventGapTicks(int ticks) {
        if (ticks < 0 || ticks > 600) throw new IllegalArgumentException("event gap must be 0..600 ticks");
        injector.setMinGapTicks(ticks);
    }

    /** @return minimum number of ticks between two random events */
    public int eventGapTicks() { return injector.minGapTicks(); }

    /** Resets the environment, counters and logs (the active policies are kept). */
    public void reset() {
        synchronized (stepLock) {
            dc.reinitialize(seed);
            injector.reseed(seed);
            log.clear();
            controller.reset();
            agents.values().forEach(Agent::resetStats);
            policyStats.reset();
            synchronized (history) { history.clear(); }
            bus.drain();
            log.append(0, EventLevel.INFO, "Simulation", "", "Simulation reset");
        }
    }

    // ------------------------------------------------------------------------------------------ policies / commands
    /**
     * Parses and, if valid, activates a policy script. A script with errors is rejected and the previous policies stay active.
     *
     * @param text script, non-null
     * @return parse result with diagnostics
     */
    public ParseResult applyPolicy(String text) {
        ParseResult r = PolicyParser.parse(text);
        if (r.ok()) {
            synchronized (stepLock) {
                policy = new PolicyState(text, r.program(), policy.version() + 1);
                policyStats.reset();
            }
            log.append(dc.tick(), EventLevel.INFO, "Policy Engine", "", "Policy script v" + policy.version() + " activated (" + r.program().policies().size() + " policies)");
        } else {
            log.append(dc.tick(), EventLevel.WARN, "Policy Engine", "", "Policy script rejected: " + r.diagnostics().size()
                    + " error(s); previous policies stay active");
        }
        return r;
    }

    /**
     * Injects an abnormal event now.
     *
     * @param type   event type
     * @param target server/zone id or null for random
     * @return description
     */
    public String inject(InjectionType type, String target) {
        synchronized (stepLock) {
            String msg = injector.inject(type, target);
            injector.markInjected();
            log.append(dc.tick(), EventLevel.WARN, "Simulation", target == null ? "" : target, "Operator injected " + msg);
            return msg;
        }
    }

    /**
     * Executes an operator command through the same validation path as agent actions.
     *
     * @param kind   action kind
     * @param target server or zone id
     * @param amount numeric parameter
     * @return outcome
     */
    public ActionOutcome command(ActionKind kind, String target, double amount) {
        ActionRequest r = new ActionRequest(dc.tick(), "", 1000, kind, target, amount, "", "Operator");
        return controller.execute(r, "Operator");
    }

    // ------------------------------------------------------------------------------------------ accessors
    public DataCenter dataCenter() { return dc; }
    public EventLog eventLog() { return log; }
    public ActionController controller() { return controller; }
    public EventBus bus() { return bus; }
    public PolicyEngine.Stats policyStats() { return policyStats; }
    public PolicyState policy() { return policy; }
    public RunState state() { return state; }
    public long tickMillis() { return tickMillis; }
    public boolean autoEvents() { return autoEvents; }
    public long seed() { return seed; }
    public long parallelTasks() { return parallelTasks.get(); }
    public long stepsRun() { return stepsRun.get(); }
    public int zoneWorkerCount() { return lastWorkerCount; }
    public int poolSize() { return 4; }

    /** @return the five agents in a fixed order */
    public List<Agent> agentList() {
        return List.of(monitoring, cooling, workload, power, recovery);
    }

    /** @return timing of each pipeline stage */
    public List<StageMetric> stageMetrics() {
        synchronized (stepLock) {
            List<StageMetric> out = new ArrayList<>();
            for (int i = 0; i < STAGE_NAMES.size(); i++) out.add(new StageMetric(STAGE_NAMES.get(i), lastMicros[i], Math.round(avgMicros[i])));
            return Collections.unmodifiableList(out);
        }
    }

    /** @return copy of the rolling history, oldest first */
    public List<HistoryPoint> history() {
        synchronized (history) { return List.copyOf(history); }
    }

    @Override
    public void close() {
        stop();
        agents.values().forEach(Agent::shutdown);
        pool.shutdownNow();
        scheduler.shutdownNow();
    }
}
