package com.nexus.dsl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts an {@link Ast.Program} to plain maps/lists so the UI can draw the tree (the "AST viewer"). */
public final class AstJson {
    private AstJson() { }

    /** @return a nested map/list structure describing the program */
    public static Map<String, Object> program(Ast.Program p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "Program");
        List<Object> children = new ArrayList<>();
        for (Ast.Policy pol : p.policies()) children.add(policy(pol));
        m.put("children", children);
        return m;
    }

    private static Map<String, Object> policy(Ast.Policy p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "Policy");
        m.put("label", p.name() + "  [" + p.scope().keyword() + ", priority " + p.priority() + "]");
        List<Object> ch = new ArrayList<>();
        Map<String, Object> cond = new LinkedHashMap<>();
        cond.put("type", "When");
        cond.put("label", "condition");
        cond.put("children", List.of(expr(p.condition())));
        ch.add(cond);
        Map<String, Object> acts = new LinkedHashMap<>();
        acts.put("type", "Then");
        acts.put("label", "actions");
        List<Object> al = new ArrayList<>();
        for (Ast.Action a : p.actions()) {
            Map<String, Object> an = new LinkedHashMap<>();
            an.put("type", "Action");
            an.put("label", Ast.format(a));
            an.put("children", List.of());
            al.add(an);
        }
        acts.put("children", al);
        ch.add(acts);
        m.put("children", ch);
        return m;
    }

    private static Map<String, Object> expr(Ast.Expr e) {
        Map<String, Object> m = new LinkedHashMap<>();
        switch (e) {
            case Ast.And a -> { m.put("type", "And"); m.put("label", "AND"); m.put("children", List.of(expr(a.left()), expr(a.right()))); }
            case Ast.Or o -> { m.put("type", "Or"); m.put("label", "OR"); m.put("children", List.of(expr(o.left()), expr(o.right()))); }
            case Ast.Not n -> { m.put("type", "Not"); m.put("label", "NOT"); m.put("children", List.of(expr(n.operand()))); }
            case Ast.Compare c -> { m.put("type", "Compare"); m.put("label", c.metric() + " " + c.op().symbol() + " " + Ast.format(c.value())); m.put("children", List.of()); }
        }
        return m;
    }
}
