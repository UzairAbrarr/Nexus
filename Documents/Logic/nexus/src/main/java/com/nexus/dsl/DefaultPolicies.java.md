# DefaultPolicies – shipped policy script

## Purpose
The script active at start-up (and loaded by “Restore default values”).

| Policy | Scope | Prio | When | Then |
|---|---|---|---|---|
| CoolingBoost | zone | 10 | maxtemp > 58 and cooling < 90 | increase cooling by 12 |
| CoolingEco | zone | 5 | maxtemp < 40 and cooling > 30 | decrease cooling by 5 |
| CoolingFailover | zone | 40 | status == FAILED and downtime > 3 | restart, alert |
| HotServerMigrate | server | 20 | temp > 66 and status == ONLINE | migrate workload, alert |
| CriticalThrottle | server | 30 | temp > 85 and status == ONLINE | throttle to 55 |
| ReleaseThermalThrottle | server | 8 | cap < 60 and temp < 50 | unthrottle |
| RackPowerCap | rack | 15 | power > 650 | throttle to 70 |
| RackPowerRelease | rack | 7 | power < 560 | unthrottle |
| EvacuateFailed | server | 25 | status == FAILED | migrate workload |
| AutoRecover | server | 12 | status == FAILED and downtime > 3 | restart |

Stored as a Java text block. The engine refuses to start if it does not parse (guard).
