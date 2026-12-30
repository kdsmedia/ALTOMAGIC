
# Dokumentasi Build

Dokumen ini mencatat bagaimana berkas rilis pada paket ini dibangun, sehingga hasilnya dapat diulang.

## 1. Lingkungan build

| Komponen | Versi |
|---|---|
| Sistem | Linux x86_64 (kontainer) |
| JDK | 21 (OpenJDK) |
| Gradle | 8.9 (via `./gradlew`) |
| Android Gradle Plugin | 8.10.1 |
| Android SDK Platform | 36 |
| Build Tools | 36.0.0 |
| NDK | 27.0.12077973 |
| CMake | 3.22.1 |

## 2. Perintah yang dijalankan

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=$HOME/android-sdk

# bersihkan cache native lama agar prefab Oboe di-resolve ulang
rm -rf app/.cxx app/build

# tes + APK + AAB
./gradlew --no-daemon :app:testDebugUnitTest
./gradlew --no-daemon :app:assembleRelease
./gradlew --no-daemon :app:bundleRelease
```

Hasil:

| Berkas | Ukuran | SHA-256 |
|---|---|---|
| `ALTOMAGIC-1.5.57-release.apk` | 8.380.177 byte | `539fa4f76bd91b0a68d76d7417adc8e56f857312f9a6b9133f6d15b2fe3372cf` |
| `ALTOMAGIC-1.5.57-release.aab` | 7.194.202 byte | `fc96bba630783dd15fe678b9d35b1e64da5cd15aa509eeab0a01fec40e9c56588f9880f24808f6d380ef5632512e8` |

## 3. Penandatanganan saat build

`app/build.gradle.kts` membaca `keystore.properties` di akar proyek. Bila berkas itu ada, APK dan AAB ditandatangani dengan kunci ALTOMEDIA. Bila tidak ada, Gradle memakai kunci debug (hanya untuk pengujian).

```kotlin
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) load(keystorePropsFile.inputStream())
}
signingConfigs {
    create("release") {
        if (keystorePropsFile.exists()) {
            storeFile = rootProject.file(keystoreProps["storeFile"] as String)
            storePassword = keystoreProps["storePassword"] as String
            keyAlias = keystoreProps["keyAlias"] as String
            keyPassword = keystoreProps["keyPassword"] as String
        }
    }
}
```

## 4. Isi AAB

```
BundleConfig.pb
base/manifest/AndroidManifest.xml
base/dex/classes.dex
base/res/...
base/lib/arm64-v8a/libaltomagic.so
base/lib/armeabi-v7a/libaltomagic.so
base/lib/x86_64/libaltomagic.so
base/assets/ota_manifest.json
```

## 5. Mengapa cache native perlu dibersihkan

Setelah SDK dipindahkan atau kontainer dibuat ulang, `app/.cxx` menyimpan path absolut lama ke prefab Oboe. Akibatnya CMake gagal dengan pesan `ninja: error: rebuilding 'build.ninja'`. Menghapus `app/.cxx` dan `app/build` memaksa konfigurasi ulang.

## 6. Waktu build

| Tahap | Perkiraan |
|---|---|
| Konfigurasi Gradle | 20-40 detik |
| Kompilasi Kotlin + resource | 40-70 detik |
| Kompilasi native (NDK, cold) | 60-120 detik |
| Packaging + signing | 10-20 detik |
| Tes 165 unit | 30-60 detik |

## 7. Reproduksibilitas

Build Android tidak sepenuhnya deterministik karena timestamp di dalam paket. Karena itu, verifikasi dilakukan dengan membandingkan versi, ukuran, sertifikat, dan isi manifest - bukan hanya hash. Untuk rilis, hash tetap dicatat agar unduhan pengguna dapat diverifikasi.
