/* ALTOMAGIC — hardware panel renderer & control bindings */

import {
  MODULES, MODULE_BY_ID, FOOT_TOP, FX_SWITCHES, PRESET_SWITCHES, SLOTS,
  normToValue, valueToNorm, formatParam,
} from './config.js';

const $ = (sel, root = document) => root.querySelector(sel);
const el = (tag, cls, html) => {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (html != null) n.innerHTML = html;
  return n;
};
const clamp01 = v => Math.min(1, Math.max(0, v));

/** Angular scale ticks shared by every knob (single SVG data-URI). */
function buildTickRing() {
  const size = 100, cx = 50, cy = 50, ticks = 21, arc = 270;
  const lines = [];
  for (let i = 0; i < ticks; i++) {
    const a = (-arc / 2 + (arc / (ticks - 1)) * i) * Math.PI / 180;
    const major = i % 5 === 0;
    const r1 = major ? 41 : 43;
    const r2 = 48;
    lines.push(`<line x1="${(cx + Math.cos(a - Math.PI / 2) * r1).toFixed(2)}" y1="${(cy + Math.sin(a - Math.PI / 2) * r1).toFixed(2)}" x2="${(cx + Math.cos(a - Math.PI / 2) * r2).toFixed(2)}" y2="${(cy + Math.sin(a - Math.PI / 2) * r2).toFixed(2)}" stroke="#d7dbe1" stroke-width="${major ? 1.7 : 1}" stroke-opacity="${major ? .85 : .5}" stroke-linecap="round"/>`);
  }
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">${lines.join('')}</svg>`;
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`;
}

export class PanelUI {
  constructor(handlers) {
    this.h = handlers;
    this.app = $('#app');
    this.knobs = new Map();
    this.panels = new Map();
    this.footCells = new Map();
    this.footTop = $('#footTop');
    this.footBottom = $('#footBottom');
    this.bubble = $('#valueBubble');
    this.drag = null;
    document.documentElement.style.setProperty('--ticks', buildTickRing());
    this.buildMeter();
    this.buildModules();
    this.buildFootswitches();
    this.bindNav();
    this.bindEncoders();
    window.addEventListener('resize', () => this.scale());
    this.scale();
  }

  /* ── viewport scaling (fixed 1920×1080 landscape canvas) ── */
  scale() {
    const s = Math.min(window.innerWidth / 1920, window.innerHeight / 1080);
    this.app.style.setProperty('--s', s);
    this.scaleFactor = s;
  }

  buildMeter() {
    const meter = $('#meter');
    meter.innerHTML = '';
    for (let i = 0; i < 20; i++) {
      const seg = el('span', 'seg');
      if (i >= 17) seg.classList.add('hot');
      else if (i >= 13) seg.classList.add('warn');
      meter.appendChild(seg);
    }
    this.meterSegs = [...meter.children];
  }

  /* ── modules ── */
  buildModules() {
    const row = $('#moduleRow');
    row.innerHTML = '';
    row.style.gridTemplateColumns = MODULES.map(m => `${m.weight}fr`).join(' ');
    for (const m of MODULES) this.panels.set(m.id, this.buildPanel(m));
  }

  buildPanel(m) {
    const panel = el('section', 'panel');
    panel.dataset.module = m.id;

    const plate = el('div', 'panel-plate');
    plate.innerHTML = `<span class="dot"></span><span>${m.title}</span>`;
    plate.addEventListener('click', () => this.h.onFocus && this.h.onFocus(m.id));

    const body = el('div', 'panel-body');
    body.style.gridTemplateColumns = `repeat(${m.cols}, minmax(0, 1fr))`;

    for (const param of m.params) {
      const cell = el('div', 'kcell');
      const knob = this.createKnob(m, param);
      const label = el('div', 'knob-label', param.label);
      cell.append(knob.root, label);
      body.appendChild(cell);
    }

    const foot = el('div', 'panel-foot');
    if (m.foot === 'gateLed') {
      foot.innerHTML = `<div class="gate-led"><span class="led green" data-gate-led></span><span data-gate-text>GATE OPEN</span></div>`;
    } else if (m.foot === 'grMeter') {
      foot.innerHTML = `<div class="gr-meter"><span class="gr-label">GR</span>${'<i class="bar"></i>'.repeat(8)}</div>`;
    } else if (m.foot === 'wahSweep') {
      foot.innerHTML = `<div class="wah-sweep"><span>SWEEP</span><span class="track"><i data-wah></i></span></div>`;
    } else if (m.foot === 'phones') {
      foot.innerHTML = `<div class="jack-phones"><span class="port jack"></span>PHONES</div>`;
    }

    if (m.types) {
      const legend = el('div', 'legend');
      m.types.forEach((t, i) => {
        const item = el('div', 'legend-item');
        item.style.setProperty('--c', m.typeColors[i]);
        item.innerHTML = `<span class="dot"></span><span>${t}</span>`;
        item.addEventListener('click', () => this.h.onType && this.h.onType(m.id, i));
        legend.appendChild(item);
      });
      if (m.foot === 'grMeter' || m.foot === 'phones') {
        foot.classList.add('split');
        foot.appendChild(legend);
      } else {
        foot.appendChild(legend);
      }
    }

    panel.append(plate, body, foot);
    rowAppend(this.panels, panel);
    return panel;
  }

  createKnob(m, param) {
    const root = el('div', 'knob');
    root.tabIndex = 0;
    root.setAttribute('role', 'slider');
    root.setAttribute('aria-label', `${m.title} ${param.label}`);
    root.innerHTML = '<div class="knob-ticks"></div><div class="knob-skirt"></div><div class="knob-cap"><div class="knob-ind"></div></div>';
    const ind = $('.knob-ind', root);
    const key = `${m.id}.${param.id}`;
    const api = {
      root, param, module: m.id, value: param.def, norm: valueToNorm(param, param.def),
      set(v, silent = false) {
        api.value = v;
        api.norm = valueToNorm(param, v);
        ind.style.setProperty('--rot', `${-135 + api.norm * 270}deg`);
        root.setAttribute('aria-valuenow', String(Math.round(v * 100) / 100));
        root.setAttribute('aria-valuetext', formatParam(param, v));
        if (!silent) api.bubble();
      },
    };
    api.bubble = () => {
      if (!this.bubble) return;
      const appRect = this.app.getBoundingClientRect();
      const s = appRect.width / 1920 || 1;
      const r = root.getBoundingClientRect();
      this.bubble.hidden = false;
      this.bubble.innerHTML = `${param.label} <b>${formatParam(param, api.value)}</b>`;
      this.bubble.style.left = `${(r.left + r.width / 2 - appRect.left) / s}px`;
      this.bubble.style.top = `${(r.top - appRect.top) / s}px`;
      clearTimeout(this._bubbleTimer);
      this._bubbleTimer = setTimeout(() => { this.bubble.hidden = true; }, 700);
    };
    api.set(param.def, true);
    this.knobs.set(key, api);

    const commit = (norm, fine = false) => {
      const v = normToValue(param, clamp01(norm));
      api.set(v);
      this.h.onParam && this.h.onParam(m.id, param.id, v);
      if (!fine && navigator.vibrate && (window.altomagic?.settings?.haptics ?? true)) navigator.vibrate(4);
    };

    root.addEventListener('pointerdown', e => {
      e.preventDefault();
      root.setPointerCapture(e.pointerId);
      root.focus({ preventScroll: true });
      this.drag = { key, startY: e.clientY, startX: e.clientX, startNorm: api.norm, fine: e.shiftKey };
      this.h.onFocus && this.h.onFocus(m.id, param.id);
      api.bubble();
    });
    root.addEventListener('pointermove', e => {
      if (!this.drag || this.drag.key !== key) return;
      const dy = this.drag.startY - e.clientY;
      const dx = e.clientX - this.drag.startX;
      const delta = (Math.abs(dy) > Math.abs(dx) ? dy : dx) / 210;
      commit(this.drag.startNorm + delta * (e.shiftKey || this.drag.fine ? 0.22 : 1), e.shiftKey || this.drag.fine);
    });
    const end = e => {
      if (this.drag && this.drag.key === key) {
        this.drag = null;
        if (root.hasPointerCapture && root.hasPointerCapture(e.pointerId)) root.releasePointerCapture(e.pointerId);
      }
    };
    root.addEventListener('pointerup', end);
    root.addEventListener('pointercancel', end);
    root.addEventListener('wheel', e => {
      e.preventDefault();
      commit(api.norm - Math.sign(e.deltaY) * (e.shiftKey ? 0.008 : 0.03));
    }, { passive: false });
    root.addEventListener('dblclick', () => commit(valueToNorm(param, param.def)));
    root.addEventListener('keydown', e => {
      const step = e.shiftKey ? 0.005 : 0.02;
      if (e.key === 'ArrowUp' || e.key === 'ArrowRight') { e.preventDefault(); commit(api.norm + step); }
      if (e.key === 'ArrowDown' || e.key === 'ArrowLeft') { e.preventDefault(); commit(api.norm - step); }
      if (e.key === 'Home') { e.preventDefault(); commit(0); }
      if (e.key === 'End') { e.preventDefault(); commit(1); }
    });
    return api;
  }

  /* ── footswitches ── */
  buildFootswitches() {
    this.footTop.innerHTML = '';
    this.footBottom.innerHTML = '';

    for (const f of FOOT_TOP) {
      const cell = this.makeFootCell({ id: f.id, cap: f.cap, strip: f.strip, led: f.led, kind: f.kind });
      if (f.link) cell.appendChild(el('span', 'bank-link'));
      this.footTop.appendChild(cell);
    }
    for (const f of FX_SWITCHES) {
      const cell = this.makeFootCell({ id: f.id, cap: f.cap, strip: MODULE_BY_ID[f.module].title.split(' / ')[0], led: f.led, kind: 'fx', module: f.module });
      this.footBottom.appendChild(cell);
    }
    for (const f of PRESET_SWITCHES) {
      const cell = this.makeFootCell({ id: f.id, cap: f.cap, strip: '—', led: f.led, kind: 'preset', slot: f.slot });
      this.footBottom.appendChild(cell);
    }
  }

  makeFootCell({ id, cap, strip, led, kind, module, slot }) {
    const cell = el('div', 'foot-cell');
    cell.dataset.sw = id;
    if (kind === 'preset') cell.dataset.slot = String(slot);
    const scribble = el('div', 'scribble', `<span>${strip}</span>`);
    const btn = el('button', 'footswitch');
    btn.type = 'button';
    btn.style.setProperty('--led', led);
    btn.setAttribute('aria-label', cap);
    btn.innerHTML = '<span class="ring"></span><span class="cap-face"></span>';
    const caption = el('div', 'foot-cap', cap);
    cell.append(scribble, btn, caption);

    const fire = e => {
      e.preventDefault();
      if (navigator.vibrate && (window.altomagic?.settings?.haptics ?? true)) navigator.vibrate(8);
      this.h.onFoot && this.h.onFoot(id, { kind, module, slot });
    };
    btn.addEventListener('pointerdown', () => cell.classList.add('pressed'));
    btn.addEventListener('pointerup', () => cell.classList.remove('pressed'));
    btn.addEventListener('pointerleave', () => cell.classList.remove('pressed'));
    btn.addEventListener('click', fire);

    this.footCells.set(id, { cell, scribble, btn, caption, kind });
    return cell;
  }

  setFootLit(id, on) {
    const f = this.footCells.get(id);
    if (!f) return;
    f.cell.classList.toggle('lit', !!on);
  }
  setFootStrip(id, text) {
    const f = this.footCells.get(id);
    if (!f) return;
    f.scribble.innerHTML = `<span>${text}</span>`;
  }
  setFootCaption(id, text) {
    const f = this.footCells.get(id);
    if (!f) return;
    f.caption.textContent = text;
  }
  flashFoot(id) {
    const f = this.footCells.get(id);
    if (!f) return;
    f.cell.classList.add('lit');
    setTimeout(() => f.cell.classList.remove('lit'), 110);
  }

  /* ── nav buttons / encoders ── */
  bindNav() {
    document.querySelectorAll('.nav .hwbtn').forEach(btn => {
      btn.addEventListener('click', () => {
        if (navigator.vibrate) navigator.vibrate(6);
        this.h.onNav && this.h.onNav(btn.dataset.act);
      });
    });
  }

  bindEncoders() {
    this.bindEncoder($('#navEncoder'), v => this.h.onEncoder && this.h.onEncoder('nav', v));
    this.bindEncoder($('#masterEncoder'), v => this.h.onEncoder && this.h.onEncoder('master', v));
  }

  bindEncoder(node, cb) {
    if (!node) return;
    let drag = null;
    const apply = delta => {
      node.dataset.value = String((Number(node.dataset.value) || 0) + delta);
      const rot = ((Number(node.dataset.value) % 100) / 100) * 360;
      node.style.setProperty('--rot', `${rot}deg`);
      cb(delta);
    };
    node.addEventListener('pointerdown', e => {
      e.preventDefault();
      node.setPointerCapture(e.pointerId);
      drag = { y: e.clientY, x: e.clientX };
    });
    node.addEventListener('pointermove', e => {
      if (!drag) return;
      const dy = drag.y - e.clientY;
      if (Math.abs(dy) >= 12) {
        apply(Math.sign(dy) * (e.shiftKey ? 0.1 : 1));
        drag = { y: e.clientY, x: e.clientX };
      }
    });
    const up = () => { drag = null; };
    node.addEventListener('pointerup', up);
    node.addEventListener('pointercancel', up);
    node.addEventListener('wheel', e => { e.preventDefault(); apply(-Math.sign(e.deltaY)); }, { passive: false });
    node.addEventListener('click', () => this.h.onEncoder && this.h.onEncoder(node.id === 'masterEncoder' ? 'master' : 'nav', 0, true));
  }

  /* ── state → panel ── */
  setKnob(moduleId, paramId, value) {
    const k = this.knobs.get(`${moduleId}.${paramId}`);
    if (k) k.set(value, true);
  }
  setPanelEnabled(moduleId, on) {
    const p = this.panels.get(moduleId);
    if (!p) return;
    p.classList.toggle('plate-off', !on);
    const dot = $('.panel-plate .dot', p);
    if (dot) dot.classList.toggle('on', !!on);
  }
  setType(moduleId, index) {
    const p = this.panels.get(moduleId);
    if (!p) return;
    p.querySelectorAll('.legend-item').forEach((item, i) => item.classList.toggle('on', i === index));
  }
  setSelected(moduleId) {
    for (const [id, p] of this.panels) p.classList.toggle('selected', id === moduleId);
  }
  setLegendOn(moduleId, paramId) {}

  updateMeter(levels) {
    const db = levels.outDb;
    const inDb = levels.inDb;
    const lit = Math.round(((Math.max(db, inDb) + 48) / 48) * 20);
    for (let i = 0; i < this.meterSegs.length; i++) this.meterSegs[i].classList.toggle('on', i < lit);
    const shown = Math.max(db, inDb);
    $('#meterDb').textContent = shown <= -119 ? '−∞ dB' : `${shown.toFixed(1)} dB`;
    this.setLed('ledSignal', inDb > -52);
    this.setLed('ledPeak', shown > -6);
    this.setLed('ledPeakTop', shown > -6);
    this.setLed('ledClip', levels.peakDb > -0.6);
  }

  setLed(id, on) {
    const n = document.getElementById(id);
    if (n) n.classList.toggle('on', !!on);
  }

  updateGate(open) {
    const p = this.panels.get('gate');
    if (!p) return;
    const led = $('[data-gate-led]', p);
    const txt = $('[data-gate-text]', p);
    if (led) {
      led.classList.toggle('on', !!open);
      led.classList.toggle('red', !open);
      led.classList.toggle('green', !!open);
    }
    if (txt) txt.textContent = open ? 'GATE OPEN' : 'GATE CLOSED';
  }

  updateGR(grDb) {
    const p = this.panels.get('comp');
    if (!p) return;
    const bars = p.querySelectorAll('.gr-meter .bar');
    const lit = Math.round(Math.min(8, Math.max(0, grDb / 2)));
    bars.forEach((b, i) => b.classList.toggle('on', i < lit));
  }

  updateWahSweep(v) {
    const p = this.panels.get('wah');
    if (!p) return;
    const bar = $('[data-wah]', p);
    if (bar) bar.style.left = `${Math.min(86, Math.max(0, v * 86))}%`;
  }

  /* ── LCD ── */
  renderLCD(state, meta = {}) {
    $('#lcdBank').textContent = `BANK ${String(state.bank).padStart(2, '0')}`;
    $('#lcdSlot').textContent = `PRESET ${String(state.bank).padStart(2, '0')}-${SLOTS[state.slot]}`;
    $('#lcdTempo').textContent = `${(state.tempo || 120).toFixed(1)} BPM`;
    $('#lcdName').textContent = state.name || 'INIT PATCH';
    const chain = $('#lcdChain');
    chain.innerHTML = '';
    const order = [
      ['gate', 'GATE'], ['comp', 'COMP'], ['wah', 'WAH'], ['drive', 'DRIVE'], ['amp', 'AMP'],
      ['mod', 'MOD'], ['delay', 'DLY'], ['reverb', 'REV'],
    ];
    for (const [id, short] of order) {
      const m = MODULE_BY_ID[id];
      const chip = el('div', 'chip' + (state.on[id] ? ' on' : ''));
      const typeName = m.types ? m.types[state.types[id] ?? 0].split(' ')[0] : '';
      chip.innerHTML = `<b>${short}</b>${typeName ? `<span>${typeName}</span>` : '<span>&nbsp;</span>'}`;
      if (meta.focus === id) chip.classList.add('sel');
      chain.appendChild(chip);
    }
    const mix = el('div', 'chip' + (state.on.global ? ' on' : ''));
    mix.innerHTML = `<b>MIX</b><span>MASTER</span>`;
    chain.appendChild(mix);
    $('#lcdPage').textContent = `PAGE ${meta.page || 1}/4`;
    $('#lcdHint').textContent = meta.hint || 'CHAIN · GATE ▸ COMP ▸ WAH ▸ DRIVE ▸ AMP ▸ MOD ▸ DLY ▸ REV ▸ MIX';
  }

  setLCDText({ name, hint, page, bank, slot, tempo }) {
    if (name != null) $('#lcdName').textContent = name;
    if (hint != null) $('#lcdHint').textContent = hint;
    if (page != null) $('#lcdPage').textContent = page;
    if (bank != null) $('#lcdBank').textContent = bank;
    if (slot != null) $('#lcdSlot').textContent = slot;
    if (tempo != null) $('#lcdTempo').textContent = tempo;
  }

  setMeta({ engine, latency, rate }) {
    if (engine != null) $('#metaEngine').textContent = engine;
    if (latency != null) $('#metaLatency').textContent = latency;
    if (rate != null) $('#metaRate').textContent = rate;
  }
}

function rowAppend(_map, panel) {
  $('#moduleRow').appendChild(panel);
}
