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
        /** Every parameter the panel wrote, as (paramIndex, value) of the gate. */
        val params = ArrayList<Pair<Int, Float>>()
        override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
            params += paramIndex to value
        }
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

    /** Press at (x, y), move by [dy] design units and release: a pot drag. */
    private fun drag(view: PanelView, x: Float, y: Float, dy: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val move = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, x, y + dy, 0)
        val up = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, x, y + dy, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(move)
        view.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()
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
        // Owner report: the keys did not match. TUNER/MENU and the arrow pair are one
        // part now, and the transport row shares their height. The round POWER switch is
        // the deliberate exception: it stands proud of its row because it is a mains switch.
        val sideKeys = listOf("tuner", "menu", "deckStep")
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
        // Left: TUNER / MENU, rows 2 and 3 free. Right: POWER on top, the arrow pair under
        // it, rows 2 and 3 free. Every freed row stays reserved and dead.
        tap(view, menuX, rowY[0])
        tap(view, menuX, rowY[1])
        tap(view, menuX, rowY[3])
        tap(view, pageX, rowY[0])
        tap(view, pageX, rowY[3])
        assertEquals(listOf("tuner", "menu", "power"), recorder.navs)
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
        // POWER and the arrow pair are the two keys of that column now.
        assertNotNull(view.keyRect("power"))
        assertNotNull(view.keyRect("deckStep"))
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
        // MENU stays under TUNER.
        assertNotNull(view.keyRect("tuner"))
        assertNotNull(view.keyRect("menu"))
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

        // Powered down the unit only stops making sound: the panel is still a panel, so
        // the switch and every other key keep answering (the owner's rule since 1.6.0).
        view.powered = false
        recorder.navs.clear()
        tap(view, pageX, rowY[0])
        assertEquals("the switch must work while off", listOf("power"), recorder.navs)
        recorder.navs.clear()
        tap(view, menuX, rowY[1])
        assertEquals("the panel stays usable while off", listOf("menu"), recorder.navs)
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

        // The volume keys are gone: the right cluster is the gate bay and the meter only.
        listOf(1813f, 1848f, 1884f).forEach { x -> tap(view, x, 351f) }
        assertEquals("no key may reach the volume from the right cluster", emptyList<String>(), recorder.navs)
    }

    @Test
    fun gateChevronOpensTheConsoleBesideItsPots() {
        val (view, recorder) = panel()
        // The gear chip sits in the gate deck's header rail, on the far side of the pots:
        // the corner of its hit box reaches into the last pot's finger radius, so a key
        // must win over a knob.
        val gear = view.keyCentre("settings:gate") ?: error("the gate console chip is missing")
        tap(view, gear.x, gear.y)
        assertEquals(listOf("gate"), recorder.settings)
    }

    /**
     * Seven pots, four on the first row and three centred under them: the owner's layout.
     * The row is checked from the real hit centres, so the drawing and the touch map can
     * never drift apart.
     */
    @Test
    fun theGateBayHoldsSevenPotsInFourOverThree() {
        val (view, _) = panel()
        val centres = (0 until 7).map { view.gatePotCentre(it) ?: error("gate pot $it is missing") }
        assertNull("there is no eighth gate pot", view.gatePotCentre(7))

        val top = centres.take(4)
        val bottom = centres.drop(4)
        assertEquals("four pots share the top row", 1, top.map { it.y }.distinct().size)
        assertEquals("three pots share the second row", 1, bottom.map { it.y }.distinct().size)
        assertTrue("the second row sits under the first", bottom[0].y > top[0].y + 60f)
        assertTrue("the top row runs left to right", top.zipWithNext().all { (a, b) -> b.x > a.x })
        assertTrue("the second row runs left to right", bottom.zipWithNext().all { (a, b) -> b.x > a.x })
        // The three are centred on the four: the middle one is the mirror of the two ends.
        assertEquals("the second row is centred", (top.first().x + top.last().x) / 2f, bottom[1].x, 1f)
        assertEquals(bottom[1].x - bottom[0].x, bottom[2].x - bottom[1].x, 1f)

        // Big enough to touch, far enough apart to tell apart: a 58-unit pot with at
        // least 20 units of air between neighbours.
        val gaps = (top.zipWithNext() + bottom.zipWithNext()).map { (a, b) -> b.x - a.x }
        assertTrue("pots are at least 80 units apart: $gaps", gaps.all { it >= 80f })
        assertTrue("the second row clears the first", bottom[0].y - top[0].y >= 80f)
    }

    /**
     * All seven pots write their own parameter, in the order the panel prints them. A pot
     * wired to the wrong index would move its neighbour instead.
     */
    @Test
    fun everyGatePotWritesItsOwnParameter() {
        val (view, recorder) = panel()
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val order = listOf("threshold", "decay", "attack", "hold", "depth", "sens", "hysteresis")
        order.forEachIndexed { slot, id ->
            val index = gate.params.indexOfFirst { it.id == id }
            assertTrue("$id is not a gate knob", index >= 0)
            val before = gate.params.map { view.preset.value(gate.id, gate.params.indexOf(it)) }
            val centre = view.gatePotCentre(slot)!!
            // RANGE ships at its maximum, so a pot with no headroom is dragged down.
            val up = before[index] < gate.params[index].max - 1e-3f
            recorder.params.clear()
            drag(view, centre.x, centre.y, if (up) -40f else 40f)
            assertEquals("pot $slot ($id) must report one parameter", listOf(index), recorder.params.map { it.first }.distinct())
            val after = gate.params.map { view.preset.value(gate.id, gate.params.indexOf(it)) }
            val moved = before.indices.filter { before[it] != after[it] }
            assertEquals("pot $slot ($id) moved the wrong knob", listOf(index), moved)
            assertTrue(
                "pot $slot ($id) moved the wrong way",
                if (up) after[index] > before[index] else after[index] < before[index],
            )
        }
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

    /**
     * Owner request: "Hapus tombol SAVE. Hapus tombol PEDAL. Ubah tombol TEMPO menjadi
     * ◀ ▶". The three keys are gone and the arrow key steps the deck by half.
     */
    @Test
    fun theSavePedalAndTempoKeysAreGoneAndTheArrowsStepTheDeck() {
        val (view, recorder) = panel()
        assertNull(view.keyRect("save"))
        assertNull(view.keyRect("pedals"))
        assertNull(view.keyRect("tap"))
        val arrows = requireNotNull(view.keyRect("deckStep")) { "the arrow key has no hit rect" }
        val start = view.pedalIndex
        val y = arrows.centerY()
        tap(view, arrows.centerX() + arrows.width() * 0.3f, y)
        assertEquals(
            "the right half steps forward",
            (start + 1) % Modules.PEDALS.size,
            view.pedalIndex,
        )
        tap(view, arrows.centerX() - arrows.width() * 0.3f, y)
        assertEquals("the left half steps back", start, view.pedalIndex)
        assertTrue("the arrow key must not send a nav action", recorder.navs.isEmpty())
    }

    /** Owner request: the POWER switch sits at the top of the right column. */
    @Test
    fun thePowerSwitchSitsAboveTheArrowKey() {
        val (view, _) = panel()
        val power = requireNotNull(view.keyRect("power"))
        val arrows = requireNotNull(view.keyRect("deckStep"))
        assertTrue("the switch must be above the arrows", power.bottom <= arrows.top)
        // Centred on the top row, level with TUNER on the other side.
        val tuner = requireNotNull(view.keyRect("tuner"))
        assertEquals("the switch must share the top row", tuner.centerY(), power.centerY(), 0.01f)
    }
}
