package com.nexus.dsl;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Front door of the DSL: text &rarr; ANTLR lexer/parser &rarr; parse tree &rarr; {@link Ast} (via {@link AstBuilder}).
 *
 * <p><b>Error recovery:</b> ANTLR's default recovery strategy resynchronises after a syntax error, so a single typo
 * produces a precise diagnostic (line/column) instead of an exception, and all errors of the script are reported in one
 * pass. A script with errors is <em>rejected as a whole</em>; the running simulation keeps its previously active
 * policies and never crashes. The class is stateless apart from statistics counters and therefore thread-safe.</p>
 */
public final class PolicyParser {
    private PolicyParser() { }

    private static final AtomicLong PARSES = new AtomicLong();
    private static final AtomicLong ERRORS = new AtomicLong();
    private static final int MAX_DIAGNOSTICS = 25;

    /** @return {number of parses, number of diagnostics reported} for the dashboard */
    public static long[] stats() { return new long[]{PARSES.get(), ERRORS.get()}; }

    private static final class Collector extends BaseErrorListener {
        private final List<Diagnostic> sink;
        Collector(List<Diagnostic> sink) { this.sink = sink; }

        @Override
        public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol, int line, int charPositionInLine,
                                String msg, RecognitionException e) {
            if (sink.size() < MAX_DIAGNOSTICS) sink.add(new Diagnostic(line, charPositionInLine, "error", msg));
        }
    }

    /**
     * Parses and validates a policy script.
     *
     * @param script the script text, non-null (may be empty, which yields a program with no policies)
     * @return a result that is {@code ok} with an AST, or not ok with at least one diagnostic; never null, never throws
     * @throws NullPointerException if script is null
     */
    public static ParseResult parse(String script) {
        java.util.Objects.requireNonNull(script, "script");
        long t0 = System.nanoTime();
        PARSES.incrementAndGet();
        List<Diagnostic> diags = new ArrayList<>();
        try {
            NexusLexer lexer = new NexusLexer(CharStreams.fromString(script));
            lexer.removeErrorListeners();
            lexer.addErrorListener(new Collector(diags));
            NexusParser parser = new NexusParser(new CommonTokenStream(lexer));
            parser.removeErrorListeners();
            parser.addErrorListener(new Collector(diags));
            NexusParser.ProgramContext tree = parser.program();
            if (diags.isEmpty()) {
                Object ast = new AstBuilder(diags).visit(tree);
                if (diags.isEmpty() && ast instanceof Ast.Program program) {
                    return new ParseResult(true, program, diags, (System.nanoTime() - t0) / 1000);
                }
            }
        } catch (RuntimeException ex) {
            diags.add(new Diagnostic(0, 0, "error", "internal parser failure: " + ex));
        }
        ERRORS.addAndGet(diags.size());
        return new ParseResult(false, null, diags, (System.nanoTime() - t0) / 1000);
    }
}
