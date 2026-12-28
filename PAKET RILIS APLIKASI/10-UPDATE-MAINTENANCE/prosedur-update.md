
# Prosedur Pembaruan dan Pemeliharaan

Panduan operasional untuk merilis versi baru, memperbaiki bug, dan merawat proyek.

## 1. Prosedur rilis rutin

### Langkah 1 - siapkan perubahan

1. Buat perubahan pada kode.
2. Jalankan pengujian lokal: `./gradlew :app:testDebugUnitTest`.
3. Jalankan harness DSP bila menyentuh `app/src/main/cpp/dsp`.
4. Perbarui `10-UPDATE-MAINTENANCE/changelog.md`.

### Langkah 2 - naikkan versi

Sunting `app/build.gradle.kts`:

```kotlin
versionCode = 65
versionName = "1.5.44"
```

Aturan: versionCode **wajib** naik; versionName mengikuti SemVer.

### Langkah 3 - bangun

```bash
export ANDROID_HOME=$HOME/android-sdk
./gradlew clean :app:testDebugUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
```

### Langkah 4 - verifikasi

```bash
sha256sum app/build/outputs/apk/release/app-release.apk
$ANDROID_HOME/build-tools/34.0.0/aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -2
$ANDROID_HOME/build-tools/34.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

### Langkah 5 - publikasikan

1. Salin APK ke `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk`.
2. Perbarui `sha256`, `size_bytes`, `version_name`, `version_code`, `changelog` pada:
   - `ALTOMEDIA/version.json`
   - `ota/manifest.json`
   - `app/src/main/assets/ota_manifest.json` (tanpa `sha256`)
3. Commit dan push ke `main`.
4. Tunggu cermin menyusul (GitHub sekitar 1 menit, jsDelivr sampai 5 menit).
5. Unggah AAB ke Play Console dan luncurkan.

### Langkah 6 - verifikasi publikasi

```bash
curl -sL https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/version.json | head -20
curl -sL -o /tmp/apk https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk
sha256sum /tmp/apk   # harus sama dengan sha256 pada manifes
```

## 2. Prosedur perbaikan bug

1. Reproduksi bug; catat langkah, model ponsel, versi Android.
2. Tambahkan tes yang gagal karena bug itu (bila memungkinkan).
3. Perbaiki kode sampai tes lulus.
4. Periksa apakah ada efek samping pada level preset; jalankan `presetcheck`.
5. Catat di `changelog.md` bagian "Diperbaiki".
6. Rilis sebagai patch (misalnya 1.5.43 -> 1.5.44).

## 3. Prosedur penanganan crash

1. Minta laporan galat dari pengguna (menu Tentang > laporan, atau `filesDir/last_crash.txt`).
2. Untuk crash native, minta `native_crash.txt` dan versi ABI perangkat.
3. Cocokkan alamat dengan simbol di `ALTOMEDIA/symbols/` menggunakan `addr2line`.
4. Tambahkan tes yang memicu jalur tersebut.
5. Perbaiki, uji, rilis.

```bash
addr2line -f -C -e ALTOMEDIA/symbols/arm64-v8a/libaltomagic.so 0x1a58
```

## 4. Prosedur pembaruan data (preset)

1. Ubah `CuratedPresets` atau `PresetLevels`.
2. Jalankan `PresetDumpTest` untuk menulis `/tmp/altomagic-presets.json`.
3. Jalankan `presetcheck` dan kalibrasi trim: `trim = target - rms`, `target = -16.0`, clamp +-6.
4. Pastikan rentang RMS <= 2 dB dan puncak < 0.8.
5. Perbarui `PresetLevels.kt` dan catat di changelog.

## 5. Prosedur pemeliharaan kanal OTA

| Tugas | Frekuensi | Tindakan |
|---|---|---|
| Verifikasi hash manifes vs APK | setiap rilis | `sha256sum` |
| Periksa cermin (GitHub, jsDelivr) | setiap rilis | `curl -sI` pada tiga host |
| Perbarui catatan rilis | setiap rilis | `version.json` -> `changelog` |
| Bersihkan APK lama | setiap rilis | simpan hanya versi terbaru |
| Periksa izin host | bila host berubah | perbarui `OtaManifest.ALLOWED_HOSTS` |

## 6. Prosedur pencadangan

Lihat `11-BACKUP-ARSIP/PANDUAN-PEMULIHAN.md`. Ringkasnya:

1. Arsipkan kode sumber setiap rilis.
2. Arsipkan aset dan dokumen.
3. Simpan keystore dan kata sandinya di tempat terpisah (tidak di repositori).
4. Catat hash setiap arsip.

## 7. Prosedur notifikasi pembaruan

- **Di dalam aplikasi**: manifes OTA + lembar pembaruan (otomatis).
- **Play Store**: rilis produksi dengan catatan rilis.
- **Situs**: perbarui artikel `10-pengumuman-rilis.html` dan `08-riwayat-versi.html`.

## 8. Kalender pemeliharaan yang disarankan

| Waktu | Kegiatan |
|---|---|
| setiap rilis | tes, lint, hash, manifes |
| bulanan | periksa ulasan dan crash di Play Console |
| per kuartal | periksa versi SDK/NDK, perbarui targetSdk bila perlu |
| tahunan | tinjau kebijakan privasi dan dokumen legal |
