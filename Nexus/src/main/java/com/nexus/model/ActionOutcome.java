package com.nexus.model;

/**
 * Result of executing an {@link ActionRequest}.
 *
 * @param request  the request that was executed
 * @param approved true if the action passed validation and was committed
 * @param detail   explanation of the effect, or the rejection reason
 * @param agent    name of the agent that handled it
 */
public record ActionOutcome(ActionRequest request, boolean approved, String detail, String agent) { }
