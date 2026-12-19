/* NEXUS front end: polls /api/state and drives the three tabs (Simulation, Backend Logic, Policies). */
(function () {
  'use strict';
  const NX = window.NX;
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => Array.from(r.querySelectorAll(s));
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const fmt = (v, d = 0) => Number(v).toLocaleString(undefined, { maximumFractionDigits: d, minimumFractionDigits: d });

  let S = null;              // latest state
  let tab = 'sim';
  let evFilter = 'all';
  let selected = null;       // {type,id}
  let lastTick = -1;
  const seenEvents = new Set();
  let firstState = true;

  const scene = new NX.Scene($('#scene'));

  // ------------------------------------------------------------------ http
  async function api(path, opts) {
    const r = await fetch(path, opts);
    const text = await r.text();
    try { return JSON.parse(text); } catch (e) { return { error: text }; }
  }
  const post = (path, body) => api(path, { method: 'POST', body: body == null ? undefined : body, headers: body == null ? {} : { 'Content-Type': 'text/plain' } });

  function toast(msg, kind) {
    const el = document.createElement('div');
    el.className = 'toast ' + (kind || '');
    el.textContent = msg;
    $('#toasts').appendChild(el);
    setTimeout(() => { el.style.transition = 'opacity .4s'; el.style.opacity = 0; setTimeout(() => el.remove(), 450); }, 3200);
  }

  // ------------------------------------------------------------------ tabs
  $$('#tabs .tab').forEach((b) => b.addEventListener('click', () => {
    tab = b.dataset.tab;
    $$('#tabs .tab').forEach((x) => x.classList.toggle('active', x === b));
    $$('.view').forEach((v) => v.classList.toggle('active', v.id === 'view-' + tab));
    if (tab === 'backend' && S) renderBackend(S, true);
    if (tab === 'sim') scene.resize();
  }));
  window.addEventListener('resize', () => { if (tab === 'backend' && S) renderBackend(S, true); });
  { const h = location.hash.slice(1); const b = $('#tabs .tab[data-tab="' + h + '"]'); if (b) b.click(); }

  // ------------------------------------------------------------------ polling
  async function poll() {
    try {
      const st = await api('/api/state');
      if (st && st.servers) { S = st; onState(st); }
    } catch (e) { setChip('OFFLINE', 'off'); }
    setTimeout(poll, 450);
  }

  function setChip(text, cls) {
    const c = $('#chipState');
    c.className = 'chip ' + (cls || '');
    c.innerHTML = '<i class="dot"></i><b>' + esc(text) + '</b>';
  }

  function onState(st) {
    const cls = st.state === 'RUNNING' ? 'run' : st.state === 'PAUSED' ? 'pause' : 'off';
    setChip(st.state, cls);
    $('#chipTick').textContent = 'Tick ' + st.tick;
    $('#chipPolicy').textContent = 'Policies v' + st.policyVersion + ' · ' + st.policyCount;
    const ae = st.backend.concepts.assertionsEnabled;
    $('#chipAssert').textContent = ae ? 'Assertions ON (-ea)' : 'Assertions OFF';
    $('#chipAssert').style.opacity = ae ? 1 : 0.6;
    $('#playIcon').innerHTML = st.state === 'RUNNING' ? '<path d="M7 5h4v14H7zM13 5h4v14h-4z"/>' : '<path d="M8 5v14l11-7z"/>';
    if (firstState) {
      firstState = false;
      $$('#speedSeg button').forEach((b) => b.classList.toggle('active', +b.dataset.ms === st.tickMs));
      $('#chkAuto').checked = st.autoEvents;
    }
    scene.update(st);
    renderGauge(st);
    renderAlerts(st);
    renderIndicators(st);
    if (selected) renderPopup(); else $('#popup').classList.add('hidden');
    if (tab === 'backend' && st.tick !== lastTick) renderBackend(st, false);
    if (tab === 'backend' && st.tick === lastTick) {/* nothing new */}
    if (tab === 'policy') updateCardStats();
    syncSettings(st);
    lastTick = st.tick;
    notifyEvents(st);
  }

  function notifyEvents(st) {
    const fresh = [];
    st.events.forEach((e) => { if (!seenEvents.has(e.seq)) { seenEvents.add(e.seq); fresh.push(e); } });
    if (seenEvents.size > 600) { const arr = Array.from(seenEvents).sort((a, b) => a - b).slice(-300); seenEvents.clear(); arr.forEach((x) => seenEvents.add(x)); }
    if (st.tick <= 1) return;
    // light up the signal route that carried an action (migrations over the network, cooling changes over the coolant loop)
    fresh.filter((e) => e.level === 'ACTION').forEach((e) => {
      if (/migrat|moved|route /i.test(e.message)) {
        (e.message.match(/S\d\d/g) || []).forEach((sid) => { const sv = st.servers.find((x) => x.id === sid); if (sv) scene.pulse('net:' + sv.rack, 3); });
      }
      const zm = e.message.match(/^Zone ([A-C]) cooling/);
      if (zm) { scene.pulse('cool:' + zm[1], 3); scene.pulse('pwr:' + zm[1], 3); }
    });
  }

  // ------------------------------------------------------------------ gauge
  const gTicks = $('#gTicks');
  (function () {
    let h = '';
    for (let i = 0; i <= 10; i++) {
      const a = Math.PI - (i / 10) * Math.PI, cx = 110, cy = 110;
      const r0 = 104, r1 = i % 5 === 0 ? 112 : 108;
      h += `<line x1="${(cx + Math.cos(a) * r0).toFixed(1)}" y1="${(cy - Math.sin(a) * r0).toFixed(1)}" x2="${(cx + Math.cos(a) * r1).toFixed(1)}" y2="${(cy - Math.sin(a) * r1).toFixed(1)}"/>`;
    }
    gTicks.innerHTML = h;
  })();
  let gShown = 0;
  function renderGauge(st) {
    const v = clamp(st.totals.thermalStress, 0, 100);
    $('#gFill').setAttribute('stroke-dasharray', v.toFixed(1) + ' 100');
    const col = v < 40 ? '#5fcf8f' : v < 70 ? '#f3b04a' : '#e5483b';
    $('#gFill').style.stroke = col; $('#gFill').style.color = col;
    gShown += (v - gShown) * 0.5;
    $('#gaugeNum').textContent = gShown.toFixed(1);
    const hot = st.servers.filter((s) => s.status === 'ONLINE').sort((a, b) => b.temp - a.temp)[0];
    $('#gaugeWhere').textContent = hot ? 'Hottest: ' + hot.id + ' · ' + hot.temp.toFixed(1) + '°C (' + hot.rack + ', zone ' + hot.zone + ')' : 'Hottest: —';
    $('#gaugeUpdate').textContent = 'tick ' + st.tick;
  }

  // ------------------------------------------------------------------ alerts
  // Alerts are derived from the CURRENT condition of the data center, not from the event log. Each alert has a
  // stable key, so its DOM row is created once, updated in place while the problem lasts, shown as "resolved"
  // once it is fixed and then faded out. Nothing is re-created per poll, so nothing flashes.
  const GRACE_MS = 1500, RESOLVED_MS = 1600, FADE_MS = 700;
  const alerts = new Map();   // key -> {el, level, firstSeen, lastSeen, resolvedAt, removing}
  function activeConditions(st) {
    const out = [];
    st.servers.forEach((s) => {
      if (s.status === 'FAILED') out.push({ key: 'srv:' + s.id + ':fail', level: 'CRITICAL', who: s.id, msg: 'Hardware failure — workloads are being evacuated', where: 'Rack ' + s.rack + ' · zone ' + s.zone });
      else if (s.status === 'REBOOTING') out.push({ key: 'srv:' + s.id + ':fail', level: 'INFO', label: 'recovering', who: s.id, msg: 'Rebooting after recovery', where: 'Rack ' + s.rack + ' · zone ' + s.zone });
      else if (s.health === 'CRITICAL' || s.health === 'WARNING') out.push({ key: 'srv:' + s.id + ':heat', level: s.health === 'CRITICAL' ? 'CRITICAL' : 'WARN', who: s.id, msg: (s.health === 'CRITICAL' ? 'Critical temperature ' : 'Running hot ') + s.temp.toFixed(0) + '°C', where: 'Rack ' + s.rack + ' · zone ' + s.zone });
    });
    st.zones.forEach((z) => { if (z.failed) out.push({ key: 'zone:' + z.id, level: 'CRITICAL', who: z.name, msg: 'Cooling unit failed (' + z.failedTicks + ' ticks)', where: 'Racks ' + z.racks.join(', ') }); });
    st.racks.forEach((r) => { if (r.power > r.limit) out.push({ key: 'rack:' + r.id, level: 'WARN', who: 'Rack ' + r.id, msg: 'Power ' + r.power.toFixed(0) + ' W over the ' + r.limit + ' W limit', where: 'Zone ' + r.zone }); });
    if (st.totals.power > st.totals.budget) out.push({ key: 'dc:power', level: 'CRITICAL', who: 'Data center', msg: 'Power ' + fmt(st.totals.power) + ' W over the ' + fmt(st.totals.budget) + ' W budget', where: 'All racks' });
    return out;
  }
  function alertRow(c) {
    const li = document.createElement('li');
    li.className = 'alert-row entering';
    li.innerHTML = '<div class="a-title"><b></b> — <span class="a-msg"></span></div><div class="a-meta"><span class="tag"></span><span class="a-where"></span></div>';
    return li;
  }
  function paintAlert(rec, c, now) {
    const el = rec.el;
    $('b', el).textContent = c.who;
    $('.a-msg', el).textContent = c.msg;
    const tag = $('.tag', el);
    const label = rec.resolvedAt ? 'resolved' : c.label || (c.level === 'WARN' ? 'warning' : c.level.toLowerCase());
    const cls = rec.resolvedAt ? 'INFO' : c.level;
    if (tag.textContent !== label) tag.textContent = label;
    if (tag.dataset.cls !== cls) { tag.className = 'tag ' + cls; tag.dataset.cls = cls; }
    el.classList.toggle('lvl-crit', !rec.resolvedAt && c.level === 'CRITICAL');
    el.classList.toggle('resolved', !!rec.resolvedAt);
    const secs = Math.max(0, Math.round(((rec.resolvedAt || now) - rec.firstSeen) / 1000));
    $('.a-where', el).textContent = c.where + ' · ' + (rec.resolvedAt ? 'fixed after ' : 'for ') + secs + ' s';
  }
  function renderAlerts(st) {
    const now = Date.now(), list = $('#alertList');
    const live = activeConditions(st);
    const liveKeys = new Set();
    live.forEach((c) => {
      liveKeys.add(c.key);
      let rec = alerts.get(c.key);
      if (rec && rec.removing) { rec.el.remove(); alerts.delete(c.key); rec = null; }
      if (!rec) {
        rec = { el: alertRow(c), firstSeen: now, lastSeen: now, resolvedAt: 0, removing: false, c };
        alerts.set(c.key, rec);
        list.insertBefore(rec.el, list.firstChild);
      }
      rec.lastSeen = now; rec.resolvedAt = 0; rec.c = c;
      paintAlert(rec, c, now);
    });
    alerts.forEach((rec, key) => {
      if (liveKeys.has(key) || rec.removing) return;
      if (!rec.resolvedAt && now - rec.lastSeen > GRACE_MS) rec.resolvedAt = now;
      if (rec.resolvedAt && now - rec.resolvedAt > RESOLVED_MS) {
        rec.removing = true;
        rec.el.style.maxHeight = rec.el.offsetHeight + 'px';
        void rec.el.offsetHeight;
        rec.el.classList.add('leaving');
        setTimeout(() => { if (alerts.get(key) === rec) { rec.el.remove(); alerts.delete(key); } }, FADE_MS);
        return;
      }
      paintAlert(rec, rec.c, now);
    });
    const open = live.length;
    $('#alertCount').textContent = open ? open + ' active' : 'all clear';
    $('#alertEmpty').classList.toggle('show', alerts.size === 0);
  }

  // ------------------------------------------------------------------ indicators
  function renderIndicators(st) {
    const t = st.totals;
    const a = $('#indActive'), c = $('#indCrit');
    a.textContent = t.activeIncidents; a.classList.toggle('zero', t.activeIncidents === 0);
    c.textContent = t.criticalIncidents; c.classList.toggle('zero', t.criticalIncidents === 0);
    const tiles = [
      ['Power', fmt(t.power) + '<small>W</small>', t.power / t.budget, t.power / t.budget > 0.9],
      ['Avg temp', t.avgTemp.toFixed(1) + '<small>°C</small>', t.avgTemp / 100, t.avgTemp > 70],
      ['Avg CPU', t.avgCpu.toFixed(0) + '<small>%</small>', t.avgCpu / 100, t.avgCpu > 85],
      ['PUE', t.pue.toFixed(2), clamp((t.pue - 1) / 1.5, 0, 1), t.pue > 1.8],
      ['Online', t.online + '<small>/10</small>', t.online / 10, t.online < 8],
      ['Budget used', fmt((t.power / t.budget) * 100) + '<small>%</small>', t.power / t.budget, t.power > t.budget]
    ];
    $('#indGrid').innerHTML = tiles.map((x) => `<div class="ind"><div class="l"><span>${x[0]}</span></div><div class="v">${x[1]}</div><div class="bar"><i style="width:${clamp(x[2] * 100, 2, 100).toFixed(0)}%;background:${x[3] ? '#e5483b' : x[2] > 0.7 ? '#f3b04a' : '#5fcf8f'}"></i></div></div>`).join('');
  }

  // ------------------------------------------------------------------ popup
  scene.onSelect = (sel) => { selected = sel; if (S) renderPopup(); };
  let popupPressed = false;
  $('#popup').addEventListener('pointerdown', () => { popupPressed = true; });
  window.addEventListener('pointerup', () => { setTimeout(() => { popupPressed = false; }, 0); });
  const ICON = {
    warn: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4"><path d="M12 3l10 18H2zM12 10v5M12 18v.5"/></svg>',
    ok: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6"><path d="M5 12l5 5 9-10"/></svg>',
    cool: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><path d="M12 2v20M4 7l16 10M20 7L4 17"/></svg>'
  };
  function renderPopup() {
    const p = $('#popup');
    if (!selected || !S) { p.classList.add('hidden'); return; }
    let html = '';
    if (selected.type === 'server') {
      const s = S.servers.find((x) => x.id === selected.id); if (!s) return;
      const on = s.status === 'ONLINE';
      const cls = s.status === 'FAILED' ? 'off' : s.status === 'REBOOTING' ? 'cool' : s.health === 'CRITICAL' ? '' : s.health === 'WARNING' ? 'warn' : 'ok';
      const msg = s.status === 'FAILED' ? 'Hardware failure — workloads are being evacuated.' : s.status === 'REBOOTING' ? 'Rebooting after recovery.' :
        s.health === 'CRITICAL' ? 'Critical temperature — automatic mitigation active.' : s.health === 'WARNING' ? 'Running warm — cooling and load balancing are reacting.' : 'Operating normally.';
      const segs = 14, lit = Math.round(clamp(s.temp / 100, 0, 1) * segs);
      let bar = '';
      for (let i = 0; i < segs; i++) {
        const col = i >= lit ? '' : i < segs * 0.55 ? '#5fcf8f' : i < segs * 0.8 ? '#f3b04a' : '#e5483b';
        bar += `<i style="${col ? 'background:' + col : ''}"></i>`;
      }
      html = `<div class="pp-head"><div class="pp-ico ${cls}">${cls === 'ok' ? ICON.ok : cls === 'cool' ? ICON.cool : ICON.warn}</div><div class="pp-title"><b>${s.id} · ${s.status === 'ONLINE' ? s.temp.toFixed(1) + '°C' : s.status}</b><span>Rack ${s.rack} · Zone ${s.zone}</span></div><button class="pp-x" data-close>✕</button></div>
        <div class="pp-msg">${msg}</div>
        <div class="segbar">${bar}</div><div class="segscale"><span>0°</span><span>warn 70</span><span>crit 85</span><span>100°</span></div>
        <div class="pp-grid"><div><small>CPU</small><b>${s.cpu.toFixed(0)}%</b></div><div><small>Power</small><b>${s.power.toFixed(0)}W</b></div><div><small>Mem</small><b>${s.mem.toFixed(0)}%</b></div><div><small>Cap</small><b>${s.cap}%</b></div></div>
        <ul class="wl">${s.workloads.length ? s.workloads.map((w) => `<li><span title="${esc(w.name)}">${esc(w.name)}</span><div class="bar"><i style="width:${clamp(w.cpu * 3, 4, 100)}%"></i></div><span>${w.cpu.toFixed(0)}%</span>${w.burst ? '<em>burst</em>' : ''}</li>`).join('') : '<li style="color:var(--muted)">No workloads on this server.</li>'}</ul>
        <div class="pp-sec">Operator controls</div>
        <div class="pp-btns"><button class="btn orange primary" data-cmd="migrate" ${s.workloads.length ? '' : 'disabled'}>Migrate workload</button><button class="btn" data-cmd="${s.cap < 100 ? 'unthrottle' : 'throttle'}" ${s.status === 'ONLINE' ? '' : 'disabled'}>${s.cap < 100 ? 'Remove throttle' : 'Throttle 50%'}</button><button class="btn" data-cmd="restart" ${s.status === 'FAILED' ? '' : 'disabled'} title="Only a failed server can be power-cycled">Restart</button></div>
        <div class="pp-sec fault">Simulate a fault</div>
        <div class="pp-btns"><button class="btn fault" data-fault="SPIKE" ${on ? '' : 'disabled'}>🔥 Overheat</button><button class="btn fault" data-fault="SURGE" ${on ? '' : 'disabled'}>📈 Traffic surge</button><button class="btn fault" data-fault="SERVER_FAILURE" ${on ? '' : 'disabled'}>⚡ Fail server</button></div>`;
    } else if (selected.type === 'zone') {
      const z = S.zones.find((x) => x.id === selected.id); if (!z) return;
      html = `<div class="pp-head"><div class="pp-ico ${z.failed ? '' : 'cool'}">${z.failed ? ICON.warn : ICON.cool}</div><div class="pp-title"><b>${z.name} · cooling ${z.cooling}%</b><span>${z.failed ? 'FAILED for ' + z.failedTicks + ' ticks' : 'Racks ' + z.racks.join(', ')}</span></div><button class="pp-x" data-close>✕</button></div>
        <div class="pp-msg">${z.failed ? 'Cooling unit offline: temperatures in this zone are rising. Restart or wait for auto-recovery.' : 'Cooling output is controlled by the Cooling Agent and the CoolingBoost / CoolingEco policies.'}</div>
        <div class="pp-grid"><div><small>Avg</small><b>${z.avgTemp.toFixed(0)}°</b></div><div><small>Max</small><b>${z.maxTemp.toFixed(0)}°</b></div><div><small>Power</small><b>${z.coolingPower.toFixed(0)}W</b></div><div><small>Srv</small><b>${z.servers.length}</b></div></div>
        <div class="pp-sec">Operator controls</div>
        <div class="pp-btns"><button class="btn orange primary" data-zc="10" ${z.failed ? 'disabled' : ''}>Cooling +10</button><button class="btn" data-zc="-10" ${z.failed ? 'disabled' : ''}>Cooling −10</button><button class="btn" data-cmd="restoreCooling" ${z.failed ? '' : 'disabled'}>Repair unit</button></div>
        <div class="pp-sec fault">Simulate a fault</div>
        <div class="pp-btns"><button class="btn fault" data-fault="COOLING_FAILURE" ${z.failed ? 'disabled' : ''}>❄ Fail cooling unit</button><button class="btn fault" data-fault="ZONE_HEAT">🔥 Overheat zone</button></div>`;
    } else {
      const r = S.racks.find((x) => x.id === selected.id); if (!r) return;
      const pc = clamp(r.power / r.limit, 0, 1.2);
      html = `<div class="pp-head"><div class="pp-ico ${r.power > r.limit ? '' : 'ok'}">${r.power > r.limit ? ICON.warn : ICON.ok}</div><div class="pp-title"><b>Rack ${r.id} · ${r.power.toFixed(0)} W</b><span>Zone ${r.zone} · ${r.servers.join(', ')}</span></div><button class="pp-x" data-close>✕</button></div>
        <div class="pp-msg">Power limit ${r.limit} W — the RackPowerCap policy throttles servers above it.</div>
        <div class="bar"><i style="width:${Math.min(100, pc * 100)}%;background:${pc > 1 ? '#e5483b' : pc > 0.85 ? '#f3b04a' : '#5fcf8f'}"></i></div>
        <div class="pp-grid" style="margin-top:10px"><div><small>Max T</small><b>${r.maxTemp.toFixed(0)}°</b></div><div><small>CPU</small><b>${r.avgCpu.toFixed(0)}%</b></div><div><small>Load</small><b>${(pc * 100).toFixed(0)}%</b></div><div><small>Srv</small><b>${r.servers.length}</b></div></div>
        <div class="pp-sec fault">Simulate a fault</div>
        <div class="pp-btns"><button class="btn fault" data-fault="RACK_SURGE">📈 Overload rack</button><button class="btn fault" data-fault="RACK_HEAT">🔥 Overheat rack</button></div>`;
    }
    if (p.dataset.key !== selected.type + selected.id || p.classList.contains('hidden')) { p.classList.remove('hidden'); p.dataset.key = selected.type + selected.id; p.style.animation = 'none'; void p.offsetWidth; p.style.animation = ''; }
    if (!popupPressed && p.dataset.html !== html) { p.innerHTML = html; p.dataset.html = html; }
    const a = scene.anchorOf(selected);
    const host = $('#view-sim').getBoundingClientRect();
    let x = a ? a[0] + 70 : 400, y = a ? a[1] - 60 : 200;
    const pw = 304, ph = p.offsetHeight || 260;
    if (x + pw > host.width - 80) x = (a ? a[0] : 400) - pw - 24;
    x = clamp(x, 340, host.width - pw - 80); y = clamp(y, 70, host.height - ph - 90);
    p.style.left = x + 'px'; p.style.top = y + 'px';
  }
  $('#popup').addEventListener('click', async (e) => {
    const t = e.target.closest('button'); if (!t) return;
    if (t.hasAttribute('data-close')) { selected = null; scene.sel = null; $('#popup').classList.add('hidden'); return; }
    if (t.dataset.cmd && selected) {
      const KIND = { migrate: 'MIGRATE', throttle: 'THROTTLE', unthrottle: 'UNTHROTTLE', restart: 'RESTART_SERVER', restoreCooling: 'RESTART_COOLING' };
      const kind = KIND[t.dataset.cmd];
      const r = await post('/api/command?kind=' + kind + '&target=' + selected.id + (kind === 'THROTTLE' ? '&amount=50' : ''));
      toast((r.message || r.result || JSON.stringify(r)).toString().slice(0, 140), r.ok === false ? 'bad' : 'good');
    }
    if (t.dataset.fault && selected) {
      const f = t.dataset.fault;
      let jobs = [];
      if (f === 'ZONE_HEAT') jobs = S.servers.filter((x) => x.zone === selected.id && x.status === 'ONLINE').map((x) => ['SPIKE', x.id]);
      else if (f === 'RACK_SURGE') jobs = S.servers.filter((x) => x.rack === selected.id && x.status === 'ONLINE').map((x) => ['SURGE', x.id]);
      else if (f === 'RACK_HEAT') jobs = S.servers.filter((x) => x.rack === selected.id && x.status === 'ONLINE').map((x) => ['SPIKE', x.id]);
      else jobs = [[f, selected.id]];
      if (!jobs.length) { toast('Nothing to disturb here: no online servers', 'bad'); return; }
      for (const [type, target] of jobs) {
        const r = await post('/api/inject?type=' + type + '&target=' + encodeURIComponent(target));
        toast((r.ok === false ? '✗ ' + (r.error || 'rejected') : '⚠ Injected ' + r.message).toString().slice(0, 140), r.ok === false ? 'bad' : '');
      }
    }
    if (t.dataset.zc && selected) {
      const r = await post('/api/command?kind=SET_COOLING&target=' + selected.id + '&amount=' + Math.round(clamp(S.zones.find((z) => z.id === selected.id).cooling + +t.dataset.zc, 10, 100)));
      toast((r.message || r.result || JSON.stringify(r)).toString().slice(0, 140), r.ok === false ? 'bad' : 'good');
    }
  });

  // ------------------------------------------------------------------ dock / controls
  $('#modeSeg').addEventListener('click', (e) => {
    const b = e.target.closest('button'); if (!b) return;
    $$('#modeSeg button').forEach((x) => x.classList.toggle('active', x === b));
    scene.setMode(b.dataset.mode);
  });
  $('#btnZoomIn').onclick = () => scene.zoomBy(1.2);
  $('#btnZoomOut').onclick = () => scene.zoomBy(1 / 1.2);
  $('#btnFit').onclick = () => scene.resetView();
  $('#btnPlay').onclick = async () => {
    if (!S) return;
    const a = S.state === 'RUNNING' ? 'pause' : S.state === 'PAUSED' ? 'resume' : 'start';
    await post('/api/sim/' + a);
  };
  $('#btnStep').onclick = () => post('/api/sim/step');
  $('#btnReset').onclick = async () => { await post('/api/sim/reset'); seenEvents.clear(); toast('Simulation reset', 'good'); };
  $('#speedSeg').addEventListener('click', async (e) => {
    const b = e.target.closest('button'); if (!b) return;
    $$('#speedSeg button').forEach((x) => x.classList.toggle('active', x === b));
    await post('/api/sim/speed?ms=' + b.dataset.ms);
  });
  $('#chkAuto').addEventListener('change', (e) => post('/api/sim/auto?on=' + e.target.checked));
  $('#btnRandom').addEventListener('click', async () => {
    const types = ['SPIKE', 'SURGE', 'COOLING_FAILURE', 'SERVER_FAILURE'];
    const type = types[Math.floor(Math.random() * types.length)];
    const r = await post('/api/inject?type=' + type);
    toast((r.ok === false ? '✗ ' + (r.error || 'rejected') : '⚠ Injected ' + r.message).toString().slice(0, 140), r.ok === false ? 'bad' : '');
  });

  // ------------------------------------------------------------------ backend tab
  const PIPE_NOTES = {
    0: 'ScheduledExecutor drives the physics step under the write lock',
    1: 'DataCenterSnapshot: deep-immutable, shared lock-free by all agents',
    2: 'Fixed thread pool: one ZoneAgentWorker per zone + observers (invokeAll)',
    3: 'Parsed AST interpreted per scope; applicability pre-filtering',
    4: '5 agent threads, private inboxes, tick barrier (CountDownLatch)',
    5: 'Validation + atomic commit; conflicts resolved by priority'
  };
  let pipeBuilt = false, lastStageSig = '';
  function renderBackend(st, force) {
    const b = st.backend;
    $('#pipeTick').textContent = 'tick ' + st.tick;
    // pipeline
    const maxAvg = Math.max(1, ...b.stages.map((s) => s.avg));
    if (!pipeBuilt || force) {
      $('#pipeline').innerHTML = b.stages.map((s, i) => `<div class="stage" id="stg${i}"><div class="n">${i + 1}</div><b>${esc(s.name)}</b><div class="t"><span class="v"></span><small>µs</small></div><div class="avg"></div><div class="bar"><i></i></div><div class="note">${esc(PIPE_NOTES[i] || '')}</div></div>`).join('');
      pipeBuilt = true;
    }
    b.stages.forEach((s, i) => {
      const el = $('#stg' + i); if (!el) return;
      $('.v', el).textContent = fmt(s.last);
      $('.avg', el).textContent = 'avg ' + fmt(s.avg) + ' µs';
      $('.bar i', el).style.width = clamp((s.avg / maxAvg) * 100, 3, 100) + '%';
      el.classList.add('flash'); setTimeout(() => el.classList.remove('flash'), 350 + i * 90);
    });
    // charts
    const h = b.history, x = h.tick;
    if (x.length > 1) {
      NX.lineChart($('#chTemp'), { x, series: [{ data: h.avgTemp, color: '#f3b04a', fill: true }, { data: h.maxTemp, color: '#e5483b' }], yMin: 20, yMax: 100, lines: [{ y: 70, color: 'rgba(243,176,74,.7)', label: 'warn 70' }, { y: 85, color: 'rgba(229,72,59,.8)', label: 'critical 85' }], fmt: (v) => v.toFixed(0) + '°' });
      NX.lineChart($('#chPower'), { x, series: [{ data: h.power, color: '#ff9d3d', fill: true }], yMin: 0, yMax: Math.max(5000, ...h.power) * 1.05, lines: [{ y: st.totals.budget, color: 'rgba(229,72,59,.8)', label: 'budget ' + st.totals.budget + ' W' }], fmt: (v) => fmt(v) });
      NX.lineChart($('#chCool'), { x, series: [{ data: h.cooling[0], color: '#8cc8dc' }, { data: h.cooling[1], color: '#f4efe8' }, { data: h.cooling[2], color: '#ff9d3d' }], yMin: 0, yMax: 100, fmt: (v) => v.toFixed(0) + '%' });
      NX.barChart($('#chAct'), { x, stacks: [{ data: h.approved, color: '#5fcf8f' }, { data: h.rejected, color: '#e5483b' }] });
    }
    // agents
    $('#agents').innerHTML = b.agents.map((a) => `<div class="agent"><div class="h"><b>${esc(a.name)}</b><span class="tag ${a.busy ? 'ACTION' : 'INFO'}">${a.busy ? 'working' : 'idle'}</span></div><div class="th">${esc(a.thread)}</div><div class="nums"><div><b>${a.queue}</b><small>inbox</small></div><div><b>${a.received}</b><small>recv</small></div><div><b>${a.approved}</b><small>ok</small></div><div><b>${a.rejected}</b><small>rej</small></div></div><div class="last">${esc(a.last || '—')}</div></div>`).join('');
    // policies
    $('#polVer').textContent = 'version ' + st.policyVersion;
    const maxM = Math.max(1, ...b.policies.map((p) => p.matches));
    $('#polTable tbody').innerHTML = b.policies.map((p) => `<tr title="${esc(p.text)}"><td>${esc(p.name)}</td><td>${esc(p.scope)}</td><td class="num">${p.priority}</td><td class="num">${fmt(p.evals)}</td><td class="num"><span class="mb" style="width:${(p.matches / maxM) * 40}px"></span>${fmt(p.matches)}</td><td class="num">${fmt(p.emitted)}</td></tr>`).join('');
    // concurrency
    const c = b.concurrency;
    $('#conc').innerHTML = `
      <div class="lane"><div class="tag-l">Scheduler</div><div class="node"><b>ScheduledExecutorService</b>1 tick / ${st.tickMs} ms · <em>${fmt(c.steps)}</em> ticks run</div></div>
      <div class="lane"><div class="tag-l">Thread pool</div><div class="node"><b>${c.poolThreads} worker threads</b><em>${fmt(c.parallelTasks)}</em> tasks: ${c.zoneWorkers} zone workers + observers per tick</div></div>
      <div class="lane"><div class="tag-l">Agents</div><div class="node"><b>${c.agentThreads} agent threads</b>private inbox each, tick barrier · <em>${fmt(b.concepts.busMessages)}</em> bus messages</div></div>
      <div class="lane"><div class="tag-l">Shared state</div><div class="node lock"><b>ReentrantReadWriteLock</b>read locks <em>${fmt(c.readLocks)}</em> · write locks <em>${fmt(c.writeLocks)}</em></div><div class="node imm"><b>Immutable snapshot</b><em>${fmt(b.concepts.snapshots)}</em> snapshots shared without locking</div></div>
      <div class="lane"><div class="tag-l">Commit</div><div class="node lock"><b>ActionController</b>approved <em>${fmt(b.concepts.approved)}</em> · rejected <em>${fmt(b.concepts.rejected)}</em> (check-then-act is atomic)</div></div>`;
    // concepts
    const k = b.concepts;
    const CHECK = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="M5 12l5 5 9-10"/></svg>';
    const rows = [
      ['ANTLR4 DSL → AST', 'Policies are parsed from text into a sealed-record AST', fmt(k.parses), 'parses'],
      ['Syntax diagnostics', 'Errors report line/column; a bad script never replaces the active one', fmt(k.diagnostics), 'reported'],
      ['ADT + rep invariants', 'DataCenter / EventLog / Topology check checkRep() under assert', k.assertionsEnabled ? fmt(k.checkRepCalls) : 'off', k.assertionsEnabled ? 'checkRep calls' : 'run with -ea'],
      ['Immutability', 'Records + defensive copies; agents only ever see snapshots', fmt(k.snapshots), 'snapshots'],
      ['Recursive routing', 'Backtracking route search with base cases and depth bound', fmt(k.routerSearches), 'searches · depth ≤ ' + k.routerMaxDepth],
      ['Safety layer', 'Every agent request is validated before the commit', fmt(k.approved + k.rejected), 'requests'],
      ['Concurrency', 'Thread pool + agent threads + read/write lock', fmt(c.parallelTasks), 'parallel tasks'],
      ['Message passing', 'Lock-free event bus between agents', fmt(k.busMessages), 'messages']
    ];
    $('#concepts').innerHTML = rows.map((r) => `<li><span class="tick">${CHECK}</span><div><b>${r[0]}</b><small>${r[1]}</small></div><div class="val">${r[2]}<small>${r[3]}</small></div></li>`).join('');
    // reasons
    const tot = b.reasons.reduce((a, r) => a + r.count, 0);
    $('#rejTotal').textContent = tot + ' rejected';
    const mr = Math.max(1, ...b.reasons.map((r) => r.count));
    $('#reasons').innerHTML = b.reasons.length ? b.reasons.sort((a, z) => z.count - a.count).map((r) => `<div class="r"><span>${esc(r.reason)}</span><b style="text-align:right">${r.count}</b><div class="bar"><i style="width:${(r.count / mr) * 100}%"></i></div></div>`).join('') : '<div class="none">Nothing rejected yet.</div>';
    // events
    const ev = st.events.filter((e) => evFilter === 'all' ? true : evFilter === 'alerts' ? (e.level === 'CRITICAL' || e.level === 'WARN') : evFilter === 'actions' ? e.level === 'ACTION' : e.level === 'REJECTED').slice(0, 60);
    $('#events').innerHTML = ev.length ? ev.map((e) => `<li><span class="tk">t${e.tick}</span><span class="src" title="${esc(e.source)}">${esc(e.source)}</span><span class="m ${e.level}">${esc(e.target ? e.target + ': ' : '')}${esc(e.message)}</span></li>`).join('') : '<li><span></span><span></span><span class="m">Nothing here yet.</span></li>';
  }
  $('#evFilter').addEventListener('click', (e) => {
    const b = e.target.closest('button'); if (!b) return;
    evFilter = b.dataset.f;
    $$('#evFilter button').forEach((x) => x.classList.toggle('active', x === b));
    if (S) renderBackend(S, false);
  });

  // ------------------------------------------------------------------ policies tab
  // Each card is a template for one DSL policy. Changing a value regenerates the whole script and sends it to
  // /api/policy, where it is parsed by ANTLR into an AST and hot-swapped. A "// @ui" comment line above every policy
  // records the card values, so the cards can be rebuilt from the script the server reports as active.
  const P = (v, min, max, unit) => ({ v, min, max, unit });
  const TEMPLATES = [
    { group: 'Cooling', name: 'CoolingBoost', prio: 10, scope: 'zone', title: 'Boost cooling when a zone gets warm',
      text: 'When the hottest server in a zone is above {t} °C and cooling is below {cap} %, raise cooling by {step} %.',
      params: { t: P(58, 25, 97), cap: P(90, 11, 100), step: P(12, 1, 50) },
      dsl: (p) => `when maxtemp > ${p.t} and cooling < ${p.cap}\n    then increase cooling by ${p.step};` },
    { group: 'Cooling', name: 'CoolingEco', prio: 5, scope: 'zone', title: 'Save energy when a zone is cool',
      text: 'When the hottest server in a zone is below {t} °C and cooling is above {floor} %, lower cooling by {step} %.',
      params: { t: P(40, 20, 90), floor: P(30, 10, 99), step: P(5, 1, 50) },
      dsl: (p) => `when maxtemp < ${p.t} and cooling > ${p.floor}\n    then decrease cooling by ${p.step};` },
    { group: 'Cooling', name: 'CoolingFailover', prio: 40, scope: 'zone', title: 'Fail over a broken cooling unit',
      text: 'When a cooling unit has been down for more than {wait} ticks, switch it to the backup loop and raise an alert.',
      params: { wait: P(3, 0, 60) },
      dsl: (p) => `when status == FAILED and downtime > ${p.wait}\n    then restart, alert "Cooling unit failed - failing over to backup loop";` },
    { group: 'Thermal protection', name: 'HotServerMigrate', prio: 20, scope: 'server', title: 'Move work off hot servers',
      text: 'When a server is hotter than {t} °C, migrate one of its workloads to a cooler server.',
      params: { t: P(66, 40, 97) },
      dsl: (p) => `when temp > ${p.t} and status == ONLINE\n    then migrate workload, alert "Hot server - migrating workload";` },
    { group: 'Thermal protection', name: 'CriticalThrottle', prio: 30, scope: 'server', title: 'Throttle critically hot servers',
      text: 'When a server is hotter than {t} °C, cap its CPU at {cap} %.',
      params: { t: P(85, 50, 97), cap: P(55, 20, 100) },
      dsl: (p) => `when temp > ${p.t} and status == ONLINE\n    then throttle to ${p.cap};` },
    { group: 'Thermal protection', name: 'ReleaseThermalThrottle', prio: 8, scope: 'server', title: 'Release the throttle once cool',
      text: 'When a server is capped below {below} % and has cooled under {t} °C, remove the cap.',
      params: { below: P(60, 21, 100), t: P(50, 25, 90) },
      dsl: (p) => `when cap < ${p.below} and temp < ${p.t}\n    then unthrottle;` },
    { group: 'Power', name: 'RackPowerCap', prio: 15, scope: 'rack', title: 'Cap racks that draw too much power',
      text: 'When a rack draws more than {w} W, cap its servers at {cap} % CPU.',
      params: { w: P(650, 200, 1300), cap: P(70, 20, 100) },
      dsl: (p) => `when power > ${p.w}\n    then throttle to ${p.cap};` },
    { group: 'Power', name: 'RackPowerRelease', prio: 7, scope: 'rack', title: 'Lift the power cap',
      text: 'When a rack draws less than {w} W, remove the CPU cap from its servers.',
      params: { w: P(560, 100, 1300) },
      dsl: (p) => `when power < ${p.w}\n    then unthrottle;` },
    { group: 'Failure recovery', name: 'EvacuateFailed', prio: 25, scope: 'server', title: 'Evacuate failed servers',
      text: 'When a server fails, move its workloads to healthy servers.',
      params: {},
      dsl: () => `when status == FAILED\n    then migrate workload;` },
    { group: 'Failure recovery', name: 'AutoRecover', prio: 12, scope: 'server', title: 'Restart failed servers',
      text: 'When a server has been down for more than {wait} ticks, power-cycle it.',
      params: { wait: P(3, 2, 60) },
      dsl: (p) => `when status == FAILED and downtime > ${p.wait}\n    then restart;` }
  ];
  const pol = {};   // name -> {on, vals}
  function defaultsInto(target) { TEMPLATES.forEach((t) => { target[t.name] = { on: true, vals: Object.fromEntries(Object.entries(t.params).map(([k, d]) => [k, d.v])) }; }); }
  defaultsInto(pol);

  function generateScript() {
    const out = ['// NEXUS automation policies, generated by the Policies tab.', '// The "@ui" comment above each policy stores the values shown on its card.', ''];
    TEMPLATES.forEach((t) => {
      const st = pol[t.name];
      const kv = Object.entries(st.vals).map(([k, v]) => k + '=' + v).join(' ');
      out.push(`// @ui ${t.name} ${st.on ? 'on' : 'off'}${kv ? ' ' + kv : ''}`);
      if (st.on) out.push(`policy ${t.name} priority ${t.prio} on ${t.scope}\n    ${t.dsl(st.vals)}`);
      out.push('');
    });
    return out.join('\n');
  }
  /** Rebuilds the card state from a script. @return false if the script carries no "@ui" markers (hand-written). */
  function syncFromScript(text) {
    const re = /^\/\/ @ui (\w+) (on|off)((?: \w+=-?\d+(?:\.\d+)?)*)\s*$/gm;
    let m, found = 0;
    const next = {}; defaultsInto(next);
    while ((m = re.exec(text))) {
      const t = TEMPLATES.find((x) => x.name === m[1]); if (!t) continue;
      found++;
      next[t.name].on = m[2] === 'on';
      (m[3] || '').trim().split(/\s+/).filter(Boolean).forEach((kv) => { const [k, v] = kv.split('='); if (k in t.params) next[t.name].vals[k] = +v; });
    }
    if (found) { TEMPLATES.forEach((t) => { if (!text.includes('// @ui ' + t.name + ' ')) next[t.name].on = false; }); }
    else {
      // hand-written / default script: a card is on if a policy with that name exists
      TEMPLATES.forEach((t) => { next[t.name].on = new RegExp('\\bpolicy\\s+' + t.name + '\\b').test(text); });
    }
    Object.assign(pol, next);
    return found > 0;
  }

  function buildCards() {
    let html = '', group = '';
    TEMPLATES.forEach((t) => {
      if (t.group !== group) { group = t.group; html += `<div class="pgroup">${esc(group)}</div>`; }
      const st = pol[t.name];
      const sentence = esc(t.text).replace(/\{(\w+)\}/g, (_, k) => { const d = t.params[k]; return `<input type="number" data-p="${k}" min="${d.min}" max="${d.max}" step="1" value="${st.vals[k]}" ${st.on ? '' : 'disabled'}>`; });
      html += `<section class="glass pcard ${st.on ? '' : 'off'}" data-name="${t.name}">
        <header><label class="switch" title="Switch this rule on or off"><input type="checkbox" data-on ${st.on ? 'checked' : ''}><span class="knob"></span></label><b>${esc(t.title)}</b><span class="pstat" data-stat></span></header>
        <p>${sentence}</p><div class="pid">${t.name} · ${t.scope} · priority ${t.prio}</div></section>`;
    });
    $('#polCards').innerHTML = html;
    updateCardStats();
  }
  function updateCardStats() {
    if (!S) return;
    const by = Object.fromEntries(S.backend.policies.map((p) => [p.name, p]));
    $$('#polCards .pcard').forEach((c) => {
      const p = by[c.dataset.name], el = $('[data-stat]', c);
      const txt = p ? 'fired ' + fmt(p.matches) + '×' : 'off';
      if (el.textContent !== txt) el.textContent = txt;
      el.classList.toggle('hot', !!p && p.matches > 0);
    });
  }

  let polTimer = null;
  function setPolStatus(cls, html) { const b = $('#polStatus'); b.className = 'diag ' + cls; b.innerHTML = html; }
  function schedulePolicyApply() {
    clearTimeout(polTimer);
    setPolStatus('ok', '<b>…</b> applying');
    polTimer = setTimeout(applyCards, 450);
  }
  async function applyCards() {
    const text = generateScript();
    const r = await post('/api/policy', text);
    if (!r || r.diagnostics === undefined) { setPolStatus('bad', '<b>✗ Server error</b> ' + esc(r && r.error || '')); return; }
    $$('#polCards .pcard').forEach((c) => c.classList.remove('bad'));
    if (r.ok) {
      setPolStatus('ok', `<b>✓ Applied</b>: ${r.policyCount} active rules (script version ${r.version}), parsed in ${r.micros} µs.`);
      ed.value = text; renderGutter(); renderAst(r.ast, true);
    } else {
      setPolStatus('bad', `<b>✗ Rejected</b>: the previous rules stay active.` + r.diagnostics.map((d) => `<div class="row">${esc(d.message)}</div>`).join(''));
    }
  }
  $('#polCards').addEventListener('change', (e) => {
    const card = e.target.closest('.pcard'); if (!card) return;
    const t = TEMPLATES.find((x) => x.name === card.dataset.name), st = pol[t.name];
    if (e.target.matches('[data-on]')) {
      st.on = e.target.checked;
      card.classList.toggle('off', !st.on);
      $$('input[type=number]', card).forEach((i) => { i.disabled = !st.on; });
    } else if (e.target.matches('[data-p]')) {
      const k = e.target.dataset.p, d = t.params[k];
      let v = Math.round(+e.target.value);
      if (!Number.isFinite(v)) v = d.v;
      v = clamp(v, d.min, d.max);
      e.target.value = v; st.vals[k] = v;
    }
    schedulePolicyApply();
  });
  $('#btnPolDefaults').onclick = () => { defaultsInto(pol); buildCards(); schedulePolicyApply(); };

  // simulation settings
  $('#setAuto').addEventListener('change', (e) => { $('#chkAuto').checked = e.target.checked; post('/api/sim/auto?on=' + e.target.checked); });
  $('#chkAuto').addEventListener('change', (e) => { $('#setAuto').checked = e.target.checked; });
  const gapLabel = (v) => v + ' ticks (' + v + ' s at 1×)';
  $('#setGap').addEventListener('input', (e) => { $('#gapVal').textContent = gapLabel(e.target.value); });
  $('#setGap').addEventListener('change', (e) => post('/api/sim/gap?ticks=' + e.target.value));
  let settingsSynced = false;
  function syncSettings(st) {
    if (settingsSynced) return;
    settingsSynced = true;
    $('#setAuto').checked = st.autoEvents;
    if (st.eventGap != null) { $('#setGap').value = st.eventGap; $('#gapVal').textContent = gapLabel(st.eventGap); }
  }

  // ---------------------------------------------------------------- advanced: hand editor (DSL demo)
  const ed = $('#editor'), gut = $('#gutter');
  const FAULTY = `// intentionally broken: unknown metric, out-of-range value, bad status
policy Broken on server
    when humidity > 50
    then throttle to 500;

policy AlsoBroken on zone
    when status == SLEEPING
    then increase cooling by 10, alert "x";

policy Oops on server
    when temp > 80
    increase cooling by 10;
`;
  function renderGutter(errLines) {
    const n = Math.max(1, ed.value.split('\n').length);
    let h = '';
    for (let i = 1; i <= n; i++) h += `<span class="${errLines && errLines.has(i) ? 'err' : ''}">${i}</span>`;
    gut.innerHTML = h; gut.scrollTop = ed.scrollTop;
  }
  ed.addEventListener('scroll', () => { gut.scrollTop = ed.scrollTop; });
  let valTimer = null;
  ed.addEventListener('input', () => { renderGutter(); clearTimeout(valTimer); valTimer = setTimeout(validate, 350); });
  ed.addEventListener('keydown', (e) => {
    if (e.key === 'Tab') { e.preventDefault(); const s = ed.selectionStart; ed.value = ed.value.slice(0, s) + '    ' + ed.value.slice(ed.selectionEnd); ed.selectionStart = ed.selectionEnd = s + 4; ed.dispatchEvent(new Event('input')); }
  });
  function showDiag(r) {
    const box = $('#diagBox');
    const errs = new Set();
    if (r.ok) {
      box.className = 'diag ok';
      box.innerHTML = `<b>✓ Valid</b>: ${r.policyCount} policies parsed in ${r.micros} µs${r.applied ? ' · <b>applied</b> as version ' + r.version : ''}`;
    } else {
      box.className = 'diag bad';
      box.innerHTML = `<b>✗ ${r.diagnostics.length} problem${r.diagnostics.length === 1 ? '' : 's'}</b>: script rejected, previous policies stay active` + r.diagnostics.map((d) => { errs.add(d.line); return `<div class="row"><u>line ${d.line}:${d.column}</u> ${esc(d.message)}</div>`; }).join('');
    }
    renderGutter(errs);
    renderAst(r.ast, r.ok);
  }
  async function validate() {
    const r = await post('/api/policy/validate', ed.value);
    if (r && r.diagnostics !== undefined) showDiag(r);
  }
  function renderAst(ast) {
    const host = $('#ast');
    if (!ast) { host.innerHTML = '<span style="color:var(--muted)">No AST. Fix the errors to see the tree.</span>'; $('#astInfo').textContent = ''; return; }
    let nodes = 0;
    const walk = (n) => {
      nodes++;
      const kids = n.children || [];
      return `<li><span class="nd ${kids.length ? 'has' : ''}">${kids.length ? '<span class="car">▾</span>' : '<span class="car"></span>'}<span class="t ${n.type}">${n.type.toUpperCase()}</span><span>${esc(n.label || '')}</span></span>${kids.length ? '<ul>' + kids.map(walk).join('') + '</ul>' : ''}</li>`;
    };
    host.innerHTML = '<ul>' + walk(ast) + '</ul>';
    $('#astInfo').textContent = nodes + ' nodes';
  }
  $('#ast').addEventListener('click', (e) => { const nd = e.target.closest('.nd.has'); if (nd) nd.parentElement.classList.toggle('closed'); });
  $('#btnValidate').onclick = validate;
  $('#btnApply').onclick = async () => {
    const r = await post('/api/policy', ed.value);
    if (r && r.diagnostics !== undefined) {
      showDiag(r);
      toast(r.ok ? 'Policies applied (v' + r.version + ')' : 'Script rejected: see diagnostics', r.ok ? 'good' : 'bad');
      if (r.ok) { syncFromScript(ed.value); buildCards(); setPolStatus('ok', `<b>✓ Applied from the script editor</b>: ${r.policyCount} active rules (version ${r.version}).`); }
    }
  };
  $('#btnBad').onclick = () => { ed.value = FAULTY; renderGutter(); validate(); };
  async function loadActive() {
    const p = await api('/api/policy');
    ed.value = p.text || ''; renderGutter(); renderAst(p.ast);
    showDiag({ ok: true, policyCount: p.policyCount, micros: 0, applied: false, ast: p.ast, diagnostics: [] });
    syncFromScript(p.text || ''); buildCards();
    setPolStatus('ok', `<b>Active</b>: ${p.policyCount} rules (script version ${p.version}).`);
  }
  $('#btnDefault').onclick = loadActive;

  $('#ref').innerHTML = `
    <table><tr><th>Scopes</th><td><code>server</code> <code>zone</code> <code>rack</code> <code>datacenter</code></td></tr>
    <tr><th>Metrics</th><td><code>temp</code> <code>maxtemp</code> <code>avgtemp</code> <code>cpu</code> <code>power</code> <code>cooling</code> <code>cap</code> <code>downtime</code> <code>status</code> (<code>ONLINE</code>/<code>FAILED</code>/<code>REBOOTING</code>) …</td></tr>
    <tr><th>Operators</th><td><code>&gt;</code> <code>&lt;</code> <code>&gt;=</code> <code>&lt;=</code> <code>==</code> <code>!=</code> · <code>and</code> <code>or</code> <code>not</code> ( )</td></tr>
    <tr><th>Actions</th><td><code>increase cooling by N</code> <code>decrease cooling by N</code> <code>set cooling to N</code> <code>migrate workload</code> <code>throttle to N</code> <code>unthrottle</code> <code>restart</code> <code>alert "text"</code></td></tr></table>
<pre>policy Example priority 20 on server
    when temp &gt; 80 and cpu &gt; 70
    then throttle to 60, alert "hot server";</pre>`;

  loadActive();

  poll();
})();
