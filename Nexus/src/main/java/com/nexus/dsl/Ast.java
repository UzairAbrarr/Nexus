package com.nexus.dsl;

import java.util.List;

/**
 * Abstract syntax tree of the NEXUS policy language. Every node is an immutable record and the hierarchies are
 * {@code sealed}, so interpreters can use exhaustive pattern-matching {@code switch} (code as data).
 */
public final class Ast {
    private Ast() { }

    /** Comparison operators. */
    public enum Op {
        GT(">"), LT("<"), GE(">="), LE("<="), EQ("=="), NE("!=");
        private final String symbol;
        Op(String symbol) { this.symbol = symbol; }
        /** @return source symbol */
        public String symbol() { return symbol; }
        /** @return the operator for a symbol; @throws IllegalArgumentException if unknown */
        public static Op fromSymbol(String s) {
            for (Op o : values()) if (o.symbol.equals(s)) return o;
            throw new IllegalArgumentException("unknown operator " + s);
        }
    }

    public sealed interface Value permits NumberValue, TextValue { }
    public record NumberValue(double value) implements Value { }
    public record TextValue(String value) implements Value { }

    public sealed interface Expr permits And, Or, Not, Compare { }
    public record And(Expr left, Expr right) implements Expr { }
    public record Or(Expr left, Expr right) implements Expr { }
    public record Not(Expr operand) implements Expr { }
    public record Compare(String metric, Op op, Value value, int line) implements Expr { }

    public sealed interface Action permits IncreaseCooling, DecreaseCooling, SetCooling, MigrateWorkload,
            Throttle, Unthrottle, Restart, Alert { }
    public record IncreaseCooling(double amount) implements Action { }
    public record DecreaseCooling(double amount) implements Action { }
    public record SetCooling(double level) implements Action { }
    public record MigrateWorkload() implements Action { }
    public record Throttle(double cap) implements Action { }
    public record Unthrottle() implements Action { }
    public record Restart() implements Action { }
    public record Alert(String text) implements Action { }

    /**
     * One automation policy.
     *
     * @param name      unique identifier
     * @param priority  0..1000, higher first
     * @param scope     entity type evaluated
     * @param condition boolean expression
     * @param actions   non-empty list of actions (unmodifiable copy)
     * @param line      source line of the declaration
     */
    public record Policy(String name, int priority, Scope scope, Expr condition, List<Action> actions, int line) {
        /** Defensive copy of the action list. */
        public Policy { actions = List.copyOf(actions); }
    }

    /** A parsed script: policies in source order (unmodifiable copy). */
    public record Program(List<Policy> policies) {
        /** Defensive copy of the policy list. */
        public Program { policies = List.copyOf(policies); }
    }

    // ------------------------------------------------------------ pretty printing
    private static String num(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    /** @return source-like rendering of an expression */
    public static String format(Expr e) {
        return switch (e) {
            case And a -> "(" + format(a.left()) + " and " + format(a.right()) + ")";
            case Or o -> "(" + format(o.left()) + " or " + format(o.right()) + ")";
            case Not n -> "not " + format(n.operand());
            case Compare c -> c.metric() + " " + c.op().symbol() + " " + format(c.value());
        };
    }

    /** @return source-like rendering of a value */
    public static String format(Value v) {
        return switch (v) {
            case NumberValue n -> num(n.value());
            case TextValue t -> t.value();
        };
    }

    /** @return source-like rendering of an action */
    public static String format(Action a) {
        return switch (a) {
            case IncreaseCooling i -> "increase cooling by " + num(i.amount());
            case DecreaseCooling d -> "decrease cooling by " + num(d.amount());
            case SetCooling s -> "set cooling to " + num(s.level());
            case MigrateWorkload m -> "migrate workload";
            case Throttle t -> "throttle to " + num(t.cap());
            case Unthrottle u -> "unthrottle";
            case Restart r -> "restart";
            case Alert al -> "alert \"" + al.text() + "\"";
        };
    }

    /** @return one-line summary of a policy */
    public static String format(Policy p) {
        StringBuilder sb = new StringBuilder("policy " + p.name() + " on " + p.scope().keyword() + " when " + format(p.condition()) + " then ");
        for (int i = 0; i < p.actions().size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(format(p.actions().get(i)));
        }
        return sb.toString();
    }
}
