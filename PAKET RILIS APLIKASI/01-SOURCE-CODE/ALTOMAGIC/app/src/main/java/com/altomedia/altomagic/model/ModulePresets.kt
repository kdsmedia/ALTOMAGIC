package com.altomedia.altomagic.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One stored console of a single pedal: its knob values and its mode. */
class ModulePreset(
    val name: String,
    val type: Int,
    val values: FloatArray,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("type", type)
        put("values", JSONArray().apply { values.forEach { put(it.toDouble()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): ModulePreset {
            val arr = obj.optJSONArray("values") ?: JSONArray()
            return ModulePreset(
                name = obj.optString("name"),
                type = obj.optInt("type", 0),
                values = FloatArray(arr.length()) { arr.optDouble(it, 0.0).toFloat() },
            )
        }
    }
}

/**
 * Per-pedal preset bank. Every pedal owns [SLOTS] consoles kept in
 * `SharedPreferences("altomagic")` under its module id, so loading one writes that
 * pedal's knobs and mode and leaves every other pedal untouched.
 */
class ModulePresetStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("altomagic", Context.MODE_PRIVATE)
    private val cache = HashMap<String, Array<ModulePreset?>>()

    fun slots(moduleId: String): List<ModulePreset?> = memory(moduleId).toList()

    fun slot(moduleId: String, index: Int): ModulePreset? = memory(moduleId).getOrNull(index)

    fun isEmpty(moduleId: String): Boolean = memory(moduleId).all { it == null }

    /** Copies the live values of [moduleId] into [index]; returns what was stored. */
    fun save(moduleId: String, index: Int, preset: Preset): ModulePreset? {
        if (index !in 0 until SLOTS) return null
        val def = Modules.byId(moduleId)
        val values = FloatArray(def.params.size) { preset.value(moduleId, it) }
        val saved = ModulePreset(SLOT_LABELS[index], preset.type(moduleId), values)
        val bank = memory(moduleId)
        bank[index] = saved
        persist(moduleId, bank)
        return saved
    }

    /** Writes a stored console back into [preset]; false when the slot is empty. */
    fun load(moduleId: String, index: Int, preset: Preset): Boolean {
        val saved = slot(moduleId, index) ?: return false
        val def = Modules.byId(moduleId)
        def.params.forEachIndexed { i, param ->
            preset.setValue(moduleId, i, saved.values.getOrNull(i) ?: param.default)
        }
        if (def.types != null) preset.setType(moduleId, saved.type)
        return true
    }

    fun clear(moduleId: String, index: Int) {
        if (index !in 0 until SLOTS) return
        val bank = memory(moduleId)
        bank[index] = null
        persist(moduleId, bank)
    }

    /** Drops every per-pedal console; returns how many slots held something. */
    fun clearAll(): Int {
        var removed = 0
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(KEY_PREFIX) }.forEach { key ->
            removed += decode(prefs.getString(key, null)).count { it != null }
            editor.remove(key)
        }
        editor.apply()
        cache.clear()
        return removed
    }

    private fun memory(moduleId: String): Array<ModulePreset?> =
        cache.getOrPut(moduleId) { decode(prefs.getString(key(moduleId), null)) }

    private fun decode(raw: String?): Array<ModulePreset?> {
        val bank = arrayOfNulls<ModulePreset>(SLOTS)
        if (raw == null) return bank
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until minOf(arr.length(), SLOTS)) {
                arr.optJSONObject(i)?.let { bank[i] = ModulePreset.fromJson(it) }
            }
        }
        return bank
    }

    private fun persist(moduleId: String, bank: Array<ModulePreset?>) {
        val arr = JSONArray()
        bank.forEach { arr.put(it?.toJson() ?: JSONObject.NULL) }
        prefs.edit().putString(key(moduleId), arr.toString()).apply()
    }

    companion object {
        const val SLOTS = 4
        val SLOT_LABELS = listOf("A", "B", "C", "D")
        private const val KEY_PREFIX = "modulePreset:"

        private fun key(moduleId: String) = "$KEY_PREFIX$moduleId"
    }
}
