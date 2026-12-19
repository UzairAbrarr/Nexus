# NEXUS – Autonomous Data Center Cooling & Workload Management

A Java 21 simulation of a data center (5 racks, 10 servers, 3 cooling zones) controlled by five cooperating
agents and a user-programmable policy language, with a 2.5D web dashboard.

## Requirements
* JDK 21 or newer (`java -version`)
* Apache Maven 3.8+ (`mvn -version`)

## Run
```
mvn clean package          # compiles, generates the ANTLR parser, runs the 77 JUnit tests, builds target/nexus.jar
java -ea -jar target/nexus.jar
```
Then open **http://localhost:8080** (it also opens automatically).
`run.bat` / `run.sh` do the build (without tests) and start in one step.
`-ea` enables the runtime assertions (`assert checkRep()` rep-invariant checks).

Options: `--port 9090  --seed 7  --tick 500  --paused  --no-events  --no-browser`

## Tabs
| Tab | What it shows |
|-----|---------------|
| Simulation | 2.5D isometric data center (2D/3D toggle, zoom, pan). Servers change colour smoothly with temperature. Click a server / cooling unit / rack for details, operator controls and fault injection. Dock: play/pause/step/reset, speed, auto events, random fault. |
| Backend Logic | Live evidence of the software-construction concepts: tick pipeline timings, charts, agents (threads/inboxes), DSL policy statistics, concurrency model, rep-invariant / snapshot / router counters, safety-layer rejections, event stream. |
| Policies | Each rule as a plain-language card with on/off switch and editable numbers (regenerates the DSL and hot-swaps it); simulation settings (random faults, fault gap). Advanced: raw DSL editor with live ANTLR validation (line/column errors) and AST viewer. |

## Where the course concepts live
| Concept | Package / class |
|---------|-----------------|
| ANTLR DSL + AST + visitor | `src/main/antlr4/.../Nexus.g4`, `dsl/AstBuilder`, `dsl/Ast`, `dsl/PolicyEngine` |
| ADTs, abstraction function, rep invariant, `checkRep()` | `model/DataCenter`, `model/EventLog`, `routing/Topology` |
| Immutability / defensive copying | records in `model/`, `DataCenterSnapshot` |
| Recursive algorithm | `routing/TopologyRouter` (backtracking route search) |
| Concurrency, thread safety | `sim/SimulationEngine`, `agents/*`, `DataCenter` read/write lock, `ActionController` |
| Specs / contracts | Javadoc `@param/@return/@throws`, requires/effects on public methods |
| Testing by equivalence partitions | `src/test/java/com/nexus/*` |

Policy example:
```
policy HotServerMigrate priority 30 on server
    when temp > 66 and status == ONLINE
    then migrate workload;
```
