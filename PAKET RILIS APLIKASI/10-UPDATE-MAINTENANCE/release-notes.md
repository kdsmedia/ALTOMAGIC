
# Release Notes 1.5.44

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.44
- Siap untuk Android 16: aplikasi kini menargetkan Android 16 (targetSdk 36),
  syarat Google Play untuk unggahan baru.
- Pustaka audio dibangun ulang untuk perangkat berpengalamat memori 16 KB.
- Layar penuh, animasi tombol kembali, dan tata letak potret di tablet
  mengikuti perilaku Android 15/16.
- Suara lebih bersih: gate tidak lagi berkedip saat nada memudar.
- Level 26 pedal disetel ulang, kini lebih rata.
- 200 preset dikalibrasi ulang sehingga berpindah preset tidak mengubah kenyaringan.
- Pembaruan aplikasi tidak lagi menggantung bila dibatalkan.
- 166 pengujian otomatis lulus, 0 error lint.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 166 lulus, 0 gagal |
| Lint | 0 error, 103 peringatan gaya |
| DSP host | semua lolos |
| Preset | 0 silent / clipping / ringing / runaway (dari 200) |
| targetSdk | 36 (Android 16) |
| Halaman native | 16 KB pada ketiga ABI |
| Ukuran APK | 8.265.815 byte |
| Ukuran AAB | 7.057.405 byte |
| SHA-256 | `4331d3af3b142e1f670cc2f6d0ce5cd745374151cb858adac32328bcd73d456b` |

## Kompatibilitas

- Preset lama tetap termuat.
- Format paket `altopatch` tidak berubah.
- Version code 65 lebih tinggi dari rilis sebelumnya (64), sehingga Play menerima unggahan dan OTA menawarkan pembaruan.
- Perangkat Android 8.0 sampai 16 didukung (minSdk 26).

## Perhatian saat pembaruan

- Pembaruan dari Play Store tidak memerlukan tindakan tambahan.
- Pembaruan dari APK memerlukan izin "instal aplikasi tidak dikenal".
- Preset dan pengaturan tidak terhapus.
