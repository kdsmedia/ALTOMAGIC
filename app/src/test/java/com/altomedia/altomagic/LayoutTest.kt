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
        var lcdTaps = 0
        override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) = Unit
        override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
        override fun onFoot(foot: FootDef) = Unit
        override fun onNav(action: String) {
            navs += action
        }
        override fun onType(moduleId: String, typeIndex: Int) = Unit
        override fun onEncoder(delta: Float) = Unit
        override fun onLcdTap() {
            lcdTaps++
        }
        override fun onSettings(moduleId: String) = Unit
    }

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
        // Three keys under the 860-wide display (y 318..364), 286 units each: the two
        // arrows scroll the library, OFF drops it.
        tap(view, 673f, 341f)
        tap(view, 960f, 341f)
        tap(view, 1246f, 341f)
        assertEquals(listOf("presetPrev", "presetOff", "presetNext"), recorder.navs)
    }

    @Test
    fun menuKeysFlankTheLcdOnBothSides() {
        val (view, recorder) = panel()
        // Left: TUNER / MENU / EDIT / SAVE. Right: TEMPO / PREV / NEXT / PEDAL. The two
        // PAGE keys step the knob deck instead of sending a nav event, so they are
        // checked separately below.
        listOf(72f, 140f, 208f, 276f).forEach { tap(view, 440f, it) }
        tap(view, 1480f, 72f)
        tap(view, 1480f, 276f)
        assertEquals(listOf("tuner", "menu", "edit", "save", "tap", "pedals"), recorder.navs)
        // The upper key steps back (wrapping to the last pedal), the lower one steps
        // forward again, so the deck is always reachable with one hand.
        val before = view.pedalIndex
        tap(view, 1480f, 140f)
        assertEquals(
            "the upper PAGE key must step back",
            (before + Modules.PEDALS.size - 1) % Modules.PEDALS.size,
            view.pedalIndex,
        )
        tap(view, 1480f, 208f)
        assertEquals("the lower PAGE key must step forward", before, view.pedalIndex)
    }

    @Test
    fun holdingAnArrowScrollsTheLibrary() {
        val (view, recorder) = panel()
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1246f, 341f, 0)
        view.dispatchTouchEvent(down)
        // Past the 420 ms delay the key repeats on its own, so a hold crosses banks.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
        val up = MotionEvent.obtain(now, now + 900, MotionEvent.ACTION_UP, 1246f, 341f, 0)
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
        listOf(72f, 140f, 208f, 276f).forEach { tap(view, 440f, it) }
        listOf(72f, 140f, 208f, 276f).forEach { tap(view, 1480f, it) }
        assertFalse("preset" in recorder.navs)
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
}
