package com.altomedia.altomagic.model

/**
 * The shipped library: **200 presets, 20 themed banks of 10 slots** (01-A .. 20-J).
 *
 * The ten chain recipes come from the ALTOMAGIC audit: each bank family (clean,
 * blues, rock, metal, lead, funk, modulation, shoegaze, bass/acoustic, experimental)
 * is repeated twice over the 20 banks so every theme has its own name and tempo
 * while the signal path stays musically proven.
 *
 * Values are written as 0..1 travel and converted with [ParamDef.fromNorm], so the
 * presets follow the knob ranges in [Modules] instead of duplicating them. Nothing
 * here can exceed a knob's travel, which is what keeps a preset from slamming the
 * limiter or a feedback loop.
 */
object CuratedPresets {

    data class Theme(val name: String, val genre: String)

    val THEMES: List<Theme> = listOf(
        Theme("CLEAN", "Clean"),
        Theme("BLUES", "Blues"),
        Theme("ROCK", "Rock"),
        Theme("METAL", "Metal"),
        Theme("LEAD", "Lead"),
        Theme("FUNK", "Funk"),
        Theme("MODULATION", "Modulation"),
        Theme("SHOEGAZE", "Shoegaze"),
        Theme("BASS/ACOUSTIC", "Bass/Acoustic"),
        Theme("EXPERIMENTAL", "Experimental"),
        Theme("AMBIENT", "Ambient"),
        Theme("COUNTRY", "Country"),
        Theme("JAZZ", "Jazz"),
        Theme("PUNK", "Punk"),
        Theme("HARD ROCK", "Hard Rock"),
        Theme("DJENT", "Djent"),
        Theme("POST ROCK", "Post Rock"),
        Theme("WORSHIP", "Worship"),
        Theme("STUDIO", "Studio"),
        Theme("SPECIAL FX", "Special FX"),
    )

    /** Ten descriptors, one per slot, so the name reads like a patch and not a grid. */
    private val SLOT_NAMES = listOf(
        "SPARKLE", "GLASS", "WIDE", "SOFT", "AIR",
        "SILK", "PUNCH", "HAZE", "DEEP", "TAIL",
    )

    /** 20 banks x 10 slots. */
    fun build(): List<Preset> = buildList {
        THEMES.forEachIndexed { bankIndex, theme ->
            Modules.SLOTS.indices.forEach { slotIndex ->
                add(preset(bankIndex + 1, slotIndex, theme))
            }
        }
    }

    fun preset(bank: Int, slot: Int, theme: Theme): Preset {
        val preset = Preset(
            bank = bank,
            slot = slot,
            name = "${theme.name} · ${SLOT_NAMES[slot % SLOT_NAMES.size]}",
            genre = theme.genre,
            tags = listOf(theme.genre.lowercase(), "bank ${"%02d".format(bank)}"),
            tempo = 70f + ((bank - 1) * 13 + slot * 9) % 120,
            curated = true,
            trimDb = PresetLevels.trimDb(bank, slot),
        )
        Modules.ALL.forEach { module ->
            preset.values[module.id] = FloatArray(module.params.size) { module.params[it].default }
            preset.on[module.id] = false
            preset.types[module.id] = 0
        }
        // The gate is always listening; the rest of the board comes from the recipe.
        Voice(preset).apply {
            set("gate", "threshold" to 0.30f, "decay" to 0.45f, "sens" to 0.55f)
            when ((bank - 1) % 10) {
                0 -> clean(slot)
                1 -> blues(slot)
                2 -> rock(slot)
                3 -> metal(slot)
                4 -> lead(slot)
                5 -> funk(slot)
                6 -> modulation(slot)
                7 -> shoegaze(slot)
                8 -> bassAcoustic(slot)
                else -> experimental(slot)
            }
        }
        preset.scenes.clear()
        repeat(4) { scene ->
            preset.scenes.add(BooleanArray(Modules.ALL.size) { i ->
                val module = Modules.ALL[i]
                module.alwaysOn || preset.isOn(module.id)
            })
        }
        return preset
    }

    /** Writes knobs by name, in 0..1 travel, and switches the block on. */
    private class Voice(private val preset: Preset) {
        fun set(moduleId: String, vararg values: Pair<String, Float>) {
            val module = Modules.byId(moduleId)
            values.forEach { (paramId, norm) ->
                val index = module.params.indexOfFirst { it.id == paramId }
                require(index >= 0) { "$moduleId has no knob $paramId" }
                preset.setValue(moduleId, index, module.params[index].fromNorm(norm))
            }
            preset.setOn(moduleId, true)
        }

        fun type(moduleId: String, index: Int) = preset.setType(moduleId, index)
    }

    // ------------------------------------------------------------- recipes
    // Each recipe is the audit's chain for that bank family, with the slot index
    // nudging a couple of knobs so the ten presets in a bank are not identical.

    private fun Voice.limiter(mode: Int, threshold: Float, ceiling: Float, release: Float, gain: Float) {
        set(
            "limiter",
            "threshold" to threshold, "ceiling" to ceiling,
            "release" to release, "gain" to gain,
        )
        type("limiter", mode)
    }

    private fun Voice.cabIr(mode: Int, lowCut: Float, highCut: Float, level: Float) {
        set("ir", "lowcut" to lowCut, "highcut" to highCut, "level" to level, "mix" to 1f)
        type("ir", mode)
    }

    private fun Voice.clean(slot: Int) {
        val drift = slot * 0.03f
        set(
            "comp", "threshold" to 0.35f, "ratio" to 0.45f, "attack" to 0.25f,
            "release" to 0.50f, "level" to 0.68f,
        )
        set("chorus", "rate" to 0.25f + drift, "depth" to 0.45f, "mix" to 0.35f)
        set("reverb", "decay" to 0.45f + drift, "tone" to 0.45f, "mix" to 0.32f)
        cabIr(0, 0.0f, 0.78f, 0.75f)
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.blues(slot: Int) {
        val drift = slot * 0.02f
        set(
            "drive", "gain" to 0.48f + drift, "bass" to 0.54f, "middle" to 0.64f,
            "treble" to 0.60f, "presence" to 0.52f, "volume" to 0.72f,
        )
        type("drive", slot % 3)
        set("spring", "dwell" to 0.45f, "tone" to 0.55f, "mix" to 0.28f, "splash" to 0.30f)
        type("spring", slot % 3)
        cabIr(1, 0.0f, 0.70f, 0.75f)
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.rock(slot: Int) {
        val drift = slot * 0.02f
        set("gate", "threshold" to 0.28f, "decay" to 0.50f, "sens" to 0.58f)
        set(
            "drive", "gain" to 0.62f + drift, "bass" to 0.52f, "middle" to 0.62f,
            "treble" to 0.64f, "presence" to 0.58f, "volume" to 0.72f,
        )
        type("drive", 1)
        set(
            "tapeecho", "time" to 0.38f, "flutter" to 0.22f,
            "feedback" to 0.34f, "mix" to 0.26f,
        )
        type("tapeecho", slot % 3)
        cabIr(2, 0.0f, 0.68f, 0.76f)
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.metal(slot: Int) {
        val drift = slot * 0.015f
        set("gate", "threshold" to 0.46f, "decay" to 0.40f, "sens" to 0.70f)
        set(
            "dist", "gain" to 0.74f + drift, "tone" to 0.62f,
            "bite" to 0.68f, "level" to 0.70f,
        )
        type("dist", slot % 3)
        set(
            "eq7", "b63" to 0.62f, "b160" to 0.54f, "b400" to 0.38f, "b1k" to 0.46f,
            "b25k" to 0.58f, "b63k" to 0.66f, "b12k" to 0.55f,
        )
        cabIr(2, 0.0f, 0.64f, 0.76f)
        limiter(2, 0.88f, 0.90f, 0.40f, 0.10f)
    }

    private fun Voice.lead(slot: Int) {
        val drift = slot * 0.015f
        set("gate", "threshold" to 0.35f, "decay" to 0.50f, "sens" to 0.60f)
        set(
            "drive", "gain" to 0.72f + drift, "bass" to 0.54f, "middle" to 0.70f,
            "treble" to 0.64f, "presence" to 0.58f, "volume" to 0.75f,
        )
        type("drive", 3)
        set(
            "pingpong", "time" to 0.42f, "feedback" to 0.38f,
            "spread" to 0.65f, "mix" to 0.32f,
        )
        type("pingpong", slot % 3)
        cabIr(2, 0.0f, 0.70f, 0.76f)
        limiter(1, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.funk(slot: Int) {
        val drift = slot * 0.02f
        set(
            "comp", "threshold" to 0.58f, "ratio" to 0.66f, "attack" to 0.18f,
            "release" to 0.38f, "level" to 0.74f,
        )
        set(
            "wah", "sens" to 0.60f + drift, "attack" to 0.32f, "decay" to 0.46f,
            "freq" to 0.44f, "reso" to 0.65f,
        )
        cabIr(0, 0.0f, 0.74f, 0.75f)
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.modulation(slot: Int) {
        if (slot % 2 == 0) {
            set(
                "flanger", "rate" to 0.28f + slot * 0.03f, "depth" to 0.65f,
                "feedback" to 0.55f, "mix" to 0.45f,
            )
        } else {
            set(
                "phaser", "rate" to 0.32f + slot * 0.03f, "depth" to 0.52f,
                "feedback" to 0.40f, "mix" to 0.48f,
            )
        }
        set(
            "tremolo", "rate" to 0.45f, "depth" to 0.55f,
            "shape" to 0.35f + slot * 0.04f,
        )
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.shoegaze(slot: Int) {
        set(
            "fuzz", "gain" to 0.68f, "bias" to 0.50f, "tone" to 0.48f,
            "level" to 0.66f,
        )
        type("fuzz", slot % 3)
        set(
            "shimmer", "decay" to 0.72f, "shimmer" to 0.45f + slot * 0.03f,
            "mix" to 0.52f, "lowcut" to 0.35f,
        )
        type("shimmer", slot % 3)
        set(
            "tapeecho", "time" to 0.56f, "flutter" to 0.35f,
            "feedback" to 0.48f, "mix" to 0.40f,
        )
        limiter(1, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.bassAcoustic(slot: Int) {
        set(
            "pitch", "oct1" to 0.45f, "oct2" to 0.35f, "dry" to 0.65f, "tone" to 0.55f,
        )
        type("pitch", slot % 3)
        set(
            "eq7", "b63" to 0.72f, "b160" to 0.64f, "b400" to 0.46f, "b1k" to 0.48f,
            "b25k" to 0.54f, "b63k" to 0.62f, "b12k" to 0.58f,
        )
        cabIr(1, 0.12f, 0.68f, 0.78f)
        limiter(0, 0.88f, 0.92f, 0.45f, 0.10f)
    }

    private fun Voice.experimental(slot: Int) {
        val drift = slot * 0.04f
        if (slot % 2 == 0) {
            set(
                "bitcrush", "bits" to 0.35f, "rate" to 0.45f,
                "tone" to 0.55f, "mix" to 0.45f,
            )
            type("bitcrush", slot % 3)
        } else {
            set(
                "ringmod", "freq" to 0.30f + drift, "tone" to 0.45f, "mix" to 0.55f,
            )
            type("ringmod", slot % 3)
        }
        set(
            "harmonist", "shift" to 0.58f, "mix" to 0.38f,
            "feedback" to 0.35f, "voice" to 0.50f,
        )
        type("harmonist", slot % 3)
        set(
            "preamp", "gain" to 0.30f + slot * 0.025f, "bass" to 0.52f,
            "middle" to 0.48f, "treble" to 0.55f, "level" to 0.62f,
        )
        type("preamp", slot % 3)
        limiter(2, 0.88f, 0.90f, 0.45f, 0.10f)
    }
}
