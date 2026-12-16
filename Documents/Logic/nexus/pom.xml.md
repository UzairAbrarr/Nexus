# pom.xml – Maven build

## Purpose
Build definition: compiles Java 21, generates the ANTLR parser, runs tests with assertions, and packages one runnable jar.

## Logic
- `groupId com.nexus`, `artifactId nexus`, `finalName nexus` → `target/nexus.jar`.
- Property `maven.compiler.release = 21` (records, sealed interfaces, pattern-matching switch).
- Dependencies: `antlr4-runtime 4.13.2`; `junit-jupiter 5.10.2` (test scope).
- Plugins:
  - `antlr4-maven-plugin` – reads `src/main/antlr4/com/nexus/dsl/Nexus.g4`, generates `NexusLexer`, `NexusParser`,
    `NexusBaseVisitor` in package `com.nexus.dsl` (visitor = true, listener = false).
  - `maven-surefire-plugin` – `enableAssertions = true` so every test runs `assert checkRep()`.
  - `maven-shade-plugin` – fat jar including the ANTLR runtime and `resources/web`; manifest main class `com.nexus.NexusApp`.

## Commands
```
mvn clean package        # generate + compile + test + jar
mvn test                 # tests only
java -ea -jar target/nexus.jar
```
