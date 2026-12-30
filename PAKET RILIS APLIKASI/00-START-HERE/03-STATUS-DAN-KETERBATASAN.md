
# Status dan Keterbatasan

Dokumen ini menyatakan apa yang sudah selesai, apa yang belum, dan mengapa. Tujuannya agar tidak ada klaim berlebih.

## 1. Yang sudah selesai dan terverifikasi

| Butir | Bukti |
|---|---|
| APK rilis dibangun | `02-BUILD/ALTOMAGIC-1.6.0-release.apk`. 8.429.673 byte. sha256 `00d026aa7e99f017836ea8bf4f1728b071d2a5847d7391f40643a21a0b0f1476` |
| AAB rilis dibangun | `02-BUILD/ALTOMAGIC-1.6.0-release.aab`. 7.221.716 byte. sha256 `42f6ad9b4b38b32808b3fed1d9ccea1298417ad612c34cbcfd67687dca49c0fc` |
| Tanda tangan sah | `apksigner verify` -> v2, sertifikat ALTOMEDIA |
| Versi di dalam paket benar | `aapt2 badging` -> versionCode 80 / 1.6.0 |
| Menargetkan Android 16 | `aapt2 badging` -> `targetSdkVersion 36`, `compileSdk 36` |
| Pustaka native 16 KB | `zipalign -c -P 16` sah, `llvm-readelf` LOAD align `0x4000` di ketiga ABI |
| Izin sesuai dokumentasi | `aapt2 dump permissions` -> 9 izin |
| 209 tes unit dijalankan, 209 lulus, 0 gagal | `06-TESTING/log/hasil-tes-unit.txt` |
| Lint 0 error | `06-TESTING/log/lint-release.txt` |
| Perf terukur: alokasi 26.416 -> 16.355 byte/frame, lapisan latar 0 alokasi baru | `05-DOKUMENTASI-TEKNIS/optimasi-performa.md`, `PanelPerfTest` |
| DSP host lulus | `06-TESTING/log/harness-dsp.txt` |
| 13 patch amplifier terkalibrasi | `06-TESTING/log/harness-preset.txt` |
| Kontrak JNI 30/30 | `06-TESTING/log/kontrak-jni.txt` |
| Aset Play Store lengkap | `03-PLAY-STORE-ASSETS/DAFTAR-ASET.md` |
| Dokumen legal 9 judul x 4 format | `04-LEGAL` |
| Dokumentasi teknis 11 dokumen | `05-DOKUMENTASI-TEKNIS` |
| Tutorial publikasi PDF 13 halaman | `08-TUTORIAL-PUBLIKASI` |
| 10 artikel: `.txt` siap copas blog + `.html` untuk situs, 12 halaman HTML | `09-WEBSITE-BLOG` |
| Tautan internal situs 0 rusak | pemeriksaan otomatis |
| JSON-LD valid di semua halaman | pemeriksaan otomatis |
| Arsip backup + hash | `11-BACKUP-ARSIP/MANIFEST-BACKUP.md` |

## 2. Yang belum dapat dilakukan di lingkungan ini

| Butir | Alasan | Tindakan yang diperlukan |
|---|---|---|
| Instalasi APK pada Android nyata | kontainer tanpa perangkat dan tanpa emulator berakselerasi (tanpa KVM) | pasang APK di ponsel pemilik, jalankan daftar uji di `06-TESTING` bagian 8 |
| Uji dengar dan latensi nyata | membutuhkan perangkat keras audio | uji dengan colokan TRRS dan adaptor USB |
| Profil performa di perangkat (GPU, GC, baterai) | tidak ada ponsel/emulator berakselerasi di kontainer | jalankan `adb shell dumpsys gfxinfo com.altomedia.altomagic` dan `dumpsys meminfo` di ponsel pemilik |
| Unggah ke Play Console | membutuhkan akun developer dan email terverifikasi | ikuti tutorial `08-TUTORIAL-PUBLIKASI` |
| Email kontak publik | Google memverifikasi alamat milik pemilik | isi pada Play Console dan ganti alamat contoh di halaman kontak |
| Play App Signing | hanya dapat diaktifkan saat unggah pertama | buat kunci unggah baru, ikut serta |
| Screenshot Play Console asli | tidak ada akses ke akun | tutorial memakai diagram berlabel; UI Google dapat berubah |
| Dua tes unduhan langsung (`OtaDownloadLiveTest`) | sandbox JDK kadang gagal handshake TLS dengan jsDelivr (`Unknown authType: GENERIC`); pada jalannya yang terakhir keduanya lulus | bila merah, ulangi sekali sebelum menyimpulkan ada cacat |
| Membuat halaman GitHub Release | token yang tersedia read-only untuk konten (HTTP 403) | saluran OTA utama tetap sah: `ALTOMEDIA/version.json` dan APK di `main` sudah terverifikasi hash-nya; buat Release v1.5.51 manual bila aset cadangan ingin aktif |

## 3. Keterbatasan aplikasi yang jujur

- Konsol mixer 20 pedal sudah memakai tampilan baru untuk **semua** pedal, tetapi daftar parameter lengkap dari spesifikasi baru tersambung di **9 pedal**: COMP, WAH, CAB, EQ, CHORUS, FLANGER, PHASER, TREMOLO, ZENM. Sebelas pedal (SHELL, BORVE, DRST, DIST, FUZZ, PREAMP, PITCH, HARM, DELAY, TAPE, REV) masih memakai knob lamanya; `MixerSpecTest.thePendingPedalsAreNamed` mencatat daftarnya di dalam kode.
- Parameter baru yang ditambahkan pada 1.6.0 netral pada nilai bawaannya, jadi 200 preset bawaan tidak berubah bunyinya; memutar knob baru mengubah bunyi sesuai fungsinya.
- Tiga pedal (vibrato, rotary, acoustic) ada di rantai DSP tetapi belum memiliki tombol di papan.
- Tidak ada pemuatan IR kabinet eksternal.
- Tidak ada perekaman audio di dalam aplikasi.
- Latensi bergantung pada ponsel; tidak ada jaminan angka tertentu.
- Kunci penandatanganan lama pernah berada di repositori publik sehingga harus dianggap tidak rahasia; Play App Signing wajib untuk rilis publik.

## 4. Hal yang sengaja tidak disertakan

| Item | Alasan |
|---|---|
| `*.jks`, `keystore.properties` | rahasia; dibahas di `02-BUILD/DOKUMENTASI-SIGNING.md` |
| `ALTOMEDIA/*.apk` duplikat di folder source | duplikasi; berkas resmi ada di `02-BUILD` |
| `.git/`, `build/`, `.cxx/`, `.gradle/` | hasil build dan riwayat, dapat dibuat ulang |
| Token atau kredensial apa pun | kebijakan keamanan |
