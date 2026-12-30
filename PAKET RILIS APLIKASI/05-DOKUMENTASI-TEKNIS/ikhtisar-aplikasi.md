
# Ikhtisar Aplikasi ALTOMAGIC

ALTOMAGIC adalah aplikasi Android native yang mengubah ponsel menjadi **prosesor multi-efek gitar**. Sinyal gitar masuk melalui colokan headset 3,5 mm (TRRS) atau adaptor USB audio, diproses oleh rantai DSP yang ditulis dalam C++17, lalu dikeluarkan ke speaker, headset, atau antarmuka audio.

## 1. Identitas produk

| Atribut | Nilai |
|---|---|
| Nama aplikasi | ALTOMAGIC |
| Nama panjang | ALTOMAGIC - Gitar Multi-FX |
| Package / applicationId | `com.altomedia.altomagic` |
| Versi | 1.5.58 (versionCode 79) |
| Pengembang | ALTOMEDIA, Karawang, Jawa Barat, Indonesia |
| Kategori Play Store | Musik & Audio |
| Orientasi | Lanskap tetap (16:9) |
| Minimum Android | API 26 (Android 8.0 Oreo) |
| Target Android | API 36 (Android 16) |

## 2. Apa yang dilakukan aplikasi

- **27 pedal efek** dalam rantai DSP, ditambah **noise gate NG-9 tujuh potensio** yang selalu aktif (threshold, release, attack, hold, range, sensitivity, hysteresis) dan **blok global** (master volume, input gain).
- **155 potensio** (144 pada pedal, 6 pada gate, 5 pada global), semuanya bernilai satuan fisik (dB, ms, Hz, %, Q) sehingga angka di layar sama dengan angka di DSP.
- **20 tombol pedal** pada papan bawah, sepuluh per baris, masing-masing dengan footswitch dan LED.
- **13 patch amplifier bawaan**: 2 bank (01-A sampai 02-C). Slot 01-A adalah CLEAN ROOM, patch bersih yang dimuat saat unit dinyalakan; dua belas patch berikutnya dikonversi dari koleksi referensi AmpliTube. Slot 02-D sampai 02-J disediakan untuk patch pemain.
- **Tuner kromatis**, **spektrum analyzer** 48 pita, **master level meter** IN/OUT, dan **limiter** keluaran.
- **Konsol per pedal** (tekan lama footswitch) berisi seluruh potensio, chip tipe, dan sakelar ON/BYPASS.
- **Pembaruan OTA** di dalam aplikasi dan **paket preset** yang dapat diunduh.

## 3. Arsitektur tingkat tinggi

```
+-------------------------------+        +--------------------------------+
|  UI (Kotlin, canvas 1920x1080)|        |  Audio (C++17, NDK)            |
|  PanelView, sheets, overlays  |        |  AudioEngine (Oboe)            |
|  model: Modules, Preset,      | JNI    |  Chain -> 27 pedal + gate      |
|  PresetRepository, levels     |<------>|  Spectrum, meter, tuner        |
+-------------------------------+        +--------------------------------+
              |                                        |
              | SharedPreferences                      | FloatRing (mono in, stereo out)
              v                                        v
        Penyimpanan privat                    Speaker / headset / USB
```

- **Kotlin** menangani tampilan, model data, preset, pengaturan, dan pembaruan.
- **C++** menangani seluruh pemrosesan audio; tidak ada alokasi memori di dalam callback audio.
- **JNI** menjadi satu-satunya jembatan; kontraknya dijaga oleh `NativeContractTest`.

## 4. Rantai DSP

Urutan bawaan: gate -> lane mono (comp, wah, swell, booster, pitch, harmonist, drive, dist, fuzz, preamp, eq, cab, acoustic, chorus, flanger, phaser, tremolo, ringmod, bitcrush, eq7, spring) -> bus stereo (vibrato, rotary, delay, tapeecho, reverb) -> maximizer.

- Efek mono memakai cross-fade bypass; efek waktu stereo memakai bypass wet-only sehingga ekor (trail) tetap berbunyi.
- Urutan dapat diubah lewat preset (`chain`), tetapi bus stereo dan maximizer dipatok di akhir.

## 4a. Menyalakan unit: jack dulu, baru POWER

Unit ini tidak punya input maupun output selain jalur headset. Sejak 1.5.56 aturan itu
ditegakkan di depan:

- Tanpa headset aplikasi tetap terbuka dan seluruh panel terlihat, tetapi POWER tidak
  menyalakan unit. Menekan POWER memunculkan popup `HUBUNGKAN HEADSET` dan unit tetap standby.
  Panelnya sendiri tidak berubah: popup adalah satu-satunya peringatan, sesuai permintaan
  pemilik agar tampilan utama tidak disentuh.
- Pemeriksaannya `AudioEngine.headsetPresent()` -> `AudioRoute.pickOutput()` pada
  `getDevices(GET_DEVICES_OUTPUTS)`, jalur yang sama dengan yang dipakai mesin saat membuka
  stream, jadi speaker ponsel tidak pernah dibuka. Statusnya diperbarui real-time oleh
  `ACTION_HEADSET_PLUG` dan oleh `AudioDeviceCallback` (untuk adaptor USB-C), serta dibaca
  ulang setiap `onStart`.
- Begitu jack terdeteksi (`ACTION_HEADSET_PLUG`), popup menutup sendiri dan unit siap
  dinyalakan; menancapkan kabel bukan perintah untuk menyala.
- Mencabut headset saat unit menyala menjatuhkan unit ke standby: mesin ditutup, tuner
  ditutup, panel tetap di layar, aplikasi tidak menutup.

## 5. Prinsip kualitas audio

- Nilai parameter adalah satuan fisik, bukan 0..100 ternormalisasi, karena angka yang sama ditampilkan di LCD.
- Anti-derau masukan: DC blocker, high-pass 75 Hz, notch 50/60 Hz berlapis dua belas harmonisa, pemotong desis empat pita, dan expander yang melacak lantai derau ruangan.
- Anti-derau keluaran pedal: sesudah pedal drive dan sebelum efek waktu, lane mono dipadamkan mengikuti gain expander masukan, sehingga derau yang dikuatkan fuzz/dist/drive/preamp ikut hilang begitu gitar berhenti tanpa memotong nada, sustain, atau peluruhan; DC blocker dan limiter lunak 0,92 pada keluaran.
- Setiap jalur umpan balik dibatasi; setiap status rekursif melewati `flushDenorm()`.
- Level preset dikalibrasi ke **-16 dBFS RMS** dengan puncak di bawah **-3 dBFS**, sehingga limiter tidak bekerja terus-menerus.

## 6. Batas yang diketahui

- Aplikasi membutuhkan colokan TRRS yang benar-benar meneruskan mikrofon; sebagian ponsel mematikan jalur itu.
- Tidak ada pemuatan IR eksternal; kabin memakai IR sintetis yang dibangkitkan saat persiapan.
- Belum ada fitur VIBRATO/ACOUSTIC/ROTARY sebagai pedal di papan (ketiganya ada di rantai DSP, dapat dipakai lewat preset).
