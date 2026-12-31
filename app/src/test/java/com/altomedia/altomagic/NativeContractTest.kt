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

    private val extraNative: String by lazy {
        listOf("src/main/cpp/CrashHandler.cpp", "app/src/main/cpp/CrashHandler.cpp")
            .map { File(it) }.firstOrNull { it.exists() }?.readText() ?: ""
    }

    private val bridge: String by lazy {
        val candidates = listOf("src/main/cpp/jni_bridge.cpp", "app/src/main/cpp/jni_bridge.cpp")
        candidates.map { File(it) }.firstOrNull { it.exists() }?.readText()
            ?: error("jni_bridge.cpp not found from ${File(".").absolutePath}")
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
        // Both halves of the contract, spelled out: the 29 native indices in order
        // and the 29 Kotlin module ids in the same order.
        val expectedNative = listOf(
            "kGate", "kComp", "kWah", "kSwell", "kBooster", "kDrive", "kDist", "kFuzz",
            "kPreamp", "kCab", "kEq", "kPitch", "kHarmonist", "kChorus", "kFlanger",
            "kPhaser", "kTremolo", "kDelay", "kTapeEcho", "kReverb", "kSpring",
            "kRingMod", "kBitcrush", "kGraphicEq", "kMaximizer", "kVibrato", "kRotary",
            "kAcoustic", "kGlobal",
        )
        val expectedIds = listOf(
            "gate", "comp", "wah", "swell", "booster", "drive", "dist", "fuzz",
            "preamp", "cab", "eq", "pitch", "harmonist", "chorus", "flanger",
            "phaser", "tremolo", "delay", "tapeecho", "reverb", "spring",
            "ringmod", "bitcrush", "eq7", "maximizer", "vibrato", "rotary",
            "acoustic", "global",
        )
        assertEquals("native module indices", expectedNative, native)
        assertEquals("Kotlin module ids", expectedIds, Modules.ALL.map { it.id })
        assertEquals(29, native.size)
    }

    @Test
    fun paramCountsMatchTheNativeTable() {
        val counts = ints("kParamCount")
        assertEquals("kParamCount covers every module", Modules.ALL.size, counts.size)
        Modules.ALL.forEachIndexed { index, module ->
            val own = module.params.count { !it.id.startsWith("strip") }
            assertEquals("${module.id} knob count", own, counts[index])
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

    /**
     * A declared `external fun` without a `Java_...` entry point only fails on the
     * device, as an UnsatisfiedLinkError the moment the app calls it - which is how
     * 1.5.0 shipped a build that died on engine start (`nativeSoftReset`).
     */
    @Test
    fun everyExternalFunctionHasAJniEntryPoint() {
        val kotlin = File("src/main/java/com/altomedia/altomagic/audio/NativeEngine.kt")
            .takeIf { it.exists() }
            ?: File("app/src/main/java/com/altomedia/altomagic/audio/NativeEngine.kt")
        val declared = Regex("""external fun (\w+)""").findAll(kotlin.readText())
            .map { it.groupValues[1] }.toList()
        assertTrue("NativeEngine declares no externals", declared.size > 10)
        val missing = declared.filter { name ->
            !bridge.contains("Java_com_altomedia_altomagic_audio_NativeEngine_$name(") &&
                !extraNative.contains("Java_com_altomedia_altomagic_audio_NativeEngine_$name(")
        }
        assertEquals("declared in Kotlin but never exported by the bridge", emptyList<String>(), missing)
    }

    @Test
    fun defaultsExistForEveryKnob() {
        val defaults = Regex("""kDefaults\[ParamCount]\s*=\s*\{(.*?)};""", RegexOption.DOT_MATCHES_ALL)
            .find(header)?.groupValues?.get(1)?.replace(Regex("//.*"), "")
        requireNotNull(defaults)
        val values = Regex("""-?\d+\.?\d*f?""").findAll(defaults).count()
        assertEquals("one default per knob", Modules.ALL.sumOf { m -> m.params.count { !it.id.startsWith("strip") } }, values)
    }
}
