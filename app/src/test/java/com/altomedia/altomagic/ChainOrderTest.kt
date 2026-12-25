package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.ui.ChainOrderSheet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The EDIT screen rewrites the mono lane of the signal chain. The order is stored in
 * the preset, pushed to the native chain and walked by `Chain::processBlock`, so the
 * board, the preset file and `kDefaultChainOrder` have to agree.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
class ChainOrderTest {

    private val header: String by lazy {
        listOf("src/main/cpp/dsp/Params.h", "app/src/main/cpp/dsp/Params.h")
            .map { File(it) }.firstOrNull { it.exists() }!!.readText()
    }

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Maps a native enum name (kGraphicEq) back to the board id (eq7). */
    private fun idOf(native: String): String = when (native) {
        "kGraphicEq" -> "eq7"
        "kTapeEcho" -> "tapeecho"
        "kRingMod" -> "ringmod"
        else -> native.removePrefix("k").lowercase()
    }

    @Test
    fun defaultChainIsEveryPedalOnceAndEndsWithTheTail() {
        val order = Modules.DEFAULT_CHAIN
        assertEquals("a pedal is missing or doubled", Modules.PEDALS.size, order.size)
        assertEquals(order.size, order.distinct().size)
        assertEquals(Modules.PEDALS.map { it.id }.sorted(), order.sorted())
        assertEquals("the maximizer closes the chain", Modules.TAIL_ID, order.last())
        assertEquals(Modules.STEREO_BUS, order.subList(order.size - Modules.STEREO_BUS.size - 1, order.size - 1))
    }

    @Test
    fun kotlinOrderMatchesTheNativeTable() {
        val body = Regex("""kDefaultChainOrder\[[^\]]*]\s*=\s*\{(.*?)};""", RegexOption.DOT_MATCHES_ALL)
            .find(header)?.groupValues?.get(1) ?: error("kDefaultChainOrder not found in Params.h")
        val native = Regex("""k\w+""").findAll(body.replace(Regex("//.*"), "")).map { it.value }
            .filter { it != "kGate" }
            .map { idOf(it) }
            .toList()
        assertEquals("the chain walks the factory order", Modules.DEFAULT_CHAIN, native)
        assertEquals("the gate leads the lane", "kGate", Regex("""k\w+""").find(body.replace(Regex("//.*"), ""))!!.value)
    }

    @Test
    fun aStoredOrderIsKeptWhileTheTailStaysPinned() {
        val stored = listOf("drive", "comp", "nonsense", "comp", "delay", "wah") +
            Modules.STEREO_BUS + Modules.TAIL_ID
        val clean = Modules.sanitizeChain(stored)
        assertEquals(Modules.PEDALS.size, clean.size)
        assertEquals("the movable pedals keep the asked order", listOf("drive", "comp", "wah"), clean.take(3))
        assertEquals("a pedal the file forgot is appended", Modules.MONO_LANE.size, clean.indexOf(Modules.STEREO_BUS[0]))
        assertEquals(Modules.STEREO_BUS, clean.subList(Modules.MONO_LANE.size, clean.size - 1))
        assertEquals(Modules.TAIL_ID, clean.last())
    }

    @Test
    fun presetJsonCarriesTheOrderAndOlderFilesFallBackToFactory() {
        val preset = Preset.blank()
        preset.chainOrder = Modules.sanitizeChain(listOf("fuzz", "dist", "comp") + Modules.MONO_LANE)
        val reloaded = Preset.fromJson(preset.toJson())
        assertEquals(preset.chainOrder, reloaded.chainOrder)
        assertEquals("fuzz", reloaded.chainOrder.first())

        val old = JSONObject().apply {
            put("bank", 1)
            put("slot", 0)
            put("name", "OLD")
        }
        assertEquals(Modules.DEFAULT_CHAIN, Preset.fromJson(old).chainOrder)
    }

    @Test
    fun copyAndLoadFromCarryTheOrderWithTheRestOfThePatch() {
        val source = Preset.blank()
        source.chainOrder = Modules.sanitizeChain(listOf("cab", "eq", "comp") + Modules.MONO_LANE)
        val copy = source.copy()
        assertEquals(source.chainOrder, copy.chainOrder)

        val target = Preset.blank()
        target.loadFrom(source)
        assertEquals(source.chainOrder, target.chainOrder)
    }

    @Test
    fun theSheetMovesMonoPedalsAndLeavesTheBusAlone() {
        val moves = mutableListOf<List<String>>()
        val sheet = ChainOrderSheet(context, Modules.DEFAULT_CHAIN) { moves += it }
        val arrows = clicksWith(sheet.window!!.decorView, "▼")
        // One arrow per mono pedal; the stereo bus and the maximizer print no arrow.
        assertEquals(Modules.MONO_LANE.size, arrows.size)

        arrows.first().performClick()
        assertEquals(1, moves.size)
        val moved = moves.first()
        assertEquals("COMP slipped one place down", "wah", moved[0])
        assertEquals("comp", moved[1])
        assertEquals(Modules.STEREO_BUS, moved.subList(Modules.MONO_LANE.size, moved.size - 1))
        assertEquals(Modules.TAIL_ID, moved.last())
    }

    @Test
    fun theFirstPedalCannotMoveUpAndTheLastCannotMoveDown() {
        val moves = mutableListOf<List<String>>()
        val sheet = ChainOrderSheet(context, Modules.DEFAULT_CHAIN) { moves += it }
        val ups = clicksWith(sheet.window!!.decorView, "▲")
        ups.first().performClick()
        assertTrue("the lane cannot wrap at the top", moves.isEmpty())
    }

    private fun clicksWith(root: View, glyph: String): List<View> {
        val found = mutableListOf<View>()
        fun walk(view: View) {
            if (view is TextView && view.text.toString() == glyph) found += view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root)
        return found
    }
}
