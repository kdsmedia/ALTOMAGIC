# Release Notes 1.5.56

Catatan rilis untuk pengguna (juga dipakai pada Play Console "Apa yang baru" dan manifes OTA).

## Untuk pengguna

```
1.5.56
- POWER tidak menyalakan unit selama jack 3,5 mm kosong: muncul popup HUBUNGKAN HEADSET dan unit tetap standby.
- Popup menutup sendiri begitu headset TRRS terdeteksi; unit menunggu tombol POWER, tidak menyala sendiri.
- Headset dicabut saat unit menyala: unit kembali standby, panel tetap tampil, aplikasi tidak menutup.
- Tanpa headset seluruh panel tetap bisa dibuka dan diperiksa; hanya POWER yang menunggu jack.
- Tidak ada perubahan suara: DSP dan trim preset sama dengan 1.5.55.
```

## Ringkasan teknis

Sebelumnya menekan POWER tanpa headset tetap membuka stream, mesin menolak, dan pengguna hanya
mendapat toast. Sekarang jack diperiksa lebih dulu: `AudioEngine.headsetPresent()` membaca
`getDevices(GET_DEVICES_OUTPUTS)` dan `AudioRoute.pickOutput()` - jalur yang sama yang dipakai mesin
saat membuka stream - sehingga POWER tidak pernah mencoba membuka speaker ponsel. Bila jack kosong,
panel tetap tampil dalam keadaan standby dan popup `HeadsetSheet` menjelaskan
apa yang harus dicolok; popup itu menutup sendiri lewat `ACTION_HEADSET_PLUG` ketika jack terdeteksi,
dan unit tetap menunggu POWER karena menancapkan kabel bukan perintah untuk menyala. Mencabut kabel
saat rantai berjalan memanggil `onJackChanged(false)`: tuner ditutup, mesin dihentikan, `panel.powered`
dimatikan, panel tetap di layar. Empat tes baru mengunci perilaku ini (`HeadsetGuardTest`), dan
snapshot popup ada di `/tmp/headset-prompt.png`.

## Berkas rilis

- `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk` (identik)
- `ALTOMEDIA/ALTOMAGIC-release.aab`
- sha256 APK: `539fa4f76bd91b0a68d76d7417adc8e56f857312f9a6b9133f6d15b2fe3372cf`
- ukuran: 8.380.177 byte

## Riwayat

### 1.5.55 - Keterangan pustaka preset dirapikan

```
1.5.55
- Pustaka bawaan kini disebut apa adanya: 13 patch amplifier dalam dua bank, 01-A sampai 02-C.
- Sebutan "200 preset" sudah dihapus dari layar pembaruan, deskripsi toko, situs, dan dokumen.
- Tujuh slot bank 02 (02-D sampai 02-J) tetap kosong untuk patch pemain.
- Suara tidak berubah: DSP, kalibrasi level, dan trim preset sama dengan 1.5.54.
```

### Ringkasan teknis

Sejak 1.5.47 pustaka bawaan berisi tiga belas patch amplifier hasil konversi AmpliTube dalam dua bank: bank 01 penuh sepuluh slot, bank 02 berisi tiga patch (02-A sampai 02-C), dan tujuh slot sisanya milik pemain. Angka "200 preset" berasal dari pustaka generate 1.4.0 yang sudah diganti, tetapi masih tertinggal di deskripsi toko, artikel situs, laporan pengujian, dokumen teknis, dan catatan pembaruan. Versi ini tidak menyentuh DSP sama sekali: seluruh perubahan ada pada teks yang dibaca pengguna, ditambah komentar kode yang menyebut jumlah patch. Trim preset, kalibrasi level, dan perilaku audio identik dengan 1.5.54, sehingga tidak ada patch yang perlu diukur ulang.

### Berkas rilis

- `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk` (identik)
- `ALTOMEDIA/ALTOMAGIC-release.aab`
- sha256 APK: `3d1bd67279b2bd4e07127b8f70678133cd2f6faa91cd885eb545adee36f7ab25`
- ukuran: 8.380.681 byte


### 1.5.54 - Desis dipangkas per pita frekuensi

```
1.5.54
- Desis kini diredam per pita frekuensi, jadi desis ikut turun walaupun nada sedang berbunyi.
- Desis -45 dBFS di atas nada 220 Hz turun 16-20 dB; nada dan harmoniknya bergeser kurang dari 1 dB.
- Mode Redam desis LIGHT, NORMAL, STRONG kini benar-benar berbeda; LIGHT jadi pengaturan awal.
- Mengganti preset tidak lagi memicu klik dari peredam desis.
- Tingkat seluruh patch bawaan tidak berubah, jadi tidak ada yang perlu di-trim ulang.
```

### Ringkasan teknis

Satu expander broadband harus memilih antara nada dan desis, karena keduanya masuk ke detektor yang sama: selama nada berbunyi detektor melihat nada, jadi desis lolos. Sinyal sekarang dipisah lebih dulu menjadi empat pita - di bawah 500 Hz, 500 Hz sampai 2 kHz, 2 sampai 6 kHz, dan di atas 6 kHz - dengan pemisah komplementer (`lo + (x - lo)` sama persis dengan `x`, sehingga rangkaian ini transparan saat semua pita terbuka), dan setiap pita punya pelacak lantai derau sendiri. Pita di atas 6 kHz berisi hampir seluruh desis dan hampir tidak ada suara gitar, jadi pita itu boleh ditekan dalam-dalam walaupun nada sedang berbunyi: desis -45 dBFS yang menempel pada nada 220 Hz turun 16 dB (LIGHT), 18 dB (NORMAL) dan 20 dB (STRONG), sementara nada dasarnya bergeser kurang dari 1 dB dan harmonik keduanya kurang dari 1,5 dB. Pita bawah memakai ambang buka 9 dB supaya nada pelan tidak pernah dianggap derau. Dua hal lain ikut diperbaiki: membersihkan DC blocker dan bank notch di tengah sinyal menyisakan lonjakan 60 ms yang dulu dibaca peredam sebagai sinyal sehingga semua pita terbuka selama sepersepuluh detik (klik saat fade-in) - sekarang peredam menahan nilainya sampai lonjakan reda, klik 0,012 dari puncak blok terhadap ambang 0,02; dan mode LIGHT/NORMAL/STRONG kini benar-benar berbeda kedalaman, dengan LIGHT sebagai pengaturan awal sesuai spesifikasi.

### Berkas rilis

- `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk` (identik)
- `ALTOMEDIA/ALTOMAGIC-release.aab`
- sha256 APK: `a96a0e34fb705b5d2e24f8de72725fca0160af181403f4e8384d064d63ba6ade`
- ukuran: 8.380.681 byte
