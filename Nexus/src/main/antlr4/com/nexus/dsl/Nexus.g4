/*
 * NEXUS policy DSL.
 *
 * Example:
 *   policy CoolingBoost priority 10 on zone
 *       when maxtemp > 58 and cooling < 90
 *       then increase cooling by 12;
 *
 * Package: com.nexus.dsl (derived from this file's directory by antlr4-maven-plugin).
 */
grammar Nexus;

program
    : policyDecl* EOF
    ;

policyDecl
    : POLICY name=ID (PRIORITY prio=NUMBER)? ON scope WHEN condition=expr THEN actionList SEMI
    ;

scope
    : SERVER
    | ZONE
    | RACK
    | DATACENTER
    ;

// Alternative order encodes precedence: NOT > AND > OR
expr
    : NOT expr                      # notExpr
    | expr AND expr                 # andExpr
    | expr OR expr                  # orExpr
    | LPAREN expr RPAREN            # parenExpr
    | metric cmp value              # compareExpr
    ;

metric
    : ID
    | COOLING
    ;

cmp
    : GT | LT | GE | LE | EQ | NE
    ;

value
    : NUMBER
    | ID
    | STRING
    ;

actionList
    : action (COMMA action)*
    ;

action
    : INCREASE COOLING BY NUMBER    # increaseCooling
    | DECREASE COOLING BY NUMBER    # decreaseCooling
    | SET COOLING TO NUMBER         # setCooling
    | MIGRATE WORKLOAD              # migrateWorkload
    | THROTTLE TO NUMBER            # throttle
    | UNTHROTTLE                    # unthrottle
    | RESTART                       # restart
    | ALERT STRING                  # alert
    ;

// ---------------------------------------------------------------- lexer
POLICY      : 'policy' ;
PRIORITY    : 'priority' ;
ON          : 'on' ;
WHEN        : 'when' ;
THEN        : 'then' ;
AND         : 'and' ;
OR          : 'or' ;
NOT         : 'not' ;
SERVER      : 'server' ;
ZONE        : 'zone' ;
RACK        : 'rack' ;
DATACENTER  : 'datacenter' ;
INCREASE    : 'increase' ;
DECREASE    : 'decrease' ;
SET         : 'set' ;
COOLING     : 'cooling' ;
BY          : 'by' ;
TO          : 'to' ;
MIGRATE     : 'migrate' ;
WORKLOAD    : 'workload' ;
THROTTLE    : 'throttle' ;
UNTHROTTLE  : 'unthrottle' ;
RESTART     : 'restart' ;
ALERT       : 'alert' ;

GT : '>' ;
LT : '<' ;
GE : '>=' ;
LE : '<=' ;
EQ : '==' ;
NE : '!=' ;
LPAREN : '(' ;
RPAREN : ')' ;
COMMA  : ',' ;
SEMI   : ';' ;

NUMBER : [0-9]+ ('.' [0-9]+)? ;
ID     : [a-zA-Z_] [a-zA-Z_0-9]* ;
STRING : '"' ~["\r\n]* '"' ;

LINE_COMMENT  : '//' ~[\r\n]* -> skip ;
BLOCK_COMMENT : '/*' .*? '*/' -> skip ;
WS            : [ \t\r\n]+ -> skip ;
