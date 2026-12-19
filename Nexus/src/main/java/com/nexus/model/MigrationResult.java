package com.nexus.model;

import java.util.List;

/**
 * Outcome of a workload migration attempt.
 *
 * @param moved        whether a workload was moved
 * @param reason       explanation (success summary or rejection reason)
 * @param workloadId   moved workload id or empty string
 * @param workloadName moved workload name or empty string
 * @param from         source server id
 * @param to           target server id or empty string
 * @param route        path found by the recursive search (unmodifiable copy)
 * @param cost         route cost
 */
public record MigrationResult(boolean moved, String reason, String workloadId, String workloadName,
                              String from, String to, List<String> route, double cost) {
    /** Defensive copy of the route. */
    public MigrationResult { route = List.copyOf(route); }

    /** @return a rejected result with the given reason */
    public static MigrationResult rejected(String from, String reason) {
        return new MigrationResult(false, reason, "", "", from, "", List.of(), 0);
    }
}
