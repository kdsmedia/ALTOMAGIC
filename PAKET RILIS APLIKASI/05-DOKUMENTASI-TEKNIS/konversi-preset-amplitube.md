# Konversi Preset AmpliTube ke ALTOMAGIC

Dokumen ini menjelaskan bagaimana dua belas patch konversi bawaan ALTOMAGIC 1.5.51 dibuat, apa yang
dipetakan, apa yang sengaja dibuang, dan bagaimana mengulang prosesnya bila pustaka perlu
dibangun ulang.

## 1. Ringkas

| Aspek | Nilai |
|---|---|
| Alat | `tools/import_amplitube.py` |
| Masukan | berkas patch AmpliTube (`*.at5p`, XML) dari koleksi referensi publik |
| Keluaran | tabel `Patch(...)` di `app/src/main/java/com/altomedia/altomagic/model/CuratedPresets.kt` |
| Jumlah patch | 13 (12 hasil konversi + CLEAN ROOM yang ditulis tangan) |
| Bank | 2 (01-A sampai 02-C); 02-D sampai 02-J kosong untuk pemain |
| Level | setiap patch -16,0 dBFS RMS, puncak 0,368 .. 0,615 |

Slot **01-A** bukan hasil konversi: itu patch `CLEAN ROOM` yang ditulis tangan dan berada
di luar blok `<generated>`, supaya konverter tidak menimpanya. Isinya preamp AP-5 tipe
CLEAN, gain 24 %, tanpa drive dan distorsi, kompresor ringan, dan reverb pendek; unit
memuat slot ini saat dinyalakan, jadi posisi default bersih. Karena preamp tipe CLEAN
tidak mengompres, patch ini perlu trim **+7,7 dB** agar duduk di -16,0 dBFS.

Berkas referensi **tidak** disertakan dalam paket dan tidak dikirim di dalam APK. Yang
dipakai hanyalah nilai potensio: model amplifier, kanal aktif, dan setting pedal. Semua
patch diberi nama menurut karakter suaranya, bukan nama pemain atau lagu.

## 2. Struktur berkas `.at5p`

Berkas referensi adalah XML dengan satu elemen `Preset` berisi `Chain`, lalu slot perangkat
keras: `StompA1`, `StompA2`, `StompStereo`, `StompB1` sampai `StompB3`, `AmpA` sampai
`AmpC`, `LoopFx*`, `Cab*`, `RackA` sampai `RackC`, `RackMaster`, dan `Output`.

Tiga hal yang menentukan hasil konversi:

1. **`Chain Preset="Chain11"`** menyatakan berapa amplifier yang benar-benar dipakai.
   `Chain11` berarti satu amp (`AmpA`); `Chain22` berarti dua. Slot amp yang tidak dipakai
   masih berisi nilai pabrik dan harus diabaikan.
2. **Nama model menempel di kunci parameter**: `Volume_TwinAmp`, `Crunch_Gain_JVM`,
   `Ch3Gain_MesaTripleRectifier`. Dari situ model amp dan kanal aktif dibaca, tanpa perlu
   basis data model IK.
3. **`Bypass="1"`** pada slot atau pada anaknya berarti perangkat itu mati dan tidak ikut
   dikonversi.

## 3. Membaca kanal yang benar

Amplifier multi-kanal menyimpan semua kanal sekaligus. Patch Rectifier memuat `Ch1Gain`,
`Ch2Gain`, dan `Ch3Gain` dalam satu elemen, sementara pemain mendengar kanal yang dipilih
lewat `Channele="Ch 3"`. Tanpa langkah ini, konverter akan membaca kanal 1 dan hasilnya
salah nada.

Aturannya:

1. Kumpulkan token yang dipakai bersama oleh minimal tiga knob (`Crunch_Gain`,
   `Crunch_Bass`, `Crunch_Middle`, ...). Token tunggal seperti `Bass_TwinAmp` bukan kanal —
   ia hanya nama knob, dan menganggapnya kanal membuat knob Bass hilang dari setiap Fender.
2. Kanal juga dikenali saat menempel tanpa pemisah: `Ch3Gain` menjadi token `Ch3` + knob
   `Gain`.
3. Pilih token yang cocok dengan nilai pemilih (`Mode`, `Channele`, `Channel`). Nilai angka
   (`Channel="1"`) dipetakan ke `Ch1`.

## 4. Peta modul

| Referensi | Blok ALTOMAGIC | Catatan |
|---|---|---|
| `TwinAmp`, `VibroVerb`, `AmericanTubeClean` | `preamp` mode CLEAN | ditambah `cab` 2x12 / COMBO |
| `Deluxe57`, `DeluxeReverb`, `VOXCopperAC30` | `preamp` mode VINTAGE | bright cap dan sag ikut |
| `JCM800AT4`, `Peavey5150Satriani`, `MesaTripleRectifier` | `preamp` mode HOT | gain dinormalkan ke 0..100 |
| `Presence` amp | knob `presence` blok `cab` | preamp kami tidak punya presence |
| stomp kompresor | `comp` | threshold dari `Comp` 0..10 ke dBFS |
| stomp overdrive | `drive` | `EqLo`/`EqHi` menjadi bass/treble |
| stomp distorsi | `dist` | `Drive`, `Tone`, `Level` |
| stomp chorus | `chorus` | `Rate`, `Depth`, `Phase` (width), `ChorusLevel` (mix) |
| EQ grafis 8 band | `eq` | nilai **gain linear**, dikonversi ke dB lalu dilipat ke 5 knob |
| parametric EQ rack | `eq` | nilai **dB**, frekuensi tengah dari `MidFreq` |
| delay rack | `delay` | `DelayTime` ms, `Feedback` %, `Filter` Hz |
| tape echo rack | `tapeecho` | `Time`, `Feedback`, `WowFilter` (flutter), `EchoLevel` |
| reverb rack | `reverb` | `DecayTime` detik, `Color` Hz, `Mix` |
| gate amp | `gate` threshold | 0..10 dipetakan ke rentang dBFS -70 .. -20 |

Dua skala EQ sengaja dibedakan: EQ pedal menulis gain linear (`0,578` berarti -4,8 dB),
sedangkan EQ rack 31 band menulis dB (`-3,1`). Membaca keduanya dengan skala yang sama akan
menghasilkan kurva yang salah 5 sampai 10 dB.

## 5. Kalibrasi level

Setelah konversi, setiap patch diukur lewat rantai DSP asli:

```bash
./gradlew :app:testDebugUnitTest --tests "com.altomedia.altomagic.PresetDumpTest"
g++ -O2 -std=c++17 -I app/src/main/cpp tools/presetcheck.cpp -o /tmp/presetcheck
/tmp/presetcheck /tmp/altomagic-presets.json
```

Aturannya dua lapis:

1. **Trim per preset** di `PresetLevels.kt`, dibatasi -6 .. +6 dB oleh mesin. Batas itu
   disengaja: trim yang lebih besar mendorong patch pelan ke limiter dan membuatnya pecah.
2. **Gain staging di patch** bila sebuah keluarga lebih dari 6 dB di atas yang lain. Keluarga
   TEXAS (Twin dan VibroVerb) datang 1,0 .. 1,8 dB terlalu panas, jadi level preamp-nya
   diturunkan lewat `LEVEL_TRIM_DB` di dalam konverter, bukan dengan melebarkan batas trim.

Hasil akhir 1.5.51: **-16,0 dBFS** (satu level) dan puncak
0,368 .. 0,615, jauh di bawah knee limiter 0,80. `presetcheck` melaporkan 0 senyap, 0 clip,
0 berdering, 0 runaway, 0 berisik.

## 6. Mengulang konversi

```bash
python3 tools/import_amplitube.py --src /tmp/atpresets            # tabel + ringkasan
python3 tools/import_amplitube.py --src /tmp/atpresets --write    # tulis ke CuratedPresets.kt
```

`--write` hanya mengganti blok di antara penanda `// <generated>` dan `// </generated>`,
sehingga kelas `Patch`, pembangun `preset()`, dan dokumentasi di berkas itu tidak tersentuh.
Setelah menulis ulang, jalankan `PresetBankTest` dan ukur ulang level.

## 7. Batas yang diketahui

- Konversi memetakan **nilai kontrol**, bukan menyalin impuls atau model. Suara tetap berasal
  dari algoritma ALTOMAGIC; yang diambil dari referensi adalah cara knopnya diputar.
- Kabinet hanya memilih ukuran (`4x12`, `2x12`, `1x12`, `COMBO`); tidak ada IR dari referensi
  yang disertakan.
- Modulasi yang tidak punya padanan (rotary, octaver, pitch) dilewati, bukan dipaksakan ke
  blok lain.
- Nama patch adalah karakter suara. Nama pemain, lagu, dan merek amplifier tidak dipakai di
  produk.
