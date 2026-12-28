
# Kebijakan Privasi ALTOMAGIC

Berlaku sejak 27 Desember 2026 - versi aplikasi 1.5.44 (versionCode 65)

Kebijakan Privasi ini menjelaskan bagaimana aplikasi **ALTOMAGIC** (`com.altomedia.altomagic`) menangani informasi ketika Anda memasang dan memakainya. Kami menulisnya berdasarkan apa yang benar-benar dilakukan kode aplikasi, bukan berdasarkan kebiasaan umum aplikasi lain.

## Ringkasan singkat

- ALTOMAGIC **tidak membuat akun** dan **tidak meminta data pribadi** seperti nama, email, nomor telepon, atau lokasi.
- ALTOMAGIC **tidak menampilkan iklan** dan **tidak memuat SDK iklan atau SDK analitik** apa pun.
- Mikrofon dipakai **hanya** untuk mengambil suara gitar secara real time dan langsung diproses di perangkat. Tidak ada rekaman audio yang disimpan atau dikirim.
- Data yang tersimpan (preset, pengaturan, catatan galat) berada **di dalam ponsel Anda** dan tidak diunggah ke server kami.
- Satu-satunya koneksi internet adalah **pemeriksaan pembaruan** ke GitHub dan **unduhan paket pembaruan/preset** yang Anda setujui.

## Data yang tidak kami kumpulkan

ALTOMAGIC tidak mengumpulkan, tidak meminta, dan tidak menyimpan: nama, alamat email, nomor telepon, kontak, lokasi, IMEI, ID iklan, daftar aplikasi terpasang, riwayat penelusuran, foto, atau dokumen Anda.

Aplikasi juga tidak memakai Google Analytics, Firebase, Crashlytics, Facebook SDK, AppsFlyer, Adjust, atau layanan serupa.

## Mikrofon dan audio

Izin `RECORD_AUDIO` diminta ketika Anda menyalakan mesin efek (tombol POWER). Izin ini diperlukan karena colokan headset 3,5 mm pada ponsel bekerja sebagai **masukan audio**: sinyal gitar dibaca sebagai input mikrofon.

- Audio diproses di memori, di dalam proses aplikasi, dengan latensi rendah.
- Audio **tidak direkam ke berkas**, tidak dikirim ke jaringan, dan tidak dianalisis untuk iklan.
- Bila izin mikrofon ditolak, aplikasi tetap terbuka dan panel tetap bisa dijelajahi; hanya jalur suara yang tidak aktif.
- Menutup aplikasi atau menekan POWER mematikan aliran audio.

## Data yang tersimpan di perangkat

Semua data berikut hanya ada di penyimpanan internal aplikasi pada ponsel Anda:

| Data | Lokasi | Isi | Dihapus dengan |
|---|---|---|---|
| Preset simpanan dan favorit | SharedPreferences `altomagic` | nilai potensio per modul, nama preset | tombol HAPUS SEMUA PRESET atau hapus data aplikasi |
| Pengaturan audio | SharedPreferences `altomagic.audio` | input gain, volume, sample rate, buffer, filter hum | hapus data aplikasi |
| Status pembaruan | SharedPreferences `altomagic` | versi yang ditunda, hash paket, manifes terakhir | hapus data aplikasi |
| Catatan galat dan jejak sesi | `filesDir/last_crash.txt`, `soft_errors.txt`, `trail.txt` | jejak teknis (stack trace, versi, model ponsel, sampel memori) | hapus data aplikasi |
| Paket pembaruan terunduh | `cacheDir` dan `files/packs/` | berkas APK atau berkas preset yang Anda unduh | hapus cache / hapus data aplikasi |

Catatan galat dibuat **hanya** untuk Anda lihat sendiri di dalam aplikasi, agar masalah bisa dilaporkan dengan bukti. Catatan itu tidak dikirim otomatis ke mana pun. Jika Anda memilih mengirimkannya kepada kami (misalnya melalui halaman masalah di GitHub), isinya menjadi tanggung jawab Anda.

## Koneksi internet

ALTOMAGIC memakai izin `INTERNET` dan `ACCESS_NETWORK_STATE` hanya untuk:

1. Membaca manifes pembaruan (`version.json` / `ota/manifest.json`) dari repositori publik ALTOMAGIC di GitHub.
2. Mengunduh berkas APK pembaruan atau paket preset ketika Anda menekan tombol unduh.

Permintaan tersebut berisi permintaan HTTP biasa. Seperti semua koneksi internet, penyedia layanan (GitHub, jsDelivr) dapat melihat alamat IP dan agen pengguna perangkat Anda sesuai kebijakan privasi mereka sendiri. Kami tidak menambahkan pengenal apa pun ke permintaan itu.

## Pihak ketiga

| Pihak ketiga | Peran | Data yang terlibat |
|---|---|---|
| GitHub, Inc. (raw.githubusercontent.com, api.github.com) | menyajikan manifes dan berkas pembaruan | alamat IP, agen pengguna (log server standar) |
| jsDelivr (cdn.jsdelivr.net) | cermin unduhan cadangan | alamat IP, agen pengguna |
| Google Play (bila dipasang dari Play Store) | distribusi aplikasi dan pembaruan Play Core | dikelola sepenuhnya oleh Google |
| Oboe (Android Open Source Project) | pustaka audio di dalam aplikasi | tidak ada, berjalan lokal |

ALTOMAGIC tidak menjual, menyewakan, atau membagikan data pengguna kepada pihak mana pun, karena memang tidak ada data pengguna yang dikumpulkan.

## Anak-anak

ALTOMAGIC adalah alat musik untuk gitaris dan tidak ditujukan untuk anak di bawah 13 tahun. Kami tidak dengan sengaja mengumpulkan data dari anak-anak.

## Hak Anda

Karena data tidak dikirim ke server kami, hak untuk mengakses, memperbaiki, dan menghapus data sepenuhnya dapat Anda lakukan di perangkat:

- **Melihat** data: buka preset dan pengaturan di dalam aplikasi.
- **Menghapus** data: MENU > SETING > HAPUS SEMUA PRESET SIMPANAN, atau Pengaturan Android > Aplikasi > ALTOMAGIC > Penyimpanan > Hapus data.
- **Mencabut** izin: Pengaturan Android > Aplikasi > ALTOMAGIC > Izin > Mikrofon.

## Perubahan kebijakan

Jika versi baru menambah cara pengolahan data, kebijakan ini diperbarui dan tanggal berlakunya diubah. Riwayat perubahan dicatat pada dokumen [Riwayat Versi](../10-UPDATE-MAINTENANCE/version-history.md).

## Hubungi kami

Pertanyaan tentang privasi dapat disampaikan melalui halaman masalah resmi: https://github.com/kdsmedia/ALTOMAGIC/issues

ALTOMEDIA - Karawang, Jawa Barat, Indonesia

## English summary

ALTOMAGIC collects no personal data. It has no account, no ads, no analytics SDK and no server of its own. The microphone permission is used only to capture the guitar signal in real time for local low-latency processing; no audio is stored or transmitted. Presets, settings and crash notes stay in the app's private storage on the device and can be deleted by clearing app data. The only network use is checking for and downloading app updates from the public GitHub repository, which involves ordinary HTTP requests. Contact: https://github.com/kdsmedia/ALTOMAGIC/issues
