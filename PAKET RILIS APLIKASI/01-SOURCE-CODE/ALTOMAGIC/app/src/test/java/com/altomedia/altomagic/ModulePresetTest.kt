package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.ModulePresetStore
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Per-pedal preset bank: a console belongs to its pedal and to nothing else. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModulePresetTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun aStoredConsoleComesBackWithoutTouchingAnotherPedal() {
        val dist = Modules.byId("dist")
        val preset = Preset.blank()
        preset.setValue("dist", 0, 71f)
        preset.setValue("dist", 3, 22f)
        preset.setType("dist", 2)
        preset.setValue("drive", 0, 33f)

        val store = ModulePresetStore(context)
        val saved = store.save("dist", 0, preset)
        assertNotNull("the slot must hold the console", saved)
        assertEquals("the slot letter names it", "A", saved!!.name)
        assertEquals(2, saved.type)

        dist.params.indices.forEach { preset.setValue("dist", it, dist.params[it].default) }
        preset.setType("dist", 0)

        assertTrue(store.load("dist", 0, preset))
        assertEquals(71f, preset.value("dist", 0), 0.001f)
        assertEquals(22f, preset.value("dist", 3), 0.001f)
        assertEquals("the mode comes back with the knobs", 2, preset.type("dist"))
        assertEquals("the drive pedal keeps its own value", 33f, preset.value("drive", 0), 0.001f)
    }

    @Test
    fun theBankSurvivesAFreshStore() {
        val preset = Preset.blank()
        preset.setValue("reverb", 0, 7.5f)
        ModulePresetStore(context).save("reverb", 1, preset)

        val reopened = ModulePresetStore(context)
        val slot = reopened.slot("reverb", 1)
        assertNotNull("the slot must be on disk, not just in memory", slot)
        assertEquals("B", slot!!.name)
        assertEquals(7.5f, slot.values[0], 0.001f)
        assertTrue(reopened.isEmpty("reverb").not())
    }

    @Test
    fun anEmptySlotLoadsNothing() {
        val preset = Preset.blank()
        preset.setValue("chorus", 0, 3.4f)
        val store = ModulePresetStore(context)
        assertFalse(store.load("chorus", 2, preset))
        assertEquals(3.4f, preset.value("chorus", 0), 0.001f)
        assertNull(store.slot("chorus", 2))
    }

    @Test
    fun clearAllDropsEveryPedalConsole() {
        val preset = Preset.blank()
        val store = ModulePresetStore(context)
        store.save("dist", 0, preset)
        store.save("dist", 3, preset)
        store.save("phaser", 1, preset)

        assertEquals("three slots held a console", 3, ModulePresetStore(context).clearAll())

        val emptied = ModulePresetStore(context)
        Modules.PEDALS.map { it.id }.forEach { id ->
            assertTrue("$id keeps no console", emptied.isEmpty(id))
        }
    }
}
