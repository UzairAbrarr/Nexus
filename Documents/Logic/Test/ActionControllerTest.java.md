# ActionControllerTest – safety layer (8)

- Valid cooling increase approved and audited.
- Rejections: cooling at limit, unknown zone, failed unit, out-of-range set.
- Throttle below minimum is a safety violation; valid throttle and release.
- Restart only failed servers after minimum downtime (BVA 1 / 2 ticks).
- Migration delegated to the atomic ADT operation. Alerts always approved.
- Identical rejections counted every time but logged once per window. Reset clears counters.
