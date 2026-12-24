# AGENTS.md — repository knowledge

## What this repo is
`ALTOMAGIC` is a **native Android app** (`com.altomedia.altomagic`, minSdk 26, fixed
landscape 16:9) that implements `Brief.txt`: a TRRS 3.5 mm headset-jack guitar multi-FX
processor with a hardware-style panel drawn on a canvas.

* `app/` — the Android app (Kotlin UI + C++/NDK DSP).
* `prototype-web/` — the earlier web prototype, kept only as a visual reference.
* `Brief.txt` — PRD & technical spec. `tampilan aplikasi.jpg` — panel reference artwork.

## Build & test
```bash
export ANDROID_HOME=$HOME/android-sdk
$HOME/gradle-8.9/bin/gradle :app:assembleDebug     # or ./gradlew
$HOME/gradle-8.9/bin/gradle :app:testDebugUnitTest
```
Toolchain: JDK 21, SDK platform 34 + build-tools 34.0.0, NDK 26.1.10909125, CMake 3.22.1,
Gradle 8.9. Oboe comes from Maven (prefab), Play Core `app-update:2.1.0`.

Gradle builds take ~2-3 min on a cold native build; run long commands in the background and
poll the log (`nohup ... > /tmp/build.log 2>&1 &`).

## Native DSP (`app/src/main/cpp`)
* `dsp/Params.h` — `ParamStore` of atomics. **Param ids are ordered per module**, and the
  module order (`gate, comp, drive, amp, mod, delay, reverb, wah, global`) must match
  `model/Modules.kt`. JNI maps `(module, param)` to an id with a base table.
* Parameter values are **physical units** (dB, ms, Hz, %, Q), never 0..100 normalised,
  because the same numbers are shown on the LCD.
* `dsp/Chain.h` runs mono modules with bypass cross-fades and stereo time effects with
  wet-only bypass (trails). Metering values are read by JNI once per UI frame.
* `AudioEngine.cpp` opens two Oboe streams (input mono + output stereo) and moves audio
  through `FloatRing`; do not switch to `Direction::FullDuplex` — Oboe 1.8 only has
  Input/Output.
* Host-side sanity check without a device: compile the headers with g++ and drive
  `am::Chain` with a sine (`-I app/src/main/cpp`).

## Kotlin UI
* `ui/PanelView.kt` — entire panel in a **1920x1080 design space**, scaled with
  `min(w/1920, h/1080)`. Static chassis is cached in a 1920x1080 bitmap; dynamic layers
  redraw at ~30 fps. Geometry (knob/foot/nav/legend hit boxes) is rebuilt in
  `onSizeChanged`. Touch coordinates must be converted back with `(x - offX) / scale`.
* `model/Modules.kt` — single source of truth for knobs (min/max/default/unit/log curve)
  and the 26 footswitches. `model/Preset.kt` stores per-module `FloatArray`s.
* `model/PresetRepository.kt` — reads `assets/presets.json` (594 slots), keeps user presets
  and favourites in `SharedPreferences("altomagic")`, and generates deterministic presets
  for slots that are not curated.
* Overlays are plain `Dialog`s styled by `ui/UiKit.kt` (`UiKit.sheet(...)`, trailing lambda
  is the close handler — `onClose` is the last parameter).

## Module system (16 FX blocks + global)
* `model/Modules.kt` is the single source of truth: module order **must** match
  `ModuleIndex` in `cpp/dsp/Params.h`, and each module owns a contiguous `ParamId` block
  (`kBase` / `kParamCount` in Params.h) so JNI maps `(module, param)` without a table.
* `ParamDef` carries unit, range, default, log scaling and `primary`. Plates show only
  primary knobs (max 8 cells); the console popup shows every knob.
* Three decks of 8 FX plates (`Modules.PAGES`, 23 blocks after the gate moved under
  POWER); `Modules.GLOBAL` is pinned next to the deck on every page. `PanelView.deckPage` rebuilds geometry and the static layer, and
  `Modules.bottomFoot(page)` remaps the 8 FX footswitches to the visible deck.
* Each plate header has a small console button (`navs` entry `settings:<id>`); it opens
  `ui/ModuleSheet.kt` (big `KnobView`s, mode chips, ON/BYPASS pill, MIX highlight).
* `Preset.fromJson` pre-fills every module with factory values, so presets written before
  a module existed still load; legacy ids are migrated through `ModuleDef.legacyIds`
  (the old `mod` block became `chorus`).

## OTA
* `ota/manifest.json` (repo root, published to `main`) is the channel the app polls;
  `app/src/main/assets/ota_manifest.json` is the offline snapshot. Both carry
  `latest`/`notes`/`packs`/`url`; bump `latest` to advertise a build.
* `UpdateManager.checkAutomatically(force)` answers at once from the last known
  manifest (`ota_cached_manifest`, falling back to the bundled snapshot) and only then
  refreshes over the network, throttled to 60 s. The sheet is NOT suppressed: while the
  install is older than `latest` it pops on every launch (NANTI just closes it —
  `ota_postponed_version` is recorded but never used as a gate).
  `MainActivity` calls it ~1.2 s after `onCreate` and again on resume.
* `ota/ApkUpdater` downloads the APK in-app with progress, verifies it is a real package
  (`AndroidManifest.xml` + `classes.dex` + matching package) and installs through a
  FileProvider (`${applicationId}.updates`, `res/xml/updates_paths.xml`). `downloadAny`
  walks a candidate list: manifest `apk` → GitHub release asset → the APK committed in
  `ALTOMEDIA/ALTOMAGIC-release.apk`. Never opens a browser (`ApkUpdaterTest` guards it).
  Without `REQUEST_INSTALL_PACKAGES` it opens the "install unknown apps" screen and
  `MainActivity.onResume` finishes the queued install.
* The dialog cannot attach without window focus, so `showOta` parks the update in
  `pendingOta` and re-shows it on the next resume.
* `buildOtaSheet(...)` returns the sheet view so render tests can draw it (see
  `OtaTest`), and OTA tests must run with `@GraphicsMode(NATIVE)` or the canvas stays
  blank.

## Visual verification without an emulator
There is no KVM in this container, so use Robolectric native graphics:
`PanelRenderTest` / `ActivitySmokeTest` draw the views to a bitmap and write PNGs to
`/tmp/panel-render.png`, `/tmp/panel-deck2.png`, `/tmp/console-<id>.png`,
`/tmp/panel-render-page.png`, `/tmp/splash-render.png`.
Inspect those after any layout change.

## Signing & identity
* `keystore.properties` (git-ignored) holds `storeFile/storePassword/keyAlias/keyPassword`
  for `ALTOMEDIA.jks` (alias `kdsmedia`, DN `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA,
  L=Karawang, ST=Jawa Barat, C=ID`, 10000 days). Both files must stay out of git; the
  release build falls back to the debug key when the properties file is missing.
* `BuildConfig.VERSION_NAME/VERSION_CODE/BUILD_TIME/APP_VENDOR/APP_CITY` feed the rail
  version label, the splash build line and the About sheet.

## Gotchas
* `git push` is blocked (403) and the session token is read-only, so the Git Data API is
  rejected too (`Resource not accessible by integration`). Commit locally and report; a
  token with `Contents: write` is required to publish.
* The panel must letterbox on non-16:9 screens; never assume the view size equals 1920x1080.
* `Preset.fromJson` accepts both array and object shaped `params` (the web prototype wrote
  objects keyed by param id).
* Keep `assets/presets.json` untouched: the bank layout (1-3 curated, 4-99 generated) is
  part of the product.
* Robolectric render tests use `w1920dp-h1080dp-land-mdpi` so 1 dp = 1 px and the
  screenshots match the 1920x1080 design space; with `xhdpi` the dialogs are sized from
  `displayMetrics` and overflow the test bitmap.
* Sheets expose `build(context) { onClose }` so tests can render them without a
  `ViewRootImpl` (a `Dialog` decor cannot be laid out outside a window).

## Icons and artifacts (updated 2026-12-24)

- `tools/draw_icon_master.py` renders `ALTOMEDIA/branding/altomagic-icon-source.png`
  (1024 master: neon plate, gauge ring, glowing A, guitar neck, waveform).
- `tools/make_icons.py <master>` writes every density: legacy 48/72/96/144/192,
  round variants, adaptive layers 108/162/216/324/432, plus
  `ALTOMEDIA/play-store-icon-512.png` and `play-store-feature-graphic-1024x500.png`.
- Adaptive XML lives in `mipmap-anydpi-v26` and `mipmap-anydpi-v33`; both declare
  background + foreground + `<monochrome>` (`drawable/ic_launcher_monochrome.xml`).
  `SAFE_ZONE = 80/108` keeps the plate border inside every launcher mask.
- In-app branding is the same image: `drawable-nodpi/altomagic_logo.png` (masked
  artwork, written by `make_icons.py`) is drawn through `ui/Logo.kt` on the splash,
  next to the panel wordmark, and in every sheet header (`UiKit.sheet`). Never redraw
  the mark by hand — `BrandingTest` asserts the artwork is painted and every density
  ships.
- `ALTOMEDIA/` holds the 1.2.0 APK, debug APK and AAB; `.gitignore` re-includes
  `!ALTOMEDIA/*.apk` and `!ALTOMEDIA/*.aab`.
- `ALTOMEDIA.jks` + `keystore.properties` are committed at the owner's explicit
  request (public repo — treat the key as compromised and rotate before Play).
- Module popups group pots into MIX / OUTPUT and PARAMETER; each `ModuleDef`
  declares `mixIds`, so the mix pot count follows the real pedal.

## 1.3.6 panel keys and preset scrolling (2026-12-24)
* TUNER and TEMPO are **panel keys**, first in the stack on each side of the LCD
  (`tuner` left, `tap` right). They left the foot row on purpose: `Modules.TOP_FOOT` is
  now BANK DOWN/UP, SCENE 1-4 and the four CTRL keys.
* The PRESET popup key is gone (`PresetManagerSheet` deleted with it). Presets are
  reached only by the three keys under the display: `presetPrev`, `presetOff`,
  `presetNext`. `MainActivity.stepPreset` walks `BANK_COUNT * SLOTS` as one list, so the
  arrows cross bank borders and wrap at both ends.
* Holding either arrow repeats: `PanelView.startRepeat` waits 420 ms, then steps every
  70 ms until the finger lifts. A repeat suppresses the single step on ACTION_UP.
* Side stacks hold four keys each (`MENU_H` 56, `MENU_GAP` 12) and span the LCD height
  exactly; the transport row under the display is three keys of `LCD_W / 3`.
* `toast()` keeps one Toast instance and cancels it before showing the next, so a held
  arrow does not queue a minute of messages.

## 1.3.5 gate strip and demo string (2026-12-24)
* The gate is `alwaysOn` in `Modules.kt`, so it has **no deck plate and no footswitch**;
  its three primary potentiometers (threshold, decay, sens) are drawn in `gateRect`
  directly under POWER, and the chevron on that strip header opens the full console
  (`settings:gate`) where attack, hold and depth live. `PanelView.GATE_DECK` (-2) keeps
  those knobs out of the deck's `KnobHit` space.
* `Gate` (`dsp/Modules.h`) detects through a **40 Hz** highpass. The old 110 Hz sidechain
  pulled the envelope down on low notes, so the gate closed early and chopped the tail.
  Attack, hold and depth are real parameters; depth sets the closed-gain floor
  (`1 - depth`), so 100 % mutes and 0 % is transparent.
* `DemoString` (`dsp/Chain.h`) is a Karplus-Strong whose excitation is a pick-shaped
  burst, not white noise: noise is what made every plucked note end in a hiss. Inside the
  loop: one-pole damping (highs die first), a DC blocker, per-pass decay gain and pitch
  compensation, `period_ = lround(sr/f)`. It stops at -80 dBFS, so no click.
* `Preset.setValue` grows a short parameter array with defaults, so a preset stored before
  a module gained knobs still accepts writes to the new ones.
* `ApkUpdater` uses a 30 s socket-inactivity read timeout: a dead mirror fails over in
  half a minute, while a slow-but-alive download never trips it. `OtaDownloadLiveTest`
  waits 300 s for that reason.

## 1.3.1 sound and OTA fixes (2026-12-24)

* The master stage is unity again (`MasterVol / 100 * phone taper`). The 1.2.1
  "loudness curve" (`pow(x, 1.35) * 2.5`) pushed every patch into `tanh`, which is
  why all effects sounded crushed. The limiter is now a soft knee at 0.80: unity
  below it, `tanh` shoulder above, so clean patches stay clean.
* `dsp/Oversample.h` is the only oversampler. Its 8th-order Butterworth filters sit
  at `0.42 * baseRate`; the old ones sat at `0.42 * oversampledRate` (80 kHz at 48 kHz)
  and rejected nothing, so the shapers' harmonics folded back as fizz. Drive,
  Distortion, Fuzz and Amp all use it now; Amp and Fuzz had no oversampling at all.
* `AudioEngine` grows the Oboe buffer when `getXRunCount()` climbs, and the input ring
  only re-aligns on a real overflow (the old margin faded every callback).
* `AudioSettings` defaults to 0 dB input gain and 72 % volume so the stage never
  hits the limiter; `applyGainStaging()` also runs after `loadPreset`.
* OTA: `ApkUpdater` follows redirects by hand, retries each mirror once, reports the
  mirror in the status line and falls back to "BUKA DI BROWSER". Mirrors are
  raw.githubusercontent, github.com/raw, jsDelivr and the release asset.
* `tools/dspcheck.cpp` runs the host-side checks: level/THD, aliasing per shaper and
  chain cost. Run it after touching anything in `cpp/dsp`:
  `g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck`

## 1.3.0 behaviour (2026-12-24)

* `SettingsSheet` is the full SETING page, in mockup order: Koneksi audio (live status,
  HUBUNGKAN/PUTUSKAN, INPUT/OUTPUT device names, CEK ULANG PERANGKAT), Routing & latency
  (input/output route, 44.1/48 kHz, buffer AUTO/LOW/AMAN), Gain & level (input gain dB,
  output volume %, `LevelMeters`), Noise & hum control (gate master locked on, hum filter
  OFF/50/60/AUTO, notch depth, rumble 70 Hz, limiter), Panduan koneksi (7 steps),
  Tentang aplikasi (+ HAPUS SEMUA PRESET SIMPANAN), then Control/Calibration/Backup/
  Legal/OTA.
* `audio/AudioSettings` owns those values in `SharedPreferences("altomagic.audio")` and
  pushes them into `AudioEngine`; input gain maps to the global `InputTrim`, output volume
  to `MasterVol`, and both are re-applied after every `loadPreset` so the settings win.
* Native side: `humDepth` (dry/notch mix), `rumble` (70 Hz high-pass) and `limiter`
  (tanh soft clip vs hard clamp) are real DSP switches, exposed via `nativeSetHum(depth)`,
  `nativeSetRumble`, `nativeSetLimiter`.
* Preset rows follow the mockup: accent bar, name, genre sentence, chain dots, genre chip.

## 1.2.6 behaviour (2026-12-24)

* `PedalPickerSheet` ("PILIH PEDAL") lists every module in chain order as
  `NAME · CODE`; `ModuleDef.code` holds the printed model (NG-9, CP-2, AW-1, OD-1,
  DS-3, FZ-4, CH-5, FL-6, PH-7, TR-8, EQ-3, DL-4, RV-7, CB-1, plus SG-2/BO-1/AM-1/
  EX-1/OC-2/VB-2/RT-1/RM-1/BC-1/DB-2/MX-0 for our extra blocks). `ModulesTest`
  pins the fourteen requested pedals, so a rename or a dropped module fails loudly.
* The transport row under the LCD is four keys: ◀ / OFF / ▶ / O. The `O` key
  (`navs` action `pedals`) opens the picker; a row tap opens that module's console.

## 1.2.5 behaviour (2026-12-24)

* Panel layout: the display owns the centre of the panel (`LCD_W = 860` in the 1920
  design space, y 44..306). Menu keys flank it — MENU/EDIT/SAVE on the left,
  PRESET/◀PAGE/PAGE▶ on the right — and the preset transport (◀ OFF ▶) sits directly
  under it, so the foot rows are FX switches only (`Modules.bottomFoot` no longer
  appends `PRESET_TRANSPORT`; the transport is a `navs` action now).
  `LayoutTest` taps the real coordinates, so moving anything breaks loudly.
* Surfaces are lifted one step (`Palette.CHASSIS/DECK/PANEL`, `UiKit.BG/CARD/STROKE`)
  because the old near-black chassis made labels unreadable.
* `Modules.ALWAYS_ON_ID = "gate"`: `Preset.isOn` always reports true for the gate and
  `setOn` ignores it, so no preset, footswitch or module sheet can bypass the noise
  gate; the UI says "ALWAYS ON" and the footswitch explains itself with a toast.
* OTA primary action is a full-width "UNDUH & PASANG vX" button that shows the live
  percentage and closes the sheet once the system installer opens.

## 1.2.4 behaviour (2026-12-24)

* Every icon and logo is the supplied artwork; splash, panel badge, sheet headers and
  the About sheet all render `altomagic_logo.png` via `Logo.draw`.
* OTA: popup on every launch while outdated, in-app download with progress bar, then
  the system installer. A downloaded package older than `latest` is refused
  (`ApkUpdater.meetsVersion`) so a stale mirror cannot cause an update loop.
  Version 1.2.4 / versionCode 7.

## 1.2.1 behaviour (2026-12-24)

- Preset transport `PRESET_TRANSPORT` (prev/off/next) is the only preset selector; the
  bottom row is 8 FX switches + 3 transport switches. `MainActivity.stepPreset` wraps
  slots inside the bank, `presetOff()` clears every FX module, `releasePreset()` runs
  before any FX toggle, so preset and manual mode never overlap.
- `PanelView.designW` widens the 1920x1080 design space on screens wider than 16:9;
  right-anchored hardware uses `designW - offset` and `encoderCx()`.
- `Chain::blendWet` crossfades with `a_` (the module input), not `dry_`. Never blend a
  pedal's wet signal with the raw guitar.
- `Gate` = band-limited detection (2x HP 110 Hz) + 50 ms hold + smooth gain; hum notches
  are f/2f/3f at Q 22-26 behind a 16 Hz DC blocker.
- `AudioEngine` pins ring occupancy to `max(numFrames, 2*burst)` with a 64-sample fade
  after a resync, and clamps the input buffer to two bursts.
- Master gain is `pow(vol, 1.35) * 2.5` before `tanh`.
