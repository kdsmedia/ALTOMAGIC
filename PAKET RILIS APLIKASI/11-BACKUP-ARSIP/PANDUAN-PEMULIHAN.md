# Panduan Pemulihan Proyek

## 1. Skenario

| Skenario | Arsip yang dipakai |
|---|---|
| Komputer baru, ingin melanjutkan pengembangan | `ALTOMAGIC-source-1.5.48.zip` + `ALTOMAGIC-konfigurasi-1.5.48.zip` |
| Dokumen dan aset hilang | `ALTOMAGIC-aset-dokumen-1.5.48.zip` |
| Ingin membangun ulang APK yang sama | source + konfigurasi + keystore (terpisah) |
| Situs perlu dipulihkan | `ALTOMAGIC-aset-dokumen-1.5.48.zip` bagian `09-WEBSITE-BLOG` |

## 2. Langkah pemulihan lengkap

1. Ekstrak `ALTOMAGIC-source-1.5.48.zip` sehingga terbentuk folder `ALTOMAGIC/`.
2. Ekstrak `ALTOMAGIC-konfigurasi-1.5.48.zip` ke dalam folder yang sama (menimpa berkas konfigurasi).
3. Pasang JDK 21, Android SDK platform 36, build-tools 36.0.0, NDK 27.0.12077973, CMake 3.22.1.
4. Set `ANDROID_HOME` dan `JAVA_HOME`.
5. Pulihkan keystore dari cadangan terenkripsi, letakkan di `ALTOMEDIA/ALTOMAGIC-keystore.jks`.
6. Salin `keystore.properties.example` menjadi `keystore.properties` dan isi kata sandi.
7. Jalankan:

```bash
rm -rf app/.cxx app/build
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

8. Bandingkan hasil dengan `02-BUILD/BUILD-INFO.txt`: version name, version code, ukuran, dan sertifikat harus sama.

## 3. Bila keystore tidak dapat dipulihkan

- Tanpa Play App Signing: aplikasi tidak dapat diperbarui dengan package yang sama; publikasikan aplikasi baru.
- Dengan Play App Signing: minta reset kunci unggah ke Google Play Support; kunci aplikasi tetap aman di Google.

## 4. Uji pemulihan berkala

Lakukan sekali per kuartal. Pemulihan yang belum pernah diuji tidak dapat diandalkan. Catat tanggal uji terakhir di bawah.

| Tanggal uji | Oleh | Hasil |
|---|---|---|
| 28 Desember 2026 | ALTOMEDIA | arsip dibuat dan diverifikasi hash-nya; build belum diuji ulang dari arsip |

## 5. Verifikasi arsip

```bash
sha256sum -c <<'EOF'
5dbd8a1e8eca57e2b70bda6446397beb1fbe029e619df19327add44dc237f62e  ALTOMAGIC-source-1.5.48.zip
962aec9e6846669492dc8159756514e96b666299686bf801029534cf90f16ecd  ALTOMAGIC-aset-dokumen-1.5.48.zip
18e42bda1815eed5647de2b56d83f40e4d910382cdc41b55893cf00501394df5  ALTOMAGIC-konfigurasi-1.5.48.zip
EOF
```
