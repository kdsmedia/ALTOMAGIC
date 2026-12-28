package com.altomedia.altomagic

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import com.altomedia.altomagic.model.ModulePresetStore
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.ModuleSheet
import com.altomedia.altomagic.ui.OtaSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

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

    /** Tapping a type chip in the popup used to recurse until the stack ran out. */
    @Test
    fun changingAPedalTypeFromItsPopupDoesNotRecurse() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val module = Modules.byId("dist")
        activity.onSettings(module.id)
        val sheet = ShadowDialog.getLatestDialog()
        requireNotNull(sheet) { "the popup did not open" }
        val chips = ArrayList<android.widget.TextView>()
        fun walk(view: android.view.View) {
            if (view is android.widget.TextView && module.types!!.contains(view.text.toString())) {
                chips.add(view)
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(sheet.window!!.decorView)
        assertEquals("every type needs a chip", module.types!!.size, chips.size)
        val target = chips[1]
        target.performClick()
        assertTrue("the popup stays open after a type change", sheet.isShowing)
        assertFalse("the activity must survive the click", activity.isFinishing)
    }

    /** Holding a preset slot stores this pedal's console; tapping it brings the values back. */
    @Test
    fun theConsoleSavesAndLoadsItsOwnPreset() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val module = Modules.byId("delay")
        val preset = Preset.blank()
        preset.setOn(module.id, true)
        preset.setValue(module.id, 0, 640f)
        val applied = HashMap<Int, Float>()
        val view = ModuleSheet.create(activity, module, preset, object : ModuleSheet.Callback {
            override fun onParam(moduleId: String, paramIndex: Int, value: Float) {
                applied[paramIndex] = value
            }

            override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onToggle(moduleId: String, enabled: Boolean) = Unit
        }) {}

        val slotA = findButton(view, "A")
        requireNotNull(slotA) { "slot A is missing from the console" }
        assertTrue("holding a slot must save it", slotA.performLongClick())
        assertEquals(
            640f,
            ModulePresetStore(activity).slot(module.id, 0)!!.values[0],
            0.001f,
        )

        preset.setValue(module.id, 0, 120f)
        applied.clear()
        slotA.performClick()
        assertEquals("the tap restores the stored time", 640f, preset.value(module.id, 0), 0.001f)
        assertEquals("and pushes it to the engine", 640f, applied[0]!!, 0.001f)
        assertFalse("the console stays open", activity.isFinishing)
    }

    @Test
    fun anEmptySlotTapLeavesTheConsoleAlone() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val module = Modules.byId("flanger")
        val preset = Preset.blank()
        preset.setOn(module.id, true)
        preset.setValue(module.id, 0, 0.42f)
        var writes = 0
        val view = ModuleSheet.create(activity, module, preset, object : ModuleSheet.Callback {
            override fun onParam(moduleId: String, paramIndex: Int, value: Float) {
                writes++
            }

            override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onToggle(moduleId: String, enabled: Boolean) = Unit
        }) {}

        findButton(view, "C")!!.performClick()
        assertEquals(0, writes)
        assertEquals(0.42f, preset.value(module.id, 0), 0.001f)
    }

    private fun findButton(root: View, label: String): Button? {
        if (root is Button && root.text.toString() == label) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findButton(root.getChildAt(i), label)?.let { return it }
        }
        return null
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
