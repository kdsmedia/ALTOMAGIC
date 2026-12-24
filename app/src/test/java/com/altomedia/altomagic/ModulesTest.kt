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
        assertEquals(25, Modules.ALL.size)
        assertEquals(23, Modules.FX_MODULES.size)
        assertEquals(3, Modules.PAGE_COUNT)
        // The gate no longer takes a deck plate (its knobs live under POWER), so the
        // last page carries one plate fewer.
        assertEquals(listOf(8, 8, 7), Modules.PAGES.map { it.size })
        assertEquals(Modules.FX_MODULES, Modules.PAGES.flatten())
        assertEquals(Modules.FX_MODULES.size, Modules.fxFoot(0).size + Modules.fxFoot(1).size + Modules.fxFoot(2).size)
    }

    @Test
    fun knobCountMatchesDspParamCount() {
        assertEquals(129, Modules.ALL.sumOf { it.params.size })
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
            "TUBE DRIVER" to "OD-1",
            "HI-GAIN DIST" to "DS-3",
            "VINTAGE FUZZ" to "FZ-4",
            "ANALOG CHORUS" to "CH-5",
            "JET FLANGER" to "FL-6",
            "PHASE SHIFTER" to "PH-7",
            "STEREO TREMOLO" to "TR-8",
            "3-BAND EQ" to "EQ-3",
            "ANALOG DELAY" to "DL-4",
            "HALL REVERB" to "RV-7",
            "SPEAKER CAB" to "CB-1",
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
    }
}
