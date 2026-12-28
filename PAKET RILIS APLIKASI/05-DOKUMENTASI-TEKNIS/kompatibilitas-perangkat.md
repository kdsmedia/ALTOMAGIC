
# Kompatibilitas Perangkat

## 1. Versi Android

| Versi Android | API | Status | Catatan |
|---|---|---|---|
| Android 8.0 Oreo | 26 | minimum | seluruh fitur inti tersedia |
| Android 9 Pie | 28 | didukung | |
| Android 10 | 29 | didukung | |
| Android 11 | 30 | didukung | izin pemasangan paket per aplikasi |
| Android 12 / 12L | 31/32 | didukung | |
| Android 13 | 33 | didukung | izin notifikasi diminta saat runtime |
| Android 14 | 34 | didukung | jenis layanan latar depan `mediaPlayback` |
| Android 15 | 35 | didukung | layar penuh edge-to-edge diwajibkan sistem |
| Android 16 | 36 | target | kunci orientasi diabaikan pada layar besar; panel tetap 16:9 di tengah |
| Android 17+ | 37+ | belum diuji | dijalankan dalam mode kompatibilitas |

## 2. Layar

- Rasio acuan **16:9 lanskap**; panel digambar dalam ruang desain 1920x1080 dan diperkecil dengan `min(w/1920, h/1080)`.
- Layar lebih lebar (misalnya 20:9) tetap menghasilkan panel 16:9 dengan pita gelap di sisi; tidak ada elemen yang terpotong.
- Layar lebih sempit atau berponi (notch) tetap aman karena panel tidak pernah diasumsikan seukuran layar.
- Orientasi diminta lanskap (`sensorLandscape`), tetapi **Android 16 mengabaikan kunci itu pada layar besar** (lebar >= 600 dp: tablet, ponsel lipat terbuka, mode multi-jendela). Karena itu panel diuji juga dalam potret: gambar 16:9 tetap di tengah, pita kosong di atas dan bawah, tidak ada kontrol yang terpotong (`PanelRenderTest.panelLetterboxesInPortraitWhereAndroid16IgnoresTheOrientationLock`).
- Mulai Android 15 aplikasi menggambar edge-to-edge (sistem memaksanya untuk targetSdk 35+). Panel memang dirancang memakai seluruh layar; bilah sistem disembunyikan lewat `WindowInsetsControllerCompat` dan muncul sementara saat digeser dari tepi.

## 3. Perangkat keras audio

| Jalur | Status | Catatan |
|---|---|---|
| Colokan headset TRRS 3,5 mm | jalur utama | pin mikrofon membawa sinyal gitar |
| Adaptor USB-C ke audio | didukung | muncul sebagai perangkat masukan |
| Antarmuka audio USB kelas-kompatibel | didukung | pilih di SETING > Koneksi audio |
| Bluetooth | tidak untuk masukan | latensi terlalu tinggi untuk gitar |

## 4. Hasil pengujian perangkat

Sandbox pengembangan ini **tidak memiliki perangkat fisik maupun emulator berakselerasi** (tanpa KVM). Karena itu:

- Tampilan diverifikasi lewat Robolectric dengan mode grafis native pada konfigurasi `w1920dp-h1080dp-land-mdpi` dan `2400x1080`.
- DSP diverifikasi lewat harness host (`dspcheck`, `modulelevel`, `presetcheck`) yang menjalankan kode C++ yang sama tanpa Android.
- Instalasi APK pada perangkat nyata **belum** diuji di sandbox ini; lihat `06-TESTING/LAPORAN-PENGUJIAN.md` bagian keterbatasan.

Pemilik aplikasi perlu melakukan uji dengar pada minimal satu ponsel dengan colokan TRRS sebelum publikasi luas.

## 5. Perangkat yang disarankan untuk uji

| Kriteria | Saran |
|---|---|
| Android | 12 atau lebih baru |
| Colokan | 3,5 mm TRRS dengan pin mikrofon aktif |
| Adaptor | USB-C DAC yang muncul sebagai perangkat masukan |
| Pengujian latensi | bandingkan mode buffer AUTO dan LOW |
