package com.altomedia.altomagic

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.model.FootDef
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.ui.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Panel layout: centred display, menu keys on both sides, transport under the LCD. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutTest {

    private class Recorder : PanelView.Listener {
        val navs = ArrayList<String>()
        val settings = ArrayList<String>()
        val feet = ArrayList<String>()
        val holds = ArrayList<String>()
        var lcdTaps = 0
        override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) = Unit
        override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
        override fun onFoot(foot: FootDef) {
            feet += foot.moduleId ?: foot.id
        }

        override fun onFootHold(foot: FootDef) {
            holds += foot.moduleId ?: foot.id
        }
        override fun onNav(action: String) {
            navs += action
        }
        override fun onType(moduleId: String, typeIndex: Int) = Unit
        override fun onLcdTap() {
            lcdTaps++
        }
        override fun onSettings(moduleId: String) {
            settings += moduleId
        }
        /** Global param index to every value the panel reported for it. */
        val faderValues = HashMap<Int, ArrayList<Float>>()
        var faderCommits = 0
        override fun onFader(param: Int, value: Float) {
            faderValues.getOrPut(param) { ArrayList() } += value
        }
        override fun onFaderCommit() {
            faderCommits++
        }
    }

    /**
     * The panel follows the layout mockup: five columns across the top and two rows of
     * ten blocks below. These are the centres of the keys, in design units.
     */
    private val transportY = 406f
    private val transportX = listOf(846f, 1023f, 1201f)
    private val menuX = 615f
    private val pageX = 1418f
    private val rowY = listOf(77f, 177f, 277f, 377f)
    private val gateKnobX = listOf(1608f, 1723f, 1838f)
    private val gateKnobY = 332f
    /** The two faders of the left block; each track runs y 93..346. */
    private val outputFaderX = 366f
    private val gainFaderX = 430f

    private fun panel(): Pair<PanelView, Recorder> {
        val view = PanelView(org.robolectric.RuntimeEnvironment.getApplication())
        view.powered = true
        val recorder = Recorder()
        view.listener = recorder
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        return view to recorder
    }

    private fun tap(view: PanelView, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    @Test
    fun presetTransportSitsUnderTheCentredLcd() {
        val (view, recorder) = panel()
        // Three keys under the display (y 322..372), one third of its width each: the
        // two arrows scroll the library, OFF drops it.
        tap(view, transportX[0], transportY)
        tap(view, transportX[1], transportY)
        tap(view, transportX[2], transportY)
        assertEquals(listOf("presetPrev", "presetOff", "presetNext"), recorder.navs)
    }

    @Test
    fun everyPanelKeyIsTheSameSize() {
        val (view, _) = panel()
        // Owner report: the keys did not match. TUNER/MENU/SAVE and TEMPO/PEDAL are one
        // part now, and the transport row shares their height. The round POWER switch is
        // the deliberate exception: it stands proud of its row because it is a mains switch.
        val sideKeys = listOf("tuner", "menu", "save", "tap", "pedals")
        val rects = sideKeys.map { action ->
            requireNotNull(view.keyRect(action)) { "$action has no hit rect" }
        }
        val w = rects.first().width()
        val h = rects.first().height()
        rects.forEachIndexed { i, r ->
            assertEquals("${sideKeys[i]} width", w, r.width(), 0.01f)
            assertEquals("${sideKeys[i]} height", h, r.height(), 0.01f)
        }
        val power = requireNotNull(view.keyRect("power"))
        assertEquals("the switch keeps the key width", w, power.width(), 0.01f)
        assertTrue("the switch must be taller than a key", power.height() >= h + 30f)
        assertTrue("the key is a real target", w >= 180f && h >= 70f)
        // The three transport keys are equal to each other and as tall as the side keys.
        val transport = listOf("presetPrev", "presetOff", "presetNext")
            .map { requireNotNull(view.keyRect(it)) }
        transport.forEach { assertEquals("transport height", h, it.height(), 0.01f) }
        assertEquals(transport[0].width(), transport[1].width(), 0.01f)
        assertEquals(transport[1].width(), transport[2].width(), 0.01f)
    }

    @Test
    fun theDisplayIsGlassSunkIntoItsBezel() {
        val (view, _) = panel()
        val (bezel, glass) = view.screenFrames()
        // The plate is bigger than the glass on every side, and the glass stays inside
        // the display block so the transport row below it is never covered.
        assertTrue("bezel must be wider than the glass", bezel.width() > glass.width() + 24f)
        assertTrue("bezel must be taller than the glass", bezel.height() > glass.height() + 24f)
        assertTrue(glass.left > bezel.left && glass.top > bezel.top)
        assertTrue(glass.right < bezel.right && glass.bottom < bezel.bottom)
        assertTrue("the glass stops above the transport row", glass.bottom < 364f)
    }

    @Test
    fun menuKeysFlankTheLcdOnBothSides() {
        val (view, recorder) = panel()
        // Left: TUNER / MENU / SAVE with the third row free. Right: POWER on top, TEMPO
        // under it, the third row free, PEDAL last. Both freed rows stay reserved.
        tap(view, menuX, rowY[0])
        tap(view, menuX, rowY[1])
        tap(view, menuX, rowY[3])
        tap(view, pageX, rowY[0])
        tap(view, pageX, rowY[1])
        tap(view, pageX, rowY[3])
        assertEquals(listOf("tuner", "menu", "save", "power", "tap", "pedals"), recorder.navs)
    }

    @Test
    fun thePageKeysAreGoneAndTheirSlotsAreEmpty() {
        val (view, recorder) = panel()
        // Owner request: "saya tidak ingin ada tombol Page, hapus saja". No key may report
        // a page action, and the row still free must be dead.
        assertNull(view.keyRect("pageDown"))
        assertNull(view.keyRect("pageUp"))
        val before = view.pedalIndex
        tap(view, pageX, rowY[2])
        tap(view, menuX, rowY[2])
        assertEquals("the free rows must send nothing", 0, recorder.navs.size)
        assertEquals("the free rows must not step the deck", before, view.pedalIndex)
        // POWER, TEMPO and PEDAL are the three keys of that column now.
        assertNotNull(view.keyRect("power"))
        assertNotNull(view.keyRect("tap"))
        assertNotNull(view.keyRect("pedals"))
    }

    /**
     * Owner request: "hapus tombol EDIT karena itu tidak diperlukan". The key and its
     * action are gone, and the row it used is dead.
     */
    @Test
    fun theEditKeyIsGone() {
        val (view, recorder) = panel()
        assertNull(view.keyRect("edit"))
        tap(view, menuX, rowY[2])
        assertEquals("the freed row must send nothing", 0, recorder.navs.size)
        assertFalse("no action may still be called edit", "edit" in recorder.navs)
        // MENU and SAVE stay, TUNER stays on top.
        assertNotNull(view.keyRect("tuner"))
        assertNotNull(view.keyRect("menu"))
        assertNotNull(view.keyRect("save"))
    }

    /**
     * Owner request: one POWER key that switches the unit on and off in place, so the
     * panel behaves like the hardware instead of dropping back to the splash screen.
     */
    @Test
    fun thePowerKeyIsLiveWhileTheUnitIsOff() {
        val (view, recorder) = panel()
        tap(view, pageX, rowY[0])
        assertEquals(listOf("power"), recorder.navs)

        // Powered down, the switch must still answer - and nothing else may.
        view.powered = false
        recorder.navs.clear()
        tap(view, pageX, rowY[0])
        assertEquals("the switch must work while off", listOf("power"), recorder.navs)
        recorder.navs.clear()
        tap(view, menuX, rowY[1])
        tap(view, transportX[1], transportY)
        assertEquals("every other control must be dead while off", 0, recorder.navs.size)
    }

    @Test
    fun holdingAnArrowScrollsTheLibrary() {
        val (view, recorder) = panel()
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, transportX[2], transportY, 0)
        view.dispatchTouchEvent(down)
        // Past the 420 ms delay the key repeats on its own, so a hold crosses banks.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
        val up = MotionEvent.obtain(now, now + 900, MotionEvent.ACTION_UP, transportX[2], transportY, 0)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
        val steps = recorder.navs.count { it == "presetNext" }
        assertTrue("holding ▶ should step more than once, was $steps", steps > 3)
    }

    @Test
    fun noPresetMenuKeyRemainsOnThePanel() {
        val (view, recorder) = panel()
        // Every key on the chassis, tapped in one pass: the old PRESET popup key is gone
        // and nothing else took its place.
        rowY.forEach { tap(view, menuX, it) }
        rowY.forEach { tap(view, pageX, it) }
        assertFalse("preset" in recorder.navs)
    }

    @Test
    fun gateAndVolumeShareTheRightCluster() {
        val (view, recorder) = panel()
        // The gate pots left the corner under POWER: that spot is bare chassis now.
        tap(view, 130f, 340f)
        assertEquals(emptyList<String>(), recorder.navs)

        // The volume keys are gone: the right cluster is gate pots and the meter only.
        listOf(1813f, 1848f, 1884f).forEach { x -> tap(view, x, 351f) }
        assertEquals("no key may reach the volume from the right cluster", emptyList<String>(), recorder.navs)
    }

    @Test
    fun gateChevronOpensTheConsoleBesideItsPots() {
        val (view, recorder) = panel()
        // The gear chip sits in the gate deck's header rail, on the far side of the pots:
        // the finger slop around a knob must not swallow it.
        tap(view, 1876f, 255f)
        assertEquals(listOf("gate"), recorder.settings)
    }

    /** Header of pedal (row, col) on the bank: ten columns, two rows. */
    private fun pedalSwitch(row: Int = 0, i: Int = 0): Pair<Float, Float> {
        val gap = 10f
        val cellW = (1920f - 24f - gap * 9f) / 10f
        val rowH = (1030f - 541f - 8f) / 2f
        val top = 541f + row * (rowH + 8f)
        val left = 12f + i * (cellW + gap)
        return (left + cellW / 2f) to (top + 18f)
    }

    private fun press(view: PanelView, x: Float, y: Float, heldMs: Long) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        view.dispatchTouchEvent(down)
        if (heldMs > 0) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(heldMs))
        val up = MotionEvent.obtain(now, now + heldMs, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    @Test
    fun aQuickTapBypassesThePedal() {
        val (view, recorder) = panel()
        view.preset.setOn("comp", true)
        val (x, y) = pedalSwitch()
        press(view, x, y, 80)
        assertEquals(listOf("comp"), recorder.feet)
        assertTrue("a tap must not open the mixer", recorder.holds.isEmpty())
    }

    @Test
    fun holdingAnActivePedalOpensItsMixerWithoutBypassingIt() {
        val (view, recorder) = panel()
        view.preset.setOn("comp", true)
        val (x, y) = pedalSwitch()
        press(view, x, y, PanelView.FOOT_HOLD_MS + 150)
        assertEquals(listOf("comp"), recorder.holds)
        assertTrue("a long press must not also toggle", recorder.feet.isEmpty())
    }

    /** The layout spec: tapping a pedal also makes it the active pedal mixer on the left. */
    @Test
    fun tappingAPedalLoadsItInTheActivePedalMixer() {
        val (view, recorder) = panel()
        view.preset.setOn("swell", true)
        assertEquals("comp", view.deckModules[0].id)
        val (x, y) = pedalSwitch(0, 2)
        press(view, x, y, 80)
        assertEquals(listOf("swell"), recorder.feet)
        assertEquals("the left mixer follows the pedal that was touched", "swell", view.deckModules[0].id)
    }

    @Test
    fun holdingABypassedPedalStaysInert() {
        val (view, recorder) = panel()
        view.preset.setOn("comp", false)
        val (x, y) = pedalSwitch()
        press(view, x, y, PanelView.FOOT_HOLD_MS + 150)
        assertTrue("an off pedal has nothing to mix yet", recorder.holds.isEmpty())
        assertTrue("a long press must not switch the pedal on", recorder.feet.isEmpty())
    }

    @Test
    fun draggingTheFaderRampsTheVolume() {
        val (view, recorder) = panel()
        dragFader(view, outputFaderX)
        val steps = recorder.faderValues[1] ?: emptyList<Float>()
        assertTrue("the drag should report a ramp, was ${steps.size} steps", steps.size > 3)
        assertTrue("the level should rise, ${steps.first()} .. ${steps.last()}", steps.last() > steps.first())
        assertEquals("release commits once", 1, recorder.faderCommits)
    }

    /** The INPUT fader writes the same global block, param 0, in dB. */
    @Test
    fun draggingTheGainFaderRampsTheInputGain() {
        val (view, recorder) = panel()
        dragFader(view, gainFaderX)
        val steps = recorder.faderValues[0] ?: emptyList<Float>()
        assertTrue("the gain fader must report a ramp, was ${steps.size} steps", steps.size > 3)
        assertTrue("gain rises, ${steps.first()} .. ${steps.last()}", steps.last() > steps.first())
        assertTrue("gain stays inside 0..24 dB, saw ${steps.maxOrNull()}", (steps.maxOrNull() ?: 0f) <= 24f)
        assertTrue("the output fader must stay untouched", recorder.faderValues[1].isNullOrEmpty())
    }

    /** Drags one fader from its middle towards the top. */
    private fun dragFader(view: PanelView, x: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, 300f, 0)
        view.dispatchTouchEvent(down)
        down.recycle()
        var y = 300f
        repeat(10) { step ->
            y -= 20f
            val move = MotionEvent.obtain(now, now + step * 16L, MotionEvent.ACTION_MOVE, x, y, 0)
            view.dispatchTouchEvent(move)
            move.recycle()
        }
        val up = MotionEvent.obtain(now, now + 200, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(up)
        up.recycle()
    }

    @Test
    fun lcdIsCentredAndTappable() {
        val (view, recorder) = panel()
        tap(view, 960f, 150f)
        assertEquals(1, recorder.lcdTaps)
        // Outside the display nothing is reported.
        tap(view, 300f, 150f)
        assertEquals(1, recorder.lcdTaps)
    }

    @Test
    fun gateIsAlwaysInTheChain() {
        assertTrue(Modules.isAlwaysOn("gate"))
        assertFalse(Modules.isAlwaysOn("comp"))

        val preset = Preset.blank()
        preset.setOn("gate", false)
        assertTrue("the noise gate can never be bypassed", preset.isOn("gate"))

        val loaded = Preset.blank().apply { on["gate"] = false }
        assertTrue(loaded.isOn("gate"))
    }

    /** Owner request: the POWER switch sits at the top of the right column. */
    @Test
    fun thePowerSwitchSitsAboveTempo() {
        val (view, _) = panel()
        val power = requireNotNull(view.keyRect("power"))
        val tempo = requireNotNull(view.keyRect("tap"))
        assertTrue("the switch must be above TEMPO", power.bottom <= tempo.top)
        // Centred on the top row, level with TUNER on the other side.
        val tuner = requireNotNull(view.keyRect("tuner"))
        assertEquals("the switch must share the top row", tuner.centerY(), power.centerY(), 0.01f)
    }
}
