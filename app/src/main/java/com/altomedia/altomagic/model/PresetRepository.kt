package com.altomedia.altomagic.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Loads the shipped preset bank and keeps user edits / favourites on disk. */
class PresetRepository(private val context: Context) {

    private val shipped: List<Preset> = loadShipped()
    private val userPresets = HashMap<String, Preset>()
    private val favourites = HashSet<String>()
    private val prefs = context.getSharedPreferences("altomagic", Context.MODE_PRIVATE)

    init {
        loadUserData()
    }

    private fun key(bank: Int, slot: Int) = "$bank:$slot"

    private fun loadShipped(): List<Preset> {
        val json = context.assets.open("presets.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val arr = root.getJSONArray("presets")
        return (0 until arr.length()).map { Preset.fromJson(arr.getJSONObject(it)) }
    }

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
        userPresets[key(bank, slot)] ?: shipped.firstOrNull { it.bank == bank && it.slot == slot }
            ?: generate(bank, slot)

    fun bank(bank: Int): List<Preset> = Modules.SLOTS.indices.map { preset(bank, it) }

    fun all(): List<Preset> = shipped + userPresets.values.filter { it.bank !in 1..3 }

    fun isUser(bank: Int, slot: Int): Boolean = userPresets.containsKey(key(bank, slot))

    fun saveUser(preset: Preset) {
        userPresets[key(preset.bank, preset.slot)] = preset.copy()
        persistUser()
    }

    fun deleteUser(preset: Preset) {
        userPresets.remove(key(preset.bank, preset.slot))
        persistUser()
    }

    /** Drops every preset the user saved; the shipped banks stay untouched. */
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

    /** Deterministic fill for the 594 slots so every bank is playable. */
    private fun generate(bank: Int, slot: Int): Preset {
        val preset = Preset.blank(bank, slot)
        val rnd = java.util.Random((bank * 31L + slot * 7L + 17L))
        preset.name = GENERATED_NAMES[(bank * 6 + slot) % GENERATED_NAMES.size]
        preset.genre = GENRES[bank % GENRES.size]
        preset.tempo = 70f + (bank % 12) * 6f + slot * 2f
        val profile = bank % 5
        preset.setOn("gate", true)
        preset.setOn("cab", true)
        preset.setOn("comp", profile >= 1)
        preset.setOn("eq", profile >= 2)
        preset.setOn("drive", profile >= 2)
        preset.setOn("dist", profile == 3 || profile == 4)
        preset.setOn("fuzz", profile == 4 && slot % 3 == 0)
        preset.setOn("wah", profile == 4 && slot % 2 == 0)
        preset.setOn("chorus", slot % 3 == 1)
        preset.setOn("flanger", slot % 6 == 2)
        preset.setOn("phaser", slot % 6 == 4)
        preset.setOn("tremolo", slot % 6 == 5)
        preset.setOn("pitch", profile == 4 && slot % 4 == 1)
        preset.setOn("delay", slot % 2 == 1)
        preset.setOn("reverb", true)
        preset.setType("drive", slot % 4)
        preset.setType("amp", profile % 4)
        preset.setType("dist", slot % 3)
        preset.setType("fuzz", slot % 3)
        preset.setType("cab", slot % 4)
        preset.setType("pitch", slot % 3)
        preset.setType("delay", slot % 3)
        preset.setType("reverb", (bank + slot) % 4)
        listOf(
            "drive", "amp", "dist", "fuzz", "cab", "eq", "comp",
            "chorus", "flanger", "phaser", "tremolo", "pitch", "delay", "reverb",
        ).forEach { id ->
            val def = Modules.byId(id)
            def.params.forEachIndexed { i, p ->
                val jitter = 0.72f + rnd.nextFloat() * 0.5f
                preset.setValue(id, i, (p.default * jitter).coerceIn(p.min, p.max))
            }
        }
        preset.setValue("gate", 0, -60f + slot * 2f)
        preset.scenes.clear()
        repeat(4) { preset.scenes.add(BooleanArray(Modules.ALL.size) { i ->
            val m = Modules.ALL[i]
            if (m.alwaysOn) true else preset.isOn(m.id)
        }) }
        return preset
    }

    companion object {
        private val GENRES = listOf("Metal", "Rock", "Pop", "Ambient", "Blues", "Fusion")
        private val GENERATED_NAMES = listOf(
            "EMBER DRIVE", "NEON REEF", "SILK CHORUS", "IRON PULSE", "VELVET HALL", "WIRED LEAD",
            "DUST ENGINE", "GLASS ARENA", "STORM CLOUD", "MIDNIGHT FUSE", "PAPER SKY", "RUST WALTZ",
        )
    }
}
