# Source Code ALTOMAGIC 1.5.47

Folder `ALTOMAGIC/` berisi proyek Android lengkap: Kotlin, C++/NDK, resource, alat bantu, dan dokumentasi.

## Yang tidak disertakan (dengan sengaja)

| Berkas | Alasan |
|---|---|
| `.git/` | riwayat repositori, bukan bagian kode |
| `app/build/`, `app/.cxx/`, `.gradle/` | hasil build, dapat dibuat ulang |
| `keystore.properties` | berisi kata sandi |
| `*.jks` | kunci penandatanganan rahasia |
| `ALTOMEDIA/*.apk`, `*.aab` | berkas biner; tersedia di `02-BUILD` |

## Cara membangun

1. Pasang JDK 21 dan Android SDK (platform 36, build-tools 36.0.0, NDK 27.0.12077973, CMake 3.22.1).
2. Set `ANDROID_HOME` dan `JAVA_HOME`.
3. Jalankan:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:bundleRelease
```

Panduan lengkap: `05-DOKUMENTASI-TEKNIS/panduan-build.md`.
Rincian struktur: `05-DOKUMENTASI-TEKNIS/struktur-proyek.md`.

## Membuka di Android Studio

1. Pilih **Open** dan arahkan ke folder `ALTOMAGIC/`.
2. Tunggu Gradle sync; IDE akan mengunduh dependensi.
3. Pilih modul `app` dan jalankan pada perangkat Android 8.0+.

## Kebutuhan izin

Proyek membutuhkan izin menulis pada folder proyek (Gradle cache di `.gradle/`).
