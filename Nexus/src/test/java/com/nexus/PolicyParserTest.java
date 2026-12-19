package com.nexus;

import com.nexus.dsl.Ast;
import com.nexus.dsl.DefaultPolicies;
import com.nexus.dsl.ParseResult;
import com.nexus.dsl.PolicyParser;
import com.nexus.dsl.Scope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests of the ANTLR grammar, the AST visitor, semantic validation and syntax error recovery. */
class PolicyParserTest {

    @Test
    @DisplayName("the shipped default policies are valid")
    void defaults() {
        ParseResult r = PolicyParser.parse(DefaultPolicies.TEXT);
        assertTrue(r.ok(), r.diagnostics().toString());
        assertEquals(10, r.program().policies().size());
    }

    @Test
    @DisplayName("empty script and comment-only script are valid programs with no policies")
    void emptyScripts() {
        assertEquals(0, PolicyParser.parse("").program().policies().size());
        assertEquals(0, PolicyParser.parse("// nothing here\n/* block */").program().policies().size());
    }

    @Test
    @DisplayName("AST structure of a simple policy")
    void astShape() {
        ParseResult r = PolicyParser.parse("policy P priority 7 on server when temp > 70.5 then migrate workload, alert \"hot\";");
        assertTrue(r.ok(), r.diagnostics().toString());
        Ast.Policy p = r.program().policies().get(0);
        assertEquals("P", p.name());
        assertEquals(7, p.priority());
        assertEquals(Scope.SERVER, p.scope());
        assertEquals(2, p.actions().size());
        Ast.Compare c = (Ast.Compare) p.condition();
        assertEquals("temp", c.metric());
        assertEquals(Ast.Op.GT, c.op());
        assertEquals(70.5, ((Ast.NumberValue) c.value()).value(), 1e-9);
        assertTrue(p.actions().get(0) instanceof Ast.MigrateWorkload);
        assertEquals("hot", ((Ast.Alert) p.actions().get(1)).text());
    }

    @Test
    @DisplayName("operator precedence: NOT > AND > OR, parentheses override")
    void precedence() {
        Ast.Expr e = PolicyParser.parse("policy P on server when temp > 1 or cpu > 2 and mem > 3 then restart;").program().policies().get(0).condition();
        assertTrue(e instanceof Ast.Or);
        assertTrue(((Ast.Or) e).right() instanceof Ast.And);
        Ast.Expr e2 = PolicyParser.parse("policy P on server when (temp > 1 or cpu > 2) and mem > 3 then restart;").program().policies().get(0).condition();
        assertTrue(e2 instanceof Ast.And);
        Ast.Expr e3 = PolicyParser.parse("policy P on server when not temp > 1 and cpu > 2 then restart;").program().policies().get(0).condition();
        assertTrue(e3 instanceof Ast.And);
        assertTrue(((Ast.And) e3).left() instanceof Ast.Not);
    }

    @Test
    @DisplayName("priority defaults to 0 and AST is immutable")
    void defaultPriorityAndImmutability() {
        Ast.Program prog = PolicyParser.parse("policy P on rack when power > 1 then throttle to 50;").program();
        assertEquals(0, prog.policies().get(0).priority());
        assertThrows(UnsupportedOperationException.class, () -> prog.policies().clear());
        assertThrows(UnsupportedOperationException.class, () -> prog.policies().get(0).actions().clear());
    }

    @Test
    @DisplayName("syntax errors are reported with line and column and never thrown")
    void syntaxErrors() {
        ParseResult r = PolicyParser.parse("policy P on server\nwhen temp >\nthen restart;");
        assertFalse(r.ok());
        assertNull(r.program());
        assertFalse(r.diagnostics().isEmpty());
        assertTrue(r.diagnostics().get(0).line() >= 2);
    }

    @Test
    @DisplayName("recovery: several independent errors are all reported in one pass")
    void recoversAndReportsAll() {
        String bad = """
                policy A on server when temp > then restart;
                policy B on nowhere when temp > 1 then restart;
                policy C on server when temp > 1 then explode;
                """;
        ParseResult r = PolicyParser.parse(bad);
        assertFalse(r.ok());
        assertTrue(r.diagnostics().size() >= 3, "expected >=3 diagnostics but got " + r.diagnostics());
    }

    @Test
    @DisplayName("garbage input and an unterminated string do not crash the parser")
    void garbage() {
        assertFalse(PolicyParser.parse("@@@ ### \u0000 !!!").ok());
        assertFalse(PolicyParser.parse("policy P on server when temp > 1 then alert \"never closed;").ok());
        assertFalse(PolicyParser.parse("((((((").ok());
        assertThrows(NullPointerException.class, () -> PolicyParser.parse(null));
    }

    @Test
    @DisplayName("semantic checks: unknown metric, wrong metric type, bad status, ranges, duplicates")
    void semanticErrors() {
        assertTrue(msg("policy P on server when banana > 1 then restart;").contains("unknown metric"));
        assertTrue(msg("policy P on server when status > 1 then restart;").contains("status"));
        assertTrue(msg("policy P on server when temp == FAILED then restart;").contains("numeric"));
        assertTrue(msg("policy P on server when status == EXPLODED then restart;").contains("unknown status"));
        assertTrue(msg("policy P on server when status < FAILED then restart;").contains("== or !="));
        assertTrue(msg("policy P on rack when status == FAILED then restart;").contains("unknown metric"));
        assertTrue(msg("policy P on server when temp > 1 then throttle to 5;").contains("between"));
        assertTrue(msg("policy P on server when temp > 1 then increase cooling by 0;").contains("between"));
        assertTrue(msg("policy P priority 5000 on server when temp > 1 then restart;").contains("priority"));
        assertTrue(msg("policy P on server when temp > 1 then restart; policy P on zone when cooling > 1 then restart;").contains("duplicate"));
    }

    private static String msg(String script) {
        ParseResult r = PolicyParser.parse(script);
        assertFalse(r.ok(), "expected failure for: " + script);
        assertNotNull(r.diagnostics());
        return r.diagnostics().get(0).message();
    }

    @Test
    @DisplayName("pretty printer round-trips through the parser")
    void formatRoundTrip() {
        Ast.Policy p = PolicyParser.parse("policy P priority 3 on zone when maxtemp > 58 and cooling < 90 then increase cooling by 12;")
                .program().policies().get(0);
        String again = Ast.format(p).replace("policy P on", "policy P priority 3 on") + ";";
        ParseResult r = PolicyParser.parse(again);
        assertTrue(r.ok(), again + " -> " + r.diagnostics());
        assertEquals(Ast.format(p), Ast.format(r.program().policies().get(0)));
    }
}
