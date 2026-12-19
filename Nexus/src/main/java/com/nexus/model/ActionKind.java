package com.nexus.model;

/** The kinds of control actions an agent can be asked to perform, each owned by exactly one agent. */
public enum ActionKind {
    INCREASE_COOLING(AgentType.COOLING), DECREASE_COOLING(AgentType.COOLING), SET_COOLING(AgentType.COOLING),
    MIGRATE(AgentType.WORKLOAD),
    THROTTLE(AgentType.POWER), UNTHROTTLE(AgentType.POWER),
    RESTART_SERVER(AgentType.RECOVERY), RESTART_COOLING(AgentType.RECOVERY),
    ALERT(AgentType.MONITORING);

    private final AgentType owner;

    ActionKind(AgentType owner) { this.owner = owner; }

    /** @return the agent responsible for executing this kind of action */
    public AgentType owner() { return owner; }
}
