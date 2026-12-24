package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Kotlin board and the native chain are two halves of one contract: module
 * order, knob counts and mode slots must line up or a knob writes into the wrong
 * DSP parameter. These tests read `dsp/Params.h` and compare it with [Modules].
 */
class NativeContractTest {

    private val header: String by lazy {
        val candidates = listOf("src/main/cpp/dsp/Params.h", "app/src/main/cpp/dsp/Params.h")
        val file = candidates.map { File(it) }.firstOrNull { it.exists() }
            ?: error("dsp/Params.h not found from ${File(".").absolutePath}")
        file.readText()
    }

    private fun arrayBody(name: String): String {
        val match = Regex("""$name\[[^\]]*]\s*=\s*\{(.*?)};""", RegexOption.DOT_MATCHES_ALL).find(header)
            ?: error("$name table not found in Params.h")
        return match.groupValues[1]
    }

    private fun ints(name: String): List<Int> =
        Regex("""\d+""").findAll(arrayBody(name).replace(Regex("//.*"), "")).map { it.value.toInt() }.toList()

    @Test
    fun moduleOrderMatchesTheNativeIndex() {
        val enumBody = Regex("""enum ModuleIndex : int \{(.*?)};""", RegexOption.DOT_MATCHES_ALL)
            .find(header)?.groupValues?.get(1) ?: error("ModuleIndex not found")
        val native = enumBody.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "kModuleCount" }
        // Both halves of the contract, spelled out: the 30 native indices in order
        // and the 30 Kotlin module ids in the same order.
        val expectedNative = listOf(
            "kGate", "kComp", "kWah", "kSwell", "kBooster", "kDrive", "kDist", "kFuzz",
            "kPreamp", "kCab", "kEq", "kPitch", "kHarmonist", "kChorus", "kFlanger",
            "kPhaser", "kTremolo", "kRingMod", "kBitCrush", "kDelay", "kTapeEcho",
            "kPingPong", "kReverb", "kSpring", "kShimmer", "kIr", "kEq7", "kLimiter",
            "kSendRet", "kGlobal",
        )
        val expectedIds = listOf(
            "gate", "comp", "wah", "swell", "booster", "drive", "dist", "fuzz",
            "preamp", "cab", "eq", "pitch", "harmonist", "chorus", "flanger",
            "phaser", "tremolo", "ringmod", "bitcrush", "delay", "tapeecho",
            "pingpong", "reverb", "spring", "shimmer", "ir", "eq7", "limiter",
            "sendret", "global",
        )
        assertEquals("native module indices", expectedNative, native)
        assertEquals("Kotlin module ids", expectedIds, Modules.ALL.map { it.id })
        assertEquals(30, native.size)
    }

    @Test
    fun paramCountsMatchTheNativeTable() {
        val counts = ints("kParamCount")
        assertEquals("kParamCount covers every module", Modules.ALL.size, counts.size)
        Modules.ALL.forEachIndexed { index, module ->
            assertEquals("${module.id} knob count", module.params.size, counts[index])
        }
    }

    @Test
    fun typeSlotsMatchTheNativeEnum() {
        val enumBody = Regex("""enum TypeSlot : int \{(.*?)};""", RegexOption.DOT_MATCHES_ALL)
            .find(header)?.groupValues?.get(1) ?: error("TypeSlot not found")
        val slots = enumBody.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "kTypeCount" }
            .map { it.substringBefore('=').trim() }
        val declared = Modules.ALL.mapNotNull { it.typeSlot }
        assertEquals("every mode slot is unique", declared.distinct().size, declared.size)
        assertTrue(
            "a module points past kTypeCount",
            declared.max() < slots.size,
        )
        assertEquals("each TypeSlot is used by one module", slots.size, declared.size)
    }

    @Test
    fun defaultsExistForEveryKnob() {
        val defaults = Regex("""kDefaults\[ParamCount]\s*=\s*\{(.*?)};""", RegexOption.DOT_MATCHES_ALL)
            .find(header)?.groupValues?.get(1)?.replace(Regex("//.*"), "")
        requireNotNull(defaults)
        val values = Regex("""-?\d+\.?\d*f?""").findAll(defaults).count()
        assertEquals("one default per knob", Modules.ALL.sumOf { it.params.size }, values)
    }
}
