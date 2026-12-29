
# Struktur Proyek

```
ALTOMAGIC/
├── app/                                  modul aplikasi Android
│   ├── build.gradle.kts                  konfigurasi modul, signing, versi
│   ├── src/main/
│   │   ├── AndroidManifest.xml            izin, aktivitas, layanan, FileProvider
│   │   ├── assets/ota_manifest.json       salinan manifes pembaruan di dalam APK
│   │   ├── cpp/                           DSP dan jembatan native
│   │   │   ├── AudioEngine.cpp/.h         stream Oboe, ring buffer, meter
│   │   │   ├── CrashHandler.cpp           penangan sinyal native
│   │   │   ├── jni_bridge.cpp             22 fungsi JNI
│   │   │   ├── CMakeLists.txt             build native
│   │   │   └── dsp/                       seluruh blok DSP
│   │   │       ├── Params.h               ParamStore, indeks modul, tipe
│   │   │       ├── Chain.h                rantai, bypass, cross-fade, demo string
│   │   │       ├── Modules.h              gate, comp, drive, dist, fuzz, eq, cab
│   │   │       ├── Studio.h               preamp, harmonist, tape, spring, IR, EQ7
│   │   │       ├── ModFx.h                chorus, flanger, phaser, tremolo, octaver
│   │   │       ├── TimeFx.h               delay, delay line, reverb
│   │   │       ├── Motion.h               vibrato, rotary, acoustic
│   │   │       ├── Extra.h                ringmod, bitcrush, maximizer
│   │   │       ├── Color.h                swell, booster, exciter, doubler
│   │   │       ├── Dirt.h                 distorsi bersama
│   │   │       ├── Oversample.h           oversampler Butterworth
│   │   │       ├── Spectrum.h             FFT 1024 titik, 48 pita
│   │   │       └── Common.h               biquad, one-pole, clamp, denormal
│   │   ├── java/com/altomedia/altomagic/
│   │   │   ├── MainActivity.kt            aktivitas tunggal, seluruh alur UI
│   │   │   ├── audio/                     AudioEngine.kt, NativeEngine.kt, AudioRoute.kt, AudioSettings.kt, AudioService.kt
│   │   │   ├── model/                     Modules.kt, Preset.kt, CuratedPresets.kt,
│   │   │   │                              PresetLevels.kt, PresetRepository.kt
│   │   │   ├── ota/                       UpdateManager, ApkUpdater, PackInstaller
│   │   │   ├── ui/                        PanelView, sheets, UiKit, KnobView, Logo
│   │   │   └── util/                      CrashLog, Trail
│   │   └── res/                           ikon adaptif, warna, layout, xml
│   └── src/test/                         165 pengujian unit + render
├── tools/                                 harness host dan skrip aset
│   ├── dspcheck.cpp                       uji level, THD, aliasing, hum, CPU
│   ├── modulelevel.cpp                    ukur level tiap pedal
│   ├── presetcheck.cpp                    ukur 200 preset
│   ├── draw_icon_master.py                gambar ikon master
│   └── make_icons.py                      hasilkan semua kerapatan ikon
├── ALTOMEDIA/                             aset rilis dan APK yang dilayani OTA
├── ota/                                   manifes kanal
├── prototype-web/                         prototipe web (referensi visual)
├── Brief.txt, SPESIFIKASI_*.txt           dokumen kebutuhan
├── AGENTS.md                              catatan pengetahuan repositori
├── build.gradle.kts, settings.gradle.kts  konfigurasi proyek
└── gradlew, gradlew.bat                   pembungkus Gradle
```

## 1. Berkas penting yang harus dibaca lebih dahulu

| Berkas | Alasan |
|---|---|
| `app/src/main/java/com/altomedia/altomagic/model/Modules.kt` | sumber kebenaran knob, rentang, satuan, urutan modul |
| `app/src/main/cpp/dsp/Params.h` | indeks modul dan slot tipe; harus sama dengan Kotlin |
| `app/src/main/cpp/dsp/Chain.h` | urutan pemrosesan dan kontrak bypass |
| `app/src/main/java/com/altomedia/altomagic/ui/PanelView.kt` | seluruh tata letak panel dan hit-test |
| `AGENTS.md` | catatan rilis, jebakan, dan aturan proyek |

## 2. Aturan yang tidak boleh dilanggar

1. Urutan modul di `Params.h` harus sama dengan `Modules.ALL`.
2. Setiap `external fun` baru wajib punya fungsi JNI pada commit yang sama.
3. Nilai parameter adalah satuan fisik, bukan 0..100.
4. Panel harus selalu letterbox pada layar non-16:9.
5. Setiap perubahan level preset harus diukur ulang dengan `presetcheck`.
