package com.altomedia.altomagic.model

/**
 * Measured output level of every shipped preset, in dB.
 *
 * The recipes are written for tone, not for level: measured through the native chain
 * (`tools/presetcheck.cpp`) the library arrived anywhere from -22 to -8 dBFS RMS, so
 * changing preset jumped by more than 10 dB. Each entry is applied as a master trim
 * when the preset loads and is measured against **two** rules:
 *
 *  - RMS sits at -16 dBFS, and
 *  - the note peak stays under -3 dBFS, a full 2 dB below the soft limiter's knee.
 *
 * The peak rule is the one that keeps the sound clean: the library used to peak at
 * 0.919, i.e. every patch rode the limiter, which is exactly the "kretek" a player
 * hears on a plucked note. With both rules the median patch peaks around 0.5.
 *
 * Regenerate with:
 *   tools/presetcheck /tmp/altomagic-presets.json   (dump via PresetDumpTest)
 */
object PresetLevels {

    /** bank 01..02 x slot A..J, in [CuratedPresets.build] order. TARGET_DB = -16. */
    private val TRIM_DB = floatArrayOf(
         -2.6f,  -0.5f,  -2.6f,  -4.0f,
         -3.8f,  -1.9f,  -5.9f,  -6.0f,
         -6.0f,  -6.0f,   1.6f,  -2.1f,
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
