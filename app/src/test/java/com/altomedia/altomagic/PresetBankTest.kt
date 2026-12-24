package com.altomedia.altomagic

import com.altomedia.altomagic.model.CuratedPresets
import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shipped bank is 20 banks x 10 slots and every slot must be playable. */
class PresetBankTest {

    private val presets = CuratedPresets.build()

    @Test
    fun bankHoldsTwoHundredPresets() {
        assertEquals(200, presets.size)
        assertEquals(20, Modules.BANK_COUNT)
        assertEquals(10, Modules.SLOTS.size)
        assertEquals(200, presets.map { it.slotLabel }.distinct().size)
        assertEquals(200, presets.map { it.name }.distinct().size)
    }

    @Test
    fun everySlotIsAddressedExactlyOnce() {
        for (bank in 1..Modules.BANK_COUNT) {
            for (slot in Modules.SLOTS.indices) {
                assertEquals(
                    "bank $bank slot $slot",
                    1,
                    presets.count { it.bank == bank && it.slot == slot },
                )
            }
        }
    }

    @Test
    fun everyPresetCarriesTheFullBoard() {
        for (preset in presets) {
            assertEquals(Modules.ALL.size, preset.values.size)
            for (module in Modules.ALL) {
                assertEquals(
                    "${preset.slotLabel} ${module.id}",
                    module.params.size,
                    preset.values.getValue(module.id).size,
                )
            }
        }
    }

    @Test
    fun everyKnobStaysInsideItsTravel() {
        for (preset in presets) {
            for (module in Modules.ALL) {
                val values = preset.values.getValue(module.id)
                module.params.forEachIndexed { index, param ->
                    val value = values[index]
                    assertTrue(
                        "${preset.slotLabel} ${module.id}.${param.id}=$value outside " +
                            "${param.min}..${param.max}",
                        value >= param.min && value <= param.max,
                    )
                }
            }
        }
    }

    @Test
    fun everyModeIndexIsValid() {
        for (preset in presets) {
            for (module in Modules.ALL) {
                val count = module.types?.size ?: continue
                val type = preset.type(module.id)
                assertTrue("${preset.slotLabel} ${module.id} mode $type", type in 0 until count)
            }
        }
    }

    @Test
    fun everyPresetSwitchesSomethingOn() {
        for (preset in presets) {
            val active = Modules.FX_MODULES.count { preset.isOn(it.id) }
            assertTrue("${preset.slotLabel} is an empty patch", active >= 2)
        }
    }

    @Test
    fun tempoStaysInTheUsableRange() {
        for (preset in presets) {
            assertTrue("${preset.slotLabel} tempo ${preset.tempo}", preset.tempo in 40f..220f)
        }
    }

    @Test
    fun banksFollowTheTenRecipes() {
        // Bank 4 (metal) must drive the distortion, bank 1 (clean) must not.
        assertTrue(presets.first { it.bank == 4 }.isOn("dist"))
        assertTrue(presets.first { it.bank == 4 }.isOn("eq7"))
        assertTrue(presets.first { it.bank == 1 }.isOn("comp"))
        assertTrue(!presets.first { it.bank == 1 }.isOn("dist"))
        assertTrue(presets.first { it.bank == 2 }.isOn("spring"))
        assertTrue(presets.first { it.bank == 5 }.isOn("pingpong"))
        assertTrue(presets.first { it.bank == 8 }.isOn("shimmer"))
    }
}
