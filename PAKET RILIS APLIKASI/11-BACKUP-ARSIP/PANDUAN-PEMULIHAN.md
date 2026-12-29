# Panduan Pemulihan Proyek

## 1. Skenario

| Skenario | Arsip yang dipakai |
|---|---|
| Komputer baru, ingin melanjutkan pengembangan | `ALTOMAGIC-source-1.5.46.zip` + `ALTOMAGIC-konfigurasi-1.5.46.zip` |
| Dokumen dan aset hilang | `ALTOMAGIC-aset-dokumen-1.5.46.zip` |
| Ingin membangun ulang APK yang sama | source + konfigurasi + keystore (terpisah) |
| Situs perlu dipulihkan | `ALTOMAGIC-aset-dokumen-1.5.46.zip` bagian `09-WEBSITE-BLOG` |

## 2. Langkah pemulihan lengkap

1. Ekstrak `ALTOMAGIC-source-1.5.46.zip` sehingga terbentuk folder `ALTOMAGIC/`.
2. Ekstrak `ALTOMAGIC-konfigurasi-1.5.46.zip` ke dalam folder yang sama (menimpa berkas konfigurasi).
3. Pasang JDK 21, Android SDK platform 34, build-tools 34.0.0, NDK 27.0.12077973, CMake 3.22.1.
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
14a54b4208dea678680fcc78075ea6596703fe95a7c1e913f18f14f6ba2dda5a  ALTOMAGIC-source-1.5.46.zip
3f75cd417eb47f3e39dea5796155cba877c999d41360577d0ffc6c2e609e4b79  ALTOMAGIC-aset-dokumen-1.5.46.zip
dde37876d861f5b7112c70ef0c0a5dd64fe4cc41e3b5fc9738b08e9933b80251  ALTOMAGIC-konfigurasi-1.5.46.zip
EOF
```
