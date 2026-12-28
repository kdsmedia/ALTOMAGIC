
# Informasi Keamanan dan Perlindungan Data

Dokumen ini menjelaskan kendali keamanan yang benar-benar diterapkan pada ALTOMAGIC 1.5.43.

## 1. Prinsip desain

- **Minimal data**: aplikasi tidak meminta identitas dan tidak menyimpan data pribadi.
- **Minimal izin**: hanya izin yang dipakai yang dideklarasikan.
- **Minimal jaringan**: hanya pemeriksaan pembaruan dan unduhan yang diminta pengguna.
- **Tanpa server**: tidak ada basis data pusat yang bisa bocor.

## 2. Keamanan komunikasi

- Semua koneksi memakai **HTTPS**.
- Manifes pembaruan hanya diterima dari host yang ada di daftar putih aplikasi (`OtaManifest.ALLOWED_HOSTS`): `raw.githubusercontent.com`, `api.github.com`, `github.com`, `cdn.jsdelivr.net`. Alamat di luar daftar diabaikan.
- Berkas pembaruan diverifikasi **SHA-256** terhadap nilai pada manifes sebelum dipasang. Bila hash tidak cocok, unduhan ditolak.
- Sebelum pemasangan, berkas diperiksa sebagai paket Android yang sah: harus mengandung `AndroidManifest.xml` dan `classes.dex` serta memiliki nama paket yang sama.
- Unduhan tidak pernah membuka peramban; pemasangan selalu melalui `FileProvider` dengan jalur yang dibatasi (`res/xml/updates_paths.xml`).

## 3. Keamanan data lokal

- Semua data aplikasi berada di penyimpanan privat aplikasi (`/data/data/com.altomedia.altomagic`), yang tidak dapat dibaca aplikasi lain pada perangkat yang tidak di-root.
- Tidak ada data sensitif (kata sandi, token, kunci) yang disimpan oleh aplikasi.
- Aplikasi tidak menulis ke penyimpanan bersama, sehingga tidak ada berkas yang bisa dibaca aplikasi lain.

## 4. Keamanan pemrosesan audio

- Semua pemrosesan berjalan di proses aplikasi, tanpa mengirim audio ke luar.
- Buffer audio berukuran tetap dan tidak dialokasikan ulang saat callback berjalan, untuk mencegah akses memori yang tidak sah.
- Setiap masukan jalur umpan balik dibatasi (clamp) dan status rekursif dibersihkan dari nilai denormal, sehingga tidak ada osilasi tak terbatas.

## 5. Penandatanganan aplikasi

- APK rilis ditandatangani dengan kunci ALTOMEDIA (`CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID`).
- Kunci dan kata sandinya **tidak** disertakan dalam paket rilis publik ini; lihat dokumen signing di folder `02-BUILD` untuk prosedur pengelolaannya.
- Untuk distribusi Play Store, Play App Signing dapat dipakai sehingga kunci penandatanganan akhir dipegang Google.

## 6. Pelaporan kerentanan

Bila Anda menemukan celah keamanan, laporkan secara privat melalui https://github.com/kdsmedia/ALTOMAGIC/issues dengan judul "SECURITY". Kami akan menanggapi dan, bila perlu, menerbitkan perbaikan pada rilis berikutnya. Mohon jangan mempublikasikan detail celah sebelum perbaikan tersedia.

## 7. Kepatuhan

- **UU No. 27 Tahun 2022** tentang Pelindungan Data Pribadi: karena tidak ada data pribadi yang dikumpulkan, kewajiban pengendali data tidak timbul; prinsip minimalisasi tetap diterapkan.
- **Kebijakan Google Play**: deklarasi Data Safety pada Play Console mengikuti isi dokumen ini.
- **Izin sensitif**: mikrofon dan pemasangan paket dijelaskan pada dokumen izin dan pada deskripsi toko.
