# MonitoringAgent

## Purpose
Detect state **transitions** and publish them; turn bus messages into audit-log alerts; execute ALERT actions.

## Logic
```
observe(snap, bus):
    for server s: now = s.health(); old = lastHealth.put(id, now) (default NORMAL)
        if now != old:
            WARNING (from NORMAL) -> THERMAL_WARNING
            CRITICAL              -> THERMAL_CRITICAL
            OFFLINE & FAILED      -> SERVER_OFFLINE
            NORMAL                -> SERVER_RECOVERED ("back online" / "temperature back to normal")
    for zone z: failed now vs before -> COOLING_FAILURE / COOLING_RESTORED
    return []   // monitoring proposes no actions itself
consume(messages, log): append each message as an event (level from message)
```
Edge-triggered: one message per change, not one per tick. State maps are ConcurrentHashMaps.
