package com.altomedia.altomagic.ota

import org.json.JSONObject
import java.net.URL

/** A downloadable content pack advertised by the release manifest. */
data class OtaPack(
    val id: String,
    val title: String,
    val size: String,
    val type: String,
    val url: String,
    /** SHA-256 of the pack file, empty when the manifest carries none. */
    val sha256: String = "",
    /** Pack revision, so a re-published pack is offered again. */
    val version: String = "",
)

/**
 * Release manifest, following `ALTOMEDIA/version.json`.
 *
 * The legacy `ota/manifest.json` (`latest` / `notes` / `apk`) is still accepted so an
 * older published manifest keeps working, but everything new is read from the keys
 * documented in the OTA guide: `version_code`, `apk_url`, `sha256`, `changelog`.
 */
data class OtaManifest(
    val versionName: String,
    val versionCode: Int,
    val minimumVersionCode: Int,
    val mandatory: Boolean,
    val title: String,
    val description: String,
    val changelog: List<String>,
    val apkUrl: String,
    val sha256: String,
    val packs: List<OtaPack>,
) {

    /**
     * True when this release is newer than the installed build. Either the versionCode
     * or the version name being ahead is enough: a release that bumps only one of the
     * two must still reach the devices.
     */
    fun isNewerThan(installedCode: Int, installedName: String): Boolean =
        (versionCode > 0 && versionCode > installedCode) ||
            UpdateManager.compareVersions(versionName, installedName) > 0

    /** A minimum version the install no longer satisfies makes the update mandatory. */
    fun forcesUpdate(installedCode: Int): Boolean = minimumVersionCode > installedCode

    companion object {

        /**
         * Hosts the app will download a package from. Anything else is refused, so a
         * tampered manifest cannot point the installer at an arbitrary server.
         */
        val ALLOWED_HOSTS = setOf(
            "raw.githubusercontent.com",
            "github.com",
            "api.github.com",
            "cdn.jsdelivr.net",
            "objects.githubusercontent.com",
        )

        fun normalizeSha256(raw: String?): String {
            val cleaned = raw.orEmpty().trim().lowercase()
            return if (cleaned.length == 64 && cleaned.all { it in "0123456789abcdef" }) cleaned else ""
        }

        fun isAllowedApkUrl(url: String?): Boolean {
            if (url.isNullOrBlank() || !url.startsWith("https://", ignoreCase = true)) return false
            val host = runCatching { URL(url).host?.lowercase() }.getOrNull() ?: return false
            return host in ALLOWED_HOSTS
        }

        private fun strings(obj: JSONObject, key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }

        /**
         * Reads a manifest, or null when it is not one: a version_code-less document
         * without a `latest` name is a wrong file (an HTML error page parsed as JSON,
         * a redirect notice, ...) and must not be shown as an update.
         */
        fun parse(obj: JSONObject?): OtaManifest? {
            if (obj == null) return null
            val versionName = obj.optString("version_name").ifBlank { obj.optString("latest") }.trim()
            val versionCode = obj.optInt("version_code", 0)
            if (versionName.isBlank() && versionCode <= 0) return null
            val apkUrl = obj.optString("apk_url")
                .ifBlank { obj.optString("apk") }
                .ifBlank { obj.optString("url") }
                .trim()
            if (!isAllowedApkUrl(apkUrl)) return null
            val packs = obj.optJSONArray("packs")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val pack = arr.optJSONObject(i) ?: return@mapNotNull null
                    val url = pack.optString("url").trim()
                    OtaPack(
                        id = pack.optString("id").ifBlank { "pack-$i" },
                        title = pack.optString("title").ifBlank { pack.optString("id") },
                        size = pack.optString("size"),
                        type = pack.optString("type"),
                        // A pack with no usable URL would render a GET button that can
                        // never download anything, so it is dropped here.
                        url = url.takeIf { isAllowedApkUrl(it) }.orEmpty(),
                        sha256 = normalizeSha256(pack.optString("sha256")),
                        version = pack.optString("version").trim(),
                    )
                }.filter { it.url.isNotBlank() }
            } ?: emptyList()
            return OtaManifest(
                versionName = versionName.ifBlank { versionCode.toString() },
                versionCode = versionCode,
                minimumVersionCode = obj.optInt("minimum_version_code", 0),
                mandatory = obj.optBoolean("mandatory", false) || obj.optString("mode") == "immediate",
                title = obj.optString("title").ifBlank { "Pembaruan ALTOMAGIC" },
                description = obj.optString("description"),
                changelog = strings(obj, "changelog").ifEmpty { strings(obj, "notes") },
                apkUrl = apkUrl,
                sha256 = normalizeSha256(obj.optString("sha256")),
                packs = packs,
            )
        }
    }
}
