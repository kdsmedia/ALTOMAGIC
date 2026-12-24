# AGENTS.md — repository knowledge

## What this repo is
`ALTOMAGIC` is a hardware-style guitar multi-effects UI + Web Audio DSP engine
implementing `Brief.txt` (Android 8+, fixed landscape, package `com.altomedia.altomagic`).
It is a dependency-free static web app (ES modules, no build step, no npm packages).

## Run / preview
```bash
python3 -m http.server 12000     # serve repo root
# http://localhost:12000
```
AudioWorklet + microphone need a secure context: HTTPS or `localhost`.
The panel only starts after the **POWER ON** button (user gesture required by browsers).
If the mic is unavailable the engine falls back to DEMO MODE (synthetic plucks).

## Layout / files
- `index.html` — panel skeleton + overlays (tuner, preset manager, settings, calibration, OTA).
- `css/style.css` — all hardware skin. Canvas is fixed 1920×1080 and scaled with
  `transform: translate(-50%,-50%) scale(var(--s))` set from `PanelUI.scale()`.
- `js/config.js` — single source of truth: modules, parameter ranges/defaults, footswitch maps.
  **`SLOTS` lives here** (presets.js re-exports it) to avoid circular imports.
- `js/presets.js` — 594 preset slots (99 banks × 6), deterministic generator, localStorage store.
- `js/ui.js` — builds panels/knobs/footswitches, LCD rendering, level meter, knob gestures.
- `js/audio-engine.js` — Web Audio graph, parameter mapping, IR generation, metering, pitch detect.
- `js/dsp-worklets.js` — AudioWorklet processors (`altomagic-gate|comp|wah|drive|amp`).
- `js/overlays.js` — tuner, preset manager, settings, TRRS calibration, OTA dialog.
- `ota/manifest.json` — demo OTA manifest (version 1.1.0, flexible mode, content packs).

## Conventions
- Indonesian UI copy (matches the brief), English identifiers/comments.
- No build tooling; keep ES module imports relative and explicit.
- Parameter labels are short (≤ 11 chars) because knob cells are narrow; truncation with
  ellipsis is a bug signal.
- When adding a module: add it to `MODULES` in `config.js`, give it a `weight`/`cols`,
  add it to the CSS `grid-template-columns` order (JS sets weights, so just keep order),
  map FX switch in `app.js` (`FX_BY_MODULE`) and wire DSP in `audio-engine.js`.
- Presets deep-merge over `DEFAULTS`; never mutate `DEFAULTS` directly.
- `app.state` is the live preset object; `engine.state` must be re-pointed in
  `applyState()` (it is read by `getGateOpen()` / `setType()`).

## Testing (headless)
Chromium + puppeteer-core are available for automated checks:
```bash
cd /tmp && npm i puppeteer-core
node shot.js        # screenshots the powered-on panel to /tmp/shot-panel.png
node interact.js    # exercises footswitches, settings, preset manager, tuner
node stage.js       # taps each DSP stage with an analyser (level sanity check)
```
Launch flags used: `--no-sandbox --disable-gpu --autoplay-policy=no-user-gesture-required
--use-fake-device-for-media-stream --use-fake-ui-for-media-stream`.
Always assert there are no `pageerror`/console errors after UI changes.

## Gotchas learned
- Chrome clamps an oversized grid item to the start edge, so centering the scaled canvas
  needs absolute positioning (`left/top 50%` + translate), not `place-items:center`.
- Footswitch LED ring must be a sibling layer with `z-index:0`; `z-index:-1` hides it
  behind the chassis.
- Worklet parameters are read with `AudioWorkletNode.parameters.get(name)`; a wrong
  node path silently throws `Cannot read properties of undefined (reading 'node')`.
- A DC blocker outputs the high-passed state (`y[n] = x[n] - x[n-1] + R·y[n-1]`);
  outputting `x - y` instead mutes the stage by ~20 dB.
