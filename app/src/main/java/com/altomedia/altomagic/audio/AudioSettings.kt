package com.altomedia.altomagic.audio

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * App-wide audio settings owned by the SETING page: routing, latency, gain staging and
 * the noise rack. Values live in SharedPreferences and are pushed into [AudioEngine] as
 * soon as they change, so the panel and the settings page always agree.
 */
class AudioSettings(private val prefs: SharedPreferences) {

    enum class HumMode(val label: String, val hz: Float) {
        OFF("OFF", 0f),
        HZ50("50 Hz", 50f),
        HZ60("60 Hz", 60f),
        AUTO("AUTO", 0f),
    }

    /**
     * Where the sound may travel. There is no speaker and no "mic HP" option: the phone's
     * own loudspeaker and microphone are switched off for good, because the room mic and
     * the speaker fed back and made the unit unusable without a headset.
     */
    enum class Route(val label: String) {
        AUTO("AUTO"),
        HEADSET("HEADSET"),
    }

    enum class Buffer(val label: String) {
        AUTO("AUTO"),
        LOW("LOW"),
        SAFE("AMAN"),
    }

    var inputGainDb: Float
        get() = prefs.getFloat("inGain", 0f).coerceIn(MIN_GAIN, MAX_GAIN)
        set(value) = prefs.edit { putFloat("inGain", value.coerceIn(MIN_GAIN, MAX_GAIN)) }

    var outputVolume: Float
        get() = prefs.getFloat("outVol", 72f).coerceIn(0f, 100f)
        set(value) = prefs.edit { putFloat("outVol", value.coerceIn(0f, 100f)) }

    var humMode: HumMode
        get() = runCatching { HumMode.valueOf(prefs.getString("humMode", HumMode.AUTO.name)!!) }
            .getOrDefault(HumMode.AUTO)
        set(value) = prefs.edit { putString("humMode", value.name) }

    var notchDepth: Float
        get() = prefs.getFloat("notchDepth", 100f).coerceIn(0f, 100f)
        set(value) = prefs.edit { putFloat("notchDepth", value.coerceIn(0f, 100f)) }

    var rumbleFilter: Boolean
        get() = prefs.getBoolean("rumble", true)
        set(value) = prefs.edit { putBoolean("rumble", value) }

    /** 0 OFF, 1 LIGHT, 2 NORMAL, 3 STRONG. NORMAL is the factory setting. */
    var noiseMode: Int
        get() = prefs.getInt("noiseMode", 1).coerceIn(0, 3)
        set(value) = prefs.edit { putInt("noiseMode", value.coerceIn(0, 3)) }

    /** 0 OFF, 1 LOW, 2 HIGH: the band under the guitar. */
    var windMode: Int
        get() = prefs.getInt("windMode", 1).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("windMode", value.coerceIn(0, 2)) }

    var outputLimiter: Boolean
        get() = prefs.getBoolean("limiter", true)
        set(value) = prefs.edit { putBoolean("limiter", value) }

    var inputRoute: Route
        get() = runCatching { Route.valueOf(prefs.getString("inRoute", Route.AUTO.name)!!) }
            .getOrDefault(Route.AUTO)
        set(value) = prefs.edit { putString("inRoute", value.name) }

    var outputRoute: Route
        get() = runCatching { Route.valueOf(prefs.getString("outRoute", Route.AUTO.name)!!) }
            .getOrDefault(Route.AUTO)
        set(value) = prefs.edit { putString("outRoute", value.name) }

    /** 0 = follow the device, otherwise 44100 / 48000. */
    var sampleRate: Int
        get() = prefs.getInt("sampleRate", 0)
        set(value) = prefs.edit { putInt("sampleRate", value) }

    var buffer: Buffer
        // LOW is the shipped default: SAFE doubles the device burst, and that burst is
        // the difference between a guitar that answers and one that drags. An install
        // from before this default keeps asking for SAFE until the player touches it,
        // which is why the choice is remembered behind its own flag.
        get() {
            if (!prefs.getBoolean("bufferV2", false)) return Buffer.LOW
            return runCatching { Buffer.valueOf(prefs.getString("buffer", Buffer.LOW.name)!!) }
                .getOrDefault(Buffer.LOW)
        }
        set(value) = prefs.edit {
            putString("buffer", value.name)
            putBoolean("bufferV2", true)
        }

    /** Hum frequency the notch runs at; AUTO follows the mains frequency of the region. */
    fun resolvedHumHz(): Float = when (humMode) {
        HumMode.OFF -> 0f
        HumMode.HZ50 -> 50f
        HumMode.HZ60 -> 60f
        HumMode.AUTO -> if (isFiftyHertzRegion()) 50f else 60f
    }

    fun humEnabled(): Boolean = humMode != HumMode.OFF

    /** Frames per burst the engine should ask for, given the device default. */
    fun bufferFrames(deviceDefault: Int): Int = when (buffer) {
        Buffer.AUTO -> deviceDefault
        Buffer.LOW -> (deviceDefault / 2).coerceAtLeast(64)
        Buffer.SAFE -> (deviceDefault * 2).coerceAtMost(1024)
    }

    /** Push every stored value into the live engine. */
    fun applyTo(engine: AudioEngine = AudioEngine) {
        engine.setHumNotch(
            humEnabled(),
            resolvedHumHz(),
            notchDepth,
            pinned = humMode == HumMode.HZ50 || humMode == HumMode.HZ60,
        )
        engine.setRumbleFilter(rumbleFilter)
        engine.setNoiseMode(noiseMode)
        engine.setWindMode(windMode)
        engine.setLimiter(outputLimiter)
    }

    companion object {
        const val MIN_GAIN = 0f
        const val MAX_GAIN = 24f

        /** Indonesia and most of Europe run 50 Hz; the rest of the world 60 Hz. */
        private fun isFiftyHertzRegion(): Boolean {
            val country = java.util.Locale.getDefault().country.uppercase()
            return country in FIFTY_HZ
        }

        private val FIFTY_HZ = setOf(
            "ID", "DE", "FR", "GB", "IT", "ES", "NL", "BE", "AT", "CH", "PL", "RU", "IN",
            "CN", "AU", "ZA", "SE", "NO", "FI", "DK", "PT", "GR", "TR", "EG", "NG", "KE",
        )

        fun from(context: Context): AudioSettings =
            AudioSettings(context.getSharedPreferences("altomagic.audio", Context.MODE_PRIVATE))
    }
}
