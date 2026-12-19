package com.nexus.model;

/** Result of a cooling adjustment: previous and new commanded level in percent. */
public record CoolingChange(String zoneId, double oldLevel, double newLevel) {
    /** @return true if the level actually changed */
    public boolean changed() {
        return Math.abs(newLevel - oldLevel) > 1e-9;
    }
}
