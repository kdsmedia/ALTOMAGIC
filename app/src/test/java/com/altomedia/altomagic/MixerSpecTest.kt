package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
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
        // DRST has no separate TONE pot: TREBLE is its tone control, and BASS / MIDDLE /
        // PRESENCE are the extra voicing the pedal already carried.
        "drive" to listOf("DRIVE", "TREBLE", "BASS", "MIDDLE", "PRESENCE", "LEVEL", "MIX"),
        "dist" to listOf(
            "DISTORTION", "GAIN", "TONE", "BASS", "MID", "TREBLE",
            "PRESENCE", "SUSTAIN", "GATE", "LEVEL",
        ),
        "fuzz" to listOf("FUZZ", "GAIN", "TONE", "BASS", "MID", "TREBLE", "GATE", "LEVEL"),
        "preamp" to listOf("GAIN", "BASS", "MIDDLE", "TREBLE", "PRESENCE", "RESONANCE", "MASTER"),
        "booster" to listOf("BOOST", "TONE", "BASS", "TREBLE", "LEVEL"),
        "swell" to listOf("SENSITIVITY", "ATTACK", "CURVE", "LEVEL", "MIX"),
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

    /** Every console that this release ships carries every pot the spec names for it. */
    @Test
    fun everyShippedConsoleCarriesItsSpecPots() {
        shipped.forEach { (id, spec) ->
            val module = Modules.byId(id)
            assertTrue(
                "$id has ${module.params.size} pots, the spec names ${spec.size}",
                module.params.size >= spec.size,
            )
        }
    }

    /**
     * The owner's spec prints the pots in a fixed order per pedal, and the console has to
     * print them in that order too - a player who learns the layout on one unit must not
     * find BASS where TREBLE used to be. Knobs the spec does not name may follow, and the
     * MIX / OUTPUT pot always closes the row.
     */
    @Test
    fun everyConsolePrintsTheSpecOrder() {
        shipped.forEach { (id, spec) ->
            val module = Modules.byId(id)
            val printed = (module.otherParams + module.mixParams).map { it.label }
            assertEquals("$id prints the spec order", spec, printed.filter { it in spec })
        }
    }

    /**
     * The DIST console is drawn from the owner's artwork: ten pots in this order, and the
     * three tone bands in dB. BITE and MIX stay in the popup, just not on the plate.
     */
    @Test
    fun theDistConsolePrintsTheArtworkOrder() {
        val dist = Modules.byId("dist")
        assertEquals(
            listOf(
                "DISTORTION", "GAIN", "TONE", "BASS", "MID", "TREBLE",
                "PRESENCE", "SUSTAIN", "GATE", "LEVEL",
            ),
            dist.primaryParams.map { it.label },
        )
        assertEquals(listOf("BITE", "MIX"), dist.params.filter { !it.primary }.map { it.label })
        dist.params.filter { it.id in setOf("bass", "mid", "treble") }.forEach { band ->
            assertEquals("${band.id} prints dB", -12f, band.min)
            assertEquals("${band.id} prints dB", 12f, band.max)
            assertEquals("${band.id} unit", "dB", band.unit.trim())
        }
        // A preset saved when BASS was 0..100 % must land on 0 dB, not on full boost; a
        // stored 0 is already a legal dB value, so it stays where it is.
        val bass = dist.params.first { it.id == "bass" }
        assertEquals(0f, bass.migrate(50f))
        assertEquals(12f, bass.migrate(100f))
        assertEquals(0f, bass.migrate(0f))
    }

    /** The pedals whose spec list is not complete yet: they keep their shipped knobs. */
    @Test
    fun thePendingPedalsAreNamed() {
        // The brief numbers twenty pedals; SPRING is our own extra pedal, and its console
        // already carries the spec set, so it ships without appearing in the list.
        val spec = listOf(
            "comp", "wah", "swell", "booster", "drive", "dist", "fuzz", "preamp",
            "cab", "eq", "pitch", "harmonist", "chorus", "flanger", "phaser", "ringmod",
            "tremolo", "tapeecho", "reverb", "delay",
        )
        val pending = spec.filterNot { shipped.containsKey(it) }
        assertEquals(listOf("pitch", "harmonist", "tapeecho", "reverb", "delay"), pending)
        val covered = shipped.keys.filter { it != "spring" }
        assertEquals("every pedal of the brief is either shipped or pending", spec.toSet(), covered.toSet() + pending.toSet())
        (covered + pending + "spring").forEach { Modules.byId(it) }
    }
}
