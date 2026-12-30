# Release Notes 1.5.52

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.52
- Berisik saat input dinaikkan sudah hilang. Dulu penguat input berada di
  depan seluruh pembersih, jadi desis dan gemuruh ponsel ikut dikalikan
  sebelum sempat dibersihkan: pada +18 dB derau keluar naik 42 dB, bukan 18.
  Sekarang pembersih bekerja pada level asli mikrofon, dan penguat input
  menambah gain bersih sesudahnya. Pada +24 dB derau keluar turun 24 dB.
- Suara tidak lagi terasa pendek. Serangan pick tidak lagi dianggap kretek
  dan diganti garis lurus, jadi nada berbunyi penuh sejak petikan pertama.
  Pickup yang terlalu panas juga tidak lagi menekan seluruh patch.
- IR kabinet: pedal CAB kini bisa memuat berkas .wav hasil capture kabinet
  Anda sendiri (16/24/32-bit atau float, mono/stereo). Tombol MUAT .WAV ada
  di konsol CAB; GANTI, MATIKAN/NYALAKAN dan HAPUS tersedia di sana. Impulse
  dinormalisasi pada 1 kHz, jadi mengganti IR tidak mengubah kenyaringan patch.
- Tampilan panel dan isi patch tidak berubah.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | dijalankan penuh, lihat laporan pengujian |
| Input +18 dB | nada +18,0 dB, derau +18,0 dB, jarak nada-derau 53,7 dB (sebelumnya jatuh ke 11 dB) |
| Input +24 dB | derau keluar -63,8 dBFS (sebelumnya -39,4 dBFS, 24 dB lebih berisik) |
| Serangan pick | 0 perbaikan kretek pada 0 dB dan +18 dB |
| Pickup panas | masukan ter-clip 1,6x: guard -11,9 dB, puncak 0,920, tanpa NaN |
| Pickup bersih -6 dBFS | guard 0,0 dB (tidak pernah ditekan) |
| Dengung 50 Hz | -26,0 dBFS masuk, -73,1 dBFS keluar |
| Desis | -59,7 dBFS masuk, -83,3 dBFS keluar; nada tidak berubah |
| IR kabinet | 2048 tap, latensi 128 sampel (2,67 ms), galat 0,0001 % lawan FIR langsung, level 1 kHz +0,00 dB |
| Preset host (`presetcheck`) | 13 patch: -15,6..-16,0 dBFS RMS, 0 senyap/clip/bering/runaway/berisik |
| Biaya DSP | 8,3 % satu inti desktop, 29/29 modul terbatas |
| Ukuran APK | lihat `00-START-HERE` |

## Untuk penguji


## Yang berubah di dalam kode

- `cpp/dsp/Chain.h`: **penguat input dipindah ke belakang tahap pembersihan.** Dulu
  `in[i] * trim` dikerjakan paling depan, sehingga `ClipGuard`, `ClickGuard`, notch
  dengung, filter rumble, dan `AdaptiveFloor` semuanya menerima sinyal yang sudah
  dikalikan. Expander melacak lantai derau dengan batas atas -50 dBFS; pada trim +18 dB
  lantai yang dilacak mentok di batas itu dan duck 30 dB berhenti bekerja, jadi derau
  ikut naik 42 dB. Kini pembersihan berjalan pada level ADC, lalu satu perkalian trim
  menambah gain bersih sebelum gerbang dan rantai efek.
- `cpp/dsp/Ir.h` (baru): `CabinetIr`, konvolusi FFT overlap-save berpartisi 128 sampel,
  keluaran satu blok di belakang masukan (latensi 2,67 ms pada 48 kHz), normalisasi
  energi ke 1 kHz, dan MIX basah/kering.
- `cpp/dsp/Dirt.h`: `Cab` memakai `CabinetIr` bila ada impulse; tanpa IR ia kembali ke
  model speaker analog.
- `cpp/dsp/Chain.h`: `setCabIr()` / `useCabIr()` / `cabHasIr()`.
- `cpp/AudioEngine.*`: antrean IR (`irMutex_`, `irTaps_`, `irWanted_`, `irDirty_`)
  dipasang di awal blok audio, jadi berkas besar tidak pernah dialokasikan di tengah
  callback yang sedang berbunyi.
- `jni_bridge.cpp`: `nativeSetCabIr`, `nativeClearCabIr`, `nativeSetCabIrEnabled`.
- `audio/WavFile.kt` (baru): pembaca RIFF/WAVE 8/16/24/32-bit dan float 32/64,
  WAVE_FORMAT_EXTENSIBLE, mono/stereo turun ke mono, batas 30 detik.
- `audio/IrStore.kt` (baru): menyimpan impulse terdekode di `filesDir`, menandai nama,
  laju sampel, dan status aktif; dipasang ulang setiap mesin dinyalakan.
- `ui/ModuleSheet.kt`: kartu IR KABINET (MUAT/GANTI .WAV, MATIKAN/NYALAKAN, HAPUS).
- `tools/dspcheck.cpp`: gerbang baru `irPass` (konvolusi lawan FIR langsung, level 1 kHz,
  ekor, impulse rusak ditolak, puncak tetap di bawah plafon) dan `inputGainPass`
  (kenaikan nada = kenaikan derau, jarak nada-derau tidak menyusut, serangan pick tidak
  pernah diperbaiki sebagai kretek).

## Migrasi

Tidak ada perubahan format preset, parameter DSP, izin, atau tata letak. Impulse IR
disimpan terpisah dari preset, jadi patch lama berbunyi sama. Karena tahap pembersihan
kini berjalan pada level ADC, patch yang dulu disetel dengan input gain tinggi akan
terdengar lebih bersih pada setelan yang sama; turunkan gain input bila terlalu keras.
