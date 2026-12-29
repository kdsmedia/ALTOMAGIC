package com.altomedia.altomagic.audio

import kotlin.math.roundToInt

/**
 * The engine read-out on the routing card: sample rate, buffer, round-trip latency, xruns.
 *
 * Kept free of Android calls so a JVM test can pin the wording and the thresholds. The
 * round-trip number is capture + ring + playback, i.e. the delay the player feels, and it
 * is the first thing to read when someone reports "the guitar answers late".
 */
object LatencyReadout {
    /** Above this the delay is audible while playing, so the line turns amber. */
    const val HIGH_MS = 40f

    enum class Level { OFFLINE, GOOD, HIGH }

    fun line(sampleRate: Int, bufferLabel: String, roundTripMs: Float, xruns: Int): String =
        "%.1f kHz · buffer %s · RT %d ms · XRUN %d".format(
            sampleRate / 1000f,
            bufferLabel,
            roundTripMs.roundToInt(),
            xruns,
        )

    fun level(live: Boolean, roundTripMs: Float): Level = when {
        !live -> Level.OFFLINE
        roundTripMs > HIGH_MS -> Level.HIGH
        else -> Level.GOOD
    }
}
