# Agent – abstract active object

## Purpose
Base class of the five agents: one thread + private inbox (message passing).

## State
`type, controller, LinkedBlockingQueue<Job> inbox, AtomicLong received/approved/rejected, volatile last, busy, running, Thread thread`
`record Job(ActionRequest request, CountDownLatch latch, Queue<ActionOutcome> sink)`

## Logic
```
start():    synchronized, idempotent; daemon thread "nexus-<type>-agent"
shutdown(): running = false; interrupt
submit(job): received++; inbox.add(job)            // thread-safe, non-blocking
run():
    while running:
        job = inbox.poll(250 ms); if null continue
        busy = true
        try outcome = handle(job.request)
        catch RuntimeException -> outcome = rejected("agent error: …")   // thread never dies
        update counters, last
        job.sink.add(outcome); job.latch.countDown(); busy = false
handle(r): controller.execute(r, displayName)      // subclasses add pre-checks
```

## Concepts
Message passing, thread confinement of agent-private work, fault containment. **Tests:** via SimulationIntegrationTest.
