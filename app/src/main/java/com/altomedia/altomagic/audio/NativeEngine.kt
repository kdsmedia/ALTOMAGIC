package com.altomedia.altomagic.audio

/** Thin JNI surface. Parameter ids must stay in sync with cpp/dsp/Params.h. */
internal object NativeEngine {
    private val loaded: Boolean = runCatching { System.loadLibrary("altomagic") }.isSuccess

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeSetHeadsetOnly(handle: Long, on: Boolean)

    external fun nativeSetDevices(handle: Long, inDeviceId: Int, outDeviceId: Int)
    external fun nativeStart(handle: Long, sampleRate: Int, framesPerBurst: Int, wantInput: Boolean): Int
    external fun nativeStop(handle: Long)
    external fun nativeSetParam(handle: Long, module: Int, param: Int, value: Float)

    external fun nativeSetStrip(handle: Long, module: Int, slot: Int, value: Float)
    external fun nativeSetEnabled(handle: Long, module: Int, enabled: Boolean)
    external fun nativeSetType(handle: Long, slot: Int, type: Int)
    external fun nativeSetTempo(handle: Long, bpm: Float)
    external fun nativeSetChainOrder(handle: Long, order: IntArray)
    external fun nativeSetMute(handle: Long, muted: Boolean)
    external fun nativeSetPresetTrim(handle: Long, db: Float)
    external fun nativeSoftReset(handle: Long)
    external fun nativeSetHum(handle: Long, enabled: Boolean, freq: Float, depth: Float, pinned: Boolean)
    external fun nativeSetRumble(handle: Long, enabled: Boolean)

    /** 0 OFF, 1 LIGHT, 2 NORMAL, 3 STRONG: how hard the input expander holds the room. */
    external fun nativeSetNoiseMode(handle: Long, mode: Int)

    /** 0 OFF, 1 LOW, 2 HIGH: how hard the band under the guitar is held. */
    external fun nativeSetWindMode(handle: Long, mode: Int)

    /** The floor the input expander is holding right now, in dBFS (0 when idle). */
    external fun nativeNoiseFloorDb(handle: Long): Float
    external fun nativeSetLimiter(handle: Long, enabled: Boolean)
    external fun nativeSetCrosstalk(handle: Long, enabled: Boolean)
    external fun nativeSetDemoSource(handle: Long, enabled: Boolean)
    external fun nativeSetTuner(handle: Long, active: Boolean)
    external fun nativePluck(handle: Long, freq: Float)
    external fun nativeGetMeters(handle: Long, out: FloatArray)
    external fun nativeGetSpectrum(handle: Long, out: FloatArray): Int

    external fun nativeSetCabIr(handle: Long, taps: FloatArray, sourceRate: Float): Boolean
    external fun nativeClearCabIr(handle: Long)
    external fun nativeSetCabIrEnabled(handle: Long, on: Boolean)

    /** Points the fatal-signal handler at the file the next launch reads. */
    fun installCrashHandler(path: String) {
        if (loaded) runCatching { nativeSetCrashPath(path) }
    }

    private external fun nativeSetCrashPath(path: String)
}
