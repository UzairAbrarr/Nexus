# PowerAgent

## Purpose
Watch rack power (650 W) and the data-center budget (4600 W); execute THROTTLE / UNTHROTTLE.

## Logic
```
observe(snap, bus):
    for rack r:
        was = rackOver[r]
        over = was ? power > 0.92*650 : power > 650      // hysteresis avoids flapping
        publish RACK_POWER on rising edge, RACK_POWER_OK on falling edge
    dcOver toggles -> DC_POWER / DC_POWER_OK
    return []
```
