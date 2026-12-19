package com.nexus.model;

/** The five rule-driven agents of NEXUS. */
public enum AgentType {
    MONITORING("Monitoring Agent"), COOLING("Cooling Agent"), WORKLOAD("Workload Agent"),
    POWER("Power Agent"), RECOVERY("Recovery Agent");

    private final String displayName;

    AgentType(String displayName) { this.displayName = displayName; }

    /** @return human readable agent name */
    public String displayName() { return displayName; }
}
