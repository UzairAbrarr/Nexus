# WorkloadAgent

## Purpose
Owner of migrations. Adds a fairness rule on top of the ADT's own checks.

## Logic
```
handle(r):
    if MIGRATE:
        prev = lastMigrationTick.put(server, r.tick)
        if prev == r.tick: return controller.reject(r, "one migration per server per tick")
    return super.handle(r)        // DataCenter.migrateOne picks the target recursively, atomically
```
