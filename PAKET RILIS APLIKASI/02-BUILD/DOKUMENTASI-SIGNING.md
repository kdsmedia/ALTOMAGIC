
# Dokumentasi Penandatanganan (Signing)

## 1. Ringkasan

| Item | Nilai |
|---|---|
| Keystore | `ALTOMAGIC-keystore.jks` (tidak disertakan dalam paket ini) |
| Alias | `kdsmedia` |
| Algoritma | RSA 2048 |
| Masa berlaku | 10000 hari |
| DN | `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID` |
| SHA-256 sertifikat | `a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830` |
| Skema tanda tangan APK | v2 (APK Signature Scheme v2) |

## 2. Lokasi dan pengelolaan

- Keystore disimpan **di luar** paket rilis dan **di luar** repositori publik.
- Berkas `keystore.properties` berisi kata sandi dan **tidak boleh** ikut diunggah.
- `keystore.properties.example` disertakan sebagai contoh format.

```properties
storeFile=ALTOMEDIA/ALTOMAGIC-keystore.jks
storePassword=ISI_SENDIRI
keyAlias=kdsmedia
keyPassword=ISI_SENDIRI
```

## 3. Status keamanan kunci saat ini

Kunci yang dipakai untuk build 1.5.46 pernah berada di dalam repositori publik pada masa pengembangan, atas permintaan pemilik proyek. Konsekuensinya:

- Kunci itu **harus dianggap tidak rahasia**.
- Untuk distribusi Play Store, **wajib** memakai **Play App Signing** dengan **kunci unggah baru**.
- APK lama yang ditandatangani kunci itu tetap sah untuk pemasangan manual, tetapi tidak boleh menjadi dasar rilis publik berikutnya.

## 4. Membuat kunci unggah baru

```bash
keytool -genkeypair -v \
  -keystore ALTOMAGIC-upload-2026.jks \
  -alias altomedia-upload \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID"
```

Simpan berkas dan kata sandinya di pengelola kata sandi dan satu salinan luring.

## 5. Mendaftarkan Play App Signing

1. Unggah AAB pertama di Play Console.
2. Pilih **Ikut serta dalam Play App Signing**.
3. Unggah sertifikat/kunci unggah baru (atau biarkan Play membuat kunci aplikasi).
4. Catat **SHA-256 sertifikat aplikasi** dari halaman tersebut; nilai itulah yang tampil di Play Store.
5. Setelah aktif, AAB yang Anda unggah akan ditandatangani ulang oleh Google.

## 6. Mencadangkan kunci

| Langkah | Keterangan |
|---|---|
| 1 | Simpan `.jks` di pengelola kata sandi (mis. 1Password/Bitwarden attachment) |
| 2 | Simpan salinan terenkripsi di penyimpanan luring (flashdisk di tempat aman) |
| 3 | Catat kata sandi, alias, dan tanggal pembuatan di dokumen cetak |
| 4 | Uji pemulihan: pulihkan kunci dan lakukan `keytool -list` untuk memastikan dapat dibuka |

```bash
keytool -list -v -keystore ALTOMAGIC-upload-2026.jks -alias altomedia-upload
```

## 7. Bila kunci hilang

| Situasi | Akibat | Tindakan |
|---|---|---|
| Kunci unggah hilang, Play App Signing aktif | AAB baru tidak dapat ditandatangani | minta reset kunci unggah ke Google Play Support |
| Kunci aplikasi hilang, Play App Signing aktif | tidak masalah | kunci dipegang Google |
| Kunci hilang tanpa Play App Signing | aplikasi tidak dapat diperbarui | publikasikan aplikasi baru dengan package berbeda |

## 8. Verifikasi tanda tangan

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs --verbose ALTOMAGIC-1.5.57-release.apk
```

Keluaran yang diharapkan:

```
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
Signer #1 certificate DN: CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID
```

## 9. Yang tidak boleh dilakukan

- Jangan mengunggah `.jks` atau `keystore.properties` ke repositori publik.
- Jangan memakai ulang kata sandi dari layanan lain.
- Jangan mengirim keystore melalui email atau aplikasi pesan tanpa enkripsi.
- Jangan menghapus kunci lama sebelum yakin tidak ada pengguna yang masih memerlukan pembaruan bertanda tangan kunci itu.
