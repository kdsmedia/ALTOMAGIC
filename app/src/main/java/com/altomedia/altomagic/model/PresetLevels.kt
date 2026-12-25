package com.altomedia.altomagic.model

/**
 * Measured output level of every shipped preset, in dB.
 *
 * The recipes are written for tone, not for level, and the 20-pedal board changed them
 * all: measured through the native chain (`tools/presetcheck.cpp`) the library arrived
 * between -19.7 and -6.9 dBFS RMS, so changing preset jumped by more than 12 dB. These
 * numbers are applied as a master trim when the preset loads and bring the whole library
 * into a **2.0 dB window** (-14.5 .. -12.5 dBFS RMS) with peaks below the limiter
 * ceiling. The 1.5.2 speaker model and two-stage preamp moved every patch, so the whole
 * table was measured again. Every value stays inside the -6 .. +6 dB the engine allows, so the
 * trim can never push a patch into the limiter hard enough to crackle.
 *
 * Regenerate with:
 *   tools/presetcheck /tmp/altomagic-presets.json --csv   (dump via PresetDumpTest)
 */
object PresetLevels {

    /** bank 01..20 x slot A..J, in [CuratedPresets.build] order. */
    private val TRIM_DB = floatArrayOf(
          6.0f,   6.0f,   5.9f,   5.6f,   5.3f,   5.0f,   4.7f,   4.9f,   4.8f,   4.0f,
          6.0f,  -1.1f,  -1.7f,   5.9f,  -1.5f,  -1.8f,   5.2f,  -1.9f,  -2.0f,   4.5f,
         -1.1f,  -1.2f,  -1.3f,  -1.5f,  -1.6f,  -1.7f,  -1.8f,  -1.9f,  -2.0f,  -2.1f,
          0.1f,  -4.0f,  -6.0f,  -0.1f,  -4.1f,  -6.0f,  -0.3f,  -4.2f,  -6.0f,  -0.6f,
         -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,
          6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,
          2.3f,   0.7f,   2.3f,   2.0f,   3.5f,   0.5f,   2.5f,   0.6f,   2.7f,  -1.1f,
         -2.7f,  -5.2f,  -6.0f,  -2.7f,  -5.2f,  -6.0f,  -2.7f,  -5.2f,  -6.0f,  -2.7f,
          3.7f,   5.2f,   3.9f,   3.7f,   5.2f,   3.9f,   3.7f,   5.2f,   3.9f,   3.7f,
          2.6f,   6.0f,  -3.1f,   1.3f,   5.8f,  -4.8f,   1.7f,   3.0f,  -4.9f,  -0.2f,
          6.0f,   6.0f,   5.9f,   5.6f,   5.3f,   5.0f,   4.7f,   4.9f,   4.8f,   4.0f,
          6.0f,  -1.1f,  -1.7f,   5.9f,  -1.5f,  -1.8f,   5.2f,  -1.9f,  -2.0f,   4.5f,
         -1.1f,  -1.2f,  -1.3f,  -1.5f,  -1.6f,  -1.7f,  -1.8f,  -1.9f,  -2.0f,  -2.1f,
          0.1f,  -4.0f,  -6.0f,  -0.1f,  -4.1f,  -6.0f,  -0.3f,  -4.2f,  -6.0f,  -0.6f,
         -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,  -6.0f,
          6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,   6.0f,
          2.3f,   0.7f,   2.3f,   2.0f,   3.5f,   0.5f,   2.5f,   0.6f,   2.7f,  -1.1f,
         -2.7f,  -5.2f,  -6.0f,  -2.7f,  -5.2f,  -6.0f,  -2.7f,  -5.2f,  -6.0f,  -2.7f,
          3.7f,   5.2f,   3.9f,   3.7f,   5.2f,   3.9f,   3.7f,   5.2f,   3.9f,   3.7f,
          2.6f,   6.0f,  -3.1f,   1.3f,   5.8f,  -4.8f,   1.7f,   3.0f,  -4.9f,  -0.2f
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
