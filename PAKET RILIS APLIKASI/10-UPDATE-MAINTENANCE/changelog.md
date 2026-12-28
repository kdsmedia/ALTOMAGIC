
# Changelog ALTOMAGIC

Format mengikuti Keep a Changelog, versi mengikuti SemVer.

## [1.5.43] - 2026-12-28

### Diperbaiki
- **Noise gate**: variabel `closeThr` dideklarasikan tetapi tidak dipakai, sehingga histeresis tidak bekerja dan gate berkedip saat nada memudar. Kini gate menutup hanya setelah envelope turun ke 55 % ambang buka.
- **Play Core**: listener pembaruan tidak pernah dilepas; status `CANCELED` tidak ditangani sehingga lembar pembaruan menggantung. Kini ada `finishInstall()` yang melepas listener dan memperlakukan batal sebagai gagal.
- **Alur pembaruan Play Core**: kegagalan `startUpdateFlow` tidak dilaporkan. Kini ada penangan kegagalan yang memberi umpan balik.
- **Chorus dan pitch shifter**: pemetaan TONE terlalu sempit (1200-1330 Hz dan 900-960 Hz) sehingga terdengar gelap.
- **Empat pedal** (chorus, flanger, harmonist, ring modulator) berada 1,2-2,5 dB di bawah unity.

### Diubah
- Level keluaran chorus 1,6x -> 2,0x, flanger 1,42x -> 1,7x, harmonist 1,5x -> 1,85x, ring modulator 1,7x -> 2,1x.
- Seluruh 200 preset dikalibrasi ulang: rentang RMS 9,1 dB -> 1,4 dB, puncak maksimum 0,792 -> 0,712.

### Ditambahkan
- `tools/modulelevel.cpp`: alat ukur level per pedal.
- Dokumentasi: paket rilis lengkap (legal, teknis, tutorial, artikel, backup).

### Pengujian
- 165 tes unit lulus, 0 gagal.
- Lint rilis: 0 error, 71 peringatan (disengaja).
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
- 30 modul, 200 preset (20 bank x 10 slot), IR kabinet 192 tap.
- Anti-derau: high-pass 75 Hz, notch 50/60 Hz, limiter 0,92.

## [1.0] - 2026-12

### Ditambahkan
- Rilis pertama: panel 1920x1080, mesin Oboe, efek dasar.
