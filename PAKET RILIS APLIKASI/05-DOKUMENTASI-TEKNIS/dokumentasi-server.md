
# Dokumentasi Server dan Hosting

ALTOMAGIC **tidak memiliki server aplikasi**. Tidak ada API backend, tidak ada basis data pusat, tidak ada akun pengguna. Yang ada hanyalah **berkas statis** di repositori publik yang dibaca aplikasi untuk pembaruan.

## 1. Berkas yang dilayani

| Berkas | Lokasi di repositori | Fungsi |
|---|---|---|
| `ALTOMEDIA/version.json` | `main` | manifes pembaruan utama |
| `ota/manifest.json` | `main` | manifes kanal lama (cadangan) |
| `ALTOMEDIA/altomagic.apk` | `main` | berkas APK yang dirujuk manifes |
| `ALTOMEDIA/packs/*.altopatch` | `main` | paket preset opsional |

## 2. Host yang dipakai

| Host | Peran | Catatan |
|---|---|---|
| `raw.githubusercontent.com` | sumber utama | konten mentah, cache sekitar satu menit |
| `api.github.com` | sumber kedua | header `Accept: application/vnd.github.raw` |
| `cdn.jsdelivr.net` | cermin | cache bisa tertinggal beberapa menit |
| `github.com/.../raw/...` | cadangan | mengikuti pengalihan |

Semua host ada dalam daftar putih `OtaManifest.ALLOWED_HOSTS`; manifes yang menunjuk host lain diabaikan.

## 3. Skema manifes pembaruan

```json
{
  "version_name": "1.5.43",
  "version_code": 64,
  "minimum_version_code": 1,
  "mandatory": false,
  "apk_url": "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk",
  "sha256": "6abed2edec77047db99ee3c64b10a5a295dcb52d90b432bbe379b99ccb782786",
  "size_bytes": 8266551,
  "changelog": ["..."],
  "packs": [
    {"id": "preset-metal-lead-vol1", "title": "...", "type": "presets",
      "version": 1, "size": 1234, "url": "https://...", "sha256": "..."}
  ]
}
```

Aturan:

- `sha256` diverifikasi setelah unduhan; ketidakcocokan menolak pemasangan.
- `minimum_version_code` memaksa pembaruan bila versi terpasang lebih rendah.
- `mandatory: true` menyembunyikan tombol "nanti" pada lembar pembaruan.
- Salinan dalam APK (`app/src/main/assets/ota_manifest.json`) **tidak** memuat `sha256`, karena berkas itu ikut di dalam APK yang akan di-hash.

## 4. Skema paket preset

```json
{"format": "altopatch", "presets": [ {"name": "...", "params": {...} } ]}
```

Paket dipasang ke bank 99 (`PackInstaller.PACK_BANK`) sehingga tidak menimpa preset pengguna; slot yang sudah berisi preset pengguna dipertahankan.

## 5. Pemeliharaan

1. Naikkan versi di `app/build.gradle.kts`.
2. Bangun `:app:assembleRelease` dan `:app:bundleRelease`.
3. Salin APK ke `ALTOMEDIA/altomagic.apk` dan `ALTOMEDIA/ALTOMAGIC-release.apk`.
4. Perbarui `sha256`, `size_bytes`, `version_name`, `version_code`, dan `changelog` di `ALTOMEDIA/version.json`, `ota/manifest.json`, dan `app/src/main/assets/ota_manifest.json` (tanpa `sha256` untuk yang terakhir).
5. Commit dan push ke `main`; tunggu cermin menyusul (sekitar satu menit untuk GitHub, hingga lima menit untuk jsDelivr).
6. Verifikasi: unduh APK dari host cermin dan bandingkan `sha256sum` dengan manifes.

## 6. Tanpa server berarti tanpa biaya operasional

Karena tidak ada backend, tidak ada biaya hosting, tidak ada basis data yang perlu dicadangkan, dan tidak ada data pengguna yang bisa bocor dari sisi server.
