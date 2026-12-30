# Optimasi Performa Panel ALTOMAGIC 1.5.46

Dokumen ini mencatat audit performa yang dilakukan pada kode aplikasi yang sebenarnya,
temuan yang terukur, perubahan yang dikerjakan, hasil pengukuran sebelum dan sesudah, serta
batas pengukuran yang harus diketahui pembaca. Semua angka di sini berasal dari pengukuran
di sandbox Linux dengan Robolectric, **bukan** dari pengukuran di perangkat fisik.

## 1. Ruang lingkup

Yang diukur dan dioptimasi hanya jalur yang benar-benar berjalan di aplikasi ini:

| Bagian | Berkas | Baris |
|---|---|---|
| Panel 1920x1080 (seluruh gambar panel) | `ui/PanelView.kt` | 3.097 |
| Activity utama, preset, OTA | `MainActivity.kt` | 995 |
| Popup konsol pedal | `ui/ModuleSheet.kt` | 645 |
| Sumber kebenaran knob & pedal | `model/Modules.kt` | 609 |
| Halaman SETING | `ui/SettingsSheet.kt` | 592 |
| Lembar pembaruan | `ui/OtaSheet.kt` | 407 |
| Pemeriksa pembaruan | `ota/UpdateManager.kt` | 405 |
| Jembatan mesin audio (Kotlin) | `audio/AudioEngine.kt` | 388 |

Mesin DSP native (`cpp/`) **tidak diubah** pada rilis ini. Batas pemakaian CPU DSP sudah
diukur oleh `tools/dspcheck.cpp` (di bawah 15% satu inti desktop) dan angka per perangkat
tidak bisa diambil dari sandbox ini tanpa perangkat.

## 2. Metode

1. **Membaca jalur gambar.** `PanelView.onDraw` dipanggil sekitar 30 kali per detik. Setiap
   pemanggilan menggambar: lapisan latar (cache bitmap), LCD, meter, spektrum, fader, 20-27
   saklar pedal, LED, dan halo tombol POWER.
2. **Menghitung objek yang dibuat per frame.** Setiap `RadialGradient`, `LinearGradient`,
   `Path()` dan `RectF()` baru adalah objek Java yang harus dialokasikan lalu dibuang
   (sampah). Di perangkat, sampah itu dibayar sebagai jeda GC - itulah "stutter" yang
   terasa pada ponsel kelas bawah.
3. **Menghitung alokasi byte per frame secara langsung.** Tes `PanelPerfTest` mengukur
   `getThreadAllocatedBytes` milik JVM (lewat refleksi, karena stub Android SDK tidak
   membawa `java.lang.management`) selama 120 frame. Angka inilah yang dipakai sebagai
   bukti sebelum/sesudah.
4. **Menjaga tampilan tidak berubah.** Tes membandingkan hasil gambar jalur cache dengan
   jalur kode langsung: jumlah piksel hijau LED dan rata-rata RGB seluruh panel harus sama
   dalam toleransi kecil.

## 3. Temuan

| # | Temuan | Bukti | Dampak |
|---|---|---|---|
| 1 | `drawLed` membuat 2 `RadialGradient` untuk setiap LED, dipanggil untuk setiap pedal | 20 pedal x 2 = **40 shader per frame** | sampah ~1200 objek/detik pada 30 fps |
| 2 | `drawPowerLed` membuat `Path()` + `RadialGradient` setiap frame | 2 objek x 30 fps | sampah 60 objek/detik, plus kerja Skia menyusun ulang path |
| 3 | `renderStatic()` selalu `Bitmap.createBitmap(1920, 1080)`, juga 3 bitmap metal saklar | setiap ganti pedal / preset / state ON-OFF | **8,3 MB per kejadian**, memicu GC besar saat bermain |
| 4 | `buildSwitchArt()` menggambar ulang 3 bitmap logam walau ukuran blok tidak berubah | setiap `renderStatic` | kerja CPU + alokasi yang tidak perlu |
| 5 | Animasi memakai `postDelayed(this, 33)` tetap, dan selalu `invalidate()` seluruh panel | 30 fps walau panel diam atau STANDBY | baterai: panel 1920x1080 digambar ulang penuh hanya untuk satu LED |
| 6 | Timer 400 ms di halaman SETING tidak pernah dihentikan | `card.postDelayed(this, 400L)` tanpa syarat | **kebocoran memori**: seluruh tampilan dialog ditahan setelah ditutup, plus 2,5 pembacaan status/detik selamanya |
| 7 | `writePatchFile` memanggil `repo.all()` dua kali | membangun pustaka preset dua kali | ~4 ms kerja tambahan saat ekspor |

Yang **tidak** menjadi masalah dan sengaja dibiarkan:

- Objek `Paint` (`fill`, `stroke`, `textPaint`) sudah dipakai ulang sejak 1.5.15.
- `Logo.bitmap()` sudah menyimpan hasil decode dalam `@Volatile` cache.
- `LevelMeters` dan `TunerView` sudah menghentikan timer di `onDetachedFromWindow`.
- Bitmap grain 96x96 hanya dibuat sekali di `init`.
- Pembuatan pustaka preset saat start sudah malas (`preset(bank, slot)` per permintaan):
  diukur 0,03 ms untuk satu preset dan 0,2 ms untuk seluruh pustaka.

## 4. Perubahan

| Berkas | Perubahan |
|---|---|
| `ui/PanelView.kt` | `drawLed` memakai bitmap LED yang dirender sekali per geometri (`ledOn`, `ledOff`); jalur kode langsung tetap ada sebagai cadangan bila ukuran belum cocok. |
| `ui/PanelView.kt` | Halo tombol POWER menjadi bitmap putih sekali render (`powerHalo`) yang diwarnai ulang per frame dengan `PorterDuffColorFilter(tint, SRC_IN)` dan `alpha = pulse`. |
| `ui/PanelView.kt` | `renderStatic()` memakai ulang bitmap 1920x1080 bila ukurannya sama; hanya mengalokasikan bila ukuran layar berubah. |
| `ui/PanelView.kt` | `buildSwitchArt()` berhenti lebih awal bila radius saklar belum berubah. |
| `ui/PanelView.kt` | Animasi berbasis waktu (`lastFrameAt`, faktor `step`), bukan jumlah frame: 30 fps saat audio berjalan, 15 fps saat diam, dan saat STANDBY hanya `invalidatePowerKey()` yang dipanggil. |
| `ui/SettingsSheet.kt` | Loop 400 ms berhenti saat kartu lepas dari jendela (`addOnAttachStateChangeListener`) dan tidak memposting ulang bila sudah tidak terpasang. |
| `MainActivity.kt` | `writePatchFile` membangun pustaka satu kali. |
| `app/src/test/.../PanelPerfTest.kt` | Tes performa baru: alokasi per frame, jumlah bitmap lapisan latar, ekuivalensi cahaya LED, jumlah pedal yang digambar, dan anggaran `onCreate`. |

Catatan penting: bitmap LED/halo harus dimulai dari `fill.alpha = 255`. Tanpa itu, alpha
0x33 yang tertinggal pada `Paint` bersama membuat seluruh papan terbaca gelap - jebakan
yang sama pernah terjadi pada blok GLOBAL 1.5.27. Kesalahan ini sempat terjadi saat
optimasi ini dikerjakan dan tertangkap oleh tes ekuivalensi cahaya (LED 162 vs 249).

## 5. Hasil pengukuran

Semua angka dari `PanelPerfTest` di sandbox (JDK 21, Robolectric, raster software):

| Metrik | Sebelum (1.5.45) | Sesudah (1.5.46) | Selisih |
|---|---|---|---|
| Alokasi per frame (panel hidup, 120 frame) | 26.416 byte | 16.355 byte | **-38,1%** |
| Waktu gambar rata-rata (software) | 3,70 ms | 3,54-4,14 ms | tidak signifikan |
| Waktu gambar p95 | 4,33 ms | 3,76-5,43 ms | tidak signifikan |
| Bitmap lapisan latar per 8 kali rebuild (ganti preset + pedal + state) | 8 x 8,3 MB | 1 bitmap, 0 alokasi baru | **-66 MB sampah** |
| Shader LED per frame | 40 | 0 | -40 objek/frame |
| `Path` + shader halo POWER per frame | 2 | 0 (cache warna) | -2 objek/frame |
| Repaint saat STANDBY | seluruh panel, 30 fps | hanya kotak tombol POWER, 15 fps | sekitar 99% area tidak digambar ulang |

Catatan jujur tentang angka waktu gambar: raster software Robolectric tidak mewakili GPU
ponsel, sehingga selisih 0,1-0,4 ms di tabel itu **tidak boleh** diklaim sebagai percepatan
nyata. Yang bisa diklaim adalah pengurangan alokasi (diukur langsung per byte) dan
pengurangan area/ frekuensi gambar ulang (diukur dari kode dan dari jumlah pemanggilan).
Pada perangkat, pengurangan sampah 10 KB per frame berarti sekitar 300 KB per detik lebih
sedikit sampah pada 30 fps, yaitu lebih sedikit jeda GC saat panel dan audio berjalan
bersamaan.

## 6. Batas dan yang belum dikerjakan

1. **Tidak ada pengukuran di perangkat fisik.** Sandbox tidak punya KVM, jadi tidak ada
   emulator, dan tidak ada ponsel tersambung. Semua angka berasal dari JVM/Robolectric.
   Untuk angka nyata, jalankan `adb shell dumpsys gfxinfo com.altomedia.altomagic` dan
   `adb shell dumpsys meminfo` di perangkat.
2. **Waktu frame GPU belum diukur.** `gfxinfo` di perangkat adalah alat yang benar; angka
   raster software di dokumen ini hanya pembanding relatif.
3. **Mesin DSP tidak diubah** pada rilis ini karena optimasi DSP tanpa alat ukur perangkat
   berisiko mengubah suara, dan suara adalah produknya.
4. **`String.format` pada LCD dan meter masih berjalan per frame.** Biayanya kecil
   (beberapa mikrodetik) dibandingkan penghematan di atas; menggantinya menambah risiko
   salah format pada teks yang dibaca pengguna.
5. **Gradien meter, status, dan fader masih dibuat per frame** karena warnanya bergantung
   pada level sinyal (tidak bisa di-cache tanpa mengubah tampilan).

## 7. Cara mengulang pengukuran

```bash
export ANDROID_HOME=$HOME/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
./gradlew :app:testDebugUnitTest --tests "com.altomedia.altomagic.PanelPerfTest"
# hasil cetak (alloc/frame, waktu gambar, jumlah bitmap) ada di
# app/build/test-results/testDebugUnitTest/TEST-com.altomedia.altomagic.PanelPerfTest.xml
```

Ambang yang dijaga tes: alokasi di bawah 24.000 byte per frame, lapisan latar tidak
mengalokasikan bitmap baru saat preset/pedal berganti, jumlah piksel hijau LED sama dengan
jalur kode langsung (toleransi 2%), dan `MainActivity.onCreate` di bawah 1.500 ms
(Robolectric, termasuk pemuatan kelas framework).
