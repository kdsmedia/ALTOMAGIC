
# Sistem Pembaruan Aplikasi (OTA)

## 1. Alur pemeriksaan

1. `MainActivity.onCreate` menjadwalkan pemeriksaan sekitar 1,2 detik setelah tampil, dan mengulanginya saat aplikasi kembali ke depan (`onResume`).
2. `UpdateManager.checkAutomatically` menjawab seketika dari manifes terakhir yang tersimpan (`ota_cached_manifest`), lalu memperbarui dari jaringan dengan pembatasan 60 detik.
3. Manifes dibaca berurutan: `ALTOMEDIA/version.json` -> cermin jsDelivr -> salinan API contents -> `ota/manifest.json` lama.
4. Bila ada versi lebih baru, lembar pembaruan tampil. Lembar tidak disembunyikan selama versi terpasang lebih rendah dari `latest`.

## 2. Alur unduhan dan pemasangan

1. Pengguna menekan **UNDUH & PASANG**.
2. `ApkUpdater.downloadAny` mencoba daftar kandidat: `apk` pada manifes -> aset rilis GitHub -> APK yang tersimpan di repositori.
3. Unduhan memakai batas waktu soket 30 detik sehingga cermin mati gagal cepat.
4. Berkas diverifikasi: hash SHA-256, keberadaan `AndroidManifest.xml` dan `classes.dex`, dan nama paket.
5. Pemasangan melalui `FileProvider`; bila izin belum ada, layar pengaturan Android dibuka dan pemasangan dilanjutkan saat pengguna kembali (`onResume`).

## 3. Play Core

Bila aplikasi dipasang dari Play Store, `UpdateManager` dapat memakai Play Core `AppUpdateManager` dengan alur fleksibel. Bila Play Core tidak tersedia atau tidak menjawab dalam 2,5 detik, jalur manifes dipakai.

Sejak 1.5.43, listener Play Core dilepas setelah status akhir, dan status `CANCELED` diperlakukan sebagai gagal sehingga lembar tidak menggantung.

## 4. Keselamatan pembaruan

| Pemeriksaan | Akibat bila gagal |
|---|---|
| Skema HTTPS | unduhan ditolak |
| Host dalam daftar putih | manifes diabaikan |
| SHA-256 cocok | berkas dihapus |
| Paket Android sah | berkas dihapus |
| Nama paket sama | berkas dihapus |
| Versi lebih baru dari terpasang | pemasangan ditolak untuk mencegah loop |

## 5. Membatalkan pembaruan

Menekan **NANTI** menutup lembar; versi ditunda dicatat tetapi bukan penghalang, sehingga lembar muncul lagi pada peluncuran berikutnya selama versi terpasang masih lebih rendah.

## 6. Uji pembaruan

- `UpdateManagerTest` dan `OtaTest`: logika manifes, jawaban ketika versi sudah terbaru, pemulihan dari manifes rusak.
- `OtaDownloadLiveTest`: mengunduh APK nyata dari cermin dan memastikan itu paket yang dapat dipasang.
- `ApkUpdaterTest`: menolak halaman HTML, menerima paket dengan nama paket yang sama.
