# PolicyParser – front door of the DSL

## Purpose
Text → tokens → parse tree → AST, never throwing on bad input.

## Logic
```
parse(script):                        requires script != null
    count parse; t0 = now; diags = []
    try:
        lexer = NexusLexer(script); remove default listeners; add Collector(diags)
        parser = NexusParser(tokens); remove default listeners; add Collector(diags)
        tree = parser.program()           // ANTLR default error strategy RECOVERS and continues
        if diags empty:
            ast = new AstBuilder(diags).visit(tree)
            if diags empty: return ParseResult(ok=true, ast, [], micros)
    catch RuntimeException ex:
        diags.add("internal parser failure: " + ex)
    count diagnostics; return ParseResult(ok=false, null, diags, micros)

Collector.syntaxError(line, col, msg): add Diagnostic(line, col, "error", msg)  (max 25)
```

## Guarantees
- Never throws for invalid scripts; all syntax errors reported in one pass with line:column.
- Semantic checks only on syntactically valid scripts.
- Stateless (except atomic counters) ⇒ thread-safe.

## Concepts
Error handling and graceful recovery. **Tests:** `PolicyParserTest`.
