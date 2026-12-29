# Release Notes 1.5.45

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.45
- Suara tidak lagi tertinggal. Bila dulu gitar terdengar beberapa detik
  setelah senar dipetik, penyebabnya dua: buffer input yang bisa menumpuk
  sampai 341 ms, dan pilihan OUTPUT: SPEAKER yang ternyata tidak pernah
  dipakai sehingga audio tetap lewat Bluetooth.
- Buffer input kini dibatasi 120 ms, dan angka latensi pulang-pergi
  (input + buffer + output) tampil di SETING.
- Pilihan OUTPUT: SPEAKER sekarang benar-benar memindahkan suara ke speaker
  ponsel, jadi Anda bisa keluar dari jalur Bluetooth tanpa mencabut apa pun.
- SETING menyebut perangkat yang benar-benar dipakai (Speaker, Headset
  kabel, Bluetooth A2DP, USB audio) dan memberi peringatan bila keluaran
  Bluetooth: jalur itu menambah 0,2-2 detik.
- Untuk latensi terendah: pakai headset kabel TRRS dan buffer LOW.
- 171 tes lulus, 0 gagal.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 171 dijalankan, 171 lulus |
| Lint | 0 error |
| DSP host | semua lolos (tidak ada perubahan DSP) |
| Preset | 200 preset tidak berubah |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI (`zipalign -c -P 16` sah) |
| Ukuran APK | 8.282.146 byte |
| Ukuran AAB | 7.064.003 byte |
| SHA-256 APK | `94eadb79543b4e024cdde09372b974778eaa0703f00eb02749803b1f1709e3cf` |
| SHA-256 AAB | `be348cadf1517d60ca6719edd8436326b5130c692a6cacc46805d8cfe6e6f161` |
| Sertifikat | CN=ALTOMEDIA, SHA-256 `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |

## Yang berubah di dalam kode

- `cpp/AudioEngine.cpp`: `kMaxRingMs = 120.0` sebagai batas keras occupancy;
  `roundTripMs()` = latensi input + ring + latensi output, disampel tiap 64 callback.
- `cpp/AudioEngine.cpp`: `setDeviceIds()` dan `AudioStreamBuilder::setDeviceId()` pada kedua
  stream; log start menyebut `outDev`/`inDev` dan ukuran buffer.
- `cpp/jni_bridge.cpp`: `nativeSetDevices`, array meter 13 nilai.
- `java/.../audio/AudioRoute.kt` (baru): label dan peringatan perangkat.
- `java/.../audio/AudioEngine.kt`: resolusi rute ke id perangkat, `roundTripMs`,
  nama perangkat dari id stream yang terbuka.
- `java/.../ui/SettingsSheet.kt`, `InfoSheets.kt`, `MainActivity.kt`: tampilan `RT` dan
  peringatan rute.

## Migrasi

Tidak ada perubahan format preset, tidak ada perubahan parameter DSP, dan tidak ada
perubahan izin. Preset pengguna, favorit, dan setelan audio tetap seperti sebelumnya.
