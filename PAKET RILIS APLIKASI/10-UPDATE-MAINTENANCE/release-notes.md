# Release Notes 1.5.53

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.53
- Ekor setelah nada berhenti 640 ms menjadi 129 ms; sisa keluaran -122 dBFS (dulu -69 dBFS).
- Desis preamp -60 dBFS turun ke -114 dBFS, dan turun 40 dB juga saat tidak ada nada.
- Dengung 50 Hz: -103 menjadi -164 dBFS, dan notch tidak lagi berdering saat tidak ada dengung.
- Gemuruh angin 45 Hz: -71 menjadi -89 dBFS; gitar utuh (220 Hz hanya -0,8 dB dari filter 75 Hz).
- Pelacak lantai derau baru: minimum yang mengendap naik 1 dB/detik, jadi nada tidak menaikkan ambang.
- Deteksi dengung bertahan 5 detik, jadi notch tidak mati saat nada menutupi detektor.
- Kontrol baru di SETING: Redam desis OFF/RINGAN/NORMAL/KUAT dan Filter angin OFF/RENDAH/TINGGI.
- Bacaan lantai derau langsung di kartu Noise & hum control.
- Level 200 preset tidak berubah (selisih di bawah 0,5 dB), jadi tidak ada patch yang perlu di-trim ulang.
```

## Ringkasan teknis

Dua belas notch dengung dulu selalu aktif, jadi setiap nada yang berhenti mendadak membuatnya berdering sampai 300 ms, dan expander penekan desis memakai selubung 250 ms sehingga desis preamp ponsel kembali terdengar seperempat detik setelah petikan. Keduanya diganti. Expander sekarang mengukur daya sinyal, melacak lantai derau ruangan dengan pelacak minimum yang mengendap naik 1 dB per detik (jadi nada tidak pernah mengangkat ambang di bawahnya sendiri), menahan 40 ms lalu menutup dalam 8 ms: desis -60 dBFS turun ke -114 dBFS dan ekor setelah nada berhenti 640 ms menjadi 129 ms, sisa keluaran -122 dBFS. Notch dengung hanya menyala saat detektor benar-benar melihat listrik 50/60 Hz dan bertahan 5 detik sesudahnya, dengan Q 16 supaya tidak berdering: dengung 50 Hz turun dari -103 menjadi -164 dBFS tanpa dering saat tidak ada dengung. Band di bawah 150 Hz kini punya expander sendiri yang dipisah komplementer, jadi gemuruh 45 Hz turun dari -71 menjadi -89 dBFS sementara gitar tetap utuh (0,8 dB di 220 Hz, itu pun dari filter 75 Hz yang memang selalu ada). Di SETING ada dua kontrol baru: Redam desis (OFF/RINGAN/NORMAL/KUAT) dan Filter angin (OFF/RENDAH/TINGGI), plus bacaan lantai derau langsung.

## Berkas rilis

- `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk` (identik)
- `ALTOMEDIA/ALTOMAGIC-release.aab`
- sha256 APK: `2bf2471980a3d38ad29e175ed34d62cf3438534ca555b322c59aba7c05134211`
- ukuran: 8,380,720 byte
