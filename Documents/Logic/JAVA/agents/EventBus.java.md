# EventBus – lock-free message bus

## Logic
```
queue = ConcurrentLinkedQueue<BusMessage>, published = AtomicLong
publish(m): requireNonNull; queue.add(m); published++        // many producers in parallel (stage 3)
drain():    poll until empty; return List.copyOf             // single consumer (stage 4)
```
**Tests:** `ConcurrencyTest.busConcurrent` (no message lost).
