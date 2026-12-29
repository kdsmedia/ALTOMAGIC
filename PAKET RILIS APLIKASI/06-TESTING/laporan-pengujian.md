
# Laporan Pengujian dan Kendali Mutu

Aplikasi: ALTOMAGIC 1.5.45 (versionCode 66) - package `com.altomedia.altomagic`  
Tanggal pengujian: 29 Desember 2026  
Lingkungan: kontainer Linux tanpa KVM, JDK 21, Android SDK 36, NDK 27.0.12077973, Gradle 8.11.1, AGP 8.10.1, Robolectric 4.16.1

## 1. Ringkasan hasil

| Pemeriksaan | Cakupan | Hasil |
|---|---|---|
| Build bersih APK rilis | `app/.cxx` dan `app/build` dihapus | **lulus** |
| Build AAB rilis | `:app:bundleRelease` | **lulus** |
| Tes unit + render | 171 tes, 28 kelas | **169 lulus, 2 tes unduhan langsung gagal (TLS jsDelivr di sandbox)** |
| Lint rilis | seluruh modul | **0 error**, 103 peringatan (gaya dan locale, bukan cacat) |
| Kontrak JNI | 23 fungsi native | **23 = 23, tidak ada yang hilang** |
| Kestabilan DSP | 29 modul pada setelan ekstrem | **29/29 terbatas** |
| Level tiap pedal | 26 pedal diukur | **semua dalam -2,5 .. +7,6 dB** |
| Level 200 preset | RMS dan puncak | **-17,4 .. -16,0 dBFS, puncak maks 0,712** |
| Verifikasi APK | `aapt2`, `apksigner` | **tanda tangan sah, versi benar** |
| targetSdk Android 16 | `aapt2 dump badging` | **targetSdkVersion 36, compileSdk 36** |
| Halaman native 16 KB | `zipalign -c -P 16`, `llvm-readelf` | **sah; ketiga ABI align 0x4000** |


## 2. Bukti mentah

Seluruh keluaran asli tersimpan di folder `log/`:

| Berkas | Isi |
|---|---|
| `log/hasil-tes-unit.txt` | rincian per kelas uji: jumlah tes, gagal, waktu |
| `log/harness-dsp.txt` | keluaran `dspcheck` dan `modulelevel` |
| `log/harness-preset.txt` | keluaran `presetcheck` untuk 200 preset |
| `log/lint-release.txt` | laporan lint rilis lengkap |
| `log/kontrak-jni.txt` | daftar 23 simbol JNI dan pembandingnya dengan Kotlin |
| `log/verifikasi-apk.txt` | `aapt2 badging`, izin, `apksigner`, sha256 APK dan AAB |

## 3. Pengujian fungsional antarmuka

Tes berikut menjalankan panel sungguhan di Robolectric dengan mode grafis native, mengirim sentuhan nyata pada koordinat panel, lalu memeriksa keadaan model dan piksel hasil render.

| Perilaku | Tes penjaga |
|---|---|
| Tekan singkat footswitch menyalakan/mematikan pedal | `LayoutTest.aQuickTapBypassesThePedal` |
| Tekan lama 500 ms membuka mixer tanpa mematikan pedal | `LayoutTest.holdingAnActivePedalOpensItsMixerWithoutBypassingIt` |
| Tekan lama pada pedal mati tidak melakukan apa pun | `LayoutTest.holdingABypassedPedalStaysInert` |
| Pedal bypass menyembunyikan potensio dan tidak menerima sentuhan | `PanelRenderTest.aBypassedPedalHidesItsPotentiometers`, `bypassedPlateLosesItsKnobs` |
| Tombol POWER mematikan unit di tempat, panel tetap tampil | `ActivitySmokeTest.thePowerKeyTurnsTheUnitOffInPlace` |
| POWER tetap hidup saat unit mati, kontrol lain mati | `LayoutTest.thePowerKeyIsLiveWhileTheUnitIsOff` |
| LED POWER berputar RGB | `PanelRenderTest.thePowerLensCyclesThroughRedGreenAndBlue` |
| Label dan peringatan rute perangkat (Bluetooth menyebut 0,2-2 detik) | `AudioRouteTest.awiredRouteIsNamedAndCarriesNoWarning`, `everyBluetoothRouteIsCalledOutWithItsDelay`, `theLabelLeadsWithTheDeviceType` |
| Angka RT di kartu routing: format dan ambang kuning di atas 40 ms | `LatencyReadoutTest.theLineNamesEveryNumberTheDiagnosisNeeds`, `aLateRouteTurnsAmberAndAnIdleEngineGoesGrey` |
| Semua tombol berukuran sama, POWER lebih tinggi | `LayoutTest.everyPanelKeyIsTheSameSize` |
| Display berbingkai dan kaca menjorok ke dalam | `PanelRenderTest.theDisplayBezelAndTheKeysStandOffTheBlock` |
| Spektrum menyala saat ada sinyal | `PanelRenderTest.theSpectrumLightsUpWithSignal` |
| Fader INPUT/OUTPUT menulis pengaturan | `ActivitySmokeTest.faderDragsWriteSettings` |
| Mixer popup tidak rekursi saat ganti tipe | `DialogProbeTest.changingAPedalTypeFromItsPopupDoesNotRecurse` |
| 27 pedal dapat membuka popup tanpa galat | `DialogProbeTest.everyPedalOpensItsConsole` |
| Ketuk acak 53x37 titik tidak memicu crash | `CrashProbeTest` |
| Ukuran tampilan 0x0 sampai 104x108 tidak memicu galat gradien | `ViewSizeAuditTest` |

## 4. Pengujian pembaruan (OTA)

| Perilaku | Tes |
|---|---|
| Manifes kanal lebih baru dari build terpasang | `OtaTest.channelManifestIsNewerThanInstalledBuild` |
| Versi terbaru tidak ditawari pembaruan | `UpdateManagerTest.theCurrentBuildIsNotOfferedAnUpdate` |
| Manifes rusak di cache diabaikan | `UpdateManagerTest.aBrokenCachedManifestFallsBackToTheBundledOne` |
| Manifes bawaan cocok dengan rilis yang dipublikasikan | `UpdateManagerTest.theBundledManifestMatchesThePublishedRelease` |
| Cermin nyata menyajikan paket yang dapat dipasang | `OtaDownloadLiveTest.realMirrorServesAnInstallablePackage` |
| Paket preset dari cermin dapat dipasang | `OtaDownloadLiveTest.thePublishedPackInstallsFromTheMirror` |
| Pengunduh tidak membuka peramban | `ApkUpdaterTest` |
| Lembar pembaruan tetap menampilkan tombol unduh pada layar 360 dp | `OtaSheetFitTest` |

## 5. Pengujian audio

### 5.1 dspcheck (host, tanpa Android)

| Pemeriksaan | Ambang | Hasil |
|---|---|---|
| Level keluaran vs masukan | dalam rentang wajar | lulus |
| THD efek distorsi | < 5 % | lulus |
| Aliasing | < 1 % | lulus |
| Hum 50 Hz | 40 dB di bawah nada | **-75,4 dBFS** dengan nada -24,5 dBFS |
| Offset DC | 0 | **0,000000** |
| Sisa setelah ekor | tepat 0 | **0,00e+00** |
| Kestabilan modul ekstrem | 29/29 terbatas | **29/29** |
| Beban CPU seluruh modul | < 15 % | **5,8 %** |

### 5.2 modulelevel (level tiap pedal)

Seluruh pedal diukur dengan cara yang sama: nada gitar dipetik, satu pedal dinyalakan, RMS dan puncak dicatat terhadap baseline -32,2 dBFS. Hasil terbaru: pedal non-gain berada dalam **-2,5 .. +3,3 dB** (empat modulasi kehilangan 1,1-1,5 dB karena comb filter, sisanya dinormalisasi), sedangkan pedal gain menaikkan level sesuai fungsinya - BOOSTER +7,6, DRIVE +10,3, PREAMP +12,3, DIST +16,4, FUZZ +18,5 dB. Kolom lengkap ada di `log/harness-dsp.txt`.

### 5.3 presetcheck (200 preset)

```
silent 0  clipping 0  ringing 0  runaway 0  noisy 0  broken 0  (of 200)
```

Rentang RMS **-17,4 sampai -16,0 dBFS**, puncak maksimum **0,712**, sehingga limiter keluaran tidak bekerja terus-menerus.

## 6. Cacat yang ditemukan selama audit dan perbaikannya

| # | Cacat | Dampak | Perbaikan | Bukti |
|---|---|---|---|---|
| 1 | `Gate::process` mendeklarasikan `closeThr` tetapi tidak memakainya | gate berkedip saat nada memudar ("kretek") | histeresis benar-benar diterapkan | warning compiler hilang, `dspcheck` lulus |
| 2 | Listener Play Core tidak pernah dilepas, tanpa cabang `CANCELED` | lembar OTA menggantung bila pembaruan dibatalkan | `finishInstall()` melepas listener dan memperlakukan CANCELED sebagai gagal | lint `SwitchIntDef` hilang |
| 3 | Trim preset dikalibrasi terhadap gate lama | library -24,1..-15,0 dBFS setelah perbaikan gate | kalibrasi ulang dua aturan (RMS dan puncak) | `presetcheck` -17,4..-16,0 |
| 4 | Chorus/flanger/harmonist/ringmod masih 1,2-2,5 dB di bawah | empat pedal terasa lebih pelan | make-up dinaikkan | `modulelevel` |
| 5 | Pemetaan TONE chorus 1200..1330 Hz dan pitch 900..960 Hz | dua pedal gelap dan pelan | rentang diperlebar | `modulelevel` |
| 6 | `UpdateManager` tidak menangani kegagalan `startUpdateFlow` | tidak ada umpan balik saat alur gagal | penangan kegagalan ditambahkan | lint bersih |

## 7. Keterbatasan pengujian (jujur)

1. **Tidak ada perangkat fisik dan tidak ada emulator berakselerasi** di lingkungan ini (tanpa KVM). Karena itu:
   - Instalasi APK pada Android nyata belum dijalankan di sini.
   - Latensi audio nyata, perilaku colokan TRRS, dan kualitas dengar belum diverifikasi di sini.
   - Yang sudah diverifikasi: logika, tata letak (render bitmap 1920x1080), DSP (harness host), dan paket build.
2. **Uji coba lapangan wajib** sebelum publikasi luas: minimal satu ponsel Android 12+ dengan colokan TRRS dan satu adaptor USB-C audio.
3. Laporan ini tidak mengklaim aplikasi bebas cacat; ia mencatat apa yang diuji dan apa yang belum.

## 7a. Migrasi ke Android 16 (targetSdk 36)

| Perubahan | Penanganan | Bukti |
|---|---|---|
| Play mewajibkan targetSdk 36 | compileSdk dan targetSdk naik ke 36, build-tools 36.0.0 | `aapt2 dump badging`: `targetSdkVersion:'36'` |
| Syarat 16 KB page size | `-Wl,-z,max-page-size=16384` pada ketiga ABI | `llvm-readelf -l`: LOAD align `0x4000`; `zipalign -c -P 16` sah |
| Edge-to-edge wajib (API 35+) | immersive dipindah ke `WindowInsetsControllerCompat` + `setDecorFitsSystemWindows(false)` | `ActivitySmokeTest` (unit) dan pemeriksaan manual kode |
| Kunci orientasi diabaikan di layar besar | panel 16:9 tetap di tengah, diuji dalam potret 1080x1920 | `PanelRenderTest.panelLetterboxesInPortraitWhereAndroid16IgnoresTheOrientationLock` |
| Predictive back | `android:enableOnBackInvokedCallback="true"`, tidak ada `onBackPressed` | manifest + `ActivitySmokeTest` |

## 8. Daftar periksa sebelum unggah ke Play Store

- [x] APK dan AAB dibangun dari source yang sama
- [x] Versi dan versionCode benar (1.5.45 / 65)
- [x] Tanda tangan sah (v2, sertifikat ALTOMEDIA)
- [x] 171 tes dijalankan, 169 lulus (2 tes unduhan langsung gagal karena TLS jsDelivr di sandbox)
- [x] Lint 0 error
- [x] Aset toko lengkap (ikon 512, feature graphic, 8 tangkapan layar)
- [x] Kebijakan privasi tersedia
- [x] Deklarasi Data Safety disiapkan
- [ ] Uji dengar pada perangkat nyata (tindakan pemilik)
- [ ] Play App Signing diaktifkan saat unggah pertama (tindakan pemilik)
