# Diagnostic (record)

**File:** `src/main/java/com/dsl/Diagnostic.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
One syntax or semantic problem.

## Fields
| Field | Meaning |
|---|---|
| `line` | 1-based (0 unknown) |
| `column` | 0-based |
| `severity` | "error" |
| `message` | human readable |

## Construction rules
- No extra validation beyond Java's record semantics.

## Used by
PolicyParser, AstBuilder, UI gutter highlighting.

## Concepts
- Immutability – Java record, final fields, no setters.
