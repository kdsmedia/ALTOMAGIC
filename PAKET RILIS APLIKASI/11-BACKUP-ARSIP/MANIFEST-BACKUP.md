# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.53 (version code 74, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.53.zip` | 2.8 MB | `a2a89c67904d54f8faa9577cfdf5d1951fc7ea5012b3246b3a791795ae25b753` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.53.zip` | 10.9 MB | `b971f25859164b494a73a061588826ede0ee3a6f7f1ff4e81c96902c094e2962` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.53.zip` | 0.0 MB | `d4501d0d8f9af6382995e91b2cae287331cf32885309ce111ccc792c3e8c22ec` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.53.zip`: 193 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.53.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.53.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
