# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.54 (version code 75, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.54.zip` | 2.8 MB | `591f272864d8ed4d7cf1fa6949a4dc6dd20d1863af4e2c2b0eeb031ac59f90dd` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.54.zip` | 10.9 MB | `a7757766c49fd61ef601e70af5c9ecd4b01515e503ce9f9a3d0693ce45fd5edc` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.54.zip` | 0.1 MB | `980dd09105a0bbeaf5282c948c9f23d0a65a01fb919fe6c0f732a925df3ac488` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.54.zip`: 194 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.54.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.54.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
