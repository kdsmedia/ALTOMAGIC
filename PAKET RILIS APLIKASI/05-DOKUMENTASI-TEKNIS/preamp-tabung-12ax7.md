# Preamp Tabung 12AX7

Dokumen ini menjelaskan tahap preamp AP-5 di `app/src/main/cpp/dsp/Studio.h` (kelas
`Preamp`) dan model triode di `app/src/main/cpp/dsp/Triode.h` (kelas `TriodeStage`) yang
menggantikannya sejak versi 1.5.48. Tujuannya agar siapa pun yang merawat kode ini tahu
apa yang dihitung, mengapa dihitung begitu, dan batas yang masih terbuka.

## 1. Ringkasan

| Sebelum 1.5.51 | Sejak 1.5.51 |
|---|---|
| Satu `tanh` per tahap, ditambah tiga shelving filter | Dua tahap triode 12AX7 yang dipecahkan dari rangkaian anodanya pada setiap sampel |
| Kurva simetris: harmonisa ganjil dominan | Kurva kubik asimetris: harmonisa genap dominan pada drive sedang |
| Tidak ada bias yang bergerak | RC katoda 1,5 kohm / 22 uF menggeser bias mengikuti sinyal |
| Tidak ada kompresi catu daya | Suplai mengempis dengan serangan 4 ms dan pulih 90 ms |
| Tidak ada konduksi grid | Grid yang didorong melewati +0,6 V menarik arus lewat resistor 33 kohm |

Hasil yang bisa diukur: harmonisa kedua (H2) naik dari -27,3 dB pada sinyal kecil ke
-15,2 dB pada sinyal besar untuk tipe VINTAGE, sedangkan harmonisa ketiga (H3) tetap
-25,8 dB. Pada kurva `tanh` urutannya terbalik, dan itulah yang membuat suara sebelumnya
terasa seperti pedal, bukan amplifier.

## 2. Mengapa `tanh` tidak cukup

`tanh` adalah kurva **simetris**: `tanh(-x) = -tanh(x)`. Setiap kurva simetris hanya
menghasilkan harmonisa ganjil (3f, 5f, 7f) dan tidak menghasilkan harmonisa genap (2f, 4f).
Telinga mengenali amplifier tabung justru dari harmonisa genap yang kuat, ditambah
kompresi yang lembut dan asimetris. Karena itu, sebaik apa pun `tanh` disetel, hasilnya
akan selalu terdengar seperti distorsi pedal.

Triode menghasilkan harmonisa genap karena dua hal:

1. **Kurva arusnya kubik terhadap tegangan grid**, bukan simetris terhadap titik nol.
2. **Titik kerjanya bergeser** saat sinyal besar, karena katoda punya resistor dan
   kapasitor yang menyimpan muatan.

## 3. Persamaan yang dipecahkan

Model mengikuti N. Koren, *Improved vacuum tube models for SPICE simulations* (1996),
dengan koefisien fitting ECC83/12AX7:

```
Ia = g(Vgk) * (Vak / h + Vgk)^3
g(Vgk) = gInf + (g0 - gInf) * exp(Vgk / D)

g0   = 1,6097e-15
gInf = 2,1408e-23
D    = 0,6175
h    = 1,0008e-2
```

Pada setiap sampel, tahap mencari tegangan anoda yang memenuhi hukum Kirchhoff untuk
beban anoda:

```
Vak + Ra * Ia = Vb - Vk
```

Persamaan itu diselesaikan dengan **tiga langkah Newton** yang di-warm-start dari nilai
sampel sebelumnya, jadi biayanya sekitar dua puluh operasi float per sampel, bukan
iterasi tak terbatas.

Tegangan katoda sendiri bergerak mengikuti RC katoda:

```
Vk += dt / (Rk * Ck) * (Rk * Ia - Vk)
```

Inilah yang membuat tahap ini mengompres: nada yang keras menaikkan arus, menaikkan Vk,
dan Vk yang lebih tinggi mengurangi Vgk, sehingga gain turun. Perilaku ini tidak bisa
ditiru kurva statis.

Konduksi grid juga dimodelkan: bila `Vgk` melewati +0,6 V, grid menarik arus lewat
resistor 33 kohm dan separuh kelebihannya hilang. Itu yang membuat tahap ini
"menempel" pada nada yang sangat keras, seperti front end amplifier sungguhan.

## 4. Tiga tipe rangkaian

Tipe preamp bukan sekadar nama; masing-masing memakai rangkaian berbeda.

| Tipe | Nama di aplikasi | Vb | Ra | Rk | outVolts | Karakter |
|---|---|---|---|---|---|---|
| 0 | VINTAGE | 250 V | 100 kohm | 1,5 kohm | 25 V | Titik kerja standar 12AX7, breakup paling awal |
| 1 | CLEAN | 330 V | 100 kohm | 2,7 kohm | 30 V | Headroom lebih besar, tetap bersih sampai gitar keras |
| 2 | HOT | 300 V | 100 kohm | 820 ohm | 22 V | Bias lebih panas, H3 mengambil alih saat didorong keras |

Nilai `Ck` 22 uF dan `Cin`/`Cout` 22 nF sama untuk ketiganya, mengikuti rangkaian referensi
12AX7.

## 5. Penguatan dan trim keluaran

Dua triode menyumbang sekitar 60 dB penguatan terbuka. Level sebesar itu tidak boleh
dikirim ke pedal berikutnya, jadi blok AP-5 memakai tiga angka kalibrasi:

| Konstanta | Nilai | Fungsi |
|---|---|---|
| `kDriveVolts[3]` | 6,0 / 3,2 / 9,0 V | Skala tegangan audio ke grid pertama per tipe |
| `kLevel[3]` | 0,86 / 1,12 / 0,95 | Penyeimbang loudness antar tipe |
| `kOutTrim[3]` | 0,153 / 0,323 / 0,0621 | Trim keluaran agar level pustaka tidak bergeser |

`kOutTrim` dikalibrasi dari hasil ukur `tools/modulelevel.cpp` (PREAMP +11,8 dB terhadap
baseline) dan `tools/presetcheck.cpp` (seluruh patch -16,0 dBFS RMS). Bila nilai ini
diubah, kedua alat itu harus dijalankan ulang dan tabel `PresetLevels.kt` diukur ulang.

## 6. Oversampling dan titik bias

Tahap triode berjalan **di dalam loop oversampling 4x** yang sudah dipakai blok preamp,
dengan langkah integrasi 192 kHz pada sample rate 48 kHz. Ini bukan hiasan: RC katoda
adalah integrator, dan bila dijalankan pada langkah dasar ia berjalan empat kali terlalu
cepat. Sebelum diperbaiki, kesalahan itu terlihat sebagai 33% distorsi pada sinyal
-40 dBFS, karena bias terpompa naik-turun mengikuti setiap nada.

Titik bias awal dicari secara **analitik** dengan bisection 40 langkah pada `Vk`
(`TriodeStage::parkOnBias`), bukan dengan menjalankan ribuan sampel. Alasannya praktis:
`reset()` dipanggil setiap muat preset, dan versi pertama yang memakai 20.000 iterasi
membuat transien start mencapai -2,1 dBFS, terdengar sebagai bunyi "thump" kecil. Setelah
bisection, transien start berada di bawah -98 dBFS.

## 7. Hasil ukur

Diukur dengan `tools/dspcheck.cpp` (host, 48 kHz, gelombang 220 Hz, GAIN 0,7):

| Tipe | H2 sinyal kecil (0,02) | H2 sinyal sedang (0,05) | H2 sinyal besar (0,15) | H3 sinyal besar |
|---|---|---|---|---|
| VINTAGE | -27,3 dB | -21,2 dB | -15,2 dB | -25,8 dB |
| CLEAN | -34,0 dB | -27,2 dB | -21,1 dB | -41,5 dB |
| HOT | -19,0 dB | -14,2 dB | -18,4 dB | -11,9 dB |

Angka dalam dB relatif terhadap fundamental. Pada drive sedang H2 selalu minimal 2 dB di
atas H3, dan pada VINTAGE/CLEAN H2 tumbuh minimal 8 dB dari sinyal kecil ke sinyal besar.
Sirkuit HOT sudah jenuh sejak sinyal kecil (itulah gunanya), sehingga yang tumbuh di sana
adalah H3 saat didorong keras.

Pemeriksaan lain:

| Pemeriksaan | Hasil |
|---|---|
| Aliasing (997 Hz, 4 tipe drive) | 0,7-1,1 % (ambang 5 %) |
| Kompresi masukan 10x | +7,0 / +8,5 / +1,8 dB dari 20 dB |
| Biaya DSP seluruh rantai | 8,1 % satu inti desktop (anggaran 15 %) |
| Level patch bawaan | -16,0 dBFS RMS, puncak 0,368-0,615 |
| Transien start setelah reset | di bawah -98 dBFS |
| Offset DC keluaran | 0,000000 |

## 8. Batas yang masih terbuka

1. **Hanya preamp, bukan power amp.** Interaksi impedansi speaker, reaksi beban trafo
   keluaran, dan penguatan daya belum dimodelkan. Kabinet memakai IR sintetis 192 tap.
2. **Feedback negatif belum ada.** Rangkaian ini tidak memodelkan loop NFB, sehingga
   respons belum bisa diubah dengan mengganti resistor feedback seperti amplifier nyata.
3. **Konduksi grid disederhanakan** menjadi kehilangan setengah kelebihan tegangan, bukan
   kurva dioda grid-katoda penuh.
4. **Belum ada noise tabung.** Tahap ini bersih secara matematis; amplifier nyata punya
   desis dan microphonic.
5. **Tiga tipe tetap, belum bisa diedit pengguna.** Menambah tipe berarti menambah entri
   di `circuit()`, `kDriveVolts`, `kLevel`, `kOutTrim`, dan slot tipe di `Params.h`.

## 9. Rujukan

| Sumber | Lisensi | Yang dipakai |
|---|---|---|
| N. Koren, *Improved vacuum tube models for SPICE simulations* (1996) | publikasi | bentuk persamaan dan koefisien ECC83 |
| `ampltron/Ampltron` | MIT | gagasan pemetaan parameter amplifier ke blok, tidak ada kode yang disalin |
| `AudioTK` (`Triode3`) | NOASSERTION | pembanding perilaku, tidak ada kode yang disalin |
| `OpenAxe` | GPL-3.0 | tidak dipakai dan tidak ditautkan, hanya dipelajari |

Model di `Triode.h` ditulis ulang dari persamaan, dalam satuan audio yang dinormalisasi,
tanpa ketergantungan pustaka luar dan tanpa kode dari proyek mana pun di atas.
