package com.altomedia.altomagic

import com.altomedia.altomagic.audio.LatencyReadout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 1.5.45 field report was "the guitar answers a few seconds late". The routing card
 * now prints the round-trip number, so a later report can be told apart from a device
 * problem; these checks pin the wording and the warning threshold.
 */
class LatencyReadoutTest {

    @Test
    fun theLineNamesEveryNumberTheDiagnosisNeeds() {
        val line = LatencyReadout.line(48_000, "LOW", 18.4f, 3)
        assertTrue("no sample rate: $line", line.startsWith("48.0 kHz"))
        assertTrue("no buffer: $line", line.contains("buffer LOW"))
        assertTrue("no round-trip: $line", line.contains("RT 18 ms"))
        assertTrue("no xruns: $line", line.contains("XRUN 3"))
    }

    @Test
    fun aLateRouteTurnsAmberAndAnIdleEngineGoesGrey() {
        assertEquals(LatencyReadout.Level.GOOD, LatencyReadout.level(true, 12f))
        assertEquals(LatencyReadout.Level.GOOD, LatencyReadout.level(true, LatencyReadout.HIGH_MS))
        assertEquals(LatencyReadout.Level.HIGH, LatencyReadout.level(true, LatencyReadout.HIGH_MS + 1f))
        // A stopped engine has no meaningful latency: the card must not shout about zero.
        assertEquals(LatencyReadout.Level.OFFLINE, LatencyReadout.level(false, 900f))
    }
}
