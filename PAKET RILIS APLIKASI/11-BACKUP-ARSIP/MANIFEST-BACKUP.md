# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.51 (version code 72, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.51.zip` | 2.7 MB | `aa8621cb8a91babd4dd19037175cfbd063366e8bc1af33b3526a61592d780b24` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.51.zip` | 10.9 MB | `fa9a9bda82b4a38777e72448c1a174cf7a6084b877ae95effaa7aa816a4bf7ef` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.51.zip` | 0.1 MB | `550d8fa053b2c521dfbf999917897bf07f86a756f3583ec6088319ad3ab37601` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.51.zip`: 186 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.51.zip`: 227 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.51.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
