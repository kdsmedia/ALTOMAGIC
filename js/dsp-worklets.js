/* ALTOMAGIC — DSP worklets (run on the audio render thread)
   Gate · Compressor · Envelope Filter · Drive · Amp power-amp model
   ─────────────────────────────────────────────────────────────── */

const clamp = (x, a, b) => (x < a ? a : x > b ? b : x);
const dbToLin = db => Math.pow(10, db / 20);
const coeff = (seconds) => Math.exp(-1 / Math.max(1, sampleRate * Math.max(seconds, 0.0001)));

class GateProcessor extends AudioWorkletProcessor {
  static get parameterDescriptors() {
    return [
      { name: 'threshold', defaultValue: -55, minValue: -100, maxValue: 0, automationRate: 'k-rate' },
      { name: 'decay', defaultValue: 0.12, minValue: 0.005, maxValue: 2, automationRate: 'k-rate' },
      { name: 'sens', defaultValue: 1, minValue: 0, maxValue: 4, automationRate: 'k-rate' },
    ];
  }
  constructor() {
    super();
    this.env = 0;
    this.gain = 0;
    this.open = false;
  }
  process(inputs, outputs, params) {
    const input = inputs[0];
    const output = outputs[0];
    if (!input || input.length === 0) return true;
    const thr = dbToLin(params.threshold[0]);
    const sens = params.sens[0];
    const rel = coeff(params.decay[0] / 6);
    const atk = coeff(0.004);
    const openC = coeff(0.0012);
    const closeC = coeff(Math.max(0.004, params.decay[0] / 8));
    for (let ch = 0; ch < output.length; ch++) {
      const x = input[ch] || input[0];
      const y = output[ch];
      for (let i = 0; i < y.length; i++) {
        const s = Math.abs(x[i]) * sens;
        this.env = s > this.env ? atk * this.env + (1 - atk) * s : rel * this.env + (1 - rel) * s;
        const target = this.env > thr ? 1 : 0;
        const c = target ? openC : closeC;
        this.gain += (target - this.gain) * (1 - c);
        y[i] = x[i] * this.gain;
      }
    }
    this.open = this.env > thr;
    return true;
  }
}

class CompProcessor extends AudioWorkletProcessor {
  static get parameterDescriptors() {
    return [
      { name: 'threshold', defaultValue: -24, minValue: -80, maxValue: 0, automationRate: 'k-rate' },
      { name: 'ratio', defaultValue: 4, minValue: 1, maxValue: 30, automationRate: 'k-rate' },
      { name: 'attack', defaultValue: 0.008, minValue: 0.0001, maxValue: 1, automationRate: 'k-rate' },
      { name: 'release', defaultValue: 0.18, minValue: 0.005, maxValue: 3, automationRate: 'k-rate' },
      { name: 'makeup', defaultValue: 1, minValue: 0, maxValue: 8, automationRate: 'k-rate' },
    ];
  }
  constructor() {
    super();
    this.grDb = 0;
    this.blocks = 0;
    this.report = 0;
  }
  process(inputs, outputs, params) {
    const input = inputs[0];
    const output = outputs[0];
    if (!input || input.length === 0) return true;
    const thr = params.threshold[0];
    const ratio = params.ratio[0];
    const makeup = params.makeup[0];
    const aC = coeff(params.attack[0]);
    const rC = coeff(params.release[0]);
    const knee = 6;
    for (let ch = 0; ch < output.length; ch++) {
      const x = input[ch] || input[0];
      const y = output[ch];
      for (let i = 0; i < y.length; i++) {
        const levelDb = 20 * Math.log10(Math.max(Math.abs(x[i]), 1e-7));
        let over = levelDb - thr;
        let target = 0;
        if (over > knee / 2) target = over * (1 - 1 / ratio);
        else if (over > -knee / 2) target = ((over + knee / 2) ** 2 / (2 * knee)) * (1 - 1 / ratio);
        const c = target > this.grDb ? aC : rC;
        this.grDb += (target - this.grDb) * (1 - c);
        y[i] = x[i] * dbToLin(-this.grDb) * makeup;
      }
    }
    this.blocks++;
    if (this.blocks - this.report > 8) {
      this.report = this.blocks;
      this.port.postMessage(this.grDb);
    }
    return true;
  }
}

class WahProcessor extends AudioWorkletProcessor {
  static get parameterDescriptors() {
    return [
      { name: 'sens', defaultValue: 1, minValue: 0, maxValue: 8, automationRate: 'k-rate' },
      { name: 'attack', defaultValue: 0.012, minValue: 0.0005, maxValue: 1, automationRate: 'k-rate' },
      { name: 'decay', defaultValue: 0.22, minValue: 0.01, maxValue: 3, automationRate: 'k-rate' },
      { name: 'freq', defaultValue: 600, minValue: 80, maxValue: 4000, automationRate: 'k-rate' },
      { name: 'reso', defaultValue: 4.5, minValue: 0.4, maxValue: 20, automationRate: 'k-rate' },
    ];
  }
  constructor() {
    super();
    this.env = 0;
    this.ic1 = 0;
    this.ic2 = 0;
    this.peak = 0;
  }
  process(inputs, outputs, params) {
    const input = inputs[0];
    const output = outputs[0];
    if (!input || input.length === 0) return true;
    const sens = params.sens[0];
    const aC = coeff(params.attack[0]);
    const dC = coeff(params.decay[0] / 4);
    const base = params.freq[0];
    const q = params.reso[0];
    for (let ch = 0; ch < output.length; ch++) {
      const x = input[ch] || input[0];
      const y = output[ch];
      let ic1 = this.ic1, ic2 = this.ic2;
      for (let i = 0; i < y.length; i++) {
        const s = Math.abs(x[i]);
        this.env = s > this.env ? aC * this.env + (1 - aC) * s : dC * this.env + (1 - dC) * s;
        const mod = clamp(this.env * sens * 14, 0, 1);
        const f = clamp(base * (1 + mod * 7), 90, sampleRate * 0.45);
        const g = Math.tan(Math.PI * f / sampleRate);
        const k = 1 / q;
        const a1 = 1 / (1 + g * (g + k));
        const a2 = g * a1;
        const a3 = g * a2;
        const v3 = x[i] - ic2;
        const v1 = a1 * ic1 + a2 * v3;
        const v2 = ic2 + a2 * ic1 + a3 * v3;
        ic1 = 2 * v1 - ic1;
        ic2 = 2 * v2 - ic2;
        y[i] = v1 * q * 0.8 + v2 * 0.25;
        this.peak = Math.max(this.peak * 0.9995, mod);
      }
      this.ic1 = ic1;
      this.ic2 = ic2;
    }
    return true;
  }
}

function shapeDrive(u, type) {
  switch (type) {
    case 1: { // classic distortion — cubic soft clip
      const c = clamp(u, -1.6, 1.6);
      return c - (c * c * c) / 7.7;
    }
    case 2: { // fuzz — asymmetric, gated
      const a = u > 0 ? Math.tanh(u * 1.6) : Math.tanh(u * 2.6);
      return Math.sign(a) * Math.pow(Math.abs(a), 0.72) * 0.92 + Math.tanh(u * 0.3) * 0.1;
    }
    case 3: { // high gain — tight, saturated
      const t = Math.tanh(u * 3.2);
      return t / (1 + 0.22 * Math.abs(t));
    }
    default: // tube overdrive — warm asymmetric
      return Math.tanh(u + 0.06 * u * u) * 0.96;
  }
}

class DriveProcessor extends AudioWorkletProcessor {
  static get parameterDescriptors() {
    return [
      { name: 'gain', defaultValue: 0.45, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
      { name: 'type', defaultValue: 0, minValue: 0, maxValue: 3, automationRate: 'k-rate' },
      { name: 'volume', defaultValue: 0.6, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
    ];
  }
  constructor() {
    super();
    this.dcX = 0;
    this.dcY = 0;
    this.prev = 0;
    this.os = 4;
  }
  process(inputs, outputs, params) {
    const input = inputs[0];
    const output = outputs[0];
    if (!input || input.length === 0) return true;
    const type = Math.round(params.type[0]);
    const drive = 1 + params.gain[0] * params.gain[0] * 60;
    const vol = params.volume[0] * 0.9;
    const os = this.os;
    for (let ch = 0; ch < output.length; ch++) {
      const x = input[ch] || input[0];
      const y = output[ch];
      for (let i = 0; i < y.length; i++) {
        const inS = x[i];
        let acc = 0;
        for (let k = 1; k <= os; k++) {
          const sub = this.prev + (inS - this.prev) * (k / os);
          acc += shapeDrive(sub * drive, type);
        }
        acc /= os;
        this.prev = inS;
        const dcY = acc - this.dcX + 0.999 * this.dcY;
        this.dcX = acc;
        this.dcY = dcY;
        y[i] = dcY * vol;
      }
    }
    return true;
  }
}

class AmpProcessor extends AudioWorkletProcessor {
  static get parameterDescriptors() {
    return [
      { name: 'drive', defaultValue: 0.5, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
      { name: 'type', defaultValue: 0, minValue: 0, maxValue: 3, automationRate: 'k-rate' },
      { name: 'master', defaultValue: 0.6, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
      { name: 'sag', defaultValue: 0.35, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
      { name: 'bias', defaultValue: 0.5, minValue: 0, maxValue: 1, automationRate: 'k-rate' },
    ];
  }
  constructor() {
    super();
    this.env = 0;
    this.dc = 0;
    this.hp = 0;
  }
  process(inputs, outputs, params) {
    const input = inputs[0];
    const output = outputs[0];
    if (!input || input.length === 0) return true;
    const type = Math.round(params.type[0]);
    const sag = params.sag[0];
    const bias = (params.bias[0] - 0.5) * 0.35;
    const master = params.master[0];
    const gainBase = [3, 12, 28, 55][type] * (0.4 + params.drive[0] * 1.6);
    const aC = coeff(0.012);
    const rC = coeff(0.22);
    for (let ch = 0; ch < output.length; ch++) {
      const x = input[ch] || input[0];
      const y = output[ch];
      for (let i = 0; i < y.length; i++) {
        const s = Math.abs(x[i]);
        this.env = s > this.env ? aC * this.env + (1 - aC) * s : rC * this.env + (1 - rC) * s;
        const supply = 1 - sag * clamp(this.env * 2.4, 0, 0.55);
        const u = x[i] * gainBase * supply + bias;
        let out = Math.tanh(u) - Math.tanh(bias);
        // power-amp soft ceiling
        out = out / (1 + 0.35 * Math.abs(out));
        // DC blocker (high-pass): y[n] = x[n] - x[n-1] + R·y[n-1]
        this.dc = out - this.hp + 0.9995 * this.dc;
        this.hp = out;
        y[i] = this.dc * master;
      }
    }
    return true;
  }
}

registerProcessor('altomagic-gate', GateProcessor);
registerProcessor('altomagic-comp', CompProcessor);
registerProcessor('altomagic-wah', WahProcessor);
registerProcessor('altomagic-drive', DriveProcessor);
registerProcessor('altomagic-amp', AmpProcessor);
