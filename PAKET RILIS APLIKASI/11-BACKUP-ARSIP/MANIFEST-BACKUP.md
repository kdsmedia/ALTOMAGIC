# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.55 (version code 76, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.55.zip` | 2.8 MB | `be0d9620fa6225cc18e7edb5f94a9ee724c21db148c35fa724c3195f7a0fe7f8` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.55.zip` | 10.9 MB | `35123f0deb497a6e5f3df0fe8a8ff0cf1da74eebdb836be94e8e1bcea8ae5d22` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.55.zip` | 0.0 MB | `f27b49462dd538d54cd9275234d68e136922aa983da702ab5974ea955963aa7c` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.55.zip`: 194 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.55.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.55.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
