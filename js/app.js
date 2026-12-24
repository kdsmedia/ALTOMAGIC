/* ALTOMAGIC — application shell: state, presets, footswitches, OTA, metering */

import {
  APP, MODULES, MODULE_BY_ID, BYPASSABLE, CTRL_FUNCS, SLOTS, formatParam,
} from './config.js';
import {
  buildPreset, bankPresets, loadStore, saveStore, userStore, saveUserPreset,
  applyOverride, artistPacks,
} from './presets.js';
import { PanelUI } from './ui.js';
import { AudioEngine } from './audio-engine.js';
import { Overlays } from './overlays.js';

const $ = sel => document.querySelector(sel);
const FX_BY_MODULE = {
  gate: 'fx1', comp: 'fx2', drive: 'fx3', amp: 'fx4',
  mod: 'fx5', delay: 'fx6', reverb: 'fx7', wah: 'fx8',
};
const MODULE_BY_FX = Object.fromEntries(Object.entries(FX_BY_MODULE).map(([m, f]) => [f, m]));

class Altomagic {
  constructor() {
    this.store = loadStore();
    this.settings = Object.assign({
      sampleRate: 48000, buffer: 'interactive', api: 'auto', haptics: true,
      crosstalk: true, crosstalkAmount: -0.12, hum: '50', cloudSync: false,
      backgroundAudio: false,
    }, this.store.settings || {});

    this.state = applyOverride(buildPreset(1, 0));
    this.state.ctrl = { ctrl1: false, ctrl2: false, ctrl3: false, ctrl4: false };
    this.focus = { module: 'amp', param: 'drive' };
    this.page = 1;
    this.taps = [];
    this.clipUntil = 0;
    this.powerOnDone = false;
    this.engine = new AudioEngine();
    this.engine.onJackEvent = () => this.onJackUnplugged();

    this.ui = new PanelUI({
      onParam: (m, p, v) => this.onParam(m, p, v),
      onType: (m, i) => this.setType(m, i),
      onFocus: (m, p) => this.setFocus(m, p),
      onFoot: (id, meta) => this.onFoot(id, meta),
      onNav: act => this.nav(act),
      onEncoder: (which, delta, pressed) => this.onEncoder(which, delta, pressed),
    });
    this.overlays = new Overlays(this);

    this.applyState({ silent: true });
    this.bindGlobal();
    this.refreshJack();
    this.checkOTA();
    this.loop();
    $('#lcdScreen').addEventListener('click', () => {
      if (this.engine.sourceKind === 'demo' && this.engine.ready) {
        this.engine.pluck([82.41, 110, 146.83, 196, 246.94, 329.63][Math.floor(Math.random() * 6)]);
        this.ui.setLCDText({ hint: 'DEMO MODE · TAP LAYAR = PLUCK GITAR SINTETIS' });
      }
    });
    $('#railVersion').textContent = `v${APP.version}`;
    $('#splashVersion').textContent = `v${APP.version} · BUILD ${APP.build}`;
    $('#powerBtn').addEventListener('click', () => this.powerOn());
  }

  /* ══════════════ power / audio ══════════════ */
  async powerOn() {
    const btn = $('#powerBtn');
    btn.disabled = true;
    btn.querySelector('.power-text').textContent = 'STARTING…';
    try {
      const res = await this.engine.start({
        sampleRate: this.settings.sampleRate,
        latencyHint: this.settings.buffer,
        mic: true,
        state: this.state,
      });
      this.powerOnDone = true;
      this.applyState({ silent: true });
      const splash = $('#splash');
      splash.style.transition = 'opacity .35s ease';
      splash.style.opacity = '0';
      setTimeout(() => { splash.hidden = true; }, 360);
      this.updateEngineMeta();
      this.applyHardwareSettings();
      this.toast(res.mic
        ? `INPUT AKTIF · ${this.engine.ctx.sampleRate / 1000} kHz · ${this.engine.latencyMs} ms`
        : 'DEMO MODE — TAP LAYAR LCD UNTUK PLUCK GITAR SINTETIS', res.mic ? 'ok' : 'warn');
      if (!res.mic) this.ui.setLCDText({ hint: 'DEMO MODE · TAP LAYAR = PLUCK · TOMBOL G = STRUM' });
      this.refreshJack();
    } catch (e) {
      console.error(e);
      btn.disabled = false;
      btn.querySelector('.power-text').textContent = 'POWER ON';
      this.toast('GAGAL MEMULAI AUDIO: ' + e.message, 'err');
    }
  }

  async restartEngine() {
    if (!this.powerOnDone) return;
    try {
      await this.engine.start({
        sampleRate: this.settings.sampleRate,
        latencyHint: this.settings.buffer,
        mic: true,
        state: this.state,
      });
      this.applyState({ silent: true });
      this.applyHardwareSettings();
      this.updateEngineMeta();
      this.toast(`ENGINE RESTART · ${this.settings.sampleRate / 1000} kHz`, 'ok');
    } catch (e) {
      this.toast('RESTART GAGAL: ' + e.message, 'err');
    }
  }

  updateEngineMeta() {
    const rate = this.engine.ctx ? (this.engine.ctx.sampleRate / 1000).toFixed(1) + ' kHz' : '—';
    const buf = this.settings.buffer === 'interactive' ? 'LOW' : this.settings.buffer === 'balanced' ? 'MID' : 'HIGH';
    this.ui.setMeta({
      engine: this.engine.worklets ? 'WDF · WORKLET' : 'NATIVE',
      latency: this.engine.latencyMs != null ? `${this.engine.latencyMs} ms` : '— ms',
      rate: `${rate} / ${buf}`,
    });
  }

  applyHardwareSettings() {
    if (!this.engine.ready) return;
    const hum = this.settings.hum;
    this.engine.setHumNotch(hum !== 'off', hum === '60' ? 60 : 50);
    this.engine.setCrosstalk(this.settings.crosstalk ? Math.abs(this.settings.crosstalkAmount) : 0);
  }

  saveSettings() {
    this.store.settings = this.settings;
    saveStore();
  }

  /* ══════════════ state → UI / engine ══════════════ */
  applyState({ silent = false } = {}) {
    const st = this.state;
    this.engine.state = st;
    for (const m of MODULES) {
      for (const p of m.params) {
        const v = st.params[m.id][p.id];
        this.ui.setKnob(m.id, p.id, v);
        if (this.engine.ready) this.engine.setParam(m.id, p.id, v);
      }
      if (m.types) this.ui.setType(m.id, st.types[m.id] ?? 0);
      const on = m.alwaysOn ? true : !!st.on[m.id];
      this.ui.setPanelEnabled(m.id, on);
      if (this.engine.ready) this.engine.setEnabled(m.id, on, silent);
      if (FX_BY_MODULE[m.id]) {
        this.ui.setFootLit(FX_BY_MODULE[m.id], on);
        this.ui.setFootStrip(FX_BY_MODULE[m.id], this.fxStripLabel(m.id));
      }
    }
    if (this.engine.ready) {
      this.engine.setTempo(st.tempo || 120, true);
      this.engine.setMute(false);
    }
    this.refreshPresetStrips();
    this.ui.setSelected(this.focus.module);
    this.renderLCDPage();
    this.updateBypassLed();
    for (const c of CTRL_FUNCS) {
      this.ui.setFootStrip(c.id, this.state.ctrl && this.state.ctrl[c.id] ? c.name : c.id.toUpperCase());
      this.ui.setFootLit(c.id, !!(this.state.ctrl && this.state.ctrl[c.id]));
    }
  }

  fxStripLabel(moduleId) {
    const m = MODULE_BY_ID[moduleId];
    if (m.types) return m.types[this.state.types[moduleId] ?? 0];
    return m.title.split(' / ')[0];
  }

  refreshPresetStrips() {
    const presets = bankPresets(this.state.bank);
    presets.forEach((p, i) => {
      const name = applyOverride(p).name;
      this.ui.setFootStrip('preset' + SLOTS[i], name.length > 13 ? name.slice(0, 12) + '…' : name);
      this.ui.setFootLit('preset' + SLOTS[i], this.state.slot === i);
    });
    this.ui.setFootStrip('tuner', 'TUNER');
    this.ui.setFootStrip('tap', `${(this.state.tempo || 120).toFixed(0)} BPM`);
  }

  updateBypassLed() {
    const anyOn = BYPASSABLE.some(id => this.state.on[id]);
    this.ui.setLed('ledBypass', !anyOn);
  }

  onParam(moduleId, paramId, value) {
    this.state.params[moduleId][paramId] = value;
    if (this.engine.ready) this.engine.setParam(moduleId, paramId, value);
    this.focus = { module: moduleId, param: paramId };
    if (this.page === 2) this.renderLCDPage();
  }

  setParam(moduleId, paramId, value) {
    this.state.params[moduleId][paramId] = value;
    this.ui.setKnob(moduleId, paramId, value);
    if (this.engine.ready) this.engine.setParam(moduleId, paramId, value);
  }

  setEnabled(moduleId, on, { quiet = false } = {}) {
    if (moduleId === 'global') return;
    this.state.on[moduleId] = on;
    this.ui.setPanelEnabled(moduleId, on);
    if (FX_BY_MODULE[moduleId]) this.ui.setFootLit(FX_BY_MODULE[moduleId], on);
    if (this.engine.ready) this.engine.setEnabled(moduleId, on);
    this.updateBypassLed();
    this.renderLCDPage();
    if (!quiet) this.toast(`${MODULE_BY_ID[moduleId].title} ${on ? 'ON' : 'BYPASS'}`, on ? 'ok' : 'warn');
  }

  toggleModule(moduleId) {
    this.setEnabled(moduleId, !this.state.on[moduleId]);
  }

  setType(moduleId, index, { quiet = false } = {}) {
    this.state.types[moduleId] = index;
    this.ui.setType(moduleId, index);
    if (this.engine.ready) this.engine.setType(moduleId, index);
    if (FX_BY_MODULE[moduleId]) this.ui.setFootStrip(FX_BY_MODULE[moduleId], this.fxStripLabel(moduleId));
    this.renderLCDPage();
    if (!quiet) this.toast(`${MODULE_BY_ID[moduleId].title} · ${MODULE_BY_ID[moduleId].types[index]}`, 'ok');
  }

  setFocus(moduleId, paramId) {
    this.focus = { module: moduleId, param: paramId || MODULE_BY_ID[moduleId].params[0].id };
    this.ui.setSelected(moduleId);
    this.renderLCDPage();
  }

  /* ══════════════ presets & banks ══════════════ */
  loadPreset(bank, slot, { quiet = false, keepFocus = true } = {}) {
    const p = applyOverride(buildPreset(bank, slot));
    p.ctrl = { ctrl1: false, ctrl2: false, ctrl3: false, ctrl4: false };
    this.state = p;
    if (!keepFocus) this.focus = { module: 'amp', param: 'drive' };
    this.applyState();
    if (!quiet) this.toast(`PRESET ${p.slotName} · ${p.name}`, 'ok');
  }

  changeBank(delta) {
    const bank = Math.min(99, Math.max(1, this.state.bank + delta));
    if (bank === this.state.bank) return;
    this.loadPreset(bank, this.state.slot);
    this.ui.flashFoot(delta > 0 ? 'bankUp' : 'bankDown');
  }

  savePreset() {
    const preset = JSON.parse(JSON.stringify(this.state));
    preset.name = preset.name || 'USER PATCH';
    saveUserPreset(preset);
    this.toast(`SAVED TO USER PRESETS · ${preset.name}`, 'ok');
  }

  recallScene(index) {
    const scene = this.state.scenes[index];
    if (!scene) return;
    this.state.on = { ...this.state.on, ...scene.on };
    this.state.types = { ...this.state.types, ...scene.types };
    this.applyState({ silent: true });
    this.ui.flashFoot('scene' + (index + 1));
    this.toast(`SCENE ${index + 1} · ${scene.name}`, 'ok');
  }

  tapTempo() {
    const t = performance.now();
    this.taps = this.taps.filter(x => t - x < 2600);
    this.taps.push(t);
    if (this.taps.length > 1) {
      const gaps = this.taps.slice(1).map((x, i) => x - this.taps[i]);
      const avg = gaps.reduce((a, b) => a + b, 0) / gaps.length;
      const bpm = Math.min(300, Math.max(40, 60000 / avg));
      this.state.tempo = Math.round(bpm * 10) / 10;
      const timeMs = Math.min(1500, Math.max(20, (60000 / bpm) * 0.75));
      this.state.params.delay.time = Math.round(timeMs);
      this.ui.setKnob('delay', 'time', timeMs);
      if (this.engine.ready) this.engine.setTempo(bpm);
      this.renderLCDPage();
      this.refreshPresetStrips();
    }
    this.ui.flashFoot('tap');
  }

  /* ══════════════ CTRL functions ══════════════ */
  ctrlAction(id) {
    const st = this.state;
    st.ctrl = st.ctrl || {};
    const on = !st.ctrl[id];
    st.ctrl[id] = on;
    this.ui.setFootLit(id, on);
    this.ui.setFootStrip(id, on ? CTRL_FUNCS.find(c => c.id === id).name : id.toUpperCase());
    this.ui.flashFoot(id);

    if (id === 'ctrl1') {
      if (on) {
        this._boost = { gain: st.params.drive.gain, master: st.params.amp.master, wasOn: st.on.drive };
        this.setParam('drive', 'gain', Math.min(100, st.params.drive.gain + 20));
        this.setParam('amp', 'master', Math.min(100, st.params.amp.master + 8));
        if (!st.on.drive) this.setEnabled('drive', true, { quiet: true });
        this.toast('CTRL 1 · LEAD BOOST ON', 'ok');
      } else if (this._boost) {
        this.setParam('drive', 'gain', this._boost.gain);
        this.setParam('amp', 'master', this._boost.master);
        this.toast('CTRL 1 · LEAD BOOST OFF', 'warn');
      }
    } else if (id === 'ctrl2') {
      if (on) {
        this._freeze = { fb: st.params.delay.feedback, send: st.params.global.sendReturn };
        this.setParam('delay', 'feedback', 95);
        this.setParam('global', 'sendReturn', 0);
        if (!st.on.delay) this.setEnabled('delay', true, { quiet: true });
        this.toast('CTRL 2 · DELAY FREEZE', 'ok');
      } else if (this._freeze) {
        this.setParam('delay', 'feedback', this._freeze.fb);
        this.setParam('global', 'sendReturn', this._freeze.send);
        this.toast('CTRL 2 · FREEZE RELEASED', 'warn');
      }
    } else if (id === 'ctrl3') {
      if (on) {
        this._swell = { mix: st.params.mod.mix, depth: st.params.mod.depth, wasOn: st.on.mod };
        this.setParam('mod', 'mix', 85);
        this.setParam('mod', 'depth', 90);
        if (!st.on.mod) this.setEnabled('mod', true, { quiet: true });
        this.toast('CTRL 3 · MOD SWELL ON', 'ok');
      } else if (this._swell) {
        this.setParam('mod', 'mix', this._swell.mix);
        this.setParam('mod', 'depth', this._swell.depth);
        this.toast('CTRL 3 · MOD SWELL OFF', 'warn');
      }
    } else if (id === 'ctrl4') {
      const next = ((st.types.amp || 0) + 1) % MODULE_BY_ID.amp.types.length;
      this.setType('amp', next, { quiet: true });
      this.toast(`CTRL 4 · AMP CHANNEL → ${MODULE_BY_ID.amp.types[next]}`, 'ok');
      st.ctrl[id] = false;
      this.ui.setFootLit(id, false);
    }
  }

  /* ══════════════ footswitches ══════════════ */
  onFoot(id, meta) {
    if (id === 'bankDown') return this.changeBank(-1);
    if (id === 'bankUp') return this.changeBank(1);
    if (id === 'tuner') return this.overlays.tuner();
    if (id === 'tap') return this.tapTempo();
    if (id.startsWith('scene')) return this.recallScene(Number(id.slice(5)) - 1);
    if (id.startsWith('ctrl')) return this.ctrlAction(id);
    if (id.startsWith('fx')) {
      const moduleId = MODULE_BY_FX[id];
      if (moduleId) this.toggleModule(moduleId);
      return;
    }
    if (id.startsWith('preset')) {
      const slot = Number(meta.slot);
      this.loadPreset(this.state.bank, slot);
    }
  }

  /* ══════════════ nav / encoders ══════════════ */
  nav(act) {
    switch (act) {
      case 'menu': return this.overlays.settings();
      case 'preset': return this.overlays.presets();
      case 'edit': this.page = 2; return this.renderLCDPage();
      case 'exit':
        if (this.overlays.anyOpen()) return this.overlays.closeAll();
        this.page = 1;
        return this.renderLCDPage();
      case 'pageUp': return this.cyclePage(1);
      case 'pageDown': return this.cyclePage(-1);
      case 'save': return this.savePreset();
      default: return undefined;
    }
  }

  cyclePage(dir) {
    this.page = ((this.page - 1 + dir + 4) % 4) + 1;
    this.renderLCDPage();
  }

  onEncoder(which, delta, pressed) {
    if (which === 'master') {
      const v = Math.min(100, Math.max(0, this.state.params.global.masterVol + delta));
      this.setParam('global', 'masterVol', v);
      if (pressed) this.toast(`MASTER VOL ${Math.round(v)}%`, 'ok');
      return;
    }
    if (pressed) return this.savePreset();
    const moduleId = this.focus.module;
    const m = MODULE_BY_ID[moduleId];
    const param = m.params.find(p => p.id === this.focus.param) || m.params[0];
    const cur = this.state.params[moduleId][param.id];
    const step = (param.max - param.min) / 40;
    const next = Math.min(param.max, Math.max(param.min, cur + delta * step));
    this.setParam(moduleId, param.id, next);
    this.ui.setKnob(moduleId, param.id, next);
    this.renderLCDPage();
  }

  /* ══════════════ LCD pages ══════════════ */
  renderLCDPage() {
    const st = this.state;
    const chain = $('#lcdChain');
    const chip = (title, sub, on, sel) => {
      const c = document.createElement('div');
      c.className = 'chip' + (on ? ' on' : '') + (sel ? ' sel' : '');
      c.innerHTML = `<b>${title}</b><span>${sub || '&nbsp;'}</span>`;
      return c;
    };
    if (this.page === 1) {
      this.ui.renderLCD(st, { page: 1, focus: this.focus.module });
      return;
    }
    chain.innerHTML = '';
    if (this.page === 2) {
      const m = MODULE_BY_ID[this.focus.module];
      this.ui.setLCDText({
        name: m.title,
        page: 'PAGE 2/4',
        hint: `EDIT · ${m.types ? m.types[st.types[m.id] ?? 0] : 'PARAMETER PAGE'} · ENCODER = ADJUST · SAVE = STORE`,
      });
      for (const p of m.params) {
        const v = st.params[m.id][p.id];
        chain.appendChild(chip(p.label, formatParam(p, v), st.on[m.id], this.focus.param === p.id));
      }
    } else if (this.page === 3) {
      this.ui.setLCDText({
        name: 'SCENES · CTRL · TEMPO',
        page: 'PAGE 3/4',
        hint: 'SCENE = SNAPSHOT ON/OFF · CTRL = FUNGSI KUSTOM · TAP TEMPO = BPM DELAY',
      });
      st.scenes.forEach((s, i) => chain.appendChild(chip(`SCN${i + 1}`, s.name, true, false)));
      CTRL_FUNCS.forEach(c => chain.appendChild(chip(c.id.toUpperCase().replace('CTRL', 'C'), c.name, !!st.ctrl[c.id], false)));
      chain.appendChild(chip('TEMPO', `${(st.tempo || 120).toFixed(0)} BPM`, true, false));
    } else {
      const rate = this.engine.ctx ? `${(this.engine.ctx.sampleRate / 1000).toFixed(1)}k` : '—';
      this.ui.setLCDText({
        name: 'SYSTEM STATUS',
        page: 'PAGE 4/4',
        hint: `${APP.pkg} · BUILD ${APP.build} · OTA ${this.otaManifest ? 'v' + this.otaManifest.latest : 'CHECKING'}`,
      });
      chain.appendChild(chip('ENGINE', this.engine.worklets ? 'WORKLET' : 'NATIVE', this.engine.ready, false));
      chain.appendChild(chip('RATE', rate, true, false));
      chain.appendChild(chip('LATENCY', this.engine.latencyMs != null ? this.engine.latencyMs + 'ms' : '—', true, false));
      chain.appendChild(chip('INPUT', this.jackLabel || 'NO JACK', !!this.jackConnected, false));
      chain.appendChild(chip('GATE', st.on.gate ? 'ON' : 'BYP', st.on.gate, false));
      chain.appendChild(chip('BANK', String(st.bank).padStart(2, '0'), true, false));
      chain.appendChild(chip('SLOT', SLOTS[st.slot], true, false));
      chain.appendChild(chip('PEAK', this.ui.peakDb ? `${this.ui.peakDb.toFixed(0)}dB` : '—', true, false));
    }
  }

  /* ══════════════ jack detection ══════════════ */
  async refreshJack() {
    let labels = [];
    try {
      if (navigator.mediaDevices && navigator.mediaDevices.enumerateDevices) {
        const devs = await navigator.mediaDevices.enumerateDevices();
        labels = devs.filter(d => d.kind === 'audioinput').map(d => d.label || '');
      }
    } catch (e) { /* permissions not granted yet */ }
    const tracks = this.engine.micStream ? this.engine.micStream.getAudioTracks() : [];
    if (tracks.length && tracks.every(t => t.readyState !== 'live') && this.engine.ready) {
      this.engine.setMute(true);
    }
    const hasWired = labels.some(l => /headset|headphone|trrs|usb|otg|external|wired|audio interface/i.test(l));
    const active = this.engine.sourceKind === 'mic';
    this.jackConnected = hasWired || active;
    this.jackLabel = hasWired ? 'TRRS OK' : active ? 'MIC IN' : 'NO JACK';
    const stateEl = $('#jackState');
    if (stateEl) stateEl.textContent = this.jackLabel;
    this.ui.setLed('jackLed', this.jackConnected);
    if (this.page === 4) this.renderLCDPage();
  }

  onJackUnplugged() {
    this.engine.setMute(true);
    this.toast('JACK TERLEPAS — OUTPUT DIMUTE (< 10 ms)', 'err');
    this.refreshJack();
    setTimeout(() => this.engine.ready && this.engine.setMute(false), 1500);
  }

  /* ══════════════ OTA ══════════════ */
  async checkOTA() {
    try {
      const res = await fetch('ota/manifest.json', { cache: 'no-store' });
      if (!res.ok) throw new Error('no manifest');
      const manifest = await res.json();
      this.otaManifest = manifest;
      const newer = compareVersion(manifest.latest, APP.version) > 0;
      $('#splashOta').textContent = newer ? `OTA: v${manifest.latest} TERSEDIA` : 'OTA: UP TO DATE';
      $('#splashOta').style.color = newer ? '#ffb02e' : '#565b63';
      if (newer) {
        setTimeout(() => {
          this.toast(`UPDATE v${manifest.latest} TERSEDIA · KLIK UNTUK DETAIL`, 'warn', () => this.overlays.ota(manifest));
          if (manifest.mode === 'immediate') this.overlays.ota(manifest);
        }, 900);
      }
    } catch (e) {
      const s = $('#splashOta');
      if (s) s.textContent = 'OTA: OFFLINE';
      this.otaManifest = null;
    }
  }

  /* ══════════════ metering loop ══════════════ */
  loop() {
    const tick = () => {
      if (this.engine.ready) {
        const lv = this.engine.getLevels();
        this.ui.updateMeter(lv);
        this.ui.peakDb = lv.peakDb;
        if (lv.peakDb > -0.5) this.clipUntil = performance.now() + 700;
        if (performance.now() > this.clipUntil) this.ui.setLed('ledClip', false);
        this.ui.updateGR(lv.gr);
        const open = this.engine.getGateOpen();
        this.ui.updateGate(open);
        const sweep = Math.min(1, Math.max(0, (lv.inDb + 60) / 48));
        this.ui.updateWahSweep(sweep);
        this.ui.setLed('ledSignal', lv.inDb > -52);
        this.ui.setLed('ledPeak', lv.outDb > -6);
      }
      requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  }

  /* ══════════════ global bindings ══════════════ */
  bindGlobal() {
    window.addEventListener('keydown', e => {
      if (e.target && /input|select|textarea/i.test(e.target.tagName)) return;
      const k = e.key.toLowerCase();
      if (k >= '1' && k <= '8') {
        const moduleId = MODULE_BY_FX['fx' + k];
        if (moduleId) this.toggleModule(moduleId);
      } else if ('abcdef'.includes(k) && k.length === 1) {
        this.loadPreset(this.state.bank, 'abcdef'.indexOf(k));
      } else if (e.key === 'ArrowUp') { this.changeBank(1); e.preventDefault(); }
      else if (e.key === 'ArrowDown') { this.changeBank(-1); e.preventDefault(); }
      else if (k === 'm') this.overlays.settings();
      else if (k === 'p') this.overlays.presets();
      else if (k === 't') this.overlays.tuner();
      else if (k === ' ') { this.tapTempo(); e.preventDefault(); }
      else if (k === 'g') {
        if (this.engine.sourceKind === 'demo' && this.engine.ready) this.engine.pluck(82.41 + Math.random() * 240);
      }
      else if (e.key === 'Escape') {
        if (this.overlays.anyOpen()) this.overlays.closeAll();
        else { this.page = 1; this.renderLCDPage(); }
      } else if (e.key === 'PageUp') this.cyclePage(1);
      else if (e.key === 'PageDown') this.cyclePage(-1);
    });

    if (navigator.mediaDevices && navigator.mediaDevices.addEventListener) {
      navigator.mediaDevices.addEventListener('devicechange', () => this.refreshJack());
    }
    document.addEventListener('visibilitychange', () => {
      if (!this.engine.ctx) return;
      if (document.hidden && !this.settings.backgroundAudio) this.engine.ctx.suspend();
      else this.engine.ctx.resume();
    });
  }

  /* ══════════════ toasts ══════════════ */
  toast(message, kind = 'ok', onClick = null) {
    const stack = $('#toastStack');
    const t = document.createElement('div');
    t.className = 'toast ' + (kind === 'ok' ? '' : kind);
    t.innerHTML = `<span class="t-dot"></span><span>${message}</span>`;
    if (onClick) {
      t.style.cursor = 'pointer';
      t.addEventListener('click', () => { onClick(); t.remove(); });
    }
    stack.appendChild(t);
    setTimeout(() => {
      t.style.transition = 'opacity .25s, transform .25s';
      t.style.opacity = '0';
      t.style.transform = 'translateY(6px)';
      setTimeout(() => t.remove(), 260);
    }, 2600);
  }
}

function compareVersion(a, b) {
  const pa = String(a).split('.').map(Number);
  const pb = String(b).split('.').map(Number);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] || 0) - (pb[i] || 0);
    if (d) return d;
  }
  return 0;
}

window.altomagic = new Altomagic();
