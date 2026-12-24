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

    fun format(value: Float): String {
        val body = when (decimals) {
            0 -> Math.round(value).toString()
            1 -> String.format("%.1f", value)
            else -> String.format("%.2f", value)
        }
        return when (unit) {
            "%" -> "$body %"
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
    val primaryParams: List<ParamDef> get() = params.filter { it.primary }
    val mixIndex: Int get() = params.indexOfFirst { it.id == "mix" }
    val mixParams: List<ParamDef> get() = params.filter { it.id in mixIds }
    val otherParams: List<ParamDef> get() = params.filter { it.id !in mixIds }
    fun indexOfParam(param: ParamDef): Int = params.indexOf(param)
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
    ) = ParamDef(id, label, min, max, default, unit, log, decimals, primary)

    /** Module order == C++ ModuleIndex order in dsp/Params.h. */
    val ALL: List<ModuleDef> = listOf(
        ModuleDef(
            // Always in the chain and always on, so its potentiometers live in the
            // strip under POWER instead of taking a deck plate.
            id = "gate", title = "NOISE GATE", short = "GATE", code = "NG-9", accent = AMBER, cols = 3,
            weight = 0.86f, alwaysOn = true,
            params = listOf(
                p("threshold", "THRESHOLD", -70f, -20f, -55f, "dB"),
                p("decay", "DECAY", 10f, 500f, 120f, "ms", log = true),
                p("sens", "SENS", 0f, 100f, 55f, "%"),
                p("attack", "ATTACK", 0.2f, 50f, 5f, "ms", log = true, decimals = 1, primary = false),
                p("hold", "HOLD", 0f, 400f, 60f, "ms", primary = false),
                p("depth", "DEPTH", 0f, 100f, 100f, "%", primary = false),
            ),
        ),
        ModuleDef(
            id = "comp", title = "COMPRESSOR", short = "COMP", code = "CP-2", accent = AMBER, cols = 3, weight = 1f,
            params = listOf(
                p("threshold", "THRESHOLD", -60f, 0f, -24f, "dB"),
                p("ratio", "RATIO", 1f, 20f, 4f, ":1", decimals = 1),
                p("attack", "ATTACK", 0.1f, 100f, 8f, "ms", log = true, decimals = 1),
                p("release", "RELEASE", 10f, 1000f, 180f, "ms", log = true),
                p("level", "LEVEL", 0f, 100f, 50f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "wah", title = "AUTO WAH", short = "WAH", code = "AW-1", accent = ORANGE, cols = 3, weight = 1.04f,
            params = listOf(
                p("sens", "SENS", 0f, 100f, 55f, "%"),
                p("attack", "ATTACK", 1f, 200f, 12f, "ms", log = true),
                p("decay", "DECAY", 20f, 800f, 220f, "ms", log = true),
                p("freq", "FREQ", 200f, 2000f, 600f, "Hz", log = true),
                p("reso", "RESO", 0.5f, 12f, 4.5f, "Q", decimals = 1),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "swell", title = "SLOW GEAR", short = "SWELL", code = "SG-1", accent = CYAN, cols = 3, weight = 0.96f,
            params = listOf(
                p("sens", "SENS", 0f, 100f, 55f, "%"),
                p("attack", "ATTACK", 5f, 500f, 120f, "ms", log = true),
                p("curve", "CURVE", 0f, 100f, 40f, "%"),
                p("level", "LEVEL", 0f, 100f, 60f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "booster", title = "CLEAN BOOST", short = "BOOST", code = "CB-0", accent = YELLOW, cols = 2, weight = 0.86f,
            params = listOf(
                p("gain", "GAIN", -12f, 24f, 12f, "dB", decimals = 1),
                p("tone", "TONE", 0f, 100f, 50f, "%"),
                p("level", "LEVEL", 0f, 100f, 60f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
            ),
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "drive", title = "TUBE DRIVER", short = "DRIVE", code = "OD-1", accent = ORANGE, cols = 3, weight = 1.1f,
            params = listOf(
                p("gain", "GAIN", 0f, 100f, 45f, "%"),
                p("bass", "BASS", 0f, 100f, 50f, "%"),
                p("middle", "MIDDLE", 0f, 100f, 52f, "%"),
                p("treble", "TREBLE", 0f, 100f, 55f, "%"),
                p("presence", "PRESENCE", 0f, 100f, 40f, "%"),
                p("volume", "VOLUME", 0f, 100f, 60f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            types = listOf("TUBE OD", "CLASSIC", "FUZZ", "HIGH-GAIN"),
            typeColors = listOf(AMBER, ORANGE, RED, VIOLET),
            typeSlot = 0,
            mixIds = listOf("volume", "mix"),
        ),
        ModuleDef(
            id = "dist", title = "HI-GAIN DIST", short = "DIST", code = "DS-3", accent = ORANGE, cols = 3, weight = 0.96f,
            params = listOf(
                p("gain", "GAIN", 0f, 100f, 60f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("bite", "BITE", 0f, 100f, 45f, "%"),
                p("level", "LEVEL", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            types = listOf("CLASSIC", "MODERN", "METAL"),
            typeColors = listOf(ORANGE, AMBER, RED),
            typeSlot = 2,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "fuzz", title = "VINTAGE FUZZ", short = "FUZZ", code = "FZ-4", accent = RED, cols = 3, weight = 0.96f,
            params = listOf(
                p("gain", "GAIN", 0f, 100f, 62f, "%"),
                p("bias", "BIAS", 0f, 100f, 45f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("level", "LEVEL", 0f, 100f, 50f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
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
                p("gain", "GAIN", 0f, 100f, 48f, "%"),
                p("bass", "BASS", 0f, 100f, 50f, "%"),
                p("middle", "MIDDLE", 0f, 100f, 50f, "%"),
                p("treble", "TREBLE", 0f, 100f, 55f, "%"),
                p("level", "LEVEL", 0f, 100f, 62f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            types = listOf("VINTAGE", "CLEAN", "HOT"),
            typeColors = listOf(AMBER, CYAN, ORANGE),
            typeSlot = 1,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "cab", title = "SPEAKER CAB", short = "CAB", code = "CB-1", accent = AMBER, cols = 3, weight = 1.04f,
            params = listOf(
                p("lowcut", "LOW CUT", 40f, 300f, 80f, "Hz", log = true),
                p("highcut", "HIGH CUT", 2000f, 12000f, 6500f, "Hz", log = true),
                p("presence", "PRESENCE", 0f, 100f, 45f, "%"),
                p("reso", "RESO", 0f, 100f, 40f, "%"),
                p("mic", "MIC POS", 0f, 100f, 35f, "%"),
                p("level", "LEVEL", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            types = listOf("4x12", "2x12", "1x12", "COMBO"),
            typeColors = listOf(AMBER, ORANGE, CYAN, GREEN),
            typeSlot = 4,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "eq", title = "3-BAND EQ", short = "EQ", code = "EQ-3", accent = CYAN, cols = 4, weight = 1.16f,
            params = listOf(
                p("bass", "BASS", 0f, 100f, 50f, "%"),
                p("lowmid", "LOW MID", 0f, 100f, 50f, "%"),
                p("mid", "MID", 0f, 100f, 50f, "%"),
                p("highmid", "HI MID", 0f, 100f, 50f, "%"),
                p("treble", "TREBLE", 0f, 100f, 50f, "%"),
                p("freq", "MID FREQ", 200f, 4000f, 1000f, "Hz", log = true),
                p("q", "MID Q", 0.3f, 8f, 0.9f, "Q", decimals = 1, primary = false),
                p("level", "LEVEL", 0f, 100f, 50f, "%", primary = false),
            ),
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
                p("rate", "RATE", 0.05f, 8f, 0.8f, "Hz", log = true, decimals = 2),
                p("depth", "DEPTH", 0f, 100f, 55f, "%"),
                p("width", "WIDTH", 0f, 100f, 60f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 45f, "%"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "flanger", title = "JET FLANGER", short = "FLANGER", code = "FL-6", accent = VIOLET, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.05f, 8f, 0.25f, "Hz", log = true, decimals = 2),
                p("depth", "DEPTH", 0f, 100f, 50f, "%"),
                p("feedback", "FEEDBACK", 0f, 95f, 35f, "%"),
                p("manual", "MANUAL", 0f, 100f, 45f, "%"),
                p("mix", "MIX", 0f, 100f, 45f, "%"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "phaser", title = "PHASE SHIFTER", short = "PHASER", code = "PH-7", accent = CYAN, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.05f, 8f, 0.4f, "Hz", log = true, decimals = 2),
                p("depth", "DEPTH", 0f, 100f, 60f, "%"),
                p("feedback", "FEEDBACK", 0f, 90f, 30f, "%"),
                p("stages", "STAGES", 4f, 8f, 4f, "ST"),
                p("mix", "MIX", 0f, 100f, 50f, "%"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "tremolo", title = "STEREO TREMOLO", short = "TREM", code = "TR-8", accent = YELLOW, cols = 3, weight = 0.98f,
            params = listOf(
                p("rate", "RATE", 0.1f, 14f, 4f, "Hz", log = true, decimals = 1),
                p("depth", "DEPTH", 0f, 100f, 55f, "%"),
                p("shape", "SHAPE", 0f, 100f, 30f, "%"),
                p("stereo", "STEREO", 0f, 100f, 40f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%"),
            ),
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "ringmod", title = "RING MODULATOR", short = "RING", code = "RM-3", accent = RED, cols = 2, weight = 0.86f,
            params = listOf(
                p("freq", "FREQ", 20f, 4000f, 220f, "Hz", log = true),
                p("tone", "TONE", 0f, 100f, 50f, "%"),
                p("mix", "MIX", 0f, 100f, 40f, "%"),
            ),
            types = listOf("SINE", "TRIANGLE", "SQUARE"),
            typeColors = listOf(CYAN, GREEN, RED),
            typeSlot = 9,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "bitcrush", title = "BITCRUSH LO-FI", short = "CRUSH", code = "BC-4", accent = VIOLET, cols = 2, weight = 0.86f,
            params = listOf(
                p("bits", "BITS", 3f, 16f, 8f, "ST"),
                p("rate", "RATE", 1f, 48f, 12f, "kHz", decimals = 1),
                p("tone", "TONE", 0f, 100f, 50f, "%"),
                p("mix", "MIX", 0f, 100f, 35f, "%"),
            ),
            types = listOf("RETRO", "CRUSH", "TELEPHONE"),
            typeColors = listOf(AMBER, RED, CYAN),
            typeSlot = 10,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "delay", title = "ANALOG DELAY", short = "DLY", code = "DL-4", accent = GREEN, cols = 3, weight = 1.04f,
            params = listOf(
                p("time", "TIME", 20f, 1500f, 380f, "ms", log = true),
                p("feedback", "FEEDBACK", 0f, 95f, 38f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("modulation", "MOD DEPTH", 0f, 100f, 20f, "%"),
                p("mix", "MIX", 0f, 100f, 32f, "%"),
            ),
            types = listOf("DIGITAL", "ANALOG", "TAPE"),
            typeColors = listOf(GREEN, AMBER, ORANGE),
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
            ),
            types = listOf("SPACE", "RE-201", "WORN"),
            typeColors = listOf(CYAN, ORANGE, AMBER),
            typeSlot = 11,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "pingpong", title = "PING-PONG DELAY", short = "PINGPONG", code = "PP-8", accent = GREEN,
            cols = 3, weight = 1.04f,
            params = listOf(
                p("time", "TIME", 40f, 1200f, 380f, "ms", log = true),
                p("feedback", "FEEDBACK", 0f, 95f, 40f, "%"),
                p("spread", "SPREAD", 0f, 100f, 65f, "%"),
                p("mix", "MIX", 0f, 100f, 30f, "%"),
            ),
            types = listOf("STEREO", "SYNC", "WIDE"),
            typeColors = listOf(GREEN, CYAN, VIOLET),
            typeSlot = 12,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "reverb", title = "HALL REVERB", short = "REV", code = "RV-7", accent = AMBER, cols = 2, weight = 0.86f,
            params = listOf(
                p("decay", "DECAY", 0.3f, 12f, 2.6f, "s", log = true, decimals = 2),
                p("predelay", "PRE-DELAY", 0f, 200f, 24f, "ms"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 28f, "%"),
            ),
            types = listOf("HALL", "SPRING", "PLATE", "SHIMMER"),
            typeColors = listOf(CYAN, YELLOW, AMBER, VIOLET),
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
            ),
            types = listOf("TANK-1", "TANK-2", "VINTAGE"),
            typeColors = listOf(YELLOW, AMBER, ORANGE),
            typeSlot = 13,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "shimmer", title = "SHIMMER REVERB", short = "SHIMMER", code = "SH-6", accent = VIOLET,
            cols = 3, weight = 0.98f,
            params = listOf(
                p("decay", "DECAY", 0f, 100f, 60f, "%"),
                p("shimmer", "SHIMMER", 0f, 100f, 45f, "%"),
                p("mix", "MIX", 0f, 100f, 30f, "%"),
                p("lowcut", "LOW CUT", 20f, 400f, 120f, "Hz", log = true, primary = false),
            ),
            types = listOf("OCT-UP", "FIFTH", "DUAL"),
            typeColors = listOf(VIOLET, CYAN, GREEN),
            typeSlot = 14,
            mixIds = listOf("mix"),
        ),
        ModuleDef(
            id = "ir", title = "CAB IR LOADER", short = "IR", code = "IR-9", accent = CYAN, cols = 3, weight = 1f,
            params = listOf(
                p("lowcut", "LOW CUT", 40f, 300f, 70f, "Hz", log = true),
                p("highcut", "HIGH CUT", 2500f, 12000f, 5200f, "Hz", log = true),
                p("level", "LEVEL", 0f, 100f, 75f, "%"),
                p("mix", "MIX", 0f, 100f, 100f, "%", primary = false),
            ),
            types = listOf("1X12", "2X12", "4X12"),
            typeColors = listOf(CYAN, GREEN, AMBER),
            typeSlot = 15,
            mixIds = listOf("level", "mix"),
        ),
        ModuleDef(
            id = "eq7", title = "7-BAND GRAPHIC EQ", short = "EQ7", code = "EQ-7", accent = CYAN, cols = 4, weight = 1.16f,
            params = listOf(
                p("b63", "63 Hz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b160", "160 Hz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b400", "400 Hz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b1k", "1 kHz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b25k", "2.5 kHz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b63k", "6.3 kHz", -12f, 12f, 0f, "dB", decimals = 1),
                p("b12k", "12 kHz", -12f, 12f, 0f, "dB", decimals = 1),
                p("level", "LEVEL", 0f, 100f, 50f, "%", primary = false),
            ),
            mixIds = listOf("level"),
        ),
        ModuleDef(
            id = "limiter", title = "LIMITER MAXIMIZER", short = "LIMIT", code = "LM-1", accent = AMBER,
            cols = 3, weight = 1f,
            params = listOf(
                p("threshold", "THRESHOLD", -24f, 0f, -6f, "dB"),
                p("ceiling", "CEILING", -6f, 0f, -1f, "dB", decimals = 1),
                p("release", "RELEASE", 20f, 500f, 120f, "ms", log = true),
                p("gain", "GAIN", 0f, 24f, 0f, "dB", decimals = 1),
            ),
            types = listOf("SOFT", "TAPE", "BRICKWALL"),
            typeColors = listOf(CYAN, AMBER, ORANGE),
            typeSlot = 16,
            mixIds = listOf("gain"),
        ),
        ModuleDef(
            id = "sendret", title = "FX SEND / RETURN", short = "SEND", code = "FX-0", accent = AMBER,
            cols = 3, weight = 1f,
            params = listOf(
                p("send", "SEND", 0f, 100f, 100f, "%"),
                p("return", "RETURN", 0f, 100f, 100f, "%"),
                p("blend", "BLEND", 0f, 100f, 100f, "%"),
                p("phase", "PHASE", 0f, 100f, 0f, "%", primary = false),
            ),
            types = listOf("SERIES", "PARALLEL", "SAFE"),
            typeColors = listOf(AMBER, CYAN, GREEN),
            typeSlot = 17,
            mixIds = listOf("send", "return", "blend"),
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

    /** Looks up a module by current or legacy preset id. */
    fun byAnyId(id: String): ModuleDef? =
        BY_ID[id] ?: ALL.firstOrNull { id in it.legacyIds }

    fun indexOf(moduleId: String): Int = ALL.indexOfFirst { it.id == moduleId }

    val GLOBAL: ModuleDef = byId("global")

    /** FX modules (everything the footswitches can toggle). */
    val FX_MODULES: List<ModuleDef> = ALL.filter { !it.alwaysOn }

    /**
     * Module decks: 7 FX plates per page. The 28 FX blocks divide evenly, so every
     * page (and every footswitch row) looks the same instead of leaving a short
     * page at the end.
     */
    val PAGES: List<List<ModuleDef>> = FX_MODULES.chunked(7)

    val PAGE_COUNT: Int get() = PAGES.size

    fun page(index: Int): List<ModuleDef> = PAGES[index.coerceIn(0, PAGES.size - 1)]

    /** Ten presets per bank, so the shipped library is 20 banks x 10 = 200. */
    val SLOTS = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J")

    const val BANK_COUNT = 20

    /**
     * Upper foot row. TUNER and TEMPO are not here: they are panel keys beside the
     * display, where they are reachable without bending down.
     */
    val TOP_FOOT: List<FootDef> = buildList {
        add(FootDef("bankDown", FootKind.BANK_DOWN, "BANK DOWN"))
        add(FootDef("bankUp", FootKind.BANK_UP, "BANK UP"))
        for (i in 1..4) add(FootDef("scene$i", FootKind.SCENE, "SCENE $i", index = i - 1))
        for (i in 1..4) add(FootDef("ctrl$i", FootKind.CTRL, "CTRL $i", index = i - 1))
    }

    /**
     * Preset transport: the only place a preset is selected. The arrows walk the whole
     * library - every slot of every bank - so hundreds of presets scroll with two keys.
     */
    /** Noise gate: always processed, it must never be bypassed. */
    const val ALWAYS_ON_ID = "gate"

    fun isAlwaysOn(moduleId: String): Boolean = moduleId == ALWAYS_ON_ID

    val PRESET_TRANSPORT: List<FootDef> = listOf(
        FootDef("presetPrev", FootKind.PRESET_PREV, "◀"),
        FootDef("presetOff", FootKind.PRESET_OFF, "OFF"),
        FootDef("presetNext", FootKind.PRESET_NEXT, "▶"),
    )

    /** Eight FX switches follow the visible deck page. */
    fun fxFoot(pageIndex: Int): List<FootDef> =
        page(pageIndex).mapIndexed { i, m -> FootDef("fx${i + 1}", FootKind.FX, "FX ${i + 1}", moduleId = m.id, index = i) }

    /**
     * The preset transport lives under the LCD now, so the foot rows only carry the FX
     * switches. [PRESET_TRANSPORT] stays as the single source of the transport ids.
     */
    fun bottomFoot(pageIndex: Int): List<FootDef> = fxFoot(pageIndex)
}
