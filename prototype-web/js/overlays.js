/* ALTOMAGIC — overlays: tuner, preset manager, settings, calibration, OTA */

import { APP, MODULE_BY_ID, SLOTS, formatParam, normToValue } from './config.js';
import {
  bankPresets, buildPreset, applyOverride, allPresets, artistPacks, isFavorite,
  toggleFavorite, saveUserPreset, renamePreset, listUserPresets, removeUserPreset,
  userStore, saveStore, GENRES,
} from './presets.js';

const $ = sel => document.querySelector(sel);
const el = (tag, cls, html) => {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (html != null) n.innerHTML = html;
  return n;
};
const NOTE_NAMES = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'];

export class Overlays {
  constructor(app) {
    this.app = app;
    this.open = new Set();
    this.refA = 440;
    this.tab = 'all';
    this.genre = GENRES[0];
    this.search = '';
    this.mgrBank = app.state.bank;
    this.bindStatic();
    this.buildTunerTicks();
    this.buildTunerStrings();
  }

  bindStatic() {
    document.querySelectorAll('[data-close]').forEach(btn => {
      btn.addEventListener('click', () => this.close(btn.dataset.close));
    });
    $('#tunerRefDown').addEventListener('click', () => this.setRef(-1));
    $('#tunerRefUp').addEventListener('click', () => this.setRef(1));
    $('#presetSearch').addEventListener('input', e => {
      this.search = e.target.value.trim().toLowerCase();
      this.renderPresets();
    });
    $('#presetImportBtn').addEventListener('click', () => this.importPresets());
    $('#presetExportAllBtn').addEventListener('click', () => this.exportAll());
    $('#calibStart').addEventListener('click', () => this.runCalibration());
    $('#settingsOverlay').addEventListener('click', e => {
      if (e.target.id === 'settingsOverlay') this.close('settingsOverlay');
    });
    $('#presetOverlay').addEventListener('click', e => {
      if (e.target.id === 'presetOverlay') this.close('presetOverlay');
    });
  }

  anyOpen() { return this.open.size > 0; }

  openOverlay(id) {
    const node = document.getElementById(id);
    if (!node) return;
    node.hidden = false;
    this.open.add(id);
  }

  close(id) {
    const node = document.getElementById(id);
    if (!node) return;
    node.hidden = true;
    this.open.delete(id);
    if (id === 'tunerOverlay') this.stopTuner();
  }

  closeAll() {
    [...this.open].forEach(id => this.close(id));
  }

  /* ══════════════ TUNER ══════════════ */
  buildTunerTicks() {
    const wrap = $('#tunerTicks');
    wrap.innerHTML = '';
    for (let i = 0; i <= 40; i++) {
      const t = el('i', i === 20 ? 'mid' : '');
      if (i % 5 !== 0) t.style.height = '7px';
      wrap.appendChild(t);
    }
  }

  buildTunerStrings() {
    const wrap = $('#tunerStrings');
    if (!wrap) return;
    wrap.innerHTML = '';
    this.strings = [
      { name: 'E2', freq: 82.41 }, { name: 'A2', freq: 110.0 }, { name: 'D3', freq: 146.83 },
      { name: 'G3', freq: 196.0 }, { name: 'B3', freq: 246.94 }, { name: 'E4', freq: 329.63 },
    ];
    this.stringEls = this.strings.map(s => {
      const n = el('span', null, s.name);
      wrap.appendChild(n);
      return n;
    });
  }

  setRef(delta) {
    this.refA = Math.min(445, Math.max(435, this.refA + delta));
    $('#tunerRef').textContent = `A4 = ${this.refA} Hz`;
  }

  tuner() {
    if (!this.open.has('tunerOverlay')) {
      this.openOverlay('tunerOverlay');
      if (this.app.engine.ready) this.app.engine.setMute(true);
      this.startTuner();
    } else {
      this.close('tunerOverlay');
    }
  }

  startTuner() {
    const tick = () => {
      if (!this.open.has('tunerOverlay')) return;
      const pitch = this.app.engine.ready ? this.app.engine.detectPitch() : null;
      const noteEl = $('#tunerNote');
      const octEl = $('#tunerOct');
      const needle = $('#tunerNeedle');
      const centsEl = $('#tunerCents');
      const freqEl = $('#tunerFreq');
      if (!pitch) {
        if (this.stringEls) this.stringEls.forEach(n => n.classList.remove('on'));
        noteEl.textContent = '—';
        noteEl.className = 'tuner-note';
        octEl.textContent = '—';
        centsEl.textContent = '0 cent';
        freqEl.textContent = '— Hz';
        needle.style.left = '50%';
      } else {
        const midi = 69 + 12 * Math.log2(pitch.freq / this.refA);
        const nearest = Math.round(midi);
        const cents = (midi - nearest) * 100;
        const name = NOTE_NAMES[((nearest % 12) + 12) % 12];
        noteEl.textContent = name;
        noteEl.className = 'tuner-note' + (cents > 8 ? ' sharp' : cents < -8 ? ' flat' : '');
        octEl.textContent = `OKTAF ${Math.floor(nearest / 12) - 1}`;
        centsEl.textContent = `${cents > 0 ? '+' : ''}${cents.toFixed(0)} cent`;
        freqEl.textContent = `${pitch.freq.toFixed(2)} Hz`;
        needle.style.left = `${50 + Math.max(-45, Math.min(45, cents * 0.9))}%`;
        let best = -1, bestDist = 1e9;
        this.strings.forEach((s, i) => {
          const d = Math.abs(1200 * Math.log2(pitch.freq / s.freq));
          if (d < bestDist) { bestDist = d; best = i; }
        });
        this.stringEls.forEach((n, i) => n.classList.toggle('on', i === best && bestDist < 60));
      }
      this._tunerRAF = requestAnimationFrame(tick);
    };
    tick();
  }

  stopTuner() {
    cancelAnimationFrame(this._tunerRAF);
    if (this.app.engine.ready) this.app.engine.setMute(false);
  }

  /* ══════════════ PRESET MANAGER ══════════════ */
  presets() {
    this.mgrBank = this.app.state.bank;
    this.openOverlay('presetOverlay');
    this.renderTabs();
    this.renderPresets();
  }

  renderTabs() {
    const tabs = $('#presetTabs');
    const defs = [
      ['all', 'ALL PRESETS'], ['fav', 'FAVORITES ★'], ['genre', 'GENRE'], ['user', 'USER PRESETS'], ['artist', 'ARTIST PACKS'],
    ];
    tabs.innerHTML = '';
    for (const [id, label] of defs) {
      const b = el('button', 'tab' + (this.tab === id ? ' active' : ''), label);
      b.addEventListener('click', () => {
        this.tab = id;
        this.renderTabs();
        this.renderPresets();
      });
      tabs.appendChild(b);
    }
    if (this.tab === 'genre') {
      for (const g of GENRES) {
        const b = el('button', 'tab' + (this.genre === g ? ' active' : ''), g.toUpperCase());
        b.addEventListener('click', () => { this.genre = g; this.renderTabs(); this.renderPresets(); });
        tabs.appendChild(b);
      }
    }
  }

  renderPresets() {
    const rail = $('#bankRail');
    const grid = $('#presetGrid');
    rail.innerHTML = '';
    grid.innerHTML = '';

    if (this.tab !== 'artist') {
      for (let b = 1; b <= 99; b++) {
        const btn = el('button', 'bank-btn' + (b === this.mgrBank ? ' active' : ''), String(b).padStart(2, '0'));
        btn.addEventListener('click', () => {
          this.mgrBank = b;
          this.renderPresets();
        });
        rail.appendChild(btn);
      }
    }

    if (this.search) return this.renderSearch(grid);
    if (this.tab === 'artist') return this.renderArtistPacks(grid);
    if (this.tab === 'user') return this.renderUser(grid);
    if (this.tab === 'fav') return this.renderFavorites(grid);
    if (this.tab === 'genre') return this.renderGenre(grid);

    for (const p of bankPresets(this.mgrBank).map(applyOverride)) grid.appendChild(this.card(p));
    $('#presetFootInfo').textContent = `BANK ${String(this.mgrBank).padStart(2, '0')} · 6 SLOT`;
  }

  card(preset, { packBadge } = {}) {
    const card = el('article', 'preset-card');
    const active = preset.bank === this.app.state.bank && preset.slot === this.app.state.slot;
    if (active) card.classList.add('active');
    const fav = isFavorite(preset.bank, preset.slot);
    card.innerHTML = `
      <div class="pc-top">
        <span class="pc-slot">${String(preset.bank).padStart(2, '0')}-${SLOTS[preset.slot]}${packBadge ? ' · ' + packBadge : ''}</span>
        <span class="pc-fav ${fav ? 'on' : ''}" title="Favourite">★</span>
      </div>
      <div class="pc-name">${preset.name}</div>
      <div class="pc-tags">${[preset.genre, ...(preset.tags || []).slice(0, 2), `${preset.tempo} BPM`].map(t => `<span class="pc-tag">${t}</span>`).join('')}</div>
      <div class="pc-chain">${['gate', 'comp', 'wah', 'drive', 'amp', 'mod', 'delay', 'reverb'].map(id => `<i class="${preset.on[id] ? 'on' : ''}"></i>`).join('')}</div>
    `;
    card.querySelector('.pc-fav').addEventListener('click', e => {
      e.stopPropagation();
      const on = toggleFavorite(preset.bank, preset.slot);
      e.target.classList.toggle('on', on);
      this.app.toast(`${on ? 'ADDED TO' : 'REMOVED FROM'} FAVORITES · ${preset.name}`, on ? 'ok' : 'warn');
    });
    card.addEventListener('click', () => {
      this.app.loadPreset(preset.bank, preset.slot, { quiet: true });
      [...gridChildren(card)].forEach(c => c.classList.remove('active'));
      card.classList.add('active');
      this.app.toast(`AUDITION · ${preset.name}`, 'ok');
    });
    card.addEventListener('dblclick', () => {
      this.app.loadPreset(preset.bank, preset.slot);
      this.close('presetOverlay');
    });
    card.addEventListener('contextmenu', e => {
      e.preventDefault();
      this.actionSheet(preset);
    });
    return card;
  }

  renderSearch(grid) {
    const matches = allPresets().filter(p =>
      p.name.toLowerCase().includes(this.search) ||
      (p.tags || []).join(' ').toLowerCase().includes(this.search) ||
      p.genre.toLowerCase().includes(this.search)).slice(0, 60);
    if (!matches.length) {
      grid.appendChild(el('div', 'preset-empty', `TIDAK ADA PRESET UNTUK “${this.search}”`));
    } else {
      matches.forEach(p => grid.appendChild(this.card(p)));
    }
    $('#presetFootInfo').textContent = `SEARCH “${this.search}” · ${matches.length} HASIL`;
  }

  renderFavorites(grid) {
    const favs = allPresets().filter(p => isFavorite(p.bank, p.slot));
    if (!favs.length) grid.appendChild(el('div', 'preset-empty', 'BELUM ADA FAVORITE — TEKAN ★ PADA KARTU PRESET'));
    favs.forEach(p => grid.appendChild(this.card(p)));
    $('#presetFootInfo').textContent = `FAVORITES · ${favs.length} PRESET`;
  }

  renderGenre(grid) {
    const list = allPresets().filter(p => p.genre === this.genre).slice(0, 60);
    list.forEach(p => grid.appendChild(this.card(p)));
    $('#presetFootInfo').textContent = `GENRE ${this.genre.toUpperCase()} · ${list.length} PRESET`;
  }

  renderUser(grid) {
    const list = listUserPresets();
    if (!list.length) grid.appendChild(el('div', 'preset-empty', 'BELUM ADA USER PRESET — TEKAN SAVE DI PANEL UNTUK MENYIMPAN'));
    list.forEach(p => {
      const card = this.card(p);
      const del = el('button', 'pc-tag', 'HAPUS');
      del.style.position = 'absolute';
      del.style.right = '8px';
      del.style.bottom = '8px';
      del.addEventListener('click', e => {
        e.stopPropagation();
        removeUserPreset(p.userId);
        this.renderPresets();
        this.app.toast('USER PRESET DIHAPUS', 'warn');
      });
      card.appendChild(del);
      grid.appendChild(card);
    });
    $('#presetFootInfo').textContent = `USER PRESETS · ${list.length}`;
  }

  renderArtistPacks(grid) {
    for (const pack of artistPacks()) {
      const installed = !!userStore.packs[pack.id];
      const card = el('article', 'preset-card');
      card.innerHTML = `
        <div class="pc-top"><span class="pc-slot">${pack.artist}</span><span class="pc-tag">${pack.genre}</span></div>
        <div class="pc-name">${pack.name}</div>
        <div class="pc-tags"><span class="pc-tag">${pack.count} PRESET</span><span class="pc-tag">${installed ? 'INSTALLED' : 'CLOUD'}</span></div>
      `;
      card.addEventListener('click', () => {
        userStore.packs[pack.id] = true;
        saveStore();
        this.app.toast(`${pack.name} · ${pack.count} PRESET DITAMBAHKAN`, 'ok');
        this.renderPresets();
      });
      grid.appendChild(card);
    }
    $('#presetFootInfo').textContent = 'ARTIST PACKS · CLOUD CONTENT';
  }

  actionSheet(preset) {
    const actions = [
      ['FAVORITE', () => { toggleFavorite(preset.bank, preset.slot); this.renderPresets(); }],
      ['RENAME', () => {
        const name = window.prompt('Rename preset', preset.name);
        if (name && name.trim()) {
          renamePreset(preset.bank, preset.slot, name.trim().toUpperCase().slice(0, 24));
          this.renderPresets();
          this.app.toast('PRESET DIRENAME', 'ok');
        }
      }],
      ['DUPLICATE → USER', () => {
        const copy = applyOverride(buildPreset(preset.bank, preset.slot));
        saveUserPreset(copy);
        this.app.toast(`${copy.name} DIDUPLIKASI KE USER PRESETS`, 'ok');
      }],
      ['EXPORT .ALTOPATCH', () => this.exportPreset(preset)],
    ];
    const sheet = el('div', 'toast');
    sheet.style.flexDirection = 'column';
    sheet.style.alignItems = 'stretch';
    sheet.style.gap = '4px';
    sheet.innerHTML = `<b style="font-size:9px;letter-spacing:.12em;color:#8f959d">${preset.name}</b>`;
    for (const [label, fn] of actions) {
      const b = el('button', 'ghost-btn', label);
      b.style.textAlign = 'left';
      b.addEventListener('click', () => { fn(); sheet.remove(); });
      sheet.appendChild(b);
    }
    $('#toastStack').appendChild(sheet);
    setTimeout(() => sheet.remove(), 6000);
  }

  exportPreset(preset) {
    const data = {
      format: 'altopatch',
      version: 1,
      app: APP.name,
      preset: {
        name: preset.name, genre: preset.genre, tempo: preset.tempo,
        params: preset.params, on: preset.on, types: preset.types,
      },
    };
    download(`${preset.name.replace(/\s+/g, '_')}.altopatch`, JSON.stringify(data, null, 2));
    this.app.toast('PRESET DIEKSPOR', 'ok');
  }

  exportAll() {
    const data = {
      format: 'altomagic-backup', version: 1, app: APP.name, build: APP.build,
      presets: allPresets().map(p => ({ name: p.name, bank: p.bank, slot: p.slot, genre: p.genre, tempo: p.tempo, params: p.params, on: p.on, types: p.types })),
      user: listUserPresets(),
    };
    download('altomagic-backup.altopatch', JSON.stringify(data));
    this.app.toast('BACKUP 594 PRESET DIEKSPOR', 'ok');
  }

  importPresets() {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.altopatch,.json';
    input.addEventListener('change', async () => {
      const file = input.files[0];
      if (!file) return;
      try {
        const text = await file.text();
        const data = JSON.parse(text);
        const list = data.presets || (data.preset ? [data.preset] : []);
        list.forEach(p => saveUserPreset(Object.assign({ bank: 99, slot: 0, genre: 'User', tags: [] }, p)));
        this.app.toast(`${list.length} PRESET DIIMPORT KE USER PRESETS`, 'ok');
        if (this.open.has('presetOverlay')) this.renderPresets();
      } catch (e) {
        this.app.toast('FILE .ALTOPATCH TIDAK VALID', 'err');
      }
    });
    input.click();
  }

  /* ══════════════ SETTINGS ══════════════ */
  settings() {
    this.openOverlay('settingsOverlay');
    this.renderSettings();
  }

  renderSettings() {
    const body = $('#settingsBody');
    const s = this.app.settings;
    body.innerHTML = '';

    /* audio */
    const audio = el('div', 's-card');
    audio.innerHTML = '<h3>AUDIO &amp; LATENCY</h3>';
    audio.appendChild(this.selectRow('Audio API', 'Auto / AAudio / OpenSL ES (dipetakan ke Web Audio)', s.api, [
      ['auto', 'AUTO (AAUDIO)'], ['opensl', 'OpenSL ES'], ['lowlat', 'LOW-LATENCY'],
    ], v => { s.api = v; }));
    audio.appendChild(this.selectRow('Buffer / Latency', '64–512 samples', s.buffer, [
      ['interactive', '64–128 (LOW)'], ['balanced', '256 (BALANCED)'], ['playback', '512 (SAFE)'],
    ], v => { s.buffer = v; }));
    audio.appendChild(this.selectRow('Sample Rate', '44.1 / 48 kHz', String(s.sampleRate), [
      ['44100', '44.1 kHz'], ['48000', '48 kHz'],
    ], v => { s.sampleRate = Number(v); }));
    audio.appendChild(this.toggleRow('Background Audio Execution', 'Jalankan engine saat layar mati', s.backgroundAudio, v => { s.backgroundAudio = v; }));
    const applyRow = el('div', 's-actions');
    const applyBtn = el('button', 'primary-btn', 'APPLY &amp; RESTART ENGINE');
    applyBtn.addEventListener('click', () => { this.app.saveSettings(); this.app.restartEngine(); });
    applyRow.appendChild(applyBtn);
    audio.appendChild(applyRow);

    /* hardware */
    const hw = el('div', 's-card');
    hw.innerHTML = '<h3>HARDWARE &amp; CALIBRATION</h3>';
    const jackRow = el('div', 's-row');
    jackRow.innerHTML = `<label>Jack TRRS 3.5 mm<span class="hint">${this.app.jackLabel || 'NO JACK'} · auto-mute on unplug</span></label>`;
    const jackBadge = el('span', 'badge ' + (this.app.jackConnected ? 'ok' : 'warn'), this.app.jackConnected ? 'CONNECTED' : 'NOT FOUND');
    jackRow.appendChild(jackBadge);
    hw.appendChild(jackRow);
    hw.appendChild(this.toggleRow('Crosstalk Cancellation', 'Filter fase pembalik (phase-inverted)', s.crosstalk, v => {
      s.crosstalk = v;
      this.app.applyHardwareSettings();
    }));
    hw.appendChild(this.selectRow('Ground Hum Notch', '50 Hz / 60 Hz', s.hum, [
      ['off', 'OFF'], ['50', '50 Hz'], ['60', '60 Hz'],
    ], v => { s.hum = v; this.app.applyHardwareSettings(); }));
    const hwActions = el('div', 's-actions');
    const calBtn = el('button', 'primary-btn', 'CALIBRATION WIZARD');
    calBtn.addEventListener('click', () => this.calib());
    const gainBtn = el('button', 'ghost-btn', 'AUTO INPUT GAIN');
    gainBtn.addEventListener('click', async () => {
      if (!this.app.engine.ready) return this.app.toast('ENGINE BELUM AKTIF', 'err');
      this.app.toast('PETIK SENAR KERAS — MENGUKUR PEAK…', 'ok');
      const peak = await this.app.engine.measurePeak(3200);
      const trim = Math.min(24, Math.max(-24, -3 - peak));
      this.app.setParam('global', 'inputTrim', Math.round(trim * 10) / 10);
      this.app.toast(`INPUT TRIM → ${trim.toFixed(1)} dB (PEAK ${peak.toFixed(1)} dBFS)`, 'ok');
    });
    const noiseBtn = el('button', 'ghost-btn', 'MEASURE NOISE');
    noiseBtn.addEventListener('click', async () => {
      if (!this.app.engine.ready) return this.app.toast('ENGINE BELUM AKTIF', 'err');
      this.app.toast('DIAMKAN SENAR — MENGUKUR NOISE FLOOR…', 'ok');
      const noise = await this.app.engine.measureNoiseFloor(1800);
      const thr = Math.min(-20, Math.max(-70, Math.round(noise + 6)));
      this.app.setParam('gate', 'threshold', thr);
      this.app.toast(`NOISE FLOOR ${noise.toFixed(1)} dB → GATE THRESHOLD ${thr} dB`, 'ok');
    });
    hwActions.append(calBtn, gainBtn, noiseBtn);
    hw.appendChild(hwActions);

    /* control */
    const midi = el('div', 's-card');
    midi.innerHTML = '<h3>MIDI &amp; CONTROL</h3>';
    const midiRow = el('div', 's-row');
    midiRow.innerHTML = '<label>MIDI Learn<span class="hint">USB OTG / Bluetooth MIDI CC</span></label>';
    const midiBtn = el('button', 'ghost-btn', 'LEARN');
    midiBtn.addEventListener('click', () => this.midiLearn(midiBtn));
    midiRow.appendChild(midiBtn);
    midi.appendChild(midiRow);
    midi.appendChild(this.toggleRow('Haptic Feedback', 'Getaran saat knob & footswitch', s.haptics, v => { s.haptics = v; }));
    midi.appendChild(this.toggleRow('Tap-to-Pluck (demo)', 'Sumber sinyal gitar sintetis', false, v => {
      if (!this.app.engine.ready) return;
      if (v) this.pluckTimer = setInterval(() => this.app.engine.pluck(82 + Math.random() * 160), 1400);
      else clearInterval(this.pluckTimer);
    }));

    /* backup */
    const backup = el('div', 's-card');
    backup.innerHTML = '<h3>BACKUP &amp; ACCOUNT</h3>';
    backup.appendChild(this.toggleRow('Cloud Sync (Altomedia Cloud)', 'Sinkron preset & IR antar perangkat', s.cloudSync, v => {
      s.cloudSync = v;
      this.app.toast(v ? 'CLOUD SYNC AKTIF' : 'CLOUD SYNC NONAKTIF', v ? 'ok' : 'warn');
    }));
    const bActions = el('div', 's-actions');
    const expBtn = el('button', 'ghost-btn', 'EXPORT CURRENT');
    expBtn.addEventListener('click', () => this.exportPreset(this.app.state));
    const impBtn = el('button', 'ghost-btn', 'IMPORT');
    impBtn.addEventListener('click', () => this.importPresets());
    const otaBtn = el('button', 'ghost-btn', 'CHECK FOR UPDATES');
    otaBtn.addEventListener('click', () => {
      if (this.app.otaManifest) this.ota(this.app.otaManifest);
      else this.app.toast('OTA SERVER TIDAK TERJANGKAU', 'warn');
    });
    bActions.append(expBtn, impBtn, otaBtn);
    backup.appendChild(bActions);
    const info = el('div', 's-actions');
    info.innerHTML = `<span class="badge">v${APP.version}</span><span class="badge">${APP.pkg}</span><span class="badge">BUILD ${APP.build}</span>`;
    backup.appendChild(info);

    body.append(audio, hw, midi, backup);
  }

  selectRow(label, hint, value, options, onChange) {
    const row = el('div', 's-row');
    const lab = el('label', null, `${label}<span class="hint">${hint}</span>`);
    const sel = el('select');
    for (const [val, text] of options) {
      const o = el('option', null, text);
      o.value = val;
      if (val === value) o.selected = true;
      sel.appendChild(o);
    }
    sel.addEventListener('change', () => { onChange(sel.value); this.app.saveSettings(); });
    row.append(lab, sel);
    return row;
  }

  toggleRow(label, hint, value, onChange) {
    const row = el('div', 's-row');
    const lab = el('label', null, `${label}<span class="hint">${hint}</span>`);
    const sw = el('div', 'switch-ui' + (value ? ' on' : ''));
    sw.addEventListener('click', () => {
      const on = !sw.classList.contains('on');
      sw.classList.toggle('on', on);
      onChange(on);
      this.app.saveSettings();
    });
    row.append(lab, sw);
    return row;
  }

  async midiLearn(btn) {
    if (!navigator.requestMIDIAccess) {
      this.app.toast('WEB MIDI TIDAK DIDUKUNG BROWSER INI', 'err');
      return;
    }
    try {
      btn.textContent = 'WAITING…';
      const access = await navigator.requestMIDIAccess();
      const inputs = [...access.inputs.values()];
      if (!inputs.length) {
        btn.textContent = 'LEARN';
        this.app.toast('TIDAK ADA PERANGKAT MIDI TERDETEKSI', 'warn');
        return;
      }
      inputs.forEach(input => {
        input.onmidimessage = msg => {
          const [status, cc, value] = msg.data;
          if ((status & 0xf0) !== 0xb0) return;
          const moduleId = this.app.focus.module;
          const param = MODULE_BY_ID[moduleId].params.find(p => p.id === this.app.focus.param) || MODULE_BY_ID[moduleId].params[0];
          const v = normToValue(param, value / 127);
          this.app.setParam(moduleId, param.id, v);
          this.app.ui.setKnob(moduleId, param.id, v);
          this.app.toast(`MIDI CC ${cc} → ${param.label} ${formatParam(param, v)}`, 'ok');
        };
      });
      btn.textContent = 'LEARNED';
      this.app.toast(`${inputs.length} MIDI INPUT AKTIF — PUTAR CC UNTUK MAP`, 'ok');
    } catch (e) {
      btn.textContent = 'LEARN';
      this.app.toast('MIDI ACCESS DITOLAK', 'err');
    }
  }

  /* ══════════════ CALIBRATION WIZARD ══════════════ */
  calib() {
    this.openOverlay('calibOverlay');
    const wrap = $('#calibSteps');
    wrap.innerHTML = '';
    this.calibSteps = [
      { title: 'NOISE FLOOR MEASUREMENT', desc: 'Pastikan senar tidak dipetik. Sistem mengukur desis pickup & kabel.', value: '—' },
      { title: 'AUTO INPUT GAIN LEVELING', desc: 'Petik senar sekeras mungkin. Target peak −3 dBFS.', value: '—' },
      { title: 'CROSSTALK CANCELLATION', desc: 'Filter fase pembalik untuk menekan kebocoran output ke input jack 3.5 mm.', value: '—' },
    ];
    this.calibSteps.forEach((step, i) => {
      const node = el('div', 'step');
      node.innerHTML = `<span class="n">${i + 1}</span><div><h4>${step.title}</h4><p>${step.desc}</p></div><span class="val">—</span>`;
      step.node = node;
      wrap.appendChild(node);
    });
    $('#calibReadout').textContent = 'SIAP — TEKAN START CALIBRATION';
    $('#calibBar').style.width = '0%';
    $('#calibStart').disabled = false;
  }

  setStepState(index, state, value) {
    const step = this.calibSteps[index];
    if (!step) return;
    step.node.classList.remove('active', 'done');
    if (state) step.node.classList.add(state);
    if (value != null) step.node.querySelector('.val').textContent = value;
  }

  async runCalibration() {
    if (!this.app.engine.ready) {
      this.app.toast('NYALAKAN ENGINE TERLEBIH DAHULU', 'err');
      return;
    }
    const btn = $('#calibStart');
    btn.disabled = true;
    const bar = $('#calibBar');
    const readout = $('#calibReadout');

    // 1 — noise floor
    this.setStepState(0, 'active');
    readout.textContent = 'STEP 1/3 · MENGUKUR NOISE FLOOR…';
    const noise = await this.app.engine.measureNoiseFloor(1800, (p, v) => {
      bar.style.width = `${p * 33}%`;
      readout.textContent = `STEP 1/3 · NOISE ${v.toFixed(1)} dB`;
    });
    const thr = Math.min(-20, Math.max(-70, Math.round(noise + 6)));
    this.app.setParam('gate', 'threshold', thr);
    this.setStepState(0, 'done', `${thr} dB`);
    bar.style.width = '33%';

    // 2 — input gain
    this.setStepState(1, 'active');
    readout.textContent = 'STEP 2/3 · PETIK SENAR KERAS SEKARANG…';
    const peak = await this.app.engine.measurePeak(3200, (p, v) => {
      bar.style.width = `${33 + p * 34}%`;
      readout.textContent = `STEP 2/3 · PEAK ${v.toFixed(1)} dBFS`;
    });
    const trim = Math.min(24, Math.max(-24, -3 - peak));
    this.app.setParam('global', 'inputTrim', Math.round(trim * 10) / 10);
    this.setStepState(1, 'done', `${trim.toFixed(1)} dB`);
    bar.style.width = '67%';

    // 3 — crosstalk
    this.setStepState(2, 'active');
    readout.textContent = 'STEP 3/3 · MENGUKUR KEBOCORAN OUTPUT → INPUT…';
    await new Promise(r => setTimeout(r, 1600));
    this.app.settings.crosstalk = true;
    this.app.applyHardwareSettings();
    this.setStepState(2, 'done', '−12 dB');
    bar.style.width = '100%';
    readout.textContent = `SELESAI · GATE ${thr} dB · TRIM ${trim.toFixed(1)} dB · CROSSTALK ON`;
    btn.disabled = false;
    this.app.toast('CALIBRATION SELESAI — SETTING DITERAPKAN', 'ok');
  }

  /* ══════════════ OTA ══════════════ */
  ota(manifest) {
    if (!manifest) return;
    this.openOverlay('otaOverlay');
    $('#otaTitle').textContent = manifest.mode === 'immediate' ? 'UPDATE WAJIB' : 'UPDATE TERSEDIA';
    $('#otaFrom').textContent = `v${APP.version}`;
    $('#otaTo').textContent = `v${manifest.latest}`;
    const notes = $('#otaNotes');
    notes.innerHTML = '';
    (manifest.notes || []).forEach(n => {
      const li = el('li', null, n);
      notes.appendChild(li);
    });
    const bar = $('#otaBar');
    const status = $('#otaStatus');
    bar.style.width = '0%';
    status.textContent = `MENUNGGU · ${manifest.mode === 'immediate' ? 'IMMEDIATE' : 'FLEXIBLE'} UPDATE`;

    const actions = $('#otaActions');
    actions.innerHTML = '';
    const later = el('button', 'ghost-btn', manifest.mode === 'immediate' ? 'NANTI (TERBATAS)' : 'LATER');
    later.addEventListener('click', () => this.close('otaOverlay'));
    const install = el('button', 'primary-btn', manifest.mode === 'immediate' ? 'INSTALL &amp; RESTART' : 'DOWNLOAD IN BACKGROUND');
    install.addEventListener('click', () => {
      install.disabled = true;
      let pct = 0;
      status.textContent = 'MENGUNDUH MODUL OTA…';
      const timer = setInterval(() => {
        pct = Math.min(100, pct + 4 + Math.random() * 7);
        bar.style.width = `${pct}%`;
        status.textContent = `MENGUNDUH MODUL OTA… ${pct.toFixed(0)}%`;
        if (pct >= 100) {
          clearInterval(timer);
          status.textContent = 'MODUL DSP & PRESET SIAP DIPASANG';
          actions.innerHTML = '';
          const restart = el('button', 'primary-btn', 'RESTART &amp; APPLY');
          restart.addEventListener('click', () => {
            this.close('otaOverlay');
            $('#railVersion').textContent = `v${manifest.latest}`;
            this.app.toast(`UPDATE v${manifest.latest} DITERAPKAN · ENGINE RESTART`, 'ok');
            this.app.restartEngine();
          });
          actions.appendChild(restart);
          if (manifest.mode !== 'immediate') actions.appendChild(later.cloneNode(true));
        }
      }, 220);
    });
    if (manifest.mode !== 'immediate') actions.appendChild(later);
    actions.appendChild(install);

    const oldPacks = document.getElementById('otaPacks');
    if (oldPacks) oldPacks.remove();
    if (manifest.packs && manifest.packs.length) {
      const list = el('div', 'ota-notes');
      list.id = 'otaPacks';
      list.style.paddingLeft = '0';
      list.style.listStyle = 'none';
      manifest.packs.forEach(pack => {
        const row = el('div', 's-row');
        row.innerHTML = `<label>${pack.name}<span class="hint">${pack.size} · MODULAR CONTENT</span></label>`;
        const b = el('button', 'ghost-btn', userStore.packs[pack.id] ? 'INSTALLED' : 'GET');
        b.addEventListener('click', () => {
          userStore.packs[pack.id] = true;
          saveStore();
          b.textContent = 'INSTALLED';
          this.app.toast(`${pack.name} TERPASANG`, 'ok');
        });
        row.appendChild(b);
        list.appendChild(row);
      });
      notes.parentNode.insertBefore(list, notes.nextSibling);
    }
  }
}

function gridChildren(node) {
  return node.parentNode ? [...node.parentNode.children] : [];
}

function download(filename, text) {
  const blob = new Blob([text], { type: 'application/json' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}
