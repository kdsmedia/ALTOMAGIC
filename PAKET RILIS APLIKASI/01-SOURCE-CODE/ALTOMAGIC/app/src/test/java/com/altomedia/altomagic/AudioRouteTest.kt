package com.altomedia.altomagic

import android.media.AudioDeviceInfo
import com.altomedia.altomagic.audio.AudioRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SETING page has to say which device carries the sound and warn when it is a
 * Bluetooth route: A2DP adds 0.2-2 s, which is the "gitar tertinggal" report.
 */
class AudioRouteTest {

    @Test
    fun awiredRouteIsNamedAndCarriesNoWarning() {
        assertEquals("Speaker", AudioRoute.kind(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals("Headset kabel", AudioRoute.kind(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertEquals("USB audio", AudioRoute.kind(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertNull(AudioRoute.warning(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertNull(AudioRoute.warning(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertNull(AudioRoute.warning(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertFalse(AudioRoute.isWireless(AudioDeviceInfo.TYPE_WIRED_HEADSET))
    }

    @Test
    fun everyBluetoothRouteIsCalledOutWithItsDelay() {
        for (type in listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )) {
            assertTrue("type $type must count as wireless", AudioRoute.isWireless(type))
            val message = AudioRoute.warning(type)
            assertNotNull("type $type must warn", message)
            assertTrue("warning must name the delay", message!!.contains("detik"))
        }
        assertTrue(AudioRoute.kind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).contains("Bluetooth"))
    }

    @Test
    fun theBuiltInSpeakerAndMicrophoneAreNeverChosen() {
        // A bare phone offers exactly these two endpoints; the unit must refuse both.
        val outputs = listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
        val inputs = listOf(AudioDeviceInfo.TYPE_BUILTIN_MIC)
        assertNull(AudioRoute.pickOutput(outputs))
        assertNull(AudioRoute.pickInput(inputs))
        assertTrue(AudioRoute.isBuiltIn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(AudioRoute.isBuiltIn(AudioDeviceInfo.TYPE_BUILTIN_MIC))
        assertFalse(AudioRoute.isBuiltIn(AudioDeviceInfo.TYPE_WIRED_HEADSET))
    }

    @Test
    fun theJackWinsOverEveryOtherEndpoint() {
        val outputs = listOf(
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
        )
        assertEquals(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioRoute.pickOutput(outputs))
        // Plain headphones carry no microphone, so capture stays off until a 4-pole
        // headset is plugged; the built-in mic is not a fallback.
        val headphoneOnly = listOf(AudioDeviceInfo.TYPE_BUILTIN_MIC, AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        assertNull(AudioRoute.pickInput(headphoneOnly))
        assertEquals(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioRoute.pickInput(listOf(AudioDeviceInfo.TYPE_BUILTIN_MIC, AudioDeviceInfo.TYPE_WIRED_HEADSET)),
        )
        // A USB adapter still works when the phone's jack is dead.
        assertEquals(AudioDeviceInfo.TYPE_USB_HEADSET, AudioRoute.pickOutput(listOf(AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertEquals(AudioDeviceInfo.TYPE_USB_HEADSET, AudioRoute.pickInput(listOf(AudioDeviceInfo.TYPE_USB_HEADSET)))
    }

    @Test
    fun theLabelLeadsWithTheDeviceType() {
        assertEquals("Bluetooth (A2DP) · JBL Flip 5",
            AudioRoute.describe(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL Flip 5"))
        assertEquals("Speaker", AudioRoute.describe(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, " "))
        assertEquals("Speaker", AudioRoute.describe(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Speaker"))
    }
}
