package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.ModuleSheet
import com.altomedia.altomagic.ui.OtaSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land")
class DialogProbeTest {
    @Test
    fun everyPedalOpensItsMixer() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val preset = Preset.blank()
        Modules.PEDALS.forEach { module ->
            preset.setOn(module.id, true)
            val sheet = ModuleSheet(activity, module, preset, object : ModuleSheet.Callback {
                override fun onParam(moduleId: String, paramIndex: Int, value: Float) = Unit
                override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
                override fun onType(moduleId: String, typeIndex: Int) = Unit
                override fun onToggle(moduleId: String, enabled: Boolean) = Unit
            })
            sheet.show()
            sheet.dismiss()
        }
    }

    @Test
    fun theOtaSheetOpensWithThePublishedNotes() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val info = UpdateManager.UpdateInfo(
            versionName = "9.9.9",
            notes = List(9) { "Catatan pembaruan nomor ${it + 1} yang cukup panjang untuk menguji tata letak." },
            packs = emptyList(),
            immediate = true,
            viaPlayCore = false,
            downloadUrl = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk",
            title = "ALTOMAGIC 9.9.9",
            description = "Uji tata letak lembar OTA.",
        )
        val sheet = OtaSheet(activity, info, null)
        sheet.show()
        sheet.dismiss()
    }
}
