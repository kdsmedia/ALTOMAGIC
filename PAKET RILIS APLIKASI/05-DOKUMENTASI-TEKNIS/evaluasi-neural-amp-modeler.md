# Evaluasi Neural Amp Modeler (NAM)

Dokumen ini mencatat hasil pemeriksaan Neural Amp Modeler sebagai kandidat mesin amplifier
untuk ALTOMAGIC. Kesimpulannya: **belum dipakai di 1.5.47**, dan alasannya dijelaskan di
bawah agar keputusan ini bisa ditinjau ulang kapan saja.

## 1. Apa yang diperiksa

| Repositori | Lisensi | Isi |
|---|---|---|
| `sdatkinson/NeuralAmpModelerCore` | MIT | pustaka C++ murni: pemuat berkas `.nam`, `nam::DSP` (WaveNet, LSTM, ConvNet), `get_dsp()` |
| `sdatkinson/NeuralAmpModelerPlugin` | MIT | plugin VST3/AU, pembungkus Core + antarmuka pengguna, contoh integrasi real-time |

Pemeriksaan dilakukan dengan mengkloning Core dan membaca struktur, lisensi, serta contoh
berkas model (`example_models/lstm.nam`, `A2.nam`).

## 2. Temuan teknis

1. **Berkas `.nam` adalah JSON berisi bobot**, bukan berkas audio: ada `version`, `metadata`
   (nama gear, `modeled_by`, tingkat `input_level_dbu`), lalu arsitektur (`WaveNet`, `LSTM`,
   atau `ConvNet`) beserta seluruh bobotnya.
2. **Inferensi berjalan di dalam callback audio.** Untuk setiap blok sampel, jaringan
   dijalankan penuh; LSTM menyimpan keadaan antar blok. Biayanya bergantung pada arsitektur
   dan lebar jaringan, dan berbeda untuk setiap model.
3. **Ketergantungan Eigen.** Core memakai Eigen untuk aljabar matriks, sehingga menambah
   ukuran pustaka dan waktu kompilasi NDK.
4. **Tidak ada bobot model di repositori.** Yang tersedia hanya contoh mainan. Model nyata
   dibuat per orang dan lisensinya melekat pada model itu, bukan pada kode MIT-nya.

## 3. Mengapa belum dipakai

| Pertimbangan | Dampak untuk ALTOMAGIC |
|---|---|
| Bobot model tidak boleh dikirim | Kami tidak punya model yang boleh didistribusikan di dalam APK, jadi fitur tidak bisa langsung berguna bagi pengguna baru |
| Biaya CPU tidak terukur di perangkat | Target anggaran DSP adalah di bawah 15% satu inti; menambahkan jaringan saraf per blok harus diukur dulu di ponsel nyata, bukan di sandbox |
| Ukuran unduhan | Setiap model bisa berukuran beberapa megabyte; paket akan membengkak dan harus diunduh terpisah |
| Cakupan | ALTOMAGIC sudah punya preamp dua stage dengan sag, kabinet ber-IR, dan 27 pedal; NAM hanya menggantikan satu bagian (amp + kabinet) |

Karena itu, mesin amplifier tetap algoritmik. Suara "amplifier nyata" dicapai lewat model
preamp dua stage bertingkat 12AX7 dengan tone stack, sag catu daya, transformator keluaran,
dan kabinet berkonvolusi 192 tap yang sudah ada.

## 4. Bila nanti diintegrasikan

Urutan yang disarankan agar tidak merusak rilis yang sudah stabil:

1. Kompilasi Core sebagai pustaka statis di `app/src/main/cpp` dengan Eigen, tanpa
   mengubah rantai yang ada.
2. Tambahkan blok opsional `nam` di akhir jalur mono, dengan bypass default.
3. Unggah model lewat penyimpanan aplikasi (bukan aset bawaan), verifikasi ukuran dan format,
   lalu muat di luar thread audio; tukar penunjuk secara atomik saat model siap.
4. Ukur biaya per blok di perangkat sebelum menaikkan anggaran CPU. Bila melewati 15%,
   model harus dijalankan dengan blok lebih besar atau ditolak.
5. Sertakan hanya model dengan lisensi yang mengizinkan redistribusi, dan catat sumbernya di
   halaman Tentang.

## 5. Rujukan

- Core: <https://github.com/sdatkinson/NeuralAmpModelerCore> (MIT)
- Plugin: <https://github.com/sdatkinson/NeuralAmpModelerPlugin> (MIT)
