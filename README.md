# ALTOMAGIC — native Android multi-FX processor

ALTOMAGIC is a **native Android app** (`com.altomedia.altomagic`, API 26+, fixed landscape
16:9) that turns a phone plus a **TRRS 3.5 mm headset jack** into a guitar multi-FX
processor: **20 pedals** (plus a noise gate and a global mixer that are always in the
chain), 116 knobs, 20 footswitches in two rows of ten, **13 curated amplifier patches**
in two banks (01-A .. 02-C), a per-module console popup, chromatic tuner, TRRS
calibration and OTA updates. The whole hardware
panel is drawn on a canvas that matches the reference artwork (`tampilan aplikasi.jpg`).

## Panel controls

* **Preset transport** — `◀ OFF ▶` in its own bay at the right of the bottom row is the
  only place a preset is chosen. `◀`/`▶` scroll the ten slots of the current bank
  (A→J→A); `OFF` drops the preset and leaves every FX block dark. Presets never share a
  switch with an effect, so an FX switch can no longer be mistaken for a preset.
* **Preset vs manual** — only one source drives the chain at a time. Tapping any FX
  switch releases the preset first, and loading a preset re-arms it.
* **POWER** — round switch at the top of the right column; powers the engine down to
  standby. It only switches on with a headset in the jack: pressing it while the jack is
  empty opens the `HUBUNGKAN HEADSET` prompt, which closes itself when the plug is
  detected, and pulling the plug while the unit runs drops it back to standby.
* **Per-pedal MIX** — every pedal plate opens a console popup whose first card is
  `MIX / OUTPUT`; the mix pot blends the pedal with the signal that arrives at that
  pedal (not with the raw guitar).
* **BANK DOWN / BANK UP** change bank, the transport scrolls slots inside it.

## OTA

The update sheet never hands the user to a browser. **Update Aplikasi** downloads the
APK from the channel manifest (`ota/manifest.json` → `apk`) straight into the app
cache, verifies it is a real package (`AndroidManifest.xml` + `classes.dex`, matching
package name), and fires the system installer through a `FileProvider`. If the phone
has not allowed "install unknown apps" for ALTOMAGIC yet, the sheet opens that setting
and installs the queued package as soon as the user returns.

Content packs use the same downloader: `GET` streams `packs[].url`; an APK pack is
installed, anything else is stored in `files/packs/`.

## Audio engine

* **Latency** — the capture ring is pinned to two bursts and the input stream buffer is
  held to two bursts, so the guitar answers immediately instead of trailing.
* **Noise gate** — detection runs on a high-passed copy of the input with a hold stage
  and a smooth gain ramp: mains hum and jack noise are silenced without machine-gunning.
* **Hum / grounding** — 16 Hz DC blocker, notches at f, 2f and 3f, and NaN/inf guards on
  both input and output so a bad driver frame can never turn into a burst.
* **Level** — master taper adds ~8 dB before the tanh limiter; `MASTER VOL` at 100 % is
  the loudest the chain can go without clipping.

The earlier web prototype is kept only as a visual reference in `prototype-web/`.

## Artefak

APK, AAB dan aset Play Store ada di folder [`ALTOMEDIA/`](ALTOMEDIA/README.md).

## Build

Requirements: JDK 21, Android SDK (platform 34, build-tools 34.0.0), NDK 26.1.10909125,
CMake 3.22.1.

```bash
export ANDROID_HOME=$HOME/android-sdk
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest      # Robolectric render + preset tests
```

Signed release build (uses `keystore.properties`, see *Signing* below):

```bash
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk
```

Install on a device:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## App identity

| Field | Value |
| --- | --- |
| Nama aplikasi | ALTOMAGIC |
| Package name | `com.altomedia.altomagic` |
| Version | 1.4.3 (build 20) |
| Min / target SDK | 26 / 34 |
| Vendor | ALTOMEDIA · Karawang, Jawa Barat, Indonesia |
| Keystore | `ALTOMEDIA/ALTOMAGIC-keystore.jks`, alias `kdsmedia`, validity 10000 days |
| Certificate | `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID` |

### Signing

Release signing credentials live in `keystore.properties` (committed at the owner's
request — the key is public, so rotate it before a Play release):

```properties
storeFile=ALTOMEDIA/ALTOMAGIC-keystore.jks
storePassword=…
keyAlias=kdsmedia
keyPassword=…
```

The keystore lives in `ALTOMEDIA/ALTOMAGIC-keystore.jks` (`.gitignore` re-includes exactly
that path). Keep a private backup as well: Play Store updates must be signed with the same
key. `keystore.properties.example` documents the
format. Without the properties file the release build falls back to the debug key.

```bash
$ANDROID_HOME/build-tools/34.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

## Architecture

```
app/src/main/
├── cpp/                     # C++ DSP, built with the NDK
│   ├── dsp/Common.h         # primitives: biquads, one-pole, LFO, smoothed values
│   ├── dsp/Params.h         # atomic parameter store shared with the UI thread
│   ├── dsp/Modules.h        # gate, compressor, auto-wah, drive (4x oversampled), amp
│   ├── dsp/Dirt.h           # distortion, fuzz, speaker cab, 5-band EQ
│   ├── dsp/ModFx.h          # chorus, flanger, phaser, tremolo, octaver
│   ├── dsp/TimeFx.h         # stereo delay, Freeverb-style reverb
│   ├── dsp/Chain.h          # full chain, metering, pitch detector, demo string synth
│   ├── dsp/Studio.h         # preamp, harmonizer, tape echo, ping-pong, spring, shimmer,
│   │                        #   cab IR convolution, 7-band EQ, limiter, send/return
│   ├── AudioEngine.h/.cpp   # Oboe input + output streams, lock-free ring buffer
│   └── jni_bridge.cpp       # JNI surface used by NativeEngine.kt
├── java/com/altomedia/altomagic/
│   ├── MainActivity.kt      # panel wiring, footswitch logic, overlays
│   ├── model/               # module/parameter table, preset model + repository
│   ├── audio/               # JNI wrapper, engine facade, foreground service
│   ├── ota/                 # Play Core + internal manifest update path
│   └── ui/                  # canvas panel, splash, tuner, dialogs
└── assets/
    └── ota_manifest.json    # internal OTA manifest (release notes + content packs)
```

### Audio path

```
TRRS mic in -> ring buffer -> input trim -> DC block -> 75 Hz high-pass -> 8 hum notches
   -> crosstalk -> gate -> compressor -> auto-wah -> slow gear -> clean boost
   -> octaver -> pitch harmonizer -> drive (4x OS) -> distortion -> fuzz
   -> analog preamp (4x OS) -> 3-band EQ -> speaker cab -> chorus -> flanger
   -> phaser -> tremolo -> delay -> tape echo -> reverb -> spring reverb
   -> mix/blend -> master -> DC block -> safety limiter (-0.7 dBFS) -> headphones
```

Every stompable block runs through a click-free bypass crossfade and keeps its own MIX
knob, so the whole 20-pedal chain can be auditioned at once.

**No hum, no hiss, no clipping.** The 75 Hz high-pass and the DC blockers sit outside
every preset, so no patch can reintroduce mains hum, ground rumble or a DC offset. All
feedback paths are clamped, every recursive state is flushed below 1e-15 (denormals), and
the output limiter tops out at 0.92 (-0.7 dBFS). The host harness measures this: 50 Hz hum
lands 51 dB below the note, silence after the tails measures exactly 0, and the chain stays
bounded at extreme settings.

* Input and output are two low-latency Oboe streams (exclusive, float, 48 kHz); the input
  callback writes into a lock-free ring that the output callback drains, so the DSP runs
  on the output thread.
* If no microphone is available (permission denied or no jack) the engine falls back to a
  Karplus-Strong string synth so the chain stays auditionable (demo mode).
* Parameters are physical units (dB, ms, Hz, %, Q) — the same values the LCD shows.
* Metering, gain reduction, gate state and pitch are read back through atomics once per
  frame for the panel LEDs and the tuner.

### Panel UI

`ui/PanelView.kt` draws the hardware in a fixed 1920x1080 design space and scales to any
landscape screen. The chassis (brushed texture, plates, labels, ticks) is cached in a
bitmap; knobs, LEDs, LCD, meters and scribble strips repaint at ~30 fps.

* Knobs: vertical drag, double tap resets to the default, value bubble while moving.
* Footswitches: the pedals themselves, fourteen to a row, each switch toggling its own
  pedal; a long press opens that pedal's console. TUNER and MENU stand left of the LCD,
  POWER and the arrow key right of it.
* POWER is a round push switch: lit while the chain runs, red in standby, and inert
  until the jack reports a headset. The preset key under the LCD is green while a preset
  drives the chain and red in manual mode.
* The arrow key (◀ ▶) steps the selected pedal: left half back, right half on, wrap-around
  over the board. The plate header chevron opens that pedal's console.
* LCD: page 1 shows the deck chain, pages 2-4 show per-module values; tap to cycle.
* Nav: TUNER, MENU (SETING), POWER and ◀ ▶. SETING also holds SIMPAN PRESET INI and PILIH
  PEDAL; tap tempo is the TAP footswitch. There is no SAVE, PEDAL, EDIT or PAGE key.

## Features

* **20 pedals, 10 per row** — one of each model a player already knows:
  * compressor (CP-2), auto-wah (AW-1), slow gear (SG-1), clean boost (CB-0),
    tube driver (OD-1), hi-gain dist (DS-3), vintage fuzz (FZ-4), analog preamp (AP-5),
    speaker cab (CB-1), 3-band EQ (EQ-3), octaver (OC-1), pitch harmonizer (PS-2),
    chorus (CH-5), flanger (FL-6), phaser (PH-7), stereo tremolo (TR-8),
    analog delay (DL-4), tape echo (TE-7), hall reverb (RV-7), spring reverb (SR-5)
  * plus the always-on noise gate (NG-9) and the global mixer (GL-1): input trim,
    master, blend, phones, send/return.
  * the duplicate blocks (ring mod, bitcrush, ping-pong, shimmer, IR loader, 7-band EQ,
    limiter, send/return) were removed: a second EQ or a second reverb never earned its
    footswitch.
* **Module console**: the small button in every plate header opens a popup with the module's
  full parameter set at large size, mode chips, an ON/BYPASS pill, a highlighted MIX knob,
  drag + double-tap-to-reset knobs, RESET and DONE.
* **One knob deck**: the selected pedal's console plus the pinned global block, with
  PREV/NEXT stepping through the 20 pedals; every pedal has its switch on the board.
* **13 amplifier patches** converted from the reference AmpliTube collection plus the
  CLEAN ROOM default, in two banks (01-A .. 02-C); 02-D .. 02-J stay empty for the
  player's own patches, and user saves plus favourites live beside them.
* **Chromatic tuner** (autocorrelation pitch detection, A4 435-445 Hz, auto-mute).
* **TRRS auto-calibration**: measures noise floor, sets input gain, enables crosstalk
  cancellation.
* **Scenes and CTRL**: 4 on/off snapshots per preset plus lead boost, delay freeze, mod
  swell and amp channel switches.
* **20 pedal, 10 tombol per baris** (comp, wah, slow gear, boost, drive, dist, fuzz,
  preamp, cab, eq, octaver, harmonizer, chorus, flanger, phaser, tremolo, delay,
  tape echo, reverb, spring) ditambah gate dan global yang selalu aktif: 116
  potentiometer, popup tiap modul dengan grup **MIX / OUTPUT** terpisah sesuai
  kebutuhan modul.
* **OTA otomatis**: popup muncul sendiri ±1,2 detik setelah aplikasi dibuka
  (dan saat resume) dengan tombol utama **Update Aplikasi**, tombol **NANTI**,
  catatan rilis dan paket konten. Cek manual: MENU → CEK UPDATE.
* **OTA otomatis**: the update popup appears on its own shortly after launch (and on
  resume, throttled to 6 h) as soon as the channel manifest advertises a newer build.
  Play Core flexible updates are used when installed from Play; sideloaded builds read
  `ota/manifest.json` (remote, then the bundled `assets/ota_manifest.json`) and the
  primary button opens the release page. "NANTI" remembers the postponed version, and
  Settings -> Check updates forces a fresh check.
* **Settings**: hum notch 50/60 Hz, crosstalk, haptics, background audio service.
* **About & legal**: About sheet (package, version, build time, developer, device, engine
  status), Privacy Policy, Disclaimer, Contact developer (opens the mail client without
  printing the address), Rating Play Store and a build-version row that copies the build
  info to the clipboard.

## Permissions

* `RECORD_AUDIO` — required for the TRRS input chain (the app still runs in demo mode
  without it).
* `FOREGROUND_SERVICE` / `POST_NOTIFICATIONS` — only when background audio is enabled.
* `INTERNET` / `ACCESS_NETWORK_STATE` — OTA manifest and Play Core.
* `VIBRATE` — haptic feedback.

## Tests

* `app/src/test/.../PanelRenderTest.kt` renders the panel, every deck page and the LCD
  pages to PNG with Robolectric native graphics.
* `app/src/test/.../PresetBankTest.kt` checks the shipped bank: 13 patches in the right
  slots, unique labels, knobs inside their travel, valid mode indices, every patch
  switching its blocks on.
* `app/src/test/.../NativeContractTest.kt` parses `dsp/Params.h` and proves the Kotlin
  board matches the native module order, knob counts, mode slots and defaults.
* `app/src/test/.../ActivitySmokeTest.kt` launches the activity in standby and renders the
  splash screen.
* DSP is verified on the host with `tools/dspcheck.cpp` (no device needed):
  `g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck`
  — level/THD, aliasing, hum rejection, DC offset, self-noise, per-module stability at
  extreme settings and CPU cost.

## Notes

* Landscape only; the panel is letterboxed on unusual aspect ratios.
* The keystore and `keystore.properties` are committed at the owner's request; anyone can
  read the private key and sign builds Android accepts as ALTOMAGIC. Rotate it before a
  Play release.
