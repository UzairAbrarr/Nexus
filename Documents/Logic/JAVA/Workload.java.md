# Workload (record)

**File:** `src/main/java/com/model/Workload.java.md`
**Kind:** immutable record (data transfer object)

## Purpose
Immutable view of a workload, returned by `DataCenter.workloadsOf` instead of the internal node.

## Fields
| Field | Meaning |
|---|---|
| `id, name` | non-blank |
| `cpuDemand, memDemand` | 0..100 |
| `burst` | true for surge workloads |

## Construction rules
- Null, blank and range checks.

## Used by
ApiState (popup workload list).

## Concepts
- Rep-exposure prevention: clients get a value copy, never the mutable WorkloadNode.
