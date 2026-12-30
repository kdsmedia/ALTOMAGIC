# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.6.2 (version code 82, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.6.2.zip` | 4.6 MB | `c52f2956cd3239c8ae54987e0fc0a5ae676abf5813d0b8bc355053ddae19a3f3` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.6.2.zip` | 10.9 MB | `f3d9a3686f7a56d69b7e653d6fd1a8c7b599f8d6171a78b6e5eebf69de25b7ed` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.6.2.zip` | 0.1 MB | `49ca4a5e578c9249de50f1e0353251c6ba31439ae6cbe37cf3326657518892ba` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.6.2.zip`: 199 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.6.2.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.6.2.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
