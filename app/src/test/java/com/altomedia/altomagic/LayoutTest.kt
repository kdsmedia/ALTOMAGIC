package com.altomedia.altomagic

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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
        // Transport row: directly under the 780-wide display, y 306..352.
        tap(view, 960f, 329f)
        assertEquals(listOf("presetOff"), recorder.navs)

        tap(view, 700f, 329f)
        tap(view, 1220f, 329f)
        assertEquals(listOf("presetOff", "presetPrev", "presetNext"), recorder.navs)
    }

    @Test
    fun menuKeysFlankTheLcdOnBothSides() {
        val (view, recorder) = panel()
        // Left stack: MENU / EDIT / SAVE. Right stack: PRESET / PAGE / PAGE.
        tap(view, 478f, 84f)
        tap(view, 478f, 174f)
        tap(view, 478f, 264f)
        tap(view, 1442f, 84f)
        tap(view, 1442f, 174f)
        tap(view, 1442f, 264f)
        assertEquals(
            listOf("menu", "edit", "save", "preset", "pageDown", "pageUp"),
            recorder.navs,
        )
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
