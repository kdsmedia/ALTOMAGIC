package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
class ModulesTest {

    @Test
    fun theBoardIsTwentyPedalsInTheSpecOrder() {
        assertEquals(
            listOf(
                "COMP", "WAH", "SHELL", "BORVE", "DRST", "DIST", "FUZZ", "PREAMP", "CAB", "EQ",
                "PITCH", "HARM", "CHORUS", "FLANGER", "PHASER", "ZENM", "TREM", "TAPE", "REV", "DELAY",
            ),
            Modules.BOARD.map { it.short },
        )
        assertEquals("ten a row, two rows", 20, Modules.BOARD.size)
        assertEquals("no pedal twice", 20, Modules.BOARD.distinctBy { it.id }.size)
        // The board is a display order: every pedal on it is still one the chain can route.
        Modules.BOARD.forEach { assertTrue(it.id, Modules.PEDALS.any { p -> p.id == it.id }) }
    }

    @Test
    fun theBoardIsTwentySevenPedalsFourteenPerRow() {
        assertEquals(29, Modules.ALL.size)
        assertEquals(27, Modules.PEDALS.size)
        assertEquals(27, Modules.FX_MODULES.size)
        // Exactly two rows, every pedal reachable from the board.
        assertEquals(2, Modules.PEDAL_ROWS.size)
        assertEquals(listOf(14, 13), Modules.PEDAL_ROWS.map { it.size })
        assertEquals(Modules.PEDALS, Modules.PEDAL_ROWS.flatten())
        assertEquals(27, Modules.pedalFoot(0).size + Modules.pedalFoot(1).size)
        assertEquals(Modules.PEDALS, Modules.pedalFoot(0).map { Modules.byId(it.moduleId!!) } +
            Modules.pedalFoot(1).map { Modules.byId(it.moduleId!!) })
    }

    @Test
    fun theDeckShowsTheSelectedPedalAndTheGlobalBlock() {
        assertEquals(2, Modules.deck(0).size)
        assertEquals(Modules.PEDALS.first().id, Modules.deck(0)[0].id)
        assertEquals("global", Modules.deck(0)[1].id)
        assertEquals(Modules.PEDALS.last().id, Modules.deck(26)[0].id)
        // Out-of-range asks clamp instead of throwing.
        assertEquals(Modules.PEDALS.last().id, Modules.deck(99)[0].id)
    }

    @Test
    fun knobCountMatchesDspParamCount() {
        // 200 pots the pedals own, plus the 136 studio strip knobs that fill every pedal
        // console to twelve. The native table only knows the own pots; the strip rides in
        // ParamStore::strip (see kParamCount and nativeSetParam in jni_bridge.cpp).
        assertEquals(200, Modules.ALL.sumOf { m -> m.params.count { !it.id.startsWith("strip") } })
        assertEquals(336, Modules.ALL.sumOf { it.params.size })
    }

    /**
     * The compressor's KNEE is a console control, not a plate pot: a factory value of 0 dB
     * is the hard knee the 1.5.36 library was measured with, so no shipped preset moves.
     */
    @Test
    fun theCompressorCarriesASoftKneeOnTheConsoleOnly() {
        val comp = Modules.byId("comp")
        val knee = comp.params.firstOrNull { it.id == "knee" }
        assertNotNull("the compressor must expose KNEE", knee)
        assertEquals(0f, knee!!.default, 0f)
        assertEquals(24f, knee.max, 0f)
        assertEquals("dB", knee.unit)
        assertFalse("KNEE belongs to the console, not the plate", knee.primary)
        assertEquals("SUSTAIN closes the comp list, appended after the knee", "sustain", comp.params.last { !it.id.startsWith("strip") }.id)
        assertNotNull("the compressor must expose SUSTAIN", comp.params.firstOrNull { it.id == "sustain" })
    }

    @Test
    fun mixGroupsResolveToRealPots() {
        for (module in Modules.ALL) {
            val ids = module.params.map { it.id }
            for (mixId in module.mixIds) {
                assertTrue("${module.id} declares unknown mix pot $mixId", mixId in ids)
            }
            assertEquals(module.params.size, module.mixParams.size + module.otherParams.size)
        }
        assertEquals(0, Modules.byId("gate").mixParams.size)
        assertEquals(2, Modules.byId("drive").mixParams.size)
        assertEquals(4, Modules.byId("global").mixParams.size)
    }

    @Test
    fun everyStompableModuleExposesMixOrLevel() {
        for (module in Modules.FX_MODULES) {
            if (module.id == "gate") continue
            assertTrue("${module.id} has no mix pot", module.mixParams.isNotEmpty())
        }
    }

    @Test
    fun defaultsStayInsideKnobTravel() {
        for (module in Modules.ALL) {
            for (param in module.params) {
                assertTrue(
                    "${module.id}.${param.id} default outside range",
                    param.default >= param.min && param.default <= param.max,
                )
            }
        }
    }

    /**
     * The gate ships with the settings that keep it from chattering on pickup hiss.
     *
     * The owner reported "kretek-kretek" on quiet passages: at 5 dB of hysteresis the gate
     * re-opened on its own hiss between phrases, and every re-open is a step in the
     * waveform. Nine dB and a 90 ms hold make it open once and stay open.
     */
    @Test
    fun theGateShipsWithAntiChatterSettings() {
        val gate = Modules.byId("gate")
        val hysteresis = gate.params.first { it.id == "hysteresis" }.default
        val hold = gate.params.first { it.id == "hold" }.default
        val threshold = gate.params.first { it.id == "threshold" }.default
        assertTrue("hysteresis $hysteresis dB is too tight to stop chatter", hysteresis >= 8f)
        assertTrue("hold $hold ms is shorter than a note's decay", hold >= 60f)
        assertTrue("threshold $threshold dB leaves the pickup hiss open", threshold <= -50f)
    }

    @Test
    fun pedalListCarriesEveryRequestedModel() {
        // The "PILIH PEDAL" list must show exactly these pedals with these codes.
        val expected = listOf(
            "COMPRESSOR" to "CP-2",
            "AUTO WAH" to "AW-1",
            "SLOW GEAR" to "SG-1",
            "CLEAN BOOST" to "CB-0",
            "TUBE DRIVER" to "OD-1",
            "DISTORTION" to "DS-3",
            "VINTAGE FUZZ" to "FZ-4",
            "ANALOG PREAMP" to "AP-5",
            "SPEAKER CAB" to "CB-1",
            "3-BAND EQ" to "EQ-3",
            "OCTAVER" to "OC-1",
            "PITCH HARMONIZER" to "PS-2",
            "ANALOG CHORUS" to "CH-5",
            "JET FLANGER" to "FL-6",
            "PHASE SHIFTER" to "PH-7",
            "STEREO TREMOLO" to "TR-8",
            "ANALOG DELAY" to "DL-4",
            "TAPE ECHO" to "TE-7",
            "HALL REVERB" to "RV-7",
            "SPRING REVERB" to "SR-5",
            "ZENM" to "ZM-3",
            "BITCRUSHER LO-FI" to "BC-4",
            "7-BAND GRAPHIC EQ" to "EQ-7",
            "LIMITER MAXIMIZER" to "LM-1",
            "VIBRATO" to "VB-1",
            "ROTARY SPEAKER" to "RT-2",
            "ACOUSTIC SIM" to "AS-3",
        )
        val board = Modules.PEDALS.map { it.title.uppercase() to it.code }
        assertEquals(expected, board)
        assertEquals(
            "every pedal needs a unique model code",
            Modules.ALL.size,
            Modules.ALL.map { it.code }.distinct().size,
        )
        // Every pedal model plus the always-on gate and the global block.
        assertEquals(29, Modules.ALL.map { it.code }.distinct().size)
    }
}
