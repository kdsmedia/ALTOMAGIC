
# Panduan Build dari Source Code

Panduan ini menjelaskan cara membangun ALTOMAGIC 1.5.46 dari nol pada mesin Linux.

## 1. Prasyarat

| Komponen | Versi | Cara memasang |
|---|---|---|
| JDK | 21 | `apt-get install -y openjdk-21-jdk-headless` |
| unzip, curl | terbaru | `apt-get install -y unzip curl` |
| Android cmdline-tools | terbaru | unduh dari situs Android Developer |
| Platform Android | 34 | `sdkmanager "platforms;android-34"` |
| Build Tools | 36.0.0 | `sdkmanager "build-tools;34.0.0"` |
| NDK | 27.0.12077973 | `sdkmanager "ndk;27.0.12077973"` |
| CMake | 3.22.1 | `sdkmanager "cmake;3.22.1"` |

## 2. Menyiapkan SDK

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=$HOME/android-sdk
mkdir -p $ANDROID_HOME/cmdline-tools
unzip commandlinetools-linux-*_latest.zip -d /tmp/cmdt
mv /tmp/cmdt/cmdline-tools $ANDROID_HOME/cmdline-tools/latest
yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --install \
  "platform-tools" "platforms;android-34" "build-tools;34.0.0" \
  "ndk;27.0.12077973" "cmake;3.22.1"
```

## 3. Membangun

```bash
cd ALTOMAGIC
./gradlew :app:assembleDebug        # APK debug
./gradlew :app:assembleRelease      # APK rilis (butuh keystore.properties)
./gradlew :app:bundleRelease        # AAB untuk Play Store
```

Build pertama memerlukan 2-3 menit karena kompilasi native. Bila Gradle mengeluh `ninja: error: rebuilding 'build.ninja'` setelah SDK dipindahkan atau cache dibersihkan, hapus direktori native yang basi:

```bash
rm -rf app/.cxx app/build
./gradlew :app:assembleRelease
```

## 4. Menjalankan pengujian

```bash
./gradlew :app:testDebugUnitTest          # 166 tes unit + render
./gradlew :app:lintRelease                # lint, target 0 error
```

Harness DSP dijalankan tanpa Android:

```bash
g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck
g++ -O2 -std=c++17 -I app/src/main/cpp tools/modulelevel.cpp -o /tmp/modulelevel && /tmp/modulelevel
g++ -O2 -std=c++17 -I app/src/main/cpp tools/presetcheck.cpp -o /tmp/presetcheck && /tmp/presetcheck
```

## 5. Membuat keystore baru (bila perlu)

```bash
keytool -genkeypair -v -keystore ALTOMAGIC-keystore.jks -alias kdsmedia \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID"
```

Simpan berkas dan kata sandi di tempat aman di luar repositori publik. Untuk Play Store, gunakan Play App Signing.

## 6. Kesalahan umum

| Gejala | Penyebab | Solusi |
|---|---|---|
| `JAVA_HOME is not set` | JDK tidak terpasang | pasang JDK 21, set `JAVA_HOME` |
| `ninja: error: rebuilding 'build.ninja'` | path prefab lama di `.cxx` | `rm -rf app/.cxx app/build` |
| `SDK location not found` | `ANDROID_HOME` salah | set variabel atau `local.properties` |
| Tes render gagal karena Maven 429 | Robolectric mengunduh artefak | ambil dari cermin GCS ke `~/.m2` |
| APK rilis memakai kunci debug | `keystore.properties` tidak ada | buat berkas sesuai contoh |
