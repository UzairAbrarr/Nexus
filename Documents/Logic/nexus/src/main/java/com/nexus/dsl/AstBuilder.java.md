# AstBuilder – parse-tree visitor

## Purpose
Walk the ANTLR parse tree, build the `Ast`, and perform **semantic validation** with precise diagnostics.

## Logic
```
class AstBuilder extends NexusBaseVisitor<Object>
    diags, currentScope

visitProgram:   visit each policyDecl; skip nulls; duplicate name -> error; return Program
visitPolicyDecl:
    currentScope = visit(scope)
    priority: optional; must be integer 0..1000 else error
    cond = visit(condition); actions = visit each action
    if cond null or any action null or none -> return null
    return Policy(name, priority, scope, cond, actions, line)
visitNot/And/Or/Paren: build node; null if any child null
visitCompareExpr:
    metric = lower(text); if !MetricCatalog.isValid(scope, metric) -> error "unknown metric … (valid: …)"
    if value is NUMBER: error if metric is textual
    else: error if metric numeric; only == / != allowed; status must be in
          zone: {OK, FAILED}  otherwise: {ONLINE, REBOOTING, FAILED}
    return Compare(metric, op, value, line)
visitIncrease/DecreaseCooling: amount 1..100 ; visitSetCooling: 0..100 ; visitThrottle: 20..100
visitMigrate/Unthrottle/Restart: node ; visitAlert: strip quotes
error(token, msg): diags.add(Diagnostic(line, column, "error", msg))
```

## Concepts
AST construction, parse-tree traversal with the visitor pattern, semantic error reporting.
**Tests:** `PolicyParserTest.semanticErrors`, `astShape`, `precedence`.
