package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.CalibrationSheet
import com.altomedia.altomagic.ui.OtaSheet
import com.altomedia.altomagic.ui.PresetManagerSheet
import com.altomedia.altomagic.ui.SettingsSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every overlay must inflate and show without throwing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetsSmokeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo by lazy { PresetRepository(context) }
    private val prefs by lazy { context.getSharedPreferences("altomagic", Context.MODE_PRIVATE) }

    @Test
    fun settingsSheetShows() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val sheet = SettingsSheet(activity, prefs, object : SettingsSheet.Callback {
            override fun onHum(enabled: Boolean, freq: Float) = Unit
            override fun onCrosstalk(enabled: Boolean) = Unit
            override fun onBackgroundAudio(enabled: Boolean) = Unit
            override fun onCalibration() = Unit
            override fun onCheckUpdates() = Unit
            override fun onExportPresets() = Unit
            override fun onImportPresets() = Unit
        })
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
