package com.altomedia.altomagic.model

/**
 * The shipped library: **thirteen patches in two banks** (01-A .. 02-C), converted from
 * the reference AmpliTube collection with [tools/import_amplitube.py].
 *
 * Each patch is a real amplifier chain: the amp family decides the preamp mode, the
 * amp's own bass/middle/treble/presence are carried over, and every pedal and rack
 * unit that was switched on in the reference is mapped onto the ALTOMAGIC block that
 * does the same job (overdrive, distortion, compressor, chorus, EQ, delay, tape echo,
 * reverb). Values are written in the physical units the knobs use, so a preset reads
 * the same on the LCD and in the DSP.
 *
 * The reference files are not redistributed: only the knob settings are converted, and
 * every patch is renamed for what it sounds like. Slots C..J of bank 02 are left empty
 * on purpose - they are the player's own space.
 */
object CuratedPresets {

    data class CompPatch(
        val threshold: Float, val ratio: Float, val attack: Float,
        val release: Float, val level: Float,
    )

    data class DrivePatch(
        val gain: Float, val bass: Float, val middle: Float,
        val treble: Float, val presence: Float, val volume: Float,
    )

    data class DistPatch(val gain: Float, val tone: Float, val bite: Float, val level: Float)

    data class ChorusPatch(val rate: Float, val depth: Float, val width: Float, val mix: Float)

    data class EqPatch(
        val bass: Float, val lowMid: Float, val mid: Float,
        val highMid: Float, val treble: Float, val freq: Float, val q: Float,
    )

    data class DelayPatch(val time: Float, val feedback: Float, val tone: Float, val mix: Float)

    data class TapePatch(val time: Float, val feedback: Float, val flutter: Float, val mix: Float)

    data class ReverbPatch(val decay: Float, val tone: Float, val mix: Float)

    /** One converted patch. `preampType` and `cabType` index the mode chips of those blocks. */
    data class Patch(
        val name: String,
        val genre: String,
        val preampType: Int,
        val gain: Float,
        val bass: Float,
        val middle: Float,
        val treble: Float,
        /** The amp's presence control, applied on the cabinet block (our preamp has none). */
        val presence: Float,
        val level: Float,
        val cabType: Int,
        val gateThreshold: Float? = null,
        val comp: CompPatch? = null,
        val drive: DrivePatch? = null,
        val dist: DistPatch? = null,
        val chorus: ChorusPatch? = null,
        val eq: EqPatch? = null,
        val delay: DelayPatch? = null,
        val tape: TapePatch? = null,
        val reverb: ReverbPatch? = null,
    )

    val PATCHES: List<Patch> = listOf(
        // Hand-written, outside the generated block: the unit boots on slot 01-A, so the
        // first thing a player hears is a clean amplifier with a short room tail.
        Patch(
            name = "CLEAN ROOM", genre = "Clean",
            preampType = 1, gain = 24.0f, bass = 44.0f, middle = 52.0f,
            treble = 57.0f, presence = 46.0f, level = 64.0f,
            cabType = 3,
            gateThreshold = -58.0f,
            comp = CompPatch(-20.0f, 2.6f, 28.0f, 180.0f, 52.0f),
            reverb = ReverbPatch(1.60f, 48.0f, 16.0f),
        ),
        // <generated>
        Patch(
            name = "DELUXE LEAD", genre = "Lead",
            preampType = 0, gain = 28.9f, bass = 50.0f, middle = 50.0f,
            treble = 84.6f, presence = 50.0f, level = 53.5f,
            cabType = 3,
            drive = DrivePatch(58.5f, 75.5f, 50.0f, 48.1f, 50.0f, 90.0f),
            eq = EqPatch(64.6f, 53.1f, 41.7f, 52.1f, 62.5f, 1020f, 0.3f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "BRIT LEAD", genre = "Rock",
            preampType = 0, gain = 24.6f, bass = 33.6f, middle = 20.9f,
            treble = 11.2f, presence = 50.0f, level = 66.3f,
            cabType = 0,
            gateThreshold = -60.0f,
            drive = DrivePatch(58.5f, 49.9f, 50.0f, 48.3f, 50.0f, 90.0f),
            eq = EqPatch(64.6f, 53.1f, 41.7f, 52.1f, 62.5f, 1020f, 0.3f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "BRIT BLUES", genre = "Blues",
            preampType = 0, gain = 57.8f, bass = 63.3f, middle = 19.5f,
            treble = 21.9f, presence = 50.0f, level = 55.4f,
            cabType = 0,
            gateThreshold = -45.0f,
            drive = DrivePatch(58.5f, 49.9f, 50.0f, 48.1f, 50.0f, 90.0f),
            eq = EqPatch(37.5f, 46.9f, 55.2f, 58.3f, 50.0f, 1000f, 0.9f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "RECT LEAD", genre = "Metal",
            preampType = 2, gain = 72.6f, bass = 46.4f, middle = 70.9f,
            treble = 9.0f, presence = 6.3f, level = 62.0f,
            cabType = 0,
            dist = DistPatch(34.8f, 48.5f, 45.0f, 65.7f),
            eq = EqPatch(16.7f, 29.4f, 42.1f, 46.0f, 50.0f, 1200f, 2.8f),
            delay = DelayPatch(292f, 2.0f, 54.5f, 19.8f),
            reverb = ReverbPatch(1.72f, 52.8f, 21.6f),
        ),
        Patch(
            name = "RECT RHYTHM", genre = "Metal",
            preampType = 2, gain = 72.6f, bass = 27.0f, middle = 27.7f,
            treble = 35.6f, presence = 33.2f, level = 62.0f,
            cabType = 0,
            comp = CompPatch(-20.0f, 1.7f, 47.1f, 724.8f, 50.0f),
            dist = DistPatch(35.0f, 52.1f, 45.0f, 49.9f),
            chorus = ChorusPatch(0.50f, 45.2f, 78.9f, 67.0f),
            eq = EqPatch(51.3f, 43.5f, 25.4f, 40.0f, 46.7f, 1000f, 0.9f),
            delay = DelayPatch(292f, 15.6f, 64.3f, 19.8f),
            reverb = ReverbPatch(2.44f, 74.2f, 21.6f),
        ),
        Patch(
            name = "5150 LEAD", genre = "Hard Rock",
            preampType = 2, gain = 67.4f, bass = 19.6f, middle = 49.8f,
            treble = 27.3f, presence = 60.5f, level = 65.1f,
            cabType = 0,
            comp = CompPatch(-48.0f, 3.0f, 8.0f, 180.0f, 50.0f),
            drive = DrivePatch(55.7f, 50.0f, 50.0f, 57.6f, 50.0f, 70.0f),
            delay = DelayPatch(235f, 17.5f, 60.3f, 18.2f),
            reverb = ReverbPatch(4.00f, 41.1f, 16.9f),
        ),
        Patch(
            name = "TEXAS LEAD", genre = "Lead",
            preampType = 1, gain = 66.2f, bass = 91.4f, middle = 75.0f,
            treble = 50.0f, presence = 50.0f, level = 46.1f,
            cabType = 1,
            drive = DrivePatch(58.5f, 75.5f, 50.0f, 50.0f, 50.0f, 90.0f),
            eq = EqPatch(64.6f, 53.1f, 41.7f, 43.7f, 45.8f, 1020f, 0.3f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "TEXAS VOX SCOOP", genre = "Blues",
            preampType = 1, gain = 48.5f, bass = 75.5f, middle = 50.0f,
            treble = 85.0f, presence = 50.0f, level = 44.4f,
            cabType = 1,
            drive = DrivePatch(58.5f, 49.9f, 50.0f, 48.1f, 50.0f, 90.0f),
            dist = DistPatch(31.3f, 100.0f, 45.0f, 72.6f),
            eq = EqPatch(50.0f, 50.0f, 45.1f, 46.0f, 46.9f, 1000f, 0.9f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "TEXAS VOX", genre = "Blues",
            preampType = 1, gain = 48.5f, bass = 75.5f, middle = 50.0f,
            treble = 85.0f, presence = 50.0f, level = 44.4f,
            cabType = 1,
            drive = DrivePatch(58.5f, 49.9f, 50.0f, 48.1f, 50.0f, 90.0f),
            dist = DistPatch(31.3f, 100.0f, 45.0f, 72.6f),
            eq = EqPatch(50.0f, 50.0f, 45.1f, 46.0f, 46.9f, 1000f, 0.9f),
            tape = TapePatch(260f, 34.5f, 94.4f, 23.8f),
            reverb = ReverbPatch(4.00f, 41.1f, 21.6f),
        ),
        Patch(
            name = "TEXAS BLUES", genre = "Blues",
            preampType = 1, gain = 66.2f, bass = 67.6f, middle = 75.2f,
            treble = 52.5f, presence = 50.0f, level = 54.3f,
            cabType = 1,
            drive = DrivePatch(58.5f, 49.9f, 50.0f, 59.6f, 50.0f, 90.0f),
            eq = EqPatch(64.6f, 53.1f, 41.7f, 52.1f, 62.5f, 1020f, 0.3f),
            delay = DelayPatch(166f, 34.1f, 62.1f, 55.0f),
            reverb = ReverbPatch(4.00f, 41.1f, 16.9f),
        ),
        Patch(
            name = "AMBIENT FUZZ", genre = "Ambient",
            preampType = 0, gain = 24.0f, bass = 43.0f, middle = 50.0f,
            treble = 36.9f, presence = 50.0f, level = 52.1f,
            cabType = 3,
            drive = DrivePatch(20.2f, 50.0f, 50.0f, 52.8f, 50.0f, 90.0f),
            delay = DelayPatch(500f, 10.2f, 30.6f, 14.9f),
            reverb = ReverbPatch(4.00f, 41.1f, 16.9f),
        ),
        Patch(
            name = "DELUXE CLEAN", genre = "Clean",
            preampType = 0, gain = 71.9f, bass = 34.4f, middle = 50.0f,
            treble = 36.9f, presence = 50.0f, level = 66.1f,
            cabType = 3,
            comp = CompPatch(-16.5f, 3.7f, 26.9f, 228.0f, 50.0f),
            drive = DrivePatch(54.3f, 31.4f, 50.0f, 52.8f, 50.0f, 90.0f),
            eq = EqPatch(53.8f, 32.8f, 32.8f, 58.7f, 58.7f, 1000f, 0.9f),
            tape = TapePatch(375f, 24.2f, 94.4f, 18.4f),
            reverb = ReverbPatch(4.00f, 41.1f, 16.9f),
        ),
        // </generated>
    )

    fun build(): List<Preset> = PATCHES.mapIndexed { index, patch ->
        preset(index / Modules.SLOTS.size + 1, index % Modules.SLOTS.size, patch)
    }

    fun preset(bank: Int, slot: Int, patch: Patch): Preset {
        val preset = Preset(
            bank = bank,
            slot = slot,
            name = patch.name,
            genre = patch.genre,
            tags = listOf(patch.genre.lowercase(), "bank ${"%02d".format(bank)}"),
            tempo = 92f,
            curated = true,
            trimDb = PresetLevels.trimDb(bank, slot),
        )
        Modules.ALL.forEach { module ->
            preset.values[module.id] = FloatArray(module.params.size) { module.params[it].default }
            preset.on[module.id] = false
            preset.types[module.id] = 0
        }
        Voice(preset).apply {
            // The gate is always listening; the reference patch only sets its threshold.
            set("gate", "threshold" to (patch.gateThreshold ?: -55f), "decay" to 120f, "sens" to 55f)
            set(
                "preamp",
                "gain" to patch.gain, "bass" to patch.bass, "middle" to patch.middle,
                "treble" to patch.treble, "level" to patch.level, "mix" to 100f,
            )
            type("preamp", patch.preampType)
            set(
                "cab",
                "lowcut" to 80f, "highcut" to 6500f, "presence" to patch.presence, "reso" to 40f,
                "mic" to 35f, "level" to 55f, "mix" to 100f,
            )
            type("cab", patch.cabType)
            patch.comp?.let {
                set(
                    "comp",
                    "threshold" to it.threshold, "ratio" to it.ratio, "attack" to it.attack,
                    "release" to it.release, "level" to it.level, "mix" to 100f, "knee" to 6f,
                )
            }
            patch.drive?.let {
                set(
                    "drive",
                    "gain" to it.gain, "bass" to it.bass, "middle" to it.middle,
                    "treble" to it.treble, "presence" to it.presence,
                    "volume" to it.volume, "mix" to 100f,
                )
            }
            patch.dist?.let {
                set(
                    "dist",
                    "gain" to it.gain, "tone" to it.tone, "bite" to it.bite,
                    "level" to it.level, "mix" to 100f,
                )
            }
            patch.chorus?.let {
                set(
                    "chorus",
                    "rate" to it.rate, "depth" to it.depth, "width" to it.width,
                    "tone" to 55f, "mix" to it.mix,
                )
            }
            patch.eq?.let {
                set(
                    "eq",
                    "bass" to it.bass, "lowmid" to it.lowMid, "mid" to it.mid,
                    "highmid" to it.highMid, "treble" to it.treble,
                    "freq" to it.freq, "q" to it.q, "level" to 50f,
                )
            }
            patch.delay?.let {
                set(
                    "delay",
                    "time" to it.time, "feedback" to it.feedback, "tone" to it.tone,
                    "modulation" to 20f, "mix" to it.mix,
                )
            }
            patch.tape?.let {
                set(
                    "tapeecho",
                    "time" to it.time, "flutter" to it.flutter, "feedback" to it.feedback,
                    "mix" to it.mix,
                )
            }
            patch.reverb?.let {
                set("reverb", "decay" to it.decay, "tone" to it.tone, "mix" to it.mix)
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

    /** Writes knobs by name, in physical units, and switches the block on. */
    private class Voice(private val preset: Preset) {
        fun set(moduleId: String, vararg values: Pair<String, Float>) {
            val module = Modules.byId(moduleId)
            values.forEach { (paramId, value) ->
                val index = module.params.indexOfFirst { it.id == paramId }
                require(index >= 0) { "$moduleId has no knob $paramId" }
                val param = module.params[index]
                preset.setValue(moduleId, index, value.coerceIn(param.min, param.max))
            }
            preset.setOn(moduleId, true)
        }

        fun type(moduleId: String, index: Int) = preset.setType(moduleId, index)
    }
}
