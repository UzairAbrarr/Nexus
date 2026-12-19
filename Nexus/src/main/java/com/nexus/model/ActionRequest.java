package com.nexus.model;

import java.util.Objects;

/**
 * Immutable command message sent from the policy engine (or an agent / the operator) to the agent that owns it.
 * This is the message-passing half of the concurrency design: agents never share mutable objects with each other;
 * they exchange immutable requests and outcomes.
 *
 * @param tick     tick in which the request was created
 * @param policy   name of the policy (or built-in rule) that produced it
 * @param priority larger runs first
 * @param kind     what to do
 * @param targetId server id, zone id, or label (for ALERT)
 * @param amount   numeric parameter (percent), 0 if unused
 * @param message  text parameter (alert text), may be empty
 * @param source   who produced the request ("Policy Engine", "Operator", an agent name ...)
 */
public record ActionRequest(long tick, String policy, int priority, ActionKind kind, String targetId,
                            double amount, String message, String source) {
    /** @throws NullPointerException if a reference argument is null */
    public ActionRequest {
        Objects.requireNonNull(policy); Objects.requireNonNull(kind); Objects.requireNonNull(targetId);
        Objects.requireNonNull(message); Objects.requireNonNull(source);
    }

    /** @return a key identifying requests that would have the same effect (used to de-duplicate) */
    public String key() {
        return kind + "|" + targetId + "|" + amount + "|" + message;
    }
}
