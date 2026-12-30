# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.50 (version code 71, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.50.zip` | 2.7 MB | `1346bd1df74dfdfa4a44f1581ab994ba2938710c92d8f3f6d16fb6a36aa32621` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.50.zip` | 11.0 MB | `1c82e2de6c4301f53ac97ff51bcd0bcb048114ad3c74130315f185ecb666b093` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.50.zip` | 0.1 MB | `a0d6ecd73ecdc822b37a04cbce650a538301058382e8b844e097aeb0238914e0` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.50.zip`: 186 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.50.zip`: 250 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.50.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
