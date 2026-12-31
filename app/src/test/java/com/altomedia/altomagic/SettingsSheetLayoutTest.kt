package com.altomedia.altomagic

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.audio.AudioSettings
import com.altomedia.altomagic.ui.SettingsSheet
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The settings page is the longest surface in the app. On a landscape phone the sheet
 * is only about 320 dp tall, so a single column needed ten screens of scrolling and
 * players reported the popup as too short with content cut off. It is laid out in two
 * columns now; these checks keep it that way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xxhdpi")
class SettingsSheetLayoutTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun stub() = object : SettingsSheet.Callback {
        override fun onConnect() = Unit
        override fun onRescanDevices() = Unit
        override fun onHum(mode: AudioSettings.HumMode, depth: Float) = Unit
        override fun onRumble(enabled: Boolean) = Unit
        override fun onNoiseMode(mode: Int) = Unit
        override fun onWindMode(mode: Int) = Unit
        override fun onLimiter(enabled: Boolean) = Unit
        override fun onRouting(
            input: AudioSettings.Route,
            output: AudioSettings.Route,
            sampleRate: Int,
            buffer: AudioSettings.Buffer,
        ) = Unit
        override fun onCrosstalk(enabled: Boolean) = Unit
        override fun onBackgroundAudio(enabled: Boolean) = Unit
        override fun onCalibration() = Unit
        override fun onPedalDoc() = Unit
        override fun onCheckUpdates() = Unit
        override fun onExportPresets() = Unit
        override fun onImportPresets() = Unit
        override fun onClearPresets() = Unit
        override fun onSavePreset() = Unit
        override fun onPickPedal() = Unit
        override fun onAbout() = Unit
        override fun onPrivacy() = Unit
        override fun onDisclaimer() = Unit
        override fun onContact() = Unit
        override fun onRate() = Unit
        override fun onVersion() = Unit
    }

    private fun sheet(): View {
        val view = SettingsSheet.create(
            ctx,
            ctx.getSharedPreferences("altomagic", Context.MODE_PRIVATE),
            AudioSettings.from(ctx),
            stub(),
        ) {}
        val dm = ctx.resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return view
    }

    private fun texts(v: View, out: MutableList<String> = ArrayList()): List<String> {
        if (v is android.widget.TextView) out.add(v.text?.toString().orEmpty())
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    /**
     * The two noise controls must be reachable from SETING: an engine mode no screen
     * writes is a setting that does not exist.
     */
    @Test
    fun theNoiseRackCarriesBothEngineModes() {
        val all = texts(sheet()).joinToString("\n").uppercase()
        assertTrue("no noise-reduction row", all.contains("REDAM DESIS (NOISE REDUCTION)"))
        assertTrue("no RINGAN step", all.contains("RINGAN"))
        assertTrue("no KUAT step", all.contains("KUAT"))
        assertTrue("no wind row", all.contains("FILTER ANGIN & GETARAN BODY"))
        assertTrue("no RENDAH step", all.contains("RENDAH"))
    }

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test
    fun thePageFitsTheScreen() {
        val view = sheet()
        val dm = ctx.resources.displayMetrics
        val sheet = (view as ViewGroup).getChildAt(0)
        assertTrue("sheet starts off screen: ${sheet.left}", sheet.left >= 0)
        assertTrue("sheet runs past the right edge: ${sheet.right} > ${dm.widthPixels}", sheet.right <= dm.widthPixels)
        assertTrue("sheet runs past the bottom: ${sheet.bottom} > ${dm.heightPixels}", sheet.bottom <= dm.heightPixels)
        // The page is meant to fill the window it is given, not to float in the middle.
        val padding = (18 * dm.density).toInt() * 2
        val available = dm.heightPixels - padding
        assertTrue("sheet is too small: ${sheet.height} of $available", sheet.height >= available * 0.85)
    }


    @Test
    fun nothingIsClippedHorizontally() {
        val sheet = (sheet() as ViewGroup).getChildAt(0)
        val overflow = ArrayList<String>()
        fun walk(v: View) {
            // A tab page that is not selected is GONE and has no width at all, so it can
            // never be "clipped"; only what is actually on screen is measured.
            if (v !is ViewGroup || v.visibility != View.VISIBLE) return
            val room = v.width - v.paddingLeft - v.paddingRight
            for (i in 0 until v.childCount) {
                val child = v.getChildAt(i)
                if (child.measuredWidth > room + 1) {
                    overflow += "${child.javaClass.simpleName} wants ${child.measuredWidth} of $room"
                }
                walk(child)
            }
        }
        walk(sheet)
        assertTrue("clipped children: $overflow", overflow.isEmpty())
    }

    @Test
    fun theBlocksAreSplitOverTwoColumns() {
        val scroll = findScroll(sheet())!!
        // First tab page: the scroll holds one row per tab.
        val body = (scroll.getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup
        assertTrue("the body must be a two column row, got ${body.javaClass.simpleName}", body is android.widget.LinearLayout)
        assertTrue("the body needs two columns, has ${body.childCount}", body.childCount == 2)
        // Two columns halve the scrolling: one column measured 7127 px on this screen.
        assertTrue("the page is too tall: ${body.height}", body.height < 5200)
    }

    @Test
    fun theSheetFitsAWindowSmallerThanTheDisplay() {
        // A landscape cutout and the navigation bar can leave the window smaller than
        // displayMetrics reports; a sheet measured against the display is then clipped
        // on the left and right.
        val view = SettingsSheet.create(
            ctx,
            ctx.getSharedPreferences("altomagic", Context.MODE_PRIVATE),
            AudioSettings.from(ctx),
            stub(),
        ) {}
        val width = 2000
        val height = 1000
        repeat(2) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
        }
        val sheet = (view as ViewGroup).getChildAt(0)
        assertTrue("sheet left ${sheet.left} is outside the window", sheet.left >= 0)
        assertTrue("sheet right ${sheet.right} is outside the window", sheet.right <= width)
        assertTrue("sheet bottom ${sheet.bottom} is outside the window", sheet.bottom <= height)
    }
}
