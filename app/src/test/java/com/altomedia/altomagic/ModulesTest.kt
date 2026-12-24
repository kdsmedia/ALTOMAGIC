package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
class ModulesTest {

    @Test
    fun deckPagesCoverEveryFxBlock() {
        assertEquals(30, Modules.ALL.size)
        assertEquals(28, Modules.FX_MODULES.size)
        assertEquals(4, Modules.PAGE_COUNT)
        // Seven plates a page: 28 FX blocks divide evenly, so no page is short.
        assertEquals(listOf(7, 7, 7, 7), Modules.PAGES.map { it.size })
        assertEquals(Modules.FX_MODULES, Modules.PAGES.flatten())
        assertEquals(
            Modules.FX_MODULES.size,
            (0 until Modules.PAGE_COUNT).sumOf { Modules.fxFoot(it).size },
        )
    }

    @Test
    fun knobCountMatchesDspParamCount() {
        assertEquals(151, Modules.ALL.sumOf { it.params.size })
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

    @Test
    fun pedalListCarriesEveryRequestedModel() {
        // The "PILIH PEDAL" list must show exactly these pedals with these codes.
        val expected = listOf(
            "NOISE GATE" to "NG-9",
            "COMPRESSOR" to "CP-2",
            "AUTO WAH" to "AW-1",
            "SLOW GEAR" to "SG-1",
            "CLEAN BOOST" to "CB-0",
            "TUBE DRIVER" to "OD-1",
            "HI-GAIN DIST" to "DS-3",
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
            "RING MODULATOR" to "RM-3",
            "BITCRUSH LO-FI" to "BC-4",
            "ANALOG DELAY" to "DL-4",
            "TAPE ECHO" to "TE-7",
            "PING-PONG DELAY" to "PP-8",
            "HALL REVERB" to "RV-7",
            "SPRING REVERB" to "SR-5",
            "SHIMMER REVERB" to "SH-6",
            "CAB IR LOADER" to "IR-9",
            "7-BAND GRAPHIC EQ" to "EQ-7",
            "LIMITER MAXIMIZER" to "LM-1",
            "FX SEND / RETURN" to "FX-0",
            "GLOBAL / MIX" to "GL-1",
        )
        val board = Modules.ALL.map { it.title.uppercase() to it.code }
        expected.forEach { pedal ->
            assertTrue("pedal ${pedal.first} · ${pedal.second} is missing", pedal in board)
        }
        assertEquals(
            "every pedal needs a unique model code",
            Modules.ALL.size,
            Modules.ALL.map { it.code }.distinct().size,
        )
        // Exactly the 30 models of the audit: 17 core + 13 more.
        assertEquals(30, Modules.ALL.map { it.code }.distinct().size)
    }
}
