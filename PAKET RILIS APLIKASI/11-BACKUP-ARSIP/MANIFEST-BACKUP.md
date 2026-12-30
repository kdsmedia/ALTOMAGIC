# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.58 (version code 79, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.58.zip` | 2.8 MB | `59f8e35866cc697509263ca07e0500df9713e7efe58bcb37d52f977c2cdced5b` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.58.zip` | 10.9 MB | `d6b1e49ea5d2a9d2e15f5f34518fb7382fca33ada79918cd21646423f082d236` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.58.zip` | 0.0 MB | `2a4f175854dbc519b908485940cebee57527978e73c261e08706c3fc4c9c27b9` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.58.zip`: 196 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.58.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.58.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
