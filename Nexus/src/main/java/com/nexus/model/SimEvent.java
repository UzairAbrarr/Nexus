package com.nexus.model;

import java.util.Objects;

/**
 * Immutable audit / event record.
 *
 * @param seq         strictly increasing sequence number assigned by the {@link EventLog}
 * @param tick        simulation tick at which the event occurred
 * @param epochMillis wall-clock time
 * @param level       severity / category
 * @param source      emitting component (agent name, "Simulation", "Operator" ...)
 * @param target      affected entity id or empty string
 * @param message     human readable message
 */
public record SimEvent(long seq, long tick, long epochMillis, EventLevel level, String source, String target, String message) {
    /** @throws NullPointerException if a reference argument is null */
    public SimEvent {
        Objects.requireNonNull(level); Objects.requireNonNull(source); Objects.requireNonNull(target); Objects.requireNonNull(message);
    }
}
