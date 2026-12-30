# Manifest Arsip Backup

Arsip dibuat 30 Desember 2026 dari proyek ALTOMAGIC versi 1.5.49 (version code 70, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.49.zip` | 2.7 MB | `ef6c9980ebfe6d671a792a44b0c871a5fef07505d39573213f4f0a7903bc7107` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.49.zip` | 11.0 MB | `a89d0a778b76e73656ee2fdd40c42ea456d1b8dcbbfb58b5ca512dd8afcac4d5` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.49.zip` | 0.1 MB | `48b1e14dc0445e799e09446d162520768eff5345a881a7d93174a859426be1cf` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.49.zip`: 186 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.49.zip`: 250 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.49.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
