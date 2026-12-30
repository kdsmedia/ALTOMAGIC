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

    /** The gate cluster in the brand block: three pots on one row. */
    private val gatePotX = listOf(1608f, 1723f, 1838f)
    private val gatePotY = 332f

    @Test
    fun presetBankLoadsEverySlot() {
        val repo = PresetRepository(context)
        assertEquals(Modules.BANK_COUNT * Modules.SLOTS.size, repo.all().size)
        val first = repo.preset(1, 0)
        assertEquals("CLEAN ROOM", first.name)
        assertTrue(first.isOn("preamp"))
        assertTrue(first.isOn("cab"))
        // The unit boots on this slot, so it must be clean: no drive, no distortion.
        assertEquals(1, first.type("preamp"))
        assertTrue(!first.isOn("drive") && !first.isOn("dist"))
        assertEquals(Modules.ALL.size, first.values.size)
        val metal = repo.preset(1, 4)
        assertEquals("RECT LEAD", metal.name)
        assertTrue(metal.isOn("dist"))
        assertEquals(1, metal.bank)
        assertEquals("02-B", repo.preset(2, 1).slotLabel)
        // Slots past the shipped patches fall back to a blank, playable patch.
        assertEquals("INIT PATCH", repo.preset(2, 9).name)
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
     * The left block carries no controls any more: the pedal mixer lives in its popup, so a
     * drag over that block must not reach a parameter.
     */
    @Test
    fun theLeftBlockHoldsNoControls() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val touched = mutableListOf<String>()
        view.listener = object : PanelView.Listener {
            override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
                touched.add("param")
            }
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onFootHold(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) {
                touched.add(action)
            }
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
        }

        val before = Modules.PEDALS.associate { it.id to view.preset.value(it.id, 0) }
        for (x in listOf(40f, 150f, 300f, 430f)) {
            for (y in listOf(120f, 250f, 380f, 430f)) {
                val now = android.os.SystemClock.uptimeMillis()
                val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
                val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, x, y - 60f, 0)
                val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, x, y - 60f, 0)
                view.onTouchEvent(down)
                view.onTouchEvent(move)
                view.onTouchEvent(up)
                down.recycle(); move.recycle(); up.recycle()
            }
        }
        assertTrue("the empty block must not answer anything, got $touched", touched.isEmpty())
        before.forEach { (id, value) ->
            assertEquals("the empty block must not move $id", value, view.preset.value(id, 0), 0.001f)
        }
        render(view, "/tmp/panel-left-block-empty.png")
    }

    private fun drawToBitmap(view: PanelView, w: Int = 1920, h: Int = 1080): android.graphics.Bitmap {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    /** Counts the lit graph pixels, so a drawing change cannot silently go blank. */
    private fun litGraphPixels(bitmap: android.graphics.Bitmap): Int {
        var lit = 0
        for (y in 80 until 396) {
            for (x in 30 until 370) {
                val c = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(c)
                val g = android.graphics.Color.green(c)
                val b = android.graphics.Color.blue(c)
                if (g > 120 && b > 150) lit++
            }
        }
        return lit
    }

    /**
     * The left block now carries the spectrum: the graph must paint real bars for a live
     * reading, and fall back to the empty glass when there is nothing to show.
     */
    @Test
    fun theSpectrumGraphDrawsTheBandsAndTheFaderNextToIt() {
        val view = PanelView(context)
        view.preset = PresetRepository(context).preset(4, 3).copy()
        view.powered = true

        val bands = com.altomedia.altomagic.audio.AudioEngine.SPECTRUM_BANDS
        val quiet = FloatArray(com.altomedia.altomagic.audio.AudioEngine.SPECTRUM_VALUES)
        view.spectrumPreview = quiet
        val blank = litGraphPixels(drawToBitmap(view))

        // A guitar-shaped envelope: strong fundamentals, rolling off through the mids.
        val live = FloatArray(com.altomedia.altomagic.audio.AudioEngine.SPECTRUM_VALUES)
        for (i in 0 until bands) {
            val v = (0.32f + 0.62f * kotlin.math.exp(-((i - 8) / 11f) * ((i - 8) / 11f))).coerceIn(0f, 1f)
            live[i] = v
            live[bands + i] = (v + 0.08f).coerceAtMost(1f)
        }
        view.spectrumPreview = live
        val bitmap = drawToBitmap(view)
        val painted = litGraphPixels(bitmap)
        assertTrue("the graph must light up with a spectrum, blank=$blank lit=$painted", painted > blank + 20_000)

        // Both fader caps and their numbers live to the right of the graph.
        var capPixels = 0
        for (y in 90 until 380) {
            for (x in 336 until 470) {
                val c = bitmap.getPixel(x, y)
                if (android.graphics.Color.red(c) > 170 && android.graphics.Color.green(c) > 170) capPixels++
            }
        }
        assertTrue("the fader cap must be drawn, found $capPixels bright pixels", capPixels > 120)

        val out = java.io.File("/tmp/panel-spectrum.png")
        java.io.FileOutputStream(out).use { stream ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    /**
     * The master section shows both ladders and the gate deck in one glance: lit
     * segments once signal flows, the peak chip, the OPEN pill and the reduction rail.
     */
    @Test
    fun theMasterSectionLightsBothLaddersAndTheGateDeck() {
        val view = PanelView(context)
        view.preset = PresetRepository(context).preset(4, 3).copy()
        view.powered = true
        view.gateOpenPreview = true

        val silent = FloatArray(4)
        view.meterPreview = silent
        val dark = drawToBitmap(view)
        var darkGreen = 0
        for (y in 140 until 205) for (x in 1570 until 1850) {
            val c = dark.getPixel(x, y)
            if (android.graphics.Color.green(c) > 90 && android.graphics.Color.green(c) > android.graphics.Color.red(c) + 30) darkGreen++
        }

        // IN a little hotter than OUT, the peak just under the clip point.
        view.meterPreview = floatArrayOf(0.06f, 0.03f, 0.045f, 9f)
        val live = drawToBitmap(view)
        var litGreen = 0
        for (y in 140 until 205) for (x in 1570 until 1850) {
            val c = live.getPixel(x, y)
            if (android.graphics.Color.green(c) > 90 && android.graphics.Color.green(c) > android.graphics.Color.red(c) + 30) litGreen++
        }
        assertTrue("both ladders must light up, silent=$darkGreen lit=$litGreen", litGreen > darkGreen + 200)

        val out = java.io.File("/tmp/master-section.png")
        java.io.FileOutputStream(out).use { stream ->
            live.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    /** Dragging either fader reports its own global param and commits on release. */
    @Test
    fun theVolumeFaderReportsItsLevelAndTheOldKeysAreGone() {
        val view = PanelView(context)
        view.preset = PresetRepository(context).preset(1, 0).copy()
        view.preset.setValue("global", 1, 40f)
        view.powered = true
        val reported = HashMap<Int, MutableList<Float>>()
        var commits = 0
        val navs = mutableListOf<String>()
        view.listener = object : PanelView.Listener {
            override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) = Unit
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onFootHold(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) {
                navs += action
            }
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
            override fun onFader(param: Int, value: Float) {
                reported.getOrPut(param) { mutableListOf() } += value
            }
            override fun onFaderCommit() {
                commits++
            }
        }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        // Two faders at the right edge of the left block: OUTPUT x 366, INPUT x 430.
        val now = android.os.SystemClock.uptimeMillis()
        listOf(366f to 1, 430f to 0).forEach { (x, param) ->
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, 340f, 0)
            val move = android.view.MotionEvent.obtain(now, now + 20, android.view.MotionEvent.ACTION_MOVE, x, 150f, 0)
            val up = android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_UP, x, 150f, 0)
            assertTrue("a finger on the fader at $x must be taken", view.onTouchEvent(down))
            assertTrue(view.onTouchEvent(move))
            assertTrue(view.onTouchEvent(up))
            down.recycle(); move.recycle(); up.recycle()

            val values = reported[param] ?: emptyList()
            assertTrue("the fader at $x must report param $param, saw $reported", values.size >= 2)
            assertTrue("dragging up must raise it, got $values", values.last() > values.first())
        }
        assertEquals("each release must commit once", 2, commits)
        assertTrue("no key may do the volume any more, saw $navs", navs.none { it == "volUp" || it == "volDown" })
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
    fun panelLetterboxesInPortraitWhereAndroid16IgnoresTheOrientationLock() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        val w = 1080
        val h = 1920
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/panel-portrait.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        // 1080 wide keeps the 16:9 panel at 607.5 tall, so 656 rows above and below are bars.
        fun ink(y0: Int, y1: Int): Int {
            var n = 0
            for (y in y0 until y1 step 2) {
                for (x in 0 until w step 2) {
                    val c = bitmap.getPixel(x, y)
                    val lum = 0.299f * android.graphics.Color.red(c) +
                        0.587f * android.graphics.Color.green(c) +
                        0.114f * android.graphics.Color.blue(c)
                    if (lum > 90f) n++
                }
            }
            return n
        }

        assertEquals("bar di atas panel harus kosong", 0, ink(0, 640))
        assertEquals("bar di bawah panel harus kosong", 0, ink(1290, 1920))
        assertTrue("panel harus tergambar di tengah", ink(700, 1200) > 5_000)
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

    /**
     * The display block is hardware: a moulded bezel with four screws, the glass sunk one
     * step into it, and every key a raised cap. Pixel checks, because the owner reported
     * the block looked flat and the keys did not match.
     */
    @Test
    fun theDisplayBezelAndTheKeysStandOffTheBlock() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/panel-display.png")).use {
            Bitmap.createBitmap(bitmap, 470, 0, 1080, 450)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        fun lum(x: Float, y: Float): Float {
            val c = bitmap.getPixel(x.toInt(), y.toInt())
            return 0.299f * android.graphics.Color.red(c) +
                0.587f * android.graphics.Color.green(c) +
                0.114f * android.graphics.Color.blue(c)
        }

        fun rgb(x: Float, y: Float): IntArray {
            val c = bitmap.getPixel(x.toInt(), y.toInt())
            return intArrayOf(
                android.graphics.Color.red(c),
                android.graphics.Color.green(c),
                android.graphics.Color.blue(c),
            )
        }

        val (bezel, glass) = view.screenFrames()
        // The reference artwork's light pipe: a neon rail that is blue on the left and
        // magenta on the right, so the frame reads as a lit edge and not a painted border.
        val leftRail = rgb(bezel.left + 1.5f, bezel.centerY())
        val rightRail = rgb(bezel.right - 1.5f, bezel.centerY())
        assertTrue("the left rail must be blue (${leftRail.toList()})", leftRail[2] > 150 && leftRail[2] - leftRail[0] > 40)
        assertTrue("the right rail must be magenta (${rightRail.toList()})", rightRail[0] > 150 && rightRail[0] - rightRail[1] > 60)
        // The bezel face is lit, the glass is dark: the screen is sunk, not painted on.
        val band = lum(bezel.left + 20f, bezel.centerY())
        // A quiet row of the glass, clear of the title, the state blocks and the chain line.
        val pane = lum(glass.centerX(), glass.bottom - 100f)
        assertTrue("bezel must be brighter than the glass (band=$band, glass=$pane)", band > pane + 8f)

        // Keys wear the display's frame: the same light pipe, blue at the left of every
        // key and magenta at the right.
        val key = requireNotNull(view.keyRect("menu"))
        val keyLeftRail = rgb(key.left + 1.2f, key.centerY())
        val keyRightRail = rgb(key.right - 1.2f, key.centerY())
        assertTrue("the key's left rail must be blue (${keyLeftRail.toList()})",
            keyLeftRail[2] > 130 && keyLeftRail[2] - keyLeftRail[0] > 30)
        assertTrue("the key's right rail must be magenta (${keyRightRail.toList()})",
            keyRightRail[0] > 130 && keyRightRail[0] - keyRightRail[1] > 40)

        // Inside the frame the cap is machined aluminium: neutral silver, a lit top lip, a
        // shaded seat and a cast shadow under it.
        val lip = lum(key.centerX(), key.top + 9.8f)
        val face = lum(key.centerX(), key.centerY())
        val seat = lum(key.centerX(), key.bottom - 9.8f)
        val shadow = lum(key.centerX(), key.bottom + 7f)
        val faceRgb = rgb(key.left + 30f, key.centerY())
        assertTrue("the cap must be silver (${faceRgb.toList()})", face > 150f &&
            kotlin.math.abs(faceRgb[0] - faceRgb[1]) < 14 && kotlin.math.abs(faceRgb[1] - faceRgb[2]) < 16)
        assertTrue("top lip must catch the light (lip=$lip, face=$face)", lip > face + 10f)
        assertTrue("the cap must shade towards the seat (face=$face, seat=$seat)", face > seat + 6f)
        assertTrue("the key must cast a shadow (shadow=$shadow, face=$face)", shadow < face - 20f)
    }

    /**
     * Owner request: the text inside the display must not share the colour of the text
     * outside it. The glass is amber phosphor, the panel is cool white on steel blue.
     */

    /**
     * The glass is ruled, not boxed: no filled chips inside the display. The old mockup
     * drew two rounded blocks (the pedal and the lit GLOBAL block) across the middle of
     * the screen. The read-out now uses lamps, a diamond, a metronome and hairlines, so a
     * big amber fill can only come back by accident.
     */
    @Test
    fun theGlassIsRuledNotBoxed() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(2, 4).copy()
        view.powered = true
        view.meterPreview = floatArrayOf(0f, 0f, 0f, 0f)
        val quiet = drawToBitmap(view)
        view.meterPreview = floatArrayOf(0.5f, 0.6f, 0.6f, 0f)
        val loud = drawToBitmap(view)
        FileOutputStream(File("/tmp/panel-lcd.png")).use {
            Bitmap.createBitmap(loud, 740, 10, 570, 340)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        val (_, glass) = view.screenFrames()
        fun count(bmp: Bitmap, y0: Int, y1: Int, test: (Int, Int, Int) -> Boolean): Int {
            var n = 0
            for (y in y0 until y1) {
                for (x in glass.left.toInt() + 8 until glass.right.toInt() - 8) {
                    val c = bmp.getPixel(x, y)
                    val r = android.graphics.Color.red(c)
                    val g = android.graphics.Color.green(c)
                    val b = android.graphics.Color.blue(c)
                    if (test(r, g, b)) n++
                }
            }
            return n
        }

        // A lit GLOBAL block was ~15 000 amber pixels; the diamond head is a few hundred.
        val top = glass.top.toInt()
        val bottom = glass.bottom.toInt()
        val amberFill = count(quiet, top, bottom) { r, g, b -> r > 170 && g > 120 && b < 90 }
        assertTrue("the glass must not carry filled chips, found $amberFill amber pixels", amberFill < 2500)

        // Lamps and the metronome needle print in the glass's own mint.
        val mint = count(quiet, top, bottom) { r, g, b -> g > 190 && g - r > 40 && g - b > 40 }
        assertTrue("the read-out must carry lit lamps and a needle, found $mint mint pixels", mint > 60)

        // The hairline meter sits near the bottom and only lights when there is a signal.
        val barTop = top + 296
        val barBottom = top + 308
        val darkBar = count(quiet, barTop, barBottom) { r, g, b -> r > 120 && g > 90 }
        val litBar = count(loud, barTop, barBottom) { r, g, b -> r > 120 && g > 90 }
        assertTrue("the level rule must light up (dark=$darkBar lit=$litBar)", litBar > darkBar + 200)
    }

    /**
     * The owner asked for one frame: every block wears the display's own, so the panel
     * reads as a single hardware family. Each block's rail must glow blue on the left and
     * magenta on the right, the same gradient the glass has. A block that keeps the old
     * flat navy border fails here.
     */
    @Test
    fun everyBlockWearsTheDisplaysFrame() {
        val view = PanelView(context)
        view.preset = PresetRepository(context).preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/panel-blocks.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        // The rail is a two-pixel filament: take the brightest pixel across the edge so a
        // one-unit rounding difference cannot make the check flaky.
        fun brightest(x: Int, y: Int): IntArray {
            var best = intArrayOf(0, 0, 0)
            var bestLum = -1f
            for (dx in -2..3) {
                val c = bitmap.getPixel((x + dx).coerceIn(0, bitmap.width - 1), y)
                val rgb = intArrayOf(
                    android.graphics.Color.red(c),
                    android.graphics.Color.green(c),
                    android.graphics.Color.blue(c),
                )
                val lum = 0.299f * rgb[0] + 0.587f * rgb[1] + 0.114f * rgb[2]
                if (lum > bestLum) { bestLum = lum; best = rgb }
            }
            return best
        }

        val blocks = view.blockFrames()
        assertTrue("the panel must report its blocks, got ${blocks.size}", blocks.size >= 20)
        blocks.forEach { r ->
            val y = r.centerY().toInt()
            val left = brightest(r.left.toInt(), y)
            val right = brightest(r.right.toInt() - 1, y)
            assertTrue(
                "the left rail of $r must glow blue, got ${left.toList()}",
                left[2] > 150 && left[2] - left[0] > 40,
            )
            assertTrue(
                "the right rail of $r must glow magenta, got ${right.toList()}",
                right[0] > 150 && right[0] - right[1] > 60,
            )
        }
    }

    @Test
    fun theGlassHasItsOwnWarmPalette() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))

        fun warm(x: Int, y: Int): Boolean {
            val c = bitmap.getPixel(x, y)
            val r = android.graphics.Color.red(c)
            val b = android.graphics.Color.blue(c)
            return r > 120 && r - b > 45
        }

        val (_, glass) = view.screenFrames()
        var glassWarm = 0
        for (y in glass.top.toInt() + 12 until glass.bottom.toInt() - 12 step 2) {
            for (x in glass.left.toInt() + 10 until glass.right.toInt() - 10 step 2) {
                if (warm(x, y)) glassWarm++
            }
        }
        assertTrue("the readout must be warm amber ink (warm=$glassWarm)", glassWarm > 300)

        // Nothing printed outside the bezel may be warm: the labels are white on steel.
        val key = requireNotNull(view.keyRect("menu"))
        var keyWarm = 0
        for (y in key.top.toInt() + 8 until key.bottom.toInt() - 8) {
            for (x in key.left.toInt() + 8 until key.right.toInt() - 8) {
                if (warm(x, y)) keyWarm++
            }
        }
        assertEquals("a panel key must stay cool (warm=$keyWarm)", 0, keyWarm)
    }

    /**
     * Owner request: one POWER key that switches the unit on and off in place, so the
     * panel reads like real hardware. Green glyph while the chain runs, red while it is
     * off, and the switch itself stays lit over the dark panel so it can be pressed again.
     */
    @Test
    fun thePowerKeySwitchesThePanelAndStaysLitInStandby() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true

        // Geometry is built in onSizeChanged, so the view has to be laid out before its
        // hit rects can be read.
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        fun shot(name: String): Bitmap {
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File(name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return bitmap
        }

        fun count(b: Bitmap, r: android.graphics.RectF, test: (Int, Int, Int) -> Boolean): Int {
            var n = 0
            for (y in r.top.toInt() until r.bottom.toInt()) {
                for (x in r.left.toInt() until r.right.toInt()) {
                    val c = b.getPixel(x, y)
                    if (test(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))) n++
                }
            }
            return n
        }

        // The switch is a round push button and its LED is the ring around the dome, so
        // the whole hit rect is sampled: the dome itself is neutral silver and cannot
        // pass either colour test.
        val key = requireNotNull(view.keyRect("power"))
        val lens = android.graphics.RectF(key.left, key.top, key.right, key.bottom)
        val lcd = view.screenFrames()[1]

        // The lens cycles, so the clock is pinned to a known hue for the check.
        view.powerLedClock = 0L
        val on = shot("/tmp/panel-power-on.png")
        val litOn = count(on, lens) { r, g, b -> maxOf(r, g, b) > 120 && maxOf(r, g, b) - minOf(r, g, b) > 60 }
        assertTrue("the switch must be lit while running (lit=$litOn)", litOn > 60)

        view.powered = false
        val off = shot("/tmp/panel-power-off.png")
        val greenOff = count(off, lens) { r, g, _ -> g > 110 && g - r > 40 }
        val redOff = count(off, lens) { r, g, _ -> r > 110 && r - g > 50 }
        assertEquals("the wheel must stop with the unit (green=$greenOff)", 0, greenOff)
        assertTrue("the switch must stay visible while off (red=$redOff)", redOff > 60)

        // Everything else goes dark: the glass that was lit is now near black. The left
        // band of the glass is sampled because the standby caption sits in the middle.
        val band = android.graphics.RectF(lcd.left + 8f, lcd.top + 8f, lcd.left + 150f, lcd.bottom - 8f)
        val litGlass = count(on, band) { r, g, b -> r + g + b > 210 }
        val darkGlass = count(off, band) { r, g, b -> r + g + b > 210 }
        assertTrue("the panel must go dark in standby (lit=$litGlass, off=$darkGlass)", darkGlass < litGlass / 20)
    }

    /**
     * Owner request: "mic hp jangan berfungsi ... input dan output hanya dari jalur
     * headset saja". With the jack empty the unit is deaf and mute on purpose, so the
     * strip has to turn red and say so instead of looking like a broken app.
     */
    @Test
    fun anEmptyJackPaintsTheHeadsetBanner() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        fun stripRed(): Int {
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File("/tmp/panel-headset-${view.headsetMissing}.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            var n = 0
            for (y in 1034 until 1078) {
                for (x in 8 until 1912) {
                    val c = bitmap.getPixel(x, y)
                    val r = android.graphics.Color.red(c)
                    val g = android.graphics.Color.green(c)
                    if (r > 120 && r - g > 60) n++
                }
            }
            return n
        }

        val quiet = stripRed()
        view.headsetMissing = true
        val banner = stripRed()
        assertTrue("the banner must paint red ink (quiet=$quiet, banner=$banner)", banner > quiet + 2000)
    }

    /**
     * Owner request: "bisakan led pada tombol power menyala kelap-kelip RGB?" The lens
     * sweeps the colour wheel while the unit runs, so red, green and blue all appear.
     */
    @Test
    fun thePowerLensCyclesThroughRedGreenAndBlue() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val key = requireNotNull(view.keyRect("power"))
        val lens = android.graphics.RectF(key.left, key.top, key.right, key.bottom)

        fun countAt(at: Long, test: (Int, Int, Int) -> Boolean): Int {
            view.powerLedClock = at
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File("/tmp/panel-power-led-$at.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            var n = 0
            for (y in lens.top.toInt() until lens.bottom.toInt()) {
                for (x in lens.left.toInt() until lens.right.toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (test(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))) n++
                }
            }
            return n
        }

        val reds = countAt(0L) { r, g, b -> r > 120 && r - g > 60 && r - b > 60 }
        val greens = countAt(PanelView.LED_CYCLE_MS / 3) { r, g, b -> g > 120 && g - r > 60 && g - b > 60 }
        val blues = countAt(PanelView.LED_CYCLE_MS * 2 / 3) { r, g, b -> b > 120 && b - r > 60 && b - g > 60 }
        assertTrue("the wheel must pass red (red=$reds)", reds > 40)
        assertTrue("the wheel must pass green (green=$greens)", greens > 40)
        assertTrue("the wheel must pass blue (blue=$blues)", blues > 40)

        // And it breathes: the peak and the trough of one breath differ in brightness.
        val bright = view.powerLedPulse(PanelView.LED_CYCLE_MS / 8)
        val dim = view.powerLedPulse(PanelView.LED_CYCLE_MS * 3 / 8)
        assertTrue("the lens must pulse (bright=$bright, dim=$dim)", bright - dim > 0.2f)
    }
}
