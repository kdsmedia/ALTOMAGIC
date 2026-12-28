# Manifest Arsip Backup

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi 1.5.44 (version code 65, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.44.zip` | 2.7 MB | `1f9256c2edbdd24599f89bd23f827e1d3648a4f3b37fe49ce0a3c20de1bc57c6` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.44.zip` | 9.7 MB | `5ea5e9fc39235978cc198552937917dc819b9f1acc9f21c899a671ad74e48c0b` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.44.zip` | 0.0 MB | `58248cfa48d6c07938b23dc2791cfbc5374d61cefe57f71e160f7227cce56f0f` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.44.zip`: 167 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.44.zip`: 206 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.44.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
