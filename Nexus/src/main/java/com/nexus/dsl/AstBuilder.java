package com.nexus.dsl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ANTLR visitor that converts a parse tree into the immutable {@link Ast}, performing semantic validation on the way
 * (unknown metrics, type mismatches, parameter ranges, duplicate policy names). Problems are appended to the supplied
 * diagnostics list and the offending node becomes {@code null}; the caller decides whether the script is usable.
 */
final class AstBuilder extends NexusBaseVisitor<Object> {
    private final List<Diagnostic> diags;
    private Scope currentScope = Scope.SERVER;

    AstBuilder(List<Diagnostic> diags) { this.diags = diags; }

    private void error(org.antlr.v4.runtime.Token t, String msg) {
        diags.add(new Diagnostic(t == null ? 0 : t.getLine(), t == null ? 0 : t.getCharPositionInLine(), "error", msg));
    }

    @Override
    public Object visitProgram(NexusParser.ProgramContext ctx) {
        List<Ast.Policy> policies = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (NexusParser.PolicyDeclContext p : ctx.policyDecl()) {
            Ast.Policy pol = (Ast.Policy) visit(p);
            if (pol == null) continue;
            if (!names.add(pol.name())) error(p.name, "duplicate policy name '" + pol.name() + "'");
            policies.add(pol);
        }
        return new Ast.Program(policies);
    }

    @Override
    public Object visitPolicyDecl(NexusParser.PolicyDeclContext ctx) {
        currentScope = (Scope) visit(ctx.scope());
        int priority = 0;
        if (ctx.prio != null) {
            double p = Double.parseDouble(ctx.prio.getText());
            if (p != Math.rint(p) || p < 0 || p > 1000) {
                error(ctx.prio, "priority must be an integer between 0 and 1000");
            } else {
                priority = (int) p;
            }
        }
        Ast.Expr cond = (Ast.Expr) visit(ctx.condition);
        List<Ast.Action> actions = new ArrayList<>();
        boolean ok = cond != null;
        for (NexusParser.ActionContext a : ctx.actionList().action()) {
            Ast.Action act = (Ast.Action) visit(a);
            if (act == null) ok = false; else actions.add(act);
        }
        if (!ok || actions.isEmpty()) return null;
        return new Ast.Policy(ctx.name.getText(), priority, currentScope, cond, actions, ctx.getStart().getLine());
    }

    @Override
    public Object visitScope(NexusParser.ScopeContext ctx) {
        return switch (ctx.getStart().getType()) {
            case NexusParser.SERVER -> Scope.SERVER;
            case NexusParser.ZONE -> Scope.ZONE;
            case NexusParser.RACK -> Scope.RACK;
            default -> Scope.DATACENTER;
        };
    }

    // ------------------------------------------------------------ expressions
    @Override
    public Object visitNotExpr(NexusParser.NotExprContext ctx) {
        Ast.Expr e = (Ast.Expr) visit(ctx.expr());
        return e == null ? null : new Ast.Not(e);
    }

    @Override
    public Object visitAndExpr(NexusParser.AndExprContext ctx) {
        Ast.Expr l = (Ast.Expr) visit(ctx.expr(0));
        Ast.Expr r = (Ast.Expr) visit(ctx.expr(1));
        return (l == null || r == null) ? null : new Ast.And(l, r);
    }

    @Override
    public Object visitOrExpr(NexusParser.OrExprContext ctx) {
        Ast.Expr l = (Ast.Expr) visit(ctx.expr(0));
        Ast.Expr r = (Ast.Expr) visit(ctx.expr(1));
        return (l == null || r == null) ? null : new Ast.Or(l, r);
    }

    @Override
    public Object visitParenExpr(NexusParser.ParenExprContext ctx) {
        return visit(ctx.expr());
    }

    @Override
    public Object visitCompareExpr(NexusParser.CompareExprContext ctx) {
        String metric = ctx.metric().getText().toLowerCase(Locale.ROOT);
        var tok = ctx.metric().getStart();
        if (!MetricCatalog.isValid(currentScope, metric)) {
            error(tok, "unknown metric '" + metric + "' for scope " + currentScope.keyword()
                    + " (valid: " + String.join(", ", MetricCatalog.metrics(currentScope)) + ")");
            return null;
        }
        Ast.Op op = Ast.Op.fromSymbol(ctx.cmp().getText());
        NexusParser.ValueContext vc = ctx.value();
        boolean textMetric = MetricCatalog.isText(currentScope, metric);
        Ast.Value value;
        if (vc.NUMBER() != null) {
            if (textMetric) { error(vc.getStart(), "metric '" + metric + "' is a status; compare it with an identifier such as FAILED"); return null; }
            value = new Ast.NumberValue(Double.parseDouble(vc.NUMBER().getText()));
        } else {
            String raw = vc.getText();
            String text = vc.STRING() != null ? raw.substring(1, raw.length() - 1) : raw;
            if (!textMetric) { error(vc.getStart(), "metric '" + metric + "' is numeric; compare it with a number"); return null; }
            if (op != Ast.Op.EQ && op != Ast.Op.NE) { error(ctx.cmp().getStart(), "status can only be compared with == or !="); return null; }
            Set<String> allowed = currentScope == Scope.ZONE ? Set.of("OK", "FAILED") : Set.of("ONLINE", "REBOOTING", "FAILED");
            if (!allowed.contains(text.toUpperCase(Locale.ROOT))) {
                error(vc.getStart(), "unknown status '" + text + "' (valid: " + String.join(", ", new java.util.TreeSet<>(allowed)) + ")");
                return null;
            }
            value = new Ast.TextValue(text.toUpperCase(Locale.ROOT));
        }
        return new Ast.Compare(metric, op, value, tok.getLine());
    }

    // ------------------------------------------------------------ actions
    private Double amount(org.antlr.v4.runtime.tree.TerminalNode n, double min, double max, String what) {
        double v = Double.parseDouble(n.getText());
        if (v < min || v > max) {
            error(n.getSymbol(), what + " must be between " + (long) min + " and " + (long) max);
            return null;
        }
        return v;
    }

    @Override
    public Object visitIncreaseCooling(NexusParser.IncreaseCoolingContext ctx) {
        Double v = amount(ctx.NUMBER(), 1, 100, "cooling step");
        return v == null ? null : new Ast.IncreaseCooling(v);
    }

    @Override
    public Object visitDecreaseCooling(NexusParser.DecreaseCoolingContext ctx) {
        Double v = amount(ctx.NUMBER(), 1, 100, "cooling step");
        return v == null ? null : new Ast.DecreaseCooling(v);
    }

    @Override
    public Object visitSetCooling(NexusParser.SetCoolingContext ctx) {
        Double v = amount(ctx.NUMBER(), 0, 100, "cooling level");
        return v == null ? null : new Ast.SetCooling(v);
    }

    @Override
    public Object visitMigrateWorkload(NexusParser.MigrateWorkloadContext ctx) { return new Ast.MigrateWorkload(); }

    @Override
    public Object visitThrottle(NexusParser.ThrottleContext ctx) {
        Double v = amount(ctx.NUMBER(), 20, 100, "throttle cap");
        return v == null ? null : new Ast.Throttle(v);
    }

    @Override
    public Object visitUnthrottle(NexusParser.UnthrottleContext ctx) { return new Ast.Unthrottle(); }

    @Override
    public Object visitRestart(NexusParser.RestartContext ctx) { return new Ast.Restart(); }

    @Override
    public Object visitAlert(NexusParser.AlertContext ctx) {
        String raw = ctx.STRING().getText();
        return new Ast.Alert(raw.substring(1, raw.length() - 1));
    }
}
