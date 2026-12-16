# style.css – visual design

## Design
- Taupe background gradient, dark translucent “glass” panels (backdrop blur), orange accent (#ff9d3d), status colours
  green / amber / red / blue.
- **Alerts:** rows keep their DOM node; `.entering` plays a one-time fade-in animation; `.lvl-crit` red border; `.resolved` green border;
  `.leaving` transitions opacity, transform, max-height, margin and padding to 0 (smooth collapse). Empty-state overlay fades in only after a delay.
- **Popup:** sections `.pp-sec`, fault buttons `.btn.fault` (red tint), disabled buttons dimmed.
- **Policies:** two-column grid of `.pcard`s with inline number inputs, `.off` dims a card; settings with range slider; collapsible `.adv`.
- Responsive breakpoints at 1280 px and 1100 px.
