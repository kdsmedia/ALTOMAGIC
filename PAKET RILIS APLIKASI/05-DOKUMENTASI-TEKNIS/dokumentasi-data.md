
# Dokumentasi Data (Database)

ALTOMAGIC **tidak memakai basis data SQL**. Semua keadaan aplikasi disimpan pada dua mekanisme bawaan Android: `SharedPreferences` untuk preferensi kecil dan berkas biasa untuk catatan diagnostik serta paket unduhan.

## 1. SharedPreferences `altomagic`

| Kunci | Tipe | Isi |
|---|---|---|
| `user_presets` | String (JSON) | preset simpanan pengguna per bank/slot |
| `favourites` | String (JSON) | daftar preset favorit |
| `ota_cached_manifest` | String (JSON) | manifes pembaruan terakhir yang diterima |
| `ota_postponed_version` | String | versi yang ditunda pengguna |
| `ota_pack_<id>` | Int | jumlah preset yang dipasang dari paket `<id>` |

## 2. SharedPreferences `altomagic.audio`

| Kunci | Tipe | Bawaan | Keterangan |
|---|---|---|---|
| `input_gain_db` | Float | 0 | penguatan masukan (0..24 dB) |
| `output_volume` | Int | 72 | volume keluaran (%) |
| `sample_rate` | Int | 48000 | 44100 atau 48000 |
| `buffer_mode` | String | AUTO | AUTO / LOW / AMAN |
| `hum_filter` | String | AUTO | OFF / 50 / 60 / AUTO |
| `hum_depth` | Float | 100 | kedalaman notch (%) |
| `rumble_filter` | Boolean | true | high-pass 70 Hz |
| `limiter` | Boolean | true | limiter lunak |
| `background_audio` | Boolean | false | lanjut saat aplikasi di latar belakang |

## 3. Berkas di penyimpanan privat

| Berkas | Isi | Dibuat oleh |
|---|---|---|
| `files/last_crash.txt` | stack trace Java terakhir | `CrashLog` |
| `files/soft_errors.txt` | galat yang ditangkap (dialog/draw) | `CrashLog` |
| `files/trail.txt` | jejak sesi + sampel memori | `Trail` |
| `files/native_crash.txt` | laporan sinyal native + backtrace | `CrashHandler.cpp` |
| `files/packs/<id>.altopatch` | paket preset terunduh | `PackInstaller` |
| `cache/update-*.apk` | APK pembaruan terunduh | `ApkUpdater` |

## 4. Skema preset

Preset disimpan sebagai JSON. Bentuk ringkasnya:

```json
{
  "name": "Lead Metal",
  "bank": 3,
  "slot": "D",
  "chain": ["comp","wah","drive","dist","preamp","cab","eq","delay","reverb"],
  "params": { "comp": [ -24.0, 4.0, 8.0, 180.0, 50.0, 100.0, 0.0 ] },
  "types": { "drive": 1 },
  "on": { "comp": true, "drive": true }
}
```

- `params` menerima bentuk larik (versi sekarang) maupun objek berkunci (prototipe web lama).
- `Preset.fromJson` mengisi setiap modul dengan nilai pabrik lebih dahulu, sehingga preset lama tetap termuat ketika modul baru ditambahkan.
- `chain` disanitasi: bus stereo dan maximizer selalu berada di akhir.

## 5. Pencadangan

Preset dapat diekspor menjadi berkas `altopatch` (format yang sama dengan paket konten) dan diimpor kembali. Berkas ini berisi data pengguna, bukan kredensial.

## 6. Tidak ada basis data server

Tidak ada basis data pusat, tidak ada sinkronisasi, tidak ada akun. Rincian hosting statis ada di `dokumentasi-server.md`.
