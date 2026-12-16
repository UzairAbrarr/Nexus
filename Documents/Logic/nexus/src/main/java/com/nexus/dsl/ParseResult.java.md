# ParseResult (record)

**File:** `src/main/java/com/dsl/ParseResult.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Outcome of parsing: success with an AST or failure with diagnostics.

## Fields
| Field | Meaning |
|---|---|
| `ok` | true iff no errors |
| `program` | AST or null |
| `diagnostics` | copied list |
| `micros` | parse time |

## Construction rules
- `List.copyOf(diagnostics)`.

## Used by
SimulationEngine.applyPolicy, ApiState, UI.

## Concepts
- Immutability – Java record, final fields, no setters.
