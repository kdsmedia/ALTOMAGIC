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
- 169 tes lulus, 0 gagal kode.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 171 dijalankan, 169 lulus; 2 tes unduhan langsung gagal karena TLS jsDelivr di sandbox (bukan kode) |
| Lint | 0 error |
| DSP host | semua lolos (tidak ada perubahan DSP) |
| Preset | 200 preset tidak berubah |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI (`zipalign -c -P 16` sah) |
| Ukuran APK | 8.265.741 byte |
| Ukuran AAB | 7.063.345 byte |
| SHA-256 APK | `08512172565cc9d1f1e657eae4a08e937e4bb02f7d93a1576788f883de7bfa47` |
| SHA-256 AAB | `a81be275c558e6c1f7c1552d072a01aabf3735e2c91a4b031ffabe8d79a582cf` |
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
