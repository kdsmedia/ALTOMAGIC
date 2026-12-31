package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A pedal console is twelve potentiometers: the pedal's own pots, then the studio strip
 * that `PedalStrip.h` runs after it. The strip is declared twice - once as C++ band codes,
 * once as Kotlin `stripN` parameters - so this test reads the header and fails the build
 * the moment the two disagree. Without it a pedal could print eleven pots, or a knob could
 * drive a filter its label does not name.
 */
class StripContractTest {

    private val header: String by lazy {
        listOf(
            File("src/main/cpp/dsp/PedalStrip.h"),
            File("app/src/main/cpp/dsp/PedalStrip.h"),
        ).first { it.exists() }.readText()
    }

    /** The label the console prints for each band code of `PedalStrip::process`. */
    private val bandLabel = listOf(
        "OUTPUT", "LOW CUT", "HIGH CUT", "BASS", "MID", "TREBLE", "PRESENCE", "AIR",
        "BODY", "LOW MID", "UPPER MID",
    )

    private val aliases = mapOf("GraphicEq" to "eq7", "RingMod" to "ringmod", "TapeEcho" to "tapeecho")

    private fun moduleId(symbol: String): String? {
        val camel = symbol.removePrefix("k")
        aliases[camel]?.let { return it }
        return Modules.ALL.firstOrNull { it.id.equals(camel, ignoreCase = true) }?.id
    }

    private fun nativeBands(): Map<String, List<Int>> {
        val out = LinkedHashMap<String, List<Int>>()
        val row = Regex("""add\((k\w+),\s*\{([^}]*)\}\)""")
        for (m in row.findAll(header)) {
            val id = moduleId(m.groupValues[1]) ?: continue
            out[id] = m.groupValues[2].split(',').map { it.trim().toInt() }
        }
        return out
    }

    @Test
    fun everyPedalConsoleIsTwelvePots() {
        for (module in Modules.PEDALS) {
            assertEquals("${module.id} prints a full console", 12, module.params.size)
            assertEquals(
                "${module.id} never prints a pot twice",
                module.params.size,
                module.params.map { it.id }.toSet().size,
            )
        }
    }

    @Test
    fun everyStripPotIsBackedByANativeBand() {
        val native = nativeBands()
        for (module in Modules.PEDALS) {
            val strip = module.params.filter { it.id.startsWith("strip") }
            val bands = native[module.id] ?: emptyList()
            assertEquals(
                "${module.id}: PedalStrip.h must run one band per strip pot",
                strip.size,
                bands.size,
            )
            strip.forEachIndexed { slot, param ->
                assertEquals(
                    "${module.id} strip$slot label",
                    bandLabel[bands[slot]],
                    param.label,
                )
            }
        }
    }

    @Test
    fun theStripStaysNeutralAtItsFactoryValue() {
        for (module in Modules.PEDALS) {
            module.params.filter { it.id.startsWith("strip") }.forEach { param ->
                assertEquals(
                    "${module.id} ${param.label} must be flat so old presets keep their sound",
                    0f,
                    param.default,
                    0f,
                )
            }
        }
    }

    @Test
    fun aBandCodeOutsideTheSwitchWouldBeALie() {
        val native = nativeBands()
        assertTrue("the header declares the strip table", native.size >= 19)
        native.values.flatten().forEach { code ->
            assertTrue("band $code has no label", code in bandLabel.indices)
        }
    }
}
