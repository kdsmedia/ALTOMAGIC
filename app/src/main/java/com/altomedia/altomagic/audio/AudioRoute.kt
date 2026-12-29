package com.altomedia.altomagic.audio

import android.media.AudioDeviceInfo

/**
 * Names and warnings for the audio devices the engine is talking to.
 *
 * Kept free of Android calls (only the `AudioDeviceInfo` type constants, which are
 * inlined at compile time) so a plain JVM test can pin the wording: the SETING page
 * must say *which* device carries the sound, because a Bluetooth route is the usual
 * reason a guitar answers a second late.
 */
object AudioRoute {

    /** Short Indonesian label for an `AudioDeviceInfo` type. */
    fun kind(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Mikrofon"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset kabel"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphone kabel"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (A2DP)"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (SCO)"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
        AudioDeviceInfo.TYPE_HEARING_AID -> "Alat bantu dengar"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telepon"
        else -> "Perangkat audio"
    }

    /** True for every route that buffers the signal before the speaker hears it. */
    fun isWireless(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_HEARING_AID,
        -> true
        else -> false
    }

    /**
     * One sentence to show under the OUTPUT row, or null when the route is fine.
     * A2DP alone adds 0.2-2 s on most phones, which is exactly the "gitar tertinggal"
     * report; the user has to be told instead of guessing.
     */
    fun warning(type: Int): String? = when {
        !isWireless(type) -> null
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
            "Bluetooth headset (SCO) menahan suara 0,3-2 detik. Pakai headset kabel TRRS."
        else ->
            "Bluetooth menambah 0,2-2 detik. Pilih SPEAKER atau colok headset kabel TRRS."
    }

    /** "Headset kabel · Wired Headset" - the type first, so it reads at a glance. */
    fun describe(type: Int, productName: String?): String {
        val name = productName?.trim().orEmpty()
        val label = kind(type)
        return if (name.isEmpty() || name.equals(label, ignoreCase = true)) label else "$label · $name"
    }
}
