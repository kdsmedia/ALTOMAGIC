
# Ringkasan Paket Rilis ALTOMAGIC

Paket ini berisi seluruh bahan yang diperlukan untuk mempublikasikan, mempromosikan, dan merawat aplikasi **ALTOMAGIC** versi **1.5.46** (version code **67**).

## Apa yang ada di dalam

| Folder | Isi | Berkas |
|---|---|---|
| `00-START-HERE` | daftar isi, ringkasan, laporan akhir, status | 4 dokumen |
| `01-SOURCE-CODE` | proyek Android lengkap + panduan build | proyek utuh + 1 panduan + 1 arsip |
| `02-BUILD` | APK, AAB, info build, signing, verifikasi | 2 biner + 4 dokumen |
| `03-PLAY-STORE-ASSETS` | ikon, grafik fitur, 8 tangkapan layar, banner, 10 thumbnail | 22 gambar |
| `04-LEGAL` | privasi, syarat, disclaimer, hak cipta, data, izin, keamanan, cookie | 9 dokumen x 4 format |
| `05-DOKUMENTASI-TEKNIS` | arsitektur, spesifikasi, JNI, data, server, keamanan, kompatibilitas, notifikasi, OTA, struktur, build | 11 dokumen |
| `06-TESTING` | laporan pengujian + log mentah | 1 laporan x 3 format + 6 log |
| `07-PLAY-CONSOLE` | store listing, deklarasi, data safety, content rating, app access | 5 dokumen |
| `08-TUTORIAL-PUBLIKASI` | tutorial publikasi 24 bab + 8 diagram | 1 PDF + sumber MD + 8 gambar |
| `09-WEBSITE-BLOG` | 10 artikel, 12 halaman, aset, SEO | 23 HTML + 10 TXT siap copas + 5 berkas SEO |
| `10-UPDATE-MAINTENANCE` | version history, changelog, release notes, prosedur, backup | 5 dokumen |
| `11-BACKUP-ARSIP` | tiga arsip zip + manifest + panduan pemulihan | 3 arsip + 2 dokumen |

## Fakta kunci aplikasi

| Atribut | Nilai |
|---|---|
| Nama | ALTOMAGIC - Gitar Multi-FX |
| Package | `com.altomedia.altomagic` |
| Versi | 1.5.46 (67) |
| Minimum Android | 26 (Android 8.0 Oreo) |
| Target Android | 36 (Android 16) |
| Ukuran APK | 8.282.297 byte |
| Ukuran AAB | 7.066.324 byte |
| Izin | 9 izin, semuanya dijelaskan |
| Iklan | tidak ada |
| Akun | tidak diperlukan |
| Server | tidak ada (hanya hosting statis manifes) |

## Cara memakai paket ini

1. **Ingin merilis ke Play Store?** Baca `08-TUTORIAL-PUBLIKASI/panduan-publikasi-google-play.pdf`, lalu salin nilai dari `07-PLAY-CONSOLE`.
2. **Ingin memasang dan menguji?** Pakai `02-BUILD/ALTOMAGIC-1.5.46-release.apk`.
3. **Ingin mengembangkan?** Buka `01-SOURCE-CODE/ALTOMAGIC` dan ikuti `CARA-BUILD-SOURCE.md`.
4. **Ingin mengisi blog?** Salin isi `09-WEBSITE-BLOG/artikel/*.txt` (polos, siap tempel) beserta gambarnya dari `aset/`.
5. **Ingin mempublikasikan situs contoh?** Unggah isi `09-WEBSITE-BLOG` (`index.html` di akar).
6. **Ingin memasang kebijakan privasi di Play Console?** Publikasikan `09-WEBSITE-BLOG/halaman/privacy-policy.html` lalu tempel URL-nya.
6. **Ingin memelihara?** Ikuti `10-UPDATE-MAINTENANCE/prosedur-update.md`.

## Yang perlu dilakukan pemilik

Tiga hal ini tidak dapat diisi oleh pembuat paket karena membutuhkan akun dan perangkat milik pemilik:

1. **Alamat email pengembang** yang terverifikasi di akun Google Play (wajib untuk Play Console dan kontak di situs).
2. **Play App Signing**: buat kunci unggah baru dan ikut serta saat unggah AAB pertama.
3. **Uji dengar pada perangkat nyata** dengan colokan TRRS atau adaptor USB audio.

Rincian ada di `03-STATUS-DAN-KETERBATASAN.md`.
