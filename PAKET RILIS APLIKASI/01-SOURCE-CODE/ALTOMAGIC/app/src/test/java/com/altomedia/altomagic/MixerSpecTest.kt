package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 20-pedal mixer specification, pedal by pedal.
 *
 * Each entry is the parameter list the owner's brief names for that pedal. A pedal
 * counts as shipped only when every one of its spec parameters exists on the console
 * and is wired to the DSP; the harness (`tools/dspcheck.cpp`, `mixerKnobsPass`) is what
 * proves the second half, this test is what proves the first.
 *
 * The pending list at the bottom is the honest state of the release: those pedals keep
 * the parameters they shipped with and gain the rest in the next pass.
 */
class MixerSpecTest {

    private val shipped: Map<String, List<String>> = mapOf(
        "comp" to listOf("SUSTAIN", "THRESHOLD", "RATIO", "ATTACK", "RELEASE", "KNEE", "MAKEUP GAIN", "MIX"),
        "wah" to listOf("FREQUENCY", "RANGE", "Q", "RESONANCE", "ATTACK", "RELEASE", "SENSITIVITY", "MIX"),
        "cab" to listOf(
            "SPEAKER SIZE", "MIC TYPE", "MIC POSITION", "MIC DISTANCE", "ROOM",
            "LOW CUT", "HIGH CUT", "LEVEL",
        ),
        "eq" to listOf(
            "SUB BASS", "BASS", "LOW MID", "MID", "HIGH MID", "TREBLE",
            "PRESENCE", "AIR", "Q", "OUTPUT",
        ),
        "chorus" to listOf("RATE", "DEPTH", "DELAY TIME", "WIDTH", "DETUNE", "FEEDBACK", "TONE", "MIX"),
        "flanger" to listOf(
            "RATE", "DEPTH", "MANUAL", "FEEDBACK", "DELAY TIME",
            "RESONANCE", "WIDTH", "WAVEFORM", "MIX",
        ),
        "phaser" to listOf(
            "RATE", "DEPTH", "STAGES", "FEEDBACK", "CENTER FREQUENCY",
            "RESONANCE", "WIDTH", "STEREO", "MIX",
        ),
        "tremolo" to listOf(
            "RATE", "DEPTH", "WAVEFORM", "SYMMETRY", "PHASE",
            "STEREO WIDTH", "OFFSET", "MIX",
        ),
        // WAVEFORM on ZENM is its character row (SINE / TRIANGLE / SQUARE), not a pot.
        "ringmod" to listOf(
            "RATE", "DEPTH", "INTENSITY", "FREQUENCY", "RESONANCE", "TONE", "MIX",
        ),
    )

    @Test
    fun everyShippedConsoleCarriesItsWholeSpecList() {
        shipped.forEach { (id, labels) ->
            val module = Modules.byId(id)
            val present = module.params.map { it.label }.toSet()
            val missing = labels.filter { it !in present }
            assertTrue("$id is missing ${missing.joinToString()}", missing.isEmpty())
        }
    }

    /** WAVEFORM is a character row on the pedals that carry modes, not a pot. */
    @Test
    fun waveformIsACharacterRowWhereThePedalHasModes() {
        val ring = Modules.byId("ringmod")
        assertTrue("ZENM needs its three waveforms", ring.types!!.containsAll(listOf("SINE", "TRIANGLE", "SQUARE")))
    }

    /** Every console that this release ships carries at least the six pots the spec asks. */
    @Test
    fun everyShippedConsoleHasAtLeastSixPots() {
        shipped.keys.forEach { id ->
            val module = Modules.byId(id)
            assertTrue("$id has only ${module.params.size} pots", module.params.size >= 6)
        }
    }

    /** The pedals whose spec list is not complete yet: they keep their shipped knobs. */
    @Test
    fun thePendingPedalsAreNamed() {
        val pending = listOf(
            "swell", "booster", "drive", "dist", "fuzz", "preamp",
            "pitch", "harmonist", "delay", "tapeecho", "reverb",
        )
        assertTrue("the shipped set and the pending set must not overlap", pending.none { shipped.containsKey(it) })
        assertTrue("the spec names twenty pedals", shipped.size + pending.size == 20)
        pending.forEach { id -> Modules.byId(id) }
    }
}
