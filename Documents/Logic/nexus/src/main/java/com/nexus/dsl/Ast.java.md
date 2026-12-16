# Ast – abstract syntax tree

## Purpose
Immutable tree representation of a parsed policy script (“code as data”).

## Node types
```
enum Op { GT ">", LT "<", GE ">=", LE "<=", EQ "==", NE "!=" ; fromSymbol(s) }
sealed interface Value  permits NumberValue(double), TextValue(String)
sealed interface Expr   permits And(left,right), Or(left,right), Not(operand), Compare(metric, op, value, line)
sealed interface Action permits IncreaseCooling(amount), DecreaseCooling(amount), SetCooling(level),
                                MigrateWorkload(), Throttle(cap), Unthrottle(), Restart(), Alert(text)
record Policy(name, priority, scope, condition, actions, line)   // actions = List.copyOf
record Program(policies)                                         // policies = List.copyOf
```

## Pretty printer
`format(Expr|Value|Action|Policy)` using exhaustive `switch` – produces source-like text (used in the Backend table and
for the round-trip test parse(format(p)) == p).

## Concepts
Sealed hierarchies (exhaustive pattern matching), records, deep immutability ⇒ shareable across zone threads.
