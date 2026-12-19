package com.nexus.sim;

import java.util.List;

/** One point of the rolling history shown in the Backend Logic charts (immutable). */
public record HistoryPoint(long tick, double avgTemp, double maxTemp, double powerWatts, double avgCpu,
                           int approved, int rejected, List<Double> cooling) {
    /** Defensive copy of the cooling list. */
    public HistoryPoint { cooling = List.copyOf(cooling); }
}
