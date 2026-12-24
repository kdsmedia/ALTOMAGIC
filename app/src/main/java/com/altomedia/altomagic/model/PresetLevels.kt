package com.altomedia.altomagic.model

/**
 * Measured output level of every shipped preset, in dB.
 *
 * The recipes are written for tone, not for level: measured through the native chain
 * (`tools/presetcheck.cpp`), the library arrived anywhere between -29 and -4 dBFS RMS,
 * so changing preset jumped up to 25 dB and the loud families sat on the limiter.
 * These numbers were measured once and are applied as a master trim when the preset
 * loads, which puts the whole library inside a 4 dB window with peaks under -2 dBFS.
 *
 * Regenerate with:
 *   tools/presetcheck /tmp/altomagic-presets.json --csv   (dump via PresetDumpTest)
 */
object PresetLevels {

    /** bank 01..20 x slot A..J, in [CuratedPresets.build] order. */
    private val TRIM_DB = floatArrayOf(
          8.9f,   8.8f,   8.6f,   8.4f,   8.3f,   8.2f,   8.1f,   8.0f,   7.6f,   6.3f,
         -7.3f,  -8.0f,  -7.9f,  -7.4f,  -8.0f,  -7.9f,  -7.5f,  -8.0f,  -7.9f,  -7.5f,
         -9.7f,  -9.7f,  -9.7f,  -9.8f,  -9.7f,  -9.7f,  -9.8f,  -9.8f,  -9.8f,  -9.8f,
         -8.8f,  -9.1f,  -9.2f,  -8.8f,  -9.1f,  -9.2f,  -8.8f,  -9.1f,  -9.2f,  -8.8f,
         -5.2f,  -5.1f,  -5.2f,  -5.2f,  -5.1f,  -5.2f,  -5.2f,  -5.1f,  -5.2f,  -5.2f,
         12.0f,  12.1f,  12.2f,  12.4f,  12.5f,  12.6f,  12.7f,  12.8f,  12.9f,  13.0f,
         14.1f,  13.2f,  13.5f,  15.0f,  15.0f,  12.8f,  14.8f,  13.1f,  13.9f,  11.6f,
          0.1f,  -0.7f,  -1.2f,   0.1f,  -0.7f,  -1.2f,   0.1f,  -0.7f,  -1.2f,   0.1f,
         -4.8f,  -5.7f,  -4.9f,  -4.8f,  -5.7f,  -4.9f,  -4.8f,  -5.7f,  -4.9f,  -4.8f,
          4.3f,  10.3f,  -0.9f,   6.1f,   7.0f,  -0.6f,   2.2f,   6.8f,  -2.2f,   3.9f,
          8.9f,   8.8f,   8.6f,   8.4f,   8.3f,   8.2f,   8.1f,   8.0f,   7.6f,   6.3f,
         -7.3f,  -8.0f,  -7.9f,  -7.4f,  -8.0f,  -7.9f,  -7.5f,  -8.0f,  -7.9f,  -7.5f,
         -9.7f,  -9.7f,  -9.7f,  -9.8f,  -9.7f,  -9.7f,  -9.8f,  -9.8f,  -9.8f,  -9.8f,
         -8.8f,  -9.1f,  -9.2f,  -8.8f,  -9.1f,  -9.2f,  -8.8f,  -9.1f,  -9.2f,  -8.8f,
         -5.2f,  -5.1f,  -5.2f,  -5.2f,  -5.1f,  -5.2f,  -5.2f,  -5.1f,  -5.2f,  -5.2f,
         12.0f,  12.1f,  12.2f,  12.4f,  12.5f,  12.6f,  12.7f,  12.8f,  12.9f,  13.0f,
         14.1f,  13.2f,  13.5f,  15.0f,  15.0f,  12.8f,  14.8f,  13.1f,  13.9f,  11.6f,
          0.1f,  -0.7f,  -1.2f,   0.1f,  -0.7f,  -1.2f,   0.1f,  -0.7f,  -1.2f,   0.1f,
         -4.8f,  -5.7f,  -4.9f,  -4.8f,  -5.7f,  -4.9f,  -4.8f,  -5.7f,  -4.9f,  -4.8f,
          4.3f,  10.3f,  -0.9f,   6.1f,   7.0f,  -0.6f,   2.2f,   6.8f,  -2.2f,   3.9f
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
