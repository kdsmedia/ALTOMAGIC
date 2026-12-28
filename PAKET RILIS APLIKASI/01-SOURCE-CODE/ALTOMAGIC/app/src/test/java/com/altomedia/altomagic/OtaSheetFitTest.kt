package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.buildOtaSheet
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The OTA popup on a real phone: 360 dp of height in landscape. With seven release notes
 * and three content packs the sheet is taller than the screen, and the update button used
 * to fall off the bottom edge - the app then offered no way to update at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OtaSheetFitTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val info = UpdateManager.UpdateInfo(
        versionName = "1.4.0",
        notes = listOf(
            "20 pedal, 10 tombol per baris: comp, wah, swell, boost, drive, dist, fuzz, preamp, cab, eq, pitch, harm, chorus, flanger, phaser, trem, delay, tape, reverb, spring",
            "200 preset kurasi: 20 bank x 10 slot, 01-A sampai 20-J",
            "High-pass 75 Hz dan DC blocker permanen: dengung dan gemuruh hilang",
            "Oversampling 4x: drive, dist, fuzz dan preamp tidak pecah lagi",
            "Limiter output -0,7 dBFS: tidak clipping walau input dipaksa",
            "Deck mengikuti pedal yang dipilih, GLOBAL tetap di kanan",
            "Update diperiksa sendiri saat aplikasi dibuka dan saat kembali aktif",
        ),
        packs = listOf(
            UpdateManager.Pack("alt-ir-4x12", "ALT 4x12 IR COLLECTION", "12.4 MB", "MODULAR CONTENT"),
            UpdateManager.Pack("arena-rock", "ARENA ROCK PRESET PACK", "1.8 MB", "MODULAR CONTENT"),
            UpdateManager.Pack("tube-vol2", "TUBE AMP MODELS VOL. 2", "8.1 MB", "MODULAR CONTENT"),
        ),
        immediate = false,
        viaPlayCore = false,
        downloadUrl = UpdateManager.DEFAULT_DOWNLOAD_URL,
    )

    private fun renderSheet(name: String): View {
        val metrics = context.resources.displayMetrics
        val view = buildOtaSheet(context, info, null) {}
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File(name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return view
    }

    /** Position of [target] inside [root], independent of window attachment. */
    private fun bottomInRoot(root: View, target: View): Int {
        var top = 0
        var v: View? = target
        while (v != null) {
            top += v.top
            if (v === root) break
            v = v.parent as? View
        }
        return top + target.height
    }

    private fun findButton(view: View, label: String): Button? {
        if (view is Button && view.text.toString() == label) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findButton(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    @Test
    fun updateButtonStaysInsideThePhoneScreen() {
        val view = renderSheet("/tmp/ota-sheet-phone.png")
        val screenH = context.resources.displayMetrics.heightPixels
        val button = findButton(view, "UNDUH & PASANG v${info.versionName}")
        assertNotNull("the popup must offer the update button", button)
        val bottom = bottomInRoot(view, button!!)
        assertTrue(
            "update button ends at ${bottom}px but the screen is ${screenH}px tall",
            bottom <= screenH,
        )
        val sheet = view as android.view.ViewGroup
        val panel = sheet.getChildAt(0)
        assertTrue(
            "the sheet itself must fit: ${panel.height}px vs ${screenH}px",
            panel.height <= screenH,
        )
        assertTrue(File("/tmp/ota-sheet-phone.png").length() > 10_000)
    }

    @Test
    fun notesScrollInsteadOfPushingTheButtonsAway() {
        val view = renderSheet("/tmp/ota-sheet-phone-scroll.png")
        var scrollers = 0
        fun walk(v: View) {
            if (v is android.widget.ScrollView) scrollers++
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view)
        assertTrue("release notes live in a scroll view", scrollers >= 1)
        val button = findButton(view, "UNDUH & PASANG v${info.versionName}")!!
        val screen = context.resources.displayMetrics.heightPixels
        val bottom = bottomInRoot(view, button)
        assertTrue("button bottom ${bottom}px must sit inside ${screen}px", bottom <= screen)
    }

    /** The GET button of a content pack is the first control under the heading. */
    @Test
    fun thePackButtonIsVisibleWithoutScrolling() {
        val view = renderSheet("/tmp/ota-sheet-phone-pack.png")
        val get = findButton(view, "GET")
        assertNotNull("a published pack must offer a GET button", get)
        val screenH = context.resources.displayMetrics.heightPixels
        val bottom = bottomInRoot(view, get!!)
        assertTrue("GET ends at ${bottom}px but the screen is ${screenH}px tall", bottom <= screenH)
    }

    /** A window smaller than the display must not clip the sheet left and right. */
    @Test
    fun theSheetFitsAWindowNarrowerThanTheDisplay() {
        val view = buildOtaSheet(context, info, null) {}
        val width = context.resources.displayMetrics.widthPixels - 240
        val height = context.resources.displayMetrics.heightPixels
        repeat(2) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
        }
        val panel = (view as android.view.ViewGroup).getChildAt(0)
        assertTrue("sheet left ${panel.left} is outside the window", panel.left >= 0)
        assertTrue("sheet right ${panel.right} is outside the window", panel.right <= width)
    }
}
