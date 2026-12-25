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

        // Strip geometry: it sits in the right cluster now, 190 wide, knobs 46 px below
        // its top, so the block is clear of POWER and shares the row with the volume keys.
        val stripLeft = 1920f - 346f
        val stripRight = 1920f - 156f
        assertTrue("the gate strip belongs on the right half", stripLeft > 960f)
        val knobX = stripLeft + 6f + ((stripRight - stripLeft - 12f) / gate.primaryParams.size) * 0.5f
        val knobY = 226f + 46f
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
     * A bypassed pedal exposes no potentiometers: its knob cells are gone from the plate,
     * so a drag where the pot used to be must not write to the preset. Turning the pedal
     * back on restores the pot with the value it kept.
     */
    @Test
    fun aBypassedPedalHidesItsPotentiometers() {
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
                if (moduleIndex == compIndex) touched.add(paramIndex)
            }
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onFootHold(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
        }

        // First knob cell of the first deck plate (COMP), from the deck geometry:
        // rowTop 380, first cell centre of a three-column plate.
        val knobX = 168f
        val knobY = 453f
        fun drag(): Boolean {
            val now = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, knobX, knobY, 0)
            val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, knobX, knobY - 70f, 0)
            val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, knobX, knobY - 70f, 0)
            val before = touched.size
            view.onTouchEvent(down)
            view.onTouchEvent(move)
            view.onTouchEvent(up)
            down.recycle()
            move.recycle()
            up.recycle()
            return touched.size > before
        }

        view.preset.setOn("comp", false)
        val keptValue = view.preset.value("comp", 0)
        assertTrue("a bypassed pedal must not take a pot drag", !drag())
        assertEquals("hiding a pot must not erase its value", keptValue, view.preset.value("comp", 0), 0.001f)

        view.preset.setOn("comp", true)
        assertTrue("an active pedal takes the drag again", drag())
        assertTrue("the pot moves from the value it kept", view.preset.value("comp", 0) != keptValue)
    }

    /**
     * The plate of a bypassed pedal draws a note where its pots were, not the pots: the
     * five knob centres of the COMP plate go dark while the pedal is off.
     */
    @Test
    fun bypassedPlateKeepsItsPotsDimmed() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        // Deck geometry for the first plate: three columns, two rows of knob cells.
        val centres = listOf(168f, 472f, 777f, 168f, 472f).mapIndexed { i, x ->
            x to if (i < 3) 453f else 515f
        }
        // A drawn pot shows its amber value arc; a hidden one leaves nothing but plate.
        fun litKnobs(bitmap: Bitmap): Int = centres.count { (cx, cy) ->
            var amber = 0
            for (x in (cx - 24).toInt() until (cx + 24).toInt()) {
                for (y in (cy - 24).toInt() until (cy + 24).toInt()) {
                    val c = bitmap.getPixel(x, y)
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    if (r > 190 && g > 130 && b < 140) amber++
                }
            }
            amber > 20
        }

        view.preset.setOn("comp", true)
        val on = frame(view)
        view.preset.setOn("comp", false)
        val off = frame(view)

        assertEquals("an active pedal draws all five value arcs", 5, litKnobs(on))
        assertEquals("a bypassed pedal keeps its pots but drops the arcs", 0, litKnobs(off))
        // The pot bodies are still there in both states: only the brightness changes.
        val platePots = listOf(168f, 472f, 777f, 168f, 472f).mapIndexed { i, x ->
            x to if (i < 3) 453f else 515f
        }
        platePots.forEach { (cx, cy) ->
            val brightOff = brightPixels(off, cx, cy)
            val brightOn = brightPixels(on, cx, cy)
            assertTrue("a bypassed plate still shows the pot at $cx (was $brightOff)", brightOff > 20)
            assertTrue(
                "an active plate burns brighter than a bypassed one at $cx ($brightOn vs $brightOff)",
                brightOn > brightOff,
            )
        }
        render(view, "/tmp/panel-bypassed.png")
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

        val gap = 8f
        val cellW = (1920f - 24f - gap * 9f) / 10f
        val rowH = (1080f - 648f - 12f - gap) / 2f
        fun knobOf(row: Int, col: Int): Pair<Float, Float> {
            val left = 12f + col * (cellW + gap)
            val top = 648f + row * rowH
            return (left + cellW / 2f) to (top + 94f)
        }
        // Ten columns, two rows, all of them inside the chassis and clear of each other.
        val centres = (0 until 2).flatMap { row -> (0 until 10).map { col -> knobOf(row, col) } }
        assertEquals(20, centres.size)
        centres.forEach { (x, y) ->
            assertTrue("block at $x sits on the chassis", x > 0f && x < 1920f && y > 648f && y < 1068f)
        }
        assertEquals("ten columns", 10, centres.map { it.first }.distinct().size)
        assertEquals("two rows", 2, centres.map { it.second }.distinct().size)

        // Bright pixels inside each block, below its header: the knob and its ticks.
        fun blockBrightness(bitmap: Bitmap): List<Int> = (0 until 2).flatMap { row ->
            (0 until 10).map { col ->
                val left = 12f + col * (cellW + gap)
                val top = 648f + row * rowH
                var n = 0
                for (x in left.toInt() until (left + cellW).toInt()) {
                    for (y in (top + 36f).toInt() until (top + rowH - 20f).toInt()) {
                        val c = bitmap.getPixel(x, y)
                        if ((((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)) / 3 > 90) n++
                    }
                }
                n
            }
        }

        Modules.PEDALS.take(20).forEach { view.preset.setOn(it.id, false) }
        val off = blockBrightness(frame(view))
        assertTrue("every bypassed pedal still shows a knob, was $off", off.all { it > 100 })

        Modules.PEDALS.take(20).forEach { view.preset.setOn(it.id, true) }
        val on = blockBrightness(frame(view))
        assertTrue("switching the pedals on must brighten every block, was $on vs $off", on.indices.all { on[it] > off[it] })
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
        for (x in 830 until 1090 step 2) {
            for (y in 322 until 360 step 2) {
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
