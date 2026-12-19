/* NEXUS 2.5D scene: a dependency-free canvas renderer.
 *
 * One projection function maps world coordinates (tiles) to the screen. A single parameter t in [0,1] morphs between
 * a flat top-down "2D" view (t = 0) and a dimetric isometric "3D" view (t = 1): the floor rotates by 45 degrees * t,
 * is squashed vertically by (1 - 0.5 t) and heights are lifted by t. Objects are painted back-to-front.
 */
(function () {
  const NX = (window.NX = window.NX || {});
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const lerp = (a, b, t) => a + (b - a) * t;
  const mix = (c1, c2, t) => [lerp(c1[0], c2[0], t), lerp(c1[1], c2[1], t), lerp(c1[2], c2[2], t)];
  const css = (c, a = 1) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${a})`;
  const shade = (c, k) => [clamp(c[0] * k, 0, 255), clamp(c[1] * k, 0, 255), clamp(c[2] * k, 0, 255)];

  // ------------------------------------------------------------------ layout (tile units)
  const FLOOR = { w: 15.6, d: 9.6 };
  const CX = FLOOR.w / 2, CY = FLOOR.d / 2;
  const RACK = { w: 3.5, d: 1.9 };
  const RACKS = { R1: { x: 1.0, y: 0.9 }, R2: { x: 5.2, y: 0.9 }, R3: { x: 9.4, y: 0.9 }, R4: { x: 1.0, y: 6.7 }, R5: { x: 5.2, y: 6.7 } };
  const SRV = { w: 1.5, d: 1.4, h: 1.15 };
  const CRACS = { A: { x: 2.0, y: 4.3 }, B: { x: 6.2, y: 4.3 }, C: { x: 10.4, y: 4.3 } };
  const CRAC = { w: 1.7, d: 1.0, h: 0.95 };
  const NOC = { x: 13.4, y: 0.9, w: 1.8, d: 1.9, h: 1.5 };
  const ROUTER = { x: 13.4, y: 4.3, w: 1.6, d: 1.0, h: 0.4 };
  const POWER = { x: 13.2, y: 6.7, w: 2.0, d: 1.9, h: 0.7 };
  const CHILLER = { x: 9.4, y: 6.7, w: 2.6, d: 1.9, h: 0.45 };
  const ZONE_COLOR = { A: [140, 200, 220], B: [244, 239, 232], C: [255, 157, 61] };

  const LINES = {
    net: [
      [[13.4, 4.8], [12.35, 4.8], [12.35, 3.3], [2.45, 3.3]],
      [[2.45, 3.3], [2.45, 2.85]], [[6.65, 3.3], [6.65, 2.85]], [[10.85, 3.3], [10.85, 2.85]],
      [[4.9, 3.3], [4.9, 5.95], [2.45, 5.95]], [[4.9, 5.95], [6.65, 5.95]],
      [[2.45, 5.95], [2.45, 6.65]], [[6.65, 5.95], [6.65, 6.65]]
    ],
    power: [
      [[13.2, 7.4], [12.85, 7.4], [12.85, 3.75], [3.05, 3.75]],
      [[3.05, 3.75], [3.05, 2.85]], [[7.25, 3.75], [7.25, 2.85]], [[11.45, 3.75], [11.45, 2.85]],
      [[2.85, 3.75], [2.85, 4.3]], [[7.05, 3.75], [7.05, 4.3]], [[11.25, 3.75], [11.25, 4.3]],
      [[12.85, 6.3], [3.25, 6.3]], [[3.25, 6.3], [3.25, 6.75]], [[7.25, 6.3], [7.25, 6.75]], [[10.7, 6.3], [10.7, 6.75]]
    ],
    fiber: [[[14.3, 2.8], [14.3, 4.3]]],
    coolant: [[[11.6, 6.75], [11.6, 5.55], [2.85, 5.55]]],
    coolantDrops: [
      { zone: 'A', pts: [[2.85, 5.55], [2.85, 5.3]] },
      { zone: 'B', pts: [[7.05, 5.55], [7.05, 5.3]] },
      { zone: 'C', pts: [[11.25, 5.55], [11.25, 5.3]] }
    ]
  };
  const JUNCTIONS = [[4.9, 3.3], [12.35, 3.3], [12.85, 3.75], [12.85, 6.3], [11.6, 5.55], [4.9, 5.95], [12.35, 4.8]];

  // Signal routes: a pulse travels from the source (router / UPS / chiller) to ONE component, and only while that
  // component needs assistance. Each route has an eased activity value in [0,1] so dots fade in and out smoothly.
  const NET0 = [[13.4, 4.8], [12.35, 4.8], [12.35, 3.3]];
  const PWR_TOP = [[13.2, 7.4], [12.85, 7.4], [12.85, 3.75]];
  const PWR_BOT = [[13.2, 7.4], [12.85, 7.4], [12.85, 6.3]];
  const COOL0 = [[11.6, 6.75], [11.6, 5.55]];
  const ROUTES = {
    'net:R1': NET0.concat([[2.45, 3.3], [2.45, 2.85]]),
    'net:R2': NET0.concat([[6.65, 3.3], [6.65, 2.85]]),
    'net:R3': NET0.concat([[10.85, 3.3], [10.85, 2.85]]),
    'net:R4': NET0.concat([[4.9, 3.3], [4.9, 5.95], [2.45, 5.95], [2.45, 6.65]]),
    'net:R5': NET0.concat([[4.9, 3.3], [4.9, 5.95], [6.65, 5.95], [6.65, 6.65]]),
    'pwr:R1': PWR_TOP.concat([[3.05, 3.75], [3.05, 2.85]]),
    'pwr:R2': PWR_TOP.concat([[7.25, 3.75], [7.25, 2.85]]),
    'pwr:R3': PWR_TOP.concat([[11.45, 3.75], [11.45, 2.85]]),
    'pwr:A': PWR_TOP.concat([[2.85, 3.75], [2.85, 4.3]]),
    'pwr:B': PWR_TOP.concat([[7.05, 3.75], [7.05, 4.3]]),
    'pwr:C': PWR_TOP.concat([[11.25, 3.75], [11.25, 4.3]]),
    'pwr:R4': PWR_BOT.concat([[3.25, 6.3], [3.25, 6.75]]),
    'pwr:R5': PWR_BOT.concat([[7.25, 6.3], [7.25, 6.75]]),
    'pwr:CH': PWR_BOT.concat([[10.7, 6.3], [10.7, 6.75]]),
    'cool:A': COOL0.concat([[2.85, 5.55], [2.85, 5.3]]),
    'cool:B': COOL0.concat([[7.05, 5.55], [7.05, 5.3]]),
    'cool:C': COOL0.concat([[11.25, 5.55], [11.25, 5.3]]),
    'fiber': [[14.3, 2.8], [14.3, 4.3]]
  };
  const ROUTE_STYLE = {
    net: { color: '#ffffff', speed: 2.2, gap: 1.3 },
    pwr: { color: '#ffd9a8', speed: 2.0, gap: 1.2 },
    cool: { color: '#d4f1fb', speed: 1.8, gap: 1.1 },
    fiber: { color: '#fff2c4', speed: 2.0, gap: 0.8 }
  };

  // ------------------------------------------------------------------ colours
  const TEMP_STOPS = [
    [28, [221, 215, 205]], [45, [233, 215, 178]], [60, [243, 180, 90]], [72, [238, 134, 60]], [85, [226, 74, 60]], [98, [168, 36, 34]]
  ];
  function tempColor(t) {
    if (t <= TEMP_STOPS[0][0]) return TEMP_STOPS[0][1];
    for (let i = 1; i < TEMP_STOPS.length; i++) {
      if (t <= TEMP_STOPS[i][0]) {
        const a = TEMP_STOPS[i - 1], b = TEMP_STOPS[i];
        return mix(a[1], b[1], (t - a[0]) / (b[0] - a[0]));
      }
    }
    return TEMP_STOPS[TEMP_STOPS.length - 1][1];
  }
  const GRAY = [98, 92, 87];
  const REBOOT = [126, 168, 201];

  function pointInPoly(px, py, poly) {
    let inside = false;
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
      const xi = poly[i][0], yi = poly[i][1], xj = poly[j][0], yj = poly[j][1];
      if (yi > py !== yj > py && px < ((xj - xi) * (py - yi)) / (yj - yi) + xi) inside = !inside;
    }
    return inside;
  }

  class Scene {
    constructor(canvas) {
      this.cv = canvas;
      this.ctx = canvas.getContext('2d');
      this.t = 1; this.tTarget = 1;
      this.zoom = 1; this.pan = [0, 0];
      this.reserve = { l: 330, r: 84, t: 80, b: 92 };
      this.servers = {}; this.zones = {}; this.racks = {}; this.slot = {};
      this.totals = { power: 0, budget: 4600, avgCool: 40 };
      this.hover = null; this.sel = null;
      this.hits = [];
      this.particles = [];
      this.flow = {}; this.pulses = {};
      this.time = 0; this.last = performance.now();
      this.onSelect = null;
      this.dpr = 1; this.w = 0; this.h = 0;
      this.fps = 0;
      this._bind();
      new ResizeObserver(() => this.resize()).observe(canvas);
      this.resize();
      requestAnimationFrame((n) => this._loop(n));
    }

    // -------------------------------------------------------------- input
    _bind() {
      const cv = this.cv;
      let drag = null;
      const pos = (e) => { const r = cv.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };
      cv.addEventListener('pointerdown', (e) => {
        cv.setPointerCapture(e.pointerId);
        drag = { x: e.clientX, y: e.clientY, px: this.pan[0], py: this.pan[1], moved: false };
      });
      cv.addEventListener('pointermove', (e) => {
        const [mx, my] = pos(e);
        if (drag) {
          const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
          if (Math.abs(dx) + Math.abs(dy) > 4) { drag.moved = true; cv.classList.add('dragging'); }
          if (drag.moved) this.pan = [drag.px + dx, drag.py + dy];
        }
        const h = this._pick(mx, my);
        this.hover = h ? h.type + ':' + h.id : null;
        cv.classList.toggle('pick', !!h && !(drag && drag.moved));
      });
      cv.addEventListener('pointerup', (e) => {
        const wasClick = drag && !drag.moved;
        drag = null; cv.classList.remove('dragging');
        if (wasClick) {
          const [mx, my] = pos(e);
          const h = this._pick(mx, my);
          this.select(h);
        }
      });
      cv.addEventListener('pointerleave', () => { this.hover = null; });
      cv.addEventListener('wheel', (e) => {
        e.preventDefault();
        this.zoomBy(e.deltaY < 0 ? 1.1 : 1 / 1.1);
      }, { passive: false });
    }

    _pick(mx, my) {
      for (let i = this.hits.length - 1; i >= 0; i--) {
        const h = this.hits[i];
        for (const poly of h.polys) if (pointInPoly(mx, my, poly)) return h;
      }
      return null;
    }

    select(h) {
      this.sel = h ? { type: h.type, id: h.id } : null;
      if (this.onSelect) this.onSelect(this.sel);
    }

    setMode(m) { this.tTarget = m === '3d' ? 1 : 0; }
    zoomBy(f) { this.zoom = clamp(this.zoom * f, 0.5, 3); }
    resetView() { this.zoom = 1; this.pan = [0, 0]; }
    resize() {
      const r = this.cv.getBoundingClientRect();
      this.dpr = window.devicePixelRatio || 1;
      this.w = r.width; this.h = r.height;
      this.cv.width = Math.round(r.width * this.dpr);
      this.cv.height = Math.round(r.height * this.dpr);
    }

    // -------------------------------------------------------------- data
    update(state) {
      state.racks.forEach((r) => {
        r.servers.forEach((sid, i) => { this.slot[sid] = { rack: r.id, idx: i }; });
        this.racks[r.id] = Object.assign(this.racks[r.id] || {}, { power: r.power, limit: r.limit, zone: r.zone });
      });
      state.servers.forEach((s) => {
        let d = this.servers[s.id];
        if (!d) d = this.servers[s.id] = { id: s.id, temp: s.temp, cpu: s.cpu, fail: 0, reboot: 0, lift: 0, seed: Math.random() * 10 };
        Object.assign(d, { rack: s.rack, zone: s.zone, tempT: s.temp, cpuT: s.cpu, status: s.status, health: s.health, cap: s.cap, power: s.power, mem: s.mem, wl: s.workloads.length });
      });
      state.zones.forEach((z) => {
        let d = this.zones[z.id];
        if (!d) d = this.zones[z.id] = { id: z.id, cool: z.cooling, angle: Math.random() * 6, lift: 0, alarm: 0 };
        Object.assign(d, { coolT: z.cooling, failed: z.failed, avgTemp: z.avgTemp, maxTemp: z.maxTemp, name: z.name });
      });
      this.totals = { power: state.totals.power, budget: state.totals.budget, avgCool: state.zones.reduce((a, z) => a + z.cooling, 0) / state.zones.length };
    }

    // -------------------------------------------------------------- projection
    _layout() {
      const R = this.reserve, t = this.t;
      const aw = Math.max(200, this.w - R.l - R.r), ah = Math.max(200, this.h - R.t - R.b);
      const sw = lerp(FLOOR.w, (FLOOR.w + FLOOR.d) * 0.7071, t);
      const sh = lerp(FLOOR.d, (FLOOR.w + FLOOR.d) * 0.3536 + 1.9, t);
      this.S = Math.min(aw / sw, ah / sh) * this.zoom;
      this.ox = R.l + aw / 2 + this.pan[0];
      this.oy = R.t + ah / 2 + this.pan[1] - 0.42 * this.S * t;
      const th = t * Math.PI / 4;
      this.c = Math.cos(th); this.s = Math.sin(th);
      this.sq = 1 - 0.5 * t; this.zk = 0.82 * t;
    }
    P(x, y, z = 0) {
      const dx = x - CX, dy = y - CY;
      const rx = dx * this.c - dy * this.s, ry = dx * this.s + dy * this.c;
      return [this.ox + rx * this.S, this.oy + ry * this.S * this.sq - z * this.S * this.zk];
    }
    depth(x, y) { const dx = x - CX, dy = y - CY; return dx * this.s + dy * this.c; }

    // -------------------------------------------------------------- primitives
    poly(pts, fill, stroke, lw) {
      const ctx = this.ctx;
      ctx.beginPath();
      pts.forEach((p, i) => (i ? ctx.lineTo(p[0], p[1]) : ctx.moveTo(p[0], p[1])));
      ctx.closePath();
      if (fill) { ctx.fillStyle = fill; ctx.fill(); }
      if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lw || 1; ctx.stroke(); }
    }
    circle(cx, cy, z, r, n = 28) {
      const pts = [];
      for (let i = 0; i < n; i++) { const a = (i / n) * Math.PI * 2; pts.push(this.P(cx + Math.cos(a) * r, cy + Math.sin(a) * r, z)); }
      return pts;
    }
    quadLerp(q, u, v) {
      return [q[0][0] + u * (q[1][0] - q[0][0]) + v * (q[3][0] - q[0][0]), q[0][1] + u * (q[1][1] - q[0][1]) + v * (q[3][1] - q[0][1])];
    }
    seg(q, u0, v0, u1, v1, color, lw) {
      const ctx = this.ctx, a = this.quadLerp(q, u0, v0), b = this.quadLerp(q, u1, v1);
      ctx.strokeStyle = color; ctx.lineWidth = lw; ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
    }
    cell(q, u0, v0, u1, v1, fill) {
      this.poly([this.quadLerp(q, u0, v0), this.quadLerp(q, u1, v0), this.quadLerp(q, u1, v1), this.quadLerp(q, u0, v1)], fill);
    }

    /** Extruded box. Returns the three visible faces as screen polygons: top, left (y+d side), right (x+w side). */
    box(x, y, w, d, h, base, o = {}) {
      const ctx = this.ctx, z0 = o.z0 || 0, z1 = z0 + h;
      const top = [this.P(x, y, z1), this.P(x + w, y, z1), this.P(x + w, y + d, z1), this.P(x, y + d, z1)];
      const left = [this.P(x, y + d, z0), this.P(x + w, y + d, z0), this.P(x + w, y + d, z1), this.P(x, y + d, z1)];
      const right = [this.P(x + w, y, z0), this.P(x + w, y + d, z0), this.P(x + w, y + d, z1), this.P(x + w, y, z1)];
      if (o.shadow !== false) {
        const sh = [this.P(x + 0.16, y + 0.2, 0), this.P(x + w + 0.16, y + 0.2, 0), this.P(x + w + 0.16, y + d + 0.2, 0), this.P(x + 0.16, y + d + 0.2, 0)];
        ctx.save(); ctx.shadowColor = 'rgba(50,38,28,0.42)'; ctx.shadowBlur = 16 * (this.S / 48);
        this.poly(sh, 'rgba(50,38,28,0.20)'); ctx.restore();
      }
      const cl = o.left || shade(base, 0.84), cr = o.right || shade(base, 0.66), ct = o.top || shade(base, 1.0);
      if (this.zk > 0.02) {
        this.poly(left, css(cl)); this.poly(right, css(cr));
      }
      if (o.glow) { ctx.save(); ctx.shadowColor = o.glow; ctx.shadowBlur = o.glowBlur || 22; this.poly(top, css(ct)); ctx.restore(); }
      else this.poly(top, css(ct));
      // subtle highlights
      ctx.strokeStyle = 'rgba(255,255,255,0.32)'; ctx.lineWidth = 1;
      ctx.beginPath(); ctx.moveTo(top[3][0], top[3][1]); ctx.lineTo(top[0][0], top[0][1]); ctx.lineTo(top[1][0], top[1][1]); ctx.stroke();
      if (this.zk > 0.02) { ctx.strokeStyle = 'rgba(255,255,255,0.14)'; ctx.beginPath(); ctx.moveTo(top[3][0], top[3][1]); ctx.lineTo(top[2][0], top[2][1]); ctx.lineTo(top[1][0], top[1][1]); ctx.stroke(); }
      else { ctx.strokeStyle = 'rgba(70,55,45,0.28)'; this.poly(top, null, 'rgba(70,55,45,0.28)', 1); }
      if (o.outline) {
        ctx.save(); ctx.shadowColor = o.outline; ctx.shadowBlur = 14;
        [top, left, right].forEach((f) => this.poly(f, null, o.outline, 2.2));
        ctx.restore();
      }
      return { top, left, right };
    }

    /** Vertical cylinder; returns top polygon. */
    cylinder(cx, cy, z0, r, h, base, o = {}) {
      const ctx = this.ctx, n = 30;
      const top = [], bot = [];
      for (let i = 0; i < n; i++) {
        const a = (i / n) * Math.PI * 2;
        top.push(this.P(cx + Math.cos(a) * r, cy + Math.sin(a) * r, z0 + h));
        bot.push(this.P(cx + Math.cos(a) * r, cy + Math.sin(a) * r, z0));
      }
      if (this.zk > 0.02) {
        for (let i = 0; i < n; i++) {
          const j = (i + 1) % n, a = ((i + 0.5) / n) * Math.PI * 2;
          const nx = Math.cos(a), ny = Math.sin(a);
          const rny = nx * this.s + ny * this.c;
          if (rny <= 0) continue;
          const light = 0.62 + 0.38 * clamp(0.5 - (nx * 0.55 - ny * 0.35), 0, 1) * 1.4;
          this.poly([bot[i], bot[j], top[j], top[i]], css(shade(base, light)));
        }
      }
      this.poly(top, css(shade(base, 1.04)), 'rgba(255,255,255,0.28)', 1);
      return top;
    }

    // -------------------------------------------------------------- labels
    _queueLabel(x, y, z, text, o = {}) { this.labels.push({ x, y, z, text, o }); }
    _drawLabels() {
      const ctx = this.ctx;
      const fs = clamp(this.S * 0.235, 10, 13.5);
      this.labels.forEach((L) => {
        const p = this.P(L.x, L.y, L.z);
        const o = L.o;
        ctx.font = `${o.weight || 700} ${(o.small ? fs - 1.5 : fs)}px Inter, system-ui, sans-serif`;
        const t1 = L.text, t2 = o.sub || '';
        const w1 = ctx.measureText(t1).width, w2 = t2 ? ctx.measureText(' ' + t2).width : 0;
        const padX = 8, h = o.small ? 18 : 22, w = w1 + w2 + padX * 2 + (o.dot ? 12 : 0);
        const x0 = p[0] - w / 2, y0 = p[1] - h - (o.lift == null ? 10 : o.lift);
        ctx.save();
        ctx.shadowColor = 'rgba(30,20,12,.28)'; ctx.shadowBlur = 8;
        ctx.beginPath(); ctx.roundRect(x0, y0, w, h, h / 2);
        ctx.fillStyle = o.bg || 'rgba(46,40,38,0.80)'; ctx.fill();
        ctx.shadowBlur = 0; ctx.strokeStyle = o.border || 'rgba(255,255,255,0.14)'; ctx.lineWidth = 1; ctx.stroke();
        ctx.restore();
        let tx = x0 + padX;
        if (o.dot) { ctx.fillStyle = o.dot; ctx.beginPath(); ctx.arc(tx + 3.5, y0 + h / 2, 3.5, 0, 7); ctx.fill(); tx += 12; }
        ctx.textBaseline = 'middle'; ctx.textAlign = 'left';
        ctx.fillStyle = o.color || '#f4efe9'; ctx.fillText(t1, tx, y0 + h / 2 + 0.5);
        if (t2) { ctx.fillStyle = o.subColor || '#ffb766'; ctx.fillText(' ' + t2, tx + w1, y0 + h / 2 + 0.5); }
        // leader tick
        ctx.strokeStyle = 'rgba(46,40,38,0.55)'; ctx.lineWidth = 1;
        ctx.beginPath(); ctx.moveTo(p[0], y0 + h); ctx.lineTo(p[0], p[1] - (o.lift == null ? 10 : o.lift) + 4); ctx.stroke();
      });
    }

    // -------------------------------------------------------------- flows
    _flow(pts, color, speed, count, size, alpha) {
      const ctx = this.ctx;
      let L = 0; const seg = [];
      for (let i = 1; i < pts.length; i++) { const l = Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]); seg.push(l); L += l; }
      if (L <= 0) return;
      for (let k = 0; k < count; k++) {
        let dist = ((this.time * speed + (k * L) / count) % L + L) % L;
        let i = 0; while (i < seg.length - 1 && dist > seg[i]) { dist -= seg[i]; i++; }
        const f = clamp(dist / seg[i], 0, 1);
        const x = lerp(pts[i][0], pts[i + 1][0], f), y = lerp(pts[i][1], pts[i + 1][1], f);
        const p = this.P(x, y, 0.04);
        ctx.save(); ctx.shadowColor = color; ctx.shadowBlur = 10; ctx.fillStyle = color; ctx.globalAlpha = alpha;
        ctx.beginPath(); ctx.arc(p[0], p[1], size, 0, 7); ctx.fill(); ctx.restore();
      }
    }
    _line(pts, color, w, glow, dash, alpha) {
      const ctx = this.ctx;
      const P = pts.map((p) => this.P(p[0], p[1], 0.02));
      ctx.save(); ctx.lineJoin = 'round'; ctx.lineCap = 'round';
      if (alpha != null) ctx.globalAlpha = alpha;
      if (dash) ctx.setLineDash(dash);
      if (glow) { ctx.shadowColor = glow; ctx.shadowBlur = 9; }
      ctx.strokeStyle = color; ctx.lineWidth = w;
      ctx.beginPath(); P.forEach((p, i) => (i ? ctx.lineTo(p[0], p[1]) : ctx.moveTo(p[0], p[1]))); ctx.stroke();
      ctx.restore();
    }

    // -------------------------------------------------------------- frame
    _loop(now) {
      const dt = Math.min(0.05, (now - this.last) / 1000);
      this.fps = this.fps * 0.9 + (1 / Math.max(dt, 0.001)) * 0.1;
      this.last = now; this.time += dt;
      this._step(dt);
      try { this._render(); } catch (e) { console.error('scene render error', e); }
      requestAnimationFrame((n) => this._loop(n));
    }

    _step(dt) {
      const kT = 1 - Math.exp(-dt * 2.4), kF = 1 - Math.exp(-dt * 3.0), kM = 1 - Math.exp(-dt * 6);
      this.t += (this.tTarget - this.t) * kM;
      if (Math.abs(this.tTarget - this.t) < 0.0008) this.t = this.tTarget;
      for (const id in this.servers) {
        const d = this.servers[id];
        if (d.tempT === undefined) continue;
        d.temp += (d.tempT - d.temp) * kT;
        d.cpu += (d.cpuT - d.cpu) * kT;
        d.fail += ((d.status === 'FAILED' ? 1 : 0) - d.fail) * kF;
        d.reboot += ((d.status === 'REBOOTING' ? 1 : 0) - d.reboot) * kF;
        const hov = this.hover === 'server:' + id || (this.sel && this.sel.type === 'server' && this.sel.id === id);
        d.lift += ((hov ? 0.14 : 0) - d.lift) * kM;
      }
      for (const id in this.zones) {
        const z = this.zones[id];
        if (z.coolT === undefined) continue;
        z.cool += (z.coolT - z.cool) * kT;
        z.alarm += ((z.failed ? 1 : 0) - z.alarm) * kF;
        z.angle += dt * (z.failed ? 0.25 : 1.5 + (z.cool / 100) * 11);
        const hov = this.hover === 'zone:' + id || (this.sel && this.sel.type === 'zone' && this.sel.id === id);
        z.lift += ((hov ? 0.12 : 0) - z.lift) * kM;
      }
      // signal routes: ease each route's activity toward its need (fade in ~0.4 s, fade out ~0.8 s)
      const need = this._needs();
      for (const key in ROUTES) {
        const target = need[key] ? 1 : 0, cur = this.flow[key] || 0;
        const k = 1 - Math.exp(-dt * (target > cur ? 5 : 2.5));
        this.flow[key] = cur + (target - cur) * k;
      }
      // heat particles
      for (const id in this.servers) {
        const d = this.servers[id], pos = this._srvPos(d);
        if (!pos || d.status !== 'ONLINE' || d.temp < 64) continue;
        const rate = (d.temp - 62) * 0.22;
        if (Math.random() < rate * dt && this.particles.length < 160) {
          this.particles.push({ x: pos.x + Math.random() * SRV.w, y: pos.y + Math.random() * SRV.d, z: SRV.h + d.lift, vz: 0.45 + Math.random() * 0.5, life: 0, max: 1.4 + Math.random() * 0.9, hot: clamp((d.temp - 64) / 30, 0, 1), dx: (Math.random() - 0.5) * 0.25 });
        }
      }
      this.particles = this.particles.filter((p) => { p.life += dt; p.z += p.vz * dt; p.x += p.dx * dt; return p.life < p.max; });
    }

    _srvPos(d) {
      const sl = this.slot[d.id]; if (!sl) return null;
      const r = RACKS[sl.rack]; if (!r) return null;
      return { x: r.x + 0.2 + sl.idx * (SRV.w + 0.1), y: r.y + 0.25 };
    }

    _render() {
      const ctx = this.ctx;
      ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
      ctx.clearRect(0, 0, this.w, this.h);
      this._layout();
      this.hits = []; this.labels = [];
      this._drawFloor();
      this._drawPools();
      this._drawLines();
      this._drawPlates();

      const items = [];
      const add = (x, y, h, fn) => items.push({ d: this.depth(x, y) + h * 0.01, fn });
      for (const id in RACKS) {
        for (let i = 0; i < 2; i++) {
          const sid = Object.keys(this.slot).find((k) => this.slot[k].rack === id && this.slot[k].idx === i);
          const d = sid && this.servers[sid];
          if (!d || d.tempT === undefined) continue;
          const pos = this._srvPos(d);
          add(pos.x + SRV.w / 2, pos.y + SRV.d / 2, 1, () => this._drawServer(d, pos));
        }
      }
      for (const id in CRACS) {
        const c = CRACS[id], z = this.zones[id];
        if (z) add(c.x + CRAC.w / 2, c.y + CRAC.d / 2, 0.5, () => this._drawCrac(id, c, z));
      }
      add(NOC.x + NOC.w / 2, NOC.y + NOC.d / 2, 1, () => this._drawNoc());
      add(ROUTER.x + ROUTER.w / 2, ROUTER.y + ROUTER.d / 2, 0, () => this._drawRouter());
      add(POWER.x + POWER.w / 2, POWER.y + POWER.d / 2, 0, () => this._drawPower());
      add(CHILLER.x + CHILLER.w / 2, CHILLER.y + CHILLER.d / 2, 0, () => this._drawChiller());
      JUNCTIONS.forEach((j) => add(j[0], j[1], 0, () => this.box(j[0] - 0.13, j[1] - 0.13, 0.26, 0.26, 0.2, [214, 207, 196], { shadow: false })));
      items.sort((a, b) => a.d - b.d);
      items.forEach((it) => it.fn());

      this._drawBeacons();
      this._drawParticles();
      this._drawLabels();
    }

    // -------------------------------------------------------------- static scenery
    _drawFloor() {
      const ctx = this.ctx, W = FLOOR.w, D = FLOOR.d, ch = 0.6, th = 0.5;
      const pts = [[ch, 0], [W - ch, 0], [W, ch], [W, D - ch], [W - ch, D], [ch, D], [0, D - ch], [0, ch]];
      // ground shadow
      ctx.save();
      ctx.shadowColor = 'rgba(40,28,18,0.45)'; ctx.shadowBlur = 40 * (this.S / 48);
      this.poly(pts.map((p) => this.P(p[0] + 0.3, p[1] + 0.4, -th)), 'rgba(40,28,18,0.25)');
      ctx.restore();
      // sides
      if (this.zk > 0.02) {
        for (let i = 0; i < pts.length; i++) {
          const a = pts[i], b = pts[(i + 1) % pts.length];
          const nx = b[1] - a[1], ny = -(b[0] - a[0]); const nl = Math.hypot(nx, ny);
          const n = [nx / nl, ny / nl];
          if (n[0] * this.s + n[1] * this.c <= 0.001) continue;
          const k = clamp(0.5 + 0.5 * (n[1] - n[0]) * 0.7071, 0, 1);
          const col = mix([128, 118, 108], [176, 166, 154], k);
          this.poly([this.P(a[0], a[1], 0), this.P(b[0], b[1], 0), this.P(b[0], b[1], -th), this.P(a[0], a[1], -th)], css(col));
        }
      }
      const g = ctx.createLinearGradient(...this.P(0, 0), ...this.P(W, D));
      g.addColorStop(0, '#dcd3c8'); g.addColorStop(1, '#cbc1b5');
      this.poly(pts.map((p) => this.P(p[0], p[1], 0)), g, 'rgba(255,255,255,0.35)', 1.2);
      // inset panel
      const ins = 0.35;
      const ip = [[ch + ins, ins], [W - ch - ins, ins], [W - ins, ch + ins], [W - ins, D - ch - ins], [W - ch - ins, D - ins], [ch + ins, D - ins], [ins, D - ch - ins], [ins, ch + ins]];
      this.poly(ip.map((p) => this.P(p[0], p[1], 0)), 'rgba(255,255,255,0.07)', 'rgba(110,94,80,0.30)', 1.2);
      // dot grid
      ctx.fillStyle = 'rgba(110,94,80,0.20)';
      for (let x = 1; x < W; x += 1) for (let y = 1; y < D; y += 1) {
        const p = this.P(x, y, 0); ctx.fillRect(p[0] - 0.8, p[1] - 0.8, 1.6, 1.6);
      }
    }

    _drawPools() {
      const ctx = this.ctx;
      for (const rid in RACKS) {
        const r = RACKS[rid], rk = this.racks[rid]; if (!rk) continue;
        const z = this.zones[rk.zone]; if (!z || z.cool === undefined) continue;
        const cx = r.x + RACK.w / 2, cy = r.y + RACK.d / 2;
        const p = this.P(cx, cy, 0);
        const rad = this.S * 2.9;
        const col = ZONE_COLOR[rk.zone] || [140, 200, 220];
        const a = 0.10 + (z.cool / 100) * 0.30;
        const alarm = z.alarm * (0.55 + 0.45 * Math.sin(this.time * 5));
        const c = mix(col, [229, 72, 59], clamp(z.alarm, 0, 1));
        const g = ctx.createRadialGradient(p[0], p[1], 0, p[0], p[1], rad);
        g.addColorStop(0, css(c, clamp(a + alarm * 0.3, 0, 0.7))); g.addColorStop(1, css(c, 0));
        ctx.save();
        ctx.translate(p[0], p[1]); ctx.scale(1, this.sq * 0.95 + 0.05); ctx.translate(-p[0], -p[1]);
        ctx.fillStyle = g; ctx.beginPath(); ctx.arc(p[0], p[1], rad, 0, 7); ctx.fill();
        ctx.restore();
      }
    }

    /** Which routes currently carry a signal: only components that need assistance get one. */
    _needs() {
      const need = {};
      const rackSrv = {};
      for (const id in this.servers) {
        const d = this.servers[id];
        if (!d.rack) continue;
        (rackSrv[d.rack] = rackSrv[d.rack] || []).push(d);
      }
      for (const rid in RACKS) {
        const list = rackSrv[rid] || [], rk = this.racks[rid];
        // network: workloads are being moved off a hot / failed server (or a migration just happened)
        if (list.some((d) => d.status === 'FAILED' || d.health === 'WARNING' || d.health === 'CRITICAL') || this.pulses['net:' + rid] > this.time) need['net:' + rid] = true;
        // power: the rack is drawing close to its limit, or a server in it is rebooting
        if ((rk && rk.power > rk.limit * 0.9) || list.some((d) => d.status === 'REBOOTING')) need['pwr:' + rid] = true;
      }
      for (const zid in this.zones) {
        const z = this.zones[zid];
        // coolant + CRAC power: the zone is warm and its (working) cooling unit is pushing harder
        const warm = !z.failed && ((z.maxTemp || 0) >= 60 || z.coolT > z.cool + 1.5 || this.pulses['cool:' + zid] > this.time);
        if (warm) { need['cool:' + zid] = true; need['pwr:' + zid] = true; need['pwr:CH'] = true; }
        if (this.pulses['pwr:' + zid] > this.time) need['pwr:' + zid] = true;
      }
      if (Object.keys(need).some((k) => k.startsWith('net:'))) need.fiber = true;
      return need;
    }

    /** Briefly activates a signal route (used when a migration / cooling action is reported). */
    pulse(key, seconds) { if (ROUTES[key]) this.pulses[key] = Math.max(this.pulses[key] || 0, this.time + (seconds || 2.5)); }

    _drawLines() {
      const sc = this.S / 46;
      LINES.net.forEach((l) => this._line(l, 'rgba(250,246,240,0.80)', 2 * sc + 0.6, null));
      LINES.fiber.forEach((l) => this._line(l, 'rgba(243,201,105,0.85)', 1.8 * sc + 0.6, null));
      LINES.power.forEach((l) => this._line(l, 'rgba(255,157,61,0.85)', 2.4 * sc + 0.6, null));
      LINES.coolant.forEach((l) => this._line(l, 'rgba(140,200,220,0.85)', 2.2 * sc + 0.6, null));
      LINES.coolantDrops.forEach((l) => {
        const z = this.zones[l.zone];
        if (z && z.alarm > 0.5) this._line(l.pts, 'rgba(229,72,59,0.95)', 2.2 * sc + 0.6, 'rgba(229,72,59,0.8)', [4, 4]);
        else this._line(l.pts, 'rgba(140,200,220,0.85)', 2.2 * sc + 0.6, null);
      });
      // signals: only on routes to components that need assistance
      const dot = 2.3 * sc + 0.8;
      for (const key in ROUTES) {
        const a = this.flow[key] || 0;
        if (a < 0.02) continue;
        const st = ROUTE_STYLE[key.split(':')[0]];
        const pts = ROUTES[key];
        this._line(pts, st.color, 2.4 * sc + 0.6, st.color, null, 0.35 * a);
        this._flow(pts, st.color, st.speed, Math.max(2, Math.round(this._len(pts) / st.gap)), dot, 0.95 * a);
      }
    }
    _len(l) { let L = 0; for (let i = 1; i < l.length; i++) L += Math.hypot(l[i][0] - l[i - 1][0], l[i][1] - l[i - 1][1]); return L; }

    _drawPlates() {
      for (const rid in RACKS) {
        const r = RACKS[rid], rk = this.racks[rid];
        const sel = this.sel && this.sel.type === 'rack' && this.sel.id === rid;
        const hov = this.hover === 'rack:' + rid;
        const over = rk && rk.power > rk.limit;
        const f = this.box(r.x, r.y, RACK.w, RACK.d, 0.1, [238, 231, 221], { outline: sel ? '#ff9d3d' : hov ? 'rgba(255,255,255,0.9)' : over ? '#e5483b' : null });
        const zc = ZONE_COLOR[rk ? rk.zone : 'A'] || [140, 200, 220];
        this.cell(f.top, 0.03, 0.9, 0.97, 0.985, css(zc, 0.85));
        this.hits.push({ type: 'rack', id: rid, polys: [f.top, f.left, f.right], prio: 0 });
        this._queueLabel(r.x + 0.55, r.y + RACK.d + 0.02, 0.1, rid, { small: true, lift: -2, bg: 'rgba(255,255,255,0.78)', color: '#3b322d', border: 'rgba(0,0,0,0.08)', sub: rk ? Math.round(rk.power) + 'W' : '', subColor: over ? '#d4352a' : '#7a6e64' });
      }
    }

    // -------------------------------------------------------------- objects
    _drawServer(d, pos) {
      const ctx = this.ctx;
      const failAmt = clamp(d.fail, 0, 1), rebAmt = clamp(d.reboot, 0, 1);
      let base = tempColor(d.temp);
      base = mix(base, GRAY, failAmt);
      if (rebAmt > 0.02) base = mix(base, REBOOT, rebAmt * (0.55 + 0.35 * Math.sin(this.time * 6)));
      const hot = d.status === 'ONLINE' ? clamp((d.temp - 66) / 28, 0, 1) : 0;
      const sel = this.sel && this.sel.type === 'server' && this.sel.id === d.id;
      const hov = this.hover === 'server:' + d.id;
      const f = this.box(pos.x, pos.y, SRV.w, SRV.d, SRV.h, base, {
        z0: 0.1 + d.lift,
        glow: hot > 0.05 ? css([229, 72, 59], 0.35 + hot * 0.55) : null, glowBlur: 12 + hot * 26,
        outline: sel ? '#ff9d3d' : hov ? 'rgba(255,255,255,0.95)' : null
      });
      this.hits.push({ type: 'server', id: d.id, polys: [f.top, f.left, f.right], prio: 2 });
      const dark = 'rgba(40,30,24,0.20)';
      // top vents
      for (let i = 1; i <= 4; i++) this.seg(f.top, 0.12, i * 0.2, 0.88, i * 0.2, dark, 1.4);
      if (hot > 0.05) {
        const c = this.circle(pos.x + SRV.w / 2, pos.y + SRV.d / 2, SRV.h + 0.1 + d.lift, 0.5);
        this.poly(c, css([255, 120, 70], 0.16 + hot * 0.3));
      }
      // front (left) face: drive bays + LED + cpu pips
      for (let i = 0; i < 3; i++) {
        this.cell(f.left, 0.08, 0.40 + i * 0.16, 0.66, 0.46 + i * 0.16, dark);
        this.cell(f.left, 0.70, 0.40 + i * 0.16, 0.74, 0.46 + i * 0.16, 'rgba(40,30,24,0.28)');
      }
      const health = d.health;
      const led = failAmt > 0.5 ? [120, 112, 106] : health === 'CRITICAL' ? [229, 72, 59] : health === 'WARNING' ? [243, 176, 74] : rebAmt > 0.5 ? [126, 168, 201] : [95, 207, 143];
      const blink = failAmt > 0.5 ? 0.3 : 0.65 + 0.35 * Math.sin(this.time * 4 + d.seed);
      const lc = this.quadLerp(f.left, 0.88, 0.80);
      ctx.save(); ctx.shadowColor = css(led); ctx.shadowBlur = 8; ctx.fillStyle = css(led, blink);
      ctx.beginPath(); ctx.arc(lc[0], lc[1], clamp(this.S * 0.045, 1.6, 3.6), 0, 7); ctx.fill(); ctx.restore();
      const pips = 8, lit = Math.round((d.cpu / 100) * pips);
      for (let i = 0; i < pips; i++) {
        const u0 = 0.08 + i * 0.105, on = i < lit;
        const col = on ? (d.cpu > 85 ? 'rgba(229,72,59,0.95)' : d.cpu > 65 ? 'rgba(243,176,74,0.95)' : 'rgba(255,157,61,0.9)') : 'rgba(40,30,24,0.18)';
        this.cell(f.left, u0, 0.12, u0 + 0.08, 0.26, col);
      }
      // right face vents
      for (let i = 1; i <= 5; i++) this.seg(f.right, i / 6, 0.18, i / 6, 0.82, 'rgba(30,22,18,0.16)', 1.2);

      // label
      const status = d.status === 'FAILED' ? 'OFFLINE' : d.status === 'REBOOTING' ? 'REBOOT' : Math.round(d.temp) + '°C';
      const subColor = d.status !== 'ONLINE' ? '#cfc6bd' : d.temp >= 85 ? '#ff8a7e' : d.temp >= 70 ? '#ffc977' : '#9be8bd';
      this._queueLabel(pos.x + SRV.w / 2, pos.y + SRV.d / 2, SRV.h + 0.1 + d.lift, d.id, { sub: status, subColor, border: sel ? '#ff9d3d' : 'rgba(255,255,255,0.14)' });
    }

    _drawCrac(id, c, z) {
      const ctx = this.ctx;
      const alarm = clamp(z.alarm, 0, 1);
      const base = mix([229, 224, 216], [112, 104, 98], alarm * 0.85);
      const sel = this.sel && this.sel.type === 'zone' && this.sel.id === id;
      const hov = this.hover === 'zone:' + id;
      const f = this.box(c.x, c.y, CRAC.w, CRAC.d, CRAC.h, base, { z0: 0.06 + z.lift, outline: sel ? '#ff9d3d' : hov ? 'rgba(255,255,255,0.95)' : null, glow: alarm > 0.3 ? 'rgba(229,72,59,0.8)' : null, glowBlur: 20 });
      this.hits.push({ type: 'zone', id, polys: [f.top, f.left, f.right], prio: 1 });
      const cx = c.x + CRAC.w / 2, cy = c.y + CRAC.d / 2, zt = 0.06 + z.lift + CRAC.h + 0.01;
      const ring = this.circle(cx, cy, zt, 0.4);
      this.poly(ring, 'rgba(58,68,78,0.78)', css([140, 200, 220], 0.3 + z.cool / 160), 1.6);
      for (let i = 0; i < 5; i++) {
        const a = z.angle + (i * Math.PI * 2) / 5;
        const p0 = this.P(cx, cy, zt), p1 = this.P(cx + Math.cos(a) * 0.36, cy + Math.sin(a) * 0.36, zt), p2 = this.P(cx + Math.cos(a + 0.5) * 0.3, cy + Math.sin(a + 0.5) * 0.3, zt);
        this.poly([p0, p1, p2], alarm > 0.5 ? 'rgba(180,170,165,0.7)' : 'rgba(205,236,247,0.9)');
      }
      if (alarm > 0.5) {
        const k = 0.28, a = this.P(cx - k, cy - k, zt), b = this.P(cx + k, cy + k, zt), cc = this.P(cx - k, cy + k, zt), dd = this.P(cx + k, cy - k, zt);
        ctx.save(); ctx.strokeStyle = '#ff5a4d'; ctx.lineWidth = 3; ctx.shadowColor = '#e5483b'; ctx.shadowBlur = 10;
        ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.moveTo(cc[0], cc[1]); ctx.lineTo(dd[0], dd[1]); ctx.stroke(); ctx.restore();
      }
      for (let i = 0; i < 4; i++) this.seg(f.left, 0.1, 0.25 + i * 0.16, 0.7, 0.25 + i * 0.16, 'rgba(60,50,45,0.22)', 1.4);
      const lc = this.quadLerp(f.left, 0.86, 0.8);
      ctx.save(); const col = alarm > 0.5 ? '#ff5a4d' : '#8cc8dc'; ctx.shadowColor = col; ctx.shadowBlur = 8; ctx.fillStyle = col;
      ctx.beginPath(); ctx.arc(lc[0], lc[1], clamp(this.S * 0.045, 1.6, 3.6), 0, 7); ctx.fill(); ctx.restore();
      this._queueLabel(cx, cy, zt + 0.1, 'Zone ' + id, { dot: alarm > 0.5 ? '#e5483b' : '#8cc8dc', sub: alarm > 0.5 ? 'FAILED' : Math.round(z.cool) + '%', subColor: alarm > 0.5 ? '#ff8a7e' : '#bfe6f3', border: sel ? '#ff9d3d' : 'rgba(255,255,255,0.14)' });
    }

    _drawNoc() {
      const ctx = this.ctx;
      const f = this.box(NOC.x, NOC.y, NOC.w, NOC.d, NOC.h, [214, 208, 199]);
      for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) {
        const on = Math.sin(this.time * 0.7 + c * 1.7 + r * 2.9) > -0.25;
        this.cell(f.left, 0.1 + c * 0.22, 0.12 + r * 0.2, 0.24 + c * 0.22, 0.24 + r * 0.2, on ? 'rgba(255,205,130,0.92)' : 'rgba(60,50,45,0.35)');
      }
      for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) this.cell(f.right, 0.1 + c * 0.22, 0.12 + r * 0.2, 0.24 + c * 0.22, 0.24 + r * 0.2, Math.sin(this.time * 0.5 + c * 2.3 + r * 1.1) > 0 ? 'rgba(255,205,130,0.75)' : 'rgba(60,50,45,0.3)');
      const m0 = this.P(NOC.x + NOC.w / 2, NOC.y + NOC.d / 2, NOC.h), m1 = this.P(NOC.x + NOC.w / 2, NOC.y + NOC.d / 2, NOC.h + 0.7);
      ctx.strokeStyle = 'rgba(70,60,55,0.8)'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(m0[0], m0[1]); ctx.lineTo(m1[0], m1[1]); ctx.stroke();
      ctx.save(); ctx.fillStyle = Math.sin(this.time * 4) > 0 ? '#ff5a4d' : '#7a2a26'; ctx.shadowColor = '#ff5a4d'; ctx.shadowBlur = 8; ctx.beginPath(); ctx.arc(m1[0], m1[1], 2.6, 0, 7); ctx.fill(); ctx.restore();
      this._queueLabel(NOC.x + NOC.w / 2, NOC.y + NOC.d / 2, NOC.h + 0.75, 'Operations Center', { small: true, weight: 600, lift: 12 });
    }

    _drawRouter() {
      const ctx = this.ctx;
      const f = this.box(ROUTER.x, ROUTER.y, ROUTER.w, ROUTER.d, ROUTER.h, [226, 220, 211]);
      for (let i = 0; i < 6; i++) {
        const on = Math.sin(this.time * (3 + i * 0.7) + i) > -0.2;
        const p = this.quadLerp(f.left, 0.12 + i * 0.13, 0.5);
        ctx.fillStyle = on ? (i % 3 === 0 ? '#ff9d3d' : '#5fcf8f') : 'rgba(60,50,45,0.4)';
        ctx.beginPath(); ctx.arc(p[0], p[1], clamp(this.S * 0.035, 1.4, 2.8), 0, 7); ctx.fill();
      }
      [0.35, 1.15].forEach((o) => this.cylinder(ROUTER.x + o, ROUTER.y + 0.5, ROUTER.h, 0.07, 0.5, [60, 54, 50], { shadow: false }));
      this._queueLabel(ROUTER.x + ROUTER.w / 2, ROUTER.y + ROUTER.d / 2, ROUTER.h + 0.5, 'Edge Router', { small: true, weight: 600, lift: 6 });
    }

    _drawChiller() {
      const ctx = this.ctx;
      this.box(CHILLER.x, CHILLER.y, CHILLER.w, CHILLER.d, CHILLER.h, [220, 214, 205]);
      const avg = this.totals.avgCool / 100;
      [[0.75, 0.95], [1.85, 0.95]].forEach((o, i) => {
        this.cylinder(CHILLER.x + o[0], CHILLER.y + o[1], CHILLER.h, 0.55, 0.85, [232, 226, 216], { shadow: false });
        const ring = this.circle(CHILLER.x + o[0], CHILLER.y + o[1], CHILLER.h + 0.86, 0.38);
        this.poly(ring, null, css([140, 200, 220], 0.4 + 0.5 * avg), 2);
        const wave = this.circle(CHILLER.x + o[0], CHILLER.y + o[1], CHILLER.h + 0.86, 0.12 + ((this.time * 0.4 + i * 0.5) % 1) * 0.26);
        this.poly(wave, null, css([140, 200, 220], 0.5), 1.4);
      });
      this._queueLabel(CHILLER.x + CHILLER.w / 2, CHILLER.y + CHILLER.d / 2, CHILLER.h + 0.95, 'Chiller Plant', { small: true, weight: 600, lift: 6 });
    }

    _drawPower() {
      const ctx = this.ctx;
      const f = this.box(POWER.x, POWER.y, POWER.w, POWER.d, POWER.h, [108, 100, 93], { left: [128, 119, 111], right: [88, 81, 75], top: [150, 140, 131] });
      this.seg(f.left, 0.06, 0.55, 0.94, 0.55, 'rgba(255,157,61,0.98)', 3);
      ctx.save(); ctx.shadowColor = '#ff9d3d'; ctx.shadowBlur = 12; this.seg(f.left, 0.06, 0.55, 0.94, 0.55, 'rgba(255,170,80,0.7)', 1.6); ctx.restore();
      const load = clamp(this.totals.power / this.totals.budget, 0, 1.1);
      for (let i = 0; i < 6; i++) {
        const cx = POWER.x + 0.35 + (i % 3) * 0.55, cy = POWER.y + 0.4 + Math.floor(i / 3) * 0.8;
        const lit = i / 6 < load;
        this.box(cx, cy, 0.42, 0.55, 0.32, [232, 224, 212], { z0: POWER.h, shadow: false, top: lit ? [255, 200, 130] : [232, 224, 212] });
      }
      this._queueLabel(POWER.x + POWER.w / 2, POWER.y + POWER.d / 2, POWER.h + 0.4, 'Power · UPS', { small: true, weight: 600, lift: 6 });
    }

    // -------------------------------------------------------------- effects
    _drawBeacons() {
      const ctx = this.ctx;
      for (const id in this.servers) {
        const d = this.servers[id], pos = this._srvPos(d);
        if (!pos || d.tempT === undefined) continue;
        const crit = (d.status === 'ONLINE' && d.temp >= 85) || d.status === 'FAILED';
        if (!crit) continue;
        const ph = (this.time * 0.9 + d.seed) % 1;
        const c = this.circle(pos.x + SRV.w / 2, pos.y + SRV.d / 2, 0.02, 1.0 + ph * 1.1);
        ctx.save(); this.poly(c, null, css([229, 72, 59], 0.7 * (1 - ph)), 2.4); ctx.restore();
      }
      for (const id in this.zones) {
        const z = this.zones[id];
        if (z.alarm < 0.5) continue;
        const c0 = CRACS[id]; const ph = (this.time * 0.8) % 1;
        this.poly(this.circle(c0.x + CRAC.w / 2, c0.y + CRAC.d / 2, 0.02, 1.1 + ph * 1.3), null, css([229, 72, 59], 0.7 * (1 - ph)), 2.4);
      }
      // selection pulse on the floor
      if (this.sel) {
        let cx, cy, r = 1.4;
        if (this.sel.type === 'server') { const d = this.servers[this.sel.id]; const p = d && this._srvPos(d); if (p) { cx = p.x + SRV.w / 2; cy = p.y + SRV.d / 2; r = 1.15; } }
        else if (this.sel.type === 'zone') { const c = CRACS[this.sel.id]; cx = c.x + CRAC.w / 2; cy = c.y + CRAC.d / 2; r = 1.2; }
        else if (this.sel.type === 'rack') { const c = RACKS[this.sel.id]; cx = c.x + RACK.w / 2; cy = c.y + RACK.d / 2; r = 2.2; }
        if (cx !== undefined) {
          const a = 0.35 + 0.25 * Math.sin(this.time * 4);
          ctx.save(); ctx.shadowColor = '#ff9d3d'; ctx.shadowBlur = 12;
          this.poly(this.circle(cx, cy, 0.03, r + 0.1 * Math.sin(this.time * 4)), null, css([255, 157, 61], a + 0.3), 2);
          ctx.restore();
        }
      }
    }

    _drawParticles() {
      const ctx = this.ctx;
      this.particles.forEach((p) => {
        const k = p.life / p.max, pt = this.P(p.x, p.y, p.z);
        const col = mix([255, 150, 70], [120, 110, 105], k);
        ctx.fillStyle = css(col, (1 - k) * (0.35 + p.hot * 0.5));
        ctx.beginPath(); ctx.arc(pt[0], pt[1], 1.6 + k * 4.2 * (this.S / 48), 0, 7); ctx.fill();
      });
    }

    // -------------------------------------------------------------- public helpers
    /** Screen anchor (top centre) of an entity, used to place the info popup. */
    anchorOf(sel) {
      if (!sel) return null;
      if (sel.type === 'server') { const d = this.servers[sel.id]; const p = d && this._srvPos(d); return p ? this.P(p.x + SRV.w / 2, p.y + SRV.d / 2, SRV.h + 0.3) : null; }
      if (sel.type === 'zone') { const c = CRACS[sel.id]; return c ? this.P(c.x + CRAC.w / 2, c.y + CRAC.d / 2, CRAC.h + 0.3) : null; }
      if (sel.type === 'rack') { const c = RACKS[sel.id]; return c ? this.P(c.x + RACK.w / 2, c.y + RACK.d / 2, 0.5) : null; }
      return null;
    }
  }

  NX.Scene = Scene;
})();
