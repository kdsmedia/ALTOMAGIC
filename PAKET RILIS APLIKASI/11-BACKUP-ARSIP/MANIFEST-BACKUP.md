# Manifest Arsip Backup

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi 1.5.45 (version code 65, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.45.zip` | 2.7 MB | `8ce71d0e741537f73b3d5a97b38c6e44fedb1313c4c6f6435098683d025d08f0` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.45.zip` | 9.8 MB | `8c48884bc88d952fbc4a5be4347a5ea96f56dcbda6c894d3f2bee3a79a80e937` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.45.zip` | 0.0 MB | `da953460e0d219d461891d76b9d019935b572abe249766ad94a3dcecedd67e37` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.45.zip`: 180 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.45.zip`: 217 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.45.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
