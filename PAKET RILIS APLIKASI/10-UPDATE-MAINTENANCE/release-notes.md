# Release Notes 1.5.50

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.50
- Ponsel tidak lagi memakai speaker dan mikrofonnya sendiri. Suara hanya
  lewat headset 3,5 mm 4-kontak (TRRS): mikrofon headset jadi input,
  earphone jadi output.
- Jack kosong = unit tidak menyala. Panel menampilkan pita merah
  "COLOK HEADSET TRRS", jadi tidak ada suara ruangan yang ikut masuk dan
  tidak ada speaker ponsel yang berbunyi.
- Pilihan rute SPEAKER dan MIC HP dihapus dari halaman SETING; yang
  tersisa hanya headset (atau adaptor USB audio bila jack ponsel rusak).
- Melepas jack saat bermain langsung mematikan output, mencolokkannya
  lagi menyalakan mesin kembali.
- Suara, preset, dan tampilan panel tidak berubah.
- 183 tes dijalankan, 183 lulus.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 183 dijalankan, 183 lulus, 0 gagal, 0 dilewati (29 kelas) |
| Rute input | hanya `TYPE_WIRED_HEADSET` / USB audio; mikrofon bawaan tidak pernah dipilih |
| Rute output | hanya headset kabel / USB audio; speaker dan earpiece tidak pernah dipilih |
| Jack kosong | `AudioEngine.start` mengembalikan false dengan `failure = "HEADSET"`; panel menampilkan pita merah |
| Kunci native | `setHeadsetOnly(true)` menolak stream tanpa device id eksplisit |
| Preset host (`presetcheck`) | 13 patch: 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik (pustaka tidak berubah) |
| Pustaka | 13 patch dalam 2 bank; 02-D .. 02-J kosong untuk pemain |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI |
| Ukuran APK | 8.299.242 byte |
| Ukuran AAB | 7.093.549 byte |
| SHA-256 APK | `d905b1d130b10d78bc5c953d4f72eebdadcf1bda10c323be6cd00bb4249dee99` |
| SHA-256 AAB | `348678f5939db9b724ec29a5968e83df4bc64b9097307bd3e93c2b9a25f9b6c0` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |

## Yang berubah di dalam kode

- `audio/AudioRoute.kt`: `pickOutput` / `pickInput` memilih endpoint headset (lalu USB
  audio) dari daftar tipe yang ada; speaker, earpiece, dan mikrofon bawaan tidak pernah
  masuk daftar. `POLICY_INPUT` / `POLICY_OUTPUT` adalah teks yang dicetak halaman SETING.
- `audio/AudioEngine.kt`: `resolveDevices` memakai kedua fungsi itu, `start` menolak
  berjalan tanpa endpoint output (field `failure = "HEADSET"`), dan capture hanya dibuka
  bila ada mikrofon headset.
- `audio/AudioSettings.kt`: `Route` tinggal AUTO dan HEADSET; nilai SPEAKER / MIC HP yang
  tersimpan di perangkat lama dibaca sebagai AUTO.
- `cpp/AudioEngine.h/.cpp` + `jni_bridge.cpp`: `setHeadsetOnly` / `nativeSetHeadsetOnly`
  menolak membuka stream tanpa device id eksplisit, sebagai kunci kedua di sisi native.
- `ui/PanelView.kt`: `headsetMissing` menggambar pita merah di strip status.
- `MainActivity`: pesan "COLOK HEADSET TRRS" saat start ditolak, panel tetap tampil
  (bukan splash), dan jack yang tercolok kembali menyalakan mesin.
- `ui/SettingsSheet.kt`: kartu routing menampilkan kebijakan tetap, bukan chip rute.

## Migrasi

Tidak ada perubahan format preset, parameter DSP, izin, atau tata letak. Pengguna yang
sudah menyimpan patch sendiri di 01-A tetap melihat patch simpanannya; dua belas patch
bawaan hanya bergeser satu slot dan tidak ada yang hilang.
