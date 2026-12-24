/* ALTOMAGIC — module / parameter definitions (single source of truth) */

export const APP = {
  name: 'ALTOMAGIC',
  version: '1.0.0',
  build: '2026.12.24',
  pkg: 'com.altomedia.altomagic',
  ota: 'https://ota.altomedia.com/altomagic',
};

const p = (id, label, min, max, def, unit, opts = {}) => ({
  id, label, min, max, def, unit, curve: opts.curve || 'lin', fmt: opts.fmt || null,
});

export const MODULES = [
  {
    id: 'gate',
    title: 'NOISE GATE',
    weight: 0.9,
    cols: 2,
    params: [
      p('threshold', 'THRESHOLD', -70, -20, -55, 'dB'),
      p('decay', 'DECAY', 10, 500, 120, 'ms', { curve: 'log' }),
      p('sens', 'SENS', 0, 100, 55, '%'),
    ],
    foot: 'gateLed',
  },
  {
    id: 'comp',
    title: 'COMPRESSOR',
    weight: 1,
    cols: 3,
    params: [
      p('threshold', 'THRESHOLD', -60, 0, -24, 'dB'),
      p('ratio', 'RATIO', 1, 20, 4, ':1', { fmt: v => v.toFixed(1) + ':1' }),
      p('attack', 'ATTACK', 0.1, 100, 8, 'ms', { curve: 'log' }),
      p('release', 'RELEASE', 10, 1000, 180, 'ms', { curve: 'log' }),
      p('level', 'LEVEL', 0, 100, 50, '%'),
    ],
    foot: 'grMeter',
  },
  {
    id: 'drive',
    title: 'DRIVE / DISTORTION',
    weight: 1,
    cols: 3,
    params: [
      p('gain', 'GAIN', 0, 100, 45, '%'),
      p('bass', 'BASS', 0, 100, 50, '%'),
      p('middle', 'MIDDLE', 0, 100, 52, '%'),
      p('treble', 'TREBLE', 0, 100, 55, '%'),
      p('presence', 'PRESENCE', 0, 100, 40, '%'),
      p('volume', 'VOLUME', 0, 100, 60, '%'),
    ],
    types: ['TUBE OD', 'CLASSIC DIST', 'FUZZ', 'HIGH-GAIN'],
    typeColors: ['#ffd166', '#ff7b00', '#e04b4b', '#9b51e0'],
  },
  {
    id: 'amp',
    title: 'AMP / PREAMP',
    weight: 1.26,
    cols: 4,
    params: [
      p('drive', 'DRIVE', 0, 100, 48, '%'),
      p('bass', 'BASS', 0, 100, 50, '%'),
      p('mid', 'MID', 0, 100, 50, '%'),
      p('treble', 'TREBLE', 0, 100, 55, '%'),
      p('master', 'MASTER', 0, 100, 62, '%'),
      p('sag', 'SAG', 0, 100, 35, '%'),
      p('bias', 'BIAS', 0, 100, 50, '%'),
    ],
    types: ['CLEAN', 'CRUNCH', 'LEAD', 'MODERN'],
    typeColors: ['#00e5ff', '#ffd166', '#ff7b00', '#b06bff'],
  },
  {
    id: 'mod',
    title: 'MODULATION',
    weight: 1,
    cols: 3,
    params: [
      p('speed', 'SPEED', 0.05, 10, 0.8, 'Hz', { curve: 'log', fmt: v => v.toFixed(2) + ' Hz' }),
      p('depth', 'DEPTH', 0, 100, 55, '%'),
      p('width', 'WIDTH', 0, 100, 60, '%'),
      p('regen', 'REGEN', 0, 100, 30, '%'),
      p('mix', 'MIX', 0, 100, 45, '%'),
    ],
    types: ['CHORUS', 'FLANGER', 'PHASER', 'TREMOLO'],
    typeColors: ['#5cff8a', '#b06bff', '#00e5ff', '#ffb02e'],
  },
  {
    id: 'delay',
    title: 'DELAY',
    weight: 1,
    cols: 3,
    params: [
      p('time', 'TIME', 20, 1500, 380, 'ms', { curve: 'log' }),
      p('feedback', 'FEEDBACK', 0, 95, 38, '%'),
      p('tone', 'TONE', 0, 100, 55, '%'),
      p('modulation', 'MOD DEPTH', 0, 100, 20, '%'),
      p('mix', 'MIX', 0, 100, 32, '%'),
    ],
    types: ['DIGITAL', 'ANALOG', 'TAPE'],
    typeColors: ['#5cff8a', '#ffd166', '#ff7b00'],
  },
  {
    id: 'reverb',
    title: 'REVERB',
    weight: 0.9,
    cols: 2,
    params: [
      p('decay', 'DECAY', 0.3, 12, 2.6, 's', { curve: 'log', fmt: v => v.toFixed(2) + ' s' }),
      p('predelay', 'PRE-DELAY', 0, 200, 24, 'ms'),
      p('tone', 'TONE', 0, 100, 55, '%'),
      p('mix', 'MIX', 0, 100, 28, '%'),
    ],
    types: ['HALL', 'SPRING', 'PLATE', 'SHIMMER'],
    typeColors: ['#00e5ff', '#ffb02e', '#ffd166', '#b06bff'],
  },
  {
    id: 'wah',
    title: 'AUTO-WAH / ENVELOPE FILTER',
    weight: 1,
    cols: 3,
    params: [
      p('sens', 'SENS', 0, 100, 55, '%'),
      p('attack', 'ATTACK', 1, 200, 12, 'ms', { curve: 'log' }),
      p('decay', 'DECAY', 20, 800, 220, 'ms', { curve: 'log' }),
      p('freq', 'FREQ', 200, 2000, 600, 'Hz', { curve: 'log' }),
      p('reso', 'RESO', 0.5, 12, 4.5, 'Q', { fmt: v => v.toFixed(1) + ' Q' }),
    ],
    foot: 'wahSweep',
  },
  {
    id: 'global',
    title: 'GLOBAL / MIX',
    weight: 1.06,
    cols: 3,
    params: [
      p('inputTrim', 'INPUT TRIM', -24, 24, 0, 'dB', { fmt: v => (v > 0 ? '+' : '') + v.toFixed(1) + ' dB' }),
      p('masterVol', 'MASTER VOL', 0, 100, 72, '%'),
      p('mixBlend', 'MIX / BLEND', 0, 100, 100, '%'),
      p('phoneVol', 'PHONES VOL', 0, 100, 60, '%'),
      p('sendReturn', 'SEND / RET', 0, 100, 50, '%'),
    ],
    alwaysOn: true,
    foot: 'phones',
  },
];

export const SLOTS = ['A', 'B', 'C', 'D', 'E', 'F'];
export const MODULE_IDS = MODULES.map(m => m.id);
export const BYPASSABLE = MODULES.filter(m => !m.alwaysOn).map(m => m.id);

export const DEFAULTS = (() => {
  const o = {};
  for (const m of MODULES) {
    o[m.id] = {};
    for (const param of m.params) o[m.id][param.id] = param.def;
  }
  return o;
})();

export const DEFAULT_ON = {
  gate: true, comp: true, drive: true, amp: true,
  mod: false, delay: true, reverb: true, wah: false, global: true,
};

export const DEFAULT_TYPES = { drive: 0, amp: 0, mod: 0, delay: 0, reverb: 0 };

/* ── footswitch map ─────────────────────────────────────────── */
export const FOOT_TOP = [
  { id: 'bankDown', strip: '▼', cap: 'BANK DOWN', led: '#cfd3d8', kind: 'action' },
  { id: 'bankUp', strip: '▲', cap: 'BANK UP', led: '#cfd3d8', kind: 'action', link: true },
  { id: 'tuner', strip: 'TUNER', cap: 'TUNER', led: '#cfd3d8', kind: 'toggle' },
  { id: 'tap', strip: 'TAP TEMPO', cap: 'TAP TEMPO', led: '#cfd3d8', kind: 'action' },
  { id: 'scene1', strip: 'SCENE 1', cap: 'SCENE 1', led: '#ff5a4a', kind: 'scene' },
  { id: 'scene2', strip: 'SCENE 2', cap: 'SCENE 2', led: '#ffb02e', kind: 'scene' },
  { id: 'scene3', strip: 'SCENE 3', cap: 'SCENE 3', led: '#ffd166', kind: 'scene' },
  { id: 'scene4', strip: 'SCENE 4', cap: 'SCENE 4', led: '#00e5ff', kind: 'scene' },
  { id: 'ctrl1', strip: 'CTRL 1', cap: 'CTRL 1', led: '#cfd3d8', kind: 'ctrl' },
  { id: 'ctrl2', strip: 'CTRL 2', cap: 'CTRL 2', led: '#cfd3d8', kind: 'ctrl' },
  { id: 'ctrl3', strip: 'CTRL 3', cap: 'CTRL 3', led: '#b06bff', kind: 'ctrl' },
  { id: 'ctrl4', strip: 'CTRL 4', cap: 'CTRL 4', led: '#00e5ff', kind: 'ctrl' },
];

export const CTRL_FUNCS = [
  { id: 'ctrl1', name: 'LEAD BOOST', hint: 'Drive +12 dB · Master +4 dB' },
  { id: 'ctrl2', name: 'DELAY FREEZE', hint: 'Feedback 95 % · input muted' },
  { id: 'ctrl3', name: 'MOD SWELL', hint: 'Mod mix 85 % · depth 90 %' },
  { id: 'ctrl4', name: 'AMP CHANNEL', hint: 'Cycles amp model CLEAN→MODERN' },
];

export const FX_SWITCHES = [
  { id: 'fx1', module: 'gate', cap: 'FX 1 (GATE)', led: '#4aa8ff' },
  { id: 'fx2', module: 'comp', cap: 'FX 2 (COMP)', led: '#ff4d3d' },
  { id: 'fx3', module: 'drive', cap: 'FX 3 (DRIVE)', led: '#ffb02e' },
  { id: 'fx4', module: 'amp', cap: 'FX 4 (AMP)', led: '#5cff8a' },
  { id: 'fx5', module: 'mod', cap: 'FX 5 (MOD)', led: '#b06bff' },
  { id: 'fx6', module: 'delay', cap: 'FX 6 (DELAY)', led: '#00e5ff' },
  { id: 'fx7', module: 'reverb', cap: 'FX 7 (REVERB)', led: '#ffe45c' },
  { id: 'fx8', module: 'wah', cap: 'FX 8 (WAH)', led: '#cfd3d8' },
];

export const PRESET_SWITCHES = ['A', 'B', 'C', 'D', 'E', 'F'].map((s, i) => ({
  id: 'preset' + s,
  slot: i,
  cap: 'PRESET ' + s,
  led: ['#b06bff', '#4aa8ff', '#ffe45c', '#b06bff', '#4aa8ff', '#00e5ff'][i],
}));

/* ── formatting helpers ─────────────────────────────────────── */
export function formatParam(param, value) {
  if (param.fmt) return param.fmt(value);
  const v = Math.abs(value) >= 100 ? Math.round(value) : Math.round(value * 10) / 10;
  return `${v} ${param.unit}`.trim();
}

export function normToValue(param, norm) {
  const t = Math.min(1, Math.max(0, norm));
  if (param.curve === 'log') {
    const lo = Math.max(param.min, 0.001);
    return lo * Math.pow(param.max / lo, t);
  }
  return param.min + (param.max - param.min) * t;
}

export function valueToNorm(param, value) {
  const v = Math.min(param.max, Math.max(param.min, value));
  if (param.curve === 'log') {
    const lo = Math.max(param.min, 0.001);
    return Math.log(v / lo) / Math.log(param.max / lo);
  }
  return (v - param.min) / (param.max - param.min);
}

export const MODULE_BY_ID = Object.fromEntries(MODULES.map(m => [m.id, m]));
export const PARAM_BY_ID = Object.fromEntries(MODULES.map(m => [m.id, Object.fromEntries(m.params.map(x => [x.id, x]))]));
