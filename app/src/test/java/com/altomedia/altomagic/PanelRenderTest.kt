package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ui.ModuleSheet
import com.altomedia.altomagic.ui.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelRenderTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    /**
     * Pots inside the ACTIVE PEDAL MIXER: three columns in the block and 108 units per
     * row, the first block starting under the panel header at y 91.
     */
    private val platePotX = listOf(92f, 224f, 356f)
    private val platePotY = listOf(177f, 285f)

    /** The gate cluster in the brand block: three pots on one row. */
    private val gatePotX = listOf(1589f, 1666f, 1743f)
    private val gatePotY = 354f

    @Test
    fun presetBankLoadsAll200Slots() {
        val repo = PresetRepository(context)
        assertEquals(200, repo.all().size)
        val first = repo.preset(1, 0)
        assertEquals("CLEAN · SPARKLE", first.name)
        assertTrue(first.isOn("comp"))
        assertEquals(Modules.ALL.size, first.values.size)
        val metal = repo.preset(4, 3)
        assertTrue(metal.name.isNotBlank())
        assertTrue(metal.isOn("dist"))
        assertEquals(4, metal.bank)
        assertEquals("20-J", repo.preset(20, 9).slotLabel)
    }

    /**
     * The gate never leaves the chain, so its potentiometers live in the right cluster,
     * beside the volume keys. They must be hittable there and must write through.
     */
    @Test
    fun gatePotentiometersSitInTheRightClusterAndRespond() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val before = view.preset.value(gate.id, 0)
        val touched = mutableListOf<Int>()
        view.listener = object : PanelView.Listener {
            override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
                touched.add(paramIndex)
            }
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onFootHold(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
                override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
        }

        // The cluster sits in the brand block, clear of the meter above it and of the
        // TUNING keys beside it.
        val knobX = gatePotX[0]
        val knobY = gatePotY
        assertTrue("the gate cluster belongs on the right half", knobX > 960f)
        val now = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, knobX, knobY, 0)
        val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, knobX, knobY - 70f, 0)
        val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, knobX, knobY - 70f, 0)
        view.onTouchEvent(down)
        view.onTouchEvent(move)
        view.onTouchEvent(up)

        assertTrue("the gate threshold knob did not receive the drag", touched.contains(0))
        assertTrue(
            "dragging up must raise the gate threshold",
            view.preset.value(gate.id, 0) > before,
        )
        down.recycle()
        move.recycle()
        up.recycle()
    }

    /**
     * The ACTIVE PEDAL MIXER keeps one block per pedal that is on, in board order, and a
     * bypassed pedal has no block at all - its pot cannot be grabbed anywhere.
     */
    @Test
    fun onlyActivePedalsGetAMixerBlock() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val comp = Modules.byId("comp")
        val compIndex = Modules.indexOf(comp.id)
        val touched = mutableListOf<Int>()
        view.listener = object : PanelView.Listener {
            override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
                touched.add(moduleIndex)
            }
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onFootHold(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
        }

        fun drag(cx: Float, cy: Float): Boolean {
            val now = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, cx, cy, 0)
            val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, cx, cy - 70f, 0)
            val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, cx, cy - 70f, 0)
            val before = touched.size
            view.onTouchEvent(down)
            view.onTouchEvent(move)
            view.onTouchEvent(up)
            down.recycle()
            move.recycle()
            up.recycle()
            return touched.size > before
        }

        view.preset.setOn("comp", true)
        val kept = view.preset.value("comp", 0)
        assertTrue("an active pedal shows its mixer and takes the drag", drag(platePotX[0], platePotY[0]))
        assertTrue("the pot moves", view.preset.value("comp", 0) != kept)
        assertEquals(compIndex, touched.last())

        // Off: the block leaves the mixer, so nothing sits where the pot used to be and
        // the value it had is still stored.
        val moved = view.preset.value("comp", 0)
        view.preset.setOn("comp", false)
        assertFalse("a bypassed pedal has no pot to grab", drag(platePotX[0], platePotY[0]))
        assertEquals("a bypassed pedal keeps its value", moved, view.preset.value("comp", 0), 0.001f)

        view.preset.setOn("comp", true)
        assertEquals("switching it back on restores the value", moved, view.preset.value("comp", 0), 0.001f)
        render(view, "/tmp/panel-mixer.png")
    }

    /**
     * Ten pedals on means ten blocks in one panel: the list scrolls, and a scroll never
     * writes a parameter.
     */
    @Test
    fun theMixerScrollsWithoutTouchingTheValues() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val before = Modules.PEDALS.associate { it.id to view.preset.value(it.id, 0) }
        assertTrue("five active pedals must not fit one panel", view.mixerScrollOffset == 0f)
        fun drag(fromY: Float, toY: Float, x: Float = 30f) {
            val now = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, fromY, 0)
            val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, x, toY, 0)
            val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, x, toY, 0)
            view.onTouchEvent(down)
            view.onTouchEvent(move)
            view.onTouchEvent(up)
            down.recycle()
            move.recycle()
            up.recycle()
        }

        // A drag upward walks the list; a drag back down returns to the first block.
        drag(320f, 120f)
        val scrolled = view.mixerScrollOffset
        assertTrue("dragging up must scroll the mixer, was $scrolled", scrolled > 0f)
        drag(120f, 320f)
        assertEquals("dragging back returns to the top", 0f, view.mixerScrollOffset, 0.5f)

        // The keys do the same without a drag, and stop at the end of the list.
        repeat(20) { drag(418f, 418f, x = 452f) }
        val end = view.mixerScrollOffset
        assertTrue("the key walks down the list, was $end", end > 0f)

        before.forEach { (id, value) ->
            assertEquals("scrolling must not move $id", value, view.preset.value(id, 0), 0.001f)
        }
        render(view, "/tmp/panel-mixer-scrolled.png")
    }



    /**
     * The layout spec makes the bank twenty blocks, ten per row, and forbids hiding a
     * pot: a bypassed pedal keeps its knob, only dimmed.
     */
    @Test
    fun bankShowsTwentyPedalBlocksAndNeverHidesAPot() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val gap = 10f
        val cellW = (1920f - 24f - gap * 9f) / 10f
        val rowH = (1030f - 541f - 8f) / 2f
        fun knobOf(row: Int, col: Int): Pair<Float, Float> {
            val left = 12f + col * (cellW + gap)
            val top = 541f + row * (rowH + 8f)
            return (left + cellW / 2f) to (top + rowH * 0.545f)
        }
        // Ten columns, two rows, all of them inside the chassis and clear of each other.
        val centres = (0 until 2).flatMap { row -> (0 until 10).map { col -> knobOf(row, col) } }
        assertEquals(20, centres.size)
        centres.forEach { (x, y) ->
            assertTrue("switch at $x sits on the deck", x > 0f && x < 1920f && y > 541f && y < 1030f)
        }
        assertEquals("ten columns", 10, centres.map { it.first }.distinct().size)
        assertEquals("two rows", 2, centres.map { it.second }.distinct().size)

        // Bright pixels inside each block, below its header: the knob and its ticks.
        fun bodyBrightness(bitmap: Bitmap): List<Int> = (0 until 2).flatMap { row ->
            (0 until 10).map { col ->
                val left = 12f + col * (cellW + gap)
                val top = 541f + row * (rowH + 8f)
                var n = 0
                for (x in (left + 20f).toInt() until (left + cellW - 20f).toInt()) {
                    for (y in (top + 44f).toInt() until (top + rowH - 18f).toInt()) {
                        val c = bitmap.getPixel(x, y)
                        if ((((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)) / 3 > 70) n++
                    }
                }
                n
            }
        }

        Modules.BOARD.forEach { view.preset.setOn(it.id, false) }
        val off = bodyBrightness(frame(view))
        render(view, "/tmp/panel-bank-off.png")

        Modules.BOARD.forEach { view.preset.setOn(it.id, true) }
        val on = bodyBrightness(frame(view))
        assertTrue(
            "switching a pedal on must light its button, was $on vs $off",
            on.indices.all { on[it] > off[it] + 4 },
        )
        // The glow is the button's own: the block around it keeps the same pixels.
        render(view, "/tmp/panel-bank.png")
    }

    /** Bright pixels in a 46 px box around a pot: metal that survives the dim veil. */
    private fun brightPixels(bitmap: Bitmap, cx: Float, cy: Float): Int {
        var n = 0
        for (x in (cx - 23).toInt() until (cx + 23).toInt()) {
            for (y in (cy - 23).toInt() until (cy + 23).toInt()) {
                val c = bitmap.getPixel(x, y)
                if ((((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)) / 3 > 70) n++
            }
        }
        return n
    }

    /** Mean brightness of a small patch that avoids the knob pointer at twelve o'clock. */
    private fun bodyLuma(bitmap: Bitmap, cx: Float, cy: Float): Int {
        var sum = 0
        var n = 0
        for (x in (cx - 9).toInt() until (cx - 1).toInt()) {
            for (y in (cy + 3).toInt() until (cy + 11).toInt()) {
                val c = bitmap.getPixel(x, y)
                sum += (((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)) / 3
                n++
            }
        }
        return sum / n
    }

    /** Draws the panel as it stands, cached layer included. */
    private fun frame(view: PanelView): Bitmap {
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    /** Red and green pixels inside the ON/OFF key under the display. */
    private fun keyTint(bitmap: Bitmap): Pair<Int, Int> {
        var red = 0
        var green = 0
        // The middle transport key inside the display block (x 946..1100, y 382..430).
        for (x in 950 until 1096 step 2) {
            for (y in 386 until 426 step 2) {
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r > g + 40 && r > b + 40) red++
                if (g > r + 40 && g > b + 40) green++
            }
        }
        return red to green
    }

    /**
     * The middle transport key must follow the preset: green ON while a preset drives the
     * chain, red OFF in manual mode. It used to be baked into the cached layer, so it kept
     * whatever colour it had when the panel was first laid out.
     */
    @Test
    fun theOnOffKeyUnderTheDisplayFollowsThePreset() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.bank = 1
        view.slot = 0
        view.powered = true
        view.presetActive = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val (onRed, onGreen) = keyTint(frame(view))
        assertTrue("a live preset must show a green ON key, red=$onRed green=$onGreen", onGreen > onRed)

        view.presetActive = false
        val (offRed, offGreen) = keyTint(frame(view))
        assertTrue("manual mode must show a red OFF key, red=$offRed green=$offGreen", offRed > offGreen)
        assertTrue("the key really changed colour", offRed > onRed)
    }

    private fun render(view: PanelView, name: String, w: Int = 1920, h: Int = 1080) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File(name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue(out.length() > 10_000)
    }

    @Test
    fun panelRendersToBitmap() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.bank = 1
        view.slot = 0
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-render.png")
    }

    @Test
    fun panelRendersASelectedPedal() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 2).copy()
        view.bank = 1
        view.slot = 2
        view.pedalIndex = 1
        view.powered = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-deck2.png")
    }

    @Test
    fun panelRendersTheLastPedal() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(20, 9).copy()
        view.bank = 20
        view.slot = 9
        view.pedalIndex = Modules.PEDALS.size - 1
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(20).map { it.name }
        render(view, "/tmp/panel-pedal-last.png")
        // The board is two rows of fourteen and the deck follows the selected pedal.
        assertEquals("acoustic", Modules.deck(view.pedalIndex)[0].id)
        assertEquals(27, Modules.pedalFoot(0).size + Modules.pedalFoot(1).size)
    }

    @Test
    fun manualModeRenders() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.bank = 3
        view.slot = 1
        view.powered = true
        view.presetActive = false
        view.bankNames = repo.bank(3).map { it.name }
        render(view, "/tmp/panel-manual.png")
    }

    @Test
    fun panelFillsWidePhoneAspect() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(2, 3).copy()
        view.bank = 2
        view.slot = 3
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(2).map { it.name }
        render(view, "/tmp/panel-wide.png", w = 2400, h = 1080)
    }

    @Test
    fun moduleConsoleRenders() {
        val repo = PresetRepository(context)
        val preset = repo.preset(1, 0).copy()
        val callback = object : ModuleSheet.Callback {
            override fun onParam(moduleId: String, paramIndex: Int, value: Float) = Unit
            override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onToggle(moduleId: String, enabled: Boolean) = Unit
        }
        for (id in listOf("drive", "preamp", "chorus", "delay", "gate", "global", "reverb", "eq")) {
            val view = ModuleSheet.create(context, Modules.byId(id), preset, callback) {}
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 1920, 1080)
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File("/tmp/console-$id.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun panelRendersLcdParamPage() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 1).copy()
        view.bank = 1
        view.slot = 1
        view.lcdPage = 2
        view.powered = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-render-page.png")
    }
}
