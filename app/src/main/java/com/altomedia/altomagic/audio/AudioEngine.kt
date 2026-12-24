package com.altomedia.altomagic.audio

import android.content.Context
import android.media.AudioManager
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import kotlin.math.max
import kotlin.math.pow

/**
 * Process-wide audio engine facade. Owns the native chain and mirrors the live
 * preset into it, and keeps smoothed metering values for the panel.
 */
object AudioEngine {

    private var handle = 0L
    private val meterScratch = FloatArray(10)

    var running = false
        private set
    var hasInput = false
        private set
    var sampleRate = 48000
        private set
    var latencyMs = 0f
        private set
    var xruns = 0
        private set

    var inLevel = 0f
        private set
    var outLevel = 0f
        private set
    var peakLevel = 0f
        private set
    var gainReductionDb = 0f
        private set
    var gateOpen = false
        private set
    var pitchHz = 0f
        private set
    var pitchConfidence = 0f
        private set

    var muted = false
    private var humEnabled = true
    private var humFreq = 50f
    private var crosstalk = false
    private var demoMode = false

    fun start(context: Context, wantInput: Boolean = true): Boolean {
        if (handle == 0L) handle = NativeEngine.nativeCreate()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nativeRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000
        val burst = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 192
        val result = NativeEngine.nativeStart(handle, nativeRate, burst, wantInput)
        running = result == 0
        if (running) {
            NativeEngine.nativeSetHum(handle, humEnabled, humFreq)
            NativeEngine.nativeSetCrosstalk(handle, crosstalk)
            NativeEngine.nativeSetMute(handle, muted)
            poll()
            hasInput = meterScratch[9] > 0.5f
            demoMode = !hasInput
            NativeEngine.nativeSetDemoSource(handle, demoMode)
        }
        return running
    }

    fun stop() {
        if (handle == 0L) return
        NativeEngine.nativeStop(handle)
        running = false
    }

    fun release() {
        if (handle == 0L) return
        NativeEngine.nativeStop(handle)
        NativeEngine.nativeDestroy(handle)
        handle = 0L
        running = false
    }

    fun poll() {
        if (handle == 0L) return
        NativeEngine.nativeGetMeters(handle, meterScratch)
        inLevel = smooth(inLevel, meterScratch[0], 0.86f)
        outLevel = smooth(outLevel, meterScratch[1], 0.86f)
        peakLevel = max(meterScratch[1], peakLevel * 0.94f)
        gainReductionDb = meterScratch[2]
        gateOpen = meterScratch[3] > 0.5f
        pitchHz = meterScratch[4]
        pitchConfidence = meterScratch[5]
        latencyMs = meterScratch[6]
        sampleRate = meterScratch[7].toInt().takeIf { it > 0 } ?: sampleRate
        xruns = meterScratch[8].toInt()
        hasInput = meterScratch[9] > 0.5f
    }

    private fun smooth(previous: Float, target: Float, decay: Float): Float =
        max(target, previous * decay)

    fun applyPreset(preset: Preset) {
        if (handle == 0L) return
        Modules.ALL.forEachIndexed { index, module ->
            module.params.forEachIndexed { i, _ ->
                NativeEngine.nativeSetParam(handle, index, i, preset.value(module.id, i))
            }
            NativeEngine.nativeSetEnabled(handle, index, preset.isOn(module.id))
            if (module.types != null) {
                val slot = TYPE_SLOTS[module.id]
                if (slot != null) NativeEngine.nativeSetType(handle, slot, preset.type(module.id))
            }
        }
        NativeEngine.nativeSetTempo(handle, preset.tempo)
    }

    fun setParam(moduleIndex: Int, paramIndex: Int, value: Float) {
        if (handle == 0L) return
        NativeEngine.nativeSetParam(handle, moduleIndex, paramIndex, value)
    }

    fun setEnabled(moduleIndex: Int, enabled: Boolean) {
        if (handle == 0L) return
        NativeEngine.nativeSetEnabled(handle, moduleIndex, enabled)
    }

    fun setType(moduleId: String, type: Int) {
        val slot = TYPE_SLOTS[moduleId] ?: return
        if (handle == 0L) return
        NativeEngine.nativeSetType(handle, slot, type)
    }

    fun setTempo(bpm: Float) {
        if (handle == 0L) return
        NativeEngine.nativeSetTempo(handle, bpm)
    }

    fun setMute(value: Boolean) {
        muted = value
        if (handle == 0L) return
        NativeEngine.nativeSetMute(handle, value)
    }

    fun setHumNotch(enabled: Boolean, freq: Float = humFreq) {
        humEnabled = enabled
        humFreq = freq
        if (handle == 0L) return
        NativeEngine.nativeSetHum(handle, enabled, freq)
    }

    fun setCrosstalk(enabled: Boolean) {
        crosstalk = enabled
        if (handle == 0L) return
        NativeEngine.nativeSetCrosstalk(handle, enabled)
    }

    fun setTunerActive(active: Boolean) {
        if (handle == 0L) return
        NativeEngine.nativeSetTuner(handle, active)
    }

    fun pluck(freq: Float) {
        if (handle == 0L) return
        NativeEngine.nativeSetDemoSource(handle, true)
        demoMode = true
        NativeEngine.nativePluck(handle, freq)
    }

    fun isDemoMode() = demoMode

    fun setDemoMode(enabled: Boolean) {
        demoMode = enabled
        if (handle == 0L) return
        NativeEngine.nativeSetDemoSource(handle, enabled)
    }

    /** -60..0 dB mapped to a 0..1 meter position. */
    fun meterFraction(linearPeak: Float): Float {
        if (linearPeak <= 0f) return 0f
        val db = 20.0 * kotlin.math.log10(linearPeak.toDouble())
        return ((db + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
    }

    fun linearToDb(linear: Float): Float =
        if (linear <= 0f) -120f else (20.0 * kotlin.math.log10(linear.toDouble())).toFloat()

    private val TYPE_SLOTS = mapOf(
        "drive" to 0,
        "amp" to 1,
        "mod" to 2,
        "delay" to 3,
        "reverb" to 4,
    )

    /** Distance in cents between [freq] and [target]. */
    fun cents(freq: Float, target: Float): Float =
        (1200.0 * kotlin.math.ln((freq / target).toDouble()) / kotlin.math.ln(2.0)).toFloat()

    fun noteName(freq: Float, a4: Float = 440f): Pair<String, Int> {
        if (freq <= 0f) return "-" to 0
        val midi = 69.0 + 12.0 * kotlin.math.ln((freq / a4).toDouble()) / kotlin.math.ln(2.0)
        val rounded = Math.round(midi).toInt()
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        return names[((rounded % 12) + 12) % 12] to (rounded / 12 - 1)
    }

    fun midiToFreq(midi: Int, a4: Float = 440f): Float =
        (a4 * 2.0.pow((midi - 69) / 12.0)).toFloat()
}
