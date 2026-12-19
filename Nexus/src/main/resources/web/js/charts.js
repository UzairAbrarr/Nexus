/* Tiny dependency-free chart helpers (line / area / stacked bars) used by the Backend Logic tab. */
(function () {
  const NX = (window.NX = window.NX || {});

  function setup(canvas) {
    const dpr = window.devicePixelRatio || 1;
    const r = canvas.getBoundingClientRect();
    const w = Math.floor(r.width), h = Math.floor(r.height);
    if (w < 20 || h < 20) return null;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
    }
    const ctx = canvas.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);
    return { ctx, w, h };
  }

  function niceMax(v) {
    if (v <= 0) return 1;
    const p = Math.pow(10, Math.floor(Math.log10(v)));
    const f = v / p;
    return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * p;
  }

  function frame(ctx, w, h, pad, yMin, yMax, ticks, fmt, xs) {
    ctx.font = '10.5px Inter, system-ui, sans-serif';
    ctx.textBaseline = 'middle';
    ctx.textAlign = 'right';
    for (let i = 0; i <= ticks; i++) {
      const v = yMin + ((yMax - yMin) * i) / ticks;
      const y = pad.t + (1 - i / ticks) * (h - pad.t - pad.b);
      ctx.strokeStyle = 'rgba(255,255,255,0.09)';
      ctx.lineWidth = 1;
      ctx.beginPath(); ctx.moveTo(pad.l, y + 0.5); ctx.lineTo(w - pad.r, y + 0.5); ctx.stroke();
      ctx.fillStyle = 'rgba(244,239,233,0.55)';
      ctx.fillText(fmt(v), pad.l - 6, y);
    }
    if (xs && xs.length > 1) {
      ctx.textAlign = 'center'; ctx.textBaseline = 'top';
      const idx = [0, Math.floor((xs.length - 1) / 2), xs.length - 1];
      idx.forEach((i) => {
        const x = pad.l + (i / (xs.length - 1)) * (w - pad.l - pad.r);
        ctx.fillStyle = 'rgba(244,239,233,0.45)';
        ctx.fillText('t' + xs[i], Math.min(w - 14, Math.max(pad.l + 6, x)), h - pad.b + 5);
      });
    }
  }

  /**
   * opts: { x:[ticks], series:[{data,color,fill}], yMin, yMax, lines:[{y,color,label}], fmt }
   */
  NX.lineChart = function (canvas, opts) {
    const s = setup(canvas); if (!s) return;
    const { ctx, w, h } = s;
    const pad = { l: 44, r: 12, t: 10, b: 22 };
    const n = opts.x.length;
    let yMin = opts.yMin != null ? opts.yMin : 0;
    let yMax = opts.yMax;
    if (yMax == null) {
      let m = 0; opts.series.forEach((se) => se.data.forEach((v) => { if (v > m) m = v; }));
      (opts.lines || []).forEach((l) => { if (l.y > m) m = l.y; });
      yMax = niceMax(m * 1.08);
    }
    const fmt = opts.fmt || ((v) => (Math.abs(v) >= 1000 ? (v / 1000).toFixed(1) + 'k' : Math.round(v)));
    frame(ctx, w, h, pad, yMin, yMax, 4, fmt, opts.x);
    if (n < 2) {
      ctx.fillStyle = 'rgba(244,239,233,.5)'; ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
      ctx.fillText('collecting data …', w / 2, h / 2); return;
    }
    const X = (i) => pad.l + (i / (n - 1)) * (w - pad.l - pad.r);
    const Y = (v) => pad.t + (1 - (v - yMin) / (yMax - yMin)) * (h - pad.t - pad.b);
    (opts.lines || []).forEach((l) => {
      const y = Y(l.y);
      ctx.save(); ctx.setLineDash([5, 4]); ctx.strokeStyle = l.color; ctx.globalAlpha = .75; ctx.lineWidth = 1.2;
      ctx.beginPath(); ctx.moveTo(pad.l, y); ctx.lineTo(w - pad.r, y); ctx.stroke(); ctx.restore();
      ctx.fillStyle = l.color; ctx.textAlign = 'right'; ctx.textBaseline = 'bottom'; ctx.font = '10px Inter, sans-serif';
      ctx.fillText(l.label, w - pad.r - 2, y - 2);
    });
    opts.series.forEach((se) => {
      const d = se.data;
      ctx.beginPath();
      d.forEach((v, i) => (i ? ctx.lineTo(X(i), Y(v)) : ctx.moveTo(X(i), Y(v))));
      if (se.fill) {
        ctx.save();
        ctx.lineTo(X(d.length - 1), Y(yMin)); ctx.lineTo(X(0), Y(yMin)); ctx.closePath();
        const g = ctx.createLinearGradient(0, pad.t, 0, h - pad.b);
        g.addColorStop(0, se.color + '66'); g.addColorStop(1, se.color + '05');
        ctx.fillStyle = g; ctx.fill(); ctx.restore();
        ctx.beginPath(); d.forEach((v, i) => (i ? ctx.lineTo(X(i), Y(v)) : ctx.moveTo(X(i), Y(v))));
      }
      ctx.strokeStyle = se.color; ctx.lineWidth = 2; ctx.lineJoin = 'round'; ctx.stroke();
      const lx = X(d.length - 1), ly = Y(d[d.length - 1]);
      ctx.fillStyle = se.color; ctx.beginPath(); ctx.arc(lx, ly, 3.4, 0, 7); ctx.fill();
    });
  };

  /** opts: { x:[ticks], stacks:[{data,color}] } */
  NX.barChart = function (canvas, opts) {
    const s = setup(canvas); if (!s) return;
    const { ctx, w, h } = s;
    const pad = { l: 34, r: 10, t: 10, b: 22 };
    const n = opts.x.length;
    let m = 1;
    for (let i = 0; i < n; i++) { let t = 0; opts.stacks.forEach((s2) => (t += s2.data[i] || 0)); if (t > m) m = t; }
    const yMax = Math.max(4, Math.ceil(m * 1.15));
    frame(ctx, w, h, pad, 0, yMax, 4, (v) => Math.round(v), opts.x);
    if (n < 1) return;
    const bw = Math.max(2, Math.min(14, (w - pad.l - pad.r) / n - 1.5));
    for (let i = 0; i < n; i++) {
      const x = pad.l + ((i + 0.5) / n) * (w - pad.l - pad.r) - bw / 2;
      let acc = 0;
      opts.stacks.forEach((st) => {
        const v = st.data[i] || 0; if (!v) return;
        const y1 = pad.t + (1 - (acc + v) / yMax) * (h - pad.t - pad.b);
        const y0 = pad.t + (1 - acc / yMax) * (h - pad.t - pad.b);
        ctx.fillStyle = st.color; ctx.fillRect(x, y1, bw, Math.max(1, y0 - y1));
        acc += v;
      });
    }
  };
})();
