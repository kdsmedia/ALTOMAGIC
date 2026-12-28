
# Verifikasi Build

Hasil pemeriksaan berkas rilis yang disertakan dalam paket ini. Semua perintah dijalankan pada 28 Desember 2026.

## 1. Identitas paket

```
$ aapt2 dump badging ALTOMAGIC-1.5.43-release.apk
package: name='com.altomedia.altomagic' versionCode='64' versionName='1.5.43'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'ALTOMAGIC'
launchable-activity: name='com.altomedia.altomagic.MainActivity'
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86_64'
```

## 2. Izin yang benar-benar ada di APK

```
uses-permission: android.permission.RECORD_AUDIO
uses-permission: android.permission.MODIFY_AUDIO_SETTINGS
uses-permission: android.permission.INTERNET
uses-permission: android.permission.ACCESS_NETWORK_STATE
uses-permission: android.permission.VIBRATE
uses-permission: android.permission.FOREGROUND_SERVICE
uses-permission: android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK
uses-permission: android.permission.POST_NOTIFICATIONS
uses-permission: android.permission.REQUEST_INSTALL_PACKAGES
```

Tidak ada izin lokasi, penyimpanan, kontak, kamera, atau `QUERY_ALL_PACKAGES`.

## 3. Tanda tangan

```
$ apksigner verify --print-certs -v ALTOMAGIC-1.5.43-release.apk
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
Signer #1 certificate DN: CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID
Signer #1 certificate SHA-256 digest: a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830
Signer #1 key algorithm: RSA
Signer #1 key size (bits): 2048
```

## 4. Hash

```
$ sha256sum ALTOMAGIC-1.5.43-release.apk ALTOMAGIC-1.5.43-release.aab
6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786  ALTOMAGIC-1.5.43-release.apk
34d549e1e383a5eed7dd713314259cefa95a49ff351dba30b01fb115cedd3ca9  ALTOMAGIC-1.5.43-release.aab
```

## 5. Struktur AAB

```
BundleConfig.pb
base/manifest/AndroidManifest.xml
base/dex/classes.dex
base/lib/arm64-v8a/libaltomagic.so
base/lib/armeabi-v7a/libaltomagic.so
base/lib/x86_64/libaltomagic.so
```

`jarsigner -verify` menyatakan `jar verified` dengan peringatan bahwa sertifikat bersifat self-signed - itu normal untuk kunci pengembang.

## 6. Kontrak JNI di dalam APK

22 fungsi `external fun` di Kotlin berpasangan dengan 22 simbol `Java_com_altomedia_altomagic_audio_NativeEngine_*` di `libaltomagic.so`. Tidak ada yang hilang.

## 7. Kesesuaian manifes OTA

| Berkas | version_name | version_code | sha256 |
|---|---|---|---|
| `ALTOMEDIA/version.json` | 1.5.43 | 64 | `6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786` |
| `ota/manifest.json` | 1.5.43 | 64 | `6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786` |
| `app/src/main/assets/ota_manifest.json` | 1.5.43 | 64 | kosong (memang harus kosong) |

## 8. Kesimpulan

Berkas rilis sah, ditandatangani, memuat versi yang benar, dan hanya meminta izin yang dijelaskan dalam dokumentasi.
