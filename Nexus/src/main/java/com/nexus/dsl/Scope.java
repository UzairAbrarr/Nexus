package com.nexus.dsl;

/** The kind of entity a policy is evaluated against. */
public enum Scope {
    SERVER, ZONE, RACK, DATACENTER;

    /** @return lower-case DSL keyword */
    public String keyword() { return name().toLowerCase(); }
}
