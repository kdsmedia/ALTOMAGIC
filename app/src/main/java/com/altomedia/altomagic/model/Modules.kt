package com.altomedia.altomagic.model

import android.graphics.Color

/**
 * Single source of truth for the hardware panel: effect modules, their knobs and
 * the footswitch layout. Values are the physical units shown on the LCD.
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
    val accent: Int,
    val params: List<ParamDef>,
    val types: List<String>? = null,
    val typeColors: List<Int>? = null,
    val cols: Int = 3,
    val weight: Float = 1f,
    val alwaysOn: Boolean = false,
)

enum class FootKind { BANK_DOWN, BANK_UP, TUNER, TAP, SCENE, CTRL, FX, PRESET }

data class FootDef(
    val id: String,
    val kind: FootKind,
    val label: String,
    val moduleId: String? = null,
    val index: Int = 0,
)

object Modules {
    private fun p(id: String, label: String, min: Float, max: Float, default: Float, unit: String,
                  log: Boolean = false, decimals: Int = 0) =
        ParamDef(id, label, min, max, default, unit, log, decimals)

    val ALL: List<ModuleDef> = listOf(
        ModuleDef(
            id = "gate", title = "NOISE GATE", accent = Color.parseColor("#ffd166"), cols = 2, weight = 0.9f,
            params = listOf(
                p("threshold", "THRESHOLD", -70f, -20f, -55f, "dB"),
                p("decay", "DECAY", 10f, 500f, 120f, "ms", log = true),
                p("sens", "SENS", 0f, 100f, 55f, "%"),
            ),
        ),
        ModuleDef(
            id = "comp", title = "COMPRESSOR", accent = Color.parseColor("#ffd166"),
            params = listOf(
                p("threshold", "THRESHOLD", -60f, 0f, -24f, "dB"),
                p("ratio", "RATIO", 1f, 20f, 4f, ":1", decimals = 1),
                p("attack", "ATTACK", 0.1f, 100f, 8f, "ms", log = true, decimals = 1),
                p("release", "RELEASE", 10f, 1000f, 180f, "ms", log = true),
                p("level", "LEVEL", 0f, 100f, 50f, "%"),
            ),
        ),
        ModuleDef(
            id = "drive", title = "DRIVE / DISTORTION", accent = Color.parseColor("#ff7b00"),
            params = listOf(
                p("gain", "GAIN", 0f, 100f, 45f, "%"),
                p("bass", "BASS", 0f, 100f, 50f, "%"),
                p("middle", "MIDDLE", 0f, 100f, 52f, "%"),
                p("treble", "TREBLE", 0f, 100f, 55f, "%"),
                p("presence", "PRESENCE", 0f, 100f, 40f, "%"),
                p("volume", "VOLUME", 0f, 100f, 60f, "%"),
            ),
            types = listOf("TUBE OD", "CLASSIC DIST", "FUZZ", "HIGH-GAIN"),
            typeColors = listOf(
                Color.parseColor("#ffd166"), Color.parseColor("#ff7b00"),
                Color.parseColor("#e04b4b"), Color.parseColor("#9b51e0"),
            ),
        ),
        ModuleDef(
            id = "amp", title = "AMP / PREAMP", accent = Color.parseColor("#ff7b00"), cols = 4, weight = 1.26f,
            params = listOf(
                p("drive", "DRIVE", 0f, 100f, 48f, "%"),
                p("bass", "BASS", 0f, 100f, 50f, "%"),
                p("mid", "MID", 0f, 100f, 50f, "%"),
                p("treble", "TREBLE", 0f, 100f, 55f, "%"),
                p("master", "MASTER", 0f, 100f, 62f, "%"),
                p("sag", "SAG", 0f, 100f, 35f, "%"),
                p("bias", "BIAS", 0f, 100f, 50f, "%"),
            ),
            types = listOf("CLEAN", "CRUNCH", "LEAD", "MODERN"),
            typeColors = listOf(
                Color.parseColor("#00e5ff"), Color.parseColor("#ffd166"),
                Color.parseColor("#ff7b00"), Color.parseColor("#b06bff"),
            ),
        ),
        ModuleDef(
            id = "mod", title = "MODULATION", accent = Color.parseColor("#5cff8a"),
            params = listOf(
                p("speed", "SPEED", 0.05f, 10f, 0.8f, "Hz", log = true, decimals = 2),
                p("depth", "DEPTH", 0f, 100f, 55f, "%"),
                p("width", "WIDTH", 0f, 100f, 60f, "%"),
                p("regen", "REGEN", 0f, 100f, 30f, "%"),
                p("mix", "MIX", 0f, 100f, 45f, "%"),
            ),
            types = listOf("CHORUS", "FLANGER", "PHASER", "TREMOLO"),
            typeColors = listOf(
                Color.parseColor("#5cff8a"), Color.parseColor("#b06bff"),
                Color.parseColor("#00e5ff"), Color.parseColor("#ffb02e"),
            ),
        ),
        ModuleDef(
            id = "delay", title = "DELAY", accent = Color.parseColor("#5cff8a"),
            params = listOf(
                p("time", "TIME", 20f, 1500f, 380f, "ms", log = true),
                p("feedback", "FEEDBACK", 0f, 95f, 38f, "%"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("modulation", "MOD DEPTH", 0f, 100f, 20f, "%"),
                p("mix", "MIX", 0f, 100f, 32f, "%"),
            ),
            types = listOf("DIGITAL", "ANALOG", "TAPE"),
            typeColors = listOf(
                Color.parseColor("#5cff8a"), Color.parseColor("#ffd166"),
                Color.parseColor("#ff7b00"),
            ),
        ),
        ModuleDef(
            id = "reverb", title = "REVERB", accent = Color.parseColor("#ffd166"), cols = 2, weight = 0.9f,
            params = listOf(
                p("decay", "DECAY", 0.3f, 12f, 2.6f, "s", log = true, decimals = 2),
                p("predelay", "PRE-DELAY", 0f, 200f, 24f, "ms"),
                p("tone", "TONE", 0f, 100f, 55f, "%"),
                p("mix", "MIX", 0f, 100f, 28f, "%"),
            ),
            types = listOf("HALL", "SPRING", "PLATE", "SHIMMER"),
            typeColors = listOf(
                Color.parseColor("#00e5ff"), Color.parseColor("#ffb02e"),
                Color.parseColor("#ffd166"), Color.parseColor("#b06bff"),
            ),
        ),
        ModuleDef(
            id = "wah", title = "AUTO-WAH / ENVELOPE FILTER", accent = Color.parseColor("#ff7b00"),
            params = listOf(
                p("sens", "SENS", 0f, 100f, 55f, "%"),
                p("attack", "ATTACK", 1f, 200f, 12f, "ms", log = true),
                p("decay", "DECAY", 20f, 800f, 220f, "ms", log = true),
                p("freq", "FREQ", 200f, 2000f, 600f, "Hz", log = true),
                p("reso", "RESO", 0.5f, 12f, 4.5f, "Q", decimals = 1),
            ),
        ),
        ModuleDef(
            id = "global", title = "GLOBAL / MIX", accent = Color.parseColor("#ff7b00"), weight = 1.06f,
            alwaysOn = true,
            params = listOf(
                p("inputTrim", "INPUT TRIM", -24f, 24f, 0f, "dB", decimals = 1),
                p("masterVol", "MASTER VOL", 0f, 100f, 72f, "%"),
                p("mixBlend", "MIX / BLEND", 0f, 100f, 100f, "%"),
                p("phoneVol", "PHONES VOL", 0f, 100f, 60f, "%"),
                p("sendReturn", "SEND / RET", 0f, 100f, 50f, "%"),
            ),
        ),
    )

    val BY_ID: Map<String, ModuleDef> = ALL.associateBy { it.id }

    fun byId(id: String): ModuleDef = BY_ID.getValue(id)

    /** Modules driven by the eight FX footswitches (GLOBAL is always on). */
    val FX_MODULES: List<ModuleDef> = ALL.filter { !it.alwaysOn }

    val SLOTS = listOf("A", "B", "C", "D", "E", "F")

    const val BANK_COUNT = 99

    val TOP_FOOT: List<FootDef> = buildList {
        add(FootDef("bankDown", FootKind.BANK_DOWN, "BANK DOWN"))
        add(FootDef("bankUp", FootKind.BANK_UP, "BANK UP"))
        add(FootDef("tuner", FootKind.TUNER, "TUNER"))
        add(FootDef("tap", FootKind.TAP, "TAP TEMPO"))
        for (i in 1..4) add(FootDef("scene$i", FootKind.SCENE, "SCENE $i", index = i - 1))
        for (i in 1..4) add(FootDef("ctrl$i", FootKind.CTRL, "CTRL $i", index = i - 1))
    }

    val BOTTOM_FOOT: List<FootDef> = buildList {
        FX_MODULES.forEachIndexed { i, m ->
            add(FootDef("fx${i + 1}", FootKind.FX, "FX ${i + 1}", moduleId = m.id, index = i))
        }
        SLOTS.forEachIndexed { i, s ->
            add(FootDef("preset$s", FootKind.PRESET, "PRESET $s", index = i))
        }
    }
}
