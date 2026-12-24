package com.altomedia.altomagic.model

import android.content.Context
import org.json.JSONArray
import java.util.Locale

/**
 * Serves the 200 shipped presets ([CuratedPresets]) and keeps user edits and
 * favourites on disk. A user preset overrides the shipped one in its slot; the
 * shipped bank is never mutated, so "reset" is just dropping the override.
 */
class PresetRepository(private val context: Context) {

    private val shipped: List<Preset> = CuratedPresets.build()
    private val userPresets = HashMap<String, Preset>()
    private val favourites = HashSet<String>()
    private val prefs = context.getSharedPreferences("altomagic", Context.MODE_PRIVATE)

    init {
        loadUserData()
    }

    private fun key(bank: Int, slot: Int) = "$bank:$slot"

    private fun loadUserData() {
        prefs.getString("userPresets", null)?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val p = Preset.fromJson(arr.getJSONObject(i))
                    userPresets[key(p.bank, p.slot)] = p
                }
            }
        }
        prefs.getStringSet("favourites", emptySet())?.let { favourites.addAll(it) }
    }

    private fun persistUser() {
        val arr = JSONArray()
        userPresets.values.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("userPresets", arr.toString()).apply()
    }

    fun preset(bank: Int, slot: Int): Preset =
        userPresets[key(bank, slot)]
            ?: shipped.firstOrNull { it.bank == bank && it.slot == slot }
            ?: Preset.blank(bank, slot)

    fun bank(bank: Int): List<Preset> = Modules.SLOTS.indices.map { preset(bank, it) }

    /** Every slot in the library, user edits included. */
    fun all(): List<Preset> =
        (1..Modules.BANK_COUNT).flatMap { bank -> Modules.SLOTS.indices.map { preset(bank, it) } }

    fun isUser(bank: Int, slot: Int): Boolean = userPresets.containsKey(key(bank, slot))

    fun saveUser(preset: Preset) {
        userPresets[key(preset.bank, preset.slot)] = preset.copy()
        persistUser()
    }

    fun deleteUser(preset: Preset) {
        userPresets.remove(key(preset.bank, preset.slot))
        persistUser()
    }

    /** Drops every preset the user saved; the shipped bank stays untouched. */
    fun clearUserPresets(): Int {
        val removed = userPresets.size
        userPresets.clear()
        persistUser()
        return removed
    }

    fun isFavourite(preset: Preset) = favourites.contains(preset.slotLabel)

    fun toggleFavourite(preset: Preset): Boolean {
        val id = preset.slotLabel
        val now = if (favourites.contains(id)) favourites.remove(id) else favourites.add(id)
        prefs.edit().putStringSet("favourites", favourites).apply()
        return now
    }

    fun favourites(): List<Preset> = all().filter { isFavourite(it) }

    fun genres(): List<String> = all().map { it.genre }.filter { it.isNotBlank() }.distinct().sorted()

    fun byGenre(genre: String): List<Preset> = all().filter { it.genre.equals(genre, true) }

    fun search(query: String): List<Preset> {
        if (query.isBlank()) return all()
        val q = query.lowercase(Locale.ROOT)
        return all().filter {
            it.name.lowercase(Locale.ROOT).contains(q) ||
                it.genre.lowercase(Locale.ROOT).contains(q) ||
                it.tags.any { tag -> tag.lowercase(Locale.ROOT).contains(q) }
        }
    }
}
