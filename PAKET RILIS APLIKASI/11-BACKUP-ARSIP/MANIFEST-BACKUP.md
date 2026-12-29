# Manifest Arsip Backup

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi 1.5.45 (version code 65, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.45.zip` | 2.7 MB | `fdc081270cce79e3b0294449ddc5495148870211b211965414e1752491231484` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.45.zip` | 9.8 MB | `66768076ebf6fbf2563631dc1d741f4e47147600d2b013850f5224a5fbdd4fba` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.45.zip` | 0.0 MB | `eb67f1857e044b29a6bb3c3e6a593577c65bc044767d0f07819c0cdc9f426d51` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.45.zip`: 175 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.45.zip`: 217 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.45.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
