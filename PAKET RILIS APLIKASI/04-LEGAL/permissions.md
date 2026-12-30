
# Informasi Izin Aplikasi (Permissions)

ALTOMAGIC 1.5.53 mendeklarasikan izin berikut di `AndroidManifest.xml`. Semua izin dipakai untuk fungsi yang dijelaskan di bawah; tidak ada izin yang diminta tanpa penggunaan.

## 1. Daftar izin

| Izin | Jenis | Alasan teknis |
|---|---|---|
| `RECORD_AUDIO` | Berbahaya (diminta saat runtime) | Membaca sinyal gitar dari mikrofon headset pada colokan 3,5 mm 4-kontak (atau adaptor USB audio). Mikrofon bawaan ponsel tidak dipakai sejak 1.5.51. |
| `MODIFY_AUDIO_SETTINGS` | Normal | Memilih jalur audio, mengatur buffer dan sample rate untuk latensi rendah. |
| `INTERNET` | Normal | Membaca manifes pembaruan dan mengunduh pembaruan/paket preset. |
| `ACCESS_NETWORK_STATE` | Normal | Mengetahui apakah ada koneksi sebelum memeriksa pembaruan, agar tidak menunggu sia-sia. |
| `VIBRATE` | Normal | Umpan balik haptik saat tombol pedal ditekan. |
| `FOREGROUND_SERVICE` | Normal | Menjaga pemrosesan audio tetap hidup saat layar berpindah fokus. |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Normal | Jenis layanan latar depan untuk pemutaran audio (Android 14). |
| `POST_NOTIFICATIONS` | Berbahaya (Android 13+, diminta saat runtime) | Menampilkan notifikasi layanan audio yang sedang berjalan. |
| `REQUEST_INSTALL_PACKAGES` | Normal (khusus) | Memasang berkas APK pembaruan yang diunduh langsung di dalam aplikasi. |
| `QUERY_ALL_PACKAGES` | Tidak dipakai | Aplikasi tidak mendeklarasikan izin ini. |

## 2. Fitur perangkat keras (opsional)

| Fitur | Wajib? | Keterangan |
|---|---|---|
| `android.hardware.microphone` | Tidak | Tanpa mikrofon headset aplikasi tetap terpasang, hanya tidak ada masukan audio. |
| `android.hardware.audio.low_latency` | Tidak | Bila tersedia, latensi turun. |
| `android.hardware.audio.pro` | Tidak | Penanda perangkat audio profesional. |

Karena ketiganya `required="false"`, aplikasi tetap dapat dipasang di perangkat yang tidak memilikinya.

## 3. Izin yang sengaja tidak diminta

| Izin | Alasan tidak diminta |
|---|---|
| Lokasi (`ACCESS_FINE_LOCATION`) | Tidak ada fitur yang membutuhkannya |
| Penyimpanan / media | Preset disimpan di penyimpanan privat aplikasi |
| Kontak, kalender, SMS, telepon | Tidak relevan |
| Kamera | Tidak relevan |
| `QUERY_ALL_PACKAGES` | Tidak perlu memeriksa aplikasi lain |
| Bluetooth | Tidak dipakai pada versi ini |

## 4. Cara mencabut izin

Pengaturan Android > Aplikasi > ALTOMAGIC > Izin. Mencabut `RECORD_AUDIO` mematikan jalur suara sampai izin diberikan kembali; panel tetap dapat dijelajahi.

## 5. Penjelasan untuk peninjau Google Play

Izin mikrofon adalah inti fungsi aplikasi: tanpa izin itu tidak ada sinyal gitar yang bisa diproses. Yang dibaca hanya mikrofon headset pada colokan TRRS; mikrofon dan speaker bawaan ponsel tidak dipakai sama sekali sejak 1.5.51. Tidak ada perekaman, tidak ada unggahan audio. Izin pemasangan paket dipakai untuk pembaruan mandiri karena aplikasi didistribusikan juga di luar Play Store; bila pengguna tidak mengizinkannya, aplikasi membuka layar pengaturan Android yang sesuai dan tidak memasang apa pun tanpa persetujuan.
