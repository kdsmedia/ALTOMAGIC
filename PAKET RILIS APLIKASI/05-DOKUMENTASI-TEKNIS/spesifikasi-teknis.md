
# Spesifikasi Teknis dan Build

## 1. Identitas build

| Atribut | Nilai |
|---|---|
| Package name / applicationId | `com.altomedia.altomagic` |
| Namespace Kotlin | `com.altomedia.altomagic` |
| Version name | 1.5.43 |
| Version code | 64 |
| compileSdk | 34 |
| targetSdk | 34 (Android 14) |
| minSdk | 26 (Android 8.0 Oreo) |
| ABI yang dibangun | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| Ukuran APK rilis | 8.266.551 byte |
| Ukuran AAB rilis | 7.062.022 byte |
| SHA-256 APK | `6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786` |
| SHA-256 AAB | `34d549e1e383a5eed7dd713314259cefa95a49ff351dba30b01fb115cedd3ca9` |
| Sertifikat penandatangan | `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID` |

## 2. Toolchain

| Komponen | Versi | Catatan |
|---|---|---|
| JDK | 21 | Gradle 8.9 membutuhkan JDK 17+ |
| Gradle | 8.9 | diunduh oleh `./gradlew` |
| Android Gradle Plugin | 8.7.3 | NDK default AGP |
| Android SDK Platform | 34 | |
| Build Tools | 34.0.0 | |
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
| `org.robolectric` (test) | render test tanpa emulator |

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
$ANDROID_HOME/build-tools/34.0.0/aapt2 dump badging ALTOMAGIC-1.5.43-release.apk | head -2

# tanda tangan
$ANDROID_HOME/build-tools/34.0.0/apksigner verify --print-certs ALTOMAGIC-1.5.43-release.apk

# sidik jari berkas
sha256sum ALTOMAGIC-1.5.43-release.apk ALTOMAGIC-1.5.43-release.aab
```

Hasil verifikasi untuk paket ini tercatat di `02-BUILD/VERIFIKASI-BUILD.md`.
