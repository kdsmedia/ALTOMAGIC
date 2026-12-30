package com.altomedia.altomagic

import com.altomedia.altomagic.model.CuratedPresets
import com.altomedia.altomagic.model.Modules
import org.junit.Test
import java.io.File

/**
 * Writes every shipped preset to `/tmp/altomagic-presets.json` so the host harness
 * (`tools/dspcheck.cpp --presets`) can render each patch through the real native chain
 * and measure level, tail and self-noise. Without this dump the presets are only ever
 * checked as data, never as sound.
 */
class PresetDumpTest {

    @Test
    fun dumpPresetsForTheHostHarness() {
        val presets = CuratedPresets.build()
        val root = StringBuilder("[")
        presets.forEachIndexed { index, preset ->
            if (index > 0) root.append(',')
            root.append("{\"name\":\"${preset.name}\",\"bank\":${preset.bank},")
            root.append("\"slot\":${preset.slot},\"trim\":${preset.trimDb},")
            root.append("\"modules\":[")
            var first = true
            Modules.ALL.forEach { module ->
                val values = preset.values[module.id] ?: return@forEach
                if (!first) root.append(',')
                first = false
                root.append("{\"id\":\"${module.id}\",\"on\":${preset.isOn(module.id)},")
                root.append("\"type\":${preset.types[module.id] ?: 0},\"params\":[")
                values.forEachIndexed { i, v ->
                    if (i > 0) root.append(',')
                    root.append(v.toString())
                }
                root.append("]}")
            }
            root.append("]}")
        }
        root.append(']')
        File("/tmp/altomagic-presets.json").writeText(root.toString())
        check(presets.size == CuratedPresets.PATCHES.size) {
            "expected ${CuratedPresets.PATCHES.size} presets, got ${presets.size}"
        }
    }
}
