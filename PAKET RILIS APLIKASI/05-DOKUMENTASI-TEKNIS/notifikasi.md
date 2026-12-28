
# Konfigurasi Notifikasi

## 1. Notifikasi yang ada

ALTOMAGIC menampilkan **satu** jenis notifikasi: notifikasi layanan latar depan yang menandakan pemrosesan audio sedang berjalan.

| Atribut | Nilai |
|---|---|
| Kanal | `altomagic.audio` (dibuat saat layanan pertama berjalan) |
| Judul | "ALTOMAGIC - mesin efek aktif" |
| Isi | status rantai dan level keluaran |
| Prioritas | rendah (tidak berbunyi) |
| Kategori | `CATEGORY_SERVICE` |
| Aksi | membuka panel utama |
| Kapan muncul | selama layanan audio berjalan dan aplikasi tidak di latar depan |

## 2. Izin terkait

- `POST_NOTIFICATIONS` (Android 13+): diminta saat runtime. Bila ditolak, layanan tetap berjalan tetapi notifikasinya tidak tampil.
- `FOREGROUND_SERVICE` dan `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: wajib agar sistem tidak menghentikan pemrosesan audio.

## 3. Notifikasi pembaruan

Lembar pembaruan OTA adalah **dialog di dalam aplikasi**, bukan notifikasi sistem. Aplikasi tidak mengirim notifikasi promosi.

## 4. Tidak ada push notification

Aplikasi tidak memakai Firebase Cloud Messaging atau layanan push lain. Tidak ada token push yang dibuat.

## 5. Pengaturan pengguna

Pengguna dapat mematikan notifikasi ALTOMAGIC dari Pengaturan Android > Aplikasi > ALTOMAGIC > Notifikasi tanpa menghentikan fungsi audio saat aplikasi terbuka.
