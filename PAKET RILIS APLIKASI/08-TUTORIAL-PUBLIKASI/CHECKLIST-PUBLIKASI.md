# Checklist Publikasi ALTOMAGIC 1.5.51

Cetak halaman ini dan centang setiap butir.

## A. Persiapan (sebelum membuka Play Console)

- [ ] Akun Google Play Developer aktif dan biaya pendaftaran sudah dibayar
- [ ] Verifikasi identitas selesai
- [ ] Email pengembang terverifikasi
- [ ] APK uji dipasang di satu ponsel dan berjalan (POWER menyala, meter bergerak)
- [ ] AAB 1.5.51 tersedia (`02-BUILD`)
- [ ] Ikon 512x512 siap
- [ ] Grafik fitur 1024x500 siap
- [ ] 8 tangkapan layar 1920x1080 siap
- [ ] Halaman kebijakan privasi sudah dipublikasikan (HTTPS)
- [ ] Teks listing disalin dari `07-PLAY-CONSOLE/store-listing.md`

## B. Membuat aplikasi

- [ ] Nama: ALTOMAGIC - Gitar Multi-FX
- [ ] Bahasa default: Indonesia
- [ ] Jenis: Aplikasi
- [ ] Harga: Gratis
- [ ] Email dan telepon diisi
- [ ] Pernyataan kepatuhan dicentang
- [ ] Tekan BUAT APLIKASI

## C. Listing toko

- [ ] Deskripsi singkat (<= 80 karakter)
- [ ] Deskripsi lengkap (<= 4000 karakter)
- [ ] Ikon 512x512 diunggah
- [ ] Grafik fitur diunggah
- [ ] 8 tangkapan layar diunggah dan berurutan
- [ ] Kategori: Musik & Audio
- [ ] Tag: 5 tag dipilih
- [ ] URL kebijakan privasi diisi
- [ ] Simpan

## D. Deklarasi kebijakan

- [ ] Keamanan data: tidak mengumpulkan, tidak membagikan, HTTPS, dapat menghapus
- [ ] Rating konten: semua jawaban "tidak ada", hasil 3+
- [ ] Sasaran pengguna: 18+, bukan untuk anak
- [ ] Akses aplikasi: semua fungsi tanpa batasan
- [ ] Iklan: tidak ada
- [ ] Tidak ada deklarasi berita/COVID/pemerintah/keuangan/kesehatan

## E. Rilis

- [ ] AAB diunggah di Pengujian internal
- [ ] Nama rilis: 1.5.51 (70)
- [ ] Catatan rilis diisi (bahasa Indonesia)
- [ ] Play App Signing diterima, kunci unggah baru dibuat
- [ ] Rilis diluncurkan
- [ ] Tautan uji dikirim ke penguji
- [ ] Pengujian tertutup dijalankan (bila diwajibkan)
- [ ] Ajukan akses produksi (bila diwajibkan)
- [ ] Rilis produksi dibuat dan dikirim untuk ditinjau

## F. Setelah tayang

- [ ] Halaman toko publik diperiksa
- [ ] Unduh dari Play Store dan uji di ponsel nyata
- [ ] Pantau crash dan ANR di Play Console
- [ ] Balas ulasan pertama
- [ ] Perbarui artikel `10-pengumuman-rilis.html` dan `08-riwayat-versi.html` di situs

## G. Yang tidak boleh terlewat

- [ ] Kunci unggah dicadangkan di dua tempat
- [ ] `keystore.properties` tidak pernah diunggah ke repositori publik
- [ ] Hash APK pada `version.json` dan `ota/manifest.json` sudah diperbarui
