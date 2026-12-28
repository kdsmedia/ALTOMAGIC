/* ALTOMAGIC — real-time audio engine
   Chain: INPUT ▸ TRIM ▸ HUM NOTCH ▸ GATE ▸ COMP ▸ WAH ▸ DRIVE ▸ AMP
          ▸ MOD ▸ DELAY ▸ REVERB ▸ BLEND ▸ LIMITER ▸ OUT                     */

import { MODULE_BY_ID } from './config.js';

const ramp = (param, value, t = 0.03) => {
  try {
    param.cancelScheduledValues(0);
    param.setTargetAtTime(value, 0, Math.max(0.005, t / 3));
  } catch (e) { param.value = value; }
};

export class AudioEngine {
  constructor() {
    this.ctx = null;
    this.ready = false;
    this.worklets = false;
    this.gr = 0;
    this.gateOpen = false;
    this.state = null;
    this.sourceKind = 'none';
    this.muted = false;
    this.reverbTimer = 0;
    this.micStream = null;
    this.demoBuffer = null;
    this.settings = { sampleRate: 48000, buffer: 'interactive', backgroundAudio: false };
    this.measure = { peak: -120, noise: -120 };
  }

  /* ───────────────────────── lifecycle ───────────────────────── */
  async start({ sampleRate = 48000, latencyHint = 'interactive', mic = true, state = null } = {}) {
    await this.stop();
    this.state = state;
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) throw new Error('Web Audio API tidak tersedia pada perangkat ini');
    this.ctx = new AC({ sampleRate, latencyHint });
    if (this.ctx.state === 'suspended') await this.ctx.resume();

    this.buildGraph();
    try {
      await this.ctx.audioWorklet.addModule('js/dsp-worklets.js');
      this.worklets = true;
    } catch (e) {
      console.warn('AudioWorklet unavailable, falling back to native nodes', e);
      this.worklets = false;
    }
    this.buildChain();
    if (state) this.applyState(state);

    let micOk = false;
    if (mic) micOk = await this.connectMic();
    if (!micOk) this.connectDemo();
    this.ready = true;
    this.setMute(false);
    return { mic: micOk, sampleRate: this.ctx.sampleRate };
  }

  async stop() {
    this.ready = false;
    if (this.micStream) {
      this.micStream.getTracks().forEach(t => t.stop());
      this.micStream = null;
    }
    if (this.ctx) {
      try { await this.ctx.close(); } catch (e) { /* already closed */ }
    }
    this.ctx = null;
    this.nodes = null;
    this.chain = null;
  }

  /* ───────────────────────── graph ───────────────────────── */
  buildGraph() {
    const ctx = this.ctx;
    const g = (v = 1) => { const n = ctx.createGain(); n.gain.value = v; return n; };
    this.nodes = {
      inputBus: g(1),
      trim: g(1),
      notch: ctx.createBiquadFilter(),
      masterMix: g(1),
      dryBlend: g(0),
      wetBlend: g(1),
      master: g(0.72),
      mute: g(1),
      phone: g(1),
      limiter: ctx.createDynamicsCompressor(),
      analyserIn: ctx.createAnalyser(),
      analyserOut: ctx.createAnalyser(),
      ctDelay: ctx.createDelay(0.2),
      ctGain: g(0),
    };
    const n = this.nodes;
    n.notch.type = 'notch';
    n.notch.frequency.value = 50;
    n.notch.Q.value = 9;
    n.limiter.threshold.value = -1.5;
    n.limiter.knee.value = 0;
    n.limiter.ratio.value = 20;
    n.limiter.attack.value = 0.002;
    n.limiter.release.value = 0.12;
    n.analyserIn.fftSize = 2048;
    n.analyserIn.smoothingTimeConstant = 0.2;
    n.analyserOut.fftSize = 2048;
    n.analyserOut.smoothingTimeConstant = 0.35;
    n.ctDelay.delayTime.value = 0.0005;

    n.inputBus.connect(n.trim);
    n.trim.connect(n.notch);
    n.notch.connect(n.analyserIn);

    // global parallel blend (MIX / BLEND)
    n.trim.connect(n.dryBlend).connect(n.masterMix);
    n.masterMix.connect(n.master).connect(n.mute).connect(n.limiter);
    n.limiter.connect(n.analyserOut);
    n.analyserOut.connect(n.phone).connect(ctx.destination);

    // crosstalk cancellation: phase-inverted output leakage into input bus
    n.limiter.connect(n.ctDelay).connect(n.ctGain).connect(n.inputBus);
  }

  buildChain() {
    const ctx = this.ctx;
    const n = this.nodes;
    const g = (v = 1) => { const x = ctx.createGain(); x.gain.value = v; return x; };
    const filt = (type, f, q = 0.7) => {
      const b = ctx.createBiquadFilter(); b.type = type; b.frequency.value = f; b.Q.value = q; return b;
    };

    const chain = {};
    chain.gate = this.makeModule('gate');
    chain.comp = this.makeModule('comp');
    chain.wah = this.makeModule('wah');
    chain.drive = this.makeModule('drive');
    chain.amp = this.makeModule('amp');
    chain.mod = this.makeModule('mod');
    chain.delay = this.makeModule('delay');
    chain.reverb = this.makeModule('reverb');

    if (this.worklets) {
      chain.gate.node = new AudioWorkletNode(ctx, 'altomagic-gate');
      chain.comp.node = new AudioWorkletNode(ctx, 'altomagic-comp');
      chain.comp.node.port.onmessage = e => { this.gr = e.data; };
      chain.wah.node = new AudioWorkletNode(ctx, 'altomagic-wah');
      chain.drive.node = new AudioWorkletNode(ctx, 'altomagic-drive');
      chain.amp.node = new AudioWorkletNode(ctx, 'altomagic-amp');
    } else {
      // native fallbacks
      const comp = ctx.createDynamicsCompressor();
      comp.threshold.value = -24; comp.ratio.value = 4; comp.attack.value = 0.01; comp.release.value = 0.2;
      chain.gate.node = g(1);
      chain.comp.node = comp;
      chain.wah.node = filt('bandpass', 600, 4);
      chain.drive.node = ctx.createWaveShaper();
      chain.drive.node.curve = this.makeCurve(60);
      chain.drive.node.oversample = '4x';
      chain.amp.node = g(1);
    }

    // drive tone stack
    chain.drive.tone = [filt('lowshelf', 120), filt('peaking', 700, 1), filt('highshelf', 3200), filt('highshelf', 4500)];
    chain.drive.tone[1].gain.value = 0;
    chain.drive.volume = g(0.9);
    chain.drive.node.connect(chain.drive.tone[0]);
    chain.drive.tone.reduce((a, b) => a.connect(b));
    chain.drive.tone[3].connect(chain.drive.volume);
    chain.drive.wetIn = chain.drive.node;
    chain.drive.wetOut = chain.drive.volume;

    // amp tone stack
    chain.amp.tone = [filt('lowshelf', 100), filt('peaking', 800, 1), filt('highshelf', 3000)];
    chain.amp.tone[1].gain.value = 0;
    chain.amp.volume = g(0.85);
    chain.amp.node.connect(chain.amp.tone[0]);
    chain.amp.tone.reduce((a, b) => a.connect(b));
    chain.amp.tone[2].connect(chain.amp.volume);
    chain.amp.wetIn = chain.amp.node;
    chain.amp.wetOut = chain.amp.volume;

    chain.gate.wetIn = chain.gate.node;
    chain.gate.wetOut = chain.gate.node;
    chain.comp.wetIn = chain.comp.node;
    chain.comp.wetOut = chain.comp.node;
    chain.wah.wetIn = chain.wah.node;
    chain.wah.wetOut = chain.wah.node;

    // modulation — rebuilt on type change
    chain.mod.wetIn = g(1);
    chain.mod.wetOut = g(1);
    chain.mod.mixDry = g(1);
    chain.mod.mixWet = g(0.45);
    chain.mod.wetIn.connect(chain.mod.mixDry).connect(chain.mod.wetOut);
    chain.mod.mixWet.connect(chain.mod.wetOut);
    chain.mod.inner = null;

    // delay
    chain.delay.delay = ctx.createDelay(3);
    chain.delay.delay.delayTime.value = 0.38;
    chain.delay.input = g(1);
    chain.delay.send = g(1);
    chain.delay.fb = g(0.38);
    chain.delay.tone = filt('lowpass', 5200, 0.8);
    chain.delay.color = ctx.createWaveShaper();
    chain.delay.color.curve = this.makeCurve(2.2);
    chain.delay.color.oversample = '2x';
    chain.delay.mixDry = g(1);
    chain.delay.mixWet = g(0.32);
    chain.delay.lfo = ctx.createOscillator();
    chain.delay.lfo.frequency.value = 0.35;
    chain.delay.lfoGain = g(0.0008);
    chain.delay.lfo.connect(chain.delay.lfoGain).connect(chain.delay.delay.delayTime);
    chain.delay.lfo.start();
    chain.delay.input.connect(chain.delay.send).connect(chain.delay.delay);
    chain.delay.delay.connect(chain.delay.tone);
    chain.delay.tone.connect(chain.delay.color);
    chain.delay.color.connect(chain.delay.fb).connect(chain.delay.delay);
    chain.delay.color.connect(chain.delay.mixWet);
    chain.delay.wetIn = chain.delay.input;
    chain.delay.wetOut = chain.delay.mixWet;
    chain.delay.dryOut = chain.delay.mixDry;
    chain.delay.input.connect(chain.delay.mixDry);

    // reverb
    chain.reverb.predelay = ctx.createDelay(0.5);
    chain.reverb.predelay.delayTime.value = 0.024;
    chain.reverb.tone = filt('lowpass', 7000, 0.6);
    chain.reverb.convolver = ctx.createConvolver();
    chain.reverb.convolver.normalize = true;
    chain.reverb.mixDry = g(1);
    chain.reverb.mixWet = g(0.28);
    chain.reverb.wetIn = chain.reverb.predelay;
    chain.reverb.wetOut = chain.reverb.mixWet;
    chain.reverb.dryOut = chain.reverb.mixDry;
    chain.reverb.predelay.connect(chain.reverb.tone).connect(chain.reverb.convolver).connect(chain.reverb.mixWet);
    chain.reverb.predelay.connect(chain.reverb.mixDry);

    // wire chain
    n.trim.connect(chain.gate.input);
    const order = ['gate', 'comp', 'wah', 'drive', 'amp', 'mod', 'delay', 'reverb'];
    for (let i = 0; i < order.length - 1; i++) {
      chain[order[i]].output.connect(chain[order[i + 1]].input);
    }
    chain.reverb.output.connect(n.wetBlend).connect(n.masterMix);

    this.chain = chain;
    this.wireModules();
    this.makeIR(2.6, 0);
    this.buildMod(0);
  }

  makeModule(id) {
    const ctx = this.ctx;
    const input = ctx.createGain();
    const output = ctx.createGain();
    const dry = ctx.createGain();
    const wet = ctx.createGain();
    dry.gain.value = 0;
    wet.gain.value = 1;
    input.connect(dry).connect(output);
    const mod = { id, input, output, dry, wet, enabled: true };
    // wetIn / wetOut are patched by the caller
    Object.defineProperty(mod, 'wire', {
      value() {
        input.connect(mod.wetIn);
        mod.wetOut.connect(wet).connect(output);
        if (mod.dryOut) mod.dryOut.connect(output);
      },
    });
    return mod;
  }

  makeCurve(k) {
    const n = 2048;
    const curve = new Float32Array(n);
    for (let i = 0; i < n; i++) {
      const x = (i / (n - 1)) * 2 - 1;
      curve[i] = Math.tanh(x * k) / Math.tanh(k);
    }
    return curve;
  }

  wireModules() {
    ['gate', 'comp', 'wah', 'drive', 'amp', 'mod', 'delay', 'reverb'].forEach(id => this.chain[id].wire());
  }

  /* ───────────────────────── sources ───────────────────────── */
  async connectMic() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) return false;
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: false, noiseSuppression: false, autoGainControl: false,
          channelCount: 1, latency: 0,
        },
        video: false,
      });
      this.micStream = stream;
      this.source = this.ctx.createMediaStreamSource(stream);
      this.source.connect(this.nodes.inputBus);
      this.sourceKind = 'mic';
      stream.getAudioTracks().forEach(track => {
        track.onended = () => {
          this.setMute(true);
          this.onJackEvent && this.onJackEvent('unplugged');
        };
      });
      return true;
    } catch (e) {
      console.warn('Mic unavailable:', e.message);
      return false;
    }
  }

  connectDemo() {
    // synthesised plucked-string source so the DSP chain stays demo-able without a jack
    const ctx = this.ctx;
    this.demoGain = ctx.createGain();
    this.demoGain.gain.value = 0.9;
    this.demoGain.connect(this.nodes.inputBus);
    this.sourceKind = 'demo';
  }

  pluck(freq = 110) {
    if (!this.ctx || this.sourceKind !== 'demo') return;
    const ctx = this.ctx;
    const sr = ctx.sampleRate;
    const len = Math.floor(sr * 2.4);
    const buf = ctx.createBuffer(1, len, sr);
    const d = buf.getChannelData(0);
    const period = Math.max(2, Math.round(sr / freq));
    const ring = new Float32Array(period);
    for (let i = 0; i < period; i++) ring[i] = Math.random() * 2 - 1;
    let idx = 0;
    const decay = 0.996 - Math.min(0.006, freq / 90000);
    for (let i = 0; i < len; i++) {
      const cur = ring[idx];
      const next = ring[(idx + 1) % period];
      ring[idx] = (cur + next) * 0.5 * decay;
      d[i] = cur * 0.8;
      idx = (idx + 1) % period;
    }
    const src = ctx.createBufferSource();
    src.buffer = buf;
    src.connect(this.demoGain);
    src.start();
  }

  /* ───────────────────────── params ───────────────────────── */
  applyState(state) {
    this.state = state;
    for (const id of Object.keys(state.params)) {
      if (!MODULE_BY_ID[id]) continue;
      for (const [pid, value] of Object.entries(state.params[id])) this.setParam(id, pid, value);
    }
    for (const id of Object.keys(state.on)) this.setEnabled(id, state.on[id], true);
    for (const id of Object.keys(state.types)) this.setType(id, state.types[id], true);
    this.setTempo(state.tempo || 120, true);
  }

  setParam(moduleId, paramId, value) {
    if (!this.chain) return;
    const c = this.chain[moduleId];
    const n = this.nodes;
    const v = Number(value);
    const p = (name) => (c && c.node && c.node.parameters ? c.node.parameters.get(name) : null);
    const set = (name, val) => { const param = p(name); if (param) param.setValueAtTime(val, this.ctx.currentTime); };

    switch (moduleId + '.' + paramId) {
      case 'gate.threshold': set('threshold', v); break;
      case 'gate.decay': set('decay', v / 1000); break;
      case 'gate.sens': set('sens', 0.2 + v / 100 * 2.4); break;

      case 'comp.threshold': if (p('threshold')) set('threshold', v); else c.node.threshold.value = v; break;
      case 'comp.ratio': if (p('ratio')) set('ratio', v); else c.node.ratio.value = v; break;
      case 'comp.attack': if (p('attack')) set('attack', v / 1000); else c.node.attack.value = v / 1000; break;
      case 'comp.release': if (p('release')) set('release', v / 1000); else c.node.release.value = v / 1000; break;
      case 'comp.level': set('makeup', 0.35 + v / 100 * 1.9); break;

      case 'wah.sens': set('sens', 0.2 + v / 100 * 5); break;
      case 'wah.attack': set('attack', v / 1000); break;
      case 'wah.decay': set('decay', v / 1000); break;
      case 'wah.freq': set('freq', v); break;
      case 'wah.reso': set('reso', v); break;

      case 'drive.gain': set('gain', v / 100); break;
      case 'drive.volume': if (p('volume')) set('volume', v / 100); else ramp(c.volume.gain, v / 100); break;
      case 'drive.bass': ramp(c.tone[0].gain, (v - 50) / 50 * 13); break;
      case 'drive.middle': ramp(c.tone[1].gain, (v - 50) / 50 * 11); break;
      case 'drive.treble': ramp(c.tone[2].gain, (v - 50) / 50 * 13); break;
      case 'drive.presence': ramp(c.tone[3].gain, (v - 50) / 50 * 10); break;

      case 'amp.drive': set('drive', v / 100); break;
      case 'amp.master': if (p('master')) set('master', v / 100); else ramp(c.volume.gain, v / 100); break;
      case 'amp.sag': set('sag', v / 100); break;
      case 'amp.bias': set('bias', v / 100); break;
      case 'amp.bass': ramp(c.tone[0].gain, (v - 50) / 50 * 14); break;
      case 'amp.mid': ramp(c.tone[1].gain, (v - 50) / 50 * 12); break;
      case 'amp.treble': ramp(c.tone[2].gain, (v - 50) / 50 * 14); break;

      case 'mod.speed': if (c.lfo) c.lfo.frequency.value = v; break;
      case 'mod.depth': if (c.depthGain) ramp(c.depthGain.gain, c.depthScale * v / 100); break;
      case 'mod.width': if (c.widthGain) ramp(c.widthGain.gain, -c.depthScale * (v / 100) * (this.state?.params?.mod?.depth ?? 55) / 100); break;
      case 'mod.regen': if (c.fb) ramp(c.fb.gain, v / 100 * 0.8); break;
      case 'mod.mix': ramp(c.mixWet.gain, v / 100); ramp(c.mixDry.gain, 1 - v / 200); break;

      case 'delay.time': ramp(c.delay.delayTime, v / 1000, 0.08); break;
      case 'delay.feedback': ramp(c.fb.gain, Math.min(0.95, v / 100 * 0.95)); break;
      case 'delay.tone': ramp(c.tone.frequency, 700 + v / 100 * 9000); break;
      case 'delay.modulation': ramp(c.lfoGain.gain, v / 100 * 0.0035); break;
      case 'delay.mix': ramp(c.mixWet.gain, v / 100); ramp(c.mixDry.gain, 1 - v / 200); break;

      case 'reverb.decay': this.scheduleIR(v, this.state?.types?.reverb || 0); break;
      case 'reverb.predelay': ramp(c.predelay.delayTime, v / 1000); break;
      case 'reverb.tone': ramp(c.tone.frequency, 900 + v / 100 * 11000); break;
      case 'reverb.mix': ramp(c.mixWet.gain, v / 100); ramp(c.mixDry.gain, 1 - v / 200); break;

      case 'global.inputTrim': ramp(n.trim.gain, Math.pow(10, v / 20)); break;
      case 'global.masterVol': ramp(n.master.gain, v / 100); break;
      case 'global.mixBlend': {
        const t = v / 100;
        ramp(n.wetBlend.gain, t);
        ramp(n.dryBlend.gain, 1 - t);
        break;
      }
      case 'global.phoneVol': ramp(n.phone.gain, v / 100); break;
      case 'global.sendReturn': if (this.chain.delay) ramp(this.chain.delay.send.gain, 0.4 + v / 100 * 0.8); break;
      default: break;
    }
  }

  setEnabled(moduleId, on, instant = false) {
    if (!this.chain || !this.chain[moduleId]) return;
    const m = this.chain[moduleId];
    m.enabled = !!on;
    const t = instant ? 0.01 : (moduleId === 'delay' || moduleId === 'reverb') ? 1.4 : 0.04;
    ramp(m.dry.gain, on ? 0 : 1, t);
    ramp(m.wet.gain, on ? 1 : 0, t);
  }

  setType(moduleId, index, silent = false) {
    if (!this.chain || !this.chain[moduleId]) return;
    const m = this.chain[moduleId];
    if (moduleId === 'drive' || moduleId === 'amp') {
      const p = m.node.parameters && m.node.parameters.get('type');
      if (p) p.value = index;
    } else if (moduleId === 'mod') {
      this.buildMod(index);
    } else if (moduleId === 'delay') {
      const tone = [7200, 4200, 2600][index] || 7200;
      const drive = [1.0, 1.6, 2.4][index] || 1;
      ramp(this.chain.delay.tone.frequency, tone);
      this.chain.delay.color.curve = this.makeCurve(drive);
      ramp(this.chain.delay.lfoGain.gain, (index === 0 ? 0.0004 : 0.0028) + (this.state?.params?.delay?.modulation || 0) / 100 * 0.002);
    } else if (moduleId === 'reverb') {
      this.scheduleIR(this.state?.params?.reverb?.decay ?? 2.6, index, true);
    }
    if (!silent) this.state && (this.state.types[moduleId] = index);
  }

  setTempo(bpm, silent = false) {
    this.tempo = bpm;
    if (!this.chain) return;
    const beat = 60 / bpm;
    if (!silent) {
      const timeMs = Math.min(1500, Math.max(20, beat * 1000 * 0.75));
      this.state && (this.state.params.delay.time = timeMs);
      ramp(this.chain.delay.delay.delayTime, timeMs / 1000, 0.15);
    }
  }

  setMute(muted) {
    this.muted = muted;
    if (this.nodes) ramp(this.nodes.mute.gain, muted ? 0 : 1, muted ? 0.006 : 0.03);
  }

  /* ───────────────────────── modulation builder ───────────────────────── */
  buildMod(type) {
    const ctx = this.ctx;
    const c = this.chain.mod;
    if (!ctx || !c) return;
    if (c.inner && this._modType === type) return;
    this._modType = type;
    if (c.inner) {
      try {
        c.inner.nodes.forEach(nd => { try { nd.disconnect(); } catch (e) { /* detached */ } });
        c.inner.lfo.stop();
      } catch (e) { /* already stopped */ }
    }
    const wetIn = c.wetIn;
    const wetOut = c.mixWet;
    try { wetIn.disconnect(); } catch (e) { /* no outgoing edges yet */ }
    wetIn.connect(c.mixDry);
    const lfo = ctx.createOscillator();
    lfo.type = type === 3 ? 'sine' : 'sine';
    lfo.frequency.value = this.state?.params?.mod?.speed ?? 0.8;
    const depthGain = ctx.createGain();
    const widthGain = ctx.createGain();
    const fb = ctx.createGain();
    const nodes = [lfo, depthGain, widthGain, fb];
    lfo.start();

    if (type === 2) {
      // phaser — 4 modulated all-pass stages
      const stages = [0, 1, 2, 3].map(i => {
        const b = ctx.createBiquadFilter();
        b.type = 'allpass';
        b.frequency.value = 400 + i * 420;
        b.Q.value = 0.7;
        depthGain.connect(b.frequency);
        return b;
      });
      nodes.push(...stages);
      wetIn.connect(stages[0]);
      stages.reduce((a, b) => a.connect(b));
      stages[3].connect(wetOut);
      lfo.connect(depthGain);
      c.depthScale = 2400;
      c.lfo = lfo; c.depthGain = depthGain; c.widthGain = null; c.fb = null;
      depthGain.gain.value = (this.state?.params?.mod?.depth ?? 55) / 100 * 2400;
    } else if (type === 3) {
      // tremolo — amplitude modulation
      const trem = ctx.createGain();
      trem.gain.value = 1;
      nodes.push(trem);
      wetIn.connect(trem).connect(wetOut);
      lfo.connect(depthGain).connect(trem.gain);
      c.depthScale = 0.5;
      depthGain.gain.value = (this.state?.params?.mod?.depth ?? 55) / 100 * 0.5;
      c.lfo = lfo; c.depthGain = depthGain; c.widthGain = null; c.fb = null;
    } else {
      // chorus / flanger — modulated delay with optional regeneration
      const splitter = ctx.createChannelSplitter(2);
      const merger = ctx.createChannelMerger(2);
      const stereoize = ctx.createGain();
      const dL = ctx.createDelay(0.2);
      const dR = ctx.createDelay(0.2);
      const base = type === 1 ? 0.0035 : 0.016;
      dL.delayTime.value = base;
      dR.delayTime.value = base * 1.15;
      const lfoL = ctx.createGain();
      const lfoR = ctx.createGain();
      nodes.push(splitter, merger, stereoize, dL, dR, lfoL, lfoR);
      wetIn.connect(stereoize);
      stereoize.connect(splitter);
      splitter.connect(dL, 0);
      splitter.connect(dR, 1);
      dL.connect(merger, 0, 0);
      dR.connect(merger, 0, 1);
      merger.connect(wetOut);
      lfo.connect(lfoL).connect(dL.delayTime);
      lfo.connect(lfoR).connect(dR.delayTime);
      const scale = type === 1 ? 0.0022 : 0.0042;
      const depth = (this.state?.params?.mod?.depth ?? 55) / 100;
      lfoL.gain.value = scale * depth;
      lfoR.gain.value = -scale * depth * ((this.state?.params?.mod?.width ?? 60) / 100);
      dL.connect(fb).connect(dL);
      c.depthScale = scale;
      c.depthGain = lfoL;
      c.widthGain = lfoR;
      c.fb = fb;
      c.lfo = lfo;
    }
    c.inner = { nodes, lfo };
    if (type !== 2 && type !== 3) {
      ramp(fb.gain, (this.state?.params?.mod?.regen ?? 30) / 100 * 0.8);
    }
  }

  /* ───────────────────────── impulse responses ───────────────────────── */
  scheduleIR(decay, type, immediate = false) {
    if (this._irDecay === decay && this._irType === type && this.chain?.reverb?.convolver.buffer && !immediate) return;
    this._irDecay = decay;
    this._irType = type;
    clearTimeout(this.reverbTimer);
    const run = () => this.makeIR(decay, type);
    if (immediate) run(); else this.reverbTimer = setTimeout(run, 220);
  }

  makeIR(decay = 2.6, type = 0) {
    const ctx = this.ctx;
    if (!ctx || !this.chain) return;
    const sr = ctx.sampleRate;
    const len = Math.max(1, Math.floor(sr * Math.min(12, Math.max(0.3, decay))));
    const buf = ctx.createBuffer(2, len, sr);
    const bright = [0.55, 0.8, 0.42, 0.68][type] ?? 0.55;
    const density = [1, 0.7, 1.25, 0.9][type] ?? 1;
    for (let ch = 0; ch < 2; ch++) {
      const d = buf.getChannelData(ch);
      let lp = 0;
      const early = [];
      for (let i = 0; i < 14; i++) early.push(Math.floor((0.006 + Math.random() * 0.06) * sr));
      for (let i = 0; i < len; i++) {
        const t = i / len;
        const env = Math.pow(1 - t, type === 1 ? 1.6 : 2.2);
        let s = (Math.random() * 2 - 1) * env * density;
        if (type === 1) {
          // spring: chirpy comb resonances
          s *= 0.55 + 0.45 * Math.sin(i / sr * 2 * Math.PI * 1100 + ch);
          s += Math.sin(i / sr * 2 * Math.PI * 2400) * env * 0.10;
        }
        if (type === 3) {
          s += Math.sin(i / sr * 2 * Math.PI * 3200) * env * 0.06;
        }
        lp += (s - lp) * bright;
        d[i] = lp;
      }
      for (const pos of early) if (pos < len) d[pos] += (Math.random() * 2 - 1) * 0.5;
    }
    this.chain.reverb.convolver.buffer = buf;
  }

  /* ───────────────────────── metering ───────────────────────── */
  getLevels() {
    if (!this.ctx) return { inDb: -120, outDb: -120, peakDb: -120, gr: 0, gateOpen: false };
    const inDb = this.rmsDb(this.nodes.analyserIn);
    const outDb = this.rmsDb(this.nodes.analyserOut);
    return { inDb, outDb, peakDb: this.nodes.analyserOut ? this.peakDb : inDb, gr: this.gr, gateOpen: this.getGateOpen() };
  }

  rmsDb(analyser) {
    if (!analyser) return -120;
    const buf = this._buf || (this._buf = new Float32Array(analyser.fftSize));
    analyser.getFloatTimeDomainData(buf);
    let sum = 0, peak = 0;
    for (let i = 0; i < buf.length; i++) {
      const v = buf[i];
      sum += v * v;
      if (Math.abs(v) > peak) peak = Math.abs(v);
    }
    this.peakDb = 20 * Math.log10(Math.max(peak, 1e-7));
    return 20 * Math.log10(Math.max(Math.sqrt(sum / buf.length), 1e-7));
  }

  getGateOpen() {
    if (!this.ctx || !this.state) return false;
    const lv = this.rmsDb(this.nodes.analyserIn);
    return lv > (this.state.params.gate.threshold ?? -55);
  }

  getSpectrum() {
    if (!this.ctx) return null;
    const a = this.nodes.analyserOut;
    const arr = this._spec || (this._spec = new Uint8Array(a.frequencyBinCount));
    a.getByteFrequencyData(arr);
    return arr;
  }

  /* ───────────────────────── tuner ───────────────────────── */
  detectPitch() {
    if (!this.ctx) return null;
    const analyser = this.nodes.analyserIn;
    const buf = this._tbuf || (this._tbuf = new Float32Array(analyser.fftSize));
    analyser.getFloatTimeDomainData(buf);
    const sr = this.ctx.sampleRate;
    const size = buf.length;
    let rms = 0;
    for (let i = 0; i < size; i++) rms += buf[i] * buf[i];
    rms = Math.sqrt(rms / size);
    if (rms < 0.008) return null;

    let start = 0;
    while (start < size / 2 && Math.abs(buf[start]) < 0.02) start++;
    const win = buf.slice(start, start + Math.min(2048, size - start));
    const c = new Float32Array(win.length).fill(0);
    for (let lag = 0; lag < win.length; lag++) {
      let sum = 0;
      for (let i = 0; i < win.length - lag; i++) sum += win[i] * win[i + lag];
      c[lag] = sum;
    }
    let d = 0;
    while (d < c.length - 1 && c[d] > c[d + 1]) d++;
    let maxVal = -1, maxPos = -1;
    for (let i = d; i < c.length; i++) {
      if (c[i] > maxVal) { maxVal = c[i]; maxPos = i; }
    }
    if (maxPos <= 0) return null;
    const x1 = c[maxPos - 1] ?? c[maxPos];
    const x2 = c[maxPos];
    const x3 = c[maxPos + 1] ?? c[maxPos];
    const a = (x1 + x3 - 2 * x2) / 2;
    const b = (x3 - x1) / 2;
    const shift = a ? -b / (2 * a) : 0;
    const period = maxPos + shift;
    const freq = sr / period;
    if (!isFinite(freq) || freq < 40 || freq > 1400) return null;
    const clarity = maxVal / (c[0] || 1);
    return { freq, clarity, rms };
  }

  /* ───────────────────────── calibration helpers ───────────────────────── */
  async measurePeak(ms = 3500, onProgress) {
    const start = performance.now();
    let peak = -120;
    return new Promise(resolve => {
      const tick = () => {
        const db = this.rmsDb(this.nodes.analyserIn);
        const p = this.peakDb;
        peak = Math.max(peak, p, db);
        const elapsed = performance.now() - start;
        onProgress && onProgress(Math.min(1, elapsed / ms), peak);
        if (elapsed < ms) requestAnimationFrame(tick);
        else resolve(peak);
      };
      tick();
    });
  }

  async measureNoiseFloor(ms = 1800, onProgress) {
    const start = performance.now();
    let acc = 0, count = 0;
    return new Promise(resolve => {
      const tick = () => {
        const db = this.rmsDb(this.nodes.analyserIn);
        acc += db; count++;
        const elapsed = performance.now() - start;
        onProgress && onProgress(Math.min(1, elapsed / ms), acc / count);
        if (elapsed < ms) requestAnimationFrame(tick);
        else resolve(acc / count);
      };
      tick();
    });
  }

  setCrosstalk(amount) {
    if (!this.nodes) return;
    ramp(this.nodes.ctGain.gain, -Math.abs(amount), 0.1);
  }

  setHumNotch(enabled, freq = 50) {
    if (!this.nodes) return;
    this.nodes.notch.frequency.value = freq;
    this.nodes.notch.Q.value = enabled ? 12 : 0.0001;
    ramp(this.nodes.notch.gain, enabled ? -24 : 0, 0.05);
  }

  get latencyMs() {
    if (!this.ctx) return null;
    const base = this.ctx.baseLatency || 0;
    const out = this.ctx.outputLatency || 0;
    return Math.round((base + out) * 1000 * 10) / 10;
  }
}
