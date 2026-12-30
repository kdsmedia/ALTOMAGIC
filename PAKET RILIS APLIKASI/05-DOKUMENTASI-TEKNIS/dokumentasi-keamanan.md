
# Dokumentasi Keamanan (Teknis)

Dokumen ini melengkapi `04-LEGAL/security.md` dengan sudut pandang teknis: model ancaman, kendali, dan cara memverifikasinya.

## 1. Model ancaman

| Ancaman | Dampak bila terjadi | Kendali |
|---|---|---|
| Manifes pembaruan dipalsukan | pemasangan berkas jahat | HTTPS + daftar putih host + verifikasi SHA-256 + pemeriksaan paket |
| APK diunduh rusak sebagian | pemasangan gagal | pemeriksaan `AndroidManifest.xml`, `classes.dex`, nama paket |
| Aplikasi lain membaca data pengguna | kebocoran preset | penyimpanan privat aplikasi, tanpa penyimpanan bersama |
| Masukan audio memicu NaN/osilasi | suara pecah, CPU naik | guard NaN, clamp umpan balik, `flushDenorm` |
| Buffer audio dibebaskan saat callback berjalan | crash native | buffer berukuran tetap, `CallbackScope` menunggu callback selesai sebelum realokasi |
| Crash dialog di luar window | `BadTokenException` | semua dialog dibungkus `showSheet` dengan pencatatan galat |

## 2. Kendali pada pembaruan

1. Manifes hanya diterima dari host dalam daftar putih.
2. `ApkUpdater` mengikuti pengalihan secara manual dan menolak skema selain HTTPS.
3. Setelah unduhan: hash SHA-256 dibandingkan; nama paket dibaca dari `AndroidManifest.xml` biner dan harus sama dengan `com.altomedia.altomagic`.
4. Pemasangan melalui `FileProvider` dengan otoritas `<applicationId>.updates` dan jalur yang dibatasi.
5. Tanpa izin `REQUEST_INSTALL_PACKAGES`, aplikasi membuka layar pengaturan Android, tidak memasang diam-diam.

## 3. Kendali pada DSP

- Masukan dijaga sebelum filter pertama (NaN/inf dibuang, level panas diredam).
- Setiap biquad dan one-pole membersihkan denormal secara internal.
- Panjang blok dibatasi `maxBlock_`; sample rate 0 ditolak dan diganti 48 kHz.
- `DelayLine::readInterp` menolak delay non-finite dan indeks di luar batas.

## 4. Verifikasi yang dapat diulang

```bash
# kontrak JNI
./gradlew :app:testDebugUnitTest --tests "*NativeContractTest"

# kestabilan DSP (host, tanpa perangkat)
g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck

# izin yang benar-benar diminta
$ANDROID_HOME/build-tools/36.0.0/aapt2 dump permissions ALTOMAGIC-1.5.55-release.apk
```

## 5. Yang sengaja tidak dilakukan

- Tidak menyimpan token atau kunci di dalam aplikasi.
- Tidak memakai `WebView`.
- Tidak meminta `QUERY_ALL_PACKAGES`.
- Tidak mengaktifkan `android:debuggable` pada build rilis.
- Tidak menaruh kata sandi keystore di repositori.

## 6. Keterbatasan jujur

Kunci penandatanganan pernah disimpan di repositori publik atas permintaan pemilik. Untuk rilis Play Store, **wajib** memakai Play App Signing dengan kunci unggah baru, dan kunci lama dianggap sudah tidak rahasia. Prosedur rotasi ada di `02-BUILD/DOKUMENTASI-SIGNING.md`.
