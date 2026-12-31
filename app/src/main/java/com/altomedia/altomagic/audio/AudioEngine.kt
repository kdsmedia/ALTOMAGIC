package com.altomedia.altomagic.audio

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.altomedia.altomagic.Trail
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import kotlin.math.max
import kotlin.math.pow

/**
 * Process-wide audio engine facade. Owns the native chain and mirrors the live
 * preset into it, and keeps smoothed metering values for the panel.
 */
object AudioEngine {

    /** Bars in the panel spectrum; must match `SpectrumAnalyzer::kBands`. */
    const val SPECTRUM_BANDS = 48
    const val SPECTRUM_VALUES = SPECTRUM_BANDS * 2

    /** Long enough to clear the chain's fade-out, short enough to be invisible. */
    private const val PRESET_WRITE_DELAY_MS = 10L
    private val handler = Handler(Looper.getMainLooper())

    private var handle = 0L
    private val meterScratch = FloatArray(13)

    var running = false
        private set
    var hasInput = false
        private set
    var sampleRate = 48000
        private set
    var latencyMs = 0f
        private set
    /** Capture + ring + playback: what the player hears, not just the output half. */
    var roundTripMs = 0f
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
    var presetTrimDb = 0f
        private set
    private var humEnabled = true
    private var humFreq = 50f
    private var humDepth = 1f
    private var humPinned = false
    private var rumble = true
    private var noiseMode = 2
    private var windMode = 1
    private var limiter = true
    private var crosstalk = false
    private var demoMode = false

    var inputName: String = "–"
        private set
    var outputName: String = "–"
        private set
    /** `AudioDeviceInfo` types of the live route, for [AudioRoute] labels and warnings. */
    var outputType = 0
        private set
    var inputType = 0
        private set
    /** Set when the output route delays the signal (Bluetooth); null when it is wired. */
    var outputWarning: String? = null
        private set
    /** Why the last [start] failed: "HEADSET" when the jack is empty, null otherwise. */
    var failure: String? = null
        private set

    private var appContext: Context? = null
    /** Endpoints asked for when the streams open; 0 lets the platform decide. */
    private var inDeviceId = 0
    private var outDeviceId = 0
    /** Endpoint ids the streams are open on right now, as reported by the engine. */
    private var liveInputId = 0
    private var liveOutputId = 0

    fun start(
        context: Context,
        wantInput: Boolean = true,
        settings: AudioSettings? = null,
    ): Boolean {
        if (handle == 0L) handle = NativeEngine.nativeCreate()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nativeRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000
        appContext = context.applicationContext
        val deviceBurst = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 192
        val rate = settings?.sampleRate?.takeIf { it > 0 } ?: nativeRate
        val burst = settings?.bufferFrames(deviceBurst) ?: deviceBurst
        resolveDevices(context)
        failure = if (outDeviceId <= 0) "HEADSET" else null
        if (failure != null) {
            running = false
            Trail.line("engine ditolak · jack headset kosong")
            return false
        }
        NativeEngine.nativeSetHeadsetOnly(handle, true)
        NativeEngine.nativeSetDevices(handle, inDeviceId, outDeviceId)
        // No headset microphone means no capture at all: the built-in mic is never opened,
        // so the engine runs output-only and the panel says DEMO.
        val result = NativeEngine.nativeStart(handle, rate, burst, wantInput && inDeviceId > 0)
        running = result == 0
        if (running) {
            settings?.applyTo(this)
            NativeEngine.nativeSetHum(handle, humEnabled, humFreq, humDepth, humPinned)
            NativeEngine.nativeSetRumble(handle, rumble)
            NativeEngine.nativeSetNoiseMode(handle, noiseMode)
            NativeEngine.nativeSetWindMode(handle, windMode)
            NativeEngine.nativeSetLimiter(handle, limiter)
            NativeEngine.nativeSetCrosstalk(handle, crosstalk)
            NativeEngine.nativeSetMute(handle, muted)
            poll()
            hasInput = meterScratch[9] > 0.5f
            demoMode = !hasInput
            NativeEngine.nativeSetDemoSource(handle, demoMode)
            refreshDevices(context)
        }
        return running
    }

    /**
     * Names of the input/output endpoints currently in use, for the settings page.
     *
     * The ids come back from the engine, so the page prints the device the sound is
     * really going out of - `getDevices()` alone lists every endpoint the phone has,
     * and the old code printed the first sink (often the earpiece) while the guitar was
     * running over Bluetooth.
     */
    fun refreshDevices(context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val inputs = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val output = outputs.firstOrNull { it.id == liveOutputId }
            ?: outputs.firstOrNull { it.id == outDeviceId && outDeviceId > 0 }
        val input = inputs.firstOrNull { it.id == liveInputId }
            ?: inputs.firstOrNull { it.id == inDeviceId && inDeviceId > 0 }
        outputType = output?.type ?: 0
        inputType = input?.type ?: 0
        outputName = output?.let { AudioRoute.describe(it.type, it.productName?.toString()) } ?: "–"
        inputName = input?.let { AudioRoute.describe(it.type, it.productName?.toString()) } ?: "–"
        // The warning follows the device in use: 0.2-2 s of A2DP buffering is the usual
        // reason a strummed chord comes back late.
        outputWarning = output?.let { AudioRoute.warning(it.type) }
    }

    /**
     * Binds both streams to the headset path, and to nothing else.
     *
     * The id is handed to Oboe, which opens the stream on that endpoint. The phone's own
     * speaker and microphone are never candidates ([AudioRoute.pickOutput] /
     * [AudioRoute.pickInput] do not list them), so an empty jack leaves the id at zero -
     * which [start] treats as "no unit", instead of letting the platform fall back to the
     * loudspeaker and the room microphone.
     */
    private fun resolveDevices(context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val inputs = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val outType = AudioRoute.pickOutput(outputs.map { it.type })
        val inType = AudioRoute.pickInput(inputs.map { it.type })
        outDeviceId = outputs.firstOrNull { it.type == outType }?.id ?: 0
        inDeviceId = inputs.firstOrNull { it.type == inType }?.id ?: 0
    }

    /**
     * True when the jack carries a headset (or a USB audio adapter) right now.
     *
     * The panel asks this before it switches on: without the jack the unit has neither
     * input nor output, so POWER must not try to open a stream on the loudspeaker. It only
     * reads `getDevices`, so the check costs nothing and cannot disturb a running engine.
     */
    fun headsetPresent(context: Context): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return AudioRoute.pickOutput(outputs.map { it.type }) != null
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
        roundTripMs = max(meterScratch[10], latencyMs)
        liveInputId = meterScratch[11].toInt()
        liveOutputId = meterScratch[12].toInt()
        sampleRate = meterScratch[7].toInt().takeIf { it > 0 } ?: sampleRate
        xruns = meterScratch[8].toInt()
        hasInput = meterScratch[9] > 0.5f
    }

    /**
     * Copies the live spectrum into [out]: [SPECTRUM_BANDS] levels first, then the same
     * number of falling peak caps. Returns how many values were written - zero when the
     * engine is not running, which is what the panel uses to dim the graph.
     */
    fun readSpectrum(out: FloatArray): Int {
        if (handle == 0L || !running || out.size < SPECTRUM_VALUES) {
            out.fill(0f)
            return 0
        }
        return NativeEngine.nativeGetSpectrum(handle, out)
    }

    private fun smooth(previous: Float, target: Float, decay: Float): Float =
        max(target, previous * decay)

    /**
     * Loads [preset] into the chain without a click.
     *
     * The chain fades out first, holds silence for ~20 ms and fades back in, so the
     * parameter writes have to land inside that window: writing them immediately
     * would step every gain and filter at once, which is the "snare" burst heard
     * when switching patches.
     */
    fun applyPreset(preset: Preset) {
        if (handle == 0L) return
        softReset()
        handler.postDelayed({ writePreset(preset) }, PRESET_WRITE_DELAY_MS)
    }

    /** Applies [preset] immediately. Tests and the very first load use this. */
    fun writePreset(preset: Preset) {
        if (handle == 0L) return
        Modules.ALL.forEachIndexed { index, module ->
            module.params.forEachIndexed { i, _ ->
                NativeEngine.nativeSetParam(handle, index, i, preset.value(module.id, i))
            }
            module.stripParams.forEachIndexed { s, _ ->
                NativeEngine.nativeSetStrip(
                    handle, index, s, preset.value(module.id, module.params.size + s),
                )
            }
            NativeEngine.nativeSetEnabled(handle, index, preset.isOn(module.id))
            module.typeSlot?.let { slot ->
                NativeEngine.nativeSetType(handle, slot, preset.type(module.id))
            }
        }
        NativeEngine.nativeSetTempo(handle, preset.tempo)
        setChainOrder(preset.chainOrder)
        setPresetTrim(preset.trimDb)
    }

    fun setParam(moduleIndex: Int, paramIndex: Int, value: Float) {
        if (handle == 0L) return
        // A console index past the pedal's own pots is a studio strip knob.
        val own = Modules.ALL.getOrNull(moduleIndex)?.params?.size ?: 0
        if (paramIndex < own) {
            NativeEngine.nativeSetParam(handle, moduleIndex, paramIndex, value)
        } else {
            NativeEngine.nativeSetStrip(handle, moduleIndex, paramIndex - own, value)
        }
    }

    fun setEnabled(moduleIndex: Int, enabled: Boolean) {
        if (handle == 0L) return
        NativeEngine.nativeSetEnabled(handle, moduleIndex, enabled)
    }

    fun setType(moduleId: String, type: Int) {
        val slot = Modules.byId(moduleId).typeSlot ?: return
        if (handle == 0L) return
        NativeEngine.nativeSetType(handle, slot, type)
    }

    /** Pushes the pedal order to the chain; the audio thread picks it up next block. */
    fun setChainOrder(order: List<String>) {
        val ids = Modules.sanitizeChain(order).map { Modules.indexOf(it) }.toIntArray()
        if (handle == 0L) return
        NativeEngine.nativeSetChainOrder(handle, ids)
    }

    fun setTempo(bpm: Float) {
        if (handle == 0L) return
        NativeEngine.nativeSetTempo(handle, bpm)
    }

    /**
     * Empties every delay/reverb tail and filter state behind a short fade. Called
     * when a preset is loaded so the previous patch cannot ring over the new one.
     */
    fun softReset() {
        if (handle == 0L) return
        NativeEngine.nativeSoftReset(handle)
    }

    /** Level trim of the loaded preset (dB), matched by measurement across the library. */
    fun setPresetTrim(db: Float) {
        presetTrimDb = db
        if (handle == 0L) return
        NativeEngine.nativeSetPresetTrim(handle, db)
    }

    fun setMute(value: Boolean) {
        muted = value
        if (handle == 0L) return
        NativeEngine.nativeSetMute(handle, value)
    }

    fun setHumNotch(
        enabled: Boolean,
        freq: Float = humFreq,
        depth: Float = humDepth,
        pinned: Boolean = false,
    ) {
        humEnabled = enabled
        humFreq = freq
        humDepth = depth.coerceIn(0f, 1f)
        humPinned = pinned
        if (handle == 0L) return
        NativeEngine.nativeSetHum(handle, enabled, freq, humDepth, pinned)
    }

    /** Installs a cabinet impulse; false when the engine is closed or the file is unusable. */
    fun setCabIr(taps: FloatArray, sourceRate: Float): Boolean {
        if (handle == 0L) return false
        return NativeEngine.nativeSetCabIr(handle, taps, sourceRate)
    }

    fun clearCabIr() {
        if (handle == 0L) return
        NativeEngine.nativeClearCabIr(handle)
    }

    fun setCabIrEnabled(on: Boolean) {
        if (handle == 0L) return
        NativeEngine.nativeSetCabIrEnabled(handle, on)
    }

    fun setRumbleFilter(enabled: Boolean) {
        rumble = enabled
        if (handle == 0L) return
        NativeEngine.nativeSetRumble(handle, enabled)
    }

    fun noiseFloorDb(): Float {
        if (handle == 0L) return 0f
        return runCatching { NativeEngine.nativeNoiseFloorDb(handle) }.getOrDefault(0f)
    }

    fun setNoiseMode(mode: Int) {
        noiseMode = mode.coerceIn(0, 3)
        if (handle == 0L) return
        NativeEngine.nativeSetNoiseMode(handle, noiseMode)
    }

    fun setWindMode(mode: Int) {
        windMode = mode.coerceIn(0, 2)
        if (handle == 0L) return
        NativeEngine.nativeSetWindMode(handle, windMode)
    }

    fun setLimiter(enabled: Boolean) {
        limiter = enabled
        if (handle == 0L) return
        NativeEngine.nativeSetLimiter(handle, enabled)
    }

    fun notchDepth(): Float = humDepth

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

    /** -60..0 dB mapped to a 0..1 meter position. */
    fun meterFraction(linearPeak: Float): Float {
        if (linearPeak <= 0f) return 0f
        val db = 20.0 * kotlin.math.log10(linearPeak.toDouble())
        return ((db + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
    }

    fun linearToDb(linear: Float): Float =
        if (linear <= 0f) -120f else (20.0 * kotlin.math.log10(linear.toDouble())).toFloat()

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
