# app.js – dashboard controller

## Responsibilities
Poll `/api/state` every 450 ms and render every panel; handle all user input.

## Main logic
```
poll(): st = GET /api/state -> onState(st); setTimeout(poll, 450)
onState(st): chips, scene.update(st), gauge, renderAlerts, indicators, popup, backend (if visible),
             policy card stats (if visible), settings sync, notifyEvents
```

## Alerts (persistent, keyed – fix for BUG-01)
```
conditions(st): failed/rebooting server, hot/critical server, failed cooling unit, rack over limit, DC over budget
  each with a stable key (e.g. "srv:S03:fail", "zone:B")
renderAlerts:
  for live condition: create row once (insert at top) or update text in place; reset resolved state
  for row not live: after 1.5 s mark "resolved, fixed after N s"; after 1.6 s more add .leaving; remove after 0.7 s
  header "N active" / "all clear"; empty overlay when no rows
```

## Popup (component inspector)
```
renderPopup(): build HTML for server / zone / rack with properties, Operator controls and "Simulate a fault"
  only replace innerHTML if it changed and no pointer is pressed inside (fix for BUG-02)
click data-cmd   -> POST /api/command (MIGRATE, THROTTLE 50, UNTHROTTLE, RESTART_SERVER, RESTART_COOLING)
click data-zc    -> SET_COOLING current ± 10
click data-fault -> POST /api/inject for SPIKE/SURGE/SERVER_FAILURE/COOLING_FAILURE;
                    ZONE_HEAT = SPIKE every online server of the zone; RACK_SURGE / RACK_HEAT = SURGE / SPIKE both rack servers
```

## Events → signal pulses
New ACTION events mentioning a route/migration pulse the network route of the involved racks; “Zone X cooling …” pulses the coolant route.

## Policies tab
```
TEMPLATES: 10 cards {name, prio, scope, title, sentence with {params}, param ranges, dsl(params)}
generateScript(): for each card: "// @ui Name on|off k=v ..." + (on ? policy text : nothing)
syncFromScript(text): parse @ui markers; if none, card on iff "policy Name" exists
change on card -> clamp to range -> debounce 450 ms -> POST /api/policy -> status "✓ Applied (version N)" or diagnostics
settings: random faults switch (synced with dock), gap slider -> POST /api/sim/gap
Advanced: editor with gutter, validate on typing (350 ms), apply, faulty sample, AST tree, reference
```
Hash `#policy` / `#backend` opens a tab directly.
