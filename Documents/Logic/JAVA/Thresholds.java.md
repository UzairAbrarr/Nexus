# Thresholds – operating limits

## Purpose
Single place for all simulation constants (illustrative values, not real standards).

| Constant | Value |
|---|---|
| AMBIENT_C | 22 |
| WARN_TEMP_C / CRITICAL_TEMP_C / TRIP_TEMP_C | 70 / 85 / 98 |
| MIN_COOLING / MAX_COOLING | 10 / 100 |
| MIN_THROTTLE / MAX_THROTTLE | 20 / 100 |
| RACK_POWER_LIMIT_W / DC_POWER_BUDGET_W | 650 / 4600 |
| MIGRATE_TARGET_MAX_TEMP_C / MIGRATE_TARGET_MAX_CPU | 62 / 85 |
| MIGRATE_MAX_ROUTE_COST / MIGRATE_COOLDOWN_TICKS | 4 / 3 |
| REBOOT_TICKS / MIN_DOWNTIME_BEFORE_RESTART | 5 / 2 |

Final class with private constructor (no instances).
