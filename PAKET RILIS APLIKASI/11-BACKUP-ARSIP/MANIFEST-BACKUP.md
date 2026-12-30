# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.48 (version code 69, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.48.zip` | 2.7 MB | `5dbd8a1e8eca57e2b70bda6446397beb1fbe029e619df19327add44dc237f62e` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.48.zip` | 11.0 MB | `962aec9e6846669492dc8159756514e96b666299686bf801029534cf90f16ecd` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.48.zip` | 0.1 MB | `18e42bda1815eed5647de2b56d83f40e4d910382cdc41b55893cf00501394df5` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.48.zip`: 186 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.48.zip`: 249 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.48.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
