# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.56 (version code 77, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.56.zip` | 2.8 MB | `284bfd1a621c67280b6e634106094e2d6f86e7378bd4f6fdf3fb073375729fcf` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.56.zip` | 10.9 MB | `757b0043202bbd97ca8d0f8a3537b0fe1a3296b79f3ca59791f15c0dbf4e41bb` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.56.zip` | 0.0 MB | `1b48635c4a26421ebc8cddd1b1f10eebe25edbb72d17959f769733605677bd04` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.56.zip`: 196 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.56.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.56.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
