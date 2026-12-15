# RecoveryAgent

## Purpose
Owner of restarts; safety net when no policy restarts failed equipment.

## Logic
```
COOLING_SAFETY_NET_TICKS = 12, SERVER_SAFETY_NET_TICKS = 30
observe(snap, bus):
    for zone failed >= 12 ticks   -> RESTART_COOLING (priority 90, "RecoverySafetyNet")
    for server failed >= 30 ticks -> RESTART_SERVER  (priority 90)
```
With default policies (restart after > 3 ticks) the safety net rarely fires; it matters when users switch policies off.
