# charts.js – chart helpers

## Functions
- `NX.lineChart(canvas, {x, series[{data, color, fill}], yMin, yMax, lines[{y, color, label}], fmt})` – grid, threshold lines, filled areas, end dots.
- `NX.barChart(canvas, {x, stacks[{data, color}]})` – stacked bars (approved / rejected per tick).
Device-pixel-ratio aware; no external library.
