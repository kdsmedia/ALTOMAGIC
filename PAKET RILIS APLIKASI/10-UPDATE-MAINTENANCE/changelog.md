
# Changelog ALTOMAGIC

Format mengikuti Keep a Changelog, versi mengikuti SemVer.

## [1.5.56] - 2026-12-31

### Ditambahkan
- **POWER hanya menyalakan unit bila headset terpasang.** Menekan POWER dengan jack 3,5 mm
  kosong tidak lagi mencoba membuka stream; panel tetap tampil dalam keadaan standby dan
  popup `HUBUNGKAN HEADSET` menjelaskan apa yang harus dicolok. Pemeriksaannya memakai jalur
  yang sama dengan mesin (`AudioEngine.headsetPresent` -> `AudioRoute.pickOutput`), sehingga
  speaker ponsel tidak pernah dibuka.
- **Popup menutup sendiri saat jack terdeteksi.** `ACTION_HEADSET_PLUG` memperbarui status
  jack; popup ditutup, dan unit tetap menunggu tombol POWER - menancapkan
  kabel bukan perintah untuk menyala.
- **Mencabut headset saat menyala menjatuhkan unit ke standby.** Tuner ditutup, mesin
  dihentikan, `panel.powered` dimatikan, dan panel tetap di layar; aplikasi tidak menutup.

### Catatan
- Tanpa headset seluruh panel tetap bisa dibuka dan diperiksa.
- Tidak ada perubahan bunyi: DSP, kalibrasi level, dan trim preset sama dengan 1.5.55.

## [1.5.55] - 2026-12-31

### Diperbaiki
- **Keterangan pustaka preset diselaraskan.** Sejak 1.5.47 pustaka bawaan berisi tiga belas
  patch amplifier dalam dua bank (01-A sampai 02-C), tetapi deskripsi toko, artikel situs,
  laporan pengujian, dokumen teknis, dan catatan pembaruan masih menyebut dua ratus slot
  hasil generate. Semua tempat itu kini menyebut 13 patch amplifier dalam dua bank, dengan
  02-D sampai 02-J kosong untuk patch pemain.
- Komentar kode di `CuratedPresets`, `Modules`, `PresetRepository`, dan `MainActivity` ikut
  diperbaiki, termasuk jumlah patch yang tertulis dua belas padahal sudah tiga belas.

### Catatan
- Tidak ada perubahan bunyi maupun perilaku: DSP, kalibrasi level, dan trim preset sama
  dengan 1.5.54. Rilis ini hanya merapikan keterangan yang dibaca pengguna.

## [1.5.54] - 2026-12-30

### Ditambahkan
- **Peredam desis per pita frekuensi.** Satu expander broadband harus memilih antara nada
  dan desis karena keduanya ada di detektor yang sama. Sinyal sekarang dipisah lebih dulu
  menjadi empat pita (di bawah 500 Hz, 500 Hz-2 kHz, 2-6 kHz, di atas 6 kHz) dengan
  pemisah komplementer, dan setiap pita punya pelacak lantai derau sendiri. Pemisahnya
  komplementer (`lo + (x - lo)` sama persis dengan `x`), jadi saat semua pita terbuka
  rangkaian ini transparan tanpa riak.

### Diperbaiki
- **Desis saat nada berbunyi.** Sebelumnya desis hanya bisa ditekan ketika tidak ada nada,
  karena nada menutupi detektor broadband. Dengan pemisahan pita, pita di atas 6 kHz -
  tempat hampir seluruh desis berada dan hampir tidak ada suara gitar - bisa ditekan
  walaupun nada sedang berbunyi: desis -45 dBFS yang menempel pada nada 220 Hz turun
  **16-20 dB**, sementara nada dasarnya bergerak kurang dari **1 dB** dan harmonik keduanya
  kurang dari **1,5 dB**.
- **Klik saat mengganti preset.** Membersihkan DC blocker dan bank notch di tengah sinyal
  menyisakan lonjakan sekitar 60 ms. Selama lonjakan itu peredam pita membaca "sinyal" dan
  membuka semua pita selama sepersepuluh detik, yang terukur sebagai klik pada saat
  fade-in. Peredam sekarang menahan nilainya sampai lonjakan reda: klik 0,012 dari puncak
  blok (ambang 0,02).
- **Mode menjadi berarti.** LIGHT, NORMAL dan STRONG kini berbeda kedalaman
  (LIGHT -16 dB, NORMAL -18 dB, STRONG -20 dB pada pita atas), dan **LIGHT** menjadi
  pengaturan awal sesuai spesifikasi.

### Catatan
- Tingkat seluruh patch bawaan tidak berubah (-15,3 sampai -15,7 dBFS), jadi tidak ada
  trim yang perlu diukur ulang.
- Biaya DSP 8,4 % dari satu inti desktop (anggaran 15 %).

## [1.5.53] - 2026-12-30

### Diperbaiki
- **Ekor setelah nada berhenti (berekor).** Expander memakai selubung 250 ms, lantai derau
  ikut naik selama nada berbunyi, dan dua belas notch dengung ber-Q 24 berdering kira-kira
  300 ms. Setelah nada dipetik lalu berhenti, desis preamp kembali terdengar sampai
  **640 ms** dan sisa keluarannya -69 dBFS. Sekarang expander mengukur **daya** sinyal
  dengan rata-rata 15 ms simetris, lantai derau dilacak sebagai **minimum yang mengendap
  naik 1 dB/detik** (nada tidak bisa menaikkan ambang di bawahnya sendiri), tahan 40 ms
  lalu menutup dalam 8 ms: ekor turun menjadi **129 ms** dan sisa keluaran **-122 dBFS**.
- **Desis.** Desis preamp ponsel -60 dBFS kini keluar **-114 dBFS** (duck 40 dB) dan tetap
  diredam saat tidak ada nada, bukan hanya di sela-sela petikan.
- **Dengung (grounding).** Notch hanya menyala bila detektor benar-benar melihat listrik
  50/60 Hz (dua bin berbeda lebih dari 4 dB) dan bertahan 5 detik sesudahnya, jadi nada
  yang menutupi detektor tidak mematikannya. Q 16 membuatnya tidak berdering: dengung
  50 Hz turun dari -103 menjadi **-164 dBFS**, dan tanpa dengung sisa 40-700 Hz
  **-170 dBFS** (dulu -115 dBFS karena dering notch).
- **Suara angin & getaran body.** Band di bawah 150 Hz dipisah komplementer
  (`low + (x - low)` sama persis dengan `x`) dan punya expander sendiri, jadi gemuruh
  45 Hz turun dari -71 menjadi **-89 dBFS** sementara gitar utuh: 82 Hz hanya -3,5 dB
  (memang dari filter 75 Hz yang selalu ada), 110 Hz -1,7 dB, 220 Hz -0,8 dB.

### Ditambahkan
- **Kontrol di SETING · Noise & hum control:** *Redam desis* (OFF/RINGAN/NORMAL/KUAT) dan
  *Filter angin* (OFF/RENDAH/TINGGI), keduanya tersimpan di `AudioSettings` dan langsung
  dikirim ke mesin (`nativeSetNoiseMode`, `nativeSetWindMode`), plus bacaan **lantai derau**
  langsung dari expander (`nativeNoiseFloorDb`).
- `Chain::lowFloorDb()`, `Chain::lowGain()`, `Chain::expanderGain()`, `Chain::humMix()`
  sebagai titik ukur untuk halaman diagnostik dan harness.

### Catatan
- Level seluruh patch bawaan tidak berubah (selisih di bawah 0,5 dB), jadi tidak ada
  patch yang perlu di-trim ulang.
- Harness `dspcheck` bertambah empat gerbang yang gagal pada DSP 1.5.52: `tailPass`,
  `windPass`, `quietNotePass`, `humGatePass`. Gerbang klik kini mengukur **turunan kedua**
  (kekikian) relatif puncak blok, sehingga derau amplitudo tidak lagi menyamar jadi klik.

## [1.5.52] - 2026-12-30

### Diperbaiki
- **Berisik saat input dinaikkan.** Penguat input (`InputTrim`) dikalikan paling depan,
  sebelum `ClipGuard`, `ClickGuard`, notch dengung, filter rumble, dan `AdaptiveFloor`.
  Akibatnya expander menerima derau yang sudah diperkuat; lantai yang dilacak mentok di
  batas atas -50 dBFS, duck 30 dB berhenti bekerja, dan pada +18 dB derau keluar naik
  **42 dB** alih-alih 18 dB. Sekarang seluruh pembersihan berjalan pada level ADC dan
  trim menambah gain bersih sesudahnya: nada +18,0 dB, derau +18,0 dB, jarak nada-derau
  tetap 53,7 dB, dan pada +24 dB derau keluar turun dari -39,4 menjadi -63,8 dBFS.
- **Suara terasa pendek.** `ClickGuard` menilai lonjakan terhadap batas mutlak 0,05,
  sehingga serangan pick yang sudah dikalikan trim dianggap kretek dan diganti garis
  lurus. Kini penilai itu bekerja pada level konverter, jadi trim tidak bisa memicunya;
  `inputGainPass` menuntut 0 perbaikan pada 0 dB maupun +18 dB.
- **Pickup panas tidak lagi menekan seluruh patch.** `ClipGuard` mengukur sinyal mentah,
  bukan sinyal yang sudah dikalikan penguat input; pickup bersih -6 dBFS tidak pernah
  ditekan (0,0 dB).

### Ditambahkan
- **IR kabinet.** `cpp/dsp/Ir.h`: `CabinetIr`, konvolusi FFT overlap-save berpartisi
  128 sampel dengan latensi satu blok (2,67 ms pada 48 kHz), normalisasi energi ke
  1 kHz, dan MIX basah/kering. `Cab` memakai IR bila ada, dan kembali ke model speaker
  analog bila tidak.
- `audio/WavFile.kt`: pembaca RIFF/WAVE 8/16/24/32-bit dan float 32/64, termasuk
  WAVE_FORMAT_EXTENSIBLE; stereo diturunkan ke mono; batas 30 detik; berkas rusak,
  HTML, dan nilai non-finite ditolak.
- `audio/IrStore.kt`: menyimpan impulse terdekode di `filesDir` beserta nama, laju
  sampel, dan status aktif, lalu memasangnya kembali setiap mesin dinyalakan.
- Konsol CAB mendapat kartu **IR KABINET** (MUAT/GANTI .WAV, MATIKAN/NYALAKAN, HAPUS).
- JNI: `nativeSetCabIr`, `nativeClearCabIr`, `nativeSetCabIrEnabled`; antrean IR
  dipasang di awal blok audio sehingga berkas besar tidak dialokasikan di tengah
  callback yang sedang berbunyi.

### Hasil ukur
- `inputGainPass`: nada +18,0 dB / derau +18,0 dB / jarak 53,7 dB (0 dB: 53,8 dB).
- `irPass`: 2048 tap, latensi 128 sampel, galat 0,0001 % lawan FIR langsung, level
  1 kHz +0,00 dB, ekor nol setelah panjang impulse, impulse NaN/nol ditolak.
- `dspcheck` penuh lulus; `presetcheck` 13 patch -15,6..-16,0 dBFS RMS, 0 senyap/clip/
  berdering/runaway/berisik; biaya 8,3 % satu inti desktop.

## [1.5.51] - 2026-12-27

### Diubah
- **Dengung listrik dideteksi, bukan ditebak.** `HumDetector` (`cpp/dsp/Clean.h`)
  menjalankan Goertzel 40..70 Hz beresolusi 4 Hz atas riwayat 8192 sampel dan mengunci
  50 atau 60 Hz; notch bank mengikuti hasil itu. Ponsel yang disetel Indonesia di jaringan
  60 Hz dulu memotong 50 Hz dan membiarkan dengungnya utuh.
- Notch bertambah dari 8 menjadi **12 harmonisa** (50..600 Hz / 60..720 Hz) pada **Q 24**
  (sekitar 2 Hz lebar). Q 12 menggerus 1,6 dB low mid pada patch bersih.
- **Expander melacak lantai derau ruangan.** `AdaptiveFloor` menggantikan ambang tetap
  -68 dBFS: lantai turun dalam 30 ms dan naik pelan 2 s, kurva duck akar kuadrat di bawah
  ambang. Setelan rantai: -50 / +12 / 30.
- **Kretek jack diperbaiki, bukan dihaluskan.** `ClickGuard` membandingkan sampel dengan
  garis antar-tetangga (lookahead 1 sampel); tepi yang memang ter-clip tidak disentuh.
- **Pickup panas tidak dipotong di biquad.** `ClipGuard` menarik gain sebelum filter
  pertama: -12 dB pada masukan 1,4x skala penuh, puncak 0,920, tanpa NaN.
- **Underrun tidak lagi melangkah ke nol.** `AudioEngine::onOutputAudio` menahan sampel
  terakhir dan meluruhkannya; nol adalah tepi tangga, yaitu klik.
- Ring input dibaca dengan **Hermite empat titik** (`cpp/dsp/Ring.h`): galat 0,003 %
  pada drift 0,2 % melawan 0,15 % untuk bacaan linear; koreksi drift dibatasi 0,2 %.

### Hasil ukur
- Dengung 50 Hz: -26,0 dBFS masuk, -73,1 dBFS keluar; uji 60 Hz -96,6 dBFS.
- Desis: -59,7 dBFS masuk, -83,3 dBFS keluar; nada -20 dBFS tidak berubah.
- 13 patch: -15,6..-16,0 dBFS RMS, puncak maks 0,632; 0 senyap/clip/berdering/runaway/berisik.
- Biaya DSP 8,3 % satu inti desktop.

### Penjaga
- `tools/dspcheck.cpp`: `humAutoPass`, `jackClickPass`, `hissPass`, `clipGuardPass`,
  `ringPass` - membatalkan satu blok akan menggagalkan pass-nya.
- 183 tes dijalankan, 183 lulus.

## [1.5.49] - 2026-12-30

### Ditambah
- **CLEAN ROOM, patch bersih di slot 01-A.** Preamp AP-5 tipe CLEAN (330 V, katoda
  2,7 kohm, headroom paling lebar), gain 24%, tanpa pedal drive dan tanpa distorsi,
  hanya kompresor ringan (threshold -20 dB, rasio 2,6) dan ekor reverb pendek
  (decay 1,6 s, mix 16%). Unit memuat slot 01-A saat dinyalakan, jadi posisi default
  sekarang bersih: yang pertama terdengar adalah gitar dan amplifier.

### Diubah
- Pustaka menjadi **13 patch** dalam dua bank. Dua belas patch konversi tetap utuh dan
  bergeser satu slot: DELUXE LEAD 01-B, BRIT LEAD 01-C, BRIT BLUES 01-D, RECT LEAD 01-E,
  RECT RHYTHM 01-F, 5150 LEAD 01-G, TEXAS LEAD 01-H, TEXAS VOX SCOOP 01-I, TEXAS VOX 01-J,
  TEXAS BLUES 02-A, AMBIENT FUZZ 02-B, DELUXE CLEAN 02-C. Slot 02-D sampai 02-J tetap
  milik pemain.
- `PresetLevels` diisi ulang untuk 13 entri. CLEAN ROOM butuh **+7,7 dB** karena preamp
  tipe CLEAN tidak mengompres; batas mesin tetap -24 .. +12 dB.

### Diukur
- CLEAN ROOM: **-16,0 dBFS RMS, puncak 0,426**, harmonisa kedua **-141 dB**, lantai derau
  -139,9 dBFS, ekor 1,0 s. Angka THD itu yang membedakannya dari DELUXE LEAD (-79 dB).
- Seluruh 13 patch: -16,0 dBFS (rentang 0,1 dB), puncak 0,368 .. 0,615, `presetcheck`
  melaporkan 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik.

### Penjaga
- `PresetBankTest.bankHoldsTheConvertedLibrary` menghitung 13 patch (10 di bank 01,
  3 di bank 02).
- `PanelRenderTest.presetBankLoadsEverySlot` mengunci slot yang dimuat saat menyala:
  nama CLEAN ROOM, tipe preamp CLEAN (1), pedal drive dan distorsi mati.

## [1.5.48] - 2026-12-30

### Diubah (preamp)
- **AP-5 memakai model triode 12AX7 fisik.** `dsp/Triode.h` baru berisi `TriodeStage`:
  persamaan Koren `Ia = g(Vgk) * (Vak/h + Vgk)^3` diselesaikan dengan tiga langkah Newton
  terhadap beban anoda pada setiap sampel, ditambah RC katoda 1,5 kohm / 22 uF, konduksi
  grid di atas +0,6 V, dan suplai yang mengempis (serangan 4 ms, pulih 90 ms).
- Tiga tipe preamp memakai rangkaian berbeda: VINTAGE 250 V / 1,5 kohm, CLEAN 330 V /
  2,7 kohm, HOT 300 V / 820 ohm.
- Harmonisa genap kini dominan pada drive sedang (VINTAGE H2 -21,2 dB, H3 -33,8 dB).
  Kurva `tanh` lama menghasilkan H3 dominan, yang membuat blok terdengar seperti pedal.
- Tahap triode disiapkan pada sample rate oversampling (192 kHz), bukan 48 kHz; pada
  langkah dasar RC katoda berjalan empat kali terlalu cepat dan memompa bias.
- Titik bias dicari analitik dengan bisection 40 langkah setiap reset, sehingga muat
  preset tidak menimbulkan thump (transien start turun dari -2,1 dBFS ke bawah -98 dBFS).

### Diubah (level)
- Seluruh 12 patch diukur ulang lewat rantai DSP asli: -16,0 dBFS RMS (rentang 0,1 dB),
  puncak 0,368-0,615. Keluarga TEXAS memakai trim -9,4 sampai -10,1 dB karena preamp
  tabung mengompres, bukan menggunting.
- `tools/dspcheck.cpp` menambah pemeriksaan harmonisa preamp: H2 harus tumbuh minimal
  8 dB dari sinyal kecil ke besar (VINTAGE/CLEAN), H2 minimal 2 dB di atas H3 pada drive
  sedang, dan sirkuit HOT harus menaikkan H3 minimal 8 dB saat didorong keras.

### Ditambah (dokumentasi)
- `05-DOKUMENTASI-TEKNIS/preamp-tabung-12ax7.md` (PDF dan DOCX): model rangkaian, tiga
  tipe, kalibrasi level, hasil ukur, dan batas yang masih terbuka.

## [1.5.47] - 2026-12-27

### Diubah (pustaka preset)
- **Seluruh pustaka preset bawaan diganti.** Sebelas bank tema lama hasil generate
  dihapus dan diganti **12 patch amplifier** yang dikonversi dari koleksi
  referensi AmpliTube dengan `tools/import_amplitube.py`. Pustaka kini dua bank:
  01-A sampai 02-B, sedangkan 02-C sampai 02-J dibiarkan kosong untuk patch pemain.
- **Konversi membaca model amp dan kanal yang aktif**, bukan hanya kanal pertama. Patch
  Rectifier memakai Ch 3, patch Marshall memakai kanal OD1, dan amplifier dua jalur
  dirata-ratakan tone-nya karena pemain mendengar keduanya.
- **Setiap pedal dan unit rack yang menyala ikut dipetakan**: kompresor, overdrive,
  distorsi, chorus, EQ grafis 8 band, parametric EQ rack, delay, tape echo, dan reverb.
  EQ pedal (gain linear) dan EQ rack (dB) dibaca dengan skala masing-masing.
- **Nama patch memakai karakter suara**, bukan nama pemain atau lagu: DELUXE LEAD,
  BRIT LEAD, BRIT BLUES, RECT LEAD, RECT RHYTHM, 5150 LEAD, TEXAS LEAD, TEXAS VOX,
  TEXAS VOX SCOOP, TEXAS BLUES, AMBIENT FUZZ, DELUXE CLEAN.

### Diperbaiki
- **Threshold gate ditulis di rentang yang salah.** Nilai referensi 0..10 dipetakan apa
  adanya ke knob yang bersatuan dBFS (-70..-20), sehingga gate selalu mentok di -20 dB dan
  memotong nada. Kini dipetakan linier ke -70..-20 dB, termasuk gate bawaan amplifier
  (Marshall Crunch -60 dB, OD1 -45 dB).
- **Kalibrasi level diukur ulang dari nol.** Patch TEXAS datang 1,0..1,8 dB lebih panas
  daripada yang boleh ditangani trim (+-6 dB), jadi gain staging preamp-nya diturunkan di
  dalam konverter. Hasilnya seluruh 12 patch duduk di **-16,1 sampai -16,0 dBFS** (rentang 0,1 dB)
  dengan puncak 0,400..0,491, jauh di bawah knee limiter 0,80.

### Diubah (DSP)
- **Wah** memakai sweep eksponensial dengan kopling input yang benar dan puncak resonan
  yang bisa diatur, bukan penyapu linier.
- **Drive** memakai blocking distortion dengan pemulihan bias asimetris, high-pass antar
  stage, low-pass pasca-shaper, dan supply sag.
- **Phaser** memakai sweep eksponensial dengan spread antar stage dan feedback yang
  diredam, serta mix yang menjaga level.

### Catatan
- **Tampilan panel tidak diubah.** Tata letak, tombol, warna, dan alur layar sama seperti
  1.5.46; yang berubah hanya data preset dan algoritma DSP.
- **Neural Amp Modeler (MIT) dievaluasi dan belum dipakai**; alasannya ada di
  `05-DOKUMENTASI-TEKNIS/evaluasi-neural-amp-modeler.md`.
- 179 tes unit lulus, harness DSP `modcheck` PASS, `presetcheck` melaporkan 0 senyap,
  0 clip, 0 berdering, 0 runaway, 0 berisik.

## [1.5.46] - 2026-12-29

### Diubah (performa)
- **Panel tidak lagi membuat 40 gradien radial per frame.** `drawLed` dipanggil untuk
  setiap pedal dan membuat dua `RadialGradient` per panggilan. Kini LED (halo, inti, dan
  cincinnya) dirender sekali per geometri ke bitmap dan setiap frame hanya menyalin
  bitmap itu. Jalur kode langsung tetap ada sebagai cadangan bila ukuran belum cocok.
- **Halo tombol POWER memakai satu bitmap putih** yang diwarnai ulang per frame dengan
  `PorterDuffColorFilter(tint, SRC_IN)`, bukan `Path()` + `RadialGradient` baru 30 kali
  per detik.
- **Lapisan latar memakai ulang satu bitmap 1920x1080.** Sebelumnya setiap ganti pedal,
  preset, atau state ON/OFF mengalokasikan bitmap baru 8,3 MB; sekarang hanya bila ukuran
  layar berubah. `buildSwitchArt()` juga berhenti lebih awal bila radius saklar sama.
- **Animasi berbasis waktu, bukan jumlah frame.** 30 fps saat audio berjalan, 15 fps saat
  panel diam. Dalam STANDBY hanya kotak tombol POWER yang digambar ulang, bukan seluruh
  panel 1920x1080.

### Diperbaiki
- **Timer 400 ms di halaman SETING tidak pernah berhenti.** Loop itu memposting dirinya
  terus walau dialog sudah ditutup, sehingga seluruh tampilan dialog tertahan di memori
  dan status mesin dibaca tanpa henti. Kini loop berhenti saat kartu lepas dari jendela.
- **Ekspor preset membangun pustaka dua kali.** `repo.all()` dipanggil sekali untuk data
  dan sekali lagi hanya untuk menghitung jumlah patch; sekarang satu kali.

### Ditambahkan
- `PanelPerfTest`: lima tes performa yang mengukur byte yang dialokasikan per frame
  (`getThreadAllocatedBytes` lewat refleksi), jumlah bitmap lapisan latar, ekuivalensi
  cahaya LED antara jalur cache dan jalur kode, jumlah pedal yang benar-benar digambar,
  dan anggaran `MainActivity.onCreate`.
- `05-DOKUMENTASI-TEKNIS/optimasi-performa.md`: audit lengkap, temuan, hasil ukur, dan
  batas pengukuran.

### Hasil ukur (sandbox, Robolectric)
- Alokasi: **26.416 -> 16.355 byte per frame (-38,1%)**.
- Bitmap lapisan latar: **8 alokasi 8,3 MB -> 0** pada delapan kali rebuild.
- 178 tes dijalankan, 178 lulus; termasuk dua tes unduhan langsung (`OtaDownloadLiveTest`)
  yang pada build 1.5.45 gagal karena jabat tangan TLS jsDelivr di JDK sandbox.

## [1.5.45] - 2026-12-29

### Diperbaiki
- **Suara tertinggal beberapa detik saat gitar dikocok.** Dua penyebab ditutup.
  (1) Ring buffer input tidak lagi boleh menumpuk: batas keras 120 ms (`kMaxRingMs`), dan
  bila occupancy melewatinya penunjuk baca ditarik ke sampel terbaru dengan fade
  raised-cosine, jadi audio tidak pernah lebih tua dari itu (sebelumnya batasnya sebesar
  ring, 341 ms, dan drift controller bisa menahannya di sana).
  (2) Pilihan OUTPUT **SPEAKER** di SETING dulu hanya menyimpan boolean `speakerOut` dan
  tidak pernah dipakai, sehingga ponsel yang tersambung Bluetooth tetap mengirim gitar
  lewat A2DP (0,2-2 detik). Kini rute diresolusi ke id `AudioDeviceInfo` dan diteruskan ke
  Oboe (`AudioStreamBuilder::setDeviceId`), jadi SPEAKER benar-benar membuka stream di
  speaker ponsel dan rute HEADSET memilih jack kabel.
- **Angka latensi hanya sisi output.** `calculateLatencyMillis()` pada stream output saja
  tidak mewakili yang didengar pemain. Mesin kini menjumlahkan input + ring + output
  (`roundTripMs`), disampel sekitar dua kali per detik dari callback audio.
- **Nama perangkat salah di SETING.** Kode lama menampilkan sink pertama dari
  `getDevices()`, sering earpiece, walaupun suara keluar lewat Bluetooth. Kini id stream
  yang benar-benar terbuka (`getDeviceId()`) dipetakan balik ke `AudioDeviceInfo`, jadi
  nama dan jenisnya (Speaker, Headset kabel, Bluetooth A2DP, USB audio) sesuai kenyataan.

### Ditambahkan
- Peringatan rute: bila keluaran Bluetooth (A2DP, SCO, hearing aid), SETING menampilkan
  baris kuning "Bluetooth menambah 0,2-2 detik. Pilih SPEAKER atau colok headset kabel
  TRRS", dan toast saat menyambung memuat peringatan yang sama.
- `audio/AudioRoute.kt`: label dan peringatan perangkat tanpa panggilan Android, dikunci
  oleh `AudioRouteTest` (3 tes).
- JNI `nativeSetDevices(handle, inDeviceId, outDeviceId)`; indeks meter 10-12 kini berisi
  `roundTripMs`, id input, dan id output. `NativeContractTest` menjaga kontraknya.
- Log `AltomagicEngine` menyebut buffer dan perangkat:
  `out=.. in=.. frames, outDev=.. inDev=.., outLat=.. inLat=..`.

### Diubah
- `SettingsSheet` menampilkan `RT n ms` (bukan lagi latensi output saja), baris peringatan
  rute, dan `Lembar Tentang` memakai angka pulang-pergi.
- Toast sambung: `INPUT AKTIF · n ms` memakai `roundTripMs`.

### Pengujian
- 171 tes dijalankan, 171 lulus (termasuk `AudioRouteTest` dan `LatencyReadoutTest`).
- APK rilis ditandatangani sertifikat ALTOMEDIA, `zipalign -c -P 16` sah, targetSdk 36.

## [1.5.44] - 2026-12-28

### Android 16 (targetSdk 36)
- `compileSdk` dan `targetSdk` naik dari 34 ke 36; build memakai build-tools 36.0.0, AGP 8.10.1, Gradle 8.11.1. Tanpa ini Google Play menolak unggahan baru.
- Ketiga pustaka native dibangun dengan `-Wl,-z,max-page-size=16384`, jadi lolos syarat 16 KB page size (`zipalign -c -P 16` sah, LOAD align `0x4000`).
- Tampilan layar penuh dipindah dari `systemUiVisibility` (usang) ke `WindowInsetsControllerCompat` + `setDecorFitsSystemWindows(false)`, sesuai edge-to-edge wajib Android 15/16.
- `android:enableOnBackInvokedCallback="true"` untuk predictive back.
- Panel diuji dalam potret karena Android 16 mengabaikan kunci orientasi pada layar besar; panel 16:9 tetap di tengah.
- Robolectric 4.16.1 (satu-satunya versi yang mendukung targetSdk 36 di JVM).

### Diperbaiki
- **Noise gate**: variabel `closeThr` dideklarasikan tetapi tidak dipakai, sehingga histeresis tidak bekerja dan gate berkedip saat nada memudar. Kini gate menutup hanya setelah envelope turun ke 55 % ambang buka.
- **Play Core**: listener pembaruan tidak pernah dilepas; status `CANCELED` tidak ditangani sehingga lembar pembaruan menggantung. Kini ada `finishInstall()` yang melepas listener dan memperlakukan batal sebagai gagal.
- **Alur pembaruan Play Core**: kegagalan `startUpdateFlow` tidak dilaporkan. Kini ada penangan kegagalan yang memberi umpan balik.
- **Chorus dan pitch shifter**: pemetaan TONE terlalu sempit (1200-1330 Hz dan 900-960 Hz) sehingga terdengar gelap.
- **Empat pedal** (chorus, flanger, harmonist, ring modulator) berada 1,2-2,5 dB di bawah unity.

### Diubah
- Level keluaran chorus 1,6x -> 2,0x, flanger 1,42x -> 1,7x, harmonist 1,5x -> 1,85x, ring modulator 1,7x -> 2,1x.
- Seluruh pustaka preset dikalibrasi ulang: rentang RMS 9,1 dB -> 1,4 dB, puncak maksimum 0,792 -> 0,712.

### Ditambahkan
- `tools/modulelevel.cpp`: alat ukur level per pedal.
- Dokumentasi: paket rilis lengkap (legal, teknis, tutorial, artikel, backup).

### Pengujian
- 166 tes unit lulus, 0 gagal, 0 dilewati (26 kelas).
- Lint rilis: 0 error, 103 peringatan (gaya dan locale, bukan cacat).
- DSP host: hum -75,4 dBFS, DC 0, sisa ekor 0, 29/29 modul terbatas, CPU 5,8 %.

## [1.5.42] - 2026-12-27

### Diperbaiki
- Level keluaran wah, shell, cab, eq, delay, rev, tape, trem, zenm, phaser, flanger, chorus, harm, borve, dan pitch dinaikkan agar mendekati unity.

## [1.5.36] - 2026-12-26

### Diubah
- Ukuran teks tombol 15 -> 20, teks transport 26 -> 32, nama pedal 15 -> 23.

## [1.5.35] - 2026-12-26

### Ditambahkan
- Bingkai neon pada setiap tombol, sama seperti layar.

## [1.5.34] - 2026-12-26

### Diubah
- Tombol POWER diperbesar (diameter 70 -> 106) dan dipindah ke baris atas.

## [1.5.31] - 2026-12-26

### Ditambahkan
- LED POWER berputar warna dengan denyut halus, digambar di lapisan dinamis.

## [1.5.29] - 2026-12-26

### Ditambahkan
- Tombol POWER di panel menyalakan dan mematikan unit tanpa keluar aplikasi.

## [1.5.23] - 2026-12-25

### Ditambahkan
- Analyzer spektrum 48 pita dan dua fader INPUT/OUTPUT.

### Dihapus
- Tombol volume, knob CHECK, dan slider gain di halaman SETING.

## [1.5.20] - 2026-12-25

### Diperbaiki
- `DelayLine::readInterp` menolak delay non-finite dan indeks di luar batas.
- Sample rate 0 ditolak di `AudioEngine::openOutput`, `Chain::prepare`, dan `DelayLine::prepare`.

## [1.5.17] - 2026-12-25

### Diperbaiki
- Buffer audio berukuran tetap; tidak lagi dialokasikan ulang saat callback berjalan.
- Sambungan ulang memakai thread terpisah.

## [1.4.0] - 2026-12-24

### Ditambahkan
- 30 modul, pustaka preset 20 bank, IR kabinet 192 tap.
- Anti-derau: high-pass 75 Hz, notch 50/60 Hz, limiter 0,92.

## [1.0] - 2026-12

### Ditambahkan
- Rilis pertama: panel 1920x1080, mesin Oboe, efek dasar.
