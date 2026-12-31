package com.altomedia.altomagic

import com.altomedia.altomagic.model.CuratedPresets
import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shipped library is thirteen patches in two banks; every slot must play. */
class PresetBankTest {

    private val presets = CuratedPresets.build()

    @Test
    fun bankHoldsTheConvertedLibrary() {
        assertEquals(13, presets.size)
        assertEquals(2, Modules.BANK_COUNT)
        assertEquals(10, Modules.SLOTS.size)
        assertEquals(13, presets.map { it.slotLabel }.distinct().size)
        assertEquals(13, presets.map { it.name }.distinct().size)
        // Bank 01 is full, bank 02 holds the last three patches and leaves D..J to the player.
        assertEquals(10, presets.count { it.bank == 1 })
        assertEquals(3, presets.count { it.bank == 2 })
    }

    @Test
    fun everySlotIsAddressedExactlyOnce() {
        for (preset in presets) {
            assertTrue(preset.bank in 1..Modules.BANK_COUNT)
            assertTrue(preset.slot in Modules.SLOTS.indices)
            assertEquals(
                "${preset.slotLabel}",
                1,
                presets.count { it.bank == preset.bank && it.slot == preset.slot },
            )
        }
    }

    @Test
    fun theLibraryCarriesTheAmplifierChains() {
        // Every converted patch drives an amplifier and a cabinet, and the family decides
        // the preamp mode: the Fenders are clean, the Marshalls vintage, the hot rods hot.
        for (preset in presets) {
            assertTrue("${preset.slotLabel} has no preamp", preset.isOn("preamp"))
            assertTrue("${preset.slotLabel} has no cab", preset.isOn("cab"))
            assertTrue("${preset.slotLabel} preamp mode", preset.type("preamp") in 0..2)
            assertTrue("${preset.slotLabel} cab mode", preset.type("cab") in 0..3)
        }
        val texas = presets.first { it.name == "TEXAS BLUES" }
        assertEquals(1, texas.type("preamp"))       // Twin: CLEAN
        val rect = presets.first { it.name == "RECT LEAD" }
        assertEquals(2, rect.type("preamp"))        // Rectifier: HOT
        assertTrue(rect.isOn("dist"))
        val ambient = presets.first { it.name == "AMBIENT FUZZ" }
        assertTrue(ambient.isOn("delay"))
        assertTrue(ambient.isOn("reverb"))
        val clean = presets.first { it.name == "DELUXE CLEAN" }
        assertTrue(clean.isOn("comp"))
        // The modulation block shows up where the reference had one switched on.
        assertTrue(presets.any { it.isOn("chorus") })
    }

    @Test
    fun everyPresetCarriesTheFullBoard() {
        for (preset in presets) {
            assertEquals(Modules.ALL.size, preset.values.size)
            for (module in Modules.ALL) {
                assertEquals(
                    "${preset.slotLabel} ${module.id}",
                    // Every console stores its own pots and the studio strip that fills it.
                    module.slotCount,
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
    fun everyPatchNamesItsGenre() {
        for (preset in presets) {
            assertTrue("${preset.slotLabel} has no genre", preset.genre.isNotBlank())
            assertTrue("${preset.slotLabel} has no tags", preset.tags.isNotEmpty())
        }
    }
}
