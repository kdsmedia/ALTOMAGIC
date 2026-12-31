package com.altomedia.altomagic.model

import org.json.JSONArray
import org.json.JSONObject

/** One of the 594 preset slots: knob values, module on/off state, types and scenes. */
class Preset(
    var bank: Int,
    var slot: Int,
    var name: String,
    var genre: String = "",
    var tags: List<String> = emptyList(),
    var tempo: Float = 96f,
    var curated: Boolean = false,
    /** Master trim for this patch, in dB (see [PresetLevels]). */
    var trimDb: Float = 0f,
    val values: MutableMap<String, FloatArray> = HashMap(),
    val on: MutableMap<String, Boolean> = HashMap(),
    val types: MutableMap<String, Int> = HashMap(),
    val scenes: MutableList<BooleanArray> = MutableList(4) { defaultScene(it) },
    /** Signal order of the pedals; see [Modules.sanitizeChain]. */
    var chainOrder: List<String> = Modules.DEFAULT_CHAIN,
) {
    val slotLabel: String get() = "%02d-%s".format(bank, Modules.SLOTS[slot])

    fun value(moduleId: String, index: Int): Float {
        val def = Modules.byId(moduleId)
        val param = def.params[index]
        val stored = values[moduleId]?.getOrNull(index) ?: return param.default
        return param.migrate(stored)
    }

    fun setValue(moduleId: String, index: Int, value: Float) {
        val def = Modules.byId(moduleId)
        val stored = values[moduleId]
        val arr = if (stored == null || stored.size < def.slotCount) {
            // Presets saved before a module gained parameters - or before the console
            // carried the studio strip - keep working: pad with the factory values
            // instead of dropping writes to the new knobs.
            FloatArray(def.slotCount) { i -> stored?.getOrNull(i) ?: def.defaultAt(i) }
                .also { values[moduleId] = it }
        } else {
            stored
        }
        val param = def.params.getOrNull(index)
            ?: def.stripParams.getOrNull(index - def.params.size)
            ?: return
        if (index in arr.indices) arr[index] = value.coerceIn(param.min, param.max)
    }

    /** The global block and the noise gate are always in the chain. */
    fun isOn(moduleId: String): Boolean =
        moduleId == "global" || Modules.isAlwaysOn(moduleId) || (on[moduleId] ?: false)

    fun setOn(moduleId: String, enabled: Boolean) {
        if (moduleId == "global" || Modules.isAlwaysOn(moduleId)) return
        on[moduleId] = enabled
    }

    fun type(moduleId: String): Int = types[moduleId] ?: 0

    fun setType(moduleId: String, index: Int) {
        val def = Modules.byId(moduleId)
        val count = def.types?.size ?: return
        types[moduleId] = index.coerceIn(0, count - 1)
    }

    fun typeName(moduleId: String): String {
        val def = Modules.byId(moduleId)
        return def.types?.getOrNull(type(moduleId)) ?: def.title
    }

    fun copy(): Preset = Preset(
        bank = bank,
        slot = slot,
        name = name,
        genre = genre,
        tags = tags.toList(),
        tempo = tempo,
        curated = curated,
        trimDb = trimDb,
        values = values.mapValues { it.value.copyOf() }.toMutableMap(),
        on = on.toMutableMap(),
        types = types.toMutableMap(),
        scenes = scenes.map { it.copyOf() }.toMutableList(),
        chainOrder = chainOrder.toList(),
    )

    /** Copies the musical state (knobs, on/off, types) of [other] into this preset. */
    fun loadFrom(other: Preset) {
        values.clear()
        other.values.forEach { (k, v) -> values[k] = v.copyOf() }
        on.clear()
        on.putAll(other.on)
        types.clear()
        types.putAll(other.types)
        scenes.clear()
        scenes.addAll(other.scenes.map { it.copyOf() })
        chainOrder = other.chainOrder.toList()
        tempo = other.tempo
        trimDb = other.trimDb
        name = other.name
        genre = other.genre
        tags = other.tags.toList()
    }

    fun applyScene(index: Int) {
        val scene = scenes.getOrNull(index) ?: return
        Modules.ALL.forEachIndexed { i, m ->
            if (i < scene.size && !m.alwaysOn) on[m.id] = scene[i]
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("bank", bank)
        put("slot", slot)
        put("name", name)
        put("genre", genre)
        put("tags", JSONArray(tags))
        put("tempo", tempo.toDouble())
        put("curated", curated)
        put("trimDb", trimDb.toDouble())
        put("params", JSONObject().apply {
            values.forEach { (id, arr) ->
                put(id, JSONArray().apply { arr.forEach { put(it.toDouble()) } })
            }
        })
        put("on", JSONObject().apply { on.forEach { (k, v) -> put(k, v) } })
        put("types", JSONObject().apply { types.forEach { (k, v) -> put(k, v) } })
        put("chain", JSONArray(chainOrder))
        put("scenes", JSONArray().apply {
            scenes.forEach { scene -> put(JSONArray().apply { scene.forEach { put(it) } }) }
        })
    }

    companion object {
        private fun defaultScene(index: Int): BooleanArray = BooleanArray(Modules.ALL.size) { i ->
            val id = Modules.ALL[i].id
            when (id) {
                "global", "gate", "preamp", "cab" -> true
                "drive", "dist" -> index != 2
                "comp", "chorus", "delay" -> index == 1 || index == 3
                "reverb" -> index != 0
                else -> false
            }
        }

        fun blank(bank: Int = 1, slot: Int = 0, name: String = "INIT PATCH"): Preset {
            val preset = Preset(bank, slot, name, genre = "User", tags = listOf("init"))
            Modules.ALL.forEach { m ->
                preset.values[m.id] = FloatArray(m.slotCount) { m.defaultAt(it) }
                preset.on[m.id] = m.alwaysOn || m.id in setOf("gate", "preamp", "cab", "reverb")
                preset.types[m.id] = 0
            }
            return preset
        }

        fun fromJson(obj: JSONObject): Preset {
            val preset = Preset(
                bank = obj.optInt("bank", 1),
                slot = obj.optInt("slot", 0),
                name = obj.optString("name", "PRESET"),
                genre = obj.optString("genre", ""),
                tempo = obj.optDouble("tempo", 96.0).toFloat(),
                curated = obj.optBoolean("curated", false),
                trimDb = obj.optDouble("trimDb", 0.0).toFloat(),
            )
            // Every module starts at its factory values so presets written before a
            // module (or a new knob) existed still load with a complete value map.
            Modules.ALL.forEach { m ->
                preset.values[m.id] = FloatArray(m.slotCount) { m.defaultAt(it) }
            }
            obj.optJSONArray("tags")?.let { arr ->
                preset.tags = (0 until arr.length()).map { arr.optString(it) }
            }
            obj.optJSONObject("params")?.let { params ->
                Modules.ALL.forEach { m ->
                    val node = params.opt(m.id) ?: m.legacyIds.firstNotNullOfOrNull { params.opt(it) }
                    when (node) {
                        is JSONArray -> preset.values[m.id] = FloatArray(m.slotCount) { i ->
                            if (i < node.length()) node.optDouble(i).toFloat() else m.defaultAt(i)
                        }
                        is JSONObject -> preset.values[m.id] = FloatArray(m.slotCount) { i ->
                            val own = m.params.getOrNull(i) ?: return@FloatArray m.defaultAt(i)
                            node.optDouble(own.id, own.default.toDouble()).toFloat()
                        }
                        else -> Unit
                    }
                }
            }
            obj.optJSONObject("on")?.let { onObj ->
                Modules.ALL.forEach { m ->
                    val key = if (onObj.has(m.id)) m.id else m.legacyIds.firstOrNull { onObj.has(it) }
                    if (key != null) preset.on[m.id] = onObj.optBoolean(key)
                }
            }
            obj.optJSONObject("types")?.let { typeObj ->
                Modules.ALL.forEach { m ->
                    val key = if (typeObj.has(m.id)) m.id else m.legacyIds.firstOrNull { typeObj.has(it) }
                    if (key != null) preset.types[m.id] = typeObj.optInt(key)
                }
            }
            obj.optJSONArray("chain")?.let { arr ->
                preset.chainOrder = Modules.sanitizeChain((0 until arr.length()).map { arr.optString(it) })
            }
            obj.optJSONArray("scenes")?.let { arr ->
                for (i in 0 until minOf(4, arr.length())) {
                    val sceneArr = arr.optJSONArray(i) ?: continue
                    preset.scenes[i] = BooleanArray(Modules.ALL.size) { s ->
                        s < sceneArr.length() && sceneArr.optBoolean(s)
                    }
                }
            }
            return preset
        }
    }
}
