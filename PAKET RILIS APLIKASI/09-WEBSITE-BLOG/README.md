# Website dan Blog - Isi Folder

Folder ini berisi sepuluh artikel ALTOMAGIC dalam **teks biasa (`.txt`)**. Tidak ada versi
HTML di sini: artikel ditulis supaya bisa langsung disalin ke Blogger, WordPress, Medium,
atau editor mana pun, lalu dirapikan di editor itu.

## Berkas

| Lokasi | Isi |
|---|---|
| `artikel/*.txt` | **artikel siap copas ke blog**: judul, ringkasan meta, isi, tabel, tanda sisipkan gambar |
| `aset/` | gambar artikel (1200x630), ikon, gambar OG, dan tangkapan layar panel |
| `seo/meta-seo.md` | judul, deskripsi, dan kata kunci per halaman |
| `seo/alt-text.md` | teks alternatif setiap gambar |
| `seo/sitemap.xml`, `seo/robots.txt`, `seo/schema-org.json` | berkas SEO siap unggah |

## Cara memakai artikel `.txt`

1. Buka berkas `.txt`, salin seluruh isinya.
2. Tempel ke editor blog. Editor akan membuat paragraf biasa; baris pendek tanpa titik
   akhir adalah subjudul - beri gaya Heading 2 bila perlu.
3. Tabel tampil sebagai baris `kolom | kolom`. Di Blogger/WordPress, pilih teks itu lalu
   ubah menjadi tabel, atau biarkan sebagai teks bila tema tidak mendukung tabel.
4. Cari tanda `[SISIPKAN GAMBAR: aset/xx.png - keterangan]` dan unggah berkas gambar dari
   `aset/` pada posisi tersebut. Nama berkas di dalam tanda sama dengan nama di `aset/`,
   jadi tidak perlu menebak.
5. Ganti baris "Ringkasan untuk kolom deskripsi/meta:" menjadi kolom *deskripsi*/meta
   blog, bukan bagian isi.

## Daftar artikel

| Berkas | Judul |
|---|---|
| `01-mengenal-altomagic` | Mengenal ALTOMAGIC: Prosesor Gitar Multi-Efek 27 Pedal di Ponsel Android |
| `02-latar-belakang` | Kenapa Kami Membangun ALTOMAGIC: Latar Belakang dan Tujuan |
| `03-fitur-dan-keunggulan` | Fitur dan Keunggulan ALTOMAGIC |
| `04-cara-menggunakan` | Cara Menggunakan ALTOMAGIC dari Nol sampai Siap Manggung |
| `05-tutorial-instalasi` | Tutorial Instalasi ALTOMAGIC (APK dan Google Play) |
| `06-panduan-setiap-pedal` | Panduan Setiap Pedal ALTOMAGIC: dari COMP sampai DELAY |
| `07-faq` | FAQ ALTOMAGIC: Pertanyaan yang Sering Diajukan |
| `08-riwayat-versi` | Riwayat Versi dan Pembaruan ALTOMAGIC |
| `09-troubleshooting` | Troubleshooting ALTOMAGIC: Suara Krek, Latensi, dan Izin Mikrofon |
| `10-pengumuman-rilis` | Pengumuman Resmi: ALTOMAGIC 1.5.55 Dirilis |

## Catatan

- Berkas `.txt` adalah sumbernya. Sunting langsung berkas `.txt`; tidak ada tahap render.
- Angka di artikel mengikuti aplikasi 1.5.51 (version code 76, targetSdk 36).
- Alamat `https://kdsmedia.github.io/ALTOMAGIC/...` yang disebut di sebagian artikel adalah
  contoh; ganti dengan domain Anda saat situs dipublikasikan.
