# Manifest Arsip Backup

Arsip dibuat 27 Desember 2026 dari proyek ALTOMAGIC versi 1.5.47 (version code 68, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.47.zip` | 2.7 MB | `1104f7389c4c6cc92f664e1a598610709e6852deddff278da972cea6acb040d4` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.47.zip` | 10.1 MB | `0f09e2c3a2c1da66039c2a3fef61d220b1f31c51a1099710558415107695fb42` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.47.zip` | 0.1 MB | `ffd07c2480928259847b5c54c87316cf3cdcc561769d635b8944d7cbfbbbb0a0` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.47.zip`: 185 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.47.zip`: 246 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.47.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
