package com.altomedia.altomagic.ota

import android.content.Context
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.model.PresetRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Installs a downloaded content pack so that GET on a pack changes what the player can
 * play, instead of only leaving a file in the app folder.
 *
 * A pack is the same document the preset export writes (`format: "altopatch"`, a list of
 * presets), so a pack built by one build loads in every later one. Pack presets land in
 * [PACK_BANK], the bank reserved for downloads: user presets already there are kept.
 */
object PackInstaller {

    const val PACK_BANK = 99
    private const val PREFS = "altomagic"
    private const val KEY_PREFIX = "ota_pack_"

    data class Result(val packId: String, val imported: Int, val skipped: Int, val bank: Int) {
        val isEmpty: Boolean get() = imported == 0
    }

    /** Presets in a pack file; empty when the file is not an altopatch document. */
    fun readPresets(file: File): List<Preset> {
        val text = runCatching { file.readText() }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val array = runCatching {
            if (text.startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("presets") ?: JSONArray()
        }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            runCatching { Preset.fromJson(array.getJSONObject(index)) }.getOrNull()
        }
    }

    fun install(context: Context, file: File, packId: String): Result {
        val repo = PresetRepository(context)
        val presets = readPresets(file)
        var imported = 0
        var skipped = 0
        var slot = 0
        presets.forEach { preset ->
            while (slot < Modules.SLOTS.size && repo.isUser(PACK_BANK, slot)) slot++
            if (slot >= Modules.SLOTS.size) {
                skipped++
                return@forEach
            }
            preset.bank = PACK_BANK
            preset.slot = slot
            preset.curated = false
            repo.saveUser(preset)
            imported++
            slot++
        }
        if (imported > 0) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PREFIX + packId, imported)
                .apply()
        }
        return Result(packId, imported, skipped, PACK_BANK)
    }

    /** How many presets this pack put in the app, 0 when it was never installed. */
    fun installedCount(context: Context, packId: String): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_PREFIX + packId, 0)
}
