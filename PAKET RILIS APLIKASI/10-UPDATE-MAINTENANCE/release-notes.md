# Release Notes 1.5.51

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.51
- Dengung listrik dibersihkan. Unit kini membaca sinyal gitar dan menentukan
  sendiri apakah jaringan listrik di tempat Anda 50 Hz atau 60 Hz, lalu
  menurunkan dua belas harmonisanya. Dulu pilihannya mengikuti wilayah
  ponsel, sehingga dengung 60 Hz lolos utuh di ponsel yang disetel 50 Hz.
- Desis preamp ponsel turun sampai 24 dB. Ambang pembersih tidak lagi angka
  tetap, tetapi mengikuti lantai derau ruangan, dan tidak pernah naik ke atas
  nada yang sedang berbunyi.
- Kretek jack diperbaiki tanpa mengubah serangan pick. Pickup yang terlalu
  panas tidak lagi pecah: gain ditarik lebih dulu sebelum filter.
- Suara tidak lagi berdecit saat buffer telat: sampel terakhir ditahan lalu
  meluruh, bukan langsung nol.
- Tampilan panel dan isi 13 patch tidak berubah.
- 183 tes dijalankan, 183 lulus.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 183 dijalankan, 183 lulus, 0 gagal, 0 dilewati (29 kelas) |
| Dengung 50 Hz | -26,0 dBFS masuk, -73,1 dBFS keluar (49 dB di bawah nada) |
| Deteksi frekuensi | uji 60 Hz dengan setelan 50 Hz: detektor memilih 60 Hz, sisa -96,6 dBFS |
| Desis | -59,7 dBFS masuk, -83,3 dBFS keluar; nada -20 dBFS tidak berubah 0,1 dB |
| Kretek jack | 9 lonjakan diperbaiki, puncak keluaran tetap 0,11 |
| Pickup panas | masukan 1,4x skala penuh: -12,0 dB, puncak 0,920, tanpa NaN |
| Ring input | galat interpolasi 0,003 % pada drift 0,2 % (linear 0,15 %) |
| Preset host (`presetcheck`) | 13 patch: -15,6..-16,0 dBFS RMS, puncak maks 0,632, 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik |
| Biaya DSP | 8,3 % satu inti desktop, 29/29 modul terbatas pada setelan ekstrem |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI |
| Ukuran APK | 8.299.474 byte |
| Ukuran AAB | 7.102.993 byte |
| SHA-256 APK | `9f8b76762877ef2cf5f383a0fc787b0f66219b36e8f826ba55cbf9451990920a` |
| SHA-256 AAB | `f6811764f135ab79099de551e490f3bc66b8f9880f24808f6d380ef5632512e8` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |

## Yang berubah di dalam kode

- `cpp/dsp/Clean.h`: `HumDetector` baru (Goertzel 40..70 Hz, resolusi 4 Hz, riwayat
  8192 sampel, latch 50/60 Hz), `AdaptiveFloor` menggantikan `NoiseFloor` (lantai turun
  30 ms, naik 2 s, kurva duck akar kuadrat), `ClickGuard` (uji garis antar-tetangga,
  lookahead 1 sampel), dan `ClipGuard` (tarik gain sebelum biquad pertama).
- `cpp/dsp/Chain.h`: notch bank menjadi 12 harmonisa pada Q 24 mengikuti hasil detektor,
  expander memakai `AdaptiveFloor` (-50 / +12 / 30), dan kedua penjaga dipasang di depan
  rantai.
- `cpp/dsp/Ring.h`: pembacaan ring input memakai interpolasi Hermite empat titik, dengan
  koreksi drift dibatasi 0,2 %.
- `cpp/AudioEngine.cpp`: jalur underrun menahan sampel terakhir dan meluruhkannya, bukan
  mengisi nol.
- `tools/dspcheck.cpp`: gerbang baru `humAutoPass`, `jackClickPass`, `hissPass`,
  `clipGuardPass`, dan `ringPass`.

## Migrasi

Tidak ada perubahan format preset, parameter DSP, izin, atau tata letak. Tidak ada nilai
tersimpan yang perlu dibaca ulang; seluruh perubahan terjadi di tahap pembersihan sinyal
sebelum rantai efek, sehingga setiap patch berbunyi sama dengan 1.5.50 tetapi lebih bersih.
