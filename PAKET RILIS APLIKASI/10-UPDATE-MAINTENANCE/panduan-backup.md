
# Panduan Pencadangan dan Pemulihan

## 1. Apa yang harus dicadangkan

| Aset | Lokasi | Frekuensi | Rahasia? |
|---|---|---|---|
| Kode sumber | repositori Git | setiap commit | tidak |
| Aset gambar dan ikon | `ALTOMEDIA/branding`, `tools/` | setiap perubahan | tidak |
| Konfigurasi build | `app/build.gradle.kts`, `settings.gradle.kts`, `gradle/` | setiap perubahan | tidak |
| Kunci penandatanganan | `ALTOMEDIA/ALTOMAGIC-keystore.jks` | sekali, lalu disimpan | **ya** |
| Kata sandi keystore | `keystore.properties` | sekali, lalu disimpan | **ya** |
| Dokumen rilis | `PAKET RILIS APLIKASI` | setiap rilis | tidak |
| APK dan AAB | `ALTOMEDIA/` | setiap rilis | tidak |

## 2. Aturan penyimpanan rahasia

- **Jangan** menyimpan keystore atau kata sandinya di dalam paket rilis publik ini.
- Simpan salinan di dua tempat terpisah (misalnya pengelola kata sandi dan penyimpanan luring).
- Jangan pernah mengirim keystore melalui pesan atau email tanpa enkripsi.
- Bila keystore diduga bocor, buat kunci unggah baru dan gunakan Play App Signing.

## 3. Langkah pencadangan

### 3.1 Kode sumber

```bash
git clone --mirror https://github.com/kdsmedia/ALTOMAGIC.git ALTOMAGIC.git
tar -czf ALTOMAGIC-source-1.5.45.tar.gz -C ALTOMAGIC.git .
```

Atau arsipkan folder proyek tanpa direktori build:

```bash
zip -r ALTOMAGIC-source-1.5.45.zip ALTOMAGIC \
  -x "*/app/build/*" "*/app/.cxx/*" "*/.git/*" "*/.gradle/*" "*/PAKET RILIS APLIKASI/*"
```

### 3.2 Aset dan dokumen

```bash
zip -r ALTOMAGIC-aset-dokumen-1.5.45.zip \
  "PAKET RILIS APLIKASI/03-PLAY-STORE-ASSETS" \
  "PAKET RILIS APLIKASI/04-LEGAL" \
  "PAKET RILIS APLIKASI/05-DOKUMENTASI-TEKNIS" \
  "PAKET RILIS APLIKASI/06-TESTING" \
  "PAKET RILIS APLIKASI/09-WEBSITE-BLOG"
```

### 3.3 Konfigurasi

```bash
zip -r ALTOMAGIC-konfigurasi-1.5.45.zip \
  app/build.gradle.kts settings.gradle.kts build.gradle.kts gradle.properties \
  gradle/ app/src/main/AndroidManifest.xml keystore.properties.example
```

### 3.4 Keystore (terpisah, terenkripsi)

```bash
gpg -c ALTOMAGIC-keystore.jks      # simpan di tempat aman
```

## 4. Memulihkan proyek dari arsip

1. Ekstrak arsip sumber.
2. Pasang JDK 21 dan Android SDK (lihat `01-SOURCE-CODE/CARA-BUILD-SOURCE.md`).
3. Salin `keystore.properties.example` menjadi `keystore.properties`, isi kata sandi, dan letakkan keystore di `ALTOMEDIA/`.
4. Jalankan `./gradlew :app:assembleRelease`.
5. Bandingkan `sha256sum` APK dengan nilai pada `02-BUILD/BUILD-INFO.txt`. Bila build deterministik sempurna, hash akan sama; bila tidak, bandingkan ukuran dan isi manifest.

## 5. Memulihkan data pengguna

Data pengguna hanya ada di perangkat. Untuk memulihkan preset:

1. Buka aplikasi di perangkat baru.
2. Impor berkas `altopatch` yang pernah diekspor.

Tidak ada basis data server yang perlu dipulihkan.

## 6. Uji pemulihan

Lakukan sekali per kuartal: ekstrak arsip terbaru ke direktori kosong, bangun, dan jalankan tes. Pemulihan yang belum pernah diuji bukan pemulihan.
