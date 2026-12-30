package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.audio.AudioSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioSettingsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun fresh(): AudioSettings {
        val prefs = context.getSharedPreferences("test.audio", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return AudioSettings(prefs)
    }

    @Test
    fun defaultsMatchTheSettingPage() {
        val settings = fresh()
        assertEquals(0f, settings.inputGainDb, 0.01f)
        assertEquals(72f, settings.outputVolume, 0.01f)
        assertEquals(AudioSettings.HumMode.AUTO, settings.humMode)
        assertEquals(100f, settings.notchDepth, 0.01f)
        assertTrue(settings.rumbleFilter)
        assertTrue(settings.outputLimiter)
        assertEquals(AudioSettings.Route.AUTO, settings.inputRoute)
        assertEquals(AudioSettings.Route.AUTO, settings.outputRoute)
        // LOW is the shipped buffer: AMAN doubles the device burst, and the owner hears
        // that burst as a guitar that answers late.
        assertEquals(AudioSettings.Buffer.LOW, settings.buffer)
        assertEquals(0, settings.sampleRate)
    }

    @Test
    fun valuesSurviveARoundTripAndClamp() {
        val settings = fresh()
        settings.inputGainDb = 99f
        settings.outputVolume = -5f
        settings.notchDepth = 140f
        settings.humMode = AudioSettings.HumMode.HZ60
        settings.rumbleFilter = false
        settings.outputLimiter = false
        settings.inputRoute = AudioSettings.Route.HEADSET
        settings.outputRoute = AudioSettings.Route.HEADSET
        settings.sampleRate = 44100
        settings.buffer = AudioSettings.Buffer.LOW

        val reloaded = AudioSettings(context.getSharedPreferences("test.audio", Context.MODE_PRIVATE))
        assertEquals(AudioSettings.MAX_GAIN, reloaded.inputGainDb, 0.01f)
        assertEquals(0f, reloaded.outputVolume, 0.01f)
        assertEquals(100f, reloaded.notchDepth, 0.01f)
        assertEquals(AudioSettings.HumMode.HZ60, reloaded.humMode)
        assertFalse(reloaded.rumbleFilter)
        assertFalse(reloaded.outputLimiter)
        assertEquals(AudioSettings.Route.HEADSET, reloaded.inputRoute)
        assertEquals(AudioSettings.Route.HEADSET, reloaded.outputRoute)
        assertEquals(44100, reloaded.sampleRate)
        assertEquals(AudioSettings.Buffer.LOW, reloaded.buffer)
    }

    @Test
    fun aStoredSpeakerOrMicPreferenceFallsBackToAuto() {
        // Builds before 1.5.50 stored SPEAKER and MIC_HP; both routes are gone, and the
        // value must read back as AUTO instead of crashing the settings page.
        val prefs = context.getSharedPreferences("test.audio", Context.MODE_PRIVATE)
        prefs.edit().putString("inRoute", "MIC_HP").putString("outRoute", "SPEAKER").commit()
        val settings = AudioSettings(prefs)
        assertEquals(AudioSettings.Route.AUTO, settings.inputRoute)
        assertEquals(AudioSettings.Route.AUTO, settings.outputRoute)
    }

    @Test
    fun humModeDrivesTheNotchFrequency() {
        val settings = fresh()
        settings.humMode = AudioSettings.HumMode.OFF
        assertFalse(settings.humEnabled())
        settings.humMode = AudioSettings.HumMode.HZ50
        assertTrue(settings.humEnabled())
        assertEquals(50f, settings.resolvedHumHz(), 0.01f)
        settings.humMode = AudioSettings.HumMode.HZ60
        assertEquals(60f, settings.resolvedHumHz(), 0.01f)
        settings.humMode = AudioSettings.HumMode.AUTO
        assertTrue(settings.resolvedHumHz() in listOf(50f, 60f))
    }

    @Test
    fun bufferPreferenceScalesTheDeviceDefault() {
        val settings = fresh()
        settings.buffer = AudioSettings.Buffer.AUTO
        assertEquals(192, settings.bufferFrames(192))
        settings.buffer = AudioSettings.Buffer.LOW
        assertEquals(96, settings.bufferFrames(192))
        assertEquals(64, settings.bufferFrames(64))
        settings.buffer = AudioSettings.Buffer.SAFE
        assertEquals(384, settings.bufferFrames(192))
        assertEquals(1024, settings.bufferFrames(1024))
    }
}
