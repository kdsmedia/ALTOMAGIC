package com.altomedia.altomagic.model

import android.graphics.Color

/**
 * Single source of truth for the hardware panel: effect modules, their knobs and
 * the footswitch layout. Values are the physical units shown on the LCD and the
 * order of [Modules.ALL] must match the C++ module indices in dsp/Params.h.
 */
data class ParamDef(
    val id: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val unit: String,
    val log: Boolean = false,
    val decimals: Int = 0,
    val primary: Boolean = true,
    /** Names of the positions of a stepped parameter (speaker size, mic type, ...). */
    val options: List<String>? = null,
    /**
     * Display rank. -1 keeps the declaration order, which is also the storage order; a
     * pedal whose console prints its pots in another order than the DSP indexes them
     * numbers this instead of moving the parameter (moving it would shift every preset).
     */
    val order: Int = -1,
) {
    /** 0..1 position of [value] inside the knob travel. */
    fun toNorm(value: Float): Float {
        val v = value.coerceIn(min, max)
        return if (log) {
            (Math.log((v / min).toDouble()) / Math.log((max / min).toDouble())).toFloat()
        } else {
            (v - min) / (max - min)
        }
    }

    fun fromNorm(norm: Float): Float {
        val n = norm.coerceIn(0f, 1f)
        val raw = if (log) {
            (min * Math.pow((max / min).toDouble(), n.toDouble())).toFloat()
        } else {
            min + (max - min) * n
        }
        return if (decimals == 0) Math.round(raw).toFloat() else raw
    }

    /**
     * A knob that changed scale keeps the sound of old presets: a stored value above
     * [max] is read as the old 0..100 percentage and mapped by travel, so DIST BASS 50
     * (the old flat setting) lands on 0 dB instead of jumping to +12 dB.
     */
    fun migrate(value: Float): Float =
        if (value > max) min + (max - min) * (value.coerceIn(0f, 100f) / 100f) else value

    fun format(value: Float): String {
        options?.let { names ->
            return names[Math.round(value).coerceIn(0, names.size - 1)]
        }
        val body = when (decimals) {
            0 -> Math.round(value).toString()
            1 -> String.format("%.1f", value)
            else -> String.format("%.2f", value)
        }
        return when (unit) {
            "%" -> "$body%"
            "dB" -> (if (value > 0f) "+$body dB" else "$body dB")
            ":1" -> "$body:1"
            "Q" -> "$body Q"
            else -> "$body $unit"
        }
    }
}

data class ModuleDef(
    val id: String,
    val title: String,
    val short: String,
    /** Printed model code shown in the pedal picker ("NG-9", "OD-1", ...). */
    val code: String,
    val accent: Int,
    val params: List<ParamDef>,
    val types: List<String>? = null,
    val typeColors: List<Int>? = null,
    /** Native type slot (see TypeSlot in dsp/Params.h) when the module has modes. */
    val typeSlot: Int? = null,
    val cols: Int = 3,
    val weight: Float = 1f,
    val alwaysOn: Boolean = false,
    /** Old ids this module absorbed, so older preset files keep working. */
    val legacyIds: List<String> = emptyList(),
    /**
     * Pots that live in the popup's MIX group: the wet/dry and output-level
     * family. Each module declares its own list, so a delay exposes MIX alone
     * while the global block exposes master/blend/phones/send-return.
     */
    val mixIds: List<String> = emptyList(),
) {
    /** The pots in the order the console prints them; storage keeps [params] order. */
    /**
     * The console of this pedal: its own pots in printed order, then the studio strip that
     * `PedalStrip.h` runs after it, so every console is [Modules.CONSOLE_POTS] working
     * potentiometers - never an empty socket.
     */
    val ordered: List<ParamDef> by lazy(LazyThreadSafetyMode.NONE) {
        val own = if (params.none { it.order >= 0 }) {
            params
        } else {
            params.withIndex()
                .sortedBy { (i, p) -> if (p.order >= 0) p.order.toFloat() else 1000f + i }
                .map { it.value }
        }
        (own + stripParams).take(Modules.CONSOLE_POTS)
    }

    /** The strip bands this pedal runs, in the order PedalStrip.h indexes them. */
    val stripParams: List<ParamDef> by lazy(LazyThreadSafetyMode.NONE) {
        Modules.stripBands(id).mapIndexed { slot, band ->
            val spec = Modules.STRIP_BANDS[band]
            ParamDef(
                id = "strip$slot",
                label = spec.label,
                min = spec.min,
                max = spec.max,
                default = spec.default,
                unit = spec.unit,
                log = spec.log,
                decimals = if (spec.unit == "dB") 1 else 0,
                primary = false,
            )
        }
    }

    /** Preset slots of a console: the pedal's own parameters, then the strip. */
    val slotCount: Int get() = params.size + stripParams.size

    /** Factory value of console slot [index]. */
    fun defaultAt(index: Int): Float =
        params.getOrNull(index)?.default ?: stripParams.getOrNull(index - params.size)?.default ?: 0f

    val primaryParams: List<ParamDef> get() = ordered.filter { it.primary }
    val mixIndex: Int get() = params.indexOfFirst { it.id == "mix" }
    val mixParams: List<ParamDef> get() = ordered.filter { it.id in mixIds }
    val otherParams: List<ParamDef> get() = ordered.filter { it.id !in mixIds }
    fun indexOfParam(param: ParamDef): Int {
        val own = params.indexOf(param)
        if (own >= 0) return own
        val strip = stripParams.indexOfFirst { it.id == param.id }
        return if (strip >= 0) params.size + strip else -1
    }
}

enum class FootKind { BANK_DOWN, BANK_UP, TUNER, TAP, SCENE, CTRL, FX, PRESET, PRESET_PREV, PRESET_OFF, PRESET_NEXT }

data class FootDef(
    val id: String,
    val kind: FootKind,
    val label: String,
    val moduleId: String? = null,
    val index: Int = 0,
)

object Modules {
    /** Every console prints this many potentiometers. */
    const val CONSOLE_POTS = 12

    /** One strip band: the label of the filter `PedalStrip.h` builds for that code. */
    data class StripBand(val label: String, val min: Float, val max: Float, val default: Float, val unit: String, val log: Boolean = false)

    private fun band(label: String, unit: String = "dB", log: Boolean = false) =
        StripBand(label, -18f, 18f, 0f, unit, log)

    /**
     * Band code -> knob, exactly the `switch` in `PedalStrip::process`. Codes 0-2 are the
     * gain and the two cuts, 3-10 are the shelves and peaks.
     */
    val STRIP_BANDS: List<StripBand> = listOf(
        StripBand("GAIN", -18f, 18f, 0f, "dB"),
        StripBand("LOW CUT", 20f, 820f, 0f, "Hz", log = true),
        StripBand("HIGH CUT", 0f, 100f, 0f, "%"),
        band("BASS"),
        band("MID"),
        band("TREBLE"),
        band("PRESENCE"),
        band("AIR"),
        band("BODY"),
        band("LOW MID"),
        band("UPPER MID"),
    )

    /** `stripTable()` of PedalStrip.h, per module id, in slot order. */
    private val STRIP_TABLE: Map<String, List<Int>> = mapOf(
        "comp" to listOf(0, 1, 2, 3),
        "wah" to listOf(0, 1, 2, 3),
        "swell" to listOf(0, 1, 2, 3, 4, 5, 6),
        "booster" to listOf(0, 1, 2, 4, 6, 7),
        "drive" to listOf(0, 1, 2, 7, 8),
        "fuzz" to listOf(0, 1),
        "preamp" to listOf(0, 1, 2, 7),
        "cab" to listOf(0),
        "eq" to listOf(1),
        "pitch" to listOf(0, 1, 2, 3, 4, 5, 6),
        "harmonist" to listOf(0, 1, 2, 3, 4, 5, 6, 7),
        "chorus" to listOf(0, 1, 2, 3),
        "flanger" to listOf(0, 1, 2),
        "phaser" to listOf(0, 1, 2),
        "ringmod" to listOf(0, 1, 2, 3, 4),
        "tremolo" to listOf(0, 1, 2, 3),
        "tapeecho" to listOf(0, 1, 2, 3, 4, 5, 6, 7),
        "reverb" to listOf(0, 1, 2, 3, 4, 5, 6, 7),
        "delay" to listOf(0, 1, 2, 3, 4, 5, 6),
    )

    /** The strip slots a pedal runs; a module without a row in the table runs none. */
    fun stripBands(moduleId: String): List<Int> = STRIP_TABLE[moduleId] ?: emptyList()

    private const val AMBER = 0xFFFFD166.toInt()
    private const val ORANGE = 0xFFFF7B00.toInt()
    private const val GREEN = 0xFF5CFF8A.toInt()
    private const val CYAN = 0xFF00E5FF.toInt()
    private const val VIOLET = 0xFFB06BFF.toInt()
    private const val RED = 0xFFE04B4B.toInt()
    private const val YELLOW = 0xFFFFB02E.toInt()

    private fun p(
        id: String,
        label: String,
        min: Float,
        max: Float,
        default: Float,
        unit: String,
        log: Boolean = false,
        decimals: Int = 0,
        primary: Boolean = true,
        options: List<String>? = null,
        order: Int = -1,
    ) = ParamDef(id, label, min, max, default, unit, log, decimals, primary, options, order)

    /** Module order == C++ ModuleIndex order in dsp/Params.h. */
    val ALL: List<ModuleDef> = listOf(
        ModuleDef(
            // Always in the chain and always on, so its potentiometers live in the
            // strip under POWER instead of taking a deck plate.
            id = "gate", title = "NOISE GATE", short = "GATE", code = "NG-9", accent = AMBER, cols = 4,
            weight = 0.86f, alwaysOn = true,
            // Seven pots, in the order the panel prints them: threshold, release,
            // attack, hold on the first row; range, sensitivity, hysteresis under them.
            // The list order is the storage order and must stay in step with the
            // Gate* block of dsp/Params.h, so the panel carries its own display order.
            params = listOf(
                // -52 dB with 9 dB of hysteresis and a 90 ms hold: at 5 dB the gate
                // re-opened on its own hiss between phrases, which is heard as a
                // crackle rather than as a gate.
                p("threshold", "THRESHOLD", -70f, -20f, -52f, "dB"),
                p("decay", "RELEASE", 10f, 500f, 120f, "ms", log = true),
                p("sens", "SENSITIVITY", 0f, 100f, 55f, "%"),
                p("attack", "ATTACK", 0.2f, 50f, 5f, "ms", log = true, decimals = 1),
                p("hold", "HOLD", 0f, 400f, 90f, "ms"),
                p("depth", "RANGE", 0f, 100f, 100f, "%"),
                p("hysteresis", "HYSTERESIS", 0f, 24f, 9f, "dB", decimals = 1),
            ),
        ),
        ModuleDef(
            id = "comp", title = "COMPRESSOR", short = "COMP", code = "CP-2", accent = AMBER, cols = 3, weight = 1f,
            params = listOf(
                p("threshold", "THRESHOLD", -60f, 0f, -24f, "dB", order = 1),
                p("ratio", "RATIO", 1f, 20f, 4f, ":1", decimals = 1, order = 2),
                p("attack", "ATTACK", 0.1f, 100f, 8f, "ms", log = true, decimals = 1, order = 3),
                p("release", "RELEASE", 10f, 1000f, 180f, "ms", log = true, order = 4),
                p("level", "MAKEUP GAIN", 0f, 100f, 50f, "%", order = 6),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false, order = 7),
                p("knee", "KNEE", 0f, 24f, 0f, "dB", primary = false, order = 5),
                p("sustain", "SUSTAIN", 0f, 100f, 0f, "%", order = 0),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "wah", title = "AUTO WAH", short = "WAH", code = "AW-1", accent = ORANGE, cols = 3, weight = 1.04f,
            params = listOf(
                p("sens", "SENSITIVITY", 0f, 100f, 55f, "%", order = 6),
                p("attack", "ATTACK", 1f, 200f, 12f, "ms", log = true, order = 4),
                p("decay", "RELEASE", 20f, 800f, 220f, "ms", log = true, order = 5),
                p("freq", "FREQUENCY", 200f, 2000f, 600f, "Hz", log = true, order = 0),
                p("reso", "RESONANCE", 0f, 100f, 0f, "%", order = 3),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false, order = 7),
                p("range", "RANGE", 0f, 100f, 55f, "%", order = 1),
                p("q", "Q", 0.5f, 12f, 4.5f, "Q", decimals = 1, order = 2),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "swell", title = "SLOW GEAR", short = "SHELL", code = "SG-1", accent = CYAN, cols = 3, weight = 0.96f,
            params = listOf(
                p("sens", "SENSITIVITY", 0f, 100f, 55f, "%", order = 0),
                p("attack", "ATTACK", 5f, 500f, 120f, "ms", log = true, order = 1),
                p("curve", "CURVE", 0f, 100f, 40f, "%", order = 2),
                p("level", "LEVEL", 0f, 100f, 60f, "%", order = 3),
                p("mix", "MIX", 0f, 100f, 100f, "%", order = 4),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "booster", title = "CLEAN BOOST", short = "BORVE", code = "CB-0", accent = YELLOW, cols = 2, weight = 0.86f,
            params = listOf(
                p("gain", "BOOST", -12f, 24f, 12f, "dB", decimals = 1, order = 0),
                p("tone", "TONE", 0f, 100f, 50f, "%", order = 1),
                p("level", "LEVEL", 0f, 100f, 60f, "%", order = 4),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
                p("bass", "BASS", 0f, 100f, 50f, "%", order = 2),
                p("treble", "TREBLE", 0f, 100f, 50f, "%", order = 3),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "MID", -12f, 12f, 0f, "dB"),
                p("strip4", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip5", "AIR", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "drive", title = "TUBE DRIVER", short = "DRST", code = "OD-1", accent = ORANGE, cols = 3, weight = 1.1f,
            params = listOf(
                p("gain", "DRIVE", 0f, 100f, 45f, "%", order = 0),
                p("bass", "BASS", 0f, 100f, 50f, "%", order = 2),
                p("middle", "MIDDLE", 0f, 100f, 52f, "%", order = 3),
                p("treble", "TREBLE", 0f, 100f, 55f, "%", order = 1),
                p("presence", "PRESENCE", 0f, 100f, 40f, "%", order = 4),
                p("volume", "LEVEL", 0f, 100f, 60f, "%", order = 5),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false, order = 6),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "AIR", -12f, 12f, 0f, "dB"),
                p("strip4", "BODY", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("TUBE OD", "CLASSIC", "FUZZ", "HIGH-GAIN"),
            typeColors = listOf(AMBER, ORANGE, RED, VIOLET),
            typeSlot = 0,
            mixIds = listOf("volume", "mix"),
        ),
        ModuleDef(
            id = "dist", title = "DISTORTION", short = "DIST", code = "DS-3", accent = ORANGE, cols = 3, weight = 0.96f,
            params = listOf(
                p("gain", "DISTORTION", 0f, 100f, 60f, "%", order = 0),
                p("tone", "TONE", 0f, 100f, 55f, "%", order = 2),
                p("bite", "BITE", 0f, 100f, 45f, "%", primary = false, order = 10),
                p("level", "LEVEL", 0f, 100f, 55f, "%", order = 9),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false, order = 11),
                p("drive", "GAIN", 0f, 100f, 50f, "%", order = 1),
                p("bass", "BASS", -12f, 12f, 0f, " dB", order = 3),
                p("mid", "MID", -12f, 12f, 0f, " dB", order = 4),
                p("treble", "TREBLE", -12f, 12f, 0f, " dB", order = 5),
                p("presence", "PRESENCE", 0f, 100f, 50f, "%", order = 6),
                p("sustain", "SUSTAIN", 0f, 100f, 0f, "%", order = 7),
                p("gate", "GATE", 0f, 100f, 0f, "%", order = 8),
            ),
            // TUBE OD is appended so presets written against the three 1.5.x characters
            // keep the sound they were saved with (the type is stored by index).
            types = listOf("CLASSIC", "MODERN", "METAL", "TUBE OD"),
            typeColors = listOf(ORANGE, AMBER, RED, YELLOW),
            typeSlot = 2,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "fuzz", title = "VINTAGE FUZZ", short = "FUZZ", code = "FZ-4", accent = RED, cols = 3, weight = 0.96f,
            params = listOf(
                p("gain", "FUZZ", 0f, 100f, 62f, "%", order = 0),
                p("bias", "BIAS", 0f, 100f, 45f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%", order = 2),
                p("level", "LEVEL", 0f, 100f, 50f, "%", order = 7),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
                p("drive", "GAIN", 0f, 100f, 50f, "%", order = 1),
                p("bass", "BASS", 0f, 100f, 50f, "%", order = 3),
                p("mid", "MID", 0f, 100f, 50f, "%", order = 4),
                p("treble", "TREBLE", 0f, 100f, 50f, "%", order = 5),
                p("gate", "GATE", 0f, 100f, 0f, "%", order = 6),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
            ),
            types = listOf("GERMANIUM", "SILICON", "MUFF"),
            typeColors = listOf(YELLOW, ORANGE, VIOLET),
            typeSlot = 3,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "preamp", title = "ANALOG PREAMP", short = "PREAMP", code = "AP-5", accent = ORANGE,
            cols = 3, weight = 1.16f,
            legacyIds = listOf("amp"),
            params = listOf(
                p("gain", "GAIN", 0f, 100f, 48f, "%", order = 0),
                p("bass", "BASS", 0f, 100f, 50f, "%", order = 1),
                p("middle", "MIDDLE", 0f, 100f, 50f, "%", order = 2),
                p("treble", "TREBLE", 0f, 100f, 55f, "%", order = 3),
                p("level", "MASTER", 0f, 100f, 62f, "%", order = 6),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
                p("presence", "PRESENCE", 0f, 100f, 50f, "%", order = 4),
                p("reso", "RESONANCE", 0f, 100f, 50f, "%", order = 5),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("VINTAGE", "CLEAN", "HOT"),
            typeColors = listOf(AMBER, CYAN, ORANGE),
            typeSlot = 1,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "cab", title = "SPEAKER CAB", short = "CAB", code = "CB-1", accent = AMBER, cols = 3, weight = 1.04f,
            params = listOf(
                p("lowcut", "LOW CUT", 40f, 300f, 80f, "Hz", log = true, order = 5),
                p("highcut", "HIGH CUT", 2000f, 12000f, 6500f, "Hz", log = true, order = 6),
                p("presence", "PRESENCE", 0f, 100f, 45f, "%"),
                p("reso", "RESO", 0f, 100f, 40f, "%"),
                p("mic", "MIC POSITION", 0f, 100f, 35f, "%", order = 2),
                p("level", "LEVEL", 0f, 100f, 55f, "%", order = 7),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
                p("size", "SPEAKER SIZE", 0f, 2f, 2f, "", options = listOf("1x12", "2x12", "4x12"), order = 0),
                p("mictype", "MIC TYPE", 0f, 2f, 0f, "", options = listOf("DYN", "COND", "RIBBON"), order = 1),
                p("micdist", "MIC DISTANCE", 0f, 100f, 30f, "%", order = 3),
                p("room", "ROOM", 0f, 100f, 20f, "%", order = 4),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("4x12", "2x12", "1x12", "COMBO"),
            typeColors = listOf(AMBER, ORANGE, CYAN, GREEN),
            typeSlot = 4,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "eq", title = "3-BAND EQ", short = "EQ", code = "EQ-3", accent = CYAN, cols = 4, weight = 1.16f,
            params = listOf(
                p("bass", "BASS", 0f, 100f, 50f, "%", order = 1),
                p("lowmid", "LOW MID", 0f, 100f, 50f, "%", order = 2),
                p("mid", "MID", 0f, 100f, 50f, "%", order = 3),
                p("highmid", "HIGH MID", 0f, 100f, 50f, "%", order = 4),
                p("treble", "TREBLE", 0f, 100f, 50f, "%", order = 5),
                p("freq", "MID FREQ", 200f, 4000f, 1000f, "Hz", log = true),
                p("q", "Q", 0.3f, 8f, 0.9f, "Q", decimals = 1, primary = false, order = 8),
                p("level", "OUTPUT", 0f, 100f, 50f, "%", primary = false, order = 9),
                p("sub", "SUB BASS", 0f, 100f, 50f, "%", order = 0),
                p("presence", "PRESENCE", 0f, 100f, 50f, "%", order = 6),
                p("air", "AIR", 0f, 100f, 50f, "%", order = 7),
                p("strip0", "LOW CUT", 0f, 100f, 0f, "%"),
            ),
            // GRAPHIC is the fixed eight-band voicing; PARAMETRIC flattens the fixed bands
            // so FREQ/Q is the only moving filter; VINTAGE widens and darkens, MODERN
            // tightens and lifts.
            types = listOf("GRAPHIC", "PARAMETRIC", "VINTAGE", "MODERN"),
            typeColors = listOf(CYAN, GREEN, AMBER, VIOLET),
            typeSlot = 19,
            mixIds = listOf("level"),
        ),
        ModuleDef(
            id = "pitch", title = "OCTAVER", short = "PITCH", code = "OC-1", accent = GREEN, cols = 3, weight = 0.98f,
            params = listOf(
                p("oct1", "SUB OCT", 0f, 100f, 55f, "%"),
                p("oct2", "UP OCT", 0f, 100f, 0f, "%"),
                p("dry", "DRY", 0f, 100f, 70f, "%"),
                p("tone", "TONE", 0f, 100f, 50f, "%"),
                p("mix", "MIX", 0f, 100f, 40f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("SUB OCT", "UP OCT", "BOTH"),
            typeColors = listOf(CYAN, GREEN, VIOLET),
            typeSlot = 5,
            mixIds = listOf("dry", "mix"),
        ),
        ModuleDef(
            id = "harmonist", title = "PITCH HARMONIZER", short = "HARM", code = "PS-2", accent = VIOLET,
            cols = 3, weight = 0.98f,
            params = listOf(
                p("shift", "SHIFT", -12f, 12f, 0f, "ST"),
                p("mix", "MIX", 0f, 100f, 35f, "%"),
                p("feedback", "FEEDBACK", 0f, 60f, 0f, "%"),
                p("voice", "VOICE", 0f, 100f, 50f, "%", primary = false),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("DETUNE", "INTERVAL", "HARMONY"),
            typeColors = listOf(CYAN, VIOLET, GREEN),
            typeSlot = 8,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "chorus", title = "ANALOG CHORUS", short = "CHORUS", code = "CH-5", accent = GREEN, cols = 3, weight = 0.98f,
            legacyIds = listOf("mod"),
            params = listOf(
                p("rate", "RATE", 0.05f, 8f, 0.8f, "Hz", log = true, decimals = 2, order = 0),
                p("depth", "DEPTH", 0f, 100f, 55f, "%", order = 1),
                p("width", "WIDTH", 0f, 100f, 60f, "%", order = 3),
                p("tone", "TONE", 0f, 100f, 55f, "%", order = 6),
                p("mix", "MIX", 0f, 100f, 45f, "%", order = 7),
                p("delay", "DELAY TIME", 1f, 30f, 8f, "ms", decimals = 1, order = 2),
                p("detune", "DETUNE", 0f, 50f, 0f, "ct", order = 4),
                p("feedback", "FEEDBACK", 0f, 95f, 0f, "%", order = 5),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
            ),
            // VINTAGE / ANALOG / DIGITAL / DIMENSION drive the bandwidth ceiling, the tap
            // drift, the feedback and, for DIMENSION, a static two-tap comb.
            types = listOf("VINTAGE", "ANALOG", "DIGITAL", "DIMENSION"),
            typeColors = listOf(GREEN, AMBER, CYAN, VIOLET),
            typeSlot = 15,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "flanger", title = "JET FLANGER", short = "FLANGER", code = "FL-6", accent = VIOLET, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.05f, 8f, 0.25f, "Hz", log = true, decimals = 2, order = 0),
                p("depth", "DEPTH", 0f, 100f, 50f, "%", order = 1),
                p("feedback", "FEEDBACK", 0f, 95f, 35f, "%", order = 3),
                p("manual", "MANUAL", 0f, 100f, 45f, "%", order = 2),
                p("mix", "MIX", 0f, 100f, 45f, "%", order = 8),
                p("delay", "DELAY TIME", 0.2f, 8f, 2f, "ms", log = true, decimals = 2, order = 4),
                p("reso", "RESONANCE", 0f, 100f, 0f, "%", order = 5),
                p("width", "WIDTH", 0f, 100f, 0f, "%", order = 6),
                p("wave", "WAVEFORM", 0f, 100f, 0f, "%", order = 7),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
            ),
            types = listOf("CLASSIC", "JET", "THRU-ZERO", "METALLIC"),
            typeColors = listOf(VIOLET, CYAN, AMBER, RED),
            typeSlot = 16,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "phaser", title = "PHASE SHIFTER", short = "PHASER", code = "PH-7", accent = CYAN, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.05f, 8f, 0.4f, "Hz", log = true, decimals = 2, order = 0),
                p("depth", "DEPTH", 0f, 100f, 60f, "%", order = 1),
                p("feedback", "FEEDBACK", 0f, 90f, 30f, "%", order = 3),
                p("stages", "STAGES", 4f, 8f, 4f, "ST", order = 2),
                p("mix", "MIX", 0f, 100f, 50f, "%", order = 8),
                p("center", "CENTER FREQUENCY", 100f, 1200f, 170f, "Hz", log = true, order = 4),
                p("reso", "RESONANCE", 0f, 100f, 0f, "%", order = 5),
                p("width", "WIDTH", 0f, 100f, 60f, "%", order = 6),
                p("stereo", "STEREO", 0f, 100f, 0f, "%", order = 7),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
            ),
            types = listOf("VINTAGE 4", "CLASSIC 6", "MODERN 8", "DEEP 12"),
            typeColors = listOf(CYAN, GREEN, AMBER, VIOLET),
            typeSlot = 17,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "tremolo", title = "STEREO TREMOLO", short = "TREM", code = "TR-8", accent = YELLOW, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.1f, 14f, 4f, "Hz", log = true, decimals = 1, order = 0),
                p("depth", "DEPTH", 0f, 100f, 55f, "%", order = 1),
                p("shape", "WAVEFORM", 0f, 100f, 30f, "%", order = 2),
                p("stereo", "STEREO WIDTH", 0f, 100f, 40f, "%", order = 5),
                p("mix", "MIX", 0f, 100f, 100f, "%", order = 7),
                p("symmetry", "SYMMETRY", 0f, 100f, 50f, "%", order = 3),
                p("phase", "PHASE", 0f, 360f, 0f, "deg", order = 4),
                p("offset", "OFFSET", 0f, 100f, 0f, "%", order = 6),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("VINTAGE", "OPTICAL", "BIAS", "HARMONIC"),
            typeColors = listOf(YELLOW, AMBER, ORANGE, GREEN),
            typeSlot = 18,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "delay", title = "ANALOG DELAY", short = "DELAY", code = "DL-4", accent = GREEN, cols = 3, weight = 1.04f,
            params = listOf(
                p("time", "TIME", 20f, 1500f, 380f, "ms", log = true),
                p("feedback", "FEEDBACK", 0f, 95f, 38f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("modulation", "MOD DEPTH", 0f, 100f, 20f, "%"),
                p("mix", "MIX", 0f, 100f, 32f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("DIGITAL", "ANALOG", "TAPE", "PING PONG", "REVERSE"),
            typeColors = listOf(GREEN, AMBER, ORANGE, CYAN, VIOLET),
            typeSlot = 6,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "tapeecho", title = "TAPE ECHO", short = "TAPE", code = "TE-7", accent = ORANGE, cols = 3, weight = 1.04f,
            params = listOf(
                p("time", "TIME", 40f, 1200f, 420f, "ms", log = true),
                p("flutter", "FLUTTER", 0f, 100f, 25f, "%"),
                p("feedback", "FEEDBACK", 0f, 95f, 38f, "%"),
                p("mix", "MIX", 0f, 100f, 30f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("SPACE", "RE-201", "WORN"),
            typeColors = listOf(CYAN, ORANGE, AMBER),
            typeSlot = 9,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "reverb", title = "HALL REVERB", short = "REV", code = "RV-7", accent = AMBER, cols = 2, weight = 0.86f,
            params = listOf(
                p("decay", "DECAY", 0.3f, 12f, 2.6f, "s", log = true, decimals = 2),
                p("predelay", "PRE-DELAY", 0f, 200f, 24f, "ms"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 28f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("HALL", "SPRING", "PLATE", "SHIMMER", "ROOM"),
            typeColors = listOf(CYAN, YELLOW, AMBER, VIOLET, GREEN),
            typeSlot = 7,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "spring", title = "SPRING REVERB", short = "SPRING", code = "SR-5", accent = YELLOW,
            cols = 3, weight = 0.98f,
            params = listOf(
                p("dwell", "DWELL", 0f, 100f, 45f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 28f, "%"),
                p("splash", "SPLASH", 0f, 100f, 30f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("TANK-1", "TANK-2", "VINTAGE"),
            typeColors = listOf(YELLOW, AMBER, ORANGE),
            typeSlot = 10,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "ringmod", title = "ZENM", short = "ZENM", code = "ZM-3", accent = VIOLET,
            cols = 3, weight = 0.98f,
            params = listOf(
                p("freq", "FREQUENCY", 20f, 4000f, 440f, "Hz", log = true, order = 3),
                p("mix", "MIX", 0f, 100f, 40f, "%", order = 6),
                p("tone", "TONE", 0f, 100f, 55f, "%", order = 5),
                p("rate", "RATE", 0.1f, 20f, 0.5f, "Hz", log = true, decimals = 1, order = 0),
                p("depth", "DEPTH", 0f, 100f, 0f, "%", order = 1),
                p("intensity", "INTENSITY", 0f, 100f, 0f, "%", order = 2),
                p("reso", "RESONANCE", 0f, 100f, 0f, "%", order = 4),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("SINE", "TRIANGLE", "SQUARE"),
            typeColors = listOf(GREEN, CYAN, VIOLET),
            typeSlot = 11,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "bitcrush", title = "BITCRUSHER LO-FI", short = "CRUSH", code = "BC-4", accent = RED,
            cols = 2, weight = 0.9f,
            params = listOf(
                p("bits", "BITS", 2f, 16f, 8f, "BIT"),
                p("rate", "SAMPLE RATE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 40f, "%"),
                p("filter", "FILTER", 0f, 100f, 50f, "%", primary = false),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("RETRO", "CRUSH", "TELEPHONE"),
            typeColors = listOf(AMBER, RED, CYAN),
            typeSlot = 12,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "eq7", title = "7-BAND GRAPHIC EQ", short = "EQ-7", code = "EQ-7", accent = CYAN,
            cols = 4, weight = 1.24f,
            params = listOf(
                p("b63", "63 Hz", 0f, 100f, 50f, "%"),
                p("b160", "160 Hz", 0f, 100f, 50f, "%"),
                p("b400", "400 Hz", 0f, 100f, 50f, "%"),
                p("b1k", "1 kHz", 0f, 100f, 50f, "%"),
                p("b2k5", "2.5 kHz", 0f, 100f, 50f, "%"),
                p("b6k3", "6.3 kHz", 0f, 100f, 50f, "%"),
                p("b12k", "12 kHz", 0f, 100f, 50f, "%"),
                p("level", "LEVEL", 0f, 100f, 50f, "%", primary = false),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "BASS", -12f, 12f, 0f, "dB"),
                p("strip2", "MID", -12f, 12f, 0f, "dB"),
                p("strip3", "AIR", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("level"),
        ),
        ModuleDef(
            id = "maximizer", title = "LIMITER MAXIMIZER", short = "LIMIT", code = "LM-1", accent = GREEN,
            cols = 2, weight = 0.9f,
            params = listOf(
                p("threshold", "THRESHOLD", -24f, 0f, -6f, "dB", decimals = 1),
                p("ceiling", "CEILING", -12f, 0f, -0.5f, "dB", decimals = 1),
                p("release", "RELEASE", 10f, 500f, 80f, "ms", log = true),
                p("gain", "GAIN", -12f, 24f, 0f, "dB", decimals = 1),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
                p("strip7", "AIR", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("SOFT", "TAPE", "BRICKWALL"),
            typeColors = listOf(CYAN, AMBER, RED),
            typeSlot = 13,
            mixIds = listOf("gain"),
        ),
        ModuleDef(
            id = "vibrato", title = "VIBRATO", short = "VIB", code = "VB-1", accent = CYAN,
            cols = 3, weight = 0.94f,
            params = listOf(
                p("rate", "RATE", 0.1f, 12f, 4.5f, "Hz", log = true, decimals = 1),
                p("depth", "DEPTH", 0f, 100f, 40f, "%"),
                p("shape", "SHAPE", 0f, 100f, 30f, "%"),
                p("stereo", "STEREO", 0f, 100f, 40f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
                p("strip5", "TREBLE", -12f, 12f, 0f, "dB"),
                p("strip6", "PRESENCE", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "rotary", title = "ROTARY SPEAKER", short = "ROTARY", code = "RT-2", accent = AMBER,
            cols = 3, weight = 1.08f,
            params = listOf(
                p("slow", "SLOW RATE", 0.2f, 2f, 0.8f, "Hz", log = true, decimals = 2),
                p("fast", "FAST RATE", 3f, 12f, 6.5f, "Hz", log = true, decimals = 1),
                p("accel", "ACCEL", 0f, 100f, 55f, "%"),
                p("depth", "DEPTH", 0f, 100f, 70f, "%"),
                p("balance", "BALANCE", 0f, 100f, 50f, "%"),
                p("width", "STEREO WIDTH", 0f, 100f, 60f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
            ),
            types = listOf("SLOW", "FAST", "BRAKE"),
            typeColors = listOf(CYAN, ORANGE, AMBER),
            typeSlot = 14,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "acoustic", title = "ACOUSTIC SIM", short = "ACOUSTIC", code = "AS-3", accent = GREEN,
            cols = 3, weight = 1.06f,
            params = listOf(
                p("body", "BODY", 0f, 100f, 50f, "%"),
                p("top", "TOP", 0f, 100f, 50f, "%"),
                p("reso", "RESO", 0f, 100f, 50f, "%"),
                p("brilliance", "BRILLIANCE", 0f, 100f, 50f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("level", "LEVEL", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
                p("strip0", "OUTPUT", -12f, 12f, 0f, "dB"),
                p("strip1", "LOW CUT", 0f, 100f, 0f, "%"),
                p("strip2", "HIGH CUT", 0f, 100f, 0f, "%"),
                p("strip3", "BASS", -12f, 12f, 0f, "dB"),
                p("strip4", "MID", -12f, 12f, 0f, "dB"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "global", title = "GLOBAL / MIX", short = "GLOBAL", code = "GL-1", accent = ORANGE, cols = 3,
            weight = 1.06f, alwaysOn = true,
            params = listOf(
                p("inputTrim", "INPUT TRIM", -24f, 24f, 0f, "dB", decimals = 1),
                p("masterVol", "MASTER VOL", 0f, 100f, 72f, "%"),
                p("mixBlend", "MIX / BLEND", 0f, 100f, 100f, "%"),
                p("phoneVol", "PHONES VOL", 0f, 100f, 60f, "%"),
                p("sendReturn", "SEND / RET", 0f, 100f, 50f, "%"),
            ),
            mixIds = listOf("masterVol", "mixBlend", "phoneVol", "sendReturn"),
        ),
    )

    val BY_ID: Map<String, ModuleDef> = ALL.associateBy { it.id }

    fun byId(id: String): ModuleDef = BY_ID.getValue(id)

    fun indexOf(moduleId: String): Int = ALL.indexOfFirst { it.id == moduleId }

    val GLOBAL: ModuleDef = byId("global")

    /** FX modules (everything the footswitches can toggle). */
    val FX_MODULES: List<ModuleDef> = ALL.filter { !it.alwaysOn }

    /**
     * The pedals, in chain order, twelve to a row: two full rows of the board.
     * Every one of them is a pedal a guitarist already knows - there is no second
     * cab sim and no ping-pong on top of the delay. The 30-module spec still has
     * four families to add (shimmer, cab IR, ping-pong, fx loop); they arrive with
     * their own DSP, not as a rename of an existing pedal.
     */
    val PEDALS: List<ModuleDef> = FX_MODULES

    /**
     * The pedalboard shows these twenty pedals, ten to a row, in this order. It is a
     * display order only: the DSP indexes pedals by their position in [ALL], so moving an
     * entry here never re-routes audio.
     */
    val BOARD: List<ModuleDef> = listOf(
        "comp", "wah", "swell", "booster", "drive", "dist", "fuzz", "preamp", "cab", "eq",
        "pitch", "harmonist", "chorus", "flanger", "phaser", "ringmod", "tremolo", "tapeecho",
        "reverb", "delay",
    ).map { id -> byId(id) }

    /**
     * Pedals whose DSP hands a stereo pair from stage to stage. They are pinned after
     * the mono lane: the EDIT screen can reorder the mono pedals, not these.
     */
    val STEREO_BUS: List<String> = listOf("vibrato", "rotary", "delay", "tapeecho", "reverb")

    /** The maximizer is the output stage and always closes the chain. */
    const val TAIL_ID = "maximizer"

    /**
     * The mono lane in the order the chain shipped with, mirrored by
     * `kDefaultChainOrder` in `dsp/Params.h`. Only these pedals can be moved.
     */
    val MONO_LANE: List<String> = listOf(
        "comp", "wah", "swell", "booster", "pitch", "harmonist", "drive", "dist", "fuzz",
        "preamp", "eq", "cab", "acoustic", "chorus", "flanger", "phaser", "tremolo",
        "ringmod", "bitcrush", "eq7", "spring",
    )

    /** Full factory order: mono lane, then the stereo bus, then the maximizer. */
    val DEFAULT_CHAIN: List<String> = MONO_LANE + STEREO_BUS + TAIL_ID

    /**
     * Keeps a stored order usable: known ids only, no duplicates, movable pedals in
     * the order the preset asked for, and the pinned tail always last.
     */
    fun sanitizeChain(order: List<String>): List<String> {
        val mono = order.filter { it in MONO_LANE }.distinct().toMutableList()
        MONO_LANE.filter { it !in mono }.forEach { mono += it }
        return mono + STEREO_BUS + TAIL_ID
    }

    /** Fourteen switches per row: the two rows carry every pedal on the board. */
    const val PEDALS_PER_ROW = 14

    val PEDAL_ROWS: List<List<ModuleDef>> = PEDALS.chunked(PEDALS_PER_ROW)

    fun pedalRow(index: Int): List<ModuleDef> = PEDAL_ROWS[index.coerceIn(0, PEDAL_ROWS.lastIndex)]

    fun pedalIndex(moduleId: String): Int =
        PEDALS.indexOfFirst { it.id == moduleId }.coerceAtLeast(0)

    /** What the knob deck shows: the selected pedal's console plus the global block. */
    fun deck(pedal: Int): List<ModuleDef> =
        listOf(PEDALS[pedal.coerceIn(0, PEDALS.lastIndex)], GLOBAL)

    /** Ten presets per bank; the shipped library fills 01-A .. 02-C. */
    val SLOTS = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J")

    const val BANK_COUNT = 2

    /**
     * Preset transport: the only place a preset is selected. The arrows walk the whole
     * library - every slot of every bank - so hundreds of presets scroll with two keys.
     */
    /** Noise gate: always processed, it must never be bypassed. */
    const val ALWAYS_ON_ID = "gate"

    fun isAlwaysOn(moduleId: String): Boolean = moduleId == ALWAYS_ON_ID

    /**
     * Footswitch row: ten pedals, each switch toggling its own module. The row index
     * is the board row (0 = top), so the switch under a pedal is always the pedal.
     */
    fun pedalFoot(row: Int): List<FootDef> =
        pedalRow(row).mapIndexed { i, m -> FootDef(m.id, FootKind.FX, m.short, moduleId = m.id, index = i) }
}
