package com.altomedia.altomagic

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.ui.PanelView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrashProbeTest {
    @Test
    fun theActivitySurvivesAFullPanelSession() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = findPanel(activity.window.decorView) ?: error("no panel")
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 1920, 1080)
        val bmp = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        panel.draw(android.graphics.Canvas(bmp))
        // walk every board button twice and every mixer key
        for (row in 0 until 2) for (col in 0 until 10) {
            tap(panel, 12f + col * 190f + 90f, 541f + row * 249f + 120f)
        }
        for (i in 0 until 6) tap(panel, 452f, 418f)
        for (i in 0 until 6) tap(panel, 452f, 370f)
        panel.powered = false
        panel.draw(android.graphics.Canvas(bmp))
        panel.powered = true
        panel.draw(android.graphics.Canvas(bmp))
        controller.pause().stop().destroy()
    }

    private fun tap(v: View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val u = MotionEvent.obtain(now, now + 30, MotionEvent.ACTION_UP, x, y, 0)
        v.dispatchTouchEvent(d); v.dispatchTouchEvent(u)
        d.recycle(); u.recycle()
    }

    private fun findPanel(v: View): PanelView? {
        if (v is PanelView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findPanel(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test
    fun thePanelSurvivesTapsAnywhere() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val panel = findPanel(controller.get().window.decorView) ?: error("no panel")
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 1920, 1080)
        val bmp = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        var x = 10f
        while (x < 1910f) {
            var y = 10f
            while (y < 1070f) {
                tap(panel, x, y)
                panel.draw(canvas)
                y += 37f
            }
            x += 53f
        }
        controller.pause().resume()
        panel.draw(canvas)
    }
}
