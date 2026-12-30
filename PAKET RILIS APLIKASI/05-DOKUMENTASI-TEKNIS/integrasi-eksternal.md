# Integrasi Eksternal

Dokumen ini menjelaskan semua titik integrasi ALTOMAGIC dengan sistem di luar aplikasi: kanal pembaruan (HTTP), format paket preset, tautan Play Store, dan pustaka pihak ketiga.

## 1. Ringkasan titik integrasi

| Integrasi | Arah | Protokol | Wajib? |
|---|---|---|---|
| Manifes pembaruan | aplikasi -> GitHub | HTTPS GET | tidak (hanya bila memeriksa pembaruan) |
| Unduhan APK/paket | aplikasi -> GitHub/jsDelivr | HTTPS GET | tidak |
| Paket preset | pengguna -> aplikasi | impor berkas JSON | tidak |
| Play Core | aplikasi -> Google Play | API Play Core | tidak (hanya versi Play) |
| Tautan toko | situs -> Play Store | URL `market://` / `https://` | tidak |

Aplikasi tidak memiliki API masuk (inbound API), tidak menerima webhook, dan tidak membuka port apa pun.

## 2. API manifes pembaruan

### 2.1 URL

| Urutan | URL | Keterangan |
|---|---|---|
| 1 | `https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/version.json` | kanal utama |
| 2 | `https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ALTOMEDIA/version.json` | cermin |
| 3 | `https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/version.json` | cermin API |
| 4 | `https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ota/manifest.json` | manifes lama |

Host di luar daftar putih (`OtaManifest.ALLOWED_HOSTS`) diabaikan, termasuk bila manifes menyebutkannya.

### 2.2 Skema respons

```json
{
  "version_name": "1.5.47",
  "version_code": 66,
  "minimum_version_code": 1,
  "mandatory": false,
  "apk_url": "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk",
  "sha256": "3d1bd67279b2bd4e07127b8f70678133cd2f6faa91cd885eb545adee36f7ab25",
  "size_bytes": 8282297,
  "changelog": "Perbaikan gate, level pedal, kalibrasi preset",
  "packs": [
    {
      "id": "starter-2026",
      "title": "Paket Preset Starter",
      "type": "altopatch",
      "version": 1,
      "size": 48213,
      "url": "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/packs/starter-2026.altopatch",
      "sha256": "..."
    }
  ]
}
```

### 2.3 Aturan yang diterapkan aplikasi

| Aturan | Perilaku bila dilanggar |
|---|---|
| Skema `https` | manifes ditolak |
| Host dalam daftar putih | manifes ditolak |
| `version_code` > versi terpasang | lembar pembaruan tidak muncul |
| `sha256` 64 heksadesimal | unduhan ditolak setelah selesai |
| Berkas berisi `AndroidManifest.xml` + `classes.dex` + package cocok | berkas ditolak |
| `version_code` berkas >= manifes | berkas diterima; bila lebih rendah, ditolak |

## 3. Format paket preset (`altopatch`)

```json
{
  "format": "altopatch",
  "version": 1,
  "presets": [
    {
      "name": "Contoh Clean",
      "bank": 0,
      "slot": 0,
      "chain": [0, 1, 2],
      "modules": {
        "comp": {"on": true, "params": [0.4, 0.2, 0.1]}
      }
    }
  ]
}
```

- `params` boleh berbentuk array (urutan `ParamDef`) atau objek berkunci id parameter.
- Modul yang tidak disebut memakai nilai pabrik.
- Paket tanpa `format` yang benar ditolak.
- Paket diunduh lewat `ApkUpdater.downloadAny(requirePackage = false)` dan diverifikasi hash bila manifes menyertakannya.

## 4. Tautan Play Store

| Keperluan | URL |
|---|---|
| Halaman aplikasi | `https://play.google.com/store/apps/details?id=com.altomedia.altomagic` |
| Buka langsung di perangkat | `market://details?id=com.altomedia.altomagic` |
| Ulasan | `market://details?id=com.altomedia.altomagic&showAllReviews=true` |

Situs ALTOMAGIC memakai bentuk `https://` agar tetap dapat dibuka di peramban desktop.

## 5. Pustaka pihak ketiga

| Pustaka | Versi | Lisensi | Titik integrasi |
|---|---|---|---|
| Oboe | 1.8.x (Maven prefab) | Apache 2.0 | `AudioEngine.cpp` (dua stream: masukan mono, keluaran stereo) |
| AndroidX Core/AppCompat | 1.13 / 1.7 | Apache 2.0 | Activity, dialog, FileProvider |
| Play Core `app-update` | 2.1.0 | Apache 2.0 | alur pembaruan fleksibel |
| Kotlin stdlib | 2.0.x | Apache 2.0 | seluruh kode Kotlin |

Tidak ada SDK iklan, analitik, atau media sosial.

## 6. Integrasi yang sengaja tidak ada

| Integrasi | Alasan |
|---|---|
| Akun dan sinkronisasi awan | data pengguna tidak dikumpulkan |
| API masuk untuk aplikasi lain | tidak ada kebutuhan; menambah permukaan serangan |
| WebView | tidak diperlukan; seluruh UI digambar sendiri |
| Deep link ke preset | belum ada; preset dibagikan sebagai berkas |

## 7. Menguji integrasi tanpa perangkat

```bash
curl -sL https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/version.json | python3 -m json.tool
curl -sL -o /tmp/apk https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk
sha256sum /tmp/apk
```

Bandingkan hash dengan `sha256` pada manifes. Bila sama, kanal pembaruan sehat.
