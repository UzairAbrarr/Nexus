# EventLog – bounded audit log ADT

## Purpose
Thread-safe ring buffer of the most recent `SimEvent`s (capacity 800) – the audit trail of everything that happens.

## Representation
`int capacity; Deque<SimEvent> events; long nextSeq = 1`

## AF / RI
- AF: the last `events.size()` events of the system history, oldest first; `nextSeq - 1` events ever appended.
- RI: size ≤ capacity; seq strictly increasing; every seq < nextSeq; capacity > 0.

## Operations (all `synchronized`)
```
EventLog(capacity):  requires capacity > 0 else IllegalArgumentException
append(tick, level, source, target, msg):
    assert checkRep
    e = new SimEvent(nextSeq++, tick, now, level, source, target, msg)
    addLast(e); while size > capacity: removeFirst()
    assert checkRep; return e
recent(n):    newest first, up to n, unmodifiable copy
size(), totalAppended(), clear() (restarts seq at 1)
```

## Concepts
ADT with RI, thread safety by monitor, no rep exposure. **Tests:** `ConcurrencyTest.eventLogConcurrent`.
