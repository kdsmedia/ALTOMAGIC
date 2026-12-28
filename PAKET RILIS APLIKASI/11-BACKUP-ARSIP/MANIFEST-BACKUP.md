# Manifest Arsip Backup

Arsip dibuat 28 Desember 2026 dari proyek ALTOMAGIC versi 1.5.44 (version code 65, targetSdk 36).

| Arsip | Ukuran | SHA-256 | Isi |
|---|---|---|---|
| `ALTOMAGIC-source-1.5.44.zip` | 2.7 MB | `a5731856da710a0da37bf8f57e6a8e926f5a76ac94aa3fb74c876e48258306a6` | source code proyek (tanpa build, .git, keystore, APK/AAB) |
| `ALTOMAGIC-aset-dokumen-1.5.44.zip` | 9.7 MB | `15cd48f3a1f2aa65d63d257a5af355f2549664db396902931e0d8681699c21e5` | aset Play Store, dokumen legal, teknis, testing, tutorial, situs, pemeliharaan |
| `ALTOMAGIC-konfigurasi-1.5.44.zip` | 0.0 MB | `58248cfa48d6c07938b23dc2791cfbc5374d61cefe57f71e160f7227cce56f0f` | konfigurasi build, gradle wrapper, manifest, CMake, contoh keystore.properties |

## Pemeriksaan isi arsip

- `ALTOMAGIC-source-1.5.44.zip`: 168 berkas, `testzip` bersih
- `ALTOMAGIC-aset-dokumen-1.5.44.zip`: 217 berkas, `testzip` bersih
- `ALTOMAGIC-konfigurasi-1.5.44.zip`: 13 berkas, `testzip` bersih

## Yang TIDAK dicadangkan di sini

- Kunci penandatanganan (`*.jks`) dan `keystore.properties`.
- Berkas APK/AAB (sudah tersedia di `02-BUILD`).
- Folder `.git`, `app/build`, `app/.cxx`, `.gradle`.

Kunci wajib dicadangkan terpisah dan terenkripsi. Lihat `PANDUAN-PEMULIHAN.md`.
