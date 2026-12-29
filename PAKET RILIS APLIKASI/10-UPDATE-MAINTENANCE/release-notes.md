# Release Notes 1.5.46

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.46
- Panel sekarang lebih ringan. Lampu indikator tiap pedal dan halo tombol
  POWER digambar sekali lalu dipakai ulang, jadi tidak ada lagi ratusan
  objek gambar baru setiap detik.
- Ganti pedal atau preset tidak lagi memakan memori 8,3 MB setiap kali.
  Lapisan latar panel memakai satu gambar yang sama.
- Animasi mengikuti waktu: 30 fps saat gitar berbunyi, 15 fps saat panel
  diam, dan saat alat dalam keadaan STANDBY hanya tombol POWER yang
  digambar ulang, bukan seluruh panel.
- Halaman SETING tidak lagi menyisakan timer yang terus hidup setelah
  dialog ditutup, sehingga memori dan baterai lebih hemat.
- Ekspor preset membangun pustaka satu kali, bukan dua kali.
- 178 tes dijalankan, 178 lulus, termasuk tes unduhan langsung.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 178 dijalankan, 178 lulus, 0 gagal (termasuk `OtaDownloadLiveTest`) |
| Tes performa baru | `PanelPerfTest` 5 tes lulus |
| Alokasi per frame | 26.416 -> 16.355 byte (-38,1%) |
| Bitmap lapisan latar | 0 alokasi baru pada 8 kali rebuild (sebelumnya 8 x 8,3 MB) |
| DSP host | tidak berubah, tidak dijalankan ulang karena `cpp/` tidak disentuh |
| Preset | 200 preset tidak berubah |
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
