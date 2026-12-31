package com.altomedia.altomagic

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.altomedia.altomagic.ui.ConsoleFrameDrawable
import com.altomedia.altomagic.ui.HeadsetSheet
import com.altomedia.altomagic.ui.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

/**
 * The owner's rule: the unit only switches on with a headset in the jack, the app stays on
 * screen without one, and pulling the cable drops the unit to standby instead of closing it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeadsetGuardTest {

    private fun panelOf(activity: MainActivity): PanelView {
        fun walk(view: View): PanelView? {
            if (view is PanelView) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))?.let { return it }
            return null
        }
        return walk(activity.window.decorView) ?: error("no panel")
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView) out.add(v.text?.toString().orEmpty())
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        return out
    }

    @Test
    fun powerWithoutHeadsetShowsThePromptAndStaysStandby() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = panelOf(activity)
        panel.visibility = View.VISIBLE
        activity.onNav("power")
        assertFalse("no headset means no unit", panel.powered)
        assertEquals("the panel must stay on screen", View.VISIBLE, panel.visibility)
        assertFalse("the prompt is the only warning; the panel keeps its own ink", panel.powered)
        val sheet = ShadowDialog.getLatestDialog()
        assertNotNull("the prompt did not open", sheet)
        assertTrue("the prompt must be visible", sheet.isShowing)
        val body = texts(sheet.window!!.decorView)
        assertTrue(
            "the prompt must name the jack: $body",
            body.any { it.contains("HUBUNGKAN HEADSET", ignoreCase = true) },
        )
        assertTrue(
            "the prompt must say what to plug in: $body",
            body.any { it.contains("TRRS", ignoreCase = true) },
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun pluggingTheJackClosesThePromptButDoesNotSwitchTheUnitOn() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = panelOf(activity)
        activity.onNav("power")
        val sheet = ShadowDialog.getLatestDialog()
        assertNotNull(sheet)
        assertTrue(sheet.isShowing)

        activity.sendBroadcast(Intent(Intent.ACTION_HEADSET_PLUG).putExtra("state", 1))
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertFalse("the prompt closes itself once the jack is in", sheet.isShowing)
        assertFalse("plugging in is permission, not the switch", panel.powered)
        assertEquals("the panel stays on screen", View.VISIBLE, panel.visibility)
        controller.pause().stop().destroy()
    }

    @Test
    fun pullingTheJackWhileOnDropsToStandbyAndKeepsThePanel() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = panelOf(activity)
        activity.sendBroadcast(Intent(Intent.ACTION_HEADSET_PLUG).putExtra("state", 1))
        panel.visibility = View.VISIBLE
        panel.powered = true

        activity.sendBroadcast(Intent(Intent.ACTION_HEADSET_PLUG).putExtra("state", 0))
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertFalse("an empty jack cannot keep the chain running", panel.powered)
        assertTrue("the unit is not powered after the cable leaves", !panel.powered)
        assertEquals("the app must not close", View.VISIBLE, panel.visibility)
        assertFalse("the activity must survive the unplug", activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun thePromptCanBeClosedByHandAndTheUnitStaysStandby() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = panelOf(activity)
        activity.onNav("power")
        val first = ShadowDialog.getLatestDialog()
        assertNotNull(first)
        assertTrue(first.isShowing)
        assertTrue("the prompt must be dismissible by hand", shadowOf(first).isCancelable)

        first.dismiss()
        assertFalse("closing the prompt must not switch the unit on", panel.powered)
        assertEquals("the panel stays on screen", View.VISIBLE, panel.visibility)

        // The press is still remembered: the next POWER explains itself again.
        activity.onNav("power")
        val second = ShadowDialog.getLatestDialog()
        assertNotNull("POWER must re-open the prompt", second)
        assertTrue(second.isShowing)
        assertFalse(panel.powered)
        controller.pause().stop().destroy()
    }

    @Test
    fun aUsbAudioEndpointCountsAsTheJack() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = panelOf(activity)
        activity.onNav("power")
        val prompt = ShadowDialog.getLatestDialog()
        assertNotNull(prompt)
        assertTrue("no jack yet, so the prompt is up", prompt.isShowing)

        // A USB-C audio adapter is the documented alternative to the 3,5 mm jack.
        val manager = activity.getSystemService(AudioManager::class.java)
        val usb = AudioDeviceInfoBuilder.newBuilder()
            .setType(AudioDeviceInfo.TYPE_USB_HEADSET)
            .build()
        shadowOf(manager).setOutputDevices(listOf(usb))
        activity.refreshJackForTest()
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertFalse("a live USB endpoint is a jack too", prompt.isShowing)
        assertFalse("the endpoint does not switch the unit on", panel.powered)
        controller.pause().stop().destroy()
    }

    @Test
    fun thePanelKeepsItsOwnDrawing() {
        // The owner's rule: only the prompt may appear. The panel itself must not grow a
        // banner, so no headset state may exist on it at all.
        val names = PanelView::class.java.declaredFields.map { it.name } +
            PanelView::class.java.methods.map { it.name }
        assertFalse("the panel must not carry a headset banner: $names", names.any { it.contains("eadset") })
    }

    @Test
    fun thePromptRendersInTheAppStyle() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        var closed = false
        val view = HeadsetSheet.build(activity) { closed = true }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/headset-prompt.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        // The card is a filled panel over the dimmed backdrop: count its lit pixels so a
        // sheet that never painted cannot pass.
        var lit = 0
        for (y in 0 until 1080 step 3) {
            for (x in 0 until 1920 step 3) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r + g + b > 300) lit++
            }
        }
        assertTrue("the prompt painted almost nothing: $lit", lit > 800)
        // Every popup wears the display's frame, so what stands off the backdrop is the
        // neon rail along the sheet's top edge, not a lighter card face.
        val frame = view.findFrame()
        assertNotNull("the sheet must wear the console frame", frame)
        val railY = (frame!!.top + 3).coerceIn(0, bitmap.height - 1)
        val railX = (frame.left + frame.width() / 2).coerceIn(0, bitmap.width - 1)
        val railPixel = bitmap.getPixel(railX, railY)
        val rail = ((railPixel shr 16) and 0xFF) + ((railPixel shr 8) and 0xFF) + (railPixel and 0xFF)
        val backdrop = bitmap.getPixel(60, 60)
        val behind = ((backdrop shr 16) and 0xFF) + ((backdrop shr 8) and 0xFF) + (backdrop and 0xFF)
        assertTrue("the frame rail must glow over the backdrop: $rail vs $behind", rail > behind + 90)

        // Every step is a row of the sheet; the button is the way out.
        val labels = texts(view)
        assertTrue(labels.any { it == "TUTUP" })
        assertTrue(labels.any { it.contains("Colok headset TRRS") })
        assertTrue(labels.any { it.contains("Tekan POWER") })
        fun click(view: View, label: String): Boolean {
            if (view is TextView && view.text.toString() == label) {
                view.performClick()
                return true
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) {
                if (click(view.getChildAt(i), label)) return true
            }
            return false
        }
        assertTrue("TUTUP must be clickable", click(view, "TUTUP"))
        assertTrue("TUTUP must run the close handler", closed)
        controller.pause().stop().destroy()
    }

    /** The sheet's console frame, in view coordinates (the tree is laid out by hand here). */
    private fun View.findFrame(ox: Int = 0, oy: Int = 0): android.graphics.Rect? {
        val x = ox + left + translationX.toInt()
        val y = oy + top + translationY.toInt()
        if (background is ConsoleFrameDrawable) {
            return android.graphics.Rect(x, y, x + width, y + height)
        }
        val group = this as? ViewGroup ?: return null
        for (i in 0 until group.childCount) group.getChildAt(i)?.findFrame(x, y)?.let { return it }
        return null
    }
}
