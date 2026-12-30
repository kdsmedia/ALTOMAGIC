# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.57 (version code 78, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.57.zip` | 2.8 MB | `b5d9bc50f7711630ab27e8a98a7e24965fcb88f3fe72fd02271f79c28746cbbd` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.57.zip` | 10.9 MB | `dc161a0679f8094643b4e5cdf9e3cff3ea7a2fe73d6d99fd7980213277b8e23d` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.57.zip` | 0.0 MB | `7600cc0c9e3ab34b889a6089ff0dcb067c4f90a9e068b131e6c4a8fd97b956e0` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.57.zip`: 196 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.57.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.57.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
