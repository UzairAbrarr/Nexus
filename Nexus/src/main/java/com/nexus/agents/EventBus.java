package com.nexus.agents;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free multi-producer queue through which observing agents publish messages that other agents consume in the
 * next pipeline phase. Producers run concurrently; the engine drains the queue single-threaded between phases.
 */
public final class EventBus {
    private final ConcurrentLinkedQueue<BusMessage> queue = new ConcurrentLinkedQueue<>();
    private final AtomicLong published = new AtomicLong();

    /**
     * Publishes a message. Thread-safe.
     *
     * @param m non-null message
     */
    public void publish(BusMessage m) {
        queue.add(java.util.Objects.requireNonNull(m));
        published.incrementAndGet();
    }

    /** @return all queued messages in publication order and empties the queue (unmodifiable copy) */
    public List<BusMessage> drain() {
        List<BusMessage> out = new ArrayList<>();
        BusMessage m;
        while ((m = queue.poll()) != null) out.add(m);
        return List.copyOf(out);
    }

    /** @return total messages ever published */
    public long publishedCount() { return published.get(); }
}
