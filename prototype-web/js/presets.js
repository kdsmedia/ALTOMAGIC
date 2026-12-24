/* ALTOMAGIC — preset library: 99 banks × 6 slots (A–F) = 594 quick slots */

import { DEFAULTS, DEFAULT_ON, DEFAULT_TYPES, MODULE_BY_ID, SLOTS } from './config.js';
export { SLOTS };

export const GENRES = ['Rock', 'Metal', 'Blues', 'Jazz', 'Ambient', 'Funk', 'Acoustic', 'Pop'];

const curated = [
  {
    bank: 1, slot: 0, name: 'MIDNIGHT STACK', genre: 'Metal', tags: ['high-gain', 'rhythm'],
    on: { gate: true, comp: false, wah: false, drive: true, amp: true, mod: false, delay: false, reverb: true },
    types: { drive: 3, amp: 3, reverb: 0 }, tempo: 96,
    params: { drive: { gain: 74, bass: 58, middle: 38, treble: 62, presence: 58, volume: 58 }, amp: { drive: 66, bass: 62, mid: 34, treble: 60, master: 66, sag: 22, bias: 58 }, gate: { threshold: -48, decay: 90, sens: 68 }, reverb: { mix: 14, decay: 1.6, tone: 48 } },
  },
  {
    bank: 1, slot: 1, name: 'GLASS CLEAN', genre: 'Ambient', tags: ['clean', 'chorus'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: true, delay: true, reverb: true },
    types: { amp: 0, mod: 0, delay: 1, reverb: 0 }, tempo: 84,
    params: { amp: { drive: 18, bass: 48, mid: 56, treble: 64, master: 70, sag: 46 }, comp: { threshold: -28, ratio: 3, level: 58 }, mod: { speed: 0.45, depth: 42, width: 70, regen: 20, mix: 40 }, delay: { time: 420, feedback: 28, mix: 22, tone: 62 }, reverb: { decay: 4.2, mix: 34, predelay: 40 } },
  },
  {
    bank: 1, slot: 2, name: 'TUBE SCREAMER', genre: 'Rock', tags: ['overdrive', 'lead'],
    on: { gate: true, comp: true, wah: false, drive: true, amp: true, mod: false, delay: true, reverb: true },
    types: { drive: 0, amp: 1, delay: 1, reverb: 2 }, tempo: 112,
    params: { drive: { gain: 48, bass: 46, middle: 62, treble: 58, presence: 44, volume: 62 }, amp: { drive: 44, bass: 50, mid: 58, treble: 56, master: 66, sag: 40 }, delay: { time: 340, feedback: 30, mix: 20 }, reverb: { mix: 20, decay: 2.2 } },
  },
  {
    bank: 1, slot: 3, name: 'FUZZ CAVERN', genre: 'Metal', tags: ['fuzz', 'doom'],
    on: { gate: false, comp: false, wah: false, drive: true, amp: true, mod: false, delay: true, reverb: true },
    types: { drive: 2, amp: 3, delay: 2, reverb: 0 }, tempo: 72,
    params: { drive: { gain: 88, bass: 72, middle: 30, treble: 44, presence: 36, volume: 48 }, amp: { drive: 70, bass: 76, mid: 28, treble: 46, master: 60, sag: 30 }, delay: { time: 560, feedback: 46, mix: 26, tone: 38, modulation: 44 }, reverb: { decay: 6.5, mix: 30 } },
  },
  {
    bank: 1, slot: 4, name: 'CHIMEY JANGLE', genre: 'Pop', tags: ['clean', 'bright'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: true, delay: false, reverb: true },
    types: { amp: 0, mod: 0, reverb: 2 }, tempo: 120,
    params: { amp: { drive: 24, bass: 38, mid: 62, treble: 72, master: 72, sag: 52 }, mod: { speed: 0.9, depth: 32, mix: 34 }, reverb: { decay: 2.0, mix: 24, tone: 66 } },
  },
  {
    bank: 1, slot: 5, name: 'SURF SPRING', genre: 'Rock', tags: ['surf', 'spring'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: true, delay: false, reverb: true },
    types: { amp: 0, mod: 3, reverb: 1 }, tempo: 138,
    params: { amp: { drive: 22, bass: 46, mid: 58, treble: 70, master: 70, sag: 58 }, mod: { speed: 4.6, depth: 46, mix: 40 }, reverb: { decay: 3.4, mix: 42, tone: 70, predelay: 10 } },
  },
  {
    bank: 2, slot: 0, name: 'MODERN LEAD', genre: 'Metal', tags: ['lead', 'sustain'],
    on: { gate: true, comp: true, wah: false, drive: true, amp: true, mod: false, delay: true, reverb: true },
    types: { drive: 3, amp: 3, delay: 0, reverb: 0 }, tempo: 104,
    params: { drive: { gain: 62, bass: 44, middle: 50, treble: 66, presence: 62, volume: 60 }, amp: { drive: 72, bass: 52, mid: 44, treble: 64, master: 64, sag: 24 }, comp: { threshold: -30, ratio: 4.5, level: 56 }, delay: { time: 400, feedback: 34, mix: 26 }, reverb: { decay: 2.8, mix: 24 } },
  },
  {
    bank: 2, slot: 1, name: 'AMBIENT SWELL', genre: 'Ambient', tags: ['pad', 'shimmer'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: true, delay: true, reverb: true },
    types: { amp: 0, mod: 0, delay: 2, reverb: 3 }, tempo: 68,
    params: { amp: { drive: 16, bass: 54, mid: 52, treble: 58, master: 70, sag: 50 }, mod: { speed: 0.22, depth: 70, mix: 52 }, delay: { time: 620, feedback: 52, mix: 34, modulation: 60 }, reverb: { decay: 8.5, mix: 52, predelay: 90, tone: 62 } },
  },
  {
    bank: 2, slot: 2, name: 'FUNK QUACK', genre: 'Funk', tags: ['wah', 'tight'],
    on: { gate: true, comp: true, wah: true, drive: true, amp: true, mod: false, delay: false, reverb: false },
    types: { drive: 0, amp: 0, reverb: 0 }, tempo: 108,
    params: { comp: { threshold: -34, ratio: 6, attack: 3, release: 90, level: 62 }, wah: { sens: 72, attack: 6, decay: 160, freq: 480, reso: 7.2 }, drive: { gain: 28, bass: 42, middle: 60, treble: 62, volume: 58 }, amp: { drive: 22, bass: 44, mid: 62, treble: 68, master: 70 } },
  },
  {
    bank: 2, slot: 3, name: 'BLUES BREAKER', genre: 'Blues', tags: ['edge-of-breakup'],
    on: { gate: true, comp: true, wah: false, drive: true, amp: true, mod: false, delay: false, reverb: true },
    types: { drive: 0, amp: 1, reverb: 2 }, tempo: 92,
    params: { drive: { gain: 36, bass: 48, middle: 58, treble: 56, presence: 42, volume: 62 }, amp: { drive: 46, bass: 52, mid: 60, treble: 54, master: 68, sag: 48 }, reverb: { decay: 2.4, mix: 22 } },
  },
  {
    bank: 2, slot: 4, name: 'ACOUSTIC AIR', genre: 'Acoustic', tags: ['acoustic', 'air'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: false, delay: false, reverb: true },
    types: { amp: 0, reverb: 2 }, tempo: 100,
    params: { comp: { threshold: -26, ratio: 2.5, attack: 12, release: 220, level: 56 }, amp: { drive: 12, bass: 44, mid: 58, treble: 66, master: 72, sag: 56 }, reverb: { decay: 3.0, mix: 26, tone: 68, predelay: 30 } },
  },
  {
    bank: 2, slot: 5, name: 'TAPE ECHO DUB', genre: 'Ambient', tags: ['dub', 'tape'],
    on: { gate: true, comp: true, wah: false, drive: true, amp: true, mod: true, delay: true, reverb: true },
    types: { drive: 0, amp: 1, mod: 3, delay: 2, reverb: 0 }, tempo: 76,
    params: { drive: { gain: 30, bass: 56, middle: 48, treble: 48, volume: 56 }, amp: { drive: 34, bass: 56, mid: 48, treble: 52, master: 64 }, mod: { speed: 2.2, depth: 30, mix: 26 }, delay: { time: 540, feedback: 62, tone: 34, modulation: 68, mix: 42 }, reverb: { decay: 5.0, mix: 32 } },
  },
  {
    bank: 3, slot: 0, name: 'DJENT TIGHT', genre: 'Metal', tags: ['djent', 'tight'],
    on: { gate: true, comp: false, wah: false, drive: true, amp: true, mod: false, delay: false, reverb: true },
    types: { drive: 3, amp: 3, reverb: 0 }, tempo: 120,
    params: { gate: { threshold: -42, decay: 40, sens: 82 }, drive: { gain: 68, bass: 40, middle: 34, treble: 70, presence: 66, volume: 58 }, amp: { drive: 74, bass: 46, mid: 32, treble: 66, master: 64, sag: 12, bias: 62 }, reverb: { decay: 1.2, mix: 12 } },
  },
  {
    bank: 3, slot: 1, name: 'PLEXI CRUNCH', genre: 'Rock', tags: ['plexi', 'crunch'],
    on: { gate: true, comp: false, wah: false, drive: true, amp: true, mod: false, delay: false, reverb: true },
    types: { drive: 0, amp: 1, reverb: 0 }, tempo: 116,
    params: { drive: { gain: 42, bass: 52, middle: 58, treble: 60, presence: 50, volume: 60 }, amp: { drive: 56, bass: 54, mid: 58, treble: 60, master: 68, sag: 42, bias: 54 }, reverb: { decay: 2.2, mix: 18 } },
  },
  {
    bank: 3, slot: 2, name: 'PHASE SWIRL', genre: 'Rock', tags: ['phaser', 'psych'],
    on: { gate: true, comp: true, wah: false, drive: true, amp: true, mod: true, delay: false, reverb: true },
    types: { drive: 1, amp: 1, mod: 2, reverb: 2 }, tempo: 118,
    params: { drive: { gain: 40, bass: 48, middle: 56, treble: 58, volume: 58 }, amp: { drive: 40, bass: 50, mid: 56, treble: 58, master: 66 }, mod: { speed: 0.6, depth: 78, width: 80, regen: 46, mix: 58 }, reverb: { decay: 2.6, mix: 24 } },
  },
  {
    bank: 3, slot: 3, name: 'JAZZ CLEAN', genre: 'Jazz', tags: ['clean', 'warm'],
    on: { gate: true, comp: true, wah: false, drive: false, amp: true, mod: false, delay: false, reverb: true },
    types: { amp: 0, reverb: 0 }, tempo: 96,
    params: { comp: { threshold: -30, ratio: 2.2, attack: 16, release: 260, level: 54 }, amp: { drive: 14, bass: 62, mid: 54, treble: 48, master: 70, sag: 54, bias: 48 }, reverb: { decay: 2.6, mix: 20, tone: 44 } },
  },
  {
    bank: 3, slot: 4, name: 'SHIMMER HALO', genre: 'Ambient', tags: ['shimmer', 'wide'],
    on: { gate: true, comp: false, wah: false, drive: false, amp: true, mod: true, delay: true, reverb: true },
    types: { amp: 0, mod: 0, delay: 0, reverb: 3 }, tempo: 62,
    params: { amp: { drive: 10, bass: 48, mid: 54, treble: 62, master: 72 }, mod: { speed: 0.3, depth: 62, mix: 46 }, delay: { time: 700, feedback: 58, mix: 36 }, reverb: { decay: 10.5, mix: 58, predelay: 120, tone: 70 } },
  },
  {
    bank: 3, slot: 5, name: 'WAH FUNK', genre: 'Funk', tags: ['wah', 'lead'],
    on: { gate: true, comp: true, wah: true, drive: true, amp: true, mod: false, delay: false, reverb: false },
    types: { drive: 0, amp: 1 }, tempo: 106,
    params: { comp: { threshold: -32, ratio: 5, level: 60 }, wah: { sens: 66, attack: 9, decay: 200, freq: 720, reso: 5.6 }, drive: { gain: 34, bass: 44, middle: 58, treble: 60, volume: 58 }, amp: { drive: 34, bass: 48, mid: 60, treble: 60, master: 68 } },
  },
];

const ADJ = ['CRIMSON', 'NEON', 'VELVET', 'ARCTIC', 'GOLDEN', 'MIDNIGHT', 'ELECTRIC', 'LIQUID', 'SILENT', 'IRON',
  'PLATINUM', 'SHADOW', 'SOLAR', 'HYPER', 'DARK', 'GLASS', 'SMOKE', 'TITAN', 'LUNAR', 'RAZOR'];
const NOUN = ['STACK', 'DRIVE', 'SKYLINE', 'PULSE', 'RIVER', 'CATHEDRAL', 'FACTORY', 'MIRAGE', 'ENGINE', 'HALO',
  'VOLTAGE', 'GARDEN', 'SIREN', 'CHAMBER', 'MACHINE', 'ODYSSEY', 'SIGNAL', 'CIRCUIT', 'HIGHWAY', 'TEMPLE'];
const GENRE_CYCLE = ['Rock', 'Metal', 'Blues', 'Jazz', 'Ambient', 'Funk', 'Acoustic', 'Pop'];

function hash(n) {
  let x = Math.sin(n * 12.9898) * 43758.5453;
  return x - Math.floor(x);
}

function generatedPreset(bank, slot) {
  const seed = bank * 17 + slot * 5 + 3;
  const genre = GENRE_CYCLE[Math.floor(hash(seed) * GENRE_CYCLE.length)];
  const heavy = genre === 'Metal' || genre === 'Rock';
  const amb = genre === 'Ambient';
  const on = {
    gate: true,
    comp: hash(seed + 1) > 0.45,
    wah: genre === 'Funk' && hash(seed + 2) > 0.5,
    drive: heavy || hash(seed + 3) > 0.55,
    amp: true,
    mod: amb || hash(seed + 4) > 0.7,
    delay: amb || hash(seed + 5) > 0.5,
    reverb: true,
  };
  const types = {
    drive: Math.floor(hash(seed + 6) * 4),
    amp: heavy ? 2 + Math.floor(hash(seed + 7) * 2) : Math.floor(hash(seed + 7) * 2),
    mod: Math.floor(hash(seed + 8) * 4),
    delay: Math.floor(hash(seed + 9) * 3),
    reverb: Math.floor(hash(seed + 10) * 4),
  };
  const params = {
    drive: { gain: 30 + Math.round(hash(seed + 11) * 55), bass: 40 + Math.round(hash(seed + 12) * 30), middle: 35 + Math.round(hash(seed + 13) * 35), treble: 42 + Math.round(hash(seed + 14) * 34), presence: 30 + Math.round(hash(seed + 15) * 40), volume: 54 + Math.round(hash(seed + 16) * 14) },
    amp: { drive: 20 + Math.round(hash(seed + 17) * 55), bass: 44 + Math.round(hash(seed + 18) * 28), mid: 38 + Math.round(hash(seed + 19) * 30), treble: 46 + Math.round(hash(seed + 20) * 26), master: 62 + Math.round(hash(seed + 21) * 12), sag: 18 + Math.round(hash(seed + 22) * 40), bias: 44 + Math.round(hash(seed + 23) * 16) },
    mod: { speed: 0.2 + hash(seed + 24) * 3.4, depth: 30 + Math.round(hash(seed + 25) * 55), width: 40 + Math.round(hash(seed + 26) * 50), regen: 20 + Math.round(hash(seed + 27) * 40), mix: 30 + Math.round(hash(seed + 28) * 35) },
    delay: { time: 200 + Math.round(hash(seed + 29) * 500), feedback: 22 + Math.round(hash(seed + 30) * 40), tone: 40 + Math.round(hash(seed + 31) * 30), modulation: 10 + Math.round(hash(seed + 32) * 40), mix: 18 + Math.round(hash(seed + 33) * 26) },
    reverb: { decay: 1.2 + hash(seed + 34) * 5.5, predelay: Math.round(hash(seed + 35) * 90), tone: 44 + Math.round(hash(seed + 36) * 28), mix: 14 + Math.round(hash(seed + 37) * 32) },
    comp: { threshold: -40 + Math.round(hash(seed + 38) * 16), ratio: 2 + hash(seed + 39) * 4, level: 52 + Math.round(hash(seed + 40) * 10) },
    gate: { threshold: -62 + Math.round(hash(seed + 41) * 14) },
  };
  return {
    bank, slot,
    name: `${ADJ[Math.floor(hash(seed + 42) * ADJ.length)]} ${NOUN[Math.floor(hash(seed + 43) * NOUN.length)]}`,
    genre,
    tags: [genre.toLowerCase(), on.delay ? 'delay' : 'dry', types.drive === 2 ? 'fuzz' : 'amp'],
    on, types, params, tempo: 72 + Math.round(hash(seed + 44) * 68),
  };
}

const curatedMap = new Map(curated.map(p => [p.bank * 6 + p.slot, p]));

function deepMerge(base, patch) {
  const out = JSON.parse(JSON.stringify(base));
  for (const k in patch || {}) {
    if (patch[k] && typeof patch[k] === 'object' && !Array.isArray(patch[k])) out[k] = deepMerge(out[k] || {}, patch[k]);
    else out[k] = patch[k];
  }
  return out;
}

export function presetKey(bank, slot) { return bank * 6 + slot; }

/** Full preset state for a slot (curated → generated), merged over factory defaults. */
export function buildPreset(bank, slot) {
  const raw = curatedMap.get(presetKey(bank, slot)) || generatedPreset(bank, slot);
  const params = deepMerge(DEFAULTS, raw.params || {});
  const on = Object.assign({}, DEFAULT_ON, raw.on || {});
  const types = Object.assign({}, DEFAULT_TYPES, raw.types || {});
  const scenes = [0, 1, 2, 3].map(i => ({
    name: ['RHYTHM', 'LEAD', 'CLEAN', 'AMBIENT'][i],
    on: i === 0 ? { ...on } : (() => {
      const o = { ...on };
      if (i === 1) { o.drive = true; o.delay = true; o.mod = false; }
      if (i === 2) { o.drive = false; o.delay = false; o.reverb = true; }
      if (i === 3) { o.mod = true; o.delay = true; o.reverb = true; }
      return o;
    })(),
    types: { ...types },
  }));
  return {
    bank, slot,
    key: presetKey(bank, slot),
    slotName: `${String(bank).padStart(2, '0')}-${SLOTS[slot]}`,
    name: raw.name,
    genre: raw.genre,
    tags: raw.tags || [],
    tempo: raw.tempo || 120,
    params,
    on,
    types,
    scenes,
    curated: curatedMap.has(presetKey(bank, slot)),
  };
}

export function bankPresets(bank) {
  return SLOTS.map((_, slot) => buildPreset(bank, slot));
}

/* ── user data (favourites, user presets, settings) ─────────── */
const LS_KEY = 'altomagic.store.v1';
const store = {
  favorites: {},
  user: [],
  settings: {},
  packs: {},
  overrides: {},
};

export function loadStore() {
  try {
    const raw = localStorage.getItem(LS_KEY);
    if (raw) Object.assign(store, JSON.parse(raw));
  } catch (e) { /* ignore corrupt storage */ }
  return store;
}
export function saveStore() {
  try { localStorage.setItem(LS_KEY, JSON.stringify(store)); } catch (e) { /* quota */ }
}
export const userStore = store;

export function isFavorite(bank, slot) { return !!store.favorites[presetKey(bank, slot)]; }
export function toggleFavorite(bank, slot) {
  const k = presetKey(bank, slot);
  store.favorites[k] = !store.favorites[k];
  saveStore();
  return store.favorites[k];
}
export function saveUserPreset(preset) {
  const copy = JSON.parse(JSON.stringify(preset));
  copy.userId = 'u' + Date.now();
  copy.isUser = true;
  store.user.push(copy);
  saveStore();
  return copy;
}
export function listUserPresets() { return store.user; }
export function removeUserPreset(userId) {
  store.user = store.user.filter(p => p.userId !== userId);
  saveStore();
}
export function renamePreset(bank, slot, name) {
  store.overrides[presetKey(bank, slot)] = { name };
  saveStore();
}
export function applyOverride(preset) {
  const o = store.overrides[preset.key];
  if (o && o.name) preset.name = o.name;
  return preset;
}
export function allPresets() {
  const out = [];
  for (let b = 1; b <= 99; b++) for (let s = 0; s < 6; s++) out.push(applyOverride(buildPreset(b, s)));
  return out;
}
export function artistPacks() {
  return [
    { id: 'pack-arena', name: 'ARENA ROCK ESSENTIALS', artist: 'ALT STAGE PACK', count: 12, genre: 'Rock' },
    { id: 'pack-djent', name: 'MODERN DJENT TOOLS', artist: 'ALT METAL LAB', count: 10, genre: 'Metal' },
    { id: 'pack-ambient', name: 'CINEMATIC AMBIENT', artist: 'ALT FILM UNIT', count: 14, genre: 'Ambient' },
    { id: 'pack-blues', name: 'TEXAS BLUES TONES', artist: 'ALT BLUES CREW', count: 9, genre: 'Blues' },
  ];
}

export function deepClone(o) { return JSON.parse(JSON.stringify(o)); }

export function presetSignalChain(preset) {
  const order = ['gate', 'comp', 'wah', 'drive', 'amp', 'mod', 'delay', 'reverb'];
  return order.map(id => ({ id, on: !!preset.on[id], title: MODULE_BY_ID[id].title }));
}
