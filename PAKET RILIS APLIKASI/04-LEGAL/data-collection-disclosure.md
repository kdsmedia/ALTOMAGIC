
# Pengungkapan Pengumpulan Data (Data Collection Disclosure)

Dokumen ini menjelaskan secara rinci data apa yang **disentuh** aplikasi ALTOMAGIC 1.5.51, untuk melengkapi bagian Data Safety pada Google Play Console dan untuk transparansi kepada pengguna.

## 1. Prinsip

ALTOMAGIC dirancang **offline-first**. Efek gitar diproses sepenuhnya di perangkat. Tidak ada akun, tidak ada sinkronisasi awan, dan tidak ada server milik ALTOMEDIA yang menerima data pengguna.

## 2. Rincian per jenis data

| Jenis data | Dikumpulkan? | Dikirim keluar perangkat? | Keterangan |
|---|---|---|---|
| Nama / email / telepon | Tidak | Tidak | Tidak ada formulir pendaftaran |
| Lokasi | Tidak | Tidak | Izin lokasi tidak diminta |
| Audio (rekaman) | Tidak | Tidak | Sinyal mikrofon headset (bukan mikrofon ponsel) diproses real time, tidak disimpan |
| Aktivitas dalam aplikasi | Tidak | Tidak | Tidak ada SDK analitik |
| Riwayat penelusuran | Tidak | Tidak | Tidak ada peramban di dalam aplikasi |
| Info perangkat (model, versi Android) | Hanya lokal | Tidak | Ditulis di catatan galat lokal untuk diagnosis |
| ID perangkat / ID iklan | Tidak | Tidak | Tidak dibaca, tidak dikirim |
| Berkas dan media pengguna | Tidak | Tidak | Aplikasi tidak meminta izin penyimpanan |
| Kontak | Tidak | Tidak | Izin kontak tidak diminta |
| Preset dan pengaturan | Ya, lokal | Tidak | Tersimpan di penyimpanan privat aplikasi |

## 3. Diagnostik

Aplikasi menulis catatan galat dan jejak sesi ke penyimpanan privatnya sendiri (`filesDir`). Isinya: versi aplikasi, model dan merek ponsel, versi Android, ABI, stack trace, dan sampel memori berkala. Catatan ini **hanya** ditampilkan kepada pengguna melalui dialog di dalam aplikasi dan tidak dikirim otomatis.

## 4. Koneksi jaringan

| Tujuan | Kapan | Data |
|---|---|---|
| Membaca manifes pembaruan | saat aplikasi dibuka dan saat pengguna memeriksa manual | permintaan HTTP GET biasa |
| Mengunduh APK/paket | hanya setelah pengguna menekan tombol unduh | permintaan HTTP GET biasa |

## 5. Izin sistem dan alasannya

Lihat dokumen [Informasi Izin Aplikasi](permissions.md) untuk daftar lengkap sepuluh izin yang dideklarasikan beserta alasan teknisnya.

## 6. Retensi

Data lokal bertahan sampai pengguna menghapusnya (HAPUS SEMUA PRESET, hapus cache, atau hapus data aplikasi). Tidak ada retensi di sisi server karena tidak ada server.

## 7. Ringkasan untuk formulir Data Safety Play Console

- Apakah aplikasi mengumpulkan atau membagikan data pengguna wajib? **Tidak.**
- Apakah data dienkripsi saat transit? **Ya** - semua koneksi memakai HTTPS.
- Apakah pengguna dapat meminta penghapusan data? **Ya** - seluruhnya di perangkat, tanpa permintaan ke server.
- Apakah aplikasi ditujukan untuk anak-anak? **Tidak.**
