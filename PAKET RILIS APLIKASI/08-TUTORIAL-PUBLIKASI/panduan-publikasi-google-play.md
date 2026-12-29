# Tutorial Publikasi ALTOMAGIC di Google Play Store

Panduan langkah demi langkah berbahasa Indonesia untuk aplikasi ALTOMAGIC 1.5.45 (versionCode 66).

## 1. Pendahuluan dan persiapan

Tutorial ini memandu Anda mempublikasikan ALTOMAGIC - prosesor gitar multi-efek untuk Android - ke Google Play Store, dari akun developer sampai aplikasi tayang dan pembaruan berikutnya. Semua nilai yang harus diketik (nama, deskripsi, ukuran aset) sudah disiapkan di paket rilis ini, sehingga pekerjaan Anda tinggal menyalin dan menekan tombol.

### Yang harus tersedia sebelum mulai

- Berkas AAB: `02-BUILD/ALTOMAGIC-1.5.45-release.aab` (7.064.003 byte).
- APK uji: `02-BUILD/ALTOMAGIC-1.5.45-release.apk` untuk memasang sendiri sebelum unggah.
- Ikon 512x512, grafik fitur 1024x500, dan 8 tangkapan layar 1920x1080 di folder `03-PLAY-STORE-ASSETS`.
- Teks listing di `07-PLAY-CONSOLE/store-listing.md`.
- Jawaban deklarasi di folder `07-PLAY-CONSOLE` (Keamanan data, Rating konten, Akses aplikasi).
- Halaman kebijakan privasi yang sudah dipublikasikan (folder `09-WEBSITE-BLOG/halaman`).
- Akun Google yang aktif dan emailnya dapat diverifikasi.
- Kartu pembayaran untuk biaya pendaftaran developer (sekali bayar).

### Fakta aplikasi yang akan ditanyakan Play Console

| Atribut | Nilai |
|---|---|
| Nama aplikasi | ALTOMAGIC - Gitar Multi-FX |
| Package name | `com.altomedia.altomagic` |
| Versi yang diunggah | 1.5.45 (versionCode 66) |
| targetSdk | 36 (Android 16) - syarat wajib Play untuk unggahan baru |
| minSdk | 26 (Android 8.0 Oreo) |
| Ukuran AAB | 7.064.003 byte |
| Ukuran APK | 8.282.146 byte |
| Kategori | Musik & Audio |
| Harga | Gratis, tanpa iklan, tanpa pembelian dalam aplikasi |
| Login | Tidak ada |
| Pengumpulan data | Tidak ada |

## 2. Membuat akun Google Play Developer

1. Buka `play.google.com/console/signup` dan masuk dengan akun Google yang akan menjadi pemilik aplikasi.
2. Pilih jenis akun: **perorangan** atau **organisasi**. Untuk ALTOMEDIA pilih organisasi bila nama badan usaha sudah ada di dokumen resmi.
3. Isi nama developer, alamat, dan nomor telepon. Nama developer inilah yang tampil di toko dan tidak dapat diubah setelah tayang.
4. Bayar biaya pendaftaran sekali bayar (25 USD) dengan kartu kredit atau debit.
5. Unggah dokumen verifikasi identitas (KTP/paspor) dan bukti alamat bila diminta. Verifikasi biasanya selesai dalam 1-3 hari kerja.
6. Tunggu email persetujuan. Setelah disetujui, Play Console dapat dibuka penuh.

### Kalau memilih akun organisasi

- Siapkan dokumen badan usaha (NIB/akta) dan nomor D-U-N-S bila diminta untuk verifikasi organisasi.
- Alamat email domain perusahaan lebih kuat daripada email gratis.
- Nama developer organisasi tidak dapat diganti setelah tayang, jadi tulis dengan benar sejak awal.

Akun perorangan baru wajib melewati pengujian tertutup dengan minimal 12 penguji selama 14 hari sebelum dapat mengajukan akses produksi. Akun organisasi umumnya tidak dikenai syarat itu, tetapi tetap disarankan menguji lebih dahulu.

## 3. Membuka Google Play Console

1. Buka `play.google.com/console` dan masuk dengan akun developer Anda.
2. Pada kunjungan pertama, Anda akan melihat halaman Semua aplikasi yang masih kosong.
3. Perhatikan menu kiri: Dasbor, Statistik, Ulasan, Rilis, Toko, Kebijakan, dan Pengguna. Seluruh pekerjaan publikasi ada di tiga menu: **Toko**, **Kebijakan**, dan **Rilis**.
4. Bila Anda bekerja dalam tim, tambahkan anggota melalui Pengguna dan izin dengan hak yang paling kecil yang cukup (misalnya hanya "Rilis" untuk yang mengunggah AAB).

![Gambar 2. Peta menu Play Console: Toko, Kebijakan, dan Rilis.](gambar/02-dasbor.png)

## 4. Membuat aplikasi baru

1. Di halaman Semua aplikasi, tekan **Buat aplikasi**.
2. Isi Nama aplikasi: `ALTOMAGIC - Gitar Multi-FX` (25 karakter, batas 30).
3. Pilih Bahasa default: Bahasa Indonesia (id-ID). Bahasa ini menjadi bahasa utama listing.
4. Pilih Jenis aplikasi: **Aplikasi** (bukan Game).
5. Pilih Gratis atau berbayar: **Gratis**. Keputusan ini permanen - aplikasi gratis tidak dapat diubah menjadi berbayar.
6. Isi Alamat email pengembang dan nomor telepon yang dapat dihubungi Google.
7. Centang pernyataan kepatuhan terhadap kebijakan Play, lalu tekan **Buat aplikasi**.

### Nilai yang harus diketik

| Kolom | Nilai |
|---|---|
| Nama aplikasi | ALTOMAGIC - Gitar Multi-FX |
| Bahasa default | Bahasa Indonesia (id-ID) |
| Jenis aplikasi | Aplikasi |
| Harga | Gratis |
| Email | email resmi ALTOMEDIA |

![Gambar 1. Formulir pembuatan aplikasi baru.](gambar/01-buat-aplikasi.png)

Nama aplikasi di sini akan tampil di toko dan di perangkat. Jangan memakai kata kunci bertumpuk ("ALTOMAGIC Gitar Efek Terbaik Gratis") karena melanggar kebijakan metadata.

## 5. Memahami dasbor dan tugas wajib

Setelah aplikasi dibuat, dasbor menampilkan daftar tugas yang harus selesai sebelum aplikasi dapat dikirim untuk ditinjau.

| Tugas | Menu | Status di paket ini |
|---|---|---|
| Listing toko | Toko > Listing utama | teks dan aset siap |
| Keamanan data | Kebijakan > Keamanan data | jawaban siap |
| Rating konten | Kebijakan > Rating konten | jawaban siap |
| Sasaran pengguna | Kebijakan > Sasaran pengguna | jawaban siap |
| Akses aplikasi | Kebijakan > Akses aplikasi | tanpa login |
| Iklan | Kebijakan > Iklan | tidak ada iklan |
| Negara dan harga | Toko > Pengaturan toko | gratis, seluruh dunia |
| Rilis pertama | Rilis > Pengujian internal | AAB siap diunggah |

Kerjakan dari atas ke bawah. Tanda hijau muncul ketika sebuah tugas selesai. Jangan mengunggah AAB lebih dahulu: bila listing dan kebijakan belum lengkap, rilis akan ditolak otomatis.

## 6. Mengatur package name dan version code

Package name ALTOMAGIC adalah `com.altomedia.altomagic`. Nilai ini sudah tertanam di dalam AAB dan tidak dapat diubah setelah aplikasi tayang. Play Console membacanya otomatis dari berkas AAB saat unggah pertama.

| Atribut | Nilai pada paket ini | Diatur di |
|---|---|---|
| Package name | `com.altomedia.altomagic` | `app/build.gradle.kts` (namespace + applicationId) |
| Version name | 1.5.45 | `app/build.gradle.kts` (versionName) |
| Version code | 65 | `app/build.gradle.kts` (versionCode) |
| Min SDK | 26 (Android 8.0 Oreo) | `build.gradle.kts` (minSdk) |
| Target SDK | 36 (Android 16) | `build.gradle.kts` (targetSdk) |
| Compile SDK | 36 | `build.gradle.kts` (compileSdk) |
| ABI | arm64-v8a, armeabi-v7a, x86_64 | `build.gradle.kts` (abiFilters) |
| Halaman native | 16 KB | `app/src/main/cpp/CMakeLists.txt` |

**Setiap unggahan berikutnya wajib menaikkan version code.** Play menolak AAB dengan version code yang sudah pernah dipakai. Naikkan `versionCode` satu angka dan `versionName` sesuai versi rilis.

**Target SDK 36 wajib.** Sejak aturan targetSdk berlaku, Play menolak unggahan baru yang menargetkan API di bawah 36. Versi 1.5.45 sudah memenuhinya (`aapt2 dump badging` mencetak `targetSdkVersion:'36'`), dan ketiga pustaka native sudah sejajar 16 KB sebagaimana disyaratkan Play untuk perangkat berpengalamat memori 16 KB.

## 7. Menyiapkan aset toko (ikon, grafik fitur, tangkapan layar)

| Aset | Ukuran | Berkas di paket |
|---|---|---|
| Ikon aplikasi | 512x512 PNG, tanpa alfa | `03-PLAY-STORE-ASSETS/play-store-icon-512.png` |
| Grafik fitur | 1024x500 PNG | `03-PLAY-STORE-ASSETS/play-store-feature-graphic-1024x500.png` |
| Tangkapan layar ponsel | 1920x1080 PNG, 2-8 berkas | `03-PLAY-STORE-ASSETS/tangkapan-layar-*.png` |
| Ikon adaptif Android | 108-432 px | sudah di dalam APK/AAB |

Aturan yang mudah membuat penolakan:

- Tangkapan layar harus berisi tampilan aplikasi yang sebenarnya, bukan gambar stok atau mockup perangkat.
- Jangan menambahkan teks promo besar, logo toko lain, atau bingkai ponsel pada tangkapan layar.
- Ikon 512 tidak boleh transparan dan tidak boleh mengandung lencana toko.

![Gambar 3. Listing toko: nama, deskripsi, dan aset.](gambar/03-listing-toko.png)

## 8. Mengisi deskripsi aplikasi

Buka **Toko > Listing utama** dan isi empat kolom. Teks lengkap ada di `07-PLAY-CONSOLE/store-listing.md`; di bawah ini ringkasannya.

| Kolom | Isi | Panjang |
|---|---|---|
| Nama aplikasi | ALTOMAGIC - Gitar Multi-FX | 25 dari 30 karakter |
| Deskripsi singkat | Prosesor gitar multi-efek 27 pedal untuk colokan headset 3,5 mm. | 70 dari 80 karakter |
| Deskripsi lengkap | penjelasan fitur, pedal, preset, cara pakai, dan batasan | sekitar 2.300 dari 4.000 karakter |
| Yang baru di versi ini | ringkasan 1.5.45 untuk pengguna | 322 dari 500 karakter |

Larangan yang sering dilanggar: menumpuk kata kunci, menulis "terbaik di dunia", menyebut merek lain, dan menjanjikan sesuatu yang tidak ada di aplikasi.

## 9. Memasang Privacy Policy

1. Publikasikan `09-WEBSITE-BLOG/halaman/kebijakan-privasi.html` di domain ALTOMEDIA, misalnya `https://altomedia.example.id/kebijakan-privasi.html`.
2. Pastikan halaman dapat dibuka tanpa login dan tanpa JavaScript berat.
3. Salin URL tersebut ke **Toko > Listing utama > Kebijakan privasi** dan ke **Kebijakan > Keamanan data**.
4. Isi halaman harus cocok dengan jawaban Keamanan data: ALTOMAGIC tidak mengumpulkan data pribadi, tidak memakai iklan, dan tidak mengirim rekaman audio ke mana pun.

Alamat URL kebijakan privasi juga wajib dicantumkan di dalam aplikasi (menu SETING > Tentang aplikasi). Versi 1.5.45 sudah memuat tautan tersebut.

## 10. Mengisi Data Safety

Buka **Kebijakan > Keamanan data**. Jawaban lengkap ada di `07-PLAY-CONSOLE/data-safety.md`.

| Pertanyaan | Jawaban |
|---|---|
| Mengumpulkan atau membagikan data pengguna? | **Tidak** |
| Data dienkripsi saat transit? | Ya (seluruh koneksi HTTPS) |
| Pengguna dapat meminta penghapusan data? | Ya (hapus data aplikasi di perangkat) |
| Data dijual ke pihak ketiga? | Tidak |
| Data dipakai untuk iklan? | Tidak |
| Mengikuti kebijakan keluarga Play? | Tidak |

Karena jawaban pertama adalah Tidak, Play Console tidak meminta rincian jenis data. Yang tetap harus dijelaskan adalah izin mikrofon: Play menanyakan "apakah aplikasi merekam audio" - jawab ya, dan jelaskan bahwa audio hanya diproses di perangkat, tidak dikirim dan tidak disimpan.

![Gambar 4. Formulir keamanan data.](gambar/04-data-safety.png)

## 11. Mengisi Content Rating

Buka **Kebijakan > Rating konten** dan pilih kategori **Utilitas, produktivitas, komunikasi, atau lainnya**, sub-kategori **Musik dan audio**. Jawaban lengkap ada di `07-PLAY-CONSOLE/content-rating.md`.

- Kekerasan, seksualitas, bahasa kasar, narkoba, dan judi: tidak ada.
- Pembelian dalam aplikasi: tidak ada.
- Iklan: tidak ada.
- Fitur yang membagikan lokasi atau data pengguna: tidak ada.

Kuesioner selesai dalam beberapa menit dan rating muncul seketika (IARC). Simpan tangkapan hasilnya di folder bukti publikasi.

![Gambar 5. Kuesioner rating konten.](gambar/05-rating-konten.png)

## 12. Mengisi Target Audience

- **Kelompok usia sasaran:** 18 tahun ke atas. ALTOMAGIC adalah alat musik untuk pemain gitar, bukan aplikasi anak.
- **Bukan aplikasi untuk anak:** jangan centang kategori "Dirancang untuk keluarga".
- Bila diminta alasan, tulis: "Aplikasi pemroses audio untuk musisi dewasa; tidak ada konten yang ditujukan untuk anak-anak."

Memilih kelompok usia yang salah memaksa Anda memenuhi kebijakan Families dan menambah syarat verifikasi yang tidak perlu.

## 13. Mengatur App Access

- Pilih **Semua fungsionalitas tersedia tanpa pembatasan**.
- Tidak ada akun, langganan, atau kode akses di ALTOMAGIC.
- Bila muncul pertanyaan "apakah aplikasi memerlukan login", jawab Tidak.

Tanpa jawaban ini peninjau tidak dapat membuka aplikasi dan rilis akan ditolak dengan alasan "akses terbatas".

## 14. Mengunggah berkas AAB

1. Buka **Rilis > Pengujian internal > Buat rilis baru**.
2. Buka **Play App Signing** lebih dahulu bila belum (lihat bab 15).
3. Tekan **Unggah**, pilih `02-BUILD/ALTOMAGIC-1.5.45-release.aab`, tunggu proses selesai.
4. Periksa nama rilis yang diusulkan Play: `1.5.45 (65)`.
5. Isi catatan rilis dengan teks "Yang baru di versi ini" (maksimal 500 karakter).
6. Tekan **Berikutnya**, periksa galat, lalu **Simpan dan tinjau rilis**, kemudian **Mulai peluncuran**.

Play memeriksa AAB saat unggah: version code, target SDK, dan kesesuaian package name. Bila ada galat, pesannya muncul di halaman rilis dan AAB tidak tersimpan.

![Gambar 6. Unggah AAB pada jalur pengujian.](gambar/06-tracks-pengujian.png)

## 15. Mengatur Play App Signing

1. Pada unggahan pertama, Play menawarkan **Play App Signing**. Terima.
2. Kunci yang Anda pakai membangun APK/AAB menjadi **upload key**; kunci penandatanganan aplikasi dipegang Google.
3. Simpan `ALTOMEDIA/ALTOMAGIC-keystore.jks` dan `keystore.properties` di tempat aman. Kunci ini sudah pernah ikut di repositori publik, jadi **sebaiknya buat upload key baru** sebelum unggahan pertama dan pakai kunci baru itu untuk semua build berikutnya.
4. Bila upload key hilang, ajukan reset upload key melalui Play Console; prosesnya butuh beberapa hari.

Google Play Protect dapat menandatangani ulang APK yang diunduh pengguna. Karena itu APK dari Play dan APK dari situs ALTOMEDIA bisa memiliki sidik jari berbeda meskipun isinya sama - ini normal.

![Gambar 7. Play App Signing.](gambar/07-app-signing.png)

## 16. Membuat Internal Testing

1. Buka **Rilis > Pengujian internal > Penguji**.
2. Buat daftar penguji dengan alamat email Google (maksimal 100).
3. Salin tautan opt-in yang diberikan Play dan kirimkan ke penguji.
4. Penguji membuka tautan, menerima undangan, lalu memasang ALTOMAGIC dari Play.
5. Bagian ini juga tempat memasang APK hasil Play untuk memeriksa tanda tangan dan ukuran unduhan sebenarnya.

Gunakan pengujian internal untuk memastikan aplikasi benar-benar berbunyi di ponsel nyata sebelum menjangkau penguji luar.

## 17. Membuat Closed Testing

1. Buka **Rilis > Pengujian tertutup > Buat jalur** (misalnya "Alpha").
2. Unggah AAB yang sama, tambahkan minimal 12 penguji.
3. Minta mereka memakai aplikasi minimal 14 hari bila akun Anda akun perorangan baru - syarat akses produksi.
4. Kumpulkan umpan balik di **Ulasan > Umpan balik pengujian tertutup**.

Catat keluhan berulang; perbaiki sebelum produksi. Untuk ALTOMAGIC, uji khususnya: colokan TRRS, adaptor USB-C, latensi, dan perilaku saat layar mati.

## 18. Mengajukan akses Production

1. Buka **Dasbor** dan tekan **Ajukan akses produksi** (muncul setelah syarat pengujian tertutup terpenuhi).
2. Jawab pertanyaan tentang cara Anda menguji, siapa penguji, dan bagaimana umpan balik ditindaklanjuti. Jawab dengan fakta: jumlah penguji, perangkat yang dipakai, dan daftar perbaikan yang sudah dilakukan.
3. Lampirkan tautan video singkat (30-60 detik) yang menunjukkan aplikasi berjalan bila diminta.
4. Tunggu keputusan; biasanya beberapa hari kerja.

Jawaban generik ("sudah diuji dengan baik") adalah alasan penolakan yang paling sering.

## 19. Mengirim aplikasi untuk ditinjau

1. Buka **Rilis > Produksi > Buat rilis baru** dan unggah AAB yang sama (atau rilis yang lebih baru).
2. Isi catatan rilis, lalu tekan **Tinjau rilis**.
3. Periksa ringkasan: semua tugas wajib hijau, tidak ada galat, negara tersedia.
4. Tekan **Mulai peluncuran ke produksi**.
5. Status berubah menjadi "Dalam peninjauan". Peninjauan pertama biasanya 1-7 hari.

Jangan mengubah listing atau mengunggah rilis baru selama peninjauan berlangsung; itu mengembalikan antrean ke awal.

## 20. Mengatasi penolakan dan masalah kebijakan

| Pesan penolakan | Penyebab umum | Perbaikan |
|---|---|---|
| Metadata policy | kata kunci bertumpuk, klaim berlebihan, merek lain disebut | tulis ulang deskripsi dengan bahasa biasa |
| Data safety | jawaban tidak cocok dengan izin nyata | cocokkan dengan izin di APK (9 izin) |
| Permissions policy | izin yang tidak perlu | ALTOMAGIC hanya memakai RECORD_AUDIO dan izin pendukung |
| Target API level | targetSdk terlalu rendah | versi 1.5.45 sudah targetSdk 36 |
| App access | peninjau tidak bisa masuk | pilih "tersedia tanpa pembatasan" |
| Broken functionality | aplikasi menutup saat dibuka peninjau | uji APK rilis di perangkat bersih |

Setelah memperbaiki, unggah rilis dengan version code baru dan ajukan lagi. Jangan mengirim ulang berkas yang sama.

## 21. Menerbitkan aplikasi

1. Setelah disetujui, tekan **Terbitkan** (atau atur peluncuran bertahap).
2. Peluncuran bertahap: mulai 5-10 % pengguna, pantau Vitals 24 jam, lalu naikkan.
3. Negara: seluruh dunia kecuali yang tidak Anda layani. ALTOMAGIC tidak butuh pengecualian.
4. Aplikasi tampil di Play Store dalam beberapa jam setelah status "Tersedia".

![Gambar 8. Ringkasan peluncuran.](gambar/08-peluncuran.png)

## 22. Memeriksa aplikasi setelah tayang

- **Vitals**: pantau crash rate dan ANR. Target: crash rate di bawah 1 %.
- **Ulasan**: balas ulasan yang menyebut masalah suara atau colokan; itu masukan paling berharga.
- **Statistik**: lihat pertumbuhan pemasangan dan retensi.
- **Play Console > Kotak masuk**: periksa peringatan kebijakan dan laporan pengguna.
- Pasang versi dari Play di ponsel sendiri untuk memastikan tidak ada perbedaan dengan APK uji.

## 23. Mengunggah pembaruan aplikasi

1. Naikkan `versionCode` (dan `versionName`) di `app/build.gradle.kts`.
2. Build ulang: `./gradlew :app:bundleRelease`.
3. Perbarui `ALTOMEDIA/version.json` dan `ota/manifest.json` dengan versi, ukuran, dan SHA-256 baru - itu yang dibaca fitur pembaruan di dalam aplikasi.
4. Unggah AAB baru ke **Produksi > Buat rilis baru**, isi catatan rilis, lalu luncurkan bertahap.
5. Setelah tayang, periksa Vitals 24 jam sebelum menaikkan cakupan ke 100 %.

Contoh nyata: versi 1.5.45 terbit justru karena Play menaikkan syarat targetSdk ke 36. Perubahan yang terlihat pengguna sedikit (layar penuh, animasi tombol kembali, tata letak potret di tablet), tetapi tanpa versi ini Play menolak unggahan.

## 24. Daftar periksa akhir

- [ ] Akun developer terverifikasi dan biaya pendaftaran lunas.
- [ ] Aplikasi dibuat dengan nama, bahasa, dan jenis yang benar.
- [ ] Listing utama lengkap: nama, deskripsi singkat, deskripsi lengkap, catatan rilis.
- [ ] Ikon 512, grafik fitur 1024x500, dan 8 tangkapan layar 1920x1080 terpasang.
- [ ] Kebijakan privasi dipublikasikan dan URL-nya diisi.
- [ ] Keamanan data, rating konten, sasaran pengguna, dan akses aplikasi hijau.
- [ ] AAB 1.5.45 (65) terunggah, targetSdk 36, tanpa galat.
- [ ] Play App Signing aktif dan upload key disimpan di tempat aman.
- [ ] Pengujian internal dan tertutup dijalankan minimal 14 hari (akun perorangan).
- [ ] Akses produksi disetujui.
- [ ] Peluncuran bertahap dijalankan dan Vitals dipantau.
- [ ] Manifes pembaruan (`version.json`, `ota/manifest.json`) cocok dengan AAB yang tayang.
