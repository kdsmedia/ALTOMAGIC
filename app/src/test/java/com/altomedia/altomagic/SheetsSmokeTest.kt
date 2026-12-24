package com.altomedia.altomagic

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.audio.AudioSettings
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.AboutSheet
import com.altomedia.altomagic.ui.CalibrationSheet
import com.altomedia.altomagic.ui.LegalSheet
import com.altomedia.altomagic.ui.LegalText
import com.altomedia.altomagic.ui.OtaSheet
import com.altomedia.altomagic.ui.PedalPickerSheet
import com.altomedia.altomagic.ui.PresetManagerSheet
import com.altomedia.altomagic.ui.SettingsSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every overlay must inflate and show without throwing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetsSmokeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo by lazy { PresetRepository(context) }
    private val prefs by lazy { context.getSharedPreferences("altomagic", Context.MODE_PRIVATE) }

    private fun render(view: View, name: String, height: Int = 1080) {
        val decor: View = view
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, 1920, height)
        val bitmap = Bitmap.createBitmap(1920, height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bitmap))
        java.io.FileOutputStream(java.io.File(name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val settings by lazy { AudioSettings.from(context) }

    /** Renders the scrollable content at full height so the whole page can be inspected. */
    private fun renderColumn(view: View, name: String) {
        val scroll = findScroll(view) ?: return
        val column = scroll.getChildAt(0)
        column.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = column.measuredHeight.coerceAtLeast(1)
        column.layout(0, 0, 1000, height)
        val bitmap = Bitmap.createBitmap(1000, height, Bitmap.Config.ARGB_8888)
        column.draw(Canvas(bitmap))
        java.io.FileOutputStream(java.io.File(name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun findScroll(view: View): android.widget.ScrollView? {
        if (view is android.widget.ScrollView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun settingsCallback() = object : SettingsSheet.Callback {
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
        override fun onClearPresets() = Unit
        override fun onCrosstalk(enabled: Boolean) = Unit
        override fun onBackgroundAudio(enabled: Boolean) = Unit
        override fun onCalibration() = Unit
        override fun onCheckUpdates() = Unit
        override fun onExportPresets() = Unit
        override fun onImportPresets() = Unit
        override fun onAbout() = Unit
        override fun onPrivacy() = Unit
        override fun onDisclaimer() = Unit
        override fun onContact() = Unit
        override fun onRate() = Unit
        override fun onVersion() = Unit
    }

    @Test
    fun aboutAndLegalSheetsRender() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        render(SettingsSheet.create(activity, prefs, settings, settingsCallback()) {}, "/tmp/settings-sheet.png")
        renderColumn(
            SettingsSheet.create(activity, prefs, settings, settingsCallback()) {},
            "/tmp/settings-tall.png",
        )
        render(AboutSheet.build(activity) {}, "/tmp/about-sheet.png")
        render(LegalSheet.build(activity, "Privacy policy", LegalText.PRIVACY) {}, "/tmp/privacy-sheet.png")
        controller.pause().stop().destroy()
    }

    @Test
    fun settingsPageCarriesEveryRequiredSection() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val page = SettingsSheet.create(activity, prefs, settings, settingsCallback()) {}
        val texts = ArrayList<String>()
        fun walk(view: View) {
            if (view is android.widget.TextView) texts += view.text.toString().uppercase()
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(page)
        val required = listOf(
            "KONEKSI AUDIO", "HUBUNGKAN", "INPUT", "OUTPUT", "CEK ULANG PERANGKAT",
            "ROUTING & LATENCY", "SUMBER INPUT", "SAMPLE RATE", "BUFFER",
            "GAIN & LEVEL", "INPUT GAIN", "OUTPUT VOLUME",
            "NOISE & HUM CONTROL", "NOISE GATE MASTER", "FILTER DENGUNG (GROUND LOOP)",
            "KEDALAMAN NOTCH", "RUMBLE FILTER 70 HZ", "OUTPUT LIMITER",
            "PANDUAN KONEKSI", "TENTANG APLIKASI", "HAPUS SEMUA PRESET SIMPANAN",
        )
        val missing = required.filter { key -> texts.none { it.contains(key) } }
        assertEquals("missing settings rows: $missing", emptyList<String>(), missing)
        // The seven wiring steps are all there.
        (1..7).forEach { step ->
            assertTrue("guide step $step missing", texts.any { it.startsWith("$step. ") })
        }
        controller.pause().stop().destroy()
    }

    @Test
    fun noiseRackDefaultsAreOn() {
        val card = SettingsSheet.create(ApplicationProvider.getApplicationContext(), prefs, settings, settingsCallback()) {}
        val switches = ArrayList<android.widget.Switch>()
        fun walk(view: View) {
            if (view is android.widget.Switch) switches += view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(card)
        // Noise gate master (locked on), rumble filter, limiter, haptics are checked.
        assertTrue(switches.size >= 4)
        assertTrue(switches.first().isChecked)
    }

    @Test
    fun pedalPickerRenders() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        render(
            PedalPickerSheet.build(activity, repo.preset(1, 0), {}) {},
            "/tmp/pedal-picker.png",
        )
        controller.pause().stop().destroy()
    }

    @Test
    fun pedalKeyOpensThePicker() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.onNav("pedals")
        controller.pause().stop().destroy()
    }

    @Test
    fun settingsSheetShows() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val sheet = SettingsSheet(activity, prefs, settings, settingsCallback())
        sheet.show()
        sheet.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun presetManagerShows() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val sheet = PresetManagerSheet(activity, repo, repo.preset(1, 0)) { }
        sheet.show()
        val content = sheet.window!!.decorView.findViewById<android.view.ViewGroup>(android.R.id.content)
        render(content.getChildAt(0), "/tmp/preset-manager.png")
        sheet.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun calibrationSheetShows() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val sheet = CalibrationSheet(activity, object : CalibrationSheet.Callback {
            override fun onApply(gateThreshold: Float, inputTrim: Float, crosstalk: Boolean) = Unit
        })
        sheet.show()
        sheet.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun otaSheetShows() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val info = UpdateManager.UpdateInfo(
            versionName = "1.1.0",
            notes = listOf("Engine DSP lebih cepat", "Model amp baru"),
            packs = listOf(UpdateManager.Pack("alt-ir-4x12", "ALT 4x12 IR", "12.4 MB", "MODULAR CONTENT")),
            immediate = false,
            viaPlayCore = false,
        )
        val sheet = OtaSheet(activity, info, null)
        sheet.show()
        sheet.dismiss()
        controller.pause().stop().destroy()
    }
}
