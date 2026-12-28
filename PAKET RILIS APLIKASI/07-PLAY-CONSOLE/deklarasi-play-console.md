
# Deklarasi Play Console

Dokumen ini berisi jawaban untuk setiap deklarasi yang diminta Play Console, sesuai keadaan aplikasi yang sebenarnya.

## 1. App access (akses aplikasi)

**Pertanyaan:** apakah ada bagian aplikasi yang memerlukan login atau akses khusus?

**Jawaban: Tidak. Semua fungsi tersedia tanpa login.**

Petunjuk untuk peninjau:

1. Pasang aplikasi, buka, dan tunggu layar splash selesai.
2. Tekan tombol POWER bulat di kanan atas panel. Aplikasi akan meminta izin mikrofon; izin boleh ditolak karena efek tetap dapat dijelajahi.
3. Panel utama tampil: 20 tombol pedal di bawah, layar tengah, dan kolom tombol kiri-kanan.
4. Ketuk salah satu pedal untuk menyalakannya; tekan lama untuk membuka konsolnya.

Tidak ada akun uji, tidak ada kode akses, tidak ada langganan.

## 2. Ads declaration (deklarasi iklan)

**Pertanyaan:** apakah aplikasi mengandung iklan?

**Jawaban: Tidak.** Aplikasi tidak memuat SDK iklan apa pun (tidak ada AdMob, Unity Ads, Meta Audience Network, atau sejenisnya) dan tidak menampilkan iklan dalam bentuk apa pun.

## 3. Content rating (rating konten)

Kuesioner IARC dijawab lengkap pada dokumen `content-rating.md`. Ringkasan: tidak ada kekerasan, konten seksual, bahasa kasar, narkoba, perjudian, interaksi pengguna, berbagi lokasi, maupun pembelian dalam aplikasi. Perkiraan rating: **3+ / semua umur**.

## 4. Target audience (sasaran pengguna)

| Pertanyaan | Jawaban |
|---|---|
| Kelompok usia sasaran | 18 tahun ke atas (dewasa muda dan dewasa) |
| Apakah aplikasi menarik untuk anak-anak? | Tidak |
| Apakah aplikasi dirancang untuk anak? | Tidak |
| Apakah aplikasi termasuk kategori "Dirancang untuk Keluarga"? | Tidak |

Alasan: aplikasi adalah alat musik profesional dengan istilah teknis audio (dB, ms, Hz) dan pengaturan perangkat keras; tidak ada konten yang tidak pantas, tetapi juga tidak ada desain untuk anak.

## 5. Data safety (keamanan data)

Ringkasan: **aplikasi tidak mengumpulkan dan tidak membagikan data pengguna**. Rincian per pertanyaan ada di `data-safety.md`.

## 6. News app, COVID-19, pemerintah, keuangan, kesehatan

| Deklarasi | Jawaban |
|---|---|
| Aplikasi berita | Tidak |
| Aplikasi pelacakan kontak COVID-19 | Tidak |
| Aplikasi pemerintah | Tidak |
| Fitur keuangan (pinjaman, kripto, investasi) | Tidak |
| Fitur kesehatan (medis, kebugaran terpandu) | Tidak |

## 7. Permissions declaration

| Izin | Perlu formulir khusus? | Jawaban |
|---|---|---|
| `RECORD_AUDIO` | Tidak (bukan izin "sensitif khusus Play") | dijelaskan di deskripsi dan kebijakan privasi |
| `REQUEST_INSTALL_PACKAGES` | Ya, bila diminta | "Aplikasi memasang pembaruannya sendiri yang diunduh dari kanal resmi ALTOMAGIC, dengan verifikasi hash dan persetujuan pengguna." |
| `QUERY_ALL_PACKAGES` | Tidak dipakai | - |
| SMS / Call log | Tidak dipakai | - |
| Lokasi latar belakang | Tidak dipakai | - |

## 8. App category dan tags

- Kategori: **Musik & Audio**
- Tag: Alat musik, Gitar, Efek suara, Perekam, Musik

## 9. App pricing

**Gratis.** Tidak ada pembelian dalam aplikasi, tidak ada langganan, tidak ada iklan berbayar.

## 10. Countries and distribution

- Distribusi: seluruh dunia, atau pilih Indonesia + Asia Tenggara bila ingin bertahap.
- Perangkat: ponsel dan tablet Android (aplikasi lanskap).
- Ketersediaan: semua operator, Wi-Fi dan seluler.
- Program khusus: tidak mengikuti Google Play Games atau program anak.

## 11. Store settings

| Kolom | Nilai |
|---|---|
| Jenis aplikasi | Aplikasi |
| Kategori | Musik & Audio |
| Tag | 5 tag di atas |
| Email kontak | email resmi ALTOMEDIA |
| Situs web | https://kdsmedia.github.io/ALTOMAGIC/ |
| Kebijakan privasi | https://kdsmedia.github.io/ALTOMAGIC/privacy-policy.html |

## 12. Formulir yang perlu diisi pemilik

Satu-satunya kolom yang tidak dapat diisi otomatis dari paket ini adalah **alamat email pengembang** dan **nomor telepon/alamat publikasi**, karena Google memverifikasi keduanya milik pemilik akun. Semua kolom lain sudah punya nilai siap tempel di dokumen ini.
