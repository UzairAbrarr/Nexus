package com.nexus.model;

/** A notable thing that happened inside the environment during a physics step (trip, expiry, repair ...). */
public record SimNote(EventLevel level, String target, String message) { }
