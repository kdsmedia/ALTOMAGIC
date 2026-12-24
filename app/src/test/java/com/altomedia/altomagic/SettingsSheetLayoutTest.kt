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
        override fun onInputGain(db: Float) = Unit
        override fun onOutputVolume(percent: Float) = Unit
        override fun onHum(mode: AudioSettings.HumMode, depth: Float) = Unit
        override fun onRumble(enabled: Boolean) = Unit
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
        override fun onCheckUpdates() = Unit
        override fun onExportPresets() = Unit
        override fun onImportPresets() = Unit
        override fun onClearPresets() = Unit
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
        // The page is meant to fill the screen, not to float in the middle of it.
        assertTrue("sheet is too small: ${sheet.height} of ${dm.heightPixels}", sheet.height >= dm.heightPixels * 0.85)
    }

    @Test
    fun nothingIsClippedHorizontally() {
        val sheet = (sheet() as ViewGroup).getChildAt(0)
        val overflow = ArrayList<String>()
        fun walk(v: View) {
            if (v !is ViewGroup) return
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
        val body = scroll.getChildAt(0) as ViewGroup
        assertTrue("the body must be a two column row, got ${body.javaClass.simpleName}", body is android.widget.LinearLayout)
        assertTrue("the body needs two columns, has ${body.childCount}", body.childCount == 2)
        // Two columns halve the scrolling: one column measured 7127 px on this screen.
        assertTrue("the page is too tall: ${body.height}", body.height < 5200)
    }
}
