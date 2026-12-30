# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.52 (version code 73, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.52.zip` | 2.8 MB | `4dd36fcb0a8cc0f88fc8f2194e4eea8b5fbfd2c6c7135dc5ea015c7b517600a7` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.52.zip` | 10.9 MB | `38e5bee72937db8ed485e1aaa2622211f305a410ace9fc391b118edda7f4afd9` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.52.zip` | 0.1 MB | `08a4393e8f0d6565db324cae1f62e8f48a562e02864dc29334162b8a5ecc9d9f` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.52.zip`: 190 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.52.zip`: 227 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.52.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
