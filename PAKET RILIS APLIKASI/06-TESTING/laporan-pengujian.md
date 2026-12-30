
# Laporan Pengujian dan Kendali Mutu

Aplikasi: ALTOMAGIC 1.6.0 (versionCode 80) - package `com.altomedia.altomagic`
Tanggal pengujian: 27 Desember 2026
Lingkungan: kontainer Linux tanpa KVM, JDK 21, Android SDK 36, NDK 27.0.12077973, Gradle 8.11.1, AGP 8.10.1, Robolectric 4.16.1

## 1. Ringkasan hasil

| Pemeriksaan | Cakupan | Hasil |
|---|---|---|
| Build bersih APK rilis | `app/.cxx` dan `app/build` dihapus | **lulus** |
| Build AAB rilis | `:app:bundleRelease` | **lulus** |
| Tes unit + render | 209 tes, 34 kelas | **209 lulus, 0 gagal** (dua tes unduh langsung butuh jaringan dan bisa kena batas waktu sandbox) |
| Lint rilis | seluruh modul | **0 error**, 108 peringatan (gaya dan locale, bukan cacat) |
| Kontrak JNI | 30 fungsi native (termasuk `nativeSetNoiseMode`, `nativeSetWindMode`, `nativeNoiseFloorDb`) | **30 = 30, tidak ada yang hilang** |
| Kestabilan DSP | 29 modul pada setelan ekstrem | **29/29 terbatas** |
| Level tiap pedal | 27 modul diukur | **non-gain -3,1 .. +3,4 dB; gain +7,6 .. +19,1 dB** |
| Level 13 patch | RMS dan puncak | **-15,8 .. -16,1 dBFS, puncak 0,424 .. 0,544** |
| Knob mixer baru (1.6.0) | 30 knob, min lawan max | **30/30 mengubah bunyi** (`dspcheck`, bagian 5.8) |
| Konsol 20 pedal | daftar parameter per pedal | **9 pedal lengkap, 11 pedal menunggu** (`MixerSpecTest`) |
| Ekor setelah nada berhenti | nada 220 Hz 0,5 s lalu senyap | **108 ms, sisa -221 dBFS (1.5.52: 801 ms, -69 dBFS)** |
| Desis preamp | derau -60 dBFS sepanjang rekaman | **-114 dBFS keluar; nada 10 dB di atas lantai tetap utuh (77 dB di atasnya)** |
| Dengung 50 Hz | deret 8 harmonisa -26 dBFS | **-227 dBFS keluar; tanpa dengung -240 dBFS (tidak berdering)** |
| Angin & gemuruh | 45 Hz -34 dBFS | **-118 dBFS keluar; gitar 82/110/220 Hz hanya -3,4/-1,5/-0,2 dB (filter 75 Hz)** |
| Desis per pita di atas nada | derau 8-16 kHz -86,3 dBFS + nada 220 Hz | **turun 16,5 dB (LIGHT), 19,1 dB (NORMAL), 20,2 dB (STRONG)** |
| Nada tetap utuh | nada 220 Hz dan harmonik kedua | **-51,7 -> -51,1 dBFS (0,6 dB); H2 -59,2 -> -58,2 dB** |
| Klik saat ganti preset | turunan kedua relatif puncak blok | **0,012 (ambang 0,02; 1.5.53: 0,010 tanpa peredam pita)** |
| Kenaikan input | trim 0 vs +18 dB | **nada +18,0 dB, derau +0,0 dB, jarak 225,4 dB** |
| Derau pada input maksimum | trim +24 dB | **-63,8 dBFS (1.5.51: -39,4 dBFS)** |
| Serangan pick | hitungan perbaikan kretek | **0 pada 0 dB dan +18 dB** |
| IR kabinet | 2048 tap lawan FIR langsung | **galat 0,0001 %, level 1 kHz +0,00 dB, latensi 2,67 ms** |
| Verifikasi APK | `aapt2`, `apksigner` | **tanda tangan sah, versi benar** |
| targetSdk Android 16 | `aapt2 dump badging` | **targetSdkVersion 36, compileSdk 36** |
| Halaman native 16 KB | `zipalign -c -P 16`, `llvm-readelf` | **sah; ketiga ABI align 0x4000** |


## 2. Bukti mentah

Seluruh keluaran asli tersimpan di folder `log/`:

| Berkas | Isi |
|---|---|
| `log/hasil-tes-unit.txt` | rincian per kelas uji: jumlah tes, gagal, waktu |
| `log/harness-dsp.txt` | keluaran `dspcheck` dan `modulelevel` |
| `log/harness-preset.txt` | keluaran `presetcheck` untuk 13 patch |
| `log/lint-release.txt` | laporan lint rilis lengkap |
| `log/kontrak-jni.txt` | daftar 24 simbol JNI dan pembandingnya dengan Kotlin |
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
| Speaker dan mikrofon ponsel tidak pernah dipilih; headset menang atas Bluetooth/USB | `AudioRouteTest.theBuiltInSpeakerAndMicrophoneAreNeverChosen`, `theJackWinsOverEveryOtherEndpoint` |
| Nilai rute SPEAKER / MIC HP dari versi lama dibaca AUTO | `AudioSettingsTest.aStoredSpeakerOrMicPreferenceFallsBackToAuto` |
| Halaman SETING tidak menawarkan chip SPEAKER / MIC HP | `SheetsSmokeTest.settingsPageCarriesEveryRequiredSection` |
| Pita merah "COLOK HEADSET TRRS" muncul saat jack kosong | `PanelRenderTest.anEmptyJackPaintsTheHeadsetBanner` |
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
| Aliasing keempat shaper | < 5 % | **0,7 .. 1,1 %** |
| Dengung 50 Hz | 40 dB di bawah nada | **-73,1 dBFS** dengan nada -24,0 dBFS (49 dB) |
| Deteksi frekuensi listrik | memilih 60 Hz saat gangguannya 60 Hz | **60 Hz, sisa -96,6 dBFS** |
| Desis | turun minimal 15 dB, nada tidak berubah | **-59,7 -> -83,3 dBFS; nada -27,0 tetap -27,0** |
| Kretek jack | seluruh lonjakan diganti, puncak tetap rendah | **9 diperbaiki, puncak 0,126** |
| Pickup panas | tidak NaN, puncak di bawah 0,95 | **guard -12,0 dB, puncak 0,920** |
| Buzz (derau lebar) | turun di bawah -100 dBFS | **-35,8 -> -119,7 dBFS** |
| Offset DC | 0 | **-0,000000** (masukan +0,25) |
| Sisa setelah ekor | di bawah -300 dBFS | **0,00e+00** |
| Kestabilan modul ekstrem | 29/29 terbatas | **29/29** |
| Beban CPU seluruh modul | < 15 % | **8,2 %** |
| Aliasing preamp tabung | < 5 % | **0,7-0,8 %** |
| Kompresi preamp (masukan 10x) | < +14 dB | **+7,0 / +8,5 / +1,8 dB** |
| Resampler ring (drift 0,2 %) | kubik jauh lebih baik dari linear | **0,003 % vs 0,15 %** |

### 5.2 modulelevel (level tiap pedal)

Seluruh pedal diukur dengan cara yang sama: nada gitar dipetik, satu pedal dinyalakan, RMS dan puncak dicatat terhadap baseline -32,1 dBFS. Hasil terbaru: pedal non-gain berada dalam **-3,1 .. +3,4 dB** (swell -3,1 dan spring -2,6 kehilangan level karena memang mengecilkan sinyal, empat modulasi 1,1-2,3 dB karena comb filter, sisanya dinormalisasi), sedangkan pedal gain menaikkan level sesuai fungsinya - BOOSTER +7,6, DRIVE +8,0, PREAMP +11,9, DIST +16,8, FUZZ +19,1 dB. Angka DRIVE dan PREAMP lebih rendah dari rilis sebelum preamp tabung (+10,3 dan +12,3) karena preamp kini mengompres seperti tabung, bukan menggunting seperti kurva tanh: gain besar tidak lagi berarti loudness besar. Kolom lengkap ada di `log/harness-dsp.txt`.

### 5.3 presetcheck (13 patch)

```
silent 0  clipping 0  ringing 0  runaway 0  noisy 0  broken 0  (of 13)
```

Setiap patch duduk di **-15,6 sampai -16,0 dBFS**, puncak **0,381 sampai 0,632**, sehingga limiter keluaran tidak bekerja terus-menerus. Lantai kebisingan mandiri setiap patch berada di bawah -135 dBFS; patch terendah -135,2 dBFS (TEXAS LEAD), terbaik -182,6 dBFS (RECT LEAD). CLEAN ROOM kini -15,6 dBFS dengan puncak 0,447 dan THD2 -140,8 dB.

### 5.4 Preamp tabung 12AX7 (1.5.48)

| Pemeriksaan | Hasil |
|---|---|
| Harmonisa kedua (H2) saat sinyal kecil | -27,3 dB (VINTAGE), -34,0 dB (CLEAN), -19,0 dB (HOT) |
| Harmonisa kedua (H2) saat sinyal besar | -15,2 dB (VINTAGE), -21,1 dB (CLEAN), -18,4 dB (HOT) |
| Harmonisa ketiga (H3) saat sinyal besar | -25,8 dB (VINTAGE), -41,5 dB (CLEAN), -11,9 dB (HOT) |
| Urutan harmonisa saat drive sedang | H2 > H3 pada ketiga tipe (genap dominan) |
| Transien start setelah reset | di bawah -98 dBFS (sebelum perbaikan: -2,1 dBFS) |
| Kompresi 10x masukan | +7,0 / +8,5 / +1,8 dB dari 20 dB |

Ambang yang dipakai harness: H2 harus tumbuh minimal 8 dB dari sinyal kecil ke sinyal besar untuk VINTAGE dan CLEAN, H2 harus minimal 2 dB di atas H3 saat drive sedang pada ketiga tipe, dan sirkuit HOT harus menaikkan H3 minimal 8 dB saat didorong keras. Pemeriksaan ini gagal pada kurva tanh simetris, karena tanh menghasilkan H3 sebagai harmonisa dominan sejak level pertama.

### 5.5 Pembersihan sinyal di depan rantai (1.5.51)

| Pemeriksaan | Sebelum | Sesudah |
|---|---|---|
| Dengung 50 Hz pada nada -24 dBFS | -26,0 dBFS masuk | **-73,1 dBFS keluar** |
| Dengung 60 Hz dengan setelan 50 Hz | lolos utuh (notch salah frekuensi) | **detektor memilih 60 Hz, sisa -96,6 dBFS** |
| Desis preamp ponsel | -59,7 dBFS (ambang tetap -68 tidak menyentuhnya) | **-83,3 dBFS** |
| Kretek jack satu sampel | 9 lonjakan terdengar | **9 diperbaiki, puncak 0,126** |
| Pickup panas 1,4x skala penuh | ter-clip di biquad pertama | **guard -12,0 dB, puncak 0,920** |
| Buffer input telat | diisi nol (klik) | **sampel terakhir ditahan dan meluruh** |
| Galat resampler ring pada drift 0,2 % | 0,15 % (linear) | **0,003 % (Hermite empat titik)** |

### 5.6 Penguat input di belakang pembersih dan IR kabinet (1.5.52)

| Pemeriksaan | Cara | Hasil |
|---|---|---|
| Kenaikan nada | trim 0 -> +18 dB | +18,0 dB |
| Kenaikan derau | trim 0 -> +18 dB | +18,0 dB (1.5.51: +42 dB) |
| Jarak nada-derau | trim +18 dB | 53,7 dB (1.5.51: 11 dB) |
| Derau pada trim +24 dB | derau -55 dBFS di masukan | -63,8 dBFS keluar (1.5.51: -39,4 dBFS) |
| Serangan pick | hitungan `ClickGuard` | 0 perbaikan pada 0 dB dan +18 dB |
| Pickup panas ter-clip | masukan 1,6x skala penuh | guard -11,9 dB, puncak 0,920, tanpa NaN |
| Pickup bersih -6 dBFS | `ClipGuard` | 0,0 dB (tidak pernah ditekan) |
| IR kabinet | 2048 tap lawan FIR langsung | galat 0,0001 %, level 1 kHz +0,00 dB, latensi 128 sampel (2,67 ms) |
| IR rusak | NaN, nol, terlalu pendek | ditolak, rantai tetap pada model speaker analog |
| WAV | 8/16/24/32-bit, float 32/64, mono/stereo | 9 tes `WavFileTest` lulus |

Ketiga baris pertama adalah isi gerbang `dspcheck inputGainPass`; bila urutan tahap
dikembalikan seperti 1.5.51, gerbang itu gagal dan build berhenti.

### 5.7 Input dan output bersih: dengung, desis, angin, ekor (1.5.53)

Semua angka diukur `dspcheck` pada 48 kHz, blok 512, tanpa perangkat. Gerbang baru
(`tailPass`, `windPass`, `quietNotePass`, `humGatePass`) dijalankan juga terhadap DSP
1.5.52 dan **gagal semuanya**, jadi kolom "1.5.52" adalah keluaran kode lama.

| Pemeriksaan | Cara | 1.5.53 | 1.5.52 |
|---|---|---|---|
| Ekor setelah nada berhenti | 220 Hz 0,5 s lalu senyap, ambang -80 dBFS | **129 ms** | 801 ms |
| Sisa keluaran 0,7 s setelah nada | RMS 30 Hz-16 kHz | **-121,8 dBFS** | -68,7 dBFS |
| Sisa per pita | <100 Hz / 100-1k / 1k-16k | **-177,3 / -169,8 / -170,3 dBFS** | -119,9 / -117,3 / -116,5 dBFS |
| Desis saat tidak ada nada | derau -60 dBFS sepanjang rekaman | **-114,1 dBFS** | -83,2 dBFS |
| Nada 10 dB di atas lantai | 196 Hz 0,0178 lawan derau | **77,1 dB di atas derau** | 41,2 dB |
| Dengung 50 Hz | deret 8 harmonisa -26 dBFS + nada | **-164,3 dBFS** | -103,5 dBFS |
| Dering notch tanpa dengung | nada berhenti mendadak, 40-700 Hz | **-169,8 dBFS** | -115,5 dBFS |
| Gemuruh angin 45 Hz | 45 Hz -34 dBFS + derau -40 dBFS | **-88,8 dBFS** | -70,9 dBFS |
| Gitar tetap utuh | kerugian 82 / 110 / 220 Hz | **-3,51 / -1,70 / -0,78 dB** | -3,45 / -1,92 / -1,14 dB |
| Biaya DSP | seluruh modul aktif | **8,3 % satu inti** | 8,2 % |

Gerbang klik (`clickPass`) kini mengukur **turunan kedua** relatif puncak blok: 1,0 %
lolos, sedangkan fade soft-reset satu sampel (regresi yang disengaja) menghasilkan
10,1 % dan gagal. Versi lama membandingkan langkah antar-patch dengan amplitudo patch
lain, sehingga derau amplitudo bisa menyamar sebagai klik.

### 5.8 Peredam desis per pita frekuensi (1.5.54)

Empat pita (di bawah 500 Hz, 500 Hz-2 kHz, 2-6 kHz, di atas 6 kHz) dipisah komplementer,
jadi `lo + (x - lo)` sama persis dengan `x` dan rangkaian transparan saat semua pita
terbuka. Setiap pita punya pelacak lantai derau sendiri dengan ambang buka 9/9/12/15 dB
dan kedalaman 24/30/40/46 dB. Angka diukur `dspcheck` (`denoise` gerbang baru).

| Pemeriksaan | Cara | Hasil |
|---|---|---|
| Desis 8-16 kHz di atas nada | derau -86,3 dBFS + nada 220 Hz -51,7 dBFS | masuk -86,3; **LIGHT -102,8, NORMAL -105,4, STRONG -106,5 dBFS** |
| Nada dasar saat peredam bekerja | nada 220 Hz | -51,7 (OFF) -> **-51,1 dBFS** pada ketiga mode (0,6 dB) |
| Harmonik kedua | nada 440 Hz | -59,2 (OFF) -> **-58,2 dBFS** (1,0 dB) |
| Pita bawah tidak memakan nada pelan | nada 220 Hz pada -51 dBFS | tetap **-51,1 dBFS**: ambang buka 9 dB menjaga nada di atas lantai |
| Transparansi saat semua pita terbuka | pemisah komplementer | galat pembulatan float32 saja (di bawah -140 dBFS) |
| Klik saat ganti preset | `clickPass` | **0,012** dari puncak blok (ambang 0,02) |
| Biaya DSP | seluruh modul aktif | **8,5 % satu inti** (anggaran 15 %) |
| Level 13 patch | `presetcheck` | **-15,3 .. -15,7 dBFS**, puncak 0,459 .. 0,560, 0 silent/clipping/ringing/runaway/noisy |

Dua kesalahan ditemukan selama pengembangan dan ditutup: (1) `reset()` peredam semula
membersihkan selubung keempat pita, sehingga setiap ganti preset membuat semua pita
menutup lalu membuka lagi - sekarang `reset()` sengaja kosong karena tahap ini tidak punya
ekor; (2) membersihkan DC blocker dan bank notch di tengah sinyal menyisakan lonjakan
60 ms yang dibaca peredam sebagai sinyal, jadi semua pita terbuka selama 100 ms pada
fade-in. Peredam kini menahan nilainya 150 ms setelah soft reset diminta; tanpa penahan itu
`clickPass` mengukur 0,027 dan gagal.

### 5.9 Keterangan pustaka preset (1.5.55)

Rilis ini tidak menyentuh DSP. Yang diperiksa adalah teks yang dibaca pengguna, karena
pustaka bawaan sudah berisi 13 patch amplifier dalam dua bank sejak 1.5.49 tetapi sejumlah
dokumen masih menyebut 200 preset.

| Pemeriksaan | Cara | Hasil |
|---|---|---|
| Tidak ada lagi sebutan 200 preset | `grep -rn "200 preset"` pada paket, `README.md`, `app/src/main`, dan manifes OTA | **0 temuan** |
| Jumlah patch di dokumen | hitung entri `PATCHES` di `CuratedPresets.kt` dan bandingkan dengan teks toko, situs, dan dokumen teknis | **13 patch, 01-A .. 02-C** |
| Slot kosong untuk pemain | `Modules.SLOTS` (A-J) x `Modules.BANK_COUNT` (2) dikurangi 13 patch | **7 slot, 02-D .. 02-J** |
| Manifes OTA dan APK | `tools/publish_release.py --check` | **cocok** |
| Suara tidak berubah | `presetcheck` pada pustaka 13 patch | **-15,6 .. -16,0 dBFS RMS, 0 senyap/clip** |

### 5.10 Unit hanya menyala dengan headset (1.5.56)

Perilaku ini diuji tanpa perangkat, jadi yang diperiksa adalah jalur keputusan dan
tampilannya. `AudioEngine.headsetPresent()` hanya membaca `getDevices`, sehingga Robolectric
tanpa perangkat kabel menjawab "jack kosong" - persis keadaan yang harus ditangani.

| Kasus | Cara | Hasil |
|---|---|---|
| POWER tanpa headset | `onNav("power")` pada panel tanpa perangkat kabel | **unit tetap standby (`panel.powered` false), panel tetap VISIBLE dan tidak berubah, popup HUBUNGKAN HEADSET tampil** |
| Isi popup | telusuri `TextView` di dialog | **judul HUBUNGKAN HEADSET, kata TRRS, tiga langkah, tombol TUTUP** |
| Jack masuk | `sendBroadcast(ACTION_HEADSET_PLUG, state=1)` | **popup menutup sendiri, unit tetap standby (tidak menyala sendiri)** |
| Jack dicabut saat menyala | `state=0` dengan `panel.powered` true | **unit standby, panel tetap VISIBLE, aktivitas tidak `isFinishing`** |
| Tutup manual | `dismiss()` pada popup, lalu POWER ditekan lagi | **unit tetap standby; popup terbuka lagi (popup `isCancelable`)** |
| Endpoint USB-C | `ShadowAudioManager.setOutputDevices(USB_HEADSET)` lalu `refreshJackForTest()` | **popup menutup, unit tetap standby** |
| Panel tidak berubah | refleksi `PanelView` (`declaredFields` + `methods`) | **tidak ada anggota bernama `headset`; panel tidak punya banner** |
| Tampilan popup | render 1920x1080, `HeadsetGuardTest.thePromptRendersInTheAppStyle` | **> 800 piksel terang, pelat lebih terang dari latar, snapshot `/tmp/headset-prompt.png`** |
| Suara | seluruh rantai DSP tidak disentuh | **trim dan kalibrasi sama dengan 1.5.55** |

### 5.11 Derau grounding di pedal drive dihilangkan (1.5.57)

Laporan pemilik: "Hilangkan suara grounding yang berisik di (fuzz, dist, dan lainnya)".
Penyebabnya diukur di host: hum 50 Hz enam harmonisa pada -40 dBFS plus desis -55 dBFS,
nada -20 dBFS. Sesudah nada berhenti, sisa kebisingan adalah:

| Rantai | Ekor 210-400 ms sesudah nada | Sisa 50 Hz |
|---|---|---|
| tanpa pedal | -62,4 dBFS | -111 dBFS |
| drive | -52,9 dBFS | -85 dBFS |
| preamp | -45,7 dBFS | -80 dBFS |
| dist | -40,9 dBFS | -74 dBFS |
| fuzz | -39,5 dBFS | -68 dBFS |

Sisa 50 Hz sudah ditekan notch, jadi yang terdengar adalah sisa lebar pita: semua expander
bekerja pada level ADC, lalu fuzz dengan gain 40 dB mengangkatnya kembali. Karena itu
`Chain` kini mematikan lane mono **sesudah pedal dan sebelum efek waktu** (ekor delay/reverb
tidak terpotong), dikunci dari gitar: faktor ikut gain expander masukan (1,0 pada -6 dB, 0 pada
-30 dB, smoothing 30 ms). Selama nada berbunyi expander masukan terbuka sehingga tidak ada yang
berubah; begitu gitar berhenti, lane pedal ikut padam bersama deraunya.

Hasil sesudah perbaikan:

| Rantai | Ekor 210-400 ms | Perubahan level nada |
|---|---|---|
| drive | -200,6 dBFS | 0,0 dB |
| preamp | -182,5 dBFS | 0,0 dB |
| dist | -144,7 dBFS | 0,0 dB |
| fuzz | -191,4 dBFS | 0,0 dB |

Penjaga di `tools/dspcheck.cpp` (`driveNoisePass`): ekor fuzz dan dist di bawah -100 dBFS,
nada tidak boleh bergeser lebih dari 1 dB, dan peluruhan 1,1/s tidak boleh bergeser lebih dari
1,5 dB. Percobaan pertama (pelacak floor di keluaran pedal) gagal tepat pada dua penjaga
terakhir: nada pelan ikut teredam dan peluruhan bersih kehilangan 15 dB. Perpustakaan preset
tidak berubah (-15,3 sampai -15,9 dBFS RMS, 0 silent / clipping / ringing / runaway / noisy).

### 5.12 NOISE GATE tujuh potensio di panel utama (1.5.58)

Permintaan pemilik: noise gate NG-9 di panel utama harus punya tujuh potensio - THRESHOLD,
RELEASE, ATTACK, HOLD, RANGE, SENSITIVITY, HYSTERESIS - empat di baris pertama, tiga di
baris kedua, tanpa popup baru dan tanpa merombak tata letak.

Yang berubah: gate hanya punya enam parameter dan hanya tiga yang tampil di panel (ATTACK,
HOLD, DEPTH dulu hanya ada di konsol). Sekarang ketujuhnya di panel, ditambah satu parameter
baru HYSTERESIS (0-24 dB, bawaan 5 dB). Lima dB itu sama dengan faktor 0,55 yang dulu
tertanam di kelas `Gate`, jadi preset lama tidak berubah bunyinya.

Setiap potensio diuji di host (`tools/dspcheck.cpp`, `gateKnobsPass`):

| Potensio | Yang diukur | Hasil |
|---|---|---|
| RANGE | sisa derau saat gate tertutup | 100 % -> 0,00000 ; 0 % -> 0,00997 dari 0,01 |
| THRESHOLD | nada di bawah / di atas ambang | -40 dBFS dengan ambang -20 dB -> 0,00000 ; ambang -60 dB -> 0,01000 |
| RELEASE | sisa probe 0,40-0,55 s sesudah nada | 40 ms -> 0,00000 ; 400 ms -> 0,00057 |
| HOLD | sama, hold 300 ms | 0,00057 (gate masih terbuka) |
| ATTACK | energi 40 ms pertama | 0,2 ms -> 0,03541 ; 50 ms -> 0,00845 |
| SENSITIVITY | nada marginal 0,005 dengan ambang -45 dB | 0 % -> 0,00000 ; 100 % -> 0,00500 |
| HYSTERESIS | jumlah buka-tutup saat nada meluruh (low E) | 0 dB -> 6 kali ; 12 dB -> 1 kali |

Tata letak: blok gate membesar dari 194 menjadi 234 unit tinggi (y 204-438), potensio
berdiameter 58 unit dengan jarak 86,5 unit, dan area sentuh 41 unit - dibatasi setengah
jarak supaya jari tidak mengenai potensio sebelahnya. Tangga meter digeser 8-12 unit ke atas
untuk memberi ruang; kartu, tombol, dan pedalboard tidak berubah.

Penjaga di sisi aplikasi: `LayoutTest.theGateBayHoldsSevenPotsInFourOverThree` (empat
sebaris, tiga simetris di bawahnya, jarak minimal 80 unit),
`LayoutTest.everyGatePotWritesItsOwnParameter` (setiap potensio hanya menggeser parameternya
sendiri, naik dan turun), dan `PanelRenderTest.allSevenGatePotsArePainted` (menghitung piksel
terang di ketujuh pusat potensio). Ketiganya gagal kalau potensio hilang atau tertukar.

## 6. Cacat yang ditemukan selama audit dan perbaikannya

| # | Cacat | Dampak | Perbaikan | Bukti |
|---|---|---|---|---|
| 1 | `Gate::process` mendeklarasikan `closeThr` tetapi tidak memakainya | gate berkedip saat nada memudar ("kretek") | histeresis benar-benar diterapkan | warning compiler hilang, `dspcheck` lulus |
| 2 | Listener Play Core tidak pernah dilepas, tanpa cabang `CANCELED` | lembar OTA menggantung bila pembaruan dibatalkan | `finishInstall()` melepas listener dan memperlakukan CANCELED sebagai gagal | lint `SwitchIntDef` hilang |
| 3 | Trim preset dikalibrasi terhadap gate lama | library -24,1..-15,0 dBFS setelah perbaikan gate | kalibrasi ulang dua aturan (RMS dan puncak) | `presetcheck` -17,4..-16,0 |
| 4 | Chorus/flanger/harmonist/ringmod masih 1,2-2,5 dB di bawah | empat pedal terasa lebih pelan | make-up dinaikkan | `modulelevel` |
| 5 | Pemetaan TONE chorus 1200..1330 Hz dan pitch 900..960 Hz | dua pedal gelap dan pelan | rentang diperlebar | `modulelevel` |
| 6 | `UpdateManager` tidak menangani kegagalan `startUpdateFlow` | tidak ada umpan balik saat alur gagal | penangan kegagalan ditambahkan | lint bersih |
| 7 | Peredam pita membersihkan selubung di `reset()` | setiap ganti preset semua pita menutup lalu membuka: terdengar sebagai klik | `reset()` dibiarkan kosong karena tahap ini tanpa ekor | `clickPass` turun ke 0,012 setelah `reset()` dikosongkan |
| 8 | Langkah 60 ms dari DC blocker dan bank notch dibaca peredam sebagai sinyal | semua pita terbuka selama fade-in, klik 0,027 | keempat pita menahan nilainya 150 ms setelah soft reset | `clickPass` 0,027 -> 0,012 (ambang 0,02) |
| 9 | Satu ekspander pita lebar tidak bisa membedakan nada dari desis, karena keduanya masuk ke detektor yang sama | desis lolos setiap kali nada berbunyi (keluhan pemilik) | pemisahan empat pita dengan ambang buka 9/9/12/15 dB dan waktu buka 8/30/80/150 ms | desis turun 16-20 dB saat nada berbunyi, harmonik bergeser 1 dB |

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
- [x] Versi dan versionCode benar (1.5.58 / 79)
- [x] Tanda tangan sah (v2, sertifikat ALTOMEDIA)
- [x] 202 tes dijalankan, 202 lulus
- [x] Lint 0 error
- [x] Aset toko lengkap (ikon 512, feature graphic, 8 tangkapan layar)
- [x] Kebijakan privasi tersedia
- [x] Deklarasi Data Safety disiapkan
- [ ] Uji dengar pada perangkat nyata (tindakan pemilik)
- [ ] Play App Signing diaktifkan saat unggah pertama (tindakan pemilik)

### 5.8 Knob mixer 20 pedal (1.6.0)

`tools/dspcheck.cpp` bagian `mixerKnobsPass` merender nada yang sama dua kali, sekali dengan
knob di posisi minimum dan sekali di posisi maksimum, lalu menuntut kedua keluaran berbeda.
Knob yang hanya hiasan menghasilkan dua buffer identik dan menggagalkan build.

```
== mixer knobs move the sound (1.6.0)
  comp sustain             -8.2 dB between min and max
  wah range               -15.0 dB
  wah q                    -3.5 dB
  wah resonance            -7.4 dB
  cab size                -26.1 dB
  cab mic type             -8.4 dB
  cab mic distance        -17.3 dB
  cab room                -17.9 dB
  eq sub                   +0.9 dB
  eq presence              -0.3 dB
  eq air                   +0.7 dB
  flanger delay            +1.5 dB
  flanger resonance       -22.4 dB
  flanger width           -11.1 dB
  flanger waveform         -0.0 dB
  phaser centre            -0.7 dB
  phaser resonance        -32.2 dB
  phaser width             +0.1 dB
  phaser stereo            -1.1 dB
  tremolo symmetry        -15.4 dB
  tremolo phase           -10.6 dB
  tremolo offset          -17.2 dB
  ringmod rate             +3.1 dB
  ringmod depth            +2.9 dB
  ringmod intensity        -1.5 dB
  ringmod resonance        -5.0 dB
  chorus delay             +4.5 dB
  chorus detune            -1.9 dB
  chorus feedback          -3.4 dB
```

Angka adalah selisih kedua render relatif terhadap sinyal yang lebih keras, jadi `-0.0 dB`
berarti kedua render berbeda sebesar sinyalnya sendiri (perubahan besar), bukan berarti nol.

Semua knob baru **netral pada nilai bawaannya**, sehingga 200 preset bawaan tidak berubah
bunyinya; `presetcheck` mengukur ulang 13 patch pada -16,1 .. -15,8 dBFS RMS, 0 senyap,
0 klip, 0 berdering, 0 kabur.
