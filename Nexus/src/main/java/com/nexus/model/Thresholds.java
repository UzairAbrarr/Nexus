package com.nexus.model;

/**
 * Central, configurable operating limits of the simulated data center.
 * All values are illustrative simulation parameters, not real operational standards.
 */
public final class Thresholds {
    private Thresholds() { }

    /** Ambient room temperature in degrees Celsius. */
    public static final double AMBIENT_C = 22.0;
    /** Temperature at which a server is considered WARNING. */
    public static final double WARN_TEMP_C = 70.0;
    /** Temperature at which a server is considered CRITICAL. */
    public static final double CRITICAL_TEMP_C = 85.0;
    /** Hardware protection limit: a server at or above this temperature trips offline. */
    public static final double TRIP_TEMP_C = 98.0;

    public static final double MIN_COOLING = 10.0;
    public static final double MAX_COOLING = 100.0;
    public static final double MIN_THROTTLE = 20.0;
    public static final double MAX_THROTTLE = 100.0;

    public static final double RACK_POWER_LIMIT_W = 650.0;
    public static final double DC_POWER_BUDGET_W = 4600.0;

    /** A migration target must be cooler than this. */
    public static final double MIGRATE_TARGET_MAX_TEMP_C = 62.0;
    /** A migration target must stay below this CPU utilization after the move. */
    public static final double MIGRATE_TARGET_MAX_CPU = 85.0;
    public static final double MIGRATE_MAX_ROUTE_COST = 4.0;
    public static final int MIGRATE_COOLDOWN_TICKS = 3;

    public static final int REBOOT_TICKS = 5;
    public static final int MIN_DOWNTIME_BEFORE_RESTART = 2;
}
