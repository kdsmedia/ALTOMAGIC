package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.audio.AudioSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The noise controls are stored, clamped and pushed to the engine. A value outside the
 * ranges the DSP understands would silently mean "OFF" or the wrong depth.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoiseModeSettingsTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theFactorySettingsAreNormalAndLow() {
        val settings = AudioSettings.from(ctx)
        assertEquals(2, settings.noiseMode)
        assertEquals(1, settings.windMode)
    }

    @Test
    fun bothModesClampToTheirRanges() {
        val settings = AudioSettings.from(ctx)
        settings.noiseMode = 9
        assertEquals(3, settings.noiseMode)
        settings.noiseMode = -4
        assertEquals(0, settings.noiseMode)
        settings.windMode = 7
        assertEquals(2, settings.windMode)
        settings.windMode = -1
        assertEquals(0, settings.windMode)
    }

    @Test
    fun theModesSurviveARestart() {
        AudioSettings.from(ctx).apply {
            noiseMode = 3
            windMode = 0
        }
        val reopened = AudioSettings.from(ctx)
        assertEquals(3, reopened.noiseMode)
        assertEquals(0, reopened.windMode)
    }
}
