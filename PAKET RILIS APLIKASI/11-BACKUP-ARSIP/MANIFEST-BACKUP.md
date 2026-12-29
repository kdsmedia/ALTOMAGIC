# Manifest Arsip Backup

Arsip dibuat 29 Desember 2026 dari proyek ALTOMAGIC versi 1.5.46 (version code 67, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.46.zip` | 2.7 MB | `14a54b4208dea678680fcc78075ea6596703fe95a7c1e913f18f14f6ba2dda5a` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.46.zip` | 9.8 MB | `3f75cd417eb47f3e39dea5796155cba877c999d41360577d0ffc6c2e609e4b79` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.46.zip` | 0.0 MB | `dde37876d861f5b7112c70ef0c0a5dd64fe4cc41e3b5fc9738b08e9933b80251` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.46.zip`: 181 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.46.zip`: 220 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.46.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
