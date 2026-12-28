
# Kebijakan Cookie

ALTOMAGIC adalah aplikasi Android native. Aplikasi **tidak memakai cookie**, tidak memuat WebView, dan tidak menjalankan peramban di dalamnya.

## 1. Di dalam aplikasi

| Teknologi | Dipakai? | Keterangan |
|---|---|---|
| Cookie HTTP | Tidak | Tidak ada sesi web |
| WebView | Tidak | Antarmuka digambar langsung di canvas |
| localStorage / IndexedDB | Tidak | Penyimpanan memakai SharedPreferences |
| SDK iklan/pelacak | Tidak | Tidak ada SDK pihak ketiga selain Play Core |

## 2. Di situs web ALTOMAGIC

Halaman-halaman di folder `09-WEBSITE-BLOG` adalah berkas HTML statis tanpa skrip pelacak, tanpa cookie pihak ketiga, dan tanpa iklan. Bila halaman tersebut dipasang pada platform blog (misalnya Blogger), platform itu sendiri dapat menetapkan cookie sesuai kebijakan platform; hal itu di luar kendali ALTOMEDIA dan dijelaskan pada halaman kebijakan platform masing-masing.

## 3. Perubahan

Bila suatu saat situs resmi memakai analitik, dokumen ini diperbarui lebih dahulu sebelum alat tersebut dipasang.
