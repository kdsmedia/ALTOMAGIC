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
    fun theLabelLeadsWithTheDeviceType() {
        assertEquals("Bluetooth (A2DP) · JBL Flip 5",
            AudioRoute.describe(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL Flip 5"))
        assertEquals("Speaker", AudioRoute.describe(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, " "))
        assertEquals("Speaker", AudioRoute.describe(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Speaker"))
    }
}
