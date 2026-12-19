package com.nexus.agents;

import com.nexus.model.ActionOutcome;
import com.nexus.model.ActionRequest;
import com.nexus.model.AgentType;

import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Base class of all agents. Each agent owns a dedicated daemon thread that consumes {@link Job}s from its private
 * inbox (message passing). The only shared mutable object an agent touches is the {@link ActionController}, which is
 * thread-safe by construction.
 */
public abstract class Agent implements Runnable {
    /**
     * A unit of work for an agent.
     *
     * @param request the action to perform
     * @param latch   counted down when the job is finished (tick barrier)
     * @param sink    outcomes are added here (thread-safe queue)
     */
    public record Job(ActionRequest request, CountDownLatch latch, Queue<ActionOutcome> sink) { }

    protected final AgentType type;
    protected final ActionController controller;
    private final LinkedBlockingQueue<Job> inbox = new LinkedBlockingQueue<>();
    private final AtomicLong received = new AtomicLong();
    private final AtomicLong approved = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    private volatile String last = "—";
    private volatile boolean busy;
    private volatile boolean running;
    private Thread thread;

    protected Agent(AgentType type, ActionController controller) {
        this.type = type;
        this.controller = controller;
    }

    /** Starts the agent thread. Idempotent. */
    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this, "nexus-" + type.name().toLowerCase() + "-agent");
        thread.setDaemon(true);
        thread.start();
    }

    /** Stops the agent thread. */
    public synchronized void shutdown() {
        running = false;
        if (thread != null) thread.interrupt();
    }

    /**
     * Enqueues a job. Thread-safe, never blocks.
     *
     * @param job non-null job
     */
    public void submit(Job job) {
        received.incrementAndGet();
        inbox.add(job);
    }

    @Override
    public void run() {
        while (running) {
            Job job;
            try {
                job = inbox.poll(250, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (job == null) continue;
            busy = true;
            ActionOutcome outcome;
            try {
                outcome = handle(job.request());
            } catch (RuntimeException ex) {                       // an agent bug must never kill the thread
                outcome = new ActionOutcome(job.request(), false, "agent error: " + ex, type.displayName());
            }
            if (outcome.approved()) approved.incrementAndGet(); else rejected.incrementAndGet();
            last = (outcome.approved() ? "✓ " : "✗ ") + outcome.detail();
            job.sink().add(outcome);
            job.latch().countDown();
            busy = false;
        }
    }

    /**
     * Executes one request. Subclasses add domain-specific pre-checks and then delegate to the controller.
     *
     * @param r the request to handle
     * @return the outcome, never null
     */
    protected ActionOutcome handle(ActionRequest r) {
        return controller.execute(r, type.displayName());
    }

    public AgentType type() { return type; }
    public String threadName() { return thread == null ? "-" : thread.getName(); }
    public int queueDepth() { return inbox.size(); }
    public long receivedCount() { return received.get(); }
    public long approvedCount() { return approved.get(); }
    public long rejectedCount() { return rejected.get(); }
    public String lastAction() { return last; }
    public boolean isBusy() { return busy; }

    /** Clears statistics (not the thread). */
    public void resetStats() {
        received.set(0); approved.set(0); rejected.set(0); last = "—";
    }
}
