# CoolingAgent

## Purpose
Owner of cooling changes; emergency reaction to critical temperatures.

## Logic
```
MAX_STEP = 30
handle(r): if increase/decrease and amount > 30 -> copy request with amount 30; super.handle
react(messages, tick):
    for m with topic THERMAL_CRITICAL:
        if lastEmergency[zone] within 4 ticks: skip
        lastEmergency[zone] = tick
        add ActionRequest(INCREASE_COOLING, zone, 25, priority 100, policy "EmergencyCooling")
resetStats(): also clear lastEmergency
```
