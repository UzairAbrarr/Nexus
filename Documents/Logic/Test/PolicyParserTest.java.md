# PolicyParserTest – grammar and AST (10)

- Default policies valid; empty and comment-only scripts valid (0 policies).
- AST shape of a simple policy; precedence NOT > AND > OR and parentheses.
- Default priority 0; AST lists immutable.
- Syntax errors with line/column, never thrown; several errors reported in one pass (recovery).
- Garbage input and unterminated string do not crash.
- Semantic errors: unknown metric, wrong metric type, bad status, out-of-range values, duplicate names.
- Pretty printer round trip.
