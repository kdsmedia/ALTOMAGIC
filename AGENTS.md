# AGENTS.md — repository knowledge

## What this repo is
`ALTOMAGIC` is a **native Android app** (`com.altomedia.altomagic`, minSdk 26, targetSdk 36,
landscape 16:9 requested - Android 16 ignores the lock on large screens) that implements `Brief.txt`: a TRRS 3.5 mm headset-jack guitar multi-FX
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
Toolchain: JDK 21, SDK platform 34 + build-tools 34.0.0, NDK 27.0.12077973 (AGP 8.7.3 default), CMake 3.22.1,
Gradle 8.9. Oboe comes from Maven (prefab), Play Core `app-update:2.1.0`.

The sandbox is rebuilt from scratch sometimes and `$HOME/android-sdk` comes back empty. To
restore it: `apt-get install -y openjdk-21-jdk-headless unzip`, unpack
`commandlinetools-linux-*_latest.zip` into `$HOME/android-sdk/cmdline-tools/latest`, then
`sdkmanager --licenses` and `sdkmanager --install "platform-tools" "platforms;android-34"
"build-tools;34.0.0" "ndk;27.0.12077973" "cmake;3.22.1"`. `./gradlew` downloads Gradle 8.9
and the dependencies itself, so no pre-seeded `$HOME/gradle-8.9` is required. A reset also
wipes `$HOME/.openhands/git-credentials` and leaves `.git/config` pointing at the old
`store --file=$HOME/.git-credentials` helper, so `git push` starts asking for a password:
restore `credential.helper` to the `git-credential-helper github-2` script and
`credential.username` to `x-access-token`. Note the minted token is read-only for contents
unless the GitHub App installation has write access - check before promising a release.

Gradle builds take ~2-3 min on a cold native build; run long commands in the background and
poll the log (`nohup ... > /tmp/build.log 2>&1 &`).

## Native DSP (`app/src/main/cpp`)
* `dsp/Params.h` — `ParamStore` of atomics. **Param ids are ordered per module**, and the
  22-module order (`gate, comp, wah, swell, booster, drive, dist, fuzz, preamp, cab, eq,
  pitch, harmonist, chorus, flanger, phaser, tremolo, delay, tapeecho, reverb, spring,
  global`) must match
  `model/Modules.kt`; `NativeContractTest` parses this header and fails the build if they
  drift. JNI maps `(module, param)` to an id with the `kBase`/`kParamCount` tables, and
  `TypeSlot` (18 slots) maps `(module mode)` to `ParamStore::type`.
* `dsp/Studio.h` — the 1.4.0 blocks: `Preamp`, `Harmonist`, `TapeEcho`, `PingPong`,
  `SpringReverb`, `ShimmerReverb`, `CabIr` (192-tap FIR convolution), `GraphicEq7`,
  `LimiterMax`, `FxSendReturn` (the class is `FxSendReturn` because the `SendReturn`
  enumerator in Params.h shadows the name).
* Parameter values are **physical units** (dB, ms, Hz, %, Q), never 0..100 normalised,
  because the same numbers are shown on the LCD.
* `dsp/Chain.h` runs mono modules with bypass cross-fades and stereo time effects with
  wet-only bypass (trails). Metering values are read by JNI once per UI frame.
* `AudioEngine.cpp` opens two Oboe streams (input mono + output stereo) and moves audio
  through `FloatRing`; do not switch to `Direction::FullDuplex` — Oboe 1.8 only has
  Input/Output.
* **Anti-noise contract** (do not weaken): the input stage runs a DC blocker, a fixed
  75 Hz high-pass and the 50/60 Hz notch; the output runs a DC blocker and a soft limiter
  that tops out at 0.92. Every feedback path is clamped, every recursive state passes
  through `flushDenorm()` (1e-15), and `Biquad`/`OnePole` flush internally.
* Host-side check without a device:
  `g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck`
  — it asserts level/THD, aliasing < 5 %, hum 40 dB under the note, zero DC offset, exact
  silence after the tails, 30/30 modules bounded at extreme settings, and < 15 % CPU.

## Kotlin UI
* `ui/PanelView.kt` — entire panel in a **1920x1080 design space**, scaled with
  `min(w/1920, h/1080)`. Static chassis is cached in a 1920x1080 bitmap; dynamic layers
  redraw at ~30 fps. Geometry (knob/foot/nav/legend hit boxes) is rebuilt in
  `onSizeChanged`. Touch coordinates must be converted back with `(x - offX) / scale`.
* `model/Modules.kt` — single source of truth for knobs (min/max/default/unit/log curve)
  and the 26 footswitches. `model/Preset.kt` stores per-module `FloatArray`s.
* `model/CuratedPresets.kt` — the shipped library: **13 amplifier patches in two banks**
  (01-A .. 02-C, the rest of the 2 x 10 grid empty for the player), converted from the
  reference AmpliTube collection by `tools/import_amplitube.py`. There is no preset asset
  any more.
* `model/PresetRepository.kt` — serves `CuratedPresets` (user saves override a slot) and
  keeps user presets and favourites in `SharedPreferences("altomagic")`.
* Overlays are plain `Dialog`s styled by `ui/UiKit.kt` (`UiKit.sheet(...)`, trailing lambda
  is the close handler — `onClose` is the last parameter).

## Module system (27 pedals + gate + global)
* `model/Modules.kt` is the single source of truth: module order **must** match
  `ModuleIndex` in `cpp/dsp/Params.h`, and each module owns a contiguous `ParamId` block
  (`kBase` / `kParamCount` in Params.h) so JNI maps `(module, param)` without a table.
* `ParamDef` carries unit, range, default, log scaling and `primary`. Plates show only
  primary knobs (max 8 cells); the console popup shows every knob.
* 155 knobs, 15 mode slots. The board is **27 pedals, fourteen to a row**
  (`Modules.PEDALS`, `Modules.PEDALS_PER_ROW`);
  `Modules.deck(index)` returns the selected pedal's plate plus `Modules.GLOBAL`, and
  `PanelView.pedalIndex` + `stepPedal(delta)` (wrap-around over `Modules.PEDALS.size`)
  rebuild geometry and the static layer. Every pedal has its own footswitch on the board,
  so there is no deck-to-footswitch remapping any more.
* The gate (NG-9) is always on and is not a pedal: its three knobs live in a strip under
  the POWER key (`PanelView` `gateRect`), and the model keeps the gate out of `PEDALS`
  so the board only counts real pedals.
* Each plate header has a small console button (`navs` entry `settings:<id>`); it opens
  `ui/ModuleSheet.kt` (big `KnobView`s, mode chips, ON/BYPASS pill, MIX highlight).
* `Preset.fromJson` pre-fills every module with factory values, so presets written before
  a module existed still load; legacy ids are migrated through `ModuleDef.legacyIds`
  (the old `mod` block became `chorus`, the old `amp` block became `preamp`/AP-5).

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

## Preset levels
* `model/PresetLevels.kt` holds one measured dB trim per preset, applied as a master gain
  (`presetTrimDb`) before the safety limiter. The engine clamps it to -6 .. +6 dB on
  purpose: more than that pushed quiet patches into the limiter and made them crackle.
* Regenerate after touching `CuratedPresets`: run `PresetDumpTest` (writes
  `/tmp/altomagic-presets.json`), build `tools/presetcheck.cpp`
  (`g++ -O2 -std=c++17 -I app/src/main/cpp tools/presetcheck.cpp -o /tmp/presetcheck`),
  then set `trim = target - rms` per preset with `target = -13.5` and clamp to +-6.
  The 1.5.2 library measures **-14.5 .. -12.5 dBFS RMS (2.0 dB window), peak 0.919**.
* Recipes must carry their own gain staging (boosters after a wah, cab level, drive
  volume). If a family lands more than 6 dB below the rest, fix the recipe - do not widen
  the trim clamp.

## DSP harness without a device

`dsp/*.h` are plain C++17 with no Android dependency, so a single file can run a
class on the host:

```bash
g++ -std=c++17 -O2 -I app/src/main/cpp /tmp/check.cpp -o /tmp/check && /tmp/check
```

Feed a sine, assert the pedal changes the signal, stays finite and holds the
ceiling; that is how the 1.5.6 modules were verified before any Gradle build.

## Visual verification without an emulator
There is no KVM in this container, so use Robolectric native graphics:
`PanelRenderTest` / `ActivitySmokeTest` draw the views to a bitmap and write PNGs to
`/tmp/panel-render.png`, `/tmp/panel-deck2.png`, `/tmp/console-<id>.png`,
`/tmp/panel-render-page.png`, `/tmp/splash-render.png`.
Inspect those after any layout change.

## Signing & identity
* `keystore.properties` (git-ignored) holds `storeFile/storePassword/keyAlias/keyPassword`
  for `ALTOMEDIA/ALTOMAGIC-keystore.jks` (alias `kdsmedia`, DN `CN=ALTOMEDIA, OU=Developer,
  O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID`, 10000 days). The build falls back to the
  debug key when the properties file is missing.
* `BuildConfig.VERSION_NAME/VERSION_CODE/BUILD_TIME/APP_VENDOR/APP_CITY` feed the rail
  version label, the splash build line and the About sheet.

## Gotchas
* **Every update must be pushed** (owner's standing order, 2026-12-24). Commit, then
  `git push origin main` in the same turn — never leave a release sitting only locally.
  Pushing is also what publishes the OTA channel, because `ota/manifest.json` and
  `ALTOMEDIA/ALTOMAGIC-release.apk` are read from `main`.
* **Every build produces an APK *and* an AAB, and the OTA channel is stamped in the same
  turn** (owner's standing order, 2026-12-29). A build that is not copied to
  `ALTOMEDIA/` with a matching `sha256` in `ALTOMEDIA/version.json` and `ota/manifest.json`
  leaves the app offering the previous release, or offering nothing. One command does it:
  `./gradlew :app:assembleRelease :app:bundleRelease && python3 tools/publish_release.py`,
  and `python3 tools/publish_release.py --check` must exit 0 before the push. The tool
  copies both artifacts, stamps both manifests, refuses a bundled
  `assets/ota_manifest.json` that disagrees or carries a hash, and verifies every
  `packs[].sha256` against the file.
* If a push is refused, retry with the refreshed credential
  (`git remote set-url origin https://${GITHUB_TOKEN}@github.com/kdsmedia/ALTOMAGIC.git`)
  and report the exact error only if that also fails.
* The panel must letterbox on non-16:9 screens; never assume the view size equals 1920x1080.
* `Preset.fromJson` accepts both array and object shaped `params` (the web prototype wrote
  objects keyed by param id).
* The bank layout is code now (`CuratedPresets`): 2 banks x 10 slots, 13 patches. Keep the
  patch list and `Modules.SLOTS` in step with `Modules.BANK_COUNT`.
* Presets are shipped as code, not as an asset: `assets/presets.json` was deleted in 1.4.0
  (it was 574 KB of 594 procedurally generated slots).
* Robolectric render tests use `w1920dp-h1080dp-land-mdpi` so 1 dp = 1 px and the
  screenshots match the 1920x1080 design space; with `xhdpi` the dialogs are sized from
  `displayMetrics` and overflow the test bitmap.
* Sheets expose `build(context) { onClose }` so tests can render them without a
  `ViewRootImpl` (a `Dialog` decor cannot be laid out outside a window).
* Robolectric downloads `android-all-instrumented` on first use. If Maven Central answers
  429 for the sandbox IP, fetch the same artifact from the GCS mirror
  (`https://maven-central.storage-download.googleapis.com/maven2/...`) and drop it in
  `~/.m2/repository/org/robolectric/android-all-instrumented/<version>/`; otherwise every
  render test dies in `MavenArtifactFetcher` with an IOException that has nothing to do
  with the code under test.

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
- `ALTOMEDIA/` keeps only the current build: `altomagic.apk` (the file `version.json`
  points at) and `ALTOMAGIC-release.apk` (the name the mirror URLs use), byte-identical.
  Old versions, debug APKs and AABs are deleted, not archived; `.gitignore` re-includes
  `!ALTOMEDIA/*.apk` and `!ALTOMEDIA/*.aab` for the next release.
- `ALTOMEDIA/ALTOMAGIC-keystore.jks` + `keystore.properties` are committed at the owner's
  explicit request (public repo — treat the key as compromised and rotate before Play).
  `.gitignore` ignores `*.jks` but re-includes that exact path.
- Module popups group pots into MIX / OUTPUT and PARAMETER; each `ModuleDef`
  declares `mixIds`, so the mix pot count follows the real pedal.

## 1.5.5 tap toggles, hold mixes, a bypassed pedal has no pots (2026-12-25)
* Owner spec (20 pedal): short press = ON/OFF, long press (about 500 ms) = open the pedal
  mixer, the mixer only opens for a pedal that is ON, and the potentiometers exist only
  while the pedal is ON - a bypassed pedal hides every knob, caption and type chip.
* `PanelView` arms a hold timer (`FOOT_HOLD_MS = 500`) on ACTION_DOWN for an FX switch whose
  pedal is on, and reports `onFootHold` when it elapses; ACTION_UP then declines to toggle.
  A hold on a *bypassed* pedal is inert: it does not open the mixer and does not switch the
  pedal on, because a long press must never double as a short one.
* `MainActivity.onFootHold` opens the same `ModuleSheet` the plate chevron opens, so there
  is one console per pedal, not two.
* The deck draws pots, ticks, captions and type chips only for `preset.isOn(module.id)`;
  a bypassed plate gets `drawBypassedPlates` ("BYPASS · POTENSIO DISEMBUNYIKAN"). Knob hits
  are filtered the same way, so a drag where a pot used to be writes nothing. Values are
  never cleared: switching the pedal back on restores every pot where it was.
* `ModuleSheet` gained a 1000-step precision slider under every knob (same parameter, two
  way sync), RESET moves both, and switching the pedal off from the popup closes it.
* Guards: `LayoutTest.aQuickTapBypassesThePedal`, `holdingAnActivePedalOpensItsMixer-
  WithoutBypassingIt`, `holdingABypassedPedalStaysInert`, `PanelRenderTest.
  aBypassedPedalHidesItsPotentiometers` (drag hits nothing), `PanelRenderTest.
  bypassedPlateLosesItsKnobs` (counts amber arcs at the five pot centres: 5 on, 0 off).
  All five fail when their guard is removed.
* Spec items still open, in the order they were scoped: three pedals the list names but the
  panel does not have yet (VIBRATO, ACOUSTIC SIM, ROTARY - added in 1.5.6), a per-pedal
  preset bank (added in 1.5.37), and a
  user-reorderable signal chain (the C++ chain order is still compile time, `kModuleCount`).
  The gate stays always-on by owner decision; the spec asks for it to be switchable.

## 1.5.41 release: every pedal leaves at unity, and the library stops riding the limiter (2026-12-27)

Owner report: fifteen pedals came out quieter than the rest (wah, shell, cab, eq, delay, rev,
tape, trem, zenm, phaser, flanger, chorus, harm, borve, pitch), pitch was dirty on top of
quiet, and playing produced "kretek-kretek".

* **Measured, not guessed.** `tools/modulelevel.cpp` (new) runs one module at a time at the
  factory defaults over a plucked low E and prints its level against the bypassed chain,
  plus a wet-only run with every MIX pot open. That table is what the make-ups below come
  from; nothing was set by ear.
* Two real mapping bugs: `Chorus.updateTone` was called with a 0..1 value but added only
  130 Hz over the whole travel (1.2 kHz .. 1.33 kHz), and the octaver did the same at
  900 .. 960 Hz. Both pedals were therefore dark **and** quiet. Chorus is now 1.5 .. 12.5 kHz,
  the octaver 2 .. 12 kHz.
* Make-ups (wet tap, so a pedal switched on is never quieter than the pedal it replaced):
  wah 1.7 + 0.5 Q, swell `0.45 + level * 0.75`, cab `kMakeup` 0.599 -> 0.90, chorus 1.6,
  flanger 1.42, tremolo `1 / (1 - depth/2)` (the mean of the swing), ring mod 1.7, spring 1.25,
  rotary 1.3, vibrato 1.12, harmonist 1.5, bitcrush 1.35, delay tap 1.22, reverb wet 0.33.
  `modulelevel` now shows every pedal inside +-2.5 dB of unity at its defaults.
* Octaver rewrite: the divider is fed a 1.2 kHz band-limited copy (harmonics used to chatter
  it) and its square is rounded by a 1.8 kHz pole, so the sub is exactly one octave, warm
  instead of buzzy, and its level follows the envelope. A four-tap granular shifter was tried
  first and rejected: every multi-tap variant pulled the pitch (110 Hz came out as 120), which
  is worse than the buzz.
* **The crackle was the limiter.** `presetcheck` showed every preset in the library peaking
  at 0.919, i.e. sitting on the 0.92 ceiling: the soft limiter was compressing every note.
  `PresetLevels` is now measured against two rules, RMS -16 dBFS **and** peak under -3 dBFS,
  so the median patch peaks around 0.5 and the highest is 0.78. The engine trim window is
  -24 .. +12 dB (it was -9 .. +6) because a family can sit 10 dB off the rest and the
  measurement, not the recipe, has to set the level.
* The EXPERIMENTAL/SPECIAL FX recipes were driving the 12AX7 preamp into its tanh (9 dB
  booster on top): booster gain 0.58 -> 0.34 norm and preamp gain 0.24 -> 0.16. That family
  was the only one still clamping at the ceiling, and saturated 12AX7 is exactly the coarse
  edge the owner heard on ambient patches.
* Two more anti-noise guards: `Chain::inputGuard` (unity below 0.90, tanh shoulder to 0.995)
  before the first filter, so a hot phone microphone cannot hard-clip the biquads, and the
  ring re-alignment ramp is a 256-sample raised cosine instead of a 96-sample linear fade.
* `tools/presetcheck.cpp` had stale module/type tables (22 ids against 29 modules); the
  missing entries were nullptr and comparing an id against one segfaulted. Both tables now
  name every module and type slot.
* dspcheck: aliasing < 1 %, hum -75 dBFS under the note, DC zero, 29/29 modules bounded,
  5.9 % of a desktop core. Library: 0 silent, 0 clipping, 0 ringing, 0 runaway, 0 noisy,
  rms median -16 dBFS. 165 unit tests green.
* Policy: publish **after** the release build exists. Running `OtaDownloadLiveTest` while
  `ALTOMEDIA/version.json` names a hash the mirror does not serve yet fails with a bare
  `AssertionError at line 63` and looks like a TLS fault; it is a publish race, not network.
* `app/src/main/assets/ota_manifest.json` also carries `version_name` / `version_code` /
  `title` / `description` beside `latest`. Bumping only `latest` leaves `UpdateManagerTest`
  and `OtaTest` comparing 1.5.4x against the old pair and failing.
* A second pass on the four pedals that were still 1-2.5 dB down (chorus 1.6 -> 2.0,
  flanger 1.42 -> 1.7, harmonist 1.5 -> 1.85, ring mod 1.7 -> 2.1), shipped as 1.5.42.
* versionCode 63 was 1.5.42; 1.5.43 (versionCode 64) is the full-audit build below.

### 1.5.44 — targetSdk 36 / Android 16 (2026-12-28)

Google Play now requires targetSdk 36 for new uploads, so the build moved up a level:
compileSdk and targetSdk 34 -> 36, build-tools 36.0.0, AGP 8.10.1, Gradle 8.11.1,
versionCode 65, versionName 1.5.44.

* **16 KB page size**: `app/src/main/cpp/CMakeLists.txt` links every target with
  `-Wl,-z,max-page-size=16384`. Verify with `zipalign -c -P 16 4 <apk>` (silent on success,
  exit 0) and `llvm-readelf -lW lib/<abi>/libaltomagic.so` (every LOAD must say `0x4000`).
  armeabi-v7a is 4 KB on purpose - devices with 16 KB pages are 64-bit only.
* **Edge-to-edge**: `MainActivity` no longer calls `systemUiVisibility`. It calls
  `WindowCompat.setDecorFitsSystemWindows(window, false)` and hides the bars through
  `WindowInsetsControllerCompat`; Android 15+ enforces edge-to-edge for targetSdk 35+.
* **Predictive back**: `android:enableOnBackInvokedCallback="true"` in the manifest. There
  is no `onBackPressed` override, so nothing else was needed.
* **Orientation**: Android 16 ignores `screenOrientation` on large screens (>= 600 dp).
  `PanelView` already draws in a fixed 1920x1080 design space scaled by
  `min(w/1920, h/1080)`, so portrait only adds letterbox bands; `PanelRenderTest`
  now pins that (`panelLetterboxesInPortraitWhereAndroid16IgnoresTheOrientationLock`).
* **Robolectric**: 4.14.1 and 4.15.1 refuse a targetSdk 36 manifest
  (`Package targetSdkVersion=36 > maxSdkVersion=35`) and the failure looks like a test
  configuration error, not a dependency problem. **4.16.1** is the first version that
  runs it.
* Shell trap: this sandbox has no `$HOME/gradle-8.9`; `./gradlew` downloads Gradle 8.11.1
  itself. `rsync` is not installed - copy trees with Python or `cp -a`.
* Release stamped 8,265,815 bytes / `4331d3af...d456b` (APK) and 7,057,405 bytes /
  `b145a829...ffd57f` (AAB); 166 tests pass, lint 0 errors / 103 style warnings.
  `ALTOMEDIA/version.json`, `ota/manifest.json` and the bundled asset all say 1.5.44 / 65.
  The bundled asset keeps `sha256: ""` and a `size_bytes` from the first staged build -
  the number describes the file it travels inside, so it can never match exactly.

### Release package tooling (PAKET RILIS APLIKASI)

The package is generated, not hand-edited. Three scripts live in `tools/`:

* `docrender.py <md> --subtitle TEXT [--cover] [--pdf] [--docx]` - markdown to PDF
  (reportlab) and DOCX (python-docx). Two trailing spaces in a line become a hard break;
  table columns are sized from their longest unbreakable token so a folder name like
  `03-PLAY-STORE-ASSETS` never splits mid-word. Toolchain: the sandbox python moved to
  `/usr/local/bin/python3` (3.13) and the distro packages were gone, so
  `python3 -m pip install "reportlab==4.3.1" python-docx pillow` is the bootstrap; keep
  reportlab pinned, the whole package was rendered with 4.3.1. To eyeball a page without
  poppler, `pip install pypdfium2` and `PdfDocument(path)[0].render(scale=1.2).to_pil()`.
* `render_package_docs.py` - re-renders every package `.md` that already has a PDF/DOCX,
  using the per-folder subtitle table.
* `audit_package.py [--write]` - counts files/empty files/placeholders/broken local HTML
  links, tests the zips, and with `--write` regenerates `00-DAFTAR-ISI.md` and the number
  table of `02-LAPORAN-AKHIR-PAKET.md`. The placeholder regex uses `\b...\b` so
  `mipmap-xxxhdpi` is not a hit.
* `build_archives.py` - rebuilds the three `11-BACKUP-ARSIP/*.zip` and refreshes their
  hashes in `MANIFEST-BACKUP.md` and `PANDUAN-PEMULIHAN.md`.
* `09-WEBSITE-BLOG/artikel/*.txt` is the article source now; there is no HTML stage and
  no `articles_to_txt.py` any more (deleted 1.5.51 at the owner's request). `04-LEGAL/*.txt`
  comes from `render_package_docs.py` via `md_export.write_txt`.

Order that keeps the numbers honest: edit md -> `render_package_docs.py` ->
`audit_package.py --write` -> re-render `02-LAPORAN-AKHIR-PAKET` -> `build_archives.py` ->
`audit_package.py` (read only). The index inside the docs zip can trail the zip's own size
by a few KB; that is expected, the archives are snapshots.

### 1.5.43 — full audit (2026-12-28)

The audit found three real defects, all fixed:

1. **`Gate::process` declared `closeThr` and never used it** - the hysteresis its own
   comment promised did not exist, so a decaying note chattered the gate at the open
   threshold (one more source of the "kretek" the owner heard). The gate now refreshes
   its hold while the envelope is above `closeThr = 0.55 * openThr` and only closes
   below it, so the tail decays without a chop. `-Wall -Wextra` is clean afterwards.
2. **`UpdateManager` Play Core listener was never unhooked** and the `when` had no
   branch for `CANCELED`, so cancelling the Play update left the OTA sheet on its
   spinner for ever. `finishInstall(ok)` now unregisters the listener (kept in
   `installListener`), treats CANCELED as failure, and the `startUpdateFlow` task gets
   a failure listener. `else -> Unit` keeps the switch lint-clean.
3. **The trim table was calibrated against the old gate**, so after the hysteresis
   change the library measured -24.1..-15.0 dBFS. It was re-measured and re-stamped:
   **rms -17.4..-16.0 dBFS (1.4 dB window), peak max 0.712**, `presetcheck` 0 silent /
   0 clipping / 0 ringing / 0 runaway / 0 noisy.

Audit evidence, all green: clean build from an empty `.cxx`/`build` (the sandbox home
was wiped mid-session, so the JDK, cmdline-tools, platform 34, build-tools 34.0.0,
NDK 27.0.12077973 and CMake 3.22.1 were reinstalled first - a stale prefab path in
`.cxx` makes `:app:clean` itself fail with "ninja: error: rebuilding 'build.ninja'",
delete `app/.cxx app/build` and rebuild); 165 unit tests; `lintRelease` **0 errors, 71
warnings** (all pre-existing: fixed-orientation panel, `DrawAllocation` in `onDraw`,
Indonesian literals in `SetTextI18n`, app-scoped `Trail` singleton, two unused colours,
newer library versions); JNI contract - 22 `external fun` and 22
`Java_..._NativeEngine_*` symbols in the shipped `arm64-v8a` library, none missing;
`dspcheck` all checks passed (hum -75.4 dBFS under a -24.5 dBFS note, DC 0, residual
exactly 0, 29/29 modules bounded, 5.8 % CPU); `modulelevel` every pedal inside
-2.5..+7.6 dB of unity; APK signed with the ALTOMEDIA certificate, versionCode 64.

* versionCode 64, 1.5.43, 8,266,551 bytes, sha256
  `6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786`.

## 1.5.40 release: three blocks on top, and a glass with no blocks in it (2026-12-27)

Two owner requests, one build: "mengapa di atas ada 4 freme blok? Seharusnya 3 dong, blok
tengah untuk lcd dan tombol kanan kirinya" and "jangan ada blok di dalam lcd, buat
tampilan lcd lebih realistis dinamis natural modern profesional dengan warna font yang
menarik dan icon yang sesuai", plus "fitur yang tidak ada sebaiknya kodenya dihapus".

* **The top row is three blocks.** `pageRect` now spans `navLeft - 6 .. brandRect.left - 8`
  and carries the menu keys, the display, the transport row and the page keys, so the row
  reads left block / centre block / right block. `navRect` is gone (frames, `blockFrames`
  and the geometry that placed it). Nothing that is tapped moved: the keys keep their own
  column maths, so `LayoutTest.menuX` (615) and `pageX` (1418) are unchanged.
* **No boxes inside the glass.** The two rounded chips (the selected pedal and the lit
  amber GLOBAL block) are gone. The read-out is now typographic and icon-led, with no
  filled shape anywhere:
  * header: a lamp + `BANK 01` on the left, `PRESET 01-A` + its lamp (mint when a preset
    is in charge, red on MANUAL) on the right;
  * the patch name at 36 px warm white, the tempo as `70 BPM` with a **metronome** whose
    needle leans with the beat and whose body lights on the downbeat (phase from
    `SystemClock.uptimeMillis()` and the preset tempo);
  * a hairline rule, then the state row: `● COMP ON │ ◆ GLOBAL ON` - lamps and a diamond,
    mint for ON, dim amber for OFF;
  * a second rule, the routing line (`COMP › GLOBAL` left, `HALAMAN 1/2 · URUT 1` right);
  * the chain read-out with a **chain-link icon**, the pedals joined by `›`, and a page
    icon + `PAGE 1/4` on the right;
  * at the bottom the glass's own **output meter**: `OUT` and `-12.0 dB` (red past -1 dB)
    over one 2-unit lit rule painted with a mint -> amber -> red gradient. The bar is the
    only fill in the display and it is the level, which is what makes the glass feel live.
* New helpers: `drawLcdLamp`, `drawMetronome`, `drawChainLink`, `drawPageIcon`,
  `drawDiamond`, `drawLcdRule` and `lcdWidth` (measures in the LCD's own type so an icon
  can sit beside right-aligned ink). Ink stays inside the amber family, the states are
  mint, the titles warm white: `Palette.LCD_TEXT / LCD_BRIGHT / LCD_DIM / LCD_ON`.
* **Paint-alpha trap, fifth time in this repo.** The output track is drawn at alpha 40 and
  the lit bar reuses the same `fill` paint: without `fill.alpha = 255` the gradient was
  modulated to 16 % and the bar vanished, and - because the LCD draws before the deck -
  the leftover alpha dimmed every pedal LED to a faint ring in the same frame. Every new
  helper now restores `fill.alpha` / `stroke.alpha` to 255 before it returns, and
  `drawLcdDynamic` clears both paints at the end.
* **Dead code removed** (41 symbols plus four strings): `drawKnobs`, `drawKnobTicks`,
  `drawKnobTicksAndLabels`, `drawStatusStatic`, `captionFor`, `bankTop`, `spectrumShader`,
  `spectrumShaderHeight`, `DECK_KNOB_BASE/RADIUS`, `LCD_W`, `MENU_W/H/GAP`; `Palette`
  surfaces (`CHASSIS_HI`, `DECK`, `PANEL`, `PANEL_HI`, `PLATE_TOP/BOTTOM/TEXT`, `LCD_BG`,
  `bodyType`, `fillPaint`, `strokePaint`); `Modules.byAnyId`, `isMovable`,
  `PRESET_TRANSPORT`; `Preset.storeScene`; `PresetRepository.deleteUser`,
  `toggleFavourite`, `genres`, `byGenre`, `search`; `AudioEngine.isSpeakerRoute`,
  `isHumEnabled`, `humFrequency`, `setDemoMode`; `ApkUpdater.isInstallable`;
  `UpdateManager.UpdateInfo.progressOnly`; `AppActions.versionLabel`; the unused
  `callbacks` local; `app_tagline`, `power_on`, `rotate_title`, `rotate_body`.
* Guards: `PanelRenderTest.theGlassIsRuledNotBoxed` (fewer than 2 500 amber pixels inside
  the glass, so the lit GLOBAL chip cannot come back; mint lamps and needle present; the
  level rule lights by more than 200 px when a level is fed through `meterPreview`) and
  `everyBlockWearsTheDisplaysFrame` (still blue left / magenta right on all 23 blocks).
  165 tests pass.
* Snapshots: `/tmp/panel-blocks.png`, `/tmp/panel-lcd.png`,
  `/tmp/lcd-done.png` (glass at 2x).
* versionCode 61, 8,265,693 bytes, sha256
  `1660a240028b381f2c8840d8318c1e927a7338b40ef186172ab43e554dfdc7c0`.

## 1.5.39 release: every block wears the display's frame (2026-12-27)

Owner request: "Sekarang buat semua blok menggunakan freme yang sama seperti freme lcd".

* `drawModuleFrame(c, r)` is the display's treatment extracted into one painter and worn
  by every block: cast shadow, dark body, the interior glass sunk one step with a **dark
  lip on top and a lit hairline at the bottom**, a gunmetal collar with a lit top lip, the
  **three-pass neon light pipe** (`11 / 5.5 / 2.2` under a 1 px white filament, the same
  `NEON_BLUE -> CYAN -> INDIGO -> VIOLET -> MAGENTA` gradient the glass has) and the two
  collar seams at each corner. It scales with the block: `cut = clamp(m * 0.076, 9, 26)`,
  `collar = clamp(m * 0.024, 5, 9)`, rail widths `* clamp(m / 340, 0.55, 1)`, so a
  126-unit pedal cell and the 470-unit left block read as the same part, not as a big and
  a small sticker.
* It replaces the flat navy fill and the single steel border in `drawBlockFrames` (menu,
  page, brand), `drawPanelsStatic` (the SPECTRUM block) and `drawDeckStatic` (all twenty
  pedal cells). The LCD keeps `drawLcdFrame` - it is the reference - and the keys keep
  `drawKeycap` from 1.5.35, so the family is now glass -> keys -> blocks, outermost first.
* Geometry had to stop the blocks overlapping: `navRect` ends at `pageRect.left - 6` and
  `pageRect` at `brandRect.left - 8`. They used to overlap by eight units, so the later
  block's dark body and shadow painted over the earlier one's rail (the menu block's
  right rail was completely hidden, the page block's sat under the brand rail). Nothing
  that is tapped moved: the menu keys stay centred on the nav column and the page keys
  stay right-aligned on `pageRight - 10`, so `LayoutTest.menuX` (615) and `pageX` (1418)
  are unchanged.
* Paint trap, third time in this repo: assigning `fill.shader` to `stroke.shader` and not
  clearing `fill.shader` left the neon gradient on the fill paint, and the deck name
  plates were painted with it - twenty violet bars. `fill.shader = null` right after the
  hand-off is the fix. Any shader handed to another paint must be cleared on the source.
* Guard: `PanelRenderTest.everyBlockWearsTheDisplaysFrame` renders the panel, walks
  `PanelView.blockFrames()` (a new internal helper: plate, nav, page, brand, then every
  drawn cell) and requires each block's left rail to be blue (`b > 150 && b - r > 40`) and
  its right rail magenta (`r > 150 && r - g > 60`). It fails on 1.5.38 (flat navy borders)
  and on any overlap that hides a rail again. 164 tests pass.
* Snapshots: `/tmp/panel-blocks.png`, `/tmp/crop-cells.png` (one cell at 2x),
  `/tmp/crop-menu.png` (menu block at 2x).
* versionCode 60, 8,267,299 bytes, sha256
  `928767e0553d9dde78c975da2a8e08903e5043fd976d9addf5efe7ef5b2f004f`.

## 1.5.38 release: the compressor gets its KNEE (2026-12-27)

The 20-pedal spec lists KNEE as a missing compressor control (see 1.5.6). It is the
first of the parameter gaps to close, and it is closed without moving a single preset.

* `Params.h` grows `CompKnee` at the **end** of the comp block (`7` in `kParamCount`,
  `0.0f` in `kDefaults`). Appending rather than inserting keeps every later param id, so
  stored console arrays and the curated library keep their indices; a preset saved before
  this build simply grows one default.
* `Compressor::process` takes `kneeDb` and runs the Giannoulis soft knee: 0 dB is exactly
  the 1.5.36 hard-knee loop (`compRms(0)` matches the old maths sample for sample), and a
  wider knee eases the ratio in quadratically between `thr - W/2` and `thr + W/2`, meeting
  the hard-knee line at the top of the knee. So a knee can only add reduction around the
  threshold and never changes the ratio far above it.
* `Modules.kt` declares `knee` (`KNEE`, 0..24 dB, default 0) with `primary = false`: the
  deck plate must not grow a pot (the plate would re-lay out and the render tests sample
  pot centres), so KNEE lives in the pedal console next to MIX. The board total is now
  **155 knobs**, and `ModulesTest.knobCountMatchesDspParamCount` says so.
* `tools/dspcheck.cpp` gained `compKneePass`: at a 0.06 peak (on the -24 dBFS threshold) a
  12 dB knee pulls the output 8 % under the hard knee, while at a 8.0 peak both curves
  measure the same (0.2149). A knee that stops working, or one that squashes everything,
  fails the build. Full report stays green: hum -75.4 dBFS, DC 0.000000, residual 0.00e+00,
  29/29 modules bounded, 5.9 % of one desktop core.
* Guards: `ModulesTest.theCompressorCarriesASoftKneeOnTheConsoleOnly` (default 0 dB, max
  24, unit dB, not primary, last pot of the block) and `dspcheck`'s `compKneePass`.
  163 tests pass.
* versionCode 59, 8,267,199 bytes, sha256
  `34e046184dc37d6fb5fb41b3d619de605f84b34d60afe440df70e42708019743`. The preset library
  needs no re-measure: with KNEE at 0 dB the DSP is the engine 1.5.36 shipped, so every
  `PresetLevels` trim still holds.

## 1.5.37 release: a preset bank per pedal, and a console that fits a phone (2026-12-27)

The 20-pedal spec (section H) asks for individual presets next to the combined ones, and
it was the next open item after the three missing pedals. It is implemented as a bank of
four consoles per pedal; the combined preset library is untouched.

* `model/ModulePresets.kt` holds `ModulePreset` (name, type, `FloatArray` of knobs) and
  `ModulePresetStore`, which keeps `SLOTS = 4` consoles per pedal in
  `SharedPreferences("altomagic")` under `modulePreset:<id>`: a JSON array with one entry
  (or `null`) per slot. `save` reads the live values through `Preset.value`, `load` writes
  them back with `Preset.setValue` plus `Preset.setType`, so loading touches that pedal and
  nothing else. `clearAll` drops every key with the prefix and returns how many slots held
  something - it runs from SETING > HAPUS SEMUA PRESET SIMPANAN.
* The console (`ui/ModuleSheet.kt`) gained a `PEDAL PRESET` row with the four slots:
  **tap loads, long press saves**. A filled slot prints `A` plus a dot with the pedal's accent behind
  black ink, an empty one stays graphite. Loading pushes every value to the knob, its
  precision slider, the panel and the engine in one pass (`onParam` + `onParamCommit`), and
  replays the stored mode through `onType` so a delay comes back DIGITAL/ANALOG/TAPE.
* The same sheet was rebuilt to fit a landscape phone. It used to be `wrapHeight = true`
  in dp, so on a 360 dp screen the footer sat below the panel and RESET/DONE were
  unreachable. The hero, the mode chips and the pots now live in a weight-1 `UiKit.scroll`
  body while the footer is pinned, and the sheet asks for `min(0.96, 720 dp / screen dp)`.
  The number of pots per row follows `widthPixels * 0.62 / cellWidth` instead of a fixed 8,
  and mode chips ride in a `HorizontalScrollView`, so nothing is clipped sideways either.
  The header reads `CONSOLE · <CODE>` so it stays on one line at 640 dp.
* Guards: `ModulePresetTest` (store round trip, isolation from another pedal, survival of
  a fresh store instance, empty slot is inert, `clearAll` counts) and `DialogProbeTest.
  theConsoleSavesAndLoadsItsOwnPreset` / `anEmptySlotTapLeavesTheConsoleAlone` (real
  `performLongClick` / `performClick` on the slot buttons). `ModuleSheetFitTest` renders six
  consoles at `w640dp-h360dp-land` and asserts the DONE key and the sheet stay inside the
  screen, that nothing outside a scroller overflows the panel, and that a scroll view
  exists. 162 tests pass.
* versionCode 58, 8,267,327 bytes, sha256
  `97239798edb0a23a9d106219c263cce5235f63c38ac6d7fbaf69da3b8112eaad`.
  Snapshots: `/tmp/console-phone-eq7.png`, `/tmp/console-phone-drive.png`,
  `/tmp/console-delay.png`, `/tmp/console-global.png`.
* Still open against the spec: the user-reorderable chain UI (the EDIT key that used to
  hold it was removed by the owner in 1.5.30; presets still carry `"chain"`), and the
  parameter gaps listed under 1.5.6 (comp KNEE closed in 1.5.38; wah POSITION, delay
  PING-PONG/SYNC, octaver CENTS/TRACKING and cab IR loading still open).

## 1.5.46 release: the panel stopped allocating 40 gradients a frame (2026-12-29)

Owner request: an audit of the real code for performance, not a checklist.

* **`drawLed` built two `RadialGradient`s per pedal, every frame.** Twenty pedals is 40
  shaders and ~1.200 objects a second, all garbage. `buildLedArt()` now renders the lit and
  unlit lamp (halo, core, ring) once per geometry into `ledOn`/`ledOff`; `drawLed` blits
  them and `drawLedInto` stays as the fallback when the slot radius disagrees with the
  cached art. Anything that changes the lamp must also set `fill.alpha = 255` - the shared
  `Paint` otherwise keeps the 0x33 alpha a shadow colour left behind and the whole board
  reads dark (this bit the change; the LED equivalence test caught 162 vs 249 green px).
* **The POWER halo** is one white bitmap per radius (`powerHalo`) tinted per frame with
  `PorterDuffColorFilter(tint, SRC_IN)` instead of a `Path` + gradient built 30 times a
  second.
* **`renderStatic` reuses its 1920x1080 bitmap** unless the view size changed, and
  `buildSwitchArt` returns early when the switch radius is unchanged. Before, every preset
  change, pedal change or ON/OFF switch allocated a fresh 8,3 MB bitmap.
* **The animator counts time, not frames**: `lastFrameAt`, `FRAME_MS = 33` while the
  engine runs, `IDLE_FRAME_MS = 66` when it does not, and `invalidatePowerKey()` during
  STANDBY so a 1920x1080 panel is not repainted for one LED.
* **`SettingsSheet`'s 400 ms loop** re-posted itself forever after the dialog closed, which
  kept the whole sheet hierarchy alive and polled the engine 2,5 times a second. It now
  stops in `onViewDetachedFromWindow` and only re-posts while `isAttachedToWindow`.
* **`writePatchFile`** built the whole preset library twice (once for the data, once for
  the count); it builds it once.
* Measured by `PanelPerfTest` (reflective `com.sun.management.ThreadMXBean`,
  `getThreadAllocatedBytes`, 120 frames): **26.416 -> 16.355 byte/frame (-38%)**, static
  layer allocations 8 -> 0 over eight rebuilds. The software-raster frame times in the same
  test (3,70 -> 3,5-4,1 ms) are noise, **not** a speed claim - do not quote them as one.
  Full audit in `PAKET RILIS APLIKASI/05-DOKUMENTASI-TEKNIS/optimasi-performa.md`.
* **The release tooling now owns the package numbers.** `publish_release.py` also maintains
  `PAKET RILIS APLIKASI/02-BUILD` (copies, deletes the previous version, writes
  `BUILD-INFO.txt`) and `build_archives.py` reads `versionCode`/`versionName` from
  `app/build.gradle.kts` instead of the copies that had already drifted to 1.5.45/65. Both
  take `RELEASE_DATE=YYYY-MM-DD` because the sandbox clock is rolled back between sessions
  - the git history is the only trustworthy date record.
* Still open: no device profiling (no KVM, no phone). `dumpsys gfxinfo`/`meminfo` on the
  owner's phone is the next measurement, and the DSP was deliberately left untouched.

## 1.5.45 release: the guitar no longer answers late (2026-12-29)

Owner report: "Aplikasi delay dan tertinggal beberapa detik dengan kocokan gitar".

* **Ring occupancy got a hard ceiling.** `AudioEngine::onOutputAudio` keeps the read
  pointer at `2 * burst` while the two clocks drift, but the only guard was the ring
  itself (341 ms), so a slow capture clock - or a phone that stalls the input callback -
  left the guitar a third of a second late. `kMaxRingMs = 120.0` now caps occupancy;
  past it the read pointer jumps to the newest samples and the existing raised-cosine
  `starveFade_` hides the splice. Note the ceiling is `max(2 * target, 120 ms)`, so a
  huge burst still wins.
* **OUTPUT: SPEAKER was never applied.** `speakerOut` was a boolean in `AudioEngine.kt`
  that `AudioSettings.applyTo` wrote and nothing read, so a phone paired to a Bluetooth
  speaker kept sending the guitar over A2DP (0.2-2 s). Oboe takes the Java
  `AudioDeviceInfo.getId()` directly (`AudioStreamBuilder::setDeviceId`), so the route is
  resolved in Kotlin (`AudioEngine.resolveDevices`) and pushed with
  `nativeSetDevices(handle, in, out)` **before** `nativeStart`; ids only bind when a
  stream opens, and `MainActivity.onRouting` already restarts the engine.
* `AudioProductStrategy` / `setPreferredDeviceForStrategy` are SystemApi - the first
  attempt at this fix did not compile. Do not reach for them.
* **The read-out was the output half only.** `calculateLatencyMillis()` on the output
  stream misses capture. `AudioEngine::updateLatency` now publishes
  input + ring + output as `roundTripMs_` (sampled every 64 callbacks), and the meters
  array grew to 13 floats: `[10]` round-trip ms, `[11]` input device id, `[12]` output
  device id. The settings card prints `RT n ms`, amber above 40 ms.
* **Device names come from the live stream.** `refreshDevices` used to print the first
  sink (often the earpiece) while the sound left over Bluetooth; it now matches
  `liveOutputId`/`liveInputId` from the engine against `getDevices()`.
* New pure helpers, both JVM-tested because a device is not needed to pin them:
  `audio/AudioRoute.kt` (label + Bluetooth warning) and `audio/LatencyReadout.kt`
  (the card's line and its 40 ms amber threshold). The view-level test that tried to
  read the line had to go: the card's refresh Runnable is a `View.post`, which never
  runs on an unattached view, so it asserted against an empty TextView.
* Guards: `AudioRouteTest` (3), `LatencyReadoutTest` (2), and `NativeContractTest`
  now sees 23 externals - `nativeSetDevices` must keep its bridge function.
* 171 tests, 171 pass. `OtaDownloadLiveTest` reaches the real jsDelivr mirror, so on
  this sandbox JDK it sometimes dies in the TLS handshake (`SSLHandshakeException:
  Unknown authType: GENERIC`, twice in a row one evening, green the next run). A red
  live test is not a red build until that handshake is ruled out.
* One `LOGW` per engine start when the ring ceiling trips
  (`input ring was N samples behind (ceiling C, burst B)`), because a field report of
  "still late" needs to say whether capture or the route is at fault.
* versionCode 66, versionName 1.5.45. APK 8,282,146 bytes, sha256
  `94eadb79543b4e024cdde09372b974778eaa0703f00eb02749803b1f1709e3cf`; AAB 7,064,003
  bytes, sha256 `be348cadf1517d60ca6719edd8436326b5130c692a6cacc46805d8cfe6e6f161`.

### Publishing order that converges (learned the hard way)
The bundled `assets/ota_manifest.json` travels inside the APK, so patching it after a
build ships a snapshot that still names the previous version - the OTA tests catch that
immediately. The order is: patch the bundled copy first, build, copy the APK/AAB, then
stamp `sha256`/`size_bytes` into `ALTOMEDIA/version.json` and `ota/manifest.json`
only, because those two live outside the APK. Copying the artifacts into
`PAKET RILIS APLIKASI/02-BUILD/` and deleting the previous version's zips/APK/AAB in
`11-BACKUP-ARSIP/` is part of the release, not an afterthought.

`tools/publish_release.py` is the release step: it copies the APK (twice, same bytes) and
the AAB into `ALTOMEDIA/`, then writes version/sha256/size into `ALTOMEDIA/version.json`
and `ota/manifest.json`. `--check` reports any channel that disagrees, including a bundled
snapshot from another version and a pack whose hash no longer matches. The manifests'
`title` must contain the version number; the tool fails the release when it does not.

`PAKET RILIS APLIKASI/01-SOURCE-CODE/ALTOMAGIC` is a second copy of this repository and
it went stale twice in one session, which means the "source" zip shipped an older app than
the APK. `tools/sync_source_mirror.py` now copies every tracked file and deletes the ones
that no longer exist; `--check` exits 1 when the mirror differs. Run it before
`tools/build_archives.py`, and never copy `keystore.properties` into the package.

## 1.5.56 release: the unit only switches on with a headset (2026-12-31)

Owner spec: without a headset the app must still show the whole panel but refuse to switch
on, POWER must answer with a `HUBUNGKAN HEADSET` popup, that popup must close itself when
the plug goes in, and pulling the plug while the unit runs must drop it to standby without
leaving the app.

* `AudioEngine.headsetPresent(context)` is the check: `getDevices(GET_DEVICES_OUTPUTS)` ->
  `AudioRoute.pickOutput`, i.e. the same table the engine uses to open a stream, so POWER
  can never fall through to the loudspeaker. `MainActivity.headsetReady()` gates both entry
  points (`startEngine` from the splash and `togglePower` from the panel) and on failure
  calls `showHeadsetPrompt()`, which puts the panel on screen, sets `panel.powered = false`,
  lights the red `headsetMissing` strip and opens `ui/HeadsetSheet.kt`.
* `HeadsetSheet` follows the house pattern - `Dialog(Theme_Black_NoTitleBar_Fullscreen)`
  plus `build(context) { onClose }` - so `HeadsetGuardTest.thePromptRendersInTheAppStyle`
  can draw it at 1920x1080 and write `/tmp/headset-prompt.png` without a window.
* `onJackChanged(plugged, announce)` replaced the old receiver body. Plugged: dismiss the
  prompt, **do not start the engine** - the old code called `launchEngine` on plug and that
  is exactly what the owner forbade. Unplugged while powered: close the tuner, stop the
  engine, `panel.powered = false`, panel stays `VISIBLE`, preset untouched. Detection is
  threefold because no single source is reliable: `ACTION_HEADSET_PLUG` for the 3,5 mm jack,
  `AudioDeviceCallback` for USB-C adapters (a ROM that never sends the broadcast still works),
  and `refreshJack()` on `onStart`. A jack report of 0 with a live USB endpoint keeps the unit
  running, because that endpoint still carries the signal.
* The `AudioEngine.failure == "HEADSET"` branch in `launchEngine` now calls the same
  `showHeadsetPrompt()`: that path only fires when the plug leaves between the check and the
  stream open, and it should look identical to a POWER press.
* The panel is deliberately untouched: an earlier pass painted a red `headsetMissing` banner
  across the status strip, and the owner's spec ("Jangan mengubah tampilan utama aplikasi",
  "Batasi perubahan hanya pada sistem deteksi headset, kontrol POWER, dan popup peringatan")
  retired it. The prompt is the only new surface. `HeadsetGuardTest.thePanelKeepsItsOwnDrawing`
  reflects over `PanelView` and fails if any member named `headset` comes back.
* The prompt is `isCancelable` with outside-touch dismissal, and `showHeadsetPrompt` clears its
  own field in `setOnDismissListener`, so a hand-closed sheet does not block the next POWER
  press; pressing POWER again simply opens it again.
* Guards: `HeadsetGuardTest` (6 tests) - power without a jack stays standby and shows the
  prompt, plugging closes it without powering on, unplugging while on drops to standby with
  the panel intact, closing by hand keeps the unit off and POWER re-opens the prompt, a USB-C
  endpoint counts as the jack, and the sheet paints. 202 tests pass (32 classes).
* Build of record: versionCode 77, APK 8,380,177 bytes, sha256
  `539fa4f76bd91b0a68d76d7417adc8e56f857312f9a6b9133f6d15b2fe3372cf`, AAB 7,195,785 bytes.

## 1.5.55 release: the preset library is described as it is (2026-12-31)

Owner report: "Hapus keterangan 200 preset, karena kita sudah tidak menggunakan 200
preset". The claim was stale by two years of releases: 1.5.47 replaced the 200-slot
generated library with 12 converted AmpliTube patches, 1.5.49 added CLEAN ROOM for 13,
and `Modules.BANK_COUNT` has been 2 since then. The number survived in the store
description, two website articles, the schema.org FAQ, the performance doc, the OTA
changelog line, `README.md`, and four Kotlin comments.

* Every current-facing statement now reads **13 patches in two banks, 01-A .. 02-C**,
  with 02-D .. 02-J empty for the player. Historical changelog lines keep their date but
  drop the count ("seluruh pustaka preset"), because the number only ever described a
  library that no longer ships.
* The comment in `CuratedPresets` said "twelve patches ... 01-A .. 02-B", which had been
  wrong since CLEAN ROOM landed; it is thirteen and 02-C now.
* No DSP, level or trim changed. The APK differs only in its bundled
  `assets/ota_manifest.json` text, so the version moved to 1.5.55 / 76 and the OTA notes
  say exactly that: sound identical to 1.5.54.
* When the library changes again, grep for the count in `PAKET RILIS APLIKASI`,
  `README.md` and `app/src/main` before building: the audit script checks placeholders
  and links, not prose.
* The release tooling is reproducible now, and that was a real fix rather than tidying:
  `tools/docrender.py` writes PDFs with `rl_config.invariant = 1`, DOCX zip entries and
  core properties carry a fixed date, and `tools/build_archives.py` writes every archive
  entry with the same fixed timestamp. Before that, each render stamped the current time,
  so `ALTOMAGIC-aset-dokumen-<ver>.zip` changed hash on every run and the numbers in
  `MANIFEST-BACKUP.md` could never settle. `build_archives.py` also rewrites the file names
  in `PANDUAN-PEMULIHAN.md` (they were stuck at 1.5.52) instead of only the checksums.
* Build of record: versionCode 76, APK 8,380,681 bytes, sha256
  `3d1bd67279b2bd4e07127b8f70678133cd2f6faa91cd885eb545adee36f7ab25`, AAB 7,193,968
  bytes. 196 tests pass, audit 436 files / 44.6 MB, 0 empty, 0 placeholders,
  0 broken links.

## 1.5.54 release: the hiss is cut per band (2026-12-30)

Owner report: the hiss is still audible while a note is sounding. It was true, and the
cause was structural: one broadband expander cannot tell a note from a hiss because both
land in the same detector, so the moment a string rings the detector reads "signal" and the
hiss passes.

* `dsp/Denoise.h` adds `MultibandDenoise`: four complementary bands (below 500 Hz,
  500 Hz-2 kHz, 2-6 kHz, above 6 kHz), each with its own `AdaptiveFloor`. The split is
  `lo + (x - lo)` at every stage, so the sum is the input sample for sample and the stage is
  transparent when every band is open. The top band holds nearly all the hiss and almost no
  guitar, so it may duck hard while a note sounds: a -45 dBFS hiss riding a 220 Hz note
  falls 16 dB (LIGHT), 18 dB (NORMAL) and 20 dB (STRONG) while the fundamental moves 0.6 dB
  and the second harmonic 1.0 dB.
* Per-band constants: ceiling -50/-50/-45/-42 dBFS, open 9/9/12/15 dB, duck 24/30/40/46 dB,
  and **open times** 8/30/80/150 ms (`AdaptiveFloor::process` gained a trailing
  `openMs` argument, default 8 ms). A band that opens in 8 ms turns a click repair or a
  preset change into a hundred milliseconds of modulation; only the bottom band opens fast
  because it holds the note.
* `reset()` is deliberately **empty**. Clearing the four envelopes made every band duck and
  recover around a preset change, which measured as a click. The stage has no tail.
* `Chain` holds the gains still for 150 ms after a soft reset is requested
  (`denoiseFreeze_`, passed as `updateGains = false`). Clearing the DC blockers and the notch
  bank mid-signal leaves a 60 ms step; the denoiser read that step as signal and opened every
  band, which `clickPass` caught as 0.027 against its 0.02 limit. With the hold: 0.012.
* `noiseMode` now defaults to **LIGHT (1)** in `Params.h` and `AudioSettings`, because the
  spec says LIGHT is the initial setting. `NoiseModeSettingsTest` pins it.
* Guards in `tools/dspcheck.cpp`: the `denoise` pass asserts the 220 Hz fundamental and its
  second harmonic survive while an 8-16 kHz hiss drops, and `clickPass` still owns the
  preset-change step. The host harness is the only place these are measurable.
* Library levels did not move (-15.3 .. -15.7 dBFS, `presetcheck` reports 0 in every
  column), so no `PresetLevels` regeneration was needed. Cost 8.5 % of one desktop core.
* 196 tests pass; the two `OtaDownloadLiveTest` cases only pass after the push, because
  they download the published APK. versionCode 75, APK 8,380,926 bytes, sha256
  `a96a0e34fb705b5d2e24f8de72725fca0160af181403f4e8384d064d63ba6ade`, AAB 7,194,202 bytes.

## 1.5.53 release: hum, hiss, wind and the tail after a note (2026-12-30)

Owner report: "nois/grounding/gemuruh/mendengung" still audible, plus a note that decayed
into a hiss. Four separate faults in the input conditioner, all measured on the host.

* **The tail was the expander, not the gate.** `AdaptiveFloor` averaged the *amplitude* over
  250 ms and the floor creep was `kUp = 6` dB/s, so the floor climbed 6 dB during every note
  and took a quarter second to come back down: after a note stopped, the preamp hiss stayed
  audible for **801 ms** and the residue was -68.7 dBFS. It now averages **power** over a
  symmetric 15 ms window, primes on peaks (`kPeakPriming = 0.05 s`), holds 40 ms and closes
  in 8 ms, and the tracker is a **minimum** that creeps up at 1 dB/s (`kCreepUp`, `kCreepDown`
  40 dB/s) so a note can never raise the floor under itself. Tail: **129 ms**, residue
  -121.8 dBFS.
* **Twelve notches always on.** `kHumNotches = 12` biquads at Q 24 rang for ~300 ms after any
  sudden stop, which is what made a staccato note sound like it had a tail; with no hum they
  added nothing but ringing (-115 dBFS residue). The bank is now driven by `HumDetector`
  (`humMix`, smoothed over 150 ms per block) with a 5 s hold after the last mains evidence,
  two bins 4 dB apart (a guitar note cannot fake it), and Q 16. Hum 50 Hz: **-164 dBFS**;
  no hum: **-170 dBFS**, i.e. the ringing is gone.
* **Wind and body rumble.** A complementary low-band split at 150 Hz (`low_`, `windLp_`,
  `lowFloor_`) feeds its own expander, so the band under the guitar is expanded independently
  of the note. 45 Hz rumble: -71 -> **-89 dBFS**; guitar loss 82/110/220 Hz is only
  -3.5/-1.7/-0.8 dB and the first of those is the fixed 75 Hz high-pass that was always there.
* **Modes are player settings now.** `Params.h` carries `noiseMode` (0 OFF/1 LIGHT/2 NORMAL/
  3 STRONG) and `windMode` (0 OFF/1 LOW/2 HIGH), pushed by `nativeSetNoiseMode` /
  `nativeSetWindMode` from `AudioSettings` (both stored, both clamped) and exposed in
  SETING · Noise & hum control as two segmented rows plus a live `nativeNoiseFloorDb` readout.
  A mode no screen writes is a setting that does not exist - `theNoiseRackCarriesBothEngineModes`
  and `NoiseModeSettingsTest` pin the row text, the defaults (2/1) and the clamps.
* `AdaptiveFloor::reset()` keeps the tracked floor and the current gain, so loading a preset
  no longer ducks the input for a quarter second.
* `dspcheck` grew `tailPass`, `windPass`, `quietNotePass` and `humGatePass`; each one fails on
  the 1.5.52 headers. `clickPass` now measures the **second difference** normalised by the
  block peak ("kink"), because the old first-difference metric let an amplitude step pass as
  a click; a one-sample soft-reset fade (deliberate regression) scores 10.1 % and fails,
  1 % passes.
* Level: the shipped presets did not move (measured -15.1..-15.9 dBFS before and after), so no
  trim was re-fitted. Cost 8.2 -> 8.3 % of one core.
* 196 tests pass. versionCode 74, 8,380,720 bytes, sha256
  `2bf2471980a3d38ad29e175ed34d62cf3438534ca555b322c59aba7c05134211`.

## 1.5.52 release: gain input di belakang pembersih, dan IR kabinet (2026-12-27)

Owner report: "Ketika input di naikan selalu berisik dan nois/grounding/gemuruh/mendengung.
Suara output pendek."

* **The input trim was in the wrong place.** `Chain::process` did `in[i] * trim` in the very
  first loop, so `ClipGuard`, `ClickGuard`, the 12 hum notches, the rumble high-pass and
  `AdaptiveFloor` all saw an already-multiplied signal. `AdaptiveFloor` tracks the noise
  floor with a `-50 dBFS` ceiling, so at +18 dB the tracked floor pinned at that ceiling and
  the 30 dB duck stopped working: the noise rose **42 dB** while the note rose 18. Measured
  before: -87.8 dBFS noise out at 0 dB, -39.4 at +24 dB. Now the whole conditioning stage
  runs at the converter's own level and one multiplication adds the input gain after it:
  +18 dB gives note +18.0 / noise +18.0 / gap 53.7 dB, and at +24 dB the noise sits at
  -63.8 dBFS - 24 dB cleaner than 1.5.51.
* **"Suara pendek" was the click repair eating the attack.** `ClickGuard` judges a spike
  against an absolute `max(0.05, 10*slope)` limit; with the trim applied first, a normal
  pick attack crossed 0.05 and was replaced by a straight line, so the note lost its
  onset. It now measures the converter's level, so no trim can trigger it. `inputGainPass`
  asserts 0 repairs at both 0 dB and +18 dB, plus a clean -6 dBFS pickup that must never be
  ducked by `ClipGuard` (0.0 dB).
* Rule to keep: **a user gain control belongs after the measurement and repair stages,
  never in front of them.** Any block whose threshold, ceiling or limit is absolute
  (expander floor, click repair, clip guard) has to see the converter's level, or the
  control silently defeats it.
* `tools/dspcheck.cpp` gained `inputGainPass` (the contract above) and `irPass`;
  `clipGuardPass` now feeds a flat-topped (converter-clipped) waveform, because a sine that
  merely passes through the rail is not an overload, and it also checks that a clean
  pickup is never pulled back.
* **Cabinet IR.** `dsp/Ir.h` `CabinetIr`: 128-sample partitioned FFT overlap-save, output
  one block behind the input (`latency = kBlock`, 2.67 ms at 48 kHz), energy normalised to
  1 kHz so swapping impulses does not change the patch level, MIX blends wet/dry. `Cab`
  (`dsp/Dirt.h`) uses it when an impulse is loaded and falls back to the analog speaker
  model otherwise. `Chain::setCabIr/useCabIr/cabHasIr`.
* `AudioEngine` queues the impulse (`irMutex_`, `irTaps_`, `irWanted_`, `irDirty_`) and
  installs it at the top of an audio block under `try_lock`, so the JNI thread never
  touches the chain. `Chain::setCabIr` still allocates inside the callback - a one-off
  ~200 KB while the user is in a file picker, documented and accepted; do not turn it into
  a per-block path.
* JNI: `nativeSetCabIr`, `nativeClearCabIr`, `nativeSetCabIrEnabled` (27 externals now;
  `NativeContractTest` pins every one).
* Kotlin: `audio/WavFile.kt` reads RIFF/WAVE 8/16/24/32-bit and float 32/64 including
  WAVE_FORMAT_EXTENSIBLE, mixes stereo to mono, caps at 30 s, rejects truncation, HTML and
  non-finite samples (8-bit is **unsigned**, 0x80 is silence). `audio/IrStore.kt` caches the
  decoded floats in `filesDir/cab_ir.f32` with name/rate/on flags in the `altomagic` prefs
  and re-installs on every engine start. `ModuleSheet` shows an IR KABINET card for the
  `cab` module only; `MainActivity` opens the SAF picker with `audio/*` and
  `application/octet-stream`.
* 192 tests pass (30 classes). versionCode 73, APK 8,381,427 bytes, sha256
  `bcdd46b419b048b61939f6b1001ebaf1a17522610f8e27d7691a8a68c5274dbf`, AAB 7,176,255 bytes.

## 1.5.51 release: the front of the chain is clean (2026-12-27)

Owner report: "noise gate dan grounding harus menghilangkan noise, dengung, kretek-kretek,
dan jangan sampai output rusak/pecah/berdengung/berisik". Four causes, four fixes, all in
the capture conditioning ahead of the chain (`dsp/Clean.h`, `dsp/Chain.h`, `AudioEngine`).

* **The mains frequency is detected, not guessed.** `HumDetector` (Clean.h) runs a
  4 Hz-resolved Goertzel over 40..70 Hz on a 8192-sample history and latches 50 or 60 Hz;
  `Chain::process` uses that for the notch bank, so a phone set to Indonesia on a 60 Hz
  supply no longer notches 50 Hz and leaves the buzz intact. Twelve harmonics (50..600 Hz /
  60..720 Hz) at **Q 24** (~2 Hz wide) - Q 12 cost a clean patch 1.6 dB of low mid.
  Measured: 50 Hz in -26 dBFS -> out -73.1 dBFS (49 dB under the note); a 60 Hz test with
  the 50 Hz setting reads -96.6 dBFS.
* **The expander tracks the room's floor.** `AdaptiveFloor` replaces `NoiseFloor`'s fixed
  -68 dBFS threshold (a phone preamp sits at -55, so the hiss never reached it). The floor
  falls in 30 ms and creeps up over 2 s, so a note's decay can never raise the threshold
  under itself, and the duck curve is a **square root** just under the threshold, not a
  ratio: hiss -59.7 dBFS in -> -83.3 dBFS out (-23.6 dB) with a -20 dBFS note unmoved to
  the tenth of a dB. Chain settings: ceiling -50, open +12, duck 30.
* **Jack crackle is repaired, not smeared.** `ClickGuard` compares a sample against the
  line through its neighbours (1-sample lookahead), so only an isolated spike is replaced;
  a hard-clipped edge, where the neighbours disagree too, is left alone. `ClipGuard` pulls
  the input gain back before the first biquad instead of letting a hot pickup clip inside
  it (-12 dB on a 1.4x full-scale input, peak 0.920, no NaN).
* **Underruns no longer step to zero.** `AudioEngine::onOutputAudio` holds the last good
  sample and decays it across the missing frames; a hard zero was a step edge, i.e. a click
  on every xrun. The input ring read is now 4-point Hermite (`dsp/Ring.h`): **0.003 %**
  error at 0.2 % drift against 0.15 % for the linear read, and the drift correction itself
  was slowed and capped at 0.2 % (~3.5 cents).
* Measured after the change: 13 presets -15.6..-16.0 dBFS RMS, peak max 0.632, `presetcheck`
  0 silent / clip / ringing / runaway / noisy; chain cost 8.3 % of one desktop core.
* Guards, all new in `tools/dspcheck.cpp`: `humAutoPass` (60 Hz supply, 50 Hz setting),
  `jackClickPass`, `hissPass` (compares against the same note rendered clean), `clipGuardPass`,
  `ringPass` (cubic vs linear error). Reverting any block fails its pass.
* 183 tests pass. versionCode 72, APK 8,299,474 bytes, sha256
  `9f8b76762877ef2cf5f383a0fc787b0f66219b36e8f826ba55cbf9451990920a`; AAB 7,102,993
  bytes, sha256 `f6811764f135ab79099de551e490f3bc66b8f9880f24808f6d380ef5632512e8`.

## Documentation deliverables are plain text (2026-12-27)

Owner instruction: "artikel blog dan privacy policy tulis saja dalam bentuk teks biasa
dalam file txt agar mudah di copas (jangan buat versi html)".

* `09-WEBSITE-BLOG/artikel/*.txt` is the source and the only form; `build_blog.py`,
  `articles_to_txt.py`, `index.html`, `halaman/*.html` and every article `.html` are deleted.
* `04-LEGAL/*.txt` is generated by `render_package_docs.py` through
  `md_export.write_txt` (plain text, 78 columns, bullets without blank lines between them),
  next to the existing PDF/DOCX. No legal document ships as HTML either.
* Keep it that way: a new article is a `.txt` in the same shape, and a new legal document
  gets its `.txt` from the same renderer, not from a hand-written copy.

## Do not copy code from the commercial apps (2026-12-27)

The owner asked for the source of Deplike, NAMper and airTubeStack. Those are proprietary
closed-source apps: their code cannot be copied, decompiled or bundled, and no part of this
repository may contain it. What we *can* do is implement the same techniques from
legitimate sources - IR convolution and cab/mic modelling from published theory, and
neural amp models through the MIT-licensed Neural Amp Modeler format (`.nam`, WaveNet/LSTM
inference) once the loader exists. Realism work therefore goes through
`dsp/Studio.h` (`CabIr`, `Preamp`) and a future `.nam` interpreter, never through another
app's binary.

## 1.5.49 release: the unit boots clean, and the library is thirteen (2026-12-30)

Owner request: the default position must be "clean room" - a unit that powers up clean
instead of loading a driven lead patch.

* `MainActivity` boots with `loadPreset(1, 0, quiet = true)`, i.e. `CuratedPresets` index 0,
  so **slot 01-A is the default position**. Do not reorder `PATCHES` without deciding what
  the unit boots into.
* `CLEAN ROOM` is the first `Patch` in `CuratedPresets.PATCHES`, written by hand *above*
  the `// <generated>` marker so `tools/import_amplitube.py` never overwrites it. It runs
  the AP-5 on the CLEAN triode type (330 V, 2.7 kohm cathode), gain 24 %, no drive, no
  distortion, a light compressor (-20 dB, 2.6:1) and a 1.6 s room tail at 16 % mix.
* The library is **13 patches**: CLEAN ROOM plus the twelve AmpliTube conversions, which
  shifted one slot (DELUXE LEAD 01-B ... DELUXE CLEAN 02-C, 02-D..02-J still the player's).
  User saves still override a slot, so a patch saved on 01-A keeps winning.
* `PresetLevels.TRIM_DB` was re-measured for 13 entries. CLEAN ROOM needs **+7.7 dB**
  because the CLEAN type does not compress; the engine clamp is -24..+12 dB so that is
  legal, and the patch lands at -16.0 dBFS / peak 0.426 like the rest.
* Measured: CLEAN ROOM THD2 **-141 dB** (DELUXE LEAD is -79 dB), floor -139.9 dBFS,
  tail 1.0 s; all 13 presets -16.0 dBFS +-0.05, peaks 0.368..0.615, `presetcheck` 0 silent
  / clip / ringing / runaway / noisy.
* Guards: `PresetBankTest.bankHoldsTheConvertedLibrary` (13 patches, 10 + 3 across banks)
  and `PanelRenderTest.presetBankLoadsEverySlot`, which now pins the boot slot to CLEAN
  ROOM with `type("preamp") == 1` and drive/dist off - the clean default cannot regress
  silently.
* 179 tests pass. versionCode 70, APK 8,298,954 bytes, sha256
  `d4d9c58e2839b871d6620e3d4154e6099d30f20e6fd7cf295366a1c6a39d99a9`; AAB 7,091,310
  bytes, sha256 `23cb70eabf5763cded8c97c3a9be66d035cfaff09674dcefc58a8f331d1ea198`.

## 1.5.48 release: the preamp is two real 12AX7 valves (2026-12-30)

versionCode 69, versionName 1.5.48, APK 8,299,487 bytes sha256
`ad55579f9367385c9b6504b30ace25baed9b2e1c71d1291b19b89747ee58110b`, AAB 7,091,767 bytes
sha256 `eef5fc11ebc3f065f4748bb183ba227e2e95900dabcf6f49004acc800bb26787`. 179 tests pass.

* **`dsp/Triode.h` is new**: `TriodeStage` solves the Koren triode equation
  `Ia = g(Vgk) * (Vak/h + Vgk)^3` against the anode load with three warm-started Newton
  steps, plus the cathode RC (1.5k/22uF), grid conduction above +0.6 V and a supply droop
  envelope (4 ms attack, 90 ms release). `Preamp` runs two of them inside its existing 4x
  oversampler, so the stage must be prepared at `sr * 4` - at the base rate the cathode
  integrator runs four times too fast and pumps the bias on every note (that showed up as
  33 % distortion on a -40 dBFS sine).
* **Even harmonics are the point.** A symmetric `tanh` can only make H3, which is why the
  old block read as a pedal. Measured (220 Hz, GAIN 0.7): VINTAGE H2 -27.3 -> -15.2 dB as
  the input grows while H3 stays -25.8; CLEAN -34.0 -> -21.1 / H3 -41.5; HOT is already
  saturated at small input (-19.0) and squares up to H3 -11.9 when driven. `dspcheck`'s
  `preampHarmonicsPass` pins all three behaviours.
* **The bias is parked analytically.** `TriodeStage::reset()` runs `parkOnBias()` - a
  40-step bisection on Vk - instead of grinding the RC. Grinding 20k samples left a -2.1 dBFS
  startup thump after every preset load; the bisection puts the start below -98 dBFS.
  `Preamp::process` also calls `stage1_.reset()` on the first use after a reset
  (`lastType_ < 0`), because the valve type is not known at prepare time.
* **Three circuits, not three labels**: VINTAGE 250 V / 1.5k / outVolts 25, CLEAN 330 V /
  2.7k / 30, HOT 300 V / 820 / 22. `kDriveVolts[3] = {6.0, 3.2, 9.0}`, `kLevel[3] =
  {0.86, 1.12, 0.95}`, `kOutTrim[3] = {0.153, 0.323, 0.0621}`. `kOutTrim` is what keeps the
  library where it was; measure it with `tools/modulelevel.cpp` (PREAMP now +11.8 dB) and
  `tools/presetcheck.cpp`, never by ear.
* **The library was re-trimmed**: all twelve patches -16.0 dBFS RMS, peak 0.368..0.615.
  The TEXAS family needs -9.4..-10.1 dB because the tube compresses instead of clipping;
  a wide negative trim is safe, a wide positive one is not.
* Cost 6.1 % -> 8.1 % of one desktop core, aliasing 0.7..0.8 %, `dspcheck` green.
* New doc: `PAKET RILIS APLIKASI/05-DOKUMENTASI-TEKNIS/preamp-tabung-12ax7.md` (+PDF/DOCX)
  explains the model, the three circuits, the calibration and what is still open (no power
  amp, no NFB loop, simplified grid conduction, no valve noise).

## 1.5.47 release: twelve amplifier patches replace the generated library (2026-12-27)

versionCode 68, versionName 1.5.47, APK 8,282,926 bytes sha256
`be1952f3f39602fa7339fd11906e047dfdb201bcde7eb9e809a6f3fc3e177938`, AAB 7,077,917 bytes
sha256 `eb7312446eb86c5d6ce997ae190ae58c4a45beda879f5919cf8b1e67ae2627a9`. 179 tests pass.

* **The preset library is the AmpliTube conversion now.** `tools/import_amplitube.py` reads
  the reference collection and writes `model/CuratedPresets.kt` + `model/PresetLevels.kt`:
  twelve patches in banks 01-A..02-B, `BANK_COUNT` stays 10 so 02-C..02-J are the player's
  own slots. The eleven generated theme banks are gone; nothing else about
  preset storage changed, so saved patches still load.
* **The gate reads dBFS.** `Modules.kt` gives the gate `threshold` the real range -70..-20
  dBFS with default -55 and drops the third knob to two; the importer maps the reference
  0..10 knob with `-70.0 + 0.5 * ten(...)`. Before this, a patch's own Gate knob was either
  ignored or landed on a threshold that closed on a decaying note.
* **Twelve patches, one level.** `presetcheck` measures -16.1..-16.0 dBFS RMS (0.1 dB
  window), peak 0.394..0.490, `silent 0 clipping 0 ringing 0 runaway 0 noisy 0 broken 0`.
  Re-measure with `PresetDumpTest` -> `/tmp/altomagic-presets.json` then
  `tools/presetcheck.cpp`; never widen `presetTrimDb` instead of fixing a recipe.
* **DSP touches in this release**: `dsp/ModFx.h` and `dsp/Modules.h` were retuned (wah,
  drive, phaser) because those three decide the character of the converted patches. The
  panel, layout and touch code are untouched.
* Guards: `PanelRenderTest`'s bank test now expects two banks and twelve lit patches;
  `PanelPerfTest` follows the smaller library. Both fail on the 200-slot library.
* The release package under `PAKET RILIS APLIKASI/` is regenerated for this build:
  `tools/audit_package.py --write` refreshes the index and the summary numbers,
  `tools/build_archives.py` rebuilds the three zips, `tools/md_export.py --all` re-renders
  every DOCX/PDF, and `tools/build_blog.py <stem>` rebuilds a blog article's HTML from its
  `.txt` (the site keeps the text as the source of truth).
  Order matters: copy the source snapshot, then `build_archives.py`, then render the
  generated manifest, then `audit_package.py --write`, then render the two generated
  docs. `MANIFEST-BACKUP.md` hashes describe the zips built immediately before it was
  written, so the copy inside the `aset-dokumen` zip is one run behind by design.
* `tools/build_blog.py` needs the article stem, not the file name (`build("…/07-faq")`),
  and its table detector accepts the `---- | ---- | ----` separators the articles use.
  After a rebuild, check every `<a href="#…">` still resolves and that each `.txt` line
  appears in the HTML.

## 1.5.50 release: headset only, the phone's own mic and speaker are off (2026-12-30)

Owner request: "mic hp jangan berfungsi karena itu sangat mengganggu, input dan output hanya
dari jalur hedset saja!". Do not re-add a speaker or built-in-mic route.

* `audio/AudioRoute.kt` is the only place that decides endpoints: `pickOutput` / `pickInput`
  walk a candidate list of **types**, headset first (`TYPE_WIRED_HEADSET`,
  `TYPE_WIRED_HEADPHONES`, `TYPE_USB_HEADSET`, `TYPE_USB_DEVICE`), and `isBuiltIn` names the
  endpoints that must never be returned (speaker, earpiece, built-in mic). `POLICY_INPUT` /
  `POLICY_OUTPUT` are the two lines the settings page prints.
* `AudioEngine.start` returns false when `pickOutput` finds nothing and sets
  `failure = "HEADSET"`; `MainActivity.launchEngine` then shows the panel (not the splash)
  with `panel.headsetMissing = true` and the red strip. `AudioSettings.Route` keeps only
  `AUTO` and `HEADSET`; a stored `SPEAKER` / `MIC_HP` reads back as AUTO.
* `AudioEngine::setHeadsetOnly(true)` (JNI `nativeSetHeadsetOnly`) is the second lock: a
  stream may only open with an explicit device id, so a Java-side mistake cannot quietly
  land on the built-in devices.
* `PanelView.drawHeadsetBanner` paints the live-layer red band
  "COLOK HEADSET TRRS · SPEAKER & MIKROFON PONSEL DIMATIKAN". The status strip is cached,
  so the banner must stay on the dynamic layer.
* A plug re-arms the engine (`MainActivity`'s `AudioManager.ACTION_HEADSET_PLUG` receiver
  calls `launchEngine` when the engine is not running); an unplug mutes the output.
* Guards: `AudioRouteTest.theBuiltInSpeakerAndMicrophoneAreNeverChosen`,
  `theJackWinsOverEveryOtherEndpoint`, `AudioSettingsTest.
  aStoredSpeakerOrMicPreferenceFallsBackToAuto`, `SheetsSmokeTest.
  settingsPageCarriesEveryRequiredSection` (rejects SPEAKER / MIC HP chips),
  `PanelRenderTest.anEmptyJackPaintsTheHeadsetBanner`. 183 tests pass.
* versionCode 71, APK 8,299,242 bytes, sha256
  `d905b1d130b10d78bc5c953d4f72eebdadcf1bda10c323be6cd00bb4249dee99`; AAB 7,093,549 bytes,
  sha256 `348678f5939db9b724ec29a5968e83df4bc64b9097307bd3e93c2b9a25f9b6c0`.

## 1.6.7 release: the code of every removed feature is gone (2026-12-31)

Owner instruction: "Hapus seluruh kode untuk fitur/fungsi yang di hapus agar tidak terjadi
kekeliruan di masa depan." An audit of every removed key and block, so nothing of the old
panel survives to mislead the next change. (The automation published 1.6.6 from the 1.6.5
sources while this was in progress, so the purge ships as 1.6.7 / 87.)

* **Dead DSP classes deleted**: `Amp` and `NoiseFloor` (`dsp/Modules.h`), `Exciter` and
  `Doubler` (`dsp/Color.h`). None was instantiated since 1.4.0 - `Preamp` replaced `Amp`,
  `MultibandDenoise` replaced `NoiseFloor`, and the exciter/doubler modules left the board.
  A class scan of the remaining headers reports zero unreferenced classes.
* **`PanelView.drawStandby` deleted**: the STANDBY overlay was written in 1.5.29 but never
  called, because standby keeps the panel on screen and only the POWER tint says off. It
  was the only Kotlin declaration with no call site.
* **`deckPrev` / `deckNext` nav branches deleted**: no key emits them since the PAGE keys
  went in 1.5.28; the arrow key calls `stepPedal(±1)` itself.
* **Docs corrected**: `README.md`'s panel section still described TEMPO / PEDAL / SAVE /
  EDIT / PAGE keys and a 20-pedal board, and the store listing still sold "TUNER DAN
  TEMPO". Both now describe the shipped panel: TUNER and MENU left, POWER and ◀ ▶ right,
  SETING holding SIMPAN PRESET INI and PILIH PEDAL, tap tempo on the TAP footswitch.
* Kept on purpose: `savePreset()` and `showPedalPicker()` are alive behind the two SETING
  buttons, so the features are reachable, not dead. `chainOrder` stays because presets
  carry it and the engine applies it, even though its editor is gone.
* No sound and no pixel changed. 213 tests pass, `dspcheck` passes, cost 9.3 % of a core.
* versionCode 87, 8,445,748 bytes, sha256
  `aaf130b2cbc23cd6c2995e88c153dbdda7d3bdcbbc18372fd0e81663ebc04f6c`.

## 1.6.5 release: SAVE and PEDAL are gone, TEMPO is the arrow pair (2026-12-31)

Owner instruction: "Hapus tombol SAVE. Hapus tombol PEDAL. Ubah tombol TEMPO menjadi
◀ ▶".

* The left stack is TUNER (row 0) and MENU (row 1); rows 2 and 3 are held empty. The
  right stack is POWER (row 0) and the arrow key (row 1); rows 2 and 3 are held. Both
  stacks keep the same 200 x 74 part and 26 gap, so the next keys drop straight in.
* `save` and `pedals` left `buildGeometry`, `navLabel`, `NAV_ACTIONS` and the touch path.
  Nothing was lost: SETING's app card now carries **SIMPAN PRESET INI**
  (`Callback.onSavePreset`) and **PILIH PEDAL** (`Callback.onPickPedal`), and
  `MainActivity.onNav("pedals")` is kept as the branch the second button calls.
* The TEMPO key is `deckStep`: one keycap, "◀" on the left half and "▶" on the right
  (`drawDeckStepKey`), a hairline down the middle, amber accent. The touch handler picks
  the half from the touch x, so a tap on the left steps the selected pedal back and a tap
  on the right steps it on (`stepPedal(±1)`, wrap-around over `Modules.PEDALS`).
* Tap tempo did not go with the key: it is still the TAP footswitch (`FootKind.TAP` ->
  `tapTempo()`), which `ActivitySmokeTest.tunerAndTempoKeysAnswerOnThePanel` now drives.
* Guards: `LayoutTest.theSavePedalAndTempoKeysAreGoneAndTheArrowsStepTheDeck` (the three
  `keyRect`s are null, the right half steps forward, the left half steps back, and the
  key sends no nav action), plus updated `everyPanelKeyIsTheSameSize`,
  `menuKeysFlankTheLcdOnBothSides`, `thePageKeysAreGoneAndTheirSlotsAreEmpty`,
  `theEditKeyIsGone` and `thePowerSwitchSitsAboveTheArrowKey`. 213 tests pass.
* versionCode 85, 8,445,717 bytes, sha256
  `62a4697b1e09c23ae6b2bcf8ede9fb8d0a0e27efbf039d43e42d4e4b2507f8f5`.

## 1.6.4 release: the audio path is cleaner, quieter and quicker (2026-12-31)

Owner report: "Audio kurang jernih. Nois. Desis. Berekor. Grounding. Telat dengan gitar."
Six complaints, and each one had a named cause.

* **Telat (latency).** The shipped buffer was `SAFE`, i.e. twice the device burst, and it
  was the single largest term in the round trip. `AudioSettings.buffer` now defaults to
  `LOW` behind a `bufferV2` flag, so an install that never touched the setting moves with
  the new default while a deliberate `SAFE` choice survives. The streams also stop asking
  for 48 kHz: `start(0, ...)` keeps 0 meaning AUTO, `openOutput` only calls `setSampleRate`
  when the player pinned 44.1/48, and the callback runs at the codec's own rate with no
  conversion stage. `SampleRateConversionQuality` went Medium -> High for the cases where a
  conversion is unavoidable. The input ring target is `numFrames + burst_` and a buffer
  grown by xruns is capped at four bursts and handed back to two after ten calm seconds
  (`calmBlocks_`, `kCalmBlocks = 300` ticks at ~30 Hz).
* **Kretek-kretek (crackle).** Two causes. The gate shipped 5 dB of hysteresis, so it
  re-opened on its own hiss between phrases; it is now 9 dB with a 90 ms hold and a -52 dB
  threshold, and `ModulesTest.theGateShipsWithAntiChatterSettings` pins all three. The ring
  reader stays on the Hermite interpolator - an integer read would tick once every thousand
  samples at the drift limit, which is a crackle of its own; `dspcheck`'s `ringPass` already
  proves cubic is 50x cleaner than linear.
* **Berekor (a tail on every pick).** The two top denoise bands opened in 80 and 150 ms and
  ducked 40 dB: a pick attack was heard through a closed band and then bloomed back. They
  now open in 45 and 30 ms with 34 and 26 dB of duck and a 10 dB open threshold
  (`Denoise.h` `kOpenMs` / `kDuckDb` / `kOpenDb`).
* **Grounding (mains hum).** Two real faults. The notch bank waited for the detector to
  confirm the mains, and the detector needs a quiet passage a player never gives it; and
  `detectedHz()` overrode the frequency the player pinned, so a unit set to 50 Hz could
  notch 60. `Params.h` gains `humPinned`, set by `nativeSetHum(enabled, freq, depth,
  pinned)` from `AudioSettings.applyTo` (`humMode == HZ50 || HZ60`); `Chain.h` notches on a
  pin without evidence and lets the pin win over the estimate. Auto also became more
  sensitive: level threshold 0.0012 -> 0.0006 (-60 dBFS) and margin 4 -> 3 dB.
* **Desis / nois.** The gate and the multiband denoise were already removing a -59.7 dBFS
  hiss completely (`dspcheck` hiss pass), so the audible floor was the dulled attack and
  the missed notch, both fixed above. `noiseMode` still defaults to 1 (gentle).
* Guards: `dspcheck` gains `humPinnedPass` - a bin-exact note plus a -50 dBFS 100 Hz buzz,
  asserting the notch-off, auto and pinned runs (auto -60.9, pinned -79.3 dBFS at the buzz
  bin) so a pin that stops notching fails the build. 212 unit tests pass; every host check
  passes, cost 9.3 % of one core.
* versionCode 84, 8,445,961 bytes, sha256
  `75ed0f69b0e9a5eb37e851ff2895690381229bbbc5fccb20a8f5a90a8009f209`.

## 1.6.3 release: the pedal mixer popup is the owner's artwork (2026-12-31)

Owner instruction, with the reference image attached: "Tampilan popup mixer pedal wajib sama
persis seperti ini!" The console was close in spirit (neon frame, chrome knobs, chips) but
its proportions, its ink and its key row were not the picture.

* **The grid is one card of equal cells.** `addGroup` now takes every pot the pedal owns
  (`module.ordered`), not `otherParams` then a separate MIX card: the artwork draws one cell
  per knob and no mix row, so LEVEL / MIX / BITE close the same grid. A short last row is
  padded with invisible weighted views, so two cells keep the width of a full row instead of
  stretching to half the sheet.
* **The cell prints what the picture prints**: label 14 px on top, the knob, the travel ends
  in white at `r * 0.46f` beside the arc (they were 9.5 px and muted, which read as a
  footnote), and a full-width value window 32 dp tall at 16 px. `ParamDef.format` writes
  `65%`, not `65 %`, because the artwork has no space.
* **Knob geometry**: the view grew to 148 dp and `r` dropped 0.34 -> 0.28 so the big travel
  numbers have room under the ring; the light pipe is 8 px (was 6) with the same
  cyan -> blue -> violet -> magenta gradient.
* **The character row fills the width.** Four chips of `weight 1` at 38 dp (no
  HorizontalScrollView), the selected one filled `#2C86FF -> #0B3FA8` with **white** ink - the
  old chip painted black letters on the accent colour, which read as a disabled key.
* **The keys wear their symbol**: `↻ RESET`, `⏻ ON`, and the red X, at 104 dp / 52 dp.
* **No footer.** The artwork closes from the header's X, so the "Drag - ketuk 2x = reset" hint
  and the CLOSE key left the console; the grid takes the whole sheet.
  `ModuleSheetFitTest.theConsoleFitsALandscapePhone` now measures the panel instead of a
  CLOSE key, and `noControlOverflowsTheSheet` still walks every cell.
* **Sheet size follows the artwork**: `SHEET_WIDTH_SHARE` 0.62 -> 0.86 and
  `CONSOLE_MAX_DP` 720 -> 900, so a 12-pot pedal prints three full rows on a tablet and a
  phone still gets three columns (`availableWidth / cellWidth` decides).
* **The pedal is called DISTORTION** in the console header (`title`), as the picture prints
  it; `ModulesTest` pins the new name.
* **Every console prints the spec order.** 117 pots across 14 pedals gained an `order`, so
  COMP, WAH, BOOSTER, DRIVE, DIST, FUZZ, PREAMP, CAB, EQ, CHORUS, FLANGER, PHASER, TREMOLO and
  ZENM now print their pots in the order the specification lists them.
  `MixerSpecTest.everyConsolePrintsTheSpecOrder` compares every pedal against the spec table.
* 211 tests pass. versionCode 83, 8,445,966 bytes, sha256
  `b9316169401c8078bf99259910851a8e7dafe3aced7735010c3a5f9185bb6fa8`.
  Snapshot: `/tmp/console-ref.png`.

## 1.6.2 release: the DIST console matches its artwork, and seven pedals gain characters (2026-12-30)

The owner sent the DIST popup artwork (`file_00000000912c921118db175ac3d362d58.png` was a
loose screenshot of it) and asked for the pots in that order with the tone bands in dB.

* `ParamDef.order` (-1 = declaration order) lets a console print its pots in a different
  order than the DSP indexes them. `ModuleDef.ordered` sorts by it, and
  `primaryParams` / `otherParams` / `mixParams` walk that list. **Never reorder `params`
  itself** - the index is the preset slot and the JNI parameter id.
* DIST is now DISTORTION, GAIN, TONE, BASS, MID, TREBLE, PRESENCE, SUSTAIN, GATE, LEVEL
  (`order` 0..9), with BITE and MIX behind them in the popup only. BASS/MID/TREBLE are
  **-12..+12 dB** and reach the DSP as dB (`ToneStack::setDb`), not as 0..100 %.
* `ParamDef.migrate` maps a stored value above `max` back through travel, so a preset saved
  when BASS was 50 % loads as 0 dB instead of slamming to +12 dB. A stored 0 is already a
  legal dB value, so it stays 0 - that is the one ambiguous case and it is deliberate.
* New type slots (appended, so old indices keep their meaning): `kTypeChorus` 15,
  `kTypeFlanger` 16, `kTypePhaser` 17, `kTypeTrem` 18, `kTypeEq` 19. Kotlin `typeSlot`
  numbers are **enum positions**, not labels - `NativeContractTest.typeSlotsMatchTheNativeEnum`
  fails if one drifts.
* Characters, all real DSP: CHORUS VINTAGE/ANALOG/DIGITAL/DIMENSION (bandwidth ceiling, tap
  drift, feedback, static two-tap comb); FLANGER CLASSIC/JET/THRU-ZERO/METALLIC (centre
  delay, resonance, two taps sweeping in opposite directions); PHASER VINTAGE 4 /
  CLASSIC 6 / MODERN 8 / DEEP 12 (twelve allpass sections now, character sets the minimum
  stage count); TREM VINTAGE/OPTICAL/BIAS/HARMONIC (lamp lag, bias swing, band split);
  EQ GRAPHIC/PARAMETRIC/VINTAGE/MODERN (PARAMETRIC flattens the fixed bands so FREQ/Q is
  the only moving filter); DELAY PING PONG/REVERSE (full channel flip, line read
  backwards); REVERB ROOM (faster decay, harder damping, early reflection at 13/17 ms).
* `tools/dspcheck.cpp` gained `characterSweep()` and an EQ character check, so a mode that
  stops changing the signal fails the harness.
* 210 tests: 208 pass. The two live-mirror tests (`OtaDownloadLiveTest`) time out because
  the 1.6.2 APK is not published yet - they need the push, not a code fix.
* versionCode 82, APK 8,429,957 bytes, sha256
  `56b31744018a84fd7a429d3073721b51c01b400eb5b852f69726a9a115f95fb3`, AAB 7,251,040 bytes
  sha256 `4b87f5f7bafdb3eb00e1cd0be1f1a4e0cb62f8816ae35947d0ab2f4f9348af42`.

## 1.6.1 release: every popup wears the display's frame, and standby is not a lock (2026-12-30)

Owner request: "Sesuaikan juga popup pengaturan, buat lebih ringkas, mudah di akses, dan lebih
presisi ... Beri freme untuk popup ... Seluruh popup dalam aplikasi juga harus di beri freme
yang sama ... pada saat aplikasi posisi off, jangan terkunci".

* **`UiKit.sheet` now always uses `ConsoleFrameDrawable`**, so SETING, the pedal console, OTA,
  the headset prompt, the pedal picker, info, legal and calibration all wear the same
  chamfered plate and neon rail. The `console` flag only hides the sheet's own header now
  (ModuleSheet prints its own). The header title is cyan and the close key is red.
* **`TunerView` paints the same frame** around its panel instead of a grey rounded card.
* **`SettingsSheet` has an index row**: one chip per section (koneksi, routing, meter, noise,
  panduan, tentang, control, hardware, backup, legal, sistem) that smooth-scrolls to it.
  `block()` records each section header so the chip knows its offset; the two-column body
  stays.
* **Standby no longer locks the panel.** `PanelView.onTouchEvent` used to short-circuit when
  `!powered` so only POWER answered; that early return is gone. The panel browses presets,
  toggles pedals, turns knobs and drags faders while the unit is off - the engine is closed, so
  nothing is heard until POWER and the headset are both there. The wash dropped from 0xE6 to
  0xB4 so the face stays readable.
* `PanelView.standbyHint` prints the reason on the glass: `COLOK HEADSET TRRS, LALU TEKAN
  POWER` or `TEKAN POWER UNTUK MENYALAKAN`. `MainActivity` sets it in `onCreate`, in
  `onJackChanged` and in `showHeadsetPrompt`.
* `POWER` with an empty jack still shows HUBUNGKAN HEADSET and the sheet still closes itself
  when the jack arrives; plugging the cable never starts a stream on its own.
* **Dirt family brought to the brief**: `ToneStack` (bass/mid/treble/presence, flat at 50 %)
  and `GateStage` (5 ms attack, 80 ms release) live in `Common.h`. DIST gained `DISTORTION`
  (was GAIN), `GAIN`, `BASS`, `MID`, `TREBLE`, `PRESENCE`, `SUSTAIN`, `GATE` and a fourth
  character `TUBE OD`; FUZZ gained `GAIN`, `BASS`, `MID`, `TREBLE`, `GATE`; PREAMP gained
  `PRESENCE` and `RESONANCE`; BOOSTER gained `BASS` and `TREBLE`; DRST prints `DRIVE` /
  `LEVEL`, SHELL prints `SENSITIVITY`.
* The new characters are **appended**, never inserted: presets store the type index, so
  renumbering would silently re-voice the library.
* 209 tests pass (the headset guard now samples the frame rail, and the mixer spec test counts
  the brief's twenty pedals against shipped + pending). versionCode 81, 8,429,953 bytes,
  sha256 `3b988b6a41a583fa301306785c3ec8b0088ef0fb78917d8f4556754b77ef48ba`, AAB 7,237,494
  bytes.
* **Not done, in the order the owner listed them**: SUSTAIN is still missing on the pedals
  beyond DIST/FUZZ; the brief's character lists for CAB (Boutique 4x10), EQ, PITCH, HARM,
  CHORUS, FLANGER, PHASER, ZENM, TREM, TAPE, REV (5 characters) and DELAY (5) are not
  implemented; the tuner detects pitch, string and cents but not chords (that needs polyphonic
  analysis); and the NAM/Deplike class of modelling cannot be copied from those apps - see the
  note in the answer to the owner.

## 1.6.0 release: the 20-pedal mixer console, and 30 new knobs that do something (2026-12-27)

Owner request (the master prompt): a mixer system for the 20 pedals with 178 parameters, built
on the existing chain without removing anything, matching the reference console artwork.

* **`ui/ConsoleSkin.kt`** (new) holds the console hardware: `consoleChamfer` (45 degree
  corners), `consoleFrame` (dark body, the neon light pipe in three passes on a
  blue -> cyan -> indigo -> violet -> magenta gradient, then a gunmetal collar), `ConsolePanel`,
  `MetalLabel` (extruded silver code block), `GlossPill` (RESET / ON / CLOSE), `ConsoleCell`
  (bevelled bay with a lit top lip and a dark seat) and `ConsoleKnob`.
* **`ui/ModuleSheet.kt`** is now the reference console: one outer frame, a two-row header
  (code + cyan title, then RESET / ON-OFF / CLOSE), the character chips as cyan pills inside a
  horizontal scroll, then a **5-column grid of cells** that scrolls inside the sheet, and the
  A-D preset slots plus CLOSE pinned at the bottom. The header is two rows because a phone
  sheet is ~340 dp wide; on one row the title and the keys overflowed.
* `ConsoleKnob` is the reference pot: brushed silver dome with spun turns, a cyan pointer, a
  cyan -> magenta travel arc, the minimum and maximum printed at the arc ends, and the value
  in a dark chip under the dome.
* **30 new parameters are wired to the DSP**, not stubs:
  `COMP SUSTAIN` (pre-gain into the detector, output trimmed by the same factor),
  `WAH RANGE` (sweep span in octaves), `WAH Q` (filter width) and `WAH RESONANCE` (the SVF
  band-pass output mixed back, which is what makes the wah talk),
  `CAB SPEAKER SIZE` (scales every resonance), `MIC TYPE` (DYN / COND / RIBBON), `MIC DISTANCE`
  (moves the baffle reflection) and `ROOM` (a second, later reflection),
  `EQ SUB BASS`, `PRESENCE` and `AIR` (three more biquads),
  `CHORUS DELAY TIME`, `DETUNE` and `FEEDBACK`,
  `FLANGER DELAY TIME`, `RESONANCE`, `WIDTH` (a second tap) and `WAVEFORM`,
  `PHASER CENTER FREQUENCY`, `RESONANCE`, `WIDTH` and `STEREO` (a second allpass chain a
  quarter cycle behind),
  `TREMOLO SYMMETRY`, `PHASE` and `OFFSET`,
  `ZENM RATE`, `DEPTH`, `INTENSITY` and `RESONANCE`.
* **Every new knob is neutral at its default**, so the 200 shipped presets keep the sound they
  were measured with (`presetcheck`: -16.1 .. -15.8 dBFS RMS, 0 silent / clipping / ringing).
  A default that moved the sound was the first thing this pass got wrong: `SUSTAIN 35 %`,
  `RESONANCE 45 %`, `INTENSITY 70 %` and the chorus base delay all shifted the library.
* `ParamDef.options` is new: a stepped parameter prints the name of its position
  (`1x12` / `2x12` / `4x12`, `DYN` / `COND` / `RIBBON`) instead of a bare number.
* Guards: `tools/dspcheck.cpp` gained `mixerKnobsPass`, which renders the same tone at the
  minimum and the maximum of **each** new knob and fails when the two buffers are identical
  (30/30 move the sound). `MixerSpecTest` pins the spec parameter list of the nine finished
  pedals, and `thePendingPedalsAreNamed` records the eleven that still keep their old knobs.
* **Still pending against the brief** (the honest list): the full spec parameter set for
  SHELL, BORVE, DRST, DIST, FUZZ, PREAMP, PITCH, HARM, DELAY, TAPE and REV; DIST's four
  characters (TUBE OD / CLASSIC / FUZZ / HIGH-GAIN); a mixer cell sized for a tablet; true
  left/right placement for PHASER STEREO and the flanger, which needs those pedals moved onto
  the stereo bus; and the 178-parameter count (this release ships 184 knobs in total, with 30
  of them new).
* 209 tests pass. versionCode 80, 8,429,673 bytes, sha256
  `00d026aa7e99f017836e...`; AAB 7,221,716 bytes.
  Snapshots: `/tmp/console-drive.png`, `/tmp/console-eq.png`, `/tmp/console-phone-eq7.png`.

## 1.5.58 release: NG-9 is a seven-knob gate on the main panel (2026-12-31)

Owner spec: "Lakukan perubahan khusus pada modul NOISE GATE yang berada di PANEL UTAMA...
Tambahkan 7 kontrol potensio" - THRESHOLD, RELEASE, ATTACK, HOLD, RANGE, SENSITIVITY,
HYSTERESIS, four on the first row and three centred under them, no popup, no layout
overhaul, all seven wired to the DSP.

* The gate had six knobs and only three of them were reachable from the panel
  (`primaryParams`), because ATTACK, HOLD and DEPTH were console-only. All seven are
  primary now, and `PanelView.GATE_POT_ORDER` fixes the printed order - the model list
  stays in storage order, which must keep matching the `Gate*` block of `Params.h`.
* `GateHysteresis` is new: `kParamCount[kGate]` 6 -> 7, default 5 dB, and
  `Gate::process` computes `closeThr = openThr * dbToLin(-hyst)`. Five dB is the 0.55
  factor the class hard-coded before, so an old preset sounds identical; 0 dB lets the
  gate chatter, 12 dB closes once and stays shut (host check: 6 toggles -> 1).
* Labels follow the owner's names: DECAY prints RELEASE, SENS prints SENSITIVITY, DEPTH
  prints RANGE. The ids did not move, so preset arrays keep their meaning.
* Geometry: the bay is `(masterLeft, 204) - (masterRight, 438)`, 234 tall instead of 194.
  Row 1 at `top + 64`, row 2 at `top + 152`, pots r 29, 4 across a 346-unit bay (86.5
  apart) and 3 centred on the same step. The master ladders moved up 8-12 units to pay
  for it (`MASTER LEVEL` 130, IN 138-156, OUT 168-186, scale at 198); the card, the keys
  and the board did not move.
* `KnobHit` grew `hitR`: four pots 86 apart would otherwise share the 24-unit slop and
  answer the neighbour's parameter, so a gate pot's finger radius is
  `min(r + 24, step / 2 - 2)` = 41.
* A key now wins over a pot outright (`onKey` skips the knob search). The console chip in
  the rail sits inside the top row's finger radius, and before this rule the chip could
  never be tapped.
* The pot names and values moved from the cached static layer to the live one: the knob's
  glow reaches 22 units past its rim and washed the 9 px label out. The captions are
  10 px over an 11.5 px mono value (the owner's standing complaint is small type).
* `PanelView.gatePotCentre(slot)` and `keyCentre(action)` expose the real hit centres so
  tests stop carrying hard-coded coordinates.
* Host checks (`tools/dspcheck.cpp` `gateKnobsPass()`): RANGE 100 % mutes / 0 % passes,
  THRESHOLD gates a note under it, RELEASE and HOLD keep a quiet probe alive past 400 ms,
  ATTACK opens 4x faster, SENSITIVITY decides a marginal note, HYSTERESIS kills the
  chatter. Guards: `LayoutTest.theGateBayHoldsSevenPotsInFourOverThree`,
  `everyGatePotWritesItsOwnParameter` (each pot moves exactly its own knob, both
  directions), `PanelRenderTest.allSevenGatePotsArePainted`.
* versionCode 79, 8,380,483 bytes, sha256
  `3841f21d7cd9e9789c985f2d9801602848c86262689cc864983d30393f55a3eb`, AAB 7,199,524 bytes
  sha256 `3519a29ca8c2cd78bd7a288e17e07fd5e7886b59594b055883079b5efa32180f`. 205 tests,
  0 failures - the two live OTA downloads need the network and can hit the sandbox
  timeout, so run them on their own if the suite reports them red.

## 1.5.57 release: the drive pedals no longer leave their own noise (2026-12-31)

Owner report: "Hilangkan suara grounding yang berisik di (fuzz, dist, dan lainnya)" - after a
note the fuzz and the distortion left a hum/hiss tail that the clean chain did not have.

* Measured on the host (`/tmp/probe/pedal.cpp`, mains hum with six harmonics at -40 dBFS plus
  -55 dBFS of hiss, note -20 dBFS): the tail after the note was **-39.5 dBFS behind the fuzz**
  and -40.9 behind the dist, against -62.4 for the clean chain. The 50 Hz residual was already
  -68 dBFS, so what the owner heard was the *broadband* residual: every expander in the chain
  works at the level the ADC handed us, and a fuzz with 40 dB of gain lifts that residual
  straight back into the room. Nothing at the input can fix it.
* `Chain` therefore mutes the mono lane **after the pedals and before the time effects**
  (`driveFloorMix_`, so a delay or reverb tail is never chopped). The first attempt was an
  `AdaptiveFloor` on the pedal output with a -38 dBFS ceiling: it caught the fuzz (tail
  -215 dBFS) but it also ducked a quiet clean note, because a ceiling low enough to catch a
  pedal's residual is also a hard threshold above a softly played note - `dspcheck` reported
  `input +18 dB: note +30.1 dB` and a clean decay lost 15 dB. Do not put a floor tracker there.
* The stage is keyed from the **guitar**: it follows `floor_.gain()`, the gain the input
  expander is holding, mapped 1.0 at -6 dB to 0 at -30 dB with a 30 ms smoothing. While a note
  sounds the input expander is open, so the mute is transparent; when the guitar stops it
  fades the pedal lane out, and the noise the pedal made goes with it.
* Result: fuzz tail -46.7 -> -211.7 dBFS, dist tail -146.6 dBFS, note +0.3 dB, decay +0.4 dB,
  clean decay identical to NOISE OFF. Library untouched (-15.3 .. -15.9 dBFS RMS, 0 silent /
  clipping / ringing / runaway / noisy), cost still 8.5 % of one core.
* Guards in `tools/dspcheck.cpp` `driveNoisePass()`: fuzz tail < -100 dBFS, dist tail
  < -100 dBFS, the note may not move more than 1 dB, and a 1.1/s decay may not move more
  than 1.5 dB - the last two are what fail if the stage is keyed from the output again.
* `AdaptiveFloor::process` grew `updateGains` (default true) so the post-drive stage can hold
  its gain through a soft reset instead of reading the fade step as signal.
* versionCode 78, 8,380,146 bytes, sha256
  `f96b61c4dc5634f33df0a86dcf9fd77483473c355444ce10941016d98eac2da6`, AAB 7,198,767 bytes
  sha256 `8300e0c4f0640a1b444ea73216e89a88850664b17d54863f85f80ab354a26e3d`. 202 tests pass.

## 1.5.36 release: readable ink on the keys and the board (2026-12-26)

Owner report: "Ukuran teks di dalam tobol tidak terlihat karena terlalu kecil, perbesar
lagi ukuran teks nya" and "Ukuran Teks di blok nama pedal juga terlalu kecil".

* Key labels: `drawButton` 15 -> **20**, `drawTransport` 26 -> **32**. The framed cap is
  58 units tall, so a 20 px label still leaves 22 units of air above and below it.
* Pedal names: `DECK_NAME_TEXT = 23f` (was a hard-coded 15). The baseline is
  `plate.centerY() + textSize * 0.36f` instead of a fixed `+5.5f`, so the word stays
  optically centred when the size changes again. The plate is 37 units tall and the
  shrink-to-fit guard still runs first, so FLANGER and CHORUS sit inside the plate.
* Nothing else moved: the geometry, the frames and the POWER switch are untouched.
* 153 tests pass. versionCode 57, 8,267,178 bytes, sha256
  `960064da75fb591b368858bfca8e1dec8e724a89b6c6173d3fa56883198080d0`.
  Snapshots: `/tmp/keys-frame.png`, `/tmp/deck-names.png`, `/tmp/deck-names2.png`.

## 1.5.35 release: every key wears the display's frame (2026-12-26)

Owner request: "Setiap tombol harus memiliki freme yang sama seperti LCD, kecuali tombol
power."

* `drawKeycap` now opens with the same three-part stack as `drawLcdFrame`, scaled down:
  a chamfered plate (`KEY_CHAMFER = 10f`), the **neon light pipe** in three passes
  (8 px @ 40, 4 px @ 110, 1.8 px @ 255) with the identical blue -> cyan -> indigo ->
  violet -> magenta gradient, then a gunmetal collar (`inset(r, 4f)`) with a lit top lip.
  The gradient runs across each key, so every key is blue on its left and magenta on its
  right, exactly like the display.
* The machined cap moved inside the frame: `inset(r, 8f)`, chamfer `cut - 3f`, silver
  gradient, grain, dome highlight and seat shade clipped to that path. The bevel lines sit
  at `top + 9.6f` / `bottom - 9.6f` because the cap no longer reaches the rect edge.
* The old per-key accent *ring* is gone - the neon rail is the frame now - but the accent
  LED dot stays, so TUNER, TEMPO and the transport OFF still report state.
* POWER is untouched: it stays the round switch with the RGB ring, as the owner asked.
* `PanelRenderTest.theDisplayBezelAndTheKeysStandOffTheBlock` gained the key-frame guard:
  it samples each rail of the MENU key and demands blue on the left, magenta on the right,
  then reads the lip/seat at 9.8 units in. A key that loses its frame fails the build.
* 153 tests pass. versionCode 56, 8,267,226 bytes, sha256
  `f3a5a098d89881b805e0b5108a4ff058ba797694b36ce07633b2b8d691fe9b34`.

## 1.5.34 release: the POWER switch is a real switch now (2026-12-26)

Owner report: "Tombol power kurang besar".

* The switch grew from d 70 to **d 106**. `POWER_OVERHANG = 18f` lets its hit rect stand
  18 units past its own row top and bottom, so `powerRadius` (still `min(w, h) / 2 - 2`)
  returns 53 instead of 35. It is the only key that is not 200 x 74, and
  `everyPanelKeyIsTheSameSize` now asserts exactly that: same width, at least 30 units
  taller than a key.
* Room check: the rect is (1318, 22)-(1518, 132) at 1920 wide, so it clears the display's
  right rail (1303) and stops 8 units above TEMPO at 140. `thePowerSwitchSitsAboveTempo`
  compares centres now, not tops, because the switch is no longer top-aligned with TUNER.
* The glyph is drawn from the radius (`glyph = radius * 0.33f`) instead of fixed numbers,
  so it stays proportional when the switch is resized again.
* The halo factor dropped 1.55 -> 1.38: at the new size the old factor reached over TEMPO.
* 153 tests pass. versionCode 55, 8,267,232 bytes, sha256
  `270ee4924746fc1ed024e17ef4ee0879de4637e9d54f1aa22f0365b66e720178`.

## 1.5.33 release: a round POWER switch at the top of the right column (2026-12-26)

Owner request: "Posisi tombol power pindahkan ke atas, dan buat menjadi tombol power yang
bulat (push)", then "Tombol power tidak perlu ada teks, cukup tombol saja".

* Geometry: the right column is now POWER (row 0), TEMPO (row 1), free (row 2), PEDAL
  (row 3). The switch shares the top row with TUNER, which is where a hardware unit puts
  its mains switch. `LayoutTest.thePowerSwitchSitsAboveTempo` pins it; the two tests that
  tapped `rowY[1]` for POWER now tap `rowY[0]`, and `menuKeysFlankTheLcdOnBothSides`
  expects `power` before `tap`.
* The hit rect stays 200 x 74 - the same key part as the rest of the column, so
  `everyPanelKeyIsTheSameSize` still holds - but the *drawing* is a circle inscribed in it:
  `powerRadius(r) = min(w, h) / 2 - 2`.
* `drawPowerKey` is a turned-aluminium dome: cast shadow, a graphite side wall at `+5f`
  (the button stands proud), a radial `SILVER_HI -> SILVER_SEAT` face, concentric spun-metal
  turns every 2.4 px, then a **sunk LED channel** at `radius - 4.5f` (6 px wide). The glyph
  is engraved into the dome (`ENGRAVE` over a `0x66FFFFFF` lip) and centred - there is no
  `POWER` caption, because the symbol is the label.
* The LED moved from the glyph to that channel: `drawPowerLed` paints a 3.4 px ring plus a
  1.1 px white core at `radius - 4.5f`, so the button reads as an illuminated push switch.
  The halo is an **even-odd annulus** (`Path` with two circles, `FillType.EVEN_ODD`): a
  plain radial gradient over the button tinted the whole dome, which hid the machined face.
* Standby keeps the ring red and dim; the dome goes dark under the wash, so the switch is
  still findable without looking lit.
* Tests: the LED checks now sample the whole hit rect instead of the old lens box, because
  the ring hugs the rim; the dome is neutral silver and cannot pass either colour test.
  153 tests pass. versionCode 54, 8,267,308 bytes, sha256
  `41f9cd56e94d367026c17f55c30cbe4ec97a9deb6b694a1115055e14a584ac07`.
  Snapshots: `/tmp/power-round.png`, `/tmp/power-round-off.png`.

## 1.5.32 release: the reference bezel and silver keys (2026-12-26)

Owner request, with the reference artwork attached: "Saya ingin LCD/DISPLAY nya seperti ini!
Dan semua tombolnya menggunakan Silver metal yang timbul seperti tombol fisik."

* `drawLcdFrame` is a rebuild, not a recolour. `chamfer(rect, cut)` returns the octagonal
  path the reference uses (45 degree corners, `LCD_CHAMFER = 26f`). The plate is drawn four
  times: dark body, then the **light pipe** - the same path stroked at 11 / 5.5 / 2.2 / 1 px
  with a horizontal `NEON_BLUE -> NEON_CYAN -> NEON_INDIGO -> NEON_VIOLET -> NEON_MAGENTA`
  gradient and falling alpha, which is what makes it glow instead of looking printed.
* Inside it: a gunmetal bezel (`GUNMETAL_HI/GUNMETAL/GUNMETAL_LO`) with a lit top lip, a
  dark seat, corner seams along the chamfers and 5 px ticks at the four mid points - the
  detail that reads as machined. Then the well, then the glass: a vertical
  `#1A2A38 -> #0C141D -> #05090E` gradient, a radial sheen at 30 % height, a black inner
  shadow and one diagonal reflection clipped to the pane. The four screws and the scanlines
  are gone; the reference has neither.
* `drawKeycap` is now machined aluminium: cast shadow, a graphite side wall (`lift = 6f`),
  a brushed face (`SILVER_HI -> SILVER -> SILVER_LO -> SILVER_SEAT`), horizontal grain lines
  every 3 px, a dome highlight, an inner shade over the lower 38 %, a 1.6 px white top lip
  and a 2 px dark seat. Lettering is **engraved**: `Palette.ENGRAVE` over a light lip
  (`0x66FFFFFF` one unit lower), the inverse of the old white-on-navy pass. The accent LED
  and its ring stay, so TUNER (cyan), TEMPO (amber) and the transport OFF (red/green) still
  report state.
* The POWER label follows the same engraving; its lens is unchanged (RGB wheel on the live
  layer). The standby caption moved to the display's own amber (`LCD_TEXT` / `LCD_DIM`).
* Glass content inset grew from 18 to 26 units: the new bezel is thicker and the readout
  used to touch it.
* Tests: `theDisplayBezelAndTheKeysStandOffTheBlock` was rewritten around the new hardware -
  the screw check is gone, and it now asserts the left rail is blue, the right rail is
  magenta, the bezel face is brighter than the glass, and the cap face is *neutral* silver
  (r/g/b within 14/16) above 150 luminance, so the keys cannot silently turn navy again.
* 152 tests pass. versionCode 53, 8,267,388 bytes, sha256
  `4711e26384f952d77fd4cd3d7c0077c2d4def90c1a3fe5861bccccbbdfe6eba4`.
  Snapshot: `/tmp/panel-display.png`.

## 1.5.31 release: the POWER lens is an RGB LED (2026-12-26)

Owner request: "bisakan led pada tombol power menyala kelap-kelip RGB?"

* The lens left the static layer. `drawPowerKey` now paints only the keycap shell and the
  engraved `POWER` label; `drawPowerLed` paints the halo, the recessed well and the glyph
  on the live layer, which the 33 ms `animator` already invalidates. A static lens could
  never cycle, and the state colour would have been baked into the cached bitmap.
* `powerLedColor(atMillis)` sweeps `Color.HSVToColor` through the wheel once per
  `LED_CYCLE_MS` (2400 ms) while `powered`, and returns a steady `Palette.RED` when not, so
  the switch stays findable on the standby face. `powerLedPulse(atMillis)` multiplies the
  halo alpha and the glyph alpha by 0.62 .. 1.0 with two breaths per cycle (~0.8 Hz) - it
  reads as a live LED, not as an alarm.
* A 1.2 px white core rides on the glyph at 120 alpha so the power symbol stays legible at
  the dark end of the wheel (deep blue and violet).
* `LED_RADIUS = 15f` and `LED_CYCLE_MS` are internal constants; `powerLedClock` is the test
  hook that pins the phase (`null` = `SystemClock.uptimeMillis()`).
* The small POWER lamp in the bottom strip stays a state lamp (green/red): the button LED
  is decoration, the strip lamp is status.
* Guards: `PanelRenderTest.thePowerLensCyclesThroughRedGreenAndBlue` (counts red-, green-
  and blue-dominant pixels in the lens at three pinned phases, then asserts the pulse peak
  and trough differ by more than 0.2) and the reworked
  `thePowerKeySwitchesThePanelAndStaysLitInStandby`, which now asks for *any* saturated
  colour while on (a green-only check would be false at two thirds of the wheel).
  Snapshots per phase: `/tmp/panel-power-led-<ms>.png`.
* 152 tests pass. versionCode 52, 8,267,250 bytes, sha256
  `757b37f08a66a57e85d0be18e941f7c33ab0df87f34ff94e1e1dbea6a2591e96`.

## 1.5.30 release: the EDIT key is gone, and with it the chain-order sheet (2026-12-26)

Owner request: "hapus tombol EDIT karena itu tidak diperlukan". EDIT was the only way into
`ChainOrderSheet`, so the sheet went with it.

* `buildGeometry` left stack is `0 to tuner, 1 to menu, 3 to save`: row 2 is empty, mirroring
  the empty row 2 of the right column (TEMPO, POWER, free, PEDAL). Both freed rows are held.
* `edit` left `navLabel`, `NAV_ACTIONS` and `MainActivity.onNav`; `showChainOrder()`, the
  `ChainOrderSheet` import and `ui/ChainOrderSheet.kt` are deleted. `ChainOrderTest` keeps
  the native-order contract and the preset-storage tests, and drops the two sheet tests.
* The order itself is untouched: presets still carry `"chain"`, `Preset.sanitizeChain` still
  pins the stereo bus and the maximizer, and `AudioEngine.setChainOrder` still runs on load.
  Nothing about the sound of a preset changed - only the editor is unreachable now. If a
  reorder UI comes back, rebuild it against `Modules.MONO_LANE` / `Modules.STEREO_BUS`.
* Guard: `LayoutTest.theEditKeyIsGone` (`keyRect("edit")` null, the freed row sends nothing)
  plus updated `everyPanelKeyIsTheSameSize` / `menuKeysFlankTheLcdOnBothSides` lists.
* 151 tests pass. versionCode 51, 8,267,158 bytes, sha256
  `7443fa3e8c09674bf5f69606f112d0c10af6d2f423a273e537c957e955e52ad8`.

## 1.5.29 release: one POWER key switches the unit in place (2026-12-26)

Owner request: "tambah 1 tombol POWER untuk fungsi (on/off) alat ini tanpa harus keluar
aplikasi agar terkesan seperti alat fisik yang nyata dan profesional". The old power was a
30 px circle at the end of the status strip, and pressing it ran `standby()`, which hid the
panel, showed the splash again and stopped the engine - i.e. it left the "device".

* `PanelView` gains a full keycap POWER key in the right column, row 1 (under TEMPO, the
  only row left free after 1.5.28). `drawPowerKey` paints the same shell as every other key
  plus a recessed lens: a green glyph with a halo while the chain runs, a red glyph while
  the unit is off, and an engraved two-pass `POWER` label.
* The action is `power` now (was `exit`), so `MainActivity.togglePower()` owns both
  directions: off closes the engine and sets `panel.powered = false` **without touching
  `panel.visibility`**; on runs the normal `launchEngine(wantInput = granted)` path, so the
  microphone permission flow is unchanged. `standby()` is gone.
* `drawStandby` is the unit powered down: a near-black wash over the whole panel, the POWER
  key drawn again on top (so it stays lit and findable), and `STANDBY` /
  `TEKAN POWER UNTUK MENYALAKAN` on the glass. `onTouchEvent` short-circuits when
  `!powered`: the switch answers, every other control is dead.
* The status strip ends with a POWER lamp now (green/red, glow when on) instead of the old
  round key, because the key moved to the panel column.
* `launchEngine` wraps `AudioEngine.start` in `runCatching` and records the failure: a
  native library that will not load must read as ENGINE GAGAL, not as a force close. The
  Robolectric fuzz test (`CrashProbeTest`) found this the moment POWER could start the
  engine from the panel.
* Guards: `LayoutTest.thePowerKeyIsLiveWhileTheUnitIsOff` (the switch answers while off,
  nothing else does), `PanelRenderTest.thePowerKeySwitchesThePanelAndStaysLitInStandby`
  (green ink in the lens while on, zero green and >60 red while off, glass near black in
  standby), `ActivitySmokeTest.thePowerKeyTurnsTheUnitOffInPlace` (panel stays VISIBLE).
* 152 tests pass. versionCode 50, 8,267,338 bytes, sha256
  `16109ec318ab2e5983f0e3e88ff082de9b3a09b075e14b672568857501915da1`.
  Snapshots: `/tmp/panel-power-on.png`, `/tmp/panel-power-off.png`.

## 1.5.28 release: the PAGE keys are gone, their rows are held (2026-12-26)

Owner request: "saya tidak ingin ada tombol Page, hapus saja, disitu akan ditempatkan
tombol lain saja nanti". The right column had four keys - TEMPO, ◀ PAGE, PAGE ▶, PEDAL -
and the two PAGE keys stepped the pedal deck (`stepPedal`).

* `buildGeometry` now adds only `tap` on row 0 and `pedals` on row 3 of the page column;
  rows 1 and 2 are empty on purpose, at the same 200 x 74 size and 26 gap, so the next
  keys drop straight in. TEMPO and PEDAL keep their positions.
* `pageDown` / `pageUp` left `navLabel`, `NAV_ACTIONS`, the touch `when` and
  `MainActivity.onNav`. The `deckPrev` / `deckNext` branches stay (no UI emits them, but
  `stepPedal` is public and the picker path may use it again).
* No feature is lost: tapping the glass still cycles the LCD page, so `PAGE n/4` in the
  read-out keeps moving (`MainActivity.onLcdTap`).
* Guards: `LayoutTest.thePageKeysAreGoneAndTheirSlotsAreEmpty` asserts `keyRect` returns
  null for both actions, that a tap on the two freed rows sends no nav event and does not
  move `pedalIndex`, and that TEMPO/PEDAL are still present. `everyPanelKeyIsTheSameSize`
  and `menuKeysFlankTheLcdOnBothSides` were updated to the six-key layout.
* 149 tests pass. versionCode 49, 8,267,148 bytes, sha256
  `0152282a842f79d6ce9ed21b111bee03f411f92b37d84cbc764f2dfc157a1615`.

## 1.5.27 release: the glass has its own amber palette and larger type (2026-12-26)

Owner report: "warna teks di dalam display harus berbeda dengan warna teks di luar display"
and "ukuran teks kurang besar, naikkan lagi misalnya 17". Both were true: `LCD_TEXT` was
`#9FE4FF` and `LCD_BRIGHT` `#F0FCFF`, i.e. the same pale white as `LABEL`, and the smallest
readout lines were 9.5-13.

* `Palette` now carries the glass's own family, used nowhere outside the bezel:
  `LCD_TEXT #FFC46B` (amber labels), `LCD_BRIGHT #FFF3D6` (warm white titles and values),
  `LCD_DIM #B4863F` (muted amber for OFF) and `LCD_ON #7CFFC4` (mint state lamp). The panel
  keeps its cool white `LABEL`, steel `LABEL_DIM`, cyan and glass-blue blocks.
* `drawLcdText` is the only LCD text entry: it sets a phosphor glow
  (`setShadowLayer(size * 0.30, 0, 0, withAlpha(color, 90))`) and clears it again, because
  `textPaint` is shared with every other label.
* Sizes grew: BANK/PRESET 13 -> 17, title 31 -> 34, BPM 17 -> 19, pedal name 13 -> 17,
  ON/OFF 11 -> 14, `comp : x` 10 -> 15, the bank line and the CHAIN/PAGE row 9.5 -> 15. The
  rows moved with them: blocks 120..196, `comp` at 222, bank at 250, chain at 288, so the
  lowest baseline still clears the glass bottom (glass is `screenRect` inset 16).
* The lit GLOBAL block takes dark ink (`Palette.CHASSIS`) on an amber gradient, the way a
  backlit legend does, and the selected pedal block is ringed in mint.
* `CHAIN` keeps its full read-out at 15 by reserving 86 units for `PAGE n/4` instead of 104.
* Same paint-alpha trap as 1.5.26, second time: the amber GLOBAL gradient was invisible
  because the previous `fill.color` left alpha 0x33 on the paint. Set `fill.alpha = 255`
  before a shader whenever a translucent `fill.color` came before it.
* Guard: `PanelRenderTest.theGlassHasItsOwnWarmPalette` counts warm pixels (`r > 120 &&
  r - b > 45`) inside the glass (> 300) and inside the MENU key face (exactly 0), so the
  inside/outside split cannot silently collapse again.
* 148 tests pass. versionCode 48, 8,267,383 bytes, sha256
  `8934b5be14d847cc47fbfcc9a91e5bf307192c90d07b67bff4050f2611440de6`.

## 1.5.26 release: the display is a bezelled module and every key is one part (2026-12-26)

Owner report: "blok display masih belum 3D, ukuran tombolnya pun tidak sama". Both were
true: the LCD was a flat rounded rect painted on the block, and the page keys were 193
wide against the menu keys' 224 while the transport row was 50 tall against 74.

* `buildGeometry` now derives the display from `screenRect` (the bezel plate, 0.387..0.679
  of the design width, y 12..352) with `lcdRect` = that plate inset 16: the glass. The
  page block is `screenRect.left - 8 .. pageRight + 6`, computed after the screen instead
  of from a stale `lcdRect`.
* One key size for the whole panel: `keyW = 200`, `keyH = 74`, `keyGap = 26`. The menu
  stack centres its keys on the nav column, the page stack right-aligns on `pageRight-10`,
  and the transport row under the glass is three keys of `(glass.width / 3)` at the same
  74 height. `LayoutTest.pageX` moved 1422 -> 1418 with the narrower page column.
* `drawKeycap` is the only key renderer now (`drawButton` and `drawTransport` are thin
  wrappers that differ only in text size). It paints a cast shadow, a 5-unit extruded
  side, a three-stop cap face, a lit top lip, a dark seat, an accent ring with a glowing
  LED, and the label twice - a dark copy one unit down, the bright one on the cap - so
  the text reads as engraved.
* `drawLcdFrame` is a moulded module: cast shadow, metal plate with a lit top lip and a
  dark bottom lip, a stepped well, the glass sunk into it with an inner shadow, scanlines,
  a diagonal reflection sweep, and four metal screws in the corners.
* `drawBlockFrames` gives the menu, display and brand blocks the same lit top lip and dark
  bottom lip, so the whole top row stands off the chassis.
* **Paint alpha trap**: `Paint.setColor` with a translucent colour leaves that alpha on the
  paint, and `setShader` is modulated by it, so a shadow colour made the next gradient
  nearly invisible (the screws first rendered at luminance 20). Restore `fill.alpha = 255`
  before every shader after a translucent `fill.color`.
* Guards: `LayoutTest.everyPanelKeyIsTheSameSize` (all eight side keys identical, transport
  as tall), `keysKeepTheirSizeOnAWideScreen` (2400x1080 keeps 200x74),
  `theDisplayIsGlassSunkIntoItsBezel` (plate bigger than glass on every side, glass above
  the transport row), and `PanelRenderTest.theDisplayBezelAndTheKeysStandOffTheBlock`
  (screw brighter than the moulding, bezel brighter than the glass, key lip brighter than
  its face, face brighter than its seat, shadow under the key darker than the face).
  Snapshots: `/tmp/panel-display.png`, `/tmp/panel-full.png`.
* 147 tests pass. versionCode 47, 8,267,381 bytes, sha256
  `ed06240ac1d26c24c67376784ec8e77cd3c3b5cdaee5de9b2b1c665107ad4cc3`.

## 1.5.25 release: the brand head prints ALTOMAGIC once, as a 3D badge (2026-12-26)

Owner report: "di blok atas kanan mengapa ada teks ALTOMAC? seharusnya ALTOMAGIC, jangan
dobel". The head stacked three lines - `ALTOMAC` at 25 px, the tagline, then `ALTOMAGIC`
again at 16 px - so the brand read as two names. Now there is one wordmark.

* `PanelView.drawWordmark(c, "ALTOMAGIC", box)` paints it as a badge: `Palette.brandType`
  (`sans-serif-black`, tracking 0.06) is extruded through eight progressively darker
  copies, lit by a cyan `setShadowLayer` underglow, faced with a white-to-steel-to-cyan
  `LinearGradient` and closed by a dark seat plus a white specular stroke. The size starts
  at 92 % of the box height and shrinks to the box width, so the mark never runs into the
  USB OTG / version chips.
* `drawBrand` hands it `(left+96, 32) - (right-6, 82)`, a cyan gradient rule at y 88..90
  and the tagline at baseline 103. The second `ALTOMAGIC` line and the `ALTOMAC` label are
  gone; the brand is printed once, in the biggest type of the head.
* The wordmark lives in the cached static layer, so it costs nothing per frame.
* Guard: `BrandingTest.panelWearsOneAltoMagicWordmark` groups ink rows (luminance > 110)
  in the text column into bands, requires the tallest band to be at least 16 rows and
  every other band at most 8 (the tagline). Reverting to ALTOMAC + ALTOMAGIC yields a
  second 12-row band and fails.
* 144 tests pass. versionCode 46, 8,267,289 bytes, sha256
  `d80a82dffd428e28d43baf3699a6fb5748af3dff47fccd21f5f66cd8247b7080`.

## 1.5.24 release: the right block became a master section (2026-12-25)

The top-right block is one card again: a brand head, the level meters and the gate, stacked
and separated by their own rails. `drawBrand` now paints a plate (lit top lip, dark bottom
lip) that carries the launcher artwork, ALTOMAC, the tagline and ALTOMAGIC, plus two
`drawChip` pills - USB OTG and the running version - so the firmware number is a part of the
header instead of a floating line of text. `drawWell` is the shared recessed bay: dark
gradient, black lip on top, light hairline at the bottom, which is what gives the block its
depth without a single image.

The meter left the single dark strip and became **MASTER LEVEL**: two bays, IN and OUT, each
28 segments, drawn by `drawLadder` with a bloom under every lit die, a near-white core
fading to the accent and dark sockets in between; a falling white peak tick rides on top.
IN came from `AudioEngine.inLevel` and was never shown before - it is now, with a decaying
`inPeak` that mirrors the engine's own peak release. Values sit in a right-hand gutter
(`-24.4`), the dB scale (-60..0) under the OUT ladder and the clip-peak chip (`PEAK -6.1 dB`)
in the section title row. `levelInk` colors both the readouts and the chip: green, amber past
74 %, red past 92 %.

The gate is a `NOISE GATE` deck: the bay rail shows the title, "ALWAYS IN THE CHAIN", an
OPEN/CLOSED pill (green/red, with its own lit LED) and the gear that opens the console. Its
three pots were **hit-tested but never painted** - `knobs` carried them with `GATE_DECK`,
while every drawing pass only walked the deck plates - so the block looked empty. They are now
34-unit chrome pots at r 30 on the live layer via `drawKnob` (knurled collar, bevelled cap,
cyan travel arc, halo), with the parameter name and its value under each. The old ticks were
dropped because the value arc already reads as travel. The reduction rail became an 18-segment
ladder (the DSP ceiling is 18 dB) that runs amber and turns red over the last four.

Geometry moved into a master section: the brand head ends at 112, ladders at 146/180, the gate
bay 236..430, pots at y 332 on a 46/115/184 step. `PanelView.meterPreview` (linear IN, OUT,
peak and reduction dB) and `gateOpenPreview` are test hooks, the same idea as
`spectrumPreview`, because the engine meters need a running stream.
`theMasterSectionLightsBothLaddersAndTheGateDeck` renders silence, then a level, and counts
green pixels inside both bays - it fails if the ladders stay dark. `LayoutTest` and
`PanelRenderTest`'s pot coordinates moved to the new step, and the gate gear tap moved to the
header rail (1876, 255). 143 tests pass. versionCode 45, 8,267,776 bytes, sha256
`cd4e4bbaf29c40aa439923b01da6fc5fb728ba1cdad2bb7e34edccb5f091d126`.
The bundled `ota_manifest.json` still keeps `sha256: ""`, and its `size_bytes` can trail the
published APK by a few bytes: the number describes the file it travels inside, so writing the
final size back changes that size again. `UpdateManager.UpdateInfo` never reads it.

## 1.5.23 release: the left block got a live spectrum and two vertical faders (2026-12-25)

The top-left block, empty since the mixer left in 1.5.21, is now the panel's instrument
display. `dsp/Spectrum.h` adds `SpectrumAnalyzer`: a 1024-point Hann window with a radix-2
FFT, run on the audio thread once per 1024 samples, folded into 48 logarithmically spaced
bands (40 Hz-16 kHz) and published through `std::atomic<float>` (`kValues = 96`: bands then
peak caps). Band magnitudes are read by interpolating the fractional bin for each band
centre - reading bin ranges directly left the lowest dozen bands sharing one bin and turned
the bass end into a plateau. Rising bands climb at 0.55 and fall at 0.18 for a natural
"playing" motion, peaks decay 0.012 per analysis, and a 3 dB/octave tilt keeps the top of a
guitar rig visible. `AudioEngine` owns one analyser (`spectrum`), prepares it with the real
stream rate, feeds it `outL/outR` after `chain.process` and clears it on stop;
`NativeEngine.nativeGetSpectrum` copies the atomics out, `AudioEngine.readSpectrum` returns 0
when the engine is not running (which is what dims the graph). Host harness on a 48 kHz sine
locks the band: 82/440/1200/3000 Hz peak at bands 6/19/27/34, silence reads 0.000.
`PanelView` draws the block as recessed glass plus dB grid and frequency marks in the static
layer, then bars (level-tinted, lit tip), a cubic curve over their tops with a glow and
falling peak caps, plus a pulsing LIVE lamp. The volume keys (`volUp`/`volDown`, `volRect`,
`volReadRect`, the CHECK knob and its `ctrlCx/ctrlCy` housing, `drawVolumeStatic/Dynamic/Key`,
`drawControlKnob`) are gone. Two vertical faders now share that block, both driven by a
`Fader` holder (`label`, `param`, `min`, `max`, `unit`, `rect`, `hit`, `drag`, `shown`):
OUTPUT (global param 1, 0-100 %) and INPUT (global param 0, 0-24 dB, the range from
`AudioSettings.MIN_GAIN/MAX_GAIN`). Each reports `onFader(param, value)` while dragged and
`onFaderCommit()` on release; `MainActivity.onFader` writes settings, preset and DSP in one
place (`stepVolume` and `VOLUME_STEP` deleted). Because the faders own the gain staging, the
INPUT GAIN and OUTPUT VOLUME sliders are gone from `SettingsSheet`: its `gainCard` became a
`meterCard` that keeps `LevelMeters` and says the levels live on the panel, and the
`onInputGain`/`onOutputVolume` callbacks were dropped from the sheet's interface. The dB
scale of the graph moved into a 20 px left gutter (`SCALE_GUTTER`) so the bars never paint
over it, and the LIVE lamp sits next to the SPECTRUM title, leaving the top right to the two
fader labels. The bundled `ota_manifest.json` keeps `sha256: ""` - it travels inside the APK
it would have to hash, and `theBundledManifestMatchesThePublishedRelease` pins that. The `panels` list and the dead
per-module status switch went with it; the gate's OPEN/CLOSED line and GR bar moved under the
gate strip. The panel tick now calls `AudioEngine.poll()`, so the IN/OUT meter moves for the
first time. Tests: `PanelRenderTest` gains a pixel-count check that the graph lights up and
that the fader cap is painted, and a drag test; `LayoutTest`/`ActivitySmokeTest` volume-key
tests were replaced by fader drags and `onFader` mapping, plus a second drag test on the
INPUT fader. 142 tests pass. versionCode 44, 8,250,959 bytes, sha256
`de05ef347bf732de743e8af8f86e733e3d56bef5c25964d6e16061dd4edfd215`.

## 1.5.22 release: the popup's type chips recursed into themselves (2026-12-25)

`MainActivity.onSettings` builds a `ModuleSheet.Callback`, and its `onType` override called
`onType(moduleId, typeIndex)` unqualified. Inside an anonymous object that name resolves to
the override itself, so every tap on a type chip (TUBE OD / CLASSIC / FUZZ / HIGH-GAIN and
friends) recursed until the 8 MB stack ran out: `StackOverflowError` in
`MainActivity$onSettings$1.onType(MainActivity.kt:564)`. It is now
`this@MainActivity.onType(...)`. A scan of every `override fun` in `app/src/main/java` found
no other self-call. `DialogProbeTest.changingAPedalTypeFromItsPopupDoesNotRecurse` opens the
popup through `activity.onSettings("dist")`, walks the dialog for the type chips, clicks the
second one and asserts the sheet is still showing - and it fails with the exact
`StackOverflowError` when the fix is reverted, so the regression is pinned. 138 tests pass.
versionCode 43, 8,234,302 bytes, sha256
`7389ca90b80ad5cd3615255373911926427c467f60da06c5b54dd90dd1152982`.

## 1.5.21 release: the dynamic mixer left the left block (2026-12-25)

The ACTIVE PEDAL MIXER list in the top-left block duplicated the per-pedal mixer popup, so
it was removed whole: `MixerBlock`, `mixerBlocks`, `mixerViewport`, `mixerContent`,
`mixerScroll`, the scroll-grab state, its knobs (which `layoutMixer` injected into `knobs`),
the `mixerUp`/`mixerDown` nav keys and their repeat entries, `drawMixer`,
`drawMixerBlock`, `drawMixerKeys`, `drawMixerScrollBar` and the touch branches that scrolled
it or hit a block's ON pill. `preset` no longer calls `layoutMixer`. The block frame from
`drawPanelsStatic` stays and is deliberately empty, ready for the next feature; the popup
mixer (footswitch hold) is untouched. `onlyActivePedalsGetAMixerBlock` and
`theMixerScrollsWithoutTouchingTheValues` were replaced by `theLeftBlockHoldsNoControls`,
which sweeps 16 drags across the block and asserts no listener callback fires and no
parameter moves. 137 tests pass. versionCode 42, 8,234,773 bytes, sha256
`0ffa65d435756c56fecb5fd2694423563a6e5b2ba32e889ef6c1be829370279c`.

## 1.5.20 release: the tape-echo delay line crashed the audio callback (2026-12-25)

The native trace from 1.5.18 was symbolised against `ALTOMEDIA/symbols` (the shipped .so is
byte-identical to the one those symbols belong to). Load base `0x72c8880000` - the only
candidate that produced a coherent chain - gives: `DelayLine::readInterp` (TimeFx.h:29) in
`TapeEcho::process` (Studio.h:245) in `Chain::process` (Chain.h:583) in
`AudioEngine::onOutputAudio` in the Oboe callback. So a delay buffer was indexed out of
bounds. `readInterp` trusted its argument: a NaN delay skipped `clampf`, cast to an
arbitrary int and read outside the vector; an unprepared line (`size_ == 0`) made `clampf`
return the upper bound (-2) and read `buffer_[2]` of an empty vector; `% size_` divided by
zero. It now returns 0 for a line shorter than 4 samples or a non-finite delay, clamps the
index and replaces the modulo with a branch. The NaN itself came from a stream rate of
0 Hz: `wowInc = 0.6f / sr_` is infinite, `sin(inf)` is NaN. The rate is now sanitised in
`AudioEngine::openOutput` (falls back to the requested rate, then 48 kHz), in
`Chain::prepare` and in `DelayLine::prepare`; `OnePole::setCutoff` and `TapeEcho` also
refuse non-finite input. `Chain::process` clamps `n` to `maxBlock_`. `AudioEngine` counts
callbacks in flight (`CallbackScope`) and waits for that count to reach zero before
`prepare()` may reallocate, so a straggler cannot read freed memory. `CrashHandler` now
prints `dladdr` names (`libaltomagic.so+0x1a58 am::DelayLine::readInterp`) and scans all of
`/proc/self/maps` for the mapping line. Verified on the host: the old headers hang or die
on a 0 Hz prepare with NaN delay, the new ones return silently. versionCode 41, 8,251,068
bytes, sha256 `3b2fa389e5793e556da6c475b8e6e1d622f4a62cb7c068bc44fc728858f1b92a`.

## 1.5.19 release: the microphone was the reason the system stopped the app (2026-12-25)

The 1.5.18 report settled it: "dihentikan sistem saat berada di latar belakang (bukan
crash)", with two `memori` entries at level 20 - which is `TRIM_MEMORY_UI_HIDDEN`, not
pressure. So the app never crashed: the process was stopped after it left the screen, with
the input stream still open and no foreground service holding it. `onStop` now closes the
engine (`AudioEngine.stop()`, `engineSuspended = true`) unless `backgroundAudio` is on, and
`onStart` brings it back quietly. `Trail.start` no longer deletes the file - that wiped the
one record of the dead session; it appends a `=== sesi baru` mark, `previous()` returns the
part before it, and `dropPrevious()` trims after the report is dismissed. `take()` returns
null for the background note, so no dialog is raised for ordinary Android behaviour.
`onTrimMemory` only reports MODERATE/LOW/CRITICAL as pressure.
versionCode 40, 8,251,116 bytes, sha256
`496002b21f170518da67d20fd0e17ba07d333a5f667e67c50805b29e86839911`.

## 1.5.18 release: a trail that outlives the process (2026-12-25)

1.5.17 came back with "berhenti tanpa stack Java saat di depan layar" and no
`native_crash.txt`, so the process is being killed, not crashing on a signal. `Trail`
writes a rolling file of what the app did - start, resume, stop, power on, engine result,
every sheet by class name, every OTA offer, the installer hand-off - plus a memory sample
every 15 s (native MB, Java MB, threads, audio state) and a watchdog that notes a main
thread silent for more than 6 s. That file survives SIGKILL, and the report prints the last
4 000 characters under "jejak terakhir". The report title now names the build that wrote it
and the build installed, so a stale report cannot be mistaken for a new crash again.
`settle`: the panel is back on the GPU (the artwork is cached bitmaps, so the software
layer was only costing an 8 MB frame buffer and a main-thread copy per frame) and
`android:largeHeap` is on. The native signal handler now chains to the previous handler
(ART's, for null checks) before re-raising, instead of replacing it, so it cannot turn a
Java NullPointerException into a hard kill. versionCode 39, 8,234,699 bytes, sha256
`09b0dc986e5cfbd7c12cbd1239c75d0c4f322578de48c86f069bf3ad1378699c`.

## 1.5.17 release: the native engine stops freeing its own buffers (2026-12-25)

The field report carried no Java stack, which points at the NDK. The audit found three
real faults. (1) `AudioEngine::openOutput` reset `monoBuffer_`, `outL_` and `outR_` on
every start, and `start()` ran from `onStreamError` - an Oboe thread - so a disconnect
(cable out, screen off, route change) reallocated the buffers the audio callback was
still writing into: use-after-free, and a death with no tombstone of ours. The buffers are
now one fixed `kBufferFrames` allocation made in the constructor and never replaced, and
`FloatRing::reset` clears the counter instead of `resize`-ing the vector under the input
callback. (2) Reconnects move to `restartLoop()`, a private thread fed by
`requestRestart()`, so no stream is closed from inside its own error callback. (3) Every
JNI entry now rejects a null handle, and `nativeGetMeters` checks the array length.
`CrashHandler.cpp` installs SIGSEGV/SIGABRT/SIGFPE/SIGILL/SIGBUS handlers in
`JNI_OnLoad` and writes signal, fault address, backtrace and the `libaltomagic.so` mapping
to `native_crash.txt`, which `CrashLog.take` prefers over the Java files; the matching
unstripped libraries live in `ALTOMEDIA/symbols/` so `addr2line` can name the frames.
On the Java side `KnobView.onDraw` returned a zero-radius `RadialGradient` whenever the
layout handed it a tiny size - confirmed as `IllegalArgumentException: ending radius must
be > 0` by `ViewSizeAuditTest` - and that is the mixer popup crash; it is fixed and the
test now sweeps 0x0 up to 104x108. `CrashLog` also records `backgrounded` on stop and the
memory level on trim, so a system kill in the background stops looking like a crash.
versionCode 38, 8,234,468 bytes, sha256
`a7617b4a916eb017589500ea8a595c77ecbe27423a60a8483d2e9e54c5c273a7`.

## 1.5.16 release: no dialog, no draw, no crash (2026-12-25)

Field reports of force closes on a device with no trace - one while the app sat idle
after launch (the OTA sheet arrives 1.2 s in), one when the pedal mixer popup opened -
pointed at `Dialog.show()` throwing `BadTokenException` / `IllegalStateException` when the
window is not attached, which a JVM test can never reach. `showSheet` wraps every dialog
(OTA, mixer, settings, pedal picker, chain order, about, legal) and records instead of
dying; `onDraw` catches and records once, so a bad frame cannot take the panel down; the
crash report is now shown right after the content view so a launch failure is still
reported. `CrashLog.record` keeps non-fatal errors in `soft_errors.txt`, and a session
marker in `session.txt` (cleared in `onDestroy` when finishing) tells a Java crash from a
native one, with manufacturer, model, Android release and ABI. `DialogProbeTest` opens the
mixer for all 27 pedals and the OTA sheet with the published notes, clean.
versionCode 37, 8,201,742 bytes, sha256
`56a0909a2d1ea8bb8273b65be5d3bfd2fea95b92e09b756690906666e95952d8`.

## 1.5.15 release: the panel draws on the CPU (2026-12-25)

`panel.setLayerType(LAYER_TYPE_SOFTWARE)` takes the panel off the hardware canvas, which
is where driver-specific gradient and path faults live. To keep that cheap the switch metal
is rendered twice per geometry (`buildSwitchArt`: `switchOn`, `switchOff`) and the amber
halo once (`glowArt`), so a frame is twenty bitmap blits, the LED circles, and the cached
static layer - no shader or Path allocation at all. `artR`/`artPad` guard the blits: any
slot whose radius disagrees falls back to the live painting. The dead `drawFootswitch` is
gone. versionCode 36, 8,201,595 bytes, sha256
`44830acead59bfb1aba02897dd93cb122d20642f3ef52034fc9c35375266b60f`.

## 1.5.14 release: catch the crash we cannot see (2026-12-25)

A device-only force close left no evidence: `CrashLog.install` writes the uncaught stack
to `filesDir/last_crash.txt` and `onCreate` shows it once in a dialog. `CrashProbeTest`
drives a whole session and then fuzzes taps on a 53x37 grid over the panel with a redraw
after each, all without an exception, so a Java-side layout crash is ruled out; the trace
from the field decides the next step. The drawing also skips slots whose rect is not
sized yet, so a degenerate geometry can never build a zero radius gradient.
versionCode 35, 8,201,847 bytes, sha256
`0ad03b195ce59c12d975f7218b20a65ed46c4e6aa38fcfff86fe6011d62a8405`.

## 1.5.13 release: readable names, green LED (2026-12-25)

The pedal name is drawn at 15 px, fake bold, letter spacing 0.06, and shrinks to the plate
width when the word is long (`textSize * room / measureText`); the plate grew to
`top + 8 .. top + NAME_PLATE_BOTTOM - 2` to hold it. The LED is green when the pedal is on
(0xFF2BE465 core, green halo) and the halo around the disc follows the amber ring instead
of cyan. versionCode 34, 8,201,787 bytes, sha256
`e556e781348326d016e11074fa2be6368e69f2f9fcb5384e4bb78015f7efcd33`.

## 1.5.12 release: the stompbox sits in the middle of its block (2026-12-25)

`switchCy = slotTop + (NAME_PLATE_BOTTOM + bankH - 40) / 2`: the disc is centred in the
band between the name plate and the LED row, so it no longer rides high. The radius is
`0.285 * min(bankW, bankH)` and the LED sits at `height - 32`, which leaves a clean gap
above the bottom border instead of touching it. versionCode 33, 8,201,860 bytes, sha256
`a2e62d2d47c26751e9a185ece032e936d34c48666bd608973203adff28b3bc93`.

## 1.5.11 release: the pedal button is the stompbox of the mockup (2026-12-25)

The button is a disc now, not a slab: knurled collar (132 teeth), hex plate, amber ring
that lights with a three pass glow when the pedal is on, brushed dome with spun-metal
turns, and a blue LED with a halo at 22% / 86% of the block. `DeckSlot.bodyRect` is the
square around the disc, `slot.knobCy` is its centre, so the glow and the hit area follow
it. Off drops every metal layer to about 105/255 alpha and kills the ring and the LED.

versionCode 32, 8,202,033 bytes, sha256
`d6b8d800b49e120fb9f1a09bc13845dc6c7c68d457bc999bf835919db2058fc0`. 131 tests, the two
mirror-download tests still trip over the jsdelivr TLS handshake in this JDK.
Snapshots: `/tmp/panel-bank.png` (on), `/tmp/panel-bank-off.png` (off).

## 1.5.10 release: the BLOK 4 pedalboard ships (2026-12-25)

versionCode 31, versionName 1.5.10, 8,202,039 bytes, sha256
`8c5c5bc117c74151400bfa55879a3b0569a7339d02f02ea5cd9600ac2171a8a3`. Same routine as
1.5.9: clear the bundled hash, build, copy the APK, stamp the hash into the two external
manifests. 131 tests green.

## BLOK 4 PEDALBOARD: twenty buttons, no knobs, no pages (2026-12-25)

- `Modules.BOARD` is the display order of the twenty pedal buttons, ten to a row, in the
  order the panel prints them: COMP WAH SHELL BORVE DRST DIST FUZZ PREAMP CAB EQ /
  PITCH HARM CHORUS FLANGER PHASER ZENM TREM TAPE REV DELAY. It is display only: the DSP
  indexes pedals by their position in `Modules.ALL`, so reordering the board never
  re-routes audio, and a pedal can be dropped from it without touching the chain.
- Names follow the product: SWELL prints SHELL, BOOST prints BORVE, DRIVE prints DRST,
  DLY prints DELAY, and the ring modulator is now ZENM (id stays `ringmod`, its
  `typeSlot` and kernel are untouched, FREQ prints CHARACTER).
- A button is a stompbox slab (`DeckSlot.bodyRect`) with the name above it, four screws
  and one LED below. No pot, no percentage, no parameter value, no sequence number: the
  knobs live in the mixer panel only.
- OFF is dim metal with a dark LED. ON lights the slab, its rim and the LED - the block
  frame and the board behind it do not change a pixel.
- The board never pages: twenty buttons are always up, so there is no `deckPrev` /
  `deckNext` nav and the header is `PEDAL` on the left and `<IND - GLOBAL>` in the
  middle, with the right side empty.
- Tap still toggles the pedal (its mixer block appears or leaves), hold still opens the
  popup mixer, and the values survive both.
- Snapshots: `/tmp/panel-bank.png` all on, `/tmp/panel-bank-off.png` all off.

## 1.5.9 release: ACTIVE PEDAL MIXER ships as an OTA (2026-12-25)

- versionCode 30, versionName 1.5.9. APK in `ALTOMEDIA/altomagic.apk` and
  `ALTOMEDIA/ALTOMAGIC-release.apk`, 8,202,047 bytes, sha256
  `9d67cc80501b849aa011f280c68612e45557928389c3c75756bd3a02a0a4e095`; `aapt2` confirms
  code 30 / name 1.5.9.
- `ALTOMEDIA/version.json` and `ota/manifest.json` name that hash. The bundled
  `app/src/main/assets/ota_manifest.json` must keep `"sha256": ""`: it travels inside the
  APK it would otherwise describe, and `UpdateManagerTest` enforces the empty hash plus a
  matching version name and URL. Rebuild order that converges: clear the bundled hash,
  build, copy the APK, then stamp the hash into the two external manifests only.
- 130 tests green on this build.

## 2.0.0 ACTIVE PEDAL MIXER in the top left corner (2026-12-25)

The left panel is no longer one pedal's plate: it is the mixer of every pedal that is
on. `layoutMixer()` builds it from `Modules.PEDALS` filtered by `preset.isOn`, in
board order, and `drawMixer()` paints it.

- Header: `ACTIVE PEDAL MIXER`, `ACTIVE: nn`, `MIXERS: nn`, a status lamp, and a rule
  under them. It is drawn outside the clip rect, so it stays put while the list
  scrolls (`mixerViewport`, `mixerScroll`, `mixerContent`, `maxScroll()`).
- One block per active pedal, none for a bypassed one; there is no three-mixer cap and
  no "always compressor". Zero active pedals prints `NO ACTIVE PEDAL`.
- A block is a glass frame with the pedal name, a red `ON` pill and one pot per
  `primaryParams` entry: chrome knob, cyan ring, direction pointer, then a dark chip
  with the parameter name over its value.
- Pots outside the viewport are not registered in `knobs`: they used to swallow the
  touches meant for the pedalboard blocks underneath (the bank taps went dead).
- Scrolling: a drag inside the viewport that does not start on a pot moves the list,
  and the `mixerUp` / `mixerDown` keys at the panel's bottom right step it by 0.8 of a
  screen. Both are inert at the ends of the list, and neither ever writes a parameter.
- The ON pill inside a block toggles its pedal; the block then leaves the mixer and the
  preset keeps the values, which come back with the pedal.
- Tests: `onlyActivePedalsGetAMixerBlock`, `theMixerScrollsWithoutTouchingTheValues`
  (both probe real touch events), plus the pot centres `platePotX` / `platePotY`.

## 1.5.9 the panel is the mockup: navy glass, cyan neon, five columns (2026-12-25)

- The reference image is the layout now, zone for zone. Everything is placed as a
  fraction of `designW`/`DESIGN_H` in `buildGeometry`: pedal plate 0.5-25% of the width,
  menu stack 25.7-38.4%, display 38.7-67.9% with the preset transport under it, page
  stack 68.5-79.6%, brand and output cluster 80-99.5%. The top row ends at y 446, the
  bank header sits at 478-528, the twenty blocks fill 541-1030, the status strip runs
  1032-1080.
- One plate, not two. `panels` holds the selected pedal only, and `deckModules[1]` (the
  global block) is no longer drawn as a plate: it lives in the display as the amber
  GLOBAL block, and its console opens from the chevron. Anything that walks
  `deckModules` and indexes `panels` must use `getOrNull` or it crashes on the second
  module.
- Palette is the mockup's: chassis `#050C15`, glass `#14314A` to `#07131F`, edge
  `#1E4A66`, cyan `#35D6FF`, amber `#F0A93B`, red `#E8443F`, white labels. The bank no
  longer tints a block by pedal: every block is blue glass and the switch, its lamp and
  the cyan rim report the state. `drawDeckGlow` paints that rim.
- Pots are brushed chrome (`drawKnob`): highlight top left, knurled rim, dark pointer,
  cyan travel arc. The plate labels are two lines - name over value - like the mockup,
  and the deck block shows only lamp and value under the switch.
- The SIGNAL/PEAK/CLIP/BYPASS lamps and POWER moved into the bottom strip; the top-left
  diagnostic block and the top rail are gone, because the mockup puts the pedal plate
  there. `drawStrip` owns that edge.
- Transport keys start at the display's left edge: they used to reach into the menu
  column and swallow the SAVE key.
- LayoutTest and PanelRenderTest carry the numbers of this geometry (`platePotX`,
  `gatePotX`, `menuX`, `pageX`, `transportX`). When the layout moves, those constants
  move with it; the tests probe real touch events, so a stale number is a false failure.

## 1.5.8 the bank is switches, EDIT reorders the chain (2026-12-25)

- The twenty bank blocks are **pedal switches**, not pots. The round part is a knurled
  chrome footswitch (`PanelView.drawFootswitch`): no pointer, no tick ring, no value
  arc, no rotary drag. Tap anywhere on the block toggles the pedal, long press opens the
  mixer. The lamp and the number under the switch report the pedal's main parameter; the
  knobs stay on the plate and in the popup.
- Block chrome is navy glass (`0xFF16273A..0xFF08111B`) with a steel-blue edge, and the
  ON colour (accent border + soft halo) is painted in the dynamic pass. Do not put
  `preset.isOn` colours into `drawDeckStatic`: the layer cache keeps the stale colour.
- `EDIT` opens `ChainOrderSheet`, the signal order of the mono lane. Moving a pedal
  rewrites `preset.chainOrder`, calls `AudioEngine.setChainOrder` immediately, and
  releases the preset (`releasePresetAndReport`) because the patch is now edited.
- The chain that is heard is `kDefaultChainOrder` in `dsp/Params.h`, walked by
  `Chain::processBlock`: gate first, the 20 mono pedals in order, then the stereo bus
  (vibrato, rotary, delay, tape, reverb), then the maximizer. The stereo bus and the
  maximizer are pinned: those stages hand a left/right pair to each other and to the
  output. `Modules.DEFAULT_CHAIN` / `sanitizeChain` mirror that table and
  `ChainOrderTest.kotlinOrderMatchesTheNativeTable` fails if they drift.
- Presets store the order (`"chain"` in JSON). An older file without it loads the
  factory order, so no patch changes sound on upgrade.
- The LCD chain read-out walks the preset order, not the module table, and `fitText`
  trims it so it never runs into `PAGE n/4`.
- Not to be repeated: an edit script that slices `PanelView.kt` between two markers
  must assert `start < end`. A backwards slice duplicated the file to 1.8M lines and the
  Kotlin compiler answered with a ten-minute `OutOfMemoryError` instead of an error
  message.

## 1.5.7 the layout spec wins: twenty blocks, pots never hidden (2026-12-25)

`SPESIFIKASI LAYOUT DAN PENEMPATAN KONTROL` (pasted by the user, with a v1.54
mockup) overrides two earlier decisions, so do not "fix" these back:

* **The bank is twenty blocks, ten columns, two rows, each pedal in its own
  frame** (header + model code + knob + parameter name + value + ON/OFF lamp).
  No shared panel, no footswitch circles. With more than twenty pedals the bank
  pages: `PanelView.deckPage = pedalIndex / 20`, page 1 is the twenty spec
  pedals, page 2 holds the extras (RM-3, BC-4, EQ-7, LM-1, VB-1, RT-2, AS-3).
  PREV/NEXT step the selection and the page follows it.
* **A bypassed pedal keeps every pot on screen**, dimmed, with the value still
  printed; the controls simply do not respond until the pedal is switched on.
  `drawKnob(..., enabled=false)` is the dim switch. The old "BYPASS · POTENSIO
  DISEMBUNYIKAN" text is gone on purpose - the spec forbids text where a knob
  belongs. Supersedes the 1.5.5 rule.
* The left plate is the Active Pedal Mixer: mini pedal glyph, ON/BYPASS pill,
  pots with `NAME value` on one line (two rows would push values under the next
  knob), and an "OFF · kontrol menunggu pedal dinyalakan" strip when bypassed.
* Touching a pedal header both toggles it and selects it, so the left mixer
  follows the block that was touched.
* The LCD chain line lists only the pedals that are on, capped at seven, because
  the full twenty never fits before the PAGE counter.
* Pedal names stay COMP/WAH/SWELL/BOOST/... The spec's SHELL and ZENM are read as
  its own typos for SWELL and SPRING; renaming needs the user's approval.

## 1.5.6 seven more pedals, the board is 27 switches (2026-12-25)

The shipped requirement is `SPESIFIKASI_LENGKAP_20_PEDAL_ALTOMAGIC_DSP_GUITAR.txt`
(20 pedals, per-pedal mixer, pots only for ON pedals, movable chain). The second
document, `ALTOMAGIC_AUDIT_FINAL_30_MODUL_200_PRESET(1).txt`, is the earlier
30-module audit; the board now satisfies both inventories:

* **Every pedal has its own DSP class.** Nothing is a renamed copy: chorus and
  vibrato are different algorithms, ring mod is not a tremolo, the maximizer is a
  linked-stereo peak limiter and not the master clipper.
* New in 1.5.6: `VB-1` vibrato and `RT-2` rotary (`dsp/Motion.h`, stereo, driven
  through `Chain::runStereo`), `AS-3` acoustic (`Motion.h`, mono resonator trio),
  `RM-3`/`BC-4`/`EQ-7`/`LM-1` (`dsp/Extra.h`). The maximizer sits on the last
  stage, ahead of the master volume, with its own bypass ramp.
* `runStereo` skips a pedal that is fully bypassed, so an OFF pedal costs nothing;
  `runMono` crossfades a pedal against its own input, never against the raw guitar.
* The mono chain still ends at the time effects: delay, tape and reverb create the
  stereo image, which is why vibrato/rotary are the only stereo *pedals*.
* `dsp/Color.h` no longer defines `Vibrato`/`Rotary` (unused mono drafts, superseded
  by `dsp/Motion.h`); `Swell`, `Booster`, `Exciter`, `Doubler` are untouched.
* Footswitch captions are the model code ("VB-1", "RT-2"); the footer prints
  `Modules.PEDALS.size` and `PEDALS_PER_ROW`, so growing the board never leaves a
  stale "20 PEDALS · 10 PER ROW" line behind.

### Still open against the 20-pedal spec
Parameter-level gaps, not silent stubs: comp lacks KNEE, wah has no manual POSITION,
delay has no PING-PONG/SYNC, pitch shifter has no CENTS/TRACKING, cab has no IR
loading (no IR assets ship). Chain order is fixed in `Chain::processBlock`; the
drag-and-drop reorder and per-pedal presets are not implemented yet.

## 1.5.4 gate on the right, volume on keys (2026-12-25)
* Owner request: "pindahkan potensio noise gate ke sebelah kanan dan sesuaikan agar lebih
  rapi" plus "pengaturan volume aplikasi buat saja dengan tombol (100%) agar lebih praktis
  sebaris di samping blok potensio noise gate".
* Panel geometry (`PanelView.buildGeometry`): the gate strip left the corner under POWER and
  now sits in the right cluster, `gateRect = (designW-346, 226) - (designW-156, 342)`, its
  left edge level with the IN/OUT meter. POWER moved down to `(20, 262) - (240, 314)` so the
  left column ends level with the new volume row instead of leaving a hole.
* The ENCODER dial is gone. `volRect = (designW-148, 254) - (designW-24, 314)` holds one row
  of three cells: `volUp` key, `volReadRect` percentage readout, `volDown` key. Both keys are
  in `NAV_ACTIONS` and in `startRepeat`, so a hold ramps the level; `LayoutTest` taps them at
  (1793, 284) and (1875, 284).
* Volume = `global` param 1 (MASTER VOL). `MainActivity.stepVolume` writes the audio setting
  as well as the param, so `applyGainStaging` cannot snap the level back on the next preset
  load; `onParamCommit` stores it too when the deck knob is dragged. `VOLUME_STEP = 5f`.
* Three bugs fixed on the way. `powered` and `presetActive` now re-render the static layer:
  both keys are painted into the cached bitmap, so the POWER key could stay red while the
  chain ran and the ON/OFF key under the display stayed green in manual mode (owner report:
  "saat preset off harus menampilkan tombol off warna merah, jangan selalu hijau on"). And a
  key under the finger no longer loses to the 24 px finger slop around a knob - the gate
  chevron sat 31 px from its last pot and could never be tapped. Guards:
  `LayoutTest.gateAndVolumeShareTheRightCluster`, `holdingAVolumeKeyRampsIt`,
  `gateChevronOpensTheConsoleBesideItsPots` (fails without the slop fix),
  `ActivitySmokeTest.volumeKeysStepTheAppVolume`,
  `PanelRenderTest.gatePotentiometersSitInTheRightClusterAndRespond`, and
  `PanelRenderTest.theOnOffKeyUnderTheDisplayFollowsThePreset`, which counts red and green
  pixels inside the key so it fails whenever the colour stops following `presetActive`.

## 1.5.3 preset and pedals never share the board (2026-12-25)
* Owner report: "preset dan pedal masih aktif bersamaan, seharusnya otomatis off jika
  salah satunya aktif". Only the FX *footswitch* released the preset; the pedal console
  ON/OFF switch, a pedal type change and the CTRL switches all edited the board while
  PRESET stayed green, so the display claimed a preset was in charge of pedals it no
  longer matched.
* Rule now: any hand action on a pedal - the console ON/OFF switch (`setModuleEnabled`),
  a type change (`onType`) or a CTRL switch (`toggleCtrl`) - calls `releasePreset()`
  first, which flips PRESET to MANUAL and leaves the sound untouched. Loading a preset
  (arrows, PRESET 1-4, scenes, import) takes the board back, because `writePreset` sends
  every module's enabled state from the preset.
* Knob moves deliberately do NOT release the preset: turning a pot edits the preset's own
  values, it does not hand a pedal to the player.
* The CTRL switches used to enable the delay/chorus in the engine only, never in the
  preset, so the board drew those pedals dark while you could hear them; CTRL 3 also never
  restored the preamp type. They now write through the preset model and keep a backup
  (`ctrlDelayBackup`, `ctrlChorusBackup`, `ctrlPreampTypeBackup`) that OFF restores, and
  `loadPreset` clears the backups.
* Guards: `ActivitySmokeTest.switchingAPedalByHandTurnsThePresetOff`,
  `changingAPedalTypeTurnsThePresetOff`, `ctrlSwitchTurnsThePresetOffAndLightsItsPedal`.
  All three fail on the 1.5.2 code.

## 1.5.2 the amp and the cabinet sound like an amp (2026-12-25)
* Owner report: "buat suara ecek seperti aplikasi amplitube" - the distorted patches were
  thin and fizzy. Two blocks were to blame. `Cab` was a one-pole high pass, a peaking dip
  and a one-pole low pass: it lost **7 dB at 430 Hz** (measured against 1 kHz) and only
  **2 dB by 8 kHz**, i.e. no body and no top-end rolloff. `Preamp` was one `tanh` with
  three shelves after it, so the "amp" had no voicing, no coupling caps, no transformer
  and no supply sag of its own.
* `Cab` now models a speaker on a mic: 2nd-order high pass, proximity shelf, cone
  resonance (95/105/115/125 Hz per type), box bump at 190 Hz, a -2 dB dip at 430 Hz,
  cone breakup near 3 kHz, a 2nd-order top at 4.8-6 kHz and one low-passed baffle
  reflection at the mic distance. Measured: low +1.5, dip -2.3, presence +1.5, top
  -10.4 dB relative to 1 kHz on the 4x12.
* `Preamp` is now two oversampled 12AX7 stages with the tone stack between them, an
  interstage coupling high pass, Miller rolloff, bright cap, supply sag on the second
  stage, an output transformer low pass and the negative-feedback resonance/presence
  pair. Ten times the input now gives 6-12 dB of output instead of 20, so it compresses
  like an amp.
* Two harness checks pin the character so a later edit cannot quietly undo it:
  `preampSagPass` (10x input must not grow the output by more than 14 dB) and
  `cabTonePass` (low bump 0.5..3.5 dB, dip no deeper than -4 dB, presence 0.5..3.5 dB,
  top at 8 kHz at least -6 dB, all relative to 1 kHz).
* `Cab` carries `kMakeup = 0.599` (-4.45 dB): the new curve is fatter in the low mid, so
  the block is trimmed to keep the library where it was. Recalibrate it by measuring the
  presets, not by ear: the first pass at 0.653 left the LEAD/HARD ROCK family 1.7 dB over
  the trim clamp, 0.599 balances both ends at +-1 dB.
* The whole `PresetLevels` table was measured again: **-14.5 .. -12.5 dBFS RMS**, peak
  0.919, `presetcheck` reports 0 silent, 0 clipping, 0 ringing, 0 runaway, 0 noisy.
  Cost went from 4.2 % to 5.1 % of one desktop core, still far under the 15 % budget.

## 1.5.1 the app no longer dies on POWER (2026-12-25)
* Owner report: "aplikasi forceclose/menutup saat di buka". 1.5.0 declared
  `NativeEngine.nativeSoftReset` and called it from `AudioEngine.applyPreset` (reached by
  `launchEngine` the moment POWER is pressed), but `jni_bridge.cpp` never exported the
  symbol: `UnsatisfiedLinkError` on the first preset apply, so the process died right
  after the splash. The chain already had `requestSoftReset()` (fade out 6 ms, hold 20 ms,
  fade in 10 ms, tails cleared inside the hold) - only the JNI entry point was missing.
* Guard: `NativeContractTest.everyExternalFunctionHasAJniEntryPoint` reads NativeEngine.kt
  and asserts each `external fun` has a `Java_com_altomedia_altomagic_audio_NativeEngine_<name>`
  definition in the bridge. Run against 1.5.0 it reports `[nativeSoftReset]`.
* Rule: a JVM-only test suite cannot see a missing JNI symbol. Any new `external fun` needs
  a bridge function in the same commit, and the contract test is the only thing that checks
  it without a device.
* Lesson for verification: `nm -D --defined-only lib/arm64-v8a/libaltomagic.so` on the APK
  lists the exported JNI names; diff it against the Kotlin externals before shipping.

## 1.4.1 the update button is always on screen (2026-12-24)
* Owner report: "tidak ada tombol UPDATE setelah memeriksa pembaruan". Three causes, all
  fixed. (1) `OtaSheet` wrapped its height, so seven long notes plus the content packs
  pushed the UNDUH & PASANG row past the bottom edge of a landscape phone; the notes now
  scroll inside `UiKit.scroll(ctx, body, cap)` while progress, status and the buttons stay
  pinned. (2) `checkAutomatically` only forwarded non-null answers, so a manual
  MENU > CEK UPDATE against an up-to-date install said nothing at all; null is now a real
  answer and shows "SISTEM SUDAH TERBARU · vX". (3) A device without Play services leaves
  the Play Core task pending forever, stranding the check; the channel manifest now answers
  after `PLAY_CORE_TIMEOUT_MS` (2.5 s) and the first answer wins.
* Guards: `OtaSheetFitTest` renders the popup at 640x360 dp and 800x360 dp landscape with
  the real 1.4.0 notes and asserts the button's bottom sits inside the screen; it fails on
  the old layout. `OtaTest.manualCheckReportsWhenTheBuildIsCurrent` pins the null answer.
* Rule: a dialog that wraps its height must keep its action row out of the scrolling body.

## 1.4.0 the audit board: 30 modules, 20 preset banks, no hum (2026-12-24)
* `ALTOMAGIC_AUDIT_FINAL_30_MODUL_200_PRESET(1).txt` is now the product spec. The board
  carries exactly 30 blocks / 151 knobs / 18 mode slots; four of the old blocks left to
  make room (`exciter`, `vibrato`, `rotary`, `doubler`) and `amp` became `preamp` (AP-5).
  Old preset files still load through `legacyIds`.
* New native blocks live in `dsp/Studio.h`; the mono chain order is
  gate..sendret, then the stereo time section (delay, tape echo, ping-pong, reverb).
  `kTypeCount` grew to 18 — a module with modes **must** declare `typeSlot` or the mode
  chips write nowhere (that bit the ring mod and the bit crusher first time round).
* Presets: `model/CuratedPresets.kt` builds the library (20 themed banks x 10 slots) from
  ten chain recipes; `assets/presets.json` is gone. `Modules.SLOTS` is A..J and
  `BANK_COUNT` is 20, so `MainActivity.loadPreset` clamps slot to `SLOTS.size - 1`.
* Decks are `chunked(7)` -> [7,7,7,7] with GLOBAL pinned, so every page and foot row has
  the same shape. The foot row therefore carries 7 FX switches per page.
* Anti-noise: fixed 75 Hz high-pass + DC blocker at the input, DC blocker and 0.92 soft
  limiter at the output, clamped feedback everywhere, `flushDenorm` in every recursive
  state. `tools/dspcheck.cpp` asserts all of it (hum -73 dBFS, silence exactly 0).
* The IR block is real convolution: `CabIr` synthesises three cabinet IRs at prepare time
  and runs a 192-tap FIR. Do not rename it to a filter without changing the label.
* `FxSendReturn` is the class name; `SendReturn` is already the global param enumerator.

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

## Push policy (user instruction, 2026-12-24)

**Every change must be committed *and pushed* to `origin/main` before reporting done.**
The user does not want work left only in the sandbox.

* The PAT lives in `~/.git-credentials` (mode 600, `https://kdsmedia:<token>@github.com`).
  The owner supplied a `kdsmedia` token (admin on the repo) on 2026-12-28; it is
  deliberately kept for the whole session: do not delete or rotate it, never print it,
  never paste it into a commit or a sheet, and never copy it out of that file. A sandbox
  reset wipes it - ask the owner for the token again rather than pushing with the
  read-only `altomediaindonesia` App token.
* `git push origin main` works as-is because the **global** URL-scoped helper is `store`
  (`credential.https://github.com.helper = store`, `...username = kdsmedia`). The sandbox
  also installs `credential.https://github.com.helper = !~/.openhands/git-credential-helper
  github-2`, and git runs every matching helper in config order, so that read-only GitHub
  App token answered first and every push returned
  `403 Permission to kdsmedia/ALTOMAGIC.git denied to kdsmedia` even with the PAT in the
  store file. After a sandbox reset, re-run:
  `git config --global --unset-all credential.https://github.com.helper` then
  `git config --global --add credential.https://github.com.helper store`.
  `GITHUB_TOKEN` and `OH_GIT_CREDENTIAL_ACCESS_TOKEN_GITHUB*` are read-only for contents
  (API `PUT /contents` answers 403), so never rely on them for a release.
* 2026-12-27: a reset had wiped the store file again and every push answered
  `403 ... denied to altomediaindonesia` (the App token). The owner re-supplied a
  `kdsmedia` PAT; the store file and the `store` helper are restored, and
  `git push origin main` works (`b57d1f1..7c37806`). The token stays in
  `~/.git-credentials` for the whole session - do not delete, print or copy it.
* `raw.githubusercontent.com` serves the previous release for a while after a push (it
  answered the 1.5.54 APK 45 s after 1.5.56 landed). Verify the published file through the
  git blob instead - `curl -H "Accept: application/vnd.github.raw"
  https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/altomagic.apk?ref=main`
  - and only call a mirror broken when the blob itself is wrong.
* Release flow after a version bump: build `:app:assembleRelease`, copy the APK to
  `ALTOMEDIA/altomagic.apk` **and** `ALTOMEDIA/ALTOMAGIC-release.apk`, patch `sha256` /
  `size_bytes` into `ALTOMEDIA/version.json` and `ota/manifest.json`, then commit+push.
  Verify afterwards that
  `sha256sum ALTOMEDIA/altomagic.apk` equals the manifest value, otherwise the in-app
  download check rejects the update.

## OTA release procedure (version.json + altomagic.apk)

The app reads `ALTOMEDIA/version.json` first (`version_name`, `version_code`,
`minimum_version_code`, `mandatory`, `apk_url`, `sha256`, `changelog`), then jsDelivr,
the contents API copy and finally the legacy `ota/manifest.json`. Anything the manifest
does not allow (non-HTTPS, host outside `OtaManifest.ALLOWED_HOSTS`) is ignored.

Publishing a release:

1. Bump `versionCode`/`versionName` in `app/build.gradle.kts`.
2. `gradle :app:assembleRelease` (and `:app:bundleRelease` for the Play upload), then copy
   `app/build/outputs/apk/release/app-release.apk` to `ALTOMEDIA/altomagic.apk` (the file
   `version.json` points at) and to `ALTOMEDIA/ALTOMAGIC-release.apk` (legacy name), and
   `app/build/outputs/bundle/release/app-release.aab` to `ALTOMEDIA/ALTOMAGIC-release.aab`.
   `.gitignore` blocks `PAKET RILIS APLIKASI/02-BUILD/*.aab`, so the tracked copy of the
   bundle is the `ALTOMEDIA/` one (`!ALTOMEDIA/*.aab` re-includes it); the package copy is
   the same bytes and is regenerated, not tracked.
3. `sha256sum ALTOMEDIA/altomagic.apk` and write that hash into **both**
   `ALTOMEDIA/version.json` and `ota/manifest.json`.
4. Commit and push, then check the mirrors: `api.github.com` and `raw.githubusercontent.com`
   catch up in about a minute, `cdn.jsdelivr.net` can serve the previous file for five
   minutes. The APK the API serves must hash to the value in `version.json`; until it
   does, a device download fails on the hash (that is the check working, not a bug).

Do not put `sha256` into `app/src/main/assets/ota_manifest.json`: it travels inside the
APK, so it cannot hash the APK that contains it. The bundled copy only names the package.

The downloader tries `UpdateManager.APK_MIRRORS` in order and rejects any file whose
SHA-256 differs from the manifest, so a stale or blocked mirror only costs one attempt.

## Content packs (ALTOMEDIA/packs)

`version.json` and `ota/manifest.json` carry a `packs` array. Each entry is
`{id, title, type, version, size, url, sha256}`. The update sheet lists one row per pack
with a GET button.

A pack is the same document the preset export writes — `{"format":"altopatch",
"presets":[...]}` — so a pack built by one build loads in every later one. Publishing one:

1. Write the presets into a JSON file under `ALTOMEDIA/packs/<id>.altopatch`. Building it
   from `PresetRepository` (as `PackInstallerTest.thePublishedPackLoads` does) guarantees
   the schema matches the build.
2. `sha256sum` the file, put the hash, the size and a `version` into the `packs` entry of
   both manifests. A pack without a hash is still offered, but the download is then not
   verified.
3. Commit and push. `UpdateManager.packMirrors` derives the three hosts from the raw URL,
   so the same repository layout works for packs and for the APK.

`ApkUpdater.downloadAny(requirePackage = false)` is what a pack download uses: a pack is
JSON, so the APK sniffer would reject it. `ApkUpdater.looksLikePack` accepts a document that
starts with `{` or `[` and rejects an HTML error page.

`PackInstaller.install` writes the presets into bank 99 (`PackInstaller.PACK_BANK`) and
records the count in the `altomagic` preferences under `ota_pack_<id>`, which is what the
sheet reads to show "TERPASANG". Slots that already hold a user preset are kept, so a
second pack never overwrites the first; when the bank is full the file stays on disk and
the sheet says so.

## Sheet sizing

`UiKit.sheet` returns a `SheetRoot` that sizes the sheet in `onMeasure` from the room the
window actually gives it (not from `displayMetrics`), so a landscape cutout or the
navigation bar cannot clip a sheet left and right. Inside a sheet, only the part that can
grow (notes, the settings body) scrolls; buttons keep their natural height. The update
sheet therefore shows the title, the packs and both buttons on a 360 dp tall phone, and
`OtaSheetFitTest` keeps it that way.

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

## Release package (2026-12-28)

`PAKET RILIS APLIKASI/` is the publication kit for 1.5.43 (versionCode 64): start-here index,
source copy, APK/AAB, Play Store assets, legal (9 titles x md/html/pdf/docx), technical docs,
test report + raw logs, Play Console answers, Indonesian publication tutorial PDF with 8 labelled
diagrams, a 23-page website/blog (10 articles, 12 info pages, sitemap/robots/JSON-LD), maintenance
docs, and three backup archives with hashes.

- Binaries inside the package (`02-BUILD/*.apk|*.aab`, `11-BACKUP-ARSIP/*.zip`) are git-ignored;
  the tracked release binaries remain `ALTOMEDIA/altomagic.apk` and `ALTOMAGIC-release.apk`.
- The kit is generated by throwaway scripts (`/tmp/pkg/*.py`); the source of truth stays the app
  tree plus `ALTOMEDIA/`. Regenerate rather than hand-edit when the app changes.
- `00-START-HERE/02-LAPORAN-AKHIR-PAKET.md` is produced by an automated sweep (empty files,
  leftover placeholders, broken HTML links, zip integrity, apksigner, versionCode/Name, sha256).
  It currently reports 386 files / 47.8 MB / 0 issues.
- `09-WEBSITE-BLOG` is self-contained: `index.html` at the root, `artikel/`, `halaman/`, `aset/`,
  `seo/`. All internal links resolve; keep it that way after edits.

### 2026-12-28 credential state

After a sandbox reset, `~/.git-credentials` is gone and all three injected tokens
(`GITHUB_TOKEN`, `OH_GIT_CREDENTIAL_ACCESS_TOKEN_GITHUB`, `_2`) answer **401 Bad credentials**,
so `git push origin main` fails with "Invalid username or token. Password authentication is not
supported". The 1.5.43 release-package commit (`c0063e7`) is therefore local only. Do not delete
or rewrite the stored credential config; restore a working PAT and push.

## Push access (2026-12-30)

Push works again. The sandbox's own tokens (`GITHUB_TOKEN`,
`~/.openhands/git-credentials/*.token`, both answering as `altomediaindonesia`) have
`pull` only on `kdsmedia/ALTOMAGIC`; the owner supplied a PAT for the `kdsmedia` account,
which reports `push: true`. It is stored the documented way - `~/.git-credentials`
(`https://kdsmedia:<token>@github.com`, mode 600) plus the global `store` helper - and must
stay there for the rest of the session. Never print it, commit it, or copy it into the
package.

1.5.47 (`e3a2d98`) and 1.5.48 (`039941d`, `187a35a`) are on `main`; the published channel
was verified from the mirror: `ALTOMEDIA/version.json` and `ota/manifest.json` both name
1.5.48 / 69 with sha256 `ad55579f…`, and the `altomagic.apk` served from `main` hashes to
exactly that value, so the in-app download check passes.

If a reset wipes the file, re-create it from the owner's PAT and re-run
`git config --global --unset-all credential.https://github.com.helper` +
`--add credential.https://github.com.helper store`; do not fall back to `GITHUB_TOKEN`,
it cannot push this repository.

## 1.6.21 every pedal console prints twelve potentiometers (2026-12-27)

Owner instruction: "AUDIT FULL. FIX BUG. FIX EROR." plus the console must show twelve
pots for every pedal, all of them real.

* **The gap.** `dsp/PedalStrip.h` runs a studio strip (output trim, low/high cut, bass,
  mid, treble, presence, air) after a pedal's own block, and `Modules.kt` already declared
  it as `strip0..stripN` parameters for thirteen pedals - but seven pedals had **no row in
  the table at all**, so their console printed 4-8 pots: spring 4, bitcrush 4, eq7 8,
  maximizer 4, vibrato 5, rotary 7, acoustic 7.
* `PedalStrip.h` gained rows for those seven (bands 0..7, 0..7, {0,3,4,7}, 0..7, 0..6,
  0..4, 0..4) and `Modules.kt` gained the 45 matching `stripN` pots with the same labels
  and ranges the other pedals use (OUTPUT -12..12 dB, LOW CUT / HIGH CUT 0..100 %,
  BASS..AIR -12..12 dB), every one of them flat at 0 so no shipped preset changes.
* `Chain::runStereo` now runs the strip on both channels: vibrato and rotary are stereo
  pedals, and their strip knobs used to be silent.
* Console totals: 200 pots the pedals own + 136 strip knobs = 336; `kParamCount` still
  describes only the own pots, and `nativeSetParam` routes `index >= kParamCount[module]`
  into `ParamStore::strip[module][extra]`. Do not add a second JNI entry for the strip -
  that path already exists.
* `StripContractTest` parses `PedalStrip.h` and fails the build when a pedal is not
  twelve pots, when the number of `stripN` pots differs from the number of bands, when a
  label disagrees with its band code, or when a band has no label. `ModulesTest` pins
  200 / 336.
* `tools/modcheck.cpp` was fixed to the current `Wah`/`Phaser` signatures; it had not
  compiled since those blocks were rewritten. It now passes all of its checks.
* The INFORMASI PEDAL & POTENSIO sheet keeps the spec's own numbers (20 pedals, 11 pots,
  220 total) because the owner asked for that text verbatim - it documents the mixer
  spec, not the console's twelve pots.
* 1.6.21, versionCode 101, APK 8,623,699 byte, sha256
  `db4e5cacc3986f4e72a1cf68bb20ba535e0dfaeff1eff7653385c1bfec1b08b7`; AAB 7,435,605
  byte, sha256 `0e803cd577aa85e8ea15777d4e6c8ebbaeb88a6121547d70a3a585b22728ce02`.

## 1.6.22 the crash-report popup that came back on every launch (2026-12-27)

Owner report, with a screenshot of the dialog: "Mengapa selalu muncul popup ini? Tolong
hilangkan." The dialog was `Laporan · tertulis oleh v1.6.21 · terpasang v1.6.21` and its
body held one block, `--- sesi sebelumnya · 1.6.21 (101)` with
`IllegalStateException: aplikasi berhenti tanpa stack Java saat di depan layar`.

* **Cause.** `CrashLog.install` wrote `filesDir/session.txt` on every launch and, when the
  marker survived to the next launch with no stack file, it *fabricated* an
  `IllegalStateException` into `soft_errors.txt`. `take()` then had something to show, and
  `install` rewrote the marker, so the next launch fabricated it again - forever. The
  marker survives any exit that is not `isFinishing` (swipe from recents, force stop, the
  system reclaiming the process), which on a phone is the normal way an app goes away.
* **Fix.** A vanished session is not a crash. `install` no longer reads the marker and no
  longer writes one; `sessionBackgrounded` / `sessionEnded` and the `BACKGROUND_NOTE`
  suppression are gone with it (`MainActivity.onStop` / `onDestroy` no longer call them).
  The report now comes only from evidence: `native_crash.txt` (signal handler) or
  `last_crash.txt` (uncaught Java exception), with `soft_errors.txt` as the last resort.
* **Never twice.** `take()` fingerprints the fault - the header, the exception line and
  the top `at` frame - into `report_shown.txt` and returns null when the same fingerprint
  comes back. A fault that repeats on every launch is reported once and then stays off the
  screen, so no future bug can turn the dialog into a permanent popup.
* **Update sweep.** `install` deletes a legacy `session.txt` and any `soft_errors.txt`
  whose blocks are all `sesi sebelumnya` / `latar belakang` fabrications, so the old false
  alarm cannot pop one last time after the update. Real soft faults written by an older
  build are kept and still reported.
* Guards in `CrashLogTest`: `aSessionThatVanishedIsNotACrash` (two installs with a marker,
  no report), `theSameReportIsNeverShownTwice`, `aLegacySessionBlockIsSweptAwayByTheUpdate`,
  `aLegacySoftFaultIsStillReported`, `theNativeTraceWinsOverTheJavaOne`. 226 tests pass.
* 1.6.22, versionCode 102, APK 8,623,715 byte, sha256
  `05c535409e63a2e206dc586e2b84874f97e3935157bd127dc1b2f79e9a79a9fb`; AAB 7,435,764
  byte, sha256 `38e7898ae2312b264858f029e4b621ed21bc7c357a4da2cf76d14d175a0ed594`.
