# ALTOMAGIC — Multi-FX Processor & Professional Guitar Engine

Implementasi antarmuka + audio engine dari brief `Brief.txt`: sebuah rig gitar virtual
all-in-one bergaya unit multi-efek papan atas, dikunci pada **orientasi lanskap penuh**
(16:9, responsif) dengan **9 modul DSP**, **26 footswitch virtual**, LCD grafis,
preset 99 bank × 6 slot, tuner kromatik, kalibrasi TRRS, dan mesin OTA.

Aplikasi berjalan sebagai **web app** (HTML/CSS/JS + Web Audio API) sehingga panel dapat
diuji langsung di browser desktop maupun Chrome Android, lalu dibungkus (WebView /
Capacitor) menjadi paket Android `com.altomedia.altomagic`.

---

## 1. Menjalankan

```bash
cd ALTOMAGIC
python3 -m http.server 12000        # atau server statis apa pun
# buka http://localhost:12000
```

Klik **POWER ON** untuk menginisialisasi `AudioContext` dan meminta izin mikrofon
(sinyal gitar dari jack TRRS 3.5 mm / USB OTG audio interface). Jika mikrofon ditolak
atau tidak tersedia, engine masuk **DEMO MODE** dengan sumber gitar sintetis
(Karplus-Strong): ketuk layar LCD atau tekan `G` untuk memetik senar.

> Web Audio mensyaratkan secure context (HTTPS atau localhost) untuk AudioWorklet
> dan `getUserMedia`.

---

## 2. Panel & kontrol

### Dek atas
| Area | Isi |
|---|---|
| Status cluster | LED SIGNAL / PEAK / CLIP / BYPASS, info DSP core, engine, latency, sample rate |
| LCD grafis | Bank, slot preset, nama preset, tempo, rantai sinyal, halaman 1–4 |
| Navigasi | MENU, EDIT, EXIT, PRESET, ‹ PAGE / PAGE ›, SAVE, ENCODER (rotari) |
| Brand block | Wordmark ALTOMAGIC, LED meter 20 segmen IN/OUT, PEAK, encoder CTRLS (master volume) |
| 9 modul efek | NOISE GATE, COMPRESSOR, DRIVE/DISTORTION, AMP/PREAMP, MODULATION, DELAY, REVERB, AUTO-WAH, GLOBAL/MIX |

### Dek footswitch (26 switch)
* **Baris atas:** BANK DOWN, BANK UP, TUNER, TAP TEMPO, SCENE 1–4, CTRL 1–4.
* **Baris bawah:** FX 1–8 (bypass modul) + PRESET A–F.
* Setiap switch memiliki **scribble strip LCD** mini + **LED ring RGB**.

### Gestur knob
| Aksi | Efek |
|---|---|
| Drag vertikal / horizontal | Ubah nilai (270° per rentang penuh) |
| `Shift` + drag | Fine adjustment (×0.22) |
| Scroll wheel | Ubah nilai |
| Double-click | Reset ke nilai default |
| Arrow keys / Home / End | Ubah nilai (fokus keyboard) |

Nilai tampil pada bubble di atas knob. Haptik (`navigator.vibrate`) aktif bila
**Haptic Feedback** di settings menyala.

### Keyboard shortcut
`1…8` toggle FX · `A…F` pilih preset · `↑/↓` ganti bank · `M` settings ·
`P` preset manager · `T` tuner · `Space` tap tempo · `PageUp/PageDown` ganti halaman LCD ·
`Esc` tutup overlay · `G` pluck (demo mode).

---

## 3. Rantai sinyal & DSP

```
INPUT (TRRS/USB) ▸ TRIM ▸ HUM NOTCH ▸ GATE ▸ COMP ▸ WAH ▸ DRIVE ▸ AMP
                 ▸ MOD ▸ DELAY ▸ REVERB ▸ MIX/BLEND ▸ LIMITER ▸ OUT
```

| Modul | Implementasi |
|---|---|
| Noise gate | AudioWorklet: envelope follower + soft open/close, THRESHOLD/DECAY/SENS |
| Compressor | AudioWorklet: soft-knee feed-forward, attack/release, makeup, GR meter |
| Auto-wah | AudioWorklet: state-variable filter dengan envelope → cutoff |
| Drive | AudioWorklet: **4× oversampling**, 4 tipe waveshaper (TUBE OD, CLASSIC DIST, FUZZ, HIGH-GAIN), tone stack biquad (BASS/MIDDLE/TREBLE/PRESENCE) |
| Amp | AudioWorklet: pre-gain + saturasi tabung asimetris, **sag** (supply droop), bias, DC blocker, tone stack + master |
| Modulation | CHORUS/FLANGER (delay + LFO, stereo width, regen), PHASER (4 all-pass termodulasi), TREMOLO |
| Delay | Delay line + feedback + tone LPF + wow/flutter LFO; DIGITAL/ANALOG/TAPE colouring |
| Reverb | Convolver dengan IR prosedural per tipe (HALL/SPRING/PLATE/SHIMMER) + pre-delay + tone |
| Global | INPUT TRIM, MASTER VOL, MIX/BLEND (parallel dry/wet), PHONES VOL, SEND/RETURN |

Detail teknis:
* Bypass tiap modul memakai crossfade gain (dry/wet) sehingga tidak ada klik; DELAY dan
  REVERB melepas wet secara lambat (**spillover / trails**).
* Semua modul dapat aktif bersamaan (tanpa batas jumlah).
* Limiter `DynamicsCompressor` di ujung rantai sebagai pengaman output.
* Metering memakai `AnalyserNode` (RMS + peak) dan pesan GR dari worklet compressor.

---

## 4. Preset, scene, dan CTRL

* **99 bank × 6 slot (A–F) = 594 preset.** Bank 1–3 berisi preset kurasi
  (MIDNIGHT STACK, GLASS CLEAN, TUBE SCREAMER, …), bank lain dibangkitkan deterministik.
* Preset menyimpan: parameter semua modul, status on/off, tipe efek, tempo, dan 4 scene.
* **SCENE 1–4**: snapshot on/off (RHYTHM / LEAD / CLEAN / AMBIENT).
* **CTRL 1–4**: LEAD BOOST, DELAY FREEZE, MOD SWELL, AMP CHANNEL.
* **Preset Manager** (tombol PRESET): tab ALL / FAVORITES / GENRE / USER / ARTIST PACKS,
  pencarian & tag, quick audition (klik = preview, double-click = load), aksi
  favourite / rename / duplicate / export `.altopatch`, import, export semua.
* Preset user & favourite disimpan di `localStorage`.

---

## 5. Tuner, kalibrasi, OTA

* **TUNER**: deteksi pitch autokorelasi, nama nada + oktaf, jarum cent, indikator
  senar E2–E4, referensi A4 435–445 Hz, **auto-mute** selama tuner terbuka.
* **TRRS Auto-Calibration**: (1) ukur noise floor → set gate threshold,
  (2) auto input gain → target peak −3 dBFS, (3) crosstalk cancellation.
  Tersedia juga tombol terpisah **AUTO INPUT GAIN** dan **MEASURE NOISE**.
* **Ground hum notch** 50/60 Hz dan **crosstalk cancellation** (fase pembalik dari
  output ke input) dapat diaktifkan di settings.
* **Auto-mute on unplug**: bila track mikrofon berakhir / jack lepas, output dimute
  dan muncul peringatan; status jack ditampilkan di rail atas.
* **OTA engine**: `ota/manifest.json` diperiksa saat aplikasi dibuka. Update
  *flexible* menampilkan toast + dialog unduh bertahap (progress), update *immediate*
  memblokir hingga dipasang. Tersedia **modular content packs** (IR, preset, model amp)
  yang dapat dipasang terpisah.

---

## 6. Struktur proyek

```
ALTOMAGIC/
├─ index.html              # struktur panel + overlay
├─ css/style.css           # skin hardware: brushed metal, knob, LED, footswitch, LCD
├─ js/
│  ├─ app.js               # state, preset/bank, footswitch, metering, OTA check
│  ├─ config.js            # definisi modul, parameter, footswitch (single source of truth)
│  ├─ presets.js           # 594 slot preset, generator, user store (localStorage)
│  ├─ ui.js                # render panel, komponen knob, LCD, meter
│  ├─ audio-engine.js      # graph Web Audio + pemetaan parameter
│  ├─ dsp-worklets.js      # AudioWorklet: gate, comp, wah, drive, amp
│  └─ overlays.js          # tuner, preset manager, settings, kalibrasi, OTA
├─ assets/icon.svg         # ikon aplikasi (monogram A + headstock + waveform)
├─ manifest.webmanifest    # PWA: fullscreen, orientation landscape
├─ ota/manifest.json       # manifest update (demo)
└─ Brief.txt               # PRD sumber
```

Desain dipatok pada kanvas **1920 × 1080** lalu diskalakan (`transform: scale`) agar
proporsi panel identik di semua ukuran layar; mode portrait menampilkan layar
“PUTAR PERANGKAT”.

---

## 7. Catatan integrasi Android

* Bungkus `index.html` dengan **WebView** (`setWebContentsDebuggingEnabled`) atau
  **Capacitor**; set `android:screenOrientation="sensorLandscape"` dan
  `android:configChanges` untuk audio.
* Izin: `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`; gunakan `setAudioAttributes` +
  `AudioManager` untuk routing TRRS/headset.
* Untuk latensi < 10 ms, port `dsp-worklets.js` ke C++/Oboe (logika DSP 1:1) dan
  pakai `AAudio` dengan `SCHED_FIFO`; panel web ini tetap dipakai sebagai UI.
* `Intent.ACTION_HEADSET_PLUG` + `AudioDeviceCallback` memetakan ke `refreshJack()`
  dan `engine.setMute(true)` pada unplug.
* Ganti simulasi OTA dengan **Play Core In-App Updates** + endpoint
  `https://ota.altomedia.com/altomagic`.

---

## 8. Batasan versi web ini

* Efek memakai model DSP pendekatan (WDF/state-space penuh belum diport) — karakter
  dan rentang kontrol sudah sesuai brief, bukan emulasi sirkuit 1:1.
* Preset artist pack & cloud sync masih simulasi lokal.
* Latensi tergantung perangkat/browser (bukan < 10 ms native).
