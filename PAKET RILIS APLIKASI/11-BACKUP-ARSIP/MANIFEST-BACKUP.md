# Manifest Arsip Backup

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi 1.5.45 (version code 65, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.45.zip` | 2.7 MB | `54d149f2c98954579c62fe559a824e62a21088b71f240ae30ed6d8c6a164e5c2` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.45.zip` | 9.8 MB | `cf768ba8a72a6767c0adf19e274c8eafab1366eb7fc9e9a14b7dc58752f7c84f` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.45.zip` | 0.0 MB | `da953460e0d219d461891d76b9d019935b572abe249766ad94a3dcecedd67e37` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.45.zip`: 181 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.45.zip`: 217 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.45.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
