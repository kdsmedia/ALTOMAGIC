# Panduan Pemulihan Proyek

## 1. Skenario

| Skenario | Arsip yang dipakai |
|---|---|
| Komputer baru, ingin melanjutkan pengembangan | `ALTOMAGIC-source-1.5.55.zip` + `ALTOMAGIC-konfigurasi-1.5.55.zip` |
| Dokumen dan aset hilang | `ALTOMAGIC-aset-dokumen-1.5.55.zip` |
| Ingin membangun ulang APK yang sama | source + konfigurasi + keystore (terpisah) |
| Situs perlu dipulihkan | `ALTOMAGIC-aset-dokumen-1.5.55.zip` bagian `09-WEBSITE-BLOG` |

## 2. Langkah pemulihan lengkap

1. Ekstrak `ALTOMAGIC-source-1.5.55.zip` sehingga terbentuk folder `ALTOMAGIC/`.
2. Ekstrak `ALTOMAGIC-konfigurasi-1.5.55.zip` ke dalam folder yang sama (menimpa berkas konfigurasi).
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
be0d9620fa6225cc18e7edb5f94a9ee724c21db148c35fa724c3195f7a0fe7f8  ALTOMAGIC-source-1.5.55.zip
35123f0deb497a6e5f3df0fe8a8ff0cf1da74eebdb836be94e8e1bcea8ae5d22  ALTOMAGIC-aset-dokumen-1.5.55.zip
f27b49462dd538d54cd9275234d68e136922aa983da702ab5974ea955963aa7c  ALTOMAGIC-konfigurasi-1.5.55.zip
EOF
```
