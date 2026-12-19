package com.nexus.dsl;

/**
 * A parse or semantic problem found in a policy script.
 *
 * @param line     1-based line, 0 if unknown
 * @param column   0-based column
 * @param severity "error" or "warning"
 * @param message  human readable message
 */
public record Diagnostic(int line, int column, String severity, String message) { }
