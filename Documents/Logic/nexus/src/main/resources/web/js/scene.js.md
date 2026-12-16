# scene.js – 2.5D canvas renderer

## Projection
One function maps world tiles (x, y, z) to screen. Parameter t ∈ [0,1]: t = 0 flat top-down 2D, t = 1 isometric 3D
(floor rotated 45°·t, squashed by 1 − 0.5t, heights lifted by t). Mode switch animates t.

## Frame loop (requestAnimationFrame)
```
_step(dt): ease displayed temperature/cpu toward real values (smooth colour), ease fail/reboot/alarm amounts,
           ease each signal route's activity toward need (fade in fast, out slow), spawn/advance heat particles
_render(): floor, cooling pools, lines + active signal routes, rack plates, then objects sorted back-to-front
           (servers, cooling units, NOC, router, UPS, chiller, junctions), beacons, particles, labels
```

## Signal routes (fix for BUG-04)
Routes from router → rack, UPS → rack / cooling unit / chiller, chiller → zone. `_needs()` marks a route active when:
network – rack has a hot/failed server or a recent migration pulse; power – rack ≥ 90 % of limit or a server rebooting;
coolant + CRAC power – zone max temp ≥ 60 °C or cooling rising or recent cooling pulse. Inactive routes draw no dots.
`pulse(key, seconds)` lets app.js light a route briefly.

## Other
Server colour from temperature stops (beige → amber → orange → red); hit-testing by point-in-polygon for clicks;
hover lift; selection ring; zoom/pan; `anchorOf(sel)` positions the popup.
