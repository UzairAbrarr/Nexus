package com.nexus.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * Thread-safe bounded event log (ring buffer) -- an abstract data type.
 *
 * <p><b>Abstraction function:</b> AF(events, nextSeq) = the most recent {@code events.size()} events of the system
 * audit trail, oldest first; {@code nextSeq - 1} events have ever been appended.</p>
 * <p><b>Representation invariant:</b> events != null; events.size() &lt;= capacity; sequence numbers in
 * {@code events} are strictly increasing; every sequence number is &lt; nextSeq; capacity &gt; 0.</p>
 * <p><b>Rep exposure:</b> the internal deque is never returned; queries return fresh unmodifiable copies of
 * immutable {@link SimEvent}s.</p>
 */
public final class EventLog {
    private final int capacity;
    private final Deque<SimEvent> events = new ArrayDeque<>();
    private long nextSeq = 1;

    /**
     * @param capacity maximum number of retained events
     * @throws IllegalArgumentException if capacity &lt;= 0
     */
    public EventLog(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
        assert checkRep();
    }

    private boolean checkRep() {
        if (events.size() > capacity) throw new AssertionError("RI: size > capacity");
        long prev = 0;
        for (SimEvent e : events) {
            if (e.seq() <= prev) throw new AssertionError("RI: seq not strictly increasing");
            if (e.seq() >= nextSeq) throw new AssertionError("RI: seq >= nextSeq");
            prev = e.seq();
        }
        return true;
    }

    /**
     * Appends an event, evicting the oldest one if the log is full.
     *
     * @param tick    simulation tick, any value
     * @param level   non-null level
     * @param source  non-null source
     * @param target  non-null target (may be empty)
     * @param message non-null message
     * @return the stored event with its assigned sequence number
     * @throws NullPointerException if a reference argument is null
     */
    public synchronized SimEvent append(long tick, EventLevel level, String source, String target, String message) {
        assert checkRep();
        SimEvent e = new SimEvent(nextSeq++, tick, System.currentTimeMillis(), level, source, target, message);
        events.addLast(e);
        while (events.size() > capacity) events.removeFirst();
        assert checkRep();
        return e;
    }

    /**
     * @param n maximum number of events wanted, &gt;= 0
     * @return up to n most recent events, newest first, as an unmodifiable copy
     */
    public synchronized List<SimEvent> recent(int n) {
        List<SimEvent> out = new ArrayList<>(Math.min(n, events.size()));
        var it = events.descendingIterator();
        while (it.hasNext() && out.size() < n) out.add(it.next());
        return Collections.unmodifiableList(out);
    }

    /** @return number of retained events */
    public synchronized int size() { return events.size(); }

    /** @return total number of events ever appended since the last clear */
    public synchronized long totalAppended() { return nextSeq - 1; }

    /** Removes all events and restarts sequence numbering. */
    public synchronized void clear() {
        events.clear();
        nextSeq = 1;
        assert checkRep();
    }
}
