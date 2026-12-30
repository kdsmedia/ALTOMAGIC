# Release Notes 1.5.47

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.47
- Pustaka preset bawaan diganti seluruhnya: 12 patch amplifier sungguhan,
  bukan lagi 200 slot hasil generate.
- Setiap patch membawa amplifier dan kabinetnya sendiri: Fender Twin dan
  Deluxe, Vox AC30, Marshall JVM dan JCM800, Peavey 5150, Mesa Rectifier.
- Pedal dan unit rack yang menyertai tiap patch ikut dipindahkan:
  kompresor, overdrive, distorsi, chorus, EQ, delay, tape echo, dan reverb.
- Semua patch diukur tepat -16,0 dBFS, jadi berpindah patch tidak lagi
  memaksa Anda memutar volume.
- Noise gate sekarang memakai ambang dBFS yang benar; sebelumnya ambangnya
  selalu mentok dan memotong nada.
- Wah, drive, dan phaser diperbaiki: sweep lebih halus, distorsi lebih
  padat, dan tidak ada lagi offset DC.
- Tampilan panel tidak berubah sama sekali.
- 179 tes dijalankan, 179 lulus.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 179 dijalankan, 179 lulus, 0 gagal |
| DSP host (`modcheck`) | PASS, 0 kegagalan; aliasing di bawah 1,1% |
| Preset host (`presetcheck`) | 12 patch: 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik |
| Level patch | setiap patch -16,1 .. -16,0 dBFS RMS (rentang 0,1 dB), puncak 0,394 .. 0,490 |
| Pustaka | 12 patch dalam 2 bank; 02-C .. 02-J kosong untuk pemain |
| Gate | ambang dBFS -70 .. -20; Marshall Crunch -60 dB, OD1 -45 dB |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI |
| Ukuran APK | 8.282.926 byte |
| Ukuran AAB | 7.077.917 byte |
| SHA-256 APK | `be1952f3f39602fa7339fd11906e047dfdb201bcde7eb9e809a6f3fc3e177938` |
| SHA-256 AAB | `eb7312446eb86c5d6ce997ae190ae58c4a45beda879f5919cf8b1e67ae2627a9` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |


| Item | Hasil |
|---|---|
| Tes unit | 178 dijalankan, 178 lulus, 0 gagal (termasuk `OtaDownloadLiveTest`) |
| Tes performa baru | `PanelPerfTest` 5 tes lulus |
| Alokasi per frame | 26.416 -> 16.355 byte (-38,1%) |
| Bitmap lapisan latar | 0 alokasi baru pada 8 kali rebuild (sebelumnya 8 x 8,3 MB) |
| DSP host | tidak berubah, tidak dijalankan ulang karena `cpp/` tidak disentuh |
| Preset | pustaka diganti: 12 patch amplifier hasil konversi, 2 bank |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI (`zipalign -c -P 16` sah) |
| Ukuran APK | 8.282.297 byte |
| Ukuran AAB | 7.066.324 byte |
| SHA-256 APK | `36242890eeb6d623dde284c7fbf647e1a53e9c5e851bebe70abecd17e55d97af` |
| SHA-256 AAB | `b63d3d04ba71eb5ddd65a7e1c3b5389946215280d28d7e7c07e43b579dea9cca` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |

## Yang berubah di dalam kode

- `ui/PanelView.kt`: `ledOn`/`ledOff` dirender sekali per geometri oleh `buildLedArt`;
  `drawLed` menyalin bitmap, `drawLedInto` tetap sebagai cadangan. `powerHalo` adalah
  bitmap putih yang diwarnai dengan `PorterDuffColorFilter`. `renderStatic()` memakai
  ulang `staticLayer` dan `buildSwitchArt()` berhenti lebih awal. Animator memakai faktor
  `step` berbasis `SystemClock`, `FRAME_MS = 33`, `IDLE_FRAME_MS = 66`, dan
  `invalidatePowerKey()` untuk STANDBY.
- `ui/SettingsSheet.kt`: `refresh` berhenti di `onViewDetachedFromWindow` dan hanya
  memposting ulang bila `card.isAttachedToWindow`.
- `MainActivity.kt`: `writePatchFile` memakai satu `repo.all()`.
- `app/src/test/.../PanelPerfTest.kt` (baru): lima tes performa dengan ambang yang
  dijelaskan di `05-DOKUMENTASI-TEKNIS/optimasi-performa.md`.

## Migrasi

Tidak ada perubahan format preset, tidak ada perubahan parameter DSP, dan tidak ada
perubahan izin. Tidak ada perubahan tampilan yang disengaja: warna, ukuran, dan posisi
semua elemen panel sama seperti 1.5.45, dan tes membandingkan cahaya LED jalur cache
dengan jalur kode langsung supaya perbedaan sekecil apa pun tertangkap.
