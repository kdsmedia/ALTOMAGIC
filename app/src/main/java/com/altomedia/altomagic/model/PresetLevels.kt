package com.altomedia.altomagic.model

/**
 * Measured output level of every shipped preset, in dB.
 *
 * The recipes are written for tone, not for level: measured through the native chain
 * (`tools/presetcheck.cpp`) the library arrived anywhere from -21 to -6 dBFS RMS, so
 * changing preset jumped by more than 10 dB. Each entry is applied as a master trim
 * when the preset loads and is measured against **two** rules:
 *
 *  - RMS sits at -16 dBFS, and
 *  - the note peak stays under -3 dBFS, a full 2 dB below the soft limiter's knee.
 *
 * The peak rule is the one that keeps the sound clean: the library used to peak at
 * 0.919, i.e. every patch rode the limiter, which is exactly the "kretek" a player
 * hears on a plucked note. With both rules the library peaks at 0.368 .. 0.615.
 *
 * A trim may be larger than the +-6 dB the recipes are written around when a patch
 * drives a pedal into the preamp: the AP-5 compresses instead of clipping, so the
 * TEXAS family arrives about 10 dB hot and has to be pulled down. The engine clamps
 * the value to -24 .. +12 dB, and pulling a patch down can never push it into the
 * limiter, so a wide negative trim is safe.
 *
 * Regenerate with:
 *   tools/presetcheck /tmp/altomagic-presets.json   (dump via PresetDumpTest)
 */
object PresetLevels {

    /** 13 patches: 01-A .. 02-C, in [CuratedPresets.build] order. TARGET_DB = -16. */
    private val TRIM_DB = floatArrayOf(
           7.7f,  -2.2f,  -0.0f,  -1.3f,
          5.1f,   4.3f,   4.8f, -10.1f,
         -9.4f,  -9.4f,  -9.9f,   3.8f,
         -0.5f,
    )

    fun trimDb(index: Int): Float = TRIM_DB.getOrElse(index) { 0f }

    fun trimDb(bank: Int, slot: Int): Float = trimDb((bank - 1) * 10 + slot)
}
