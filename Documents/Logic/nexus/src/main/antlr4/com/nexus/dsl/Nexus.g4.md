# Nexus.g4 – policy language grammar

## Purpose
Defines the syntax of the NEXUS automation-policy DSL. ANTLR generates lexer, parser and visitor base class from it.

## Language shape
```
policy <Name> [priority <N>] on <server|zone|rack|datacenter>
    when <condition>
    then <action> {, <action>} ;
```

## Parser rules (rough)
```
program    : policyDecl* EOF                       // empty script allowed
policyDecl : POLICY name=ID (PRIORITY prio=NUMBER)? ON scope WHEN condition=expr THEN actionList SEMI
scope      : SERVER | ZONE | RACK | DATACENTER
expr       : NOT expr          #notExpr            // order of alternatives = precedence
           | expr AND expr     #andExpr            //   NOT > AND > OR
           | expr OR expr      #orExpr
           | '(' expr ')'      #parenExpr
           | metric cmp value  #compareExpr
metric     : ID | COOLING                          // "cooling" is also a keyword
cmp        : > | < | >= | <= | == | !=
value      : NUMBER | ID | STRING
actionList : action (',' action)*
action     : increase cooling by NUMBER | decrease cooling by NUMBER | set cooling to NUMBER
           | migrate workload | throttle to NUMBER | unthrottle | restart | alert STRING
```

## Lexer
Keywords (`policy`, `priority`, `on`, `when`, `then`, `and`, `or`, `not`, scopes, action words), operators,
`NUMBER : [0-9]+ ('.' [0-9]+)?`, `ID`, `STRING : '"' ~["\r\n]* '"'`. Line comments `//…`, block comments `/*…*/`
and whitespace are skipped (the Policies tab stores card values in `// @ui` comments).

## Design decisions
- Labelled alternatives (`#andExpr`) → one visitor method per form.
- Semantics (valid metrics, ranges) are NOT in the grammar; they are checked in `AstBuilder` to give clear messages.

## Concepts
ANTLR grammar design, precedence, parse tree. **Tests:** `PolicyParserTest`.
