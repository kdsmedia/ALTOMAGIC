
# Spesifikasi Teknis dan Build

## 1. Identitas build

| Atribut | Nilai |
|---|---|
| Package name / applicationId | `com.altomedia.altomagic` |
| Namespace Kotlin | `com.altomedia.altomagic` |
| Version name | 1.5.47 |
| Version code | 65 |
| compileSdk | 36 |
| targetSdk | 36 (Android 16) |
| minSdk | 26 (Android 8.0 Oreo) |
| ABI yang dibangun | `arm64-v8a`, `armeabi-v7a`, `x86_64` |
| Ukuran APK rilis | 8.380.483 byte |
| Ukuran AAB rilis | 7.199.524 byte |
| SHA-256 APK | `539fa4f76bd91b0a68d76d7417adc8e56f857312f9a6b9133f6d15b2fe3372cf` |
| SHA-256 AAB | `fc96bba630783dd15fe678b9d35b1e64da5cd15aa509eeab0a01fec40e9c56588f9880f24808f6d380ef5632512e8` |
| Sertifikat penandatangan | `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID` |

## 2. Toolchain

| Komponen | Versi | Catatan |
|---|---|---|
| JDK | 21 | Gradle 8.11.1 membutuhkan JDK 17+ |
| Gradle | 8.11.1 | diunduh oleh `./gradlew` |
| Android Gradle Plugin | 8.10.1 | NDK default AGP |
| Android SDK Platform | 36 | |
| Build Tools | 36.0.0 | |
| NDK | 27.0.12077973 | |
| CMake | 3.22.1 | |
| Oboe | 1.8.1 | dari Maven (prefab) |
| Play Core app-update | 2.1.0 | dari Maven |

## 3. Dependensi utama

| Dependensi | Fungsi |
|---|---|
| `androidx.appcompat` / `androidx.core-ktx` | aktivitas dan utilitas |
| `com.google.android.play:app-update:2.1.0` | pembaruan fleksibel Play Core |
| `com.google.oboe:oboe:1.8.1` | aliran audio latensi rendah (prefab, native) |
| `org.robolectric:4.16.1` (test) | render test tanpa emulator; versi ini yang mengenal targetSdk 36 |

## 3a. Kesesuaian Android 16 (targetSdk 36)

Target SDK naik dari 34 ke 36 karena Google Play menolak unggahan baru yang menargetkan API di bawah 36. Yang berubah di kode dan build:

| Perubahan platform | Tindakan di proyek | Berkas |
|---|---|---|
| Syarat halaman memori 16 KB | `-Wl,-z,max-page-size=16384` untuk ketiga ABI; diverifikasi `zipalign -c -P 16` dan `llvm-readelf` (LOAD align `0x4000`) | `app/src/main/cpp/CMakeLists.txt` |
| Edge-to-edge wajib (API 35+) | `WindowCompat.setDecorFitsSystemWindows(window, false)` lalu sembunyikan bilah sistem dengan `WindowInsetsControllerCompat`; `systemUiVisibility` tidak dipakai lagi | `MainActivity.kt` |
| Predictive back | `android:enableOnBackInvokedCallback="true"`; tidak ada `onBackPressed` | `AndroidManifest.xml` |
| Kunci orientasi diabaikan pada layar besar | panel selalu digambar dalam ruang 1920x1080 dan diperkecil dengan `min(w/1920, h/1080)`, jadi potret hanya menambah pita kosong | `PanelView.kt` |
| Perilaku tema tanpa bilah sistem | warna bilah ditetapkan transparan agar panel tetap gelap sampai tepi | `themes.xml`, `MainActivity.kt` |

## Latensi audio (1.5.47)

Dua stream Oboe (masukan mono, keluaran stereo) berjalan dengan jam sendiri, jadi
rekaman ditampung di `FloatRing` sebelum diproses. Aturannya sekarang:

| Parameter | Nilai | Catatan |
|---|---|---|
| Batas occupancy ring | 120 ms (`kMaxRingMs`) | batas keras; sebelumnya sebesar ring (341 ms) |
| Target ring | 2 burst | `AudioEngine` menahan occupancy di sini selama jam stabil |
| Fade resync | 256 sample | raised-cosine, dipakai saat occupancy diturunkan paksa |
| Latensi pulang-pergi | input + ring + output | disampel tiap 64 callback, dibaca JNI sebagai `RT` |
| Pilihan endpoint | `setDeviceId` saat stream dibuka | sejak 1.5.51 hanya headset kabel TRRS (`TYPE_WIRED_HEADSET`, `TYPE_WIRED_HEADPHONES`) atau USB audio (`TYPE_USB_HEADSET`, `TYPE_USB_DEVICE`); speaker, earpiece, dan mikrofon bawaan tidak pernah dipilih, dan tanpa endpoint output mesin menolak menyala; sejak 1.5.56 POWER memeriksa `AudioEngine.headsetPresent()` lebih dulu sehingga stream tidak pernah dicoba saat jack kosong |

Bila occupancy melewati 120 ms, penunjuk baca ditarik ke sampel terbaru dengan fade,
sehingga audio tidak pernah lebih tua dari batas itu, dengan konsekuensi satu lompatan
halus pada saat itu. Angka `RT` yang tampil di SETING adalah nilai yang dipakai untuk
mendiagnosis keluhan "suara tertinggal".

Catatan penting: **16 KB page size tidak mengubah DSP**. Ukuran buffer audio, `FloatRing`, dan blok 128 sample tetap seperti sebelumnya; yang berubah hanya kelipatan alamat di berkas ELF. Beban CPU terukur tetap 5,8 % (`tools/dspcheck.cpp`).

## 4. Perintah build

```bash
export ANDROID_HOME=$HOME/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

# APK debug (untuk uji)
./gradlew :app:assembleDebug

# APK rilis bertanda tangan
./gradlew :app:assembleRelease

# Android App Bundle untuk Play Store
./gradlew :app:bundleRelease

# Seluruh pengujian unit
./gradlew :app:testDebugUnitTest

# Lint rilis
./gradlew :app:lintRelease
```

Hasil build:

| Berkas | Lokasi |
|---|---|
| APK rilis | `app/build/outputs/apk/release/app-release.apk` |
| AAB rilis | `app/build/outputs/bundle/release/app-release.aab` |
| Laporan lint | `app/build/reports/lint-results-release.html` |
| Hasil tes | `app/build/test-results/testDebugUnitTest/*.xml` |

## 5. Penandatanganan

Build rilis membaca `keystore.properties` di akar proyek. Bila berkas itu tidak ada, Gradle memakai kunci debug sehingga build tetap berjalan untuk pengujian. Isi berkas (contoh ada di `keystore.properties.example`):

```properties
storeFile=ALTOMEDIA/ALTOMAGIC-keystore.jks
storePassword=<kata sandi>
keyAlias=kdsmedia
keyPassword=<kata sandi>
```

Kunci dan kata sandi **tidak** disertakan dalam paket ini. Lihat `02-BUILD/DOKUMENTASI-SIGNING.md`.

## 6. Verifikasi build

```bash
# versi di dalam APK
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump badging ALTOMAGIC-1.5.58-release.apk | head -2

# tanda tangan
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs ALTOMAGIC-1.5.58-release.apk

# sidik jari berkas
sha256sum ALTOMAGIC-1.5.58-release.apk ALTOMAGIC-1.5.58-release.aab
```

Hasil verifikasi untuk paket ini tercatat di `02-BUILD/VERIFIKASI-BUILD.md`.
