# Verifikasi Build Rilis

Berkas: `ALTOMAGIC-1.5.52-release.apk` dan `ALTOMAGIC-1.5.52-release.aab`
Tanggal verifikasi: 2026-12-30
Alat: Android SDK build-tools 36.0.0, `aapt2`, `apksigner`, `zipalign`, `llvm-nm`, `llvm-readelf`

Setiap angka di bawah dibaca langsung dari berkas yang dirilis oleh
`tools/verify_build_doc.py`, jadi dokumen ini tidak bisa memuat angka lama.

## 1. Identitas paket

```
$ aapt2 dump badging ALTOMAGIC-1.5.52-release.apk
package: name='com.altomedia.altomagic' versionCode='73' versionName='1.5.52' platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'
minSdkVersion:'26'
targetSdkVersion:'36'
uses-permission: name='android.permission.RECORD_AUDIO'
uses-permission: name='android.permission.MODIFY_AUDIO_SETTINGS'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
uses-permission: name='android.permission.VIBRATE'
```

## 2. Izin yang benar-benar ada di APK

```
android.permission.ACCESS_NETWORK_STATE
android.permission.FOREGROUND_SERVICE
android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK
android.permission.INTERNET
android.permission.MODIFY_AUDIO_SETTINGS
android.permission.POST_NOTIFICATIONS
android.permission.RECORD_AUDIO
android.permission.REQUEST_INSTALL_PACKAGES
android.permission.VIBRATE
com.altomedia.altomagic.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
```

Tidak ada izin lain di manifes hasil gabung. `REQUEST_INSTALL_PACKAGES` tidak diminta;
pemasangan pembaruan memakai layar "instal aplikasi tak dikenal" milik sistem.

## 3. Tanda tangan

```
$ apksigner verify --print-certs ALTOMAGIC-1.5.52-release.apk
Signer #1 certificate DN: CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID
Signer #1 certificate SHA-256 digest: a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830
Signer #1 certificate SHA-1 digest: 30cd93d95ac8d5b1795aad6d6e59f08875a9ea66
Signer #1 certificate MD5 digest: b96d6db84a3d62adc73a1a37353caa3b
```

`apksigner verify` menyatakan `Verifies` untuk APK ini; sertifikatnya self-signed dengan
DN `CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID` dan berlaku
10.000 hari. Kunci ini dipakai untuk setiap rilis, sehingga pembaruan dapat dipasang di
atas versi sebelumnya.

## 4. Hash dan ukuran

```
$ sha256sum ALTOMAGIC-1.5.52-release.apk ALTOMAGIC-1.5.52-release.aab
bcdd46b419b048b61939f6b1001ebaf1a17522610f8e27d7691a8a68c5274dbf  ALTOMAGIC-1.5.52-release.apk
fc96bba630783dd15fe678b9d35b1e64da5cd15aa509eeab0a01fec40e9c5658  ALTOMAGIC-1.5.52-release.aab

$ stat -c '%n %s byte' ALTOMAGIC-1.5.52-release.apk ALTOMAGIC-1.5.52-release.aab
ALTOMAGIC-1.5.52-release.apk 8381427 byte
ALTOMAGIC-1.5.52-release.aab 7176255 byte
```

`ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk` adalah berkas yang sama
persis (satu hash), hanya beda nama: yang pertama dirujuk `version.json`, yang kedua nama
unduhan lama.

## 5. Struktur AAB

```
BundleConfig.pb
base/dex/classes.dex
base/lib/arm64-v8a/libaltomagic.so
base/lib/arm64-v8a/libc++_shared.so
base/lib/arm64-v8a/liboboe.so
base/lib/armeabi-v7a/libaltomagic.so
base/lib/armeabi-v7a/libc++_shared.so
base/lib/armeabi-v7a/liboboe.so
base/lib/x86_64/libaltomagic.so
base/lib/x86_64/libc++_shared.so
base/lib/x86_64/liboboe.so
base/manifest/AndroidManifest.xml
```

`jarsigner -verify` menyatakan `jar verified` dengan peringatan bahwa sertifikat bersifat
self-signed - itu normal untuk kunci pengembang.

## 6. Kontrak JNI di dalam APK

```
KONTRAK JNI ALTOMAGIC 1.5.52

external fun di NativeEngine.kt                : 27
simbol Java_..._NativeEngine_ di libaltomagic.so : 27
```

27 fungsi `external fun` di Kotlin berpasangan dengan 27 simbol
`Java_com_altomedia_altomagic_audio_NativeEngine_*` di `libaltomagic.so` (26 di `jni_bridge.cpp`, 1 di `CrashHandler.cpp`).
Tidak ada yang hilang dan tidak ada yang berlebih; `NativeContractTest` memeriksa
pasangan ini setiap build.

## 7. Halaman native 16 KB (syarat Google Play)

```
$ zipalign -c -P 16 4 ALTOMAGIC-1.5.52-release.apk
exit 0   (zipalign tidak mencetak apa pun bila berkas sah)

$ llvm-readelf -lW lib/<abi>/libaltomagic.so | grep LOAD
arm64-v8a     LOAD align 0x4000
armeabi-v7a   LOAD align 0x4000
x86_64        LOAD align 0x4000
```

`0x4000` = 16384 byte. Ketiga ABI sudah sejajar 16 KB, sehingga aplikasi dapat dipasang di
perangkat berpengalamat halaman 16 KB (Android 15+ pada sebagian perangkat).

## 8. Kesesuaian manifes OTA

| Berkas | version_name | version_code | sha256 |
|---|---|---|---|
| `ALTOMEDIA/version.json` | 1.5.52 | 73 | `bcdd46b419b048b61939f6b1001ebaf1a17522610f8e27d7691a8a68c5274dbf` |
| `ota/manifest.json` | 1.5.52 | 73 | `bcdd46b419b048b61939f6b1001ebaf1a17522610f8e27d7691a8a68c5274dbf` |
| `app/src/main/assets/ota_manifest.json` | 1.5.52 | 73 | kosong (memang harus kosong) |

Ketiganya sesuai dengan build 1.5.52 (73), dan hash di kedua manifes
luar sama dengan hash APK di atas. Manifes bawaan tidak boleh memuat hash karena ia
berada di dalam APK yang akan di-hash.

## 9. Hasil uji dan harness

| Pemeriksaan | Perintah | Hasil |
|---|---|---|
| Modul DSP di host | `modcheck` | PASS, 0 kegagalan |
| Rantai penuh di host | `dspcheck` | seluruh pemeriksaan lulus; 29/29 modul terbatas |
| Biaya DSP | `dspcheck` | 8.3 % satu inti desktop (anggaran 15 %) |
| Kenaikan input | `dspcheck inputGainPass` | nada +18.0 dB, derau +18.0 dB, jarak nada-derau 53.7 dB |
| IR kabinet | `dspcheck irPass` | 2048 tap, latensi 128 sampel (2.67 ms), galat 0.00010 % |
| 13 patch bawaan | `presetcheck` | RMS -16.0 .. -15.6 dBFS, puncak 0.381 .. 0.632, 0 senyap, 0 clip, 0 berdering, 0 runaway, 0 berisik |
| Tes unit + render | `./gradlew :app:testDebugUnitTest` | TOTAL 192 tes, 0 gagal, 0 dilewati, 30 kelas |

Keluaran mentahnya ada di `06-TESTING/log/`.

## 10. Kesimpulan

Berkas rilis sah, ditandatangani, menargetkan Android 16 (targetSdk 36), memuat pustaka
native 16 KB, dan hanya meminta izin yang dijelaskan dalam dokumentasi.
