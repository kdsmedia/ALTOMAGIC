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

    private fun Voice.cab(mode: Int, lowCut: Float, highCut: Float, level: Float, mic: Float = 0.5f) {
        set(
            "cab",
            "lowcut" to lowCut, "highcut" to highCut, "presence" to 0.5f,
            "reso" to 0.45f, "mic" to mic, "level" to level, "mix" to 1f,
        )
        type("cab", mode)
    }

    private fun Voice.clean(slot: Int) {
        val drift = slot * 0.03f
        set(
            "comp", "threshold" to 0.86f, "ratio" to 0.16f, "attack" to 0.30f,
            "release" to 0.50f, "level" to 0.85f, "mix" to 1f,
        )
        set("chorus", "rate" to 0.25f + drift, "depth" to 0.45f, "width" to 0.6f, "mix" to 0.30f)
        set("reverb", "decay" to 0.40f + drift, "tone" to 0.45f, "mix" to 0.26f)
        set("booster", "gain" to 0.62f, "tone" to 0.55f, "level" to 0.75f, "mix" to 1f)
        cab(0, 0.05f, 0.72f, 1f)
    }

    private fun Voice.blues(slot: Int) {
        val drift = slot * 0.02f
        set(
            "drive", "gain" to 0.44f + drift, "bass" to 0.54f, "middle" to 0.64f,
            "treble" to 0.60f, "presence" to 0.52f, "volume" to 0.88f, "mix" to 1f,
        )
        type("drive", slot % 3)
        set("spring", "dwell" to 0.45f, "tone" to 0.55f, "mix" to 0.26f, "splash" to 0.30f)
        cab(1, 0.05f, 0.66f, 0.85f)
    }

    private fun Voice.rock(slot: Int) {
        val drift = slot * 0.02f
        set("gate", "threshold" to 0.28f, "decay" to 0.50f, "sens" to 0.58f)
        set(
            "drive", "gain" to 0.52f + drift, "bass" to 0.50f, "middle" to 0.62f,
            "treble" to 0.62f, "presence" to 0.56f, "volume" to 0.56f, "mix" to 1f,
        )
        type("drive", 1)
        set(
            "tapeecho", "time" to 0.38f, "flutter" to 0.22f,
            "feedback" to 0.30f, "mix" to 0.22f,
        )
        type("tapeecho", slot % 3)
        cab(2, 0.05f, 0.64f, 0.70f)
    }

    private fun Voice.metal(slot: Int) {
        val drift = slot * 0.015f
        set("gate", "threshold" to 0.46f, "decay" to 0.40f, "sens" to 0.70f)
        set(
            "dist", "gain" to 0.66f + drift, "tone" to 0.60f,
            "bite" to 0.64f, "level" to 0.58f, "mix" to 1f,
        )
        type("dist", slot % 3)
        set(
            "eq", "bass" to 0.60f, "lowmid" to 0.44f, "mid" to 0.34f,
            "highmid" to 0.56f, "treble" to 0.62f, "level" to 0.55f,
        )
        cab(2, 0.10f, 0.60f, 0.70f)
    }

    private fun Voice.lead(slot: Int) {
        val drift = slot * 0.015f
        set("gate", "threshold" to 0.35f, "decay" to 0.50f, "sens" to 0.60f)
        set(
            "drive", "gain" to 0.62f + drift, "bass" to 0.54f, "middle" to 0.70f,
            "treble" to 0.62f, "presence" to 0.58f, "volume" to 0.40f, "mix" to 1f,
        )
        type("drive", 3)
        set(
            "delay", "time" to 0.40f, "feedback" to 0.32f, "tone" to 0.58f,
            "modulation" to 0.20f, "mix" to 0.26f,
        )
        type("delay", slot % 3)
        set("harmonist", "shift" to 0.55f, "mix" to 0.22f, "feedback" to 0.20f, "voice" to 0.5f)
        cab(2, 0.05f, 0.66f, 0.70f)
    }

    private fun Voice.funk(slot: Int) {
        val drift = slot * 0.02f
        set(
            "comp", "threshold" to 0.86f, "ratio" to 0.20f, "attack" to 0.22f,
            "release" to 0.40f, "level" to 0.85f, "mix" to 1f,
        )
        set(
            "wah", "sens" to 0.60f + drift, "attack" to 0.32f, "decay" to 0.46f,
            "freq" to 0.44f, "reso" to 0.60f, "mix" to 0.85f,
        )
        set("booster", "gain" to 0.95f, "tone" to 0.55f, "level" to 0.80f, "mix" to 1f)
        cab(0, 0.05f, 0.70f, 1f)
    }

    private fun Voice.modulation(slot: Int) {
        if (slot % 2 == 0) {
            set(
                "flanger", "rate" to 0.28f + slot * 0.03f, "depth" to 0.60f,
                "feedback" to 0.50f, "mix" to 0.40f,
            )
        } else {
            set(
                "phaser", "rate" to 0.32f + slot * 0.03f, "depth" to 0.52f,
                "feedback" to 0.36f, "mix" to 0.42f,
            )
        }
        set(
            "tremolo", "rate" to 0.45f, "depth" to 0.50f,
            "shape" to 0.35f + slot * 0.04f, "mix" to 1f,
        )
        set("chorus", "rate" to 0.30f, "depth" to 0.40f, "mix" to 0.28f)
        set("booster", "gain" to 0.92f, "tone" to 0.55f, "level" to 0.80f, "mix" to 1f)
        cab(0, 0.05f, 0.70f, 1f)
    }

    private fun Voice.shoegaze(slot: Int) {
        set(
            "fuzz", "gain" to 0.58f, "bias" to 0.50f, "tone" to 0.46f,
            "level" to 0.30f, "mix" to 1f,
        )
        type("fuzz", slot % 3)
        set(
            "reverb", "decay" to 0.62f, "predelay" to 0.30f,
            "tone" to 0.40f, "mix" to 0.42f,
        )
        set("chorus", "rate" to 0.22f, "depth" to 0.60f, "mix" to 0.40f)
        set(
            "tapeecho", "time" to 0.56f, "flutter" to 0.35f,
            "feedback" to 0.42f, "mix" to 0.32f,
        )
    }

    private fun Voice.bassAcoustic(slot: Int) {
        set(
            "pitch", "oct1" to 0.45f, "oct2" to 0.30f, "dry" to 0.70f,
            "tone" to 0.55f, "mix" to 0.45f,
        )
        type("pitch", slot % 3)
        set(
            "eq", "bass" to 0.70f, "lowmid" to 0.58f, "mid" to 0.44f,
            "highmid" to 0.50f, "treble" to 0.56f, "level" to 0.65f,
        )
        set("booster", "gain" to 0.62f, "tone" to 0.50f, "level" to 0.75f, "mix" to 1f)
        cab(1, 0.15f, 0.62f, 1f)
    }

    private fun Voice.experimental(slot: Int) {
        val drift = slot * 0.04f
        set(
            "harmonist", "shift" to 0.50f + drift, "mix" to 0.30f,
            "feedback" to 0.30f, "voice" to 0.50f,
        )
        type("harmonist", slot % 3)
        set(
            "preamp", "gain" to 0.16f + slot * 0.015f, "bass" to 0.52f,
            "middle" to 0.48f, "treble" to 0.55f, "level" to 0.56f, "mix" to 1f,
        )
        type("preamp", slot % 3)
        if (slot % 2 == 0) {
            set(
                "swell", "sens" to 0.55f, "attack" to 0.70f,
                "curve" to 0.55f, "level" to 1f, "mix" to 1f,
            )
        } else {
            set(
                "delay", "time" to 0.60f, "feedback" to 0.44f, "tone" to 0.50f,
                "modulation" to 0.45f, "mix" to 0.34f,
            )
        }
        // The preamp already carries this family; a 9 dB boost on top drove the
        // 12AX7 stages into their tanh, which is distortion an ambient patch must not
        // have. 2 dB of lift is all the recipe needs.
        set("booster", "gain" to 0.34f, "tone" to 0.55f, "level" to 0.75f, "mix" to 1f)
        set("reverb", "decay" to 0.55f, "tone" to 0.45f, "mix" to 0.34f)
    }
}
