# Release Notes 1.5.49

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.49
- Posisi default kini bersih: slot 01-A diisi patch baru CLEAN ROOM,
  preamp tipe CLEAN tanpa pedal drive, jadi yang pertama Anda dengar
  adalah gitar dan amplifier, bukan patch lead yang menyala.
- CLEAN ROOM diukur -16,0 dBFS RMS, puncak 0,426, harmonisa kedua -141 dB:
  bersih tanpa fizz dan tanpa kompresi yang memompa.
- Pustaka menjadi 13 patch dalam dua bank. Dua belas patch konversi tetap
  ada dan bergeser satu slot (DELUXE LEAD kini 01-B, DELUXE CLEAN 02-C).
- Preset yang Anda simpan sendiri di 01-A tetap menang, tidak hilang.
- Tampilan panel tidak berubah sama sekali.
- 179 tes dijalankan, 179 lulus.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 179 dijalankan, 179 lulus, 0 gagal, 0 dilewati (29 kelas) |
| Preset host (`presetcheck`) | 13 patch: 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik |
| Level patch | setiap patch -16,0 dBFS RMS (rentang 0,1 dB), puncak 0,368 .. 0,615 |
| CLEAN ROOM | -16,0 dBFS RMS, puncak 0,426, THD2 -141 dB, lantai -139,9 dBFS, ekor 1,0 s |
| Trim CLEAN ROOM | +7,7 dB (batas mesin -24 .. +12 dB) |
| Pustaka | 13 patch dalam 2 bank; 02-D .. 02-J kosong untuk pemain |
| DSP host (`dspcheck`/`modcheck`) | PASS, 0 kegagalan; `cpp/` tidak disentuh rilis ini |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI |
| Ukuran APK | 8.298.954 byte |
| Ukuran AAB | 7.091.310 byte |
| SHA-256 APK | `d4d9c58e2839b871d6620e3d4154e6099d30f20e6fd7cf295366a1c6a39d99a9` |
| SHA-256 AAB | `23cb70eabf5763cded8c97c3a9be66d035cfaff09674dcefc58a8f331d1ea198` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |

## Yang berubah di dalam kode

- `model/CuratedPresets.kt`: patch pertama daftar `PATCHES` sekarang `CLEAN ROOM`,
  ditulis di luar blok `<generated>` supaya konverter AmpliTube tidak menimpanya.
  `build()` tetap memetakan indeks 0 ke bank 01 slot A, jadi slot boot otomatis bersih
  tanpa mengubah `MainActivity`.
- `model/PresetLevels.kt`: 12 -> 13 entri; seluruh nilai diukur ulang, CLEAN ROOM +7,7 dB.
- `app/src/test/.../PresetBankTest.kt`: 13 patch, 10 di bank 01, 3 di bank 02.
- `app/src/test/.../PanelRenderTest.kt`: slot boot dikunci ke CLEAN ROOM dengan tipe
  preamp CLEAN dan pedal drive/distorsi mati.

## Migrasi

Tidak ada perubahan format preset, parameter DSP, izin, atau tata letak. Pengguna yang
sudah menyimpan patch sendiri di 01-A tetap melihat patch simpanannya; dua belas patch
bawaan hanya bergeser satu slot dan tidak ada yang hilang.
