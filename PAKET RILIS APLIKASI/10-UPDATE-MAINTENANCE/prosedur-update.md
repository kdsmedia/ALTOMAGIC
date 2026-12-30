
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
versionCode = 66
versionName = "1.5.47"
```

Aturan: versionCode **wajib** naik; versionName mengikuti SemVer.

### Langkah 3 - bangun

```bash
export ANDROID_HOME=$HOME/android-sdk
./gradlew clean :app:testDebugUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
```

### Langkah 4 - publikasikan artefak dan kanal OTA

**Setiap build wajib menghasilkan dua artefak (APK dan AAB) dan memperbarui OTA.**
Satu perintah menangani keduanya:

```bash
python3 tools/publish_release.py           # salin artefak + tulis semua manifes
python3 tools/publish_release.py --check   # hanya memeriksa, keluar 1 bila ada yang tidak cocok
```

Yang dikerjakan skrip:

1. Menyalin `app/build/outputs/apk/release/app-release.apk` ke `ALTOMEDIA/altomagic.apk`
   **dan** `ALTOMEDIA/ALTOMAGIC-release.apk` (keduanya byte-identik).
2. Menyalin `app/build/outputs/bundle/release/app-release.aab` ke
   `ALTOMEDIA/ALTOMAGIC-release.aab` (berkas yang diunggah ke Play Console).
3. Menulis `version_name`, `version_code`, `latest`, `sha256`, `size_bytes`, `apk_url`,
   `url`, `apk`, dan `release_date` ke `ALTOMEDIA/version.json` serta `ota/manifest.json`.
4. Memeriksa `app/src/main/assets/ota_manifest.json`: versi harus sama dan `sha256` harus
   tetap kosong (berkas itu ikut di dalam APK). Bila berbeda, skrip menyuruh build ulang.
5. Memeriksa setiap `packs[]`: berkas ada dan hash-nya cocok.

Catatan penting: `title` pada kedua manifes harus memuat nomor versi
("ALTOMAGIC 1.5.58 - ..."), karena skrip menolak manifes yang judulnya masih versi lama.

### Langkah 5 - verifikasi artefak

```bash
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump badging ALTOMEDIA/altomagic.apk | head -2
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs ALTOMEDIA/altomagic.apk
$ANDROID_HOME/build-tools/36.0.0/zipalign -c -P 16 4 ALTOMEDIA/altomagic.apk
```

### Langkah 6 - kirim

1. Commit dan push ke `main` - push inilah yang menerbitkan OTA, karena aplikasi membaca
   `ALTOMEDIA/version.json` dan APK dari cabang `main`.
2. Tunggu cermin menyusul (GitHub sekitar 1 menit, jsDelivr sampai 5 menit).
3. Unggah `ALTOMEDIA/ALTOMAGIC-release.aab` ke Play Console dan luncurkan.

### Langkah 7 - verifikasi publikasi

```bash
curl -sL https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/version.json | head -20
curl -sL -o /tmp/apk https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk
sha256sum /tmp/apk   # harus sama dengan sha256 pada manifes
```

Verifikasi otomatis kanal yang sama (tanpa jaringan):

```bash
python3 tools/publish_release.py --check
```

## 2. Prosedur perbaikan bug

1. Reproduksi bug; catat langkah, model ponsel, versi Android.
2. Tambahkan tes yang gagal karena bug itu (bila memungkinkan).
3. Perbaiki kode sampai tes lulus.
4. Periksa apakah ada efek samping pada level preset; jalankan `presetcheck`.
5. Catat di `changelog.md` bagian "Diperbaiki".
6. Rilis sebagai patch (misalnya 1.5.47 -> 1.5.47).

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

### 5.1 Bersihkan cache jsDelivr setiap rilis

jsDelivr menyimpan berkas ref `@main` di cache tepi sampai 12 jam, jadi tanpa langkah ini
host tersebut dapat menjawab versi lama walau `main` sudah diperbarui (terjadi pada rilis
1.5.51: jsDelivr masih menyajikan 1.5.46). Setelah `git push`, jalankan:

```bash
for f in ALTOMEDIA/version.json ota/manifest.json ALTOMEDIA/altomagic.apk \
         ALTOMEDIA/ALTOMAGIC-release.apk; do
  curl -s "https://purge.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/$f"
done
```

Balasan `"status": "finished"` berarti cache sudah dibersihkan. Aplikasi tetap aman tanpa
langkah ini karena `UpdateManager.MANIFEST_URLS` mencoba `api.github.com` (tanpa cache)
lebih dulu, tetapi cermin jsDelivr harus benar agar tidak menjadi jawaban yang salah saat
kuota API habis.

### 5.2 Bukti verifikasi rilis 1.5.58

Diperiksa 31 Desember 2026 dari jaringan publik setelah unggahan rilis 1.5.58. Berkas
`ALTOMEDIA/altomagic.apk` yang disajikan repositori berukuran **8.380.481 byte** dengan
sha256 `12d227d6430199efb8f05e815214c2bc76e9897a8d38f55c96ac56a5bf3708a5` - sama persis
dengan nilai di `ALTOMEDIA/version.json` dan `ota/manifest.json`, dan `aapt2` membacanya
sebagai `com.altomedia.altomagic` versi 1.5.58 (79).

Catatan penting: `raw.githubusercontent.com` masih menyajikan APK rilis sebelumnya selama
beberapa menit setelah push (CDN). Periksa berkas yang benar-benar dipublikasikan lewat
blob git, bukan lewat `raw`:

```bash
curl -sL -H "Accept: application/vnd.github.raw" \
  "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/altomagic.apk?ref=main" \
  -o /tmp/apk-api.apk && sha256sum /tmp/apk-api.apk
```

Nilai itu harus sama dengan `sha256` di `version.json`. Selama belum sama, unduhan dari
perangkat akan ditolak pemeriksaan hash - itu pemeriksaan yang bekerja, bukan kerusakan.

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
