package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.altomedia.altomagic.model.FootDef
import com.altomedia.altomagic.model.FootKind
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.ui.SplashView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActivitySmokeTest {

    @Test
    fun mainActivityStartsInStandby() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertTrue(activity.findViewById<View>(android.R.id.content) != null)
        controller.pause().stop().destroy()
    }

    @Test
    fun splashRenders() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val splash = SplashView(activity)
        splash.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        splash.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        splash.draw(Canvas(bitmap))
        val out = File("/tmp/splash-render.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 10_000)
        controller.pause().stop().destroy()
    }

    @Test
    fun presetTransportStepsAndReleasesOnFxSwitch() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onFoot(FootDef("presetNext", FootKind.PRESET_NEXT, "\u25B6"))
        assertTrue(activity.isPresetActive())
        assertEquals("01-B", activity.currentPresetLabel())

        activity.onFoot(FootDef("presetPrev", FootKind.PRESET_PREV, "\u25C0"))
        assertEquals("01-A", activity.currentPresetLabel())

        // The gate is locked on, so its switch never hands control to the player.
        activity.onFoot(FootDef("fx1", FootKind.FX, "FX 1", moduleId = "gate", index = 0))
        assertTrue(activity.isPresetActive())

        // Touching any other FX switch hands control to the player.
        activity.onFoot(FootDef("fx2", FootKind.FX, "FX 2", moduleId = "comp", index = 1))
        assertFalse(activity.isPresetActive())

        // Loading a preset again re-arms it.
        activity.onFoot(FootDef("presetNext", FootKind.PRESET_NEXT, "\u25B6"))
        assertTrue(activity.isPresetActive())

        // PRESET OFF drops the preset and leaves every FX block dark.
        activity.onFoot(FootDef("presetOff", FootKind.PRESET_OFF, "OFF"))
        assertFalse(activity.isPresetActive())

        controller.pause().stop().destroy()
    }

    @Test
    fun switchingAPedalByHandTurnsThePresetOff() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onNav("presetNext")
        assertTrue(activity.isPresetActive())

        // The console switch is a pedal action like the footswitch: one owner at a time.
        val before = activity.isModuleOn("delay")
        activity.setModuleEnabled("delay", !before)
        assertFalse("a hand-switched pedal must drop the preset", activity.isPresetActive())
        assertEquals(!before, activity.isModuleOn("delay"))

        // Loading a preset takes the board back from the manual switches.
        activity.onNav("presetNext")
        assertTrue(activity.isPresetActive())
        assertEquals(before, activity.isModuleOn("delay"))

        controller.pause().stop().destroy()
    }

    @Test
    fun changingAPedalTypeTurnsThePresetOff() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onNav("presetNext")
        assertTrue(activity.isPresetActive())
        activity.onType("preamp", 1)
        assertFalse("a new pedal model must drop the preset", activity.isPresetActive())

        controller.pause().stop().destroy()
    }

    @Test
    fun ctrlSwitchTurnsThePresetOffAndLightsItsPedal() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onNav("presetNext")
        val before = activity.isModuleOn("delay")

        // CTRL 2 is the delay switch: it must own the pedal in the model, not only in
        // the engine, or the board shows the pedal dark while you can hear it.
        val ctrl2 = FootDef("ctrl2", FootKind.CTRL, "CTRL 2", index = 1)
        activity.onFoot(ctrl2)
        assertFalse(activity.isPresetActive())
        assertTrue(activity.isModuleOn("delay"))

        activity.onFoot(ctrl2)
        assertEquals(before, activity.isModuleOn("delay"))

        controller.pause().stop().destroy()
    }

    /**
     * The panel's two vertical faders own the gain staging now: any level maps straight
     * through, and loading another preset does not drag it back.
     */
    @Test
    fun theVolumeFaderSetsTheAppVolume() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onFader(1, 12f)
        assertEquals(12f, activity.outputVolume(), 0.01f)
        activity.onFader(1, 100f)
        assertEquals(100f, activity.outputVolume(), 0.01f)
        activity.onFader(1, 0f)
        assertEquals(0f, activity.outputVolume(), 0.01f)
        activity.onFader(1, 63.5f)
        assertEquals(63.5f, activity.outputVolume(), 0.01f)

        val level = activity.outputVolume()
        activity.onNav("presetNext")
        assertEquals("a new preset must not move the fader", level, activity.outputVolume(), 0.01f)
    }

    /** The INPUT fader is the same global block, param 0, and it is clamped to 0..24 dB. */
    @Test
    fun theGainFaderSetsTheInputGain() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.onFader(0, 6f)
        assertEquals(6f, activity.inputGainDb(), 0.01f)
        activity.onFader(0, 24f)
        assertEquals(24f, activity.inputGainDb(), 0.01f)
        activity.onFader(0, 40f)
        assertEquals("the gain tops out at the settings' ceiling", 24f, activity.inputGainDb(), 0.01f)
        activity.onFader(0, -5f)
        assertEquals("and never goes below it", 0f, activity.inputGainDb(), 0.01f)

        val gain = activity.inputGainDb()
        activity.onNav("presetNext")
        assertEquals("a new preset must not move the fader", gain, activity.inputGainDb(), 0.01f)
    }

    @Test
    fun presetTransportScrollsTheWholeLibrary() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Ten steps leave the bank: the arrows are a single library, not a slot ring.
        repeat(Modules.SLOTS.size) { activity.onNav("presetNext") }
        assertEquals("02-A", activity.currentPresetLabel())

        activity.onNav("presetPrev")
        assertEquals("01-J", activity.currentPresetLabel())

        // Stepping back from the first preset lands on the last one in the library.
        repeat(Modules.SLOTS.size) { activity.onNav("presetPrev") }
        assertEquals("%02d-J".format(Modules.BANK_COUNT), activity.currentPresetLabel())

        // ... and forward from the last one wraps to the first.
        activity.onNav("presetNext")
        assertEquals("01-A", activity.currentPresetLabel())
        controller.pause().stop().destroy()
    }

    @Test
    fun tunerAndTempoKeysAnswerOnThePanel() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.onNav("tuner")
        activity.onNav("tuner")
        // TEMPO left the panel; tap tempo still answers on the TAP footswitch.
        activity.onFoot(FootDef("tap", FootKind.TAP, "TAP"))
        controller.pause().stop().destroy()
    }

    /**
     * Owner request: the POWER key switches the unit off without leaving the app. The
     * panel must stay on screen (dark) instead of dropping back to the splash view.
     */
    @Test
    fun thePowerKeyTurnsTheUnitOffInPlace() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val panel = findPanel(activity.window.decorView) ?: error("no panel")
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 1920, 1080)
        // The state a running unit is in: panel up, chain live.
        panel.visibility = View.VISIBLE
        panel.powered = true
        activity.onNav("power")
        assertFalse("the unit must switch off", panel.powered)
        assertEquals("the panel must stay on screen", View.VISIBLE, panel.visibility)
        // And the same key brings it back through the normal engine path. The engine
        // cannot open in a JVM test, so only the panel side is asserted here.
        activity.onNav("power")
        assertEquals("the panel must stay on screen", View.VISIBLE, panel.visibility)
        controller.pause().stop().destroy()
    }

    private fun findPanel(v: View): com.altomedia.altomagic.ui.PanelView? {
        if (v is com.altomedia.altomagic.ui.PanelView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findPanel(v.getChildAt(i))?.let { return it }
        return null
    }
}
