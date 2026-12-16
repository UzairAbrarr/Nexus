# index.html – dashboard structure

## Layout
- **Top bar:** brand, topology chip, tabs (Simulation, Backend Logic, Policies), status chips (state, tick, policy version, assertions).
- **Simulation view:** `<canvas id="scene">`; left column (Thermal Stress gauge, Alerts card with empty-state overlay, Indicators);
  view controls (2D/3D, zoom, fit); legend; dock (play, step, reset, speed 1×/2×/4×, Auto events switch, hint text, Random fault);
  popup container; toast container.
- **Backend view:** pipeline, 4 charts, agents, policy table, concurrency lanes, concepts checklist, rejection reasons, event stream with filter.
- **Policies view:** policy cards grid; Simulation settings (random faults switch, gap slider 3–60); Status card with
  “Restore default values”; collapsible **Advanced** section (editor with gutter, Validate/Apply/Load faulty sample/Reload, diagnostics, AST, reference).
- Scripts: charts.js, scene.js, app.js.
