
# Data Safety - jawaban per pertanyaan

Bagian ini mengikuti formulir "Keamanan data" di Play Console. Jawaban berlaku untuk ALTOMAGIC 1.5.46 (versionCode 67).

## 1. Bagian "Pengumpulan dan pembagian data"

| Pertanyaan | Jawaban | Alasan |
|---|---|---|
| Apakah aplikasi Anda mengumpulkan atau membagikan jenis data pengguna yang wajib diungkapkan? | **Tidak** | Tidak ada data pribadi yang dikirim keluar perangkat |
| Apakah semua data pengguna dienkripsi saat transit? | **Ya** | Seluruh koneksi HTTPS |
| Apakah Anda menyediakan cara bagi pengguna untuk meminta penghapusan data? | **Ya** | Hapus data aplikasi di perangkat, dijelaskan di kebijakan privasi |

Karena jawaban pertama adalah Tidak, Play Console tidak meminta rincian jenis data (lokasi, info pribadi, keuangan, kesehatan, pesan, foto, file, kontak, kalender, riwayat web, riwayat aplikasi, info perangkat, ID perangkat).

## 2. Bagian "Praktik keamanan"

| Pertanyaan | Jawaban |
|---|---|
| Data dienkripsi saat transit | Ya |
| Pengguna dapat meminta penghapusan data | Ya |
| Aplikasi mengikuti kebijakan keluarga Play | Tidak |
| Data dijual ke pihak ketiga | Tidak |
| Data digunakan untuk iklan | Tidak |

## 3. Penjelasan tambahan (bila diminta reviewer)

> ALTOMAGIC adalah prosesor efek audio offline. Sinyal mikrofon diproses real time di perangkat dan tidak direkam. Tidak ada akun, tidak ada analitik, tidak ada iklan. Satu-satunya koneksi jaringan adalah pemeriksaan pembaruan aplikasi ke repositori GitHub publik dan unduhan berkas pembaruan yang diminta pengguna. Preset dan pengaturan disimpan di penyimpanan privat aplikasi dan dihapus dengan "Hapus data" Android.

## 4. Yang sengaja tidak dicentang

| Jenis data | Mengapa tidak dicentang |
|---|---|
| Info perangkat | Hanya ditulis ke catatan galat lokal, tidak dikirim keluar |
| Audio | Tidak direkam dan tidak dikirim |
| Aktivitas aplikasi | Tidak ada SDK analitik |
| Lokasi | Tidak diminta |

## 5. Konsistensi dengan kebijakan privasi

Kebijakan privasi (`04-LEGAL/privacy-policy.md`) memuat bagian "Data yang tidak kami kumpulkan" dan tabel data lokal. Kedua dokumen harus selalu diubah bersamaan bila perilaku aplikasi berubah.
