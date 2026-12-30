# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.58 (version code 79, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.58.zip` | 2.8 MB | `80144569070f7947a4877c34e62af0b051a0d5ca0ef813052eecfd89d9e8ce01` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.58.zip` | 10.9 MB | `bf0b69347713cc185d2ac0f2521c68555b6453b2e30fc3364f38fc753ed51b11` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.58.zip` | 0.0 MB | `7766dcdfea923c338fe337abbd8df648fa26faa1d675df1a8b15089253c8b285` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.58.zip`: 196 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.58.zip`: 228 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.58.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
