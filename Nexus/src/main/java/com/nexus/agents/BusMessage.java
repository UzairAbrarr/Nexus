package com.nexus.agents;

import com.nexus.model.EventLevel;

/**
 * Immutable observation published on the {@link EventBus} (message-passing between agents).
 *
 * @param tick    tick of the observation
 * @param topic   e.g. THERMAL_CRITICAL, RACK_POWER, COOLING_FAILURE
 * @param level   severity
 * @param subject server / rack / zone id the message is about
 * @param zoneId  cooling zone concerned
 * @param text    human readable text
 */
public record BusMessage(long tick, String topic, EventLevel level, String subject, String zoneId, String text) { }
