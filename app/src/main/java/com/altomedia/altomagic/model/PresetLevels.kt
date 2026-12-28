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

    /** bank 01..20 x slot A..J, in [CuratedPresets.build] order. TARGET_DB = -16. */
    private val TRIM_DB = floatArrayOf(
         -2.1f,  -2.4f,  -2.8f,  -3.2f,  -3.6f,  -3.9f,  -4.5f,  -4.3f,  -4.2f,  -5.3f,
          0.5f,  -7.1f,  -7.7f,  -0.2f,  -7.6f,  -7.9f,  -0.9f,  -8.0f,  -8.0f,  -1.6f,
         -7.0f,  -7.1f,  -7.2f,  -7.3f,  -7.4f,  -7.5f,  -7.7f,  -7.8f,  -7.8f,  -8.0f,
         -5.9f, -10.0f, -12.0f,  -6.2f, -10.1f, -12.1f,  -6.4f, -10.2f, -12.1f,  -6.6f,
        -13.0f, -13.0f, -13.1f, -13.1f, -13.0f, -13.1f, -13.1f, -13.1f, -13.2f, -13.2f,
          0.5f,   0.6f,   0.6f,   0.6f,   0.7f,   0.7f,   0.7f,   0.8f,   0.8f,   0.8f,
         -8.1f,  -9.3f,  -8.2f,  -8.2f,  -6.2f,  -9.6f,  -8.0f,  -9.5f,  -7.4f, -11.3f,
         -8.7f, -11.2f, -12.7f,  -8.7f, -11.2f, -12.7f,  -8.7f, -11.2f, -12.7f,  -8.7f,
         -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,
          4.7f,  11.3f,  -3.8f,   5.9f,  10.0f,  -4.0f,   4.1f,   7.9f,  -6.1f,   3.3f,
         -2.1f,  -2.4f,  -2.8f,  -3.2f,  -3.6f,  -3.9f,  -4.5f,  -4.3f,  -4.2f,  -5.3f,
          0.5f,  -7.1f,  -7.7f,  -0.2f,  -7.6f,  -7.9f,  -0.9f,  -8.0f,  -8.0f,  -1.6f,
         -7.0f,  -7.1f,  -7.2f,  -7.3f,  -7.4f,  -7.5f,  -7.7f,  -7.8f,  -7.8f,  -8.0f,
         -5.9f, -10.0f, -12.0f,  -6.2f, -10.1f, -12.1f,  -6.4f, -10.2f, -12.1f,  -6.6f,
        -13.0f, -13.0f, -13.1f, -13.1f, -13.0f, -13.1f, -13.1f, -13.1f, -13.2f, -13.2f,
          0.5f,   0.6f,   0.6f,   0.6f,   0.7f,   0.7f,   0.7f,   0.8f,   0.8f,   0.8f,
         -8.1f,  -9.3f,  -8.2f,  -8.2f,  -6.2f,  -9.6f,  -8.0f,  -9.5f,  -7.4f, -11.3f,
         -8.7f, -11.2f, -12.7f,  -8.7f, -11.2f, -12.7f,  -8.7f, -11.2f, -12.7f,  -8.7f,
         -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,
          4.7f,  11.3f,  -3.8f,   5.9f,  10.0f,  -4.0f,   4.1f,   7.9f,  -6.1f,   3.3f,
    
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
