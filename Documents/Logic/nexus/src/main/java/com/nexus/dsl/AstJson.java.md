# AstJson – AST to JSON tree

## Purpose
Convert `Ast.Program` into nested maps/lists for the AST viewer.

## Logic
```
program -> {type: Program, children: [policy...]}
policy  -> {type: Policy, label: "Name [scope, priority N]",
            children: [{type: When, children:[expr]}, {type: Then, children:[{type: Action, label: format(a)}...]}]}
expr    -> And/Or/Not with children, Compare with label "metric op value"
```
