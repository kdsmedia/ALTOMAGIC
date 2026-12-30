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

    /**
     * The jack, in the order the engine tries it: the 4-pole headset first, then plain
     * headphones for output, then a USB audio adapter. The phone's own speaker and
     * microphone are deliberately absent - the owner wants the unit to be silent and
     * deaf unless the guitar is plugged into the headset path.
     */
    private val WIRED_OUT = listOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    )
    private val USB_OUT = listOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
    )
    private val WIRED_IN = listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET)
    private val USB_IN = listOf(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)

    /** Output type to open, or null when nothing but the built-in speaker is present. */
    fun pickOutput(types: List<Int>): Int? =
        WIRED_OUT.firstOrNull { it in types } ?: USB_OUT.firstOrNull { it in types }

    /** Capture type to open, or null when nothing but the built-in microphone is present. */
    fun pickInput(types: List<Int>): Int? =
        WIRED_IN.firstOrNull { it in types } ?: USB_IN.firstOrNull { it in types }

    /** True for the two endpoints the app refuses to use. */
    fun isBuiltIn(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type == AudioDeviceInfo.TYPE_BUILTIN_MIC ||
            type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE

    /** The routing policy the SETING page prints, because it is not a choice any more. */
    const val POLICY_INPUT = "Headset TRRS (mikrofon ponsel dimatikan)"
    const val POLICY_OUTPUT = "Headset (speaker ponsel dimatikan)"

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
            "Bluetooth menambah 0,2-2 detik. Colok headset kabel TRRS; speaker ponsel dimatikan."
    }

    /** "Headset kabel · Wired Headset" - the type first, so it reads at a glance. */
    fun describe(type: Int, productName: String?): String {
        val name = productName?.trim().orEmpty()
        val label = kind(type)
        return if (name.isEmpty() || name.equals(label, ignoreCase = true)) label else "$label · $name"
    }
}
