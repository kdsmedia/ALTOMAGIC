# Verifikasi Build

Hasil pemeriksaan berkas rilis yang disertakan dalam paket ini. Semua perintah dijalankan pada 30 Desember 2026 dengan build-tools 36.0.0.

## 1. Identitas paket

```
$ aapt2 dump badging ALTOMAGIC-1.5.50-release.apk
package: name='com.altomedia.altomagic' versionCode='70' versionName='1.5.50' platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'
minSdkVersion:'26'
targetSdkVersion:'36'
application-label:'ALTOMAGIC'
launchable-activity: name='com.altomedia.altomagic.MainActivity'  label='' icon=''
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86_64'
```

## 2. Izin yang benar-benar ada di APK

```
'android.permission.RECORD_AUDIO'
'android.permission.MODIFY_AUDIO_SETTINGS'
'android.permission.INTERNET'
'android.permission.ACCESS_NETWORK_STATE'
'android.permission.VIBRATE'
'android.permission.FOREGROUND_SERVICE'
'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK'
'android.permission.POST_NOTIFICATIONS'
'android.permission.REQUEST_INSTALL_PACKAGES'
```

Sembilan izin di atas adalah izin yang diminta aplikasi. `aapt2` juga mencetak satu izin sintetis
`com.altomedia.altomagic.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; itu izin ciptaan Android Gradle Plugin
untuk `registerReceiver` (wajib sejak targetSdk 33) dan tidak terlihat oleh pengguna.

Tidak ada izin lokasi, penyimpanan, kontak, kamera, atau `QUERY_ALL_PACKAGES`.

## 3. Tanda tangan

```
$ apksigner verify --print-certs -v ALTOMAGIC-1.5.50-release.apk
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): false
Verified using v3.1 scheme (APK Signature Scheme v3.1): false
Verified using v4 scheme (APK Signature Scheme v4): false
Verified for SourceStamp: false
Number of signers: 1
Signer #1 certificate DN: CN=ALTOMEDIA, OU=Developer, O=ALTOMEDIA, L=Karawang, ST=Jawa Barat, C=ID
Signer #1 certificate SHA-256 digest: a06e4f3b78a2dd16af69cae2b1750389c8d48ec50b75578aa18e9eb662da1830
Signer #1 certificate SHA-1 digest: 30cd93d95ac8d5b1795aad6d6e59f08875a9ea66
Signer #1 certificate MD5 digest: b96d6db84a3d62adc73a1a37353caa3b
Signer #1 key algorithm: RSA
Signer #1 key size (bits): 2048
Signer #1 public key SHA-256 digest: 06c93ad5dd7614945e21a7a5b858a5e4ac1a80144d58efbeac9c8ad3e10e5af0
Signer #1 public key SHA-1 digest: aca78c76de4a3cdbea80f766414a5b74c61dad89
Signer #1 public key MD5 digest: a40eb1d6c1a567c600ff08ba66480a53
```

## 4. Hash dan ukuran

```
$ sha256sum ALTOMAGIC-1.5.50-release.apk ALTOMAGIC-1.5.50-release.aab
d905b1d130b10d78bc5c953d4f72eebdadcf1bda10c323be6cd00bb4249dee99  ALTOMAGIC-1.5.50-release.apk
348678f5939db9b724ec29a5968e83df4bc64b9097307bd3e93c2b9a25f9b6c0  ALTOMAGIC-1.5.50-release.aab

$ stat -c '%n %s byte' ALTOMAGIC-1.5.50-release.apk ALTOMAGIC-1.5.50-release.aab
ALTOMAGIC-1.5.50-release.apk 8298954 byte
ALTOMAGIC-1.5.50-release.aab 7091310 byte
```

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

`jarsigner -verify` menyatakan `jar verified` dengan peringatan bahwa sertifikat bersifat self-signed - itu normal untuk kunci pengembang.

## 6. Kontrak JNI di dalam APK

KONTRAK JNI ALTOMAGIC 1.5.50

external fun di NativeEngine.kt : 23
simbol Java_..._NativeEngine_ di libaltomagic.so : 23

23 fungsi `external fun` di Kotlin berpasangan dengan 23 simbol `Java_com_altomedia_altomagic_audio_NativeEngine_*` di `libaltomagic.so` (22 di `jni_bridge.cpp`, satu di `CrashHandler.cpp`). Tidak ada yang hilang dan tidak ada yang berlebih.

## 7. Halaman native 16 KB (syarat Google Play)

```
$ zipalign -c -P 16 4 ALTOMAGIC-1.5.50-release.apk
exit 0   (zipalign tidak mencetak apa pun bila berkas sah)

$ llvm-readelf -lW lib/<abi>/libaltomagic.so | grep LOAD
arm64-v8a    LOAD align 0x4000
armeabi-v7a  LOAD align 0x4000
x86_64       LOAD align 0x4000
```

`0x4000` = 16384 byte. Ketiga ABI sudah sejajar 16 KB, sehingga aplikasi dapat dipasang di perangkat berpengalamat halaman 16 KB (Android 15+ pada sebagian perangkat). `libc++_shared.so` bawaan NDK 27 juga sudah 16 KB pada arm64-v8a dan x86_64; armeabi-v7a tetap 4 KB karena perangkat 16 KB selalu 64-bit.

## 8. Kesesuaian manifes OTA

| Berkas | version_name | version_code | sha256 |
|---|---|---|---|
| `ALTOMEDIA/version.json` | 1.5.50 | 70 | `d905b1d130b10d78bc5c953d4f72eebdadcf1bda10c323be6cd00bb4249dee99` |
| `ota/manifest.json` | 1.5.50 | 70 | `d905b1d130b10d78bc5c953d4f72eebdadcf1bda10c323be6cd00bb4249dee99` |
| `app/src/main/assets/ota_manifest.json` | 1.5.50 | 70 | kosong (memang harus kosong) |

## 9. Hasil uji dan harness

| Pemeriksaan | Perintah | Hasil |
|---|---|---|
| Tes unit + render | `./gradlew :app:testDebugUnitTest` | 183 tes, 0 gagal |
| Modul DSP di host | `modcheck` | PASS, 0 kegagalan |
| 13 patch bawaan | `presetcheck /tmp/altomagic-presets.json` | RMS -16,0 dBFS, puncak 0,368 .. 0,615, 0 senyap/clip/berdering/runaway |

Keluaran mentahnya ada di `06-TESTING/log/`.

## 10. Kesimpulan

Berkas rilis sah, ditandatangani, menargetkan Android 16 (targetSdk 36), memuat pustaka native 16 KB, dan hanya meminta izin yang dijelaskan dalam dokumentasi.
