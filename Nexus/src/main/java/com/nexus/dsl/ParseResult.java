package com.nexus.dsl;

import java.util.List;

/**
 * Result of parsing a policy script. Parsing never throws: failures are reported as diagnostics.
 *
 * @param ok          true iff there were no errors; then {@code program} is non-null
 * @param program     the AST, or null if parsing failed
 * @param diagnostics all problems found (unmodifiable copy)
 * @param micros      parse time in microseconds
 */
public record ParseResult(boolean ok, Ast.Program program, List<Diagnostic> diagnostics, long micros) {
    /** Defensive copy of diagnostics. */
    public ParseResult { diagnostics = List.copyOf(diagnostics); }
}
