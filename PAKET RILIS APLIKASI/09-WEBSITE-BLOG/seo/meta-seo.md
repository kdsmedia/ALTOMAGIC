# SEO - Meta, Kata Kunci, dan Struktur

Dokumen ini memuat metadata setiap halaman situs ALTOMAGIC. Semua nilai sudah tertanam di dalam berkas HTML masing-masing (title, meta description, canonical, Open Graph, Twitter Card, dan JSON-LD).

## 1. Halaman utama

| Item | Nilai |
|---|---|
| URL | https://kdsmedia.github.io/ALTOMAGIC/ |
| Slug | `/` (index.html) |
| SEO title | ALTOMAGIC - Prosesor Gitar Multi-FX untuk Android (54 karakter) |
| Meta description | ALTOMAGIC: prosesor gitar 27 pedal di Android. 13 patch amplifier terkalibrasi, tuner, spektrum, OTA. Tanpa iklan, tanpa akun, tanpa server. (135 karakter) |
| Focus keyword | altomagic |
| Related keywords | prosesor gitar android, aplikasi efek gitar, multi efek gitar, gitar multi fx android |
| H1 | ALTOMAGIC - Prosesor Gitar Multi-FX untuk Android |
| Schema | SoftwareApplication + Organization + WebSite + FAQPage + BreadcrumbList |

## 2. Artikel

| Slug | SEO title | Focus keyword | Related keywords |
|---|---|---|---|
| `artikel/01-mengenal-altomagic.html` | Mengenal ALTOMAGIC: Prosesor Gitar Multi-Efek 27 Pedal di Ponsel Android | prosesor gitar android | prosesor gitar android, aplikasi efek gitar, multi efek gitar android, efek gitar ponsel |
| `artikel/02-latar-belakang.html` | Kenapa Kami Membangun ALTOMAGIC: Latar Belakang dan Tujuan | latar belakang altomagic | latar belakang altomagic, pengembangan aplikasi audio, prosesor gitar offline |
| `artikel/03-fitur-dan-keunggulan.html` | Fitur dan Keunggulan ALTOMAGIC | fitur altomagic | fitur altomagic, keunggulan aplikasi efek gitar, 27 pedal, preset gitar android |
| `artikel/04-cara-menggunakan.html` | Cara Menggunakan ALTOMAGIC dari Nol sampai Siap Manggung | cara menggunakan altomagic | cara menggunakan altomagic, panduan efek gitar android, menyimpan preset gitar, setting noise gate |
| `artikel/05-tutorial-instalasi.html` | Tutorial Instalasi ALTOMAGIC (APK dan Google Play) | cara install altomagic | cara install altomagic, download altomagic apk, pasang aplikasi efek gitar android, verifikasi sha256 apk |
| `artikel/06-panduan-setiap-pedal.html` | Panduan Setiap Pedal ALTOMAGIC: dari COMP sampai DELAY | panduan pedal altomagic | panduan pedal altomagic, setting compressor gitar, parameter delay reverb, efek gitar android |
| `artikel/07-faq.html` | FAQ ALTOMAGIC: Pertanyaan yang Sering Diajukan | faq altomagic | faq altomagic, pertanyaan aplikasi efek gitar, altomagic gratis, izin mikrofon aplikasi gitar |
| `artikel/08-riwayat-versi.html` | Riwayat Versi dan Pembaruan ALTOMAGIC | riwayat versi altomagic | riwayat versi altomagic, changelog aplikasi gitar, update altomagic, version code |
| `artikel/09-troubleshooting.html` | Troubleshooting ALTOMAGIC: Suara Krek, Latensi, dan Izin Mikrofon | altomagic tidak ada suara | altomagic tidak ada suara, suara krek aplikasi gitar, latensi audio android, troubleshooting altomagic |
| `artikel/10-pengumuman-rilis.html` | Pengumuman Resmi: ALTOMAGIC 1.5.52 Dirilis | altomagic 1.5.51 | altomagic 1.5.51, rilis aplikasi gitar, pembaruan altomagic, catatan rilis |

## 3. Halaman informasi

| Slug | SEO title | Kata kunci |
|---|---|---|
| `halaman/privacy-policy.html` | Kebijakan Privasi ALTOMAGIC | privacy policy altomagic |
| `halaman/terms.html` | Syarat dan Ketentuan ALTOMAGIC | terms altomagic |
| `halaman/disclaimer.html` | Disclaimer ALTOMAGIC | disclaimer altomagic |
| `halaman/permissions.html` | Informasi Izin Aplikasi | permissions altomagic |
| `halaman/security.html` | Informasi Keamanan dan Perlindungan Data | security altomagic |
| `halaman/data-collection-disclosure.html` | Pengungkapan Pengumpulan Data | data collection disclosure altomagic |
| `halaman/data-deletion-policy.html` | Kebijakan Penghapusan Data | data deletion policy altomagic |
| `halaman/cookie-policy.html` | Kebijakan Cookie | cookie policy altomagic |
| `halaman/copyright.html` | Pemberitahuan Hak Cipta ALTOMAGIC | copyright altomagic |
| `halaman/about.html` | Tentang ALTOMAGIC | about altomagic |
| `halaman/contact.html` | Hubungi ALTOMEDIA | contact altomagic |
| `halaman/faq.html` | FAQ Singkat ALTOMAGIC | faq altomagic |

## 4. Struktur heading

Setiap artikel memakai satu H1 (judul) dan beberapa H2 untuk bagian besar. H3 dipakai hanya di dalam H2 untuk rincian. Daftar isi otomatis dibuat dari H2 sehingga pembaca dan mesin pencari mendapat gambaran struktur.

## 5. Internal linking

| Halaman asal | Tautan keluar |
|---|---|
| index.html | 10 artikel, 11 halaman informasi |
| 01-mengenal | 04-cara-menggunakan, 06-panduan-setiap-pedal, 05-tutorial-instalasi |
| 02-latar-belakang | 03-fitur, 08-riwayat-versi |
| 03-fitur | 04-cara-menggunakan, halaman/permissions |
| 04-cara-menggunakan | 06-panduan, 09-troubleshooting, 07-faq |
| 05-instalasi | 09-troubleshooting, halaman/data-deletion-policy |
| 06-panduan | 04-cara-menggunakan, 09-troubleshooting |
| 07-faq | 01, 09, halaman/privacy-policy, halaman/data-deletion-policy, halaman/copyright |
| 08-riwayat-versi | 10-pengumuman-rilis |
| 09-troubleshooting | halaman/contact |
| 10-pengumuman | 08-riwayat-versi, 06-panduan, 09-troubleshooting, halaman/privacy-policy |
| halaman/* | privacy-policy, terms, disclaimer, copyright, about, contact |

## 6. Aturan yang dipatuhi

- Tidak ada keyword stuffing: setiap kata kunci muncul wajar di judul, satu H2, dan isi.
- Tidak ada klaim peringkat ("nomor 1", "terbaik di dunia").
- Setiap halaman punya canonical sendiri.
- Setiap gambar punya alt text deskriptif (lihat `alt-text.md`).
- Sitemap dan robots.txt disediakan.
- Judul ≤ 60 karakter, deskripsi 120-155 karakter.
