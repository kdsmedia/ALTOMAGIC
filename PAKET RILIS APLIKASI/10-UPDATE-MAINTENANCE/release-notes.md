
# Release Notes 1.5.43

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.43
- Suara lebih bersih: gate tidak lagi berkedip saat nada memudar.
- Level 26 pedal disetel ulang, kini lebih rata.
- 200 preset dikalibrasi ulang sehingga berpindah preset tidak mengubah kenyaringan.
- Pembaruan aplikasi tidak lagi menggantung bila dibatalkan.
- 165 pengujian otomatis lulus, 0 error lint.
```

## Untuk penguji

| Item | Hasil |
|---|---|
| Tes unit | 165 lulus |
| Lint | 0 error |
| DSP host | semua lolos |
| Preset | 0 silent / clipping / ringing / runaway |
| Ukuran APK | 8.266.551 byte |
| SHA-256 | `6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786` |

## Kompatibilitas

- Preset lama tetap termuat.
- Format paket `altopatch` tidak berubah.
- Version code 64 lebih tinggi dari rilis sebelumnya.

## Perhatian saat pembaruan

- Pembaruan dari Play Store tidak memerlukan tindakan tambahan.
- Pembaruan dari APK memerlukan izin "instal aplikasi tidak dikenal".
- Preset dan pengaturan tidak terhapus.
