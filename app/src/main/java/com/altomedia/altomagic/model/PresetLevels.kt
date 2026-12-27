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
         -1.6f,  -1.8f,  -2.2f,  -2.5f,  -2.9f,  -3.2f,  -3.7f,  -3.6f,  -3.5f,  -4.5f,
          0.5f,  -7.1f,  -7.7f,  -0.2f,  -7.6f,  -7.9f,  -0.9f,  -8.0f,  -8.0f,  -1.6f,
         -7.0f,  -7.1f,  -7.2f,  -7.3f,  -7.4f,  -7.5f,  -7.7f,  -7.8f,  -7.8f,  -8.0f,
         -5.9f, -12.0f, -18.0f,  -6.2f, -12.3f, -18.3f,  -6.4f, -12.6f, -18.3f,  -6.6f,
        -20.7f, -20.7f, -21.0f, -21.0f, -20.9f, -21.2f, -21.2f, -21.0f, -21.3f, -21.3f,
          0.5f,   0.6f,   0.6f,   0.6f,   0.7f,   0.7f,   0.7f,   0.8f,   0.8f,   0.8f,
         -7.2f,  -8.7f,  -7.3f,  -7.5f,  -5.6f,  -8.9f,  -7.0f,  -8.8f,  -6.7f, -13.0f,
         -7.8f, -13.2f, -17.7f,  -7.8f, -13.2f, -17.7f,  -7.8f, -13.2f, -17.7f,  -7.8f,
         -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,
          2.7f,  12.0f,  -8.5f,   6.2f,   7.6f,  -5.7f,   2.0f,   8.9f, -12.5f,   3.7f,
         -1.6f,  -1.8f,  -2.2f,  -2.5f,  -2.9f,  -3.2f,  -3.7f,  -3.6f,  -3.5f,  -4.5f,
          0.5f,  -7.1f,  -7.7f,  -0.2f,  -7.6f,  -7.9f,  -0.9f,  -8.0f,  -8.0f,  -1.6f,
         -7.0f,  -7.1f,  -7.2f,  -7.3f,  -7.4f,  -7.5f,  -7.7f,  -7.8f,  -7.8f,  -8.0f,
         -5.9f, -12.0f, -18.0f,  -6.2f, -12.3f, -18.3f,  -6.4f, -12.6f, -18.3f,  -6.6f,
        -20.7f, -20.7f, -21.0f, -21.0f, -20.9f, -21.2f, -21.2f, -21.0f, -21.3f, -21.3f,
          0.5f,   0.6f,   0.6f,   0.6f,   0.7f,   0.7f,   0.7f,   0.8f,   0.8f,   0.8f,
         -7.2f,  -8.7f,  -7.3f,  -7.5f,  -5.6f,  -8.9f,  -7.0f,  -8.8f,  -6.7f, -13.0f,
         -7.8f, -13.2f, -17.7f,  -7.8f, -13.2f, -17.7f,  -7.8f, -13.2f, -17.7f,  -7.8f,
         -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,  -1.5f,  -2.3f,  -2.2f,
          2.7f,  12.0f,  -8.5f,   6.2f,   7.6f,  -5.7f,   2.0f,   8.9f, -12.5f,   3.7f,
    
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
