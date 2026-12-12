# CoolingChange (record)

**File:** `src/main/java/com/model/CoolingChange.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Old and new cooling level returned by cooling operations.

## Fields
| Field | Meaning |
|---|---|
| `zoneId` | zone |
| `oldLevel, newLevel` | percent |

## Construction rules
- `changed()` = |new − old| > 1e-9 (used to reject “no effect” requests).

## Used by
ActionController.

## Concepts
- Immutability – Java record, final fields, no setters.
