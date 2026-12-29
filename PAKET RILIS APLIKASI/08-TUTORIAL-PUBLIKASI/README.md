# Tutorial Publikasi - Isi Folder

Folder ini berisi panduan publikasi ALTOMAGIC ke Google Play Store dalam bahasa Indonesia.

## Cara memperbarui tutorial

Tutorial ditulis sebagai Markdown, jadi angka versi dan ukuran cukup diubah di satu tempat:

```
# dari akar proyek ALTOMAGIC
python3 tools/docrender.py 08-TUTORIAL-PUBLIKASI/panduan-publikasi-google-play.md \
  --subtitle "Panduan langkah demi langkah berbahasa Indonesia untuk aplikasi ALTOMAGIC 1.5.46 (versionCode 67)" \
  --cover --pdf
```

## Berkas

| Berkas | Isi |
|---|---|
| `panduan-publikasi-google-play.pdf` | Tutorial lengkap 13 halaman, 24 bab, dengan 8 gambar berlabel |
| `panduan-publikasi-google-play.md` | sumber Markdown tutorial (ubah di sini, lalu render ulang) |
| `CHECKLIST-PUBLIKASI.md` | daftar periksa satu halaman, dapat dicetak |
| `gambar/01-buat-aplikasi.png` | formulir pembuatan aplikasi baru |
| `gambar/02-dasbor.png` | peta menu Play Console |
| `gambar/03-listing-toko.png` | listing toko: nama, deskripsi, aset |
| `gambar/04-data-safety.png` | formulir keamanan data |
| `gambar/05-rating-konten.png` | kuesioner rating konten |
| `gambar/06-tracks-pengujian.png` | unggah AAB pada jalur pengujian |
| `gambar/07-app-signing.png` | Play App Signing |
| `gambar/08-peluncuran.png` | ringkasan peluncuran |

Gambar adalah diagram berlabel yang meniru tata letak Play Console, bukan tangkapan layar resmi Google. Tujuannya menunjuk kolom yang harus diisi; tampilan Play Console dapat berubah.

## Cara memakai

1. Baca PDF dari awal sampai akhir sekali tanpa mengisi apa pun.
2. Buka Play Console di samping PDF.
3. Ikuti bab 1-13 untuk menyiapkan aplikasi, lalu bab 14-21 untuk merilis.
4. Simpan `CHECKLIST-PUBLIKASI.md` di dekat Anda saat mengerjakan.

## Nilai yang perlu disalin

Semua teks dan jawaban ada di `07-PLAY-CONSOLE`:

- `store-listing.md` - nama, deskripsi singkat, deskripsi lengkap, catatan rilis.
- `deklarasi-play-console.md` - jawaban setiap deklarasi.
- `data-safety.md` - jawaban formulir keamanan data.
- `content-rating.md` - jawaban kuesioner IARC.
- `app-access.md` - petunjuk akses untuk peninjau.

## Catatan

- Tutorial memakai versi aplikasi 1.5.46 sebagai contoh.
- Bagian yang wajib diisi pemilik ditandai di `00-START-HERE/03-STATUS-DAN-KETERBATASAN.md`.
