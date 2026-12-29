
# Dokumentasi API Native (JNI)

Seluruh komunikasi antara Kotlin dan C++ melewati kelas `audio/NativeEngine.kt`. Ada **22 fungsi native** dan setiap fungsi Kotlin `external fun` wajib memiliki padanan `Java_com_altomedia_altomagic_audio_NativeEngine_<nama>` di `cpp/jni_bridge.cpp`. `NativeContractTest` gagal bila ada yang hilang.

## 1. Siklus hidup

| Fungsi | Parameter | Keterangan |
|---|---|---|
| `nativeCreate` | - | membuat instance `AudioEngine`, mengembalikan handle |
| `nativeDestroy` | `handle` | membebaskan instance |
| `nativeSetDevices` | `handle`, `inDeviceId`, `outDeviceId` | memilih endpoint fisik (id `AudioDeviceInfo`); 0 = bawaan sistem. Dipakai `AudioStreamBuilder::setDeviceId` saat stream dibuka |
| `nativeStart` | `handle, sampleRate, framesPerBurst, wantInput` | membuka stream Oboe (masukan mono, keluaran stereo) |
| `nativeStop` | `handle` | menutup stream dan menghentikan callback |
| `nativeSoftReset` | `handle` | fade-out 6 ms, tahan 20 ms, fade-in 10 ms; ekor dibersihkan |

## 2. Parameter dan modul

| Fungsi | Parameter | Keterangan |
|---|---|---|
| `nativeSetParam` | `handle, module, param, value` | menulis satu potensio; nilai dalam satuan fisik |
| `nativeSetEnabled` | `handle, module, enabled` | bypass/aktifkan modul dengan cross-fade |
| `nativeSetType` | `handle, slot, type` | memilih tipe pada slot mode (15 slot) |
| `nativeSetChainOrder` | `handle, order: IntArray` | urutan modul mono |
| `nativeSetTempo` | `handle, bpm` | tempo untuk delay/tremolo bertempo |
| `nativeSetPresetTrim` | `handle, db` | trim level preset (dibatasi -24..+6 dB) |
| `nativeSetMute` | `handle, muted` | mute keluaran |

## 3. Pengolahan sinyal tambahan

| Fungsi | Parameter | Keterangan |
|---|---|---|
| `nativeSetHum` | `handle, enabled, freq, depth` | notch hum 50/60 Hz |
| `nativeSetRumble` | `handle, enabled` | high-pass 70 Hz |
| `nativeSetLimiter` | `handle, enabled` | limiter lunak vs clamp keras |
| `nativeSetCrosstalk` | `handle, enabled` | simulasi crosstalk antarsaluran |
| `nativeSetDemoSource` | `handle, enabled` | sumber demo internal (tanpa gitar) |
| `nativeSetTuner` | `handle, active` | mengaktifkan analisis tuner |
| `nativePluck` | `handle, freq` | membangkitkan senar Karplus-Strong untuk uji |

## 4. Pembacaan keadaan

| Fungsi | Parameter | Keterangan |
|---|---|---|
| `nativeGetMeters` | `handle, out: FloatArray` | 13 nilai: level IN, OUT, peak, reduksi gate, pitch, keyakinan, latensi output, sample rate, xrun, ada-input, **latensi pulang-pergi**, **id perangkat input**, **id perangkat output** |
| `nativeGetSpectrum` | `handle, out: FloatArray` | 48 pita + 48 peak cap |
| `nativeSetCrashPath` | `path: String` | lokasi berkas laporan crash native (dipanggil sekali saat mulai) |

Nilai dibaca sekali per frame UI (sekitar 30 Hz) melalui atomik di C++, sehingga tidak ada penguncian antara thread audio dan thread UI.

## 5. Kontrak keamanan

- Setiap entri JNI menolak handle nol.
- `nativeGetMeters` dan `nativeGetSpectrum` memeriksa panjang array sebelum menulis.
- Fungsi yang menerima nilai mengabaikan `NaN`/`Inf` agar status DSP tidak rusak.

## 6. Indeks modul

Indeks modul mengikuti urutan `ModuleIndex` pada `cpp/dsp/Params.h`, yang **wajib** sama dengan urutan `Modules.ALL` di Kotlin:

```
gate, comp, wah, swell, booster, drive, dist, fuzz, preamp, cab, eq,
pitch, harmonist, chorus, flanger, phaser, tremolo, delay, tapeecho,
reverb, spring, ringmod, bitcrush, eq7, maximizer, vibrato, rotary,
acoustic, global
```

`NativeContractTest` membaca berkas header dan gagal bila urutan ini bergeser.
