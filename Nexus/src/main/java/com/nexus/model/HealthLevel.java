package com.nexus.model;

/** Derived health classification used by monitoring and the dashboard. */
public enum HealthLevel {
    NORMAL, WARNING, CRITICAL, OFFLINE;

    /**
     * Classifies a server.
     *
     * @param status      lifecycle status, non-null
     * @param temperature temperature in Celsius
     * @return OFFLINE if not ONLINE; otherwise CRITICAL / WARNING / NORMAL by temperature thresholds
     */
    public static HealthLevel classify(ServerStatus status, double temperature) {
        if (status != ServerStatus.ONLINE) return OFFLINE;
        if (temperature >= Thresholds.CRITICAL_TEMP_C) return CRITICAL;
        if (temperature >= Thresholds.WARN_TEMP_C) return WARNING;
        return NORMAL;
    }
}
