package com.altomedia.altomagic.ota

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.altomedia.altomagic.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Dual OTA path: Play Core in-app updates when the app is distributed through
 * Play, plus a channel manifest (remote + bundled) for everything else.
 *
 * The manifest is the source of truth for sideloaded installs: bump `latest`
 * there and every older install pops the update sheet on its next launch.
 */
class UpdateManager(
    private val context: Context,
    /** Play Core is unavailable in sideloaded builds and in unit tests. */
    private val usePlayCore: Boolean = true,
    private val useRemoteManifest: Boolean = true,
    /** Overrides the installed version, so tests can simulate an older build. */
    installedVersionOverride: String? = null,
    /** Overrides the installed versionCode, so tests can simulate an older build. */
    private val installedCodeOverride: Int? = null,
) {

    data class Pack(
        val id: String,
        val title: String,
        val size: String,
        val type: String,
        val url: String = "",
        val sha256: String = "",
        val version: String = "",
    )

    data class UpdateInfo(
        val versionName: String,
        val notes: List<String>,
        val packs: List<Pack>,
        val immediate: Boolean,
        val viaPlayCore: Boolean,
        val downloadUrl: String? = null,
        /** SHA-256 of the published package, empty when the manifest carries none. */
        val sha256: String = "",
        val title: String = "",
        val description: String = "",
    )

    private val playCore: AppUpdateManager? = if (usePlayCore) {
        runCatching { AppUpdateManagerFactory.create(context) }.getOrNull()
    } else {
        null
    }

    private val prefs = context.getSharedPreferences("altomagic", Context.MODE_PRIVATE)
    private val executor = Executors.newSingleThreadExecutor()

    /** Play Core only reports through this listener, so it has to be kept to unhook it. */
    private var installListener: InstallStateUpdatedListener? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Raw availability query, used by the manual check in Settings. */
    fun check(onResult: (UpdateInfo?) -> Unit) {
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        // Null is a real answer here: the manual check needs it to say "already latest".
        fun deliver(info: UpdateInfo?) {
            if (answered.compareAndSet(false, true)) onResult(info)
        }
        val manager = playCore
        if (manager == null) {
            queryChannel { deliver(it) }
            return
        }
        // A device without Play services leaves this task pending forever, which used to
        // strand the check with no popup and no message. The channel query runs on a
        // timer and the first answer wins.
        val fallback = Runnable { queryChannel { deliver(it) } }
        mainHandler.postDelayed(fallback, PLAY_CORE_TIMEOUT_MS)
        runCatching {
            manager.appUpdateInfo.addOnSuccessListener { info ->
                mainHandler.removeCallbacks(fallback)
                if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                ) {
                    deliver(playCoreInfo())
                } else {
                    queryChannel { deliver(it) }
                }
            }.addOnFailureListener {
                mainHandler.removeCallbacks(fallback)
                queryChannel { deliver(it) }
            }
        }.onFailure {
            mainHandler.removeCallbacks(fallback)
            queryChannel { deliver(it) }
        }
    }

    /**
     * Automatic launch/resume check. While the install is older than the channel the
     * sheet is offered on every launch: the last known manifest answers immediately
     * (even offline) and the network refresh only replaces it when it arrives.
     */
    fun checkAutomatically(force: Boolean = false, onResult: (UpdateInfo?) -> Unit) {
        knownInfo()?.let(onResult)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        // The answer is forwarded even when it is null: the manual check turns that into
        // "SISTEM SUDAH TERBARU", the automatic one stays quiet.
        check { info -> onResult(info) }
    }

    /**
     * The sheet's NANTI only closes it: the reminder is deliberately not suppressed,
     * so an outdated install sees the popup again on the next launch.
     */
    fun dismiss(version: String) {
        prefs.edit().putString(KEY_POSTPONED, version).apply()
    }

    /** Update state from the cached/bundled manifest, without touching the network. */
    private fun knownInfo(): UpdateInfo? = internalUpdate(remote = false)

    private val installed: String = installedVersionOverride ?: runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
    }.getOrDefault(BuildConfig.VERSION_NAME)

    fun installedVersion(): String = installed

    /** Installed versionCode; 0 when the package manager cannot answer. */
    fun installedCode(): Int = installedCodeOverride ?: runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionCode
    }.getOrDefault(BuildConfig.VERSION_CODE)

    /** Reads the remote channel first, then the cached and bundled snapshots. */
    private fun queryChannel(onResult: (UpdateInfo?) -> Unit) {
        executor.execute {
            val info = internalUpdate(remote = true)
            mainHandler.post { onResult(info) }
        }
    }

    private fun cachedManifest(): JSONObject? = runCatching {
        prefs.getString(KEY_MANIFEST, null)?.let { JSONObject(it) }
    }.getOrNull()

    private fun cacheManifest(source: JSONObject) {
        prefs.edit().putString(KEY_MANIFEST, source.toString()).apply()
    }

    private fun internalUpdate(remote: Boolean): UpdateInfo? {
        val fetched = if (remote) fetchRemoteManifest()?.also { cacheManifest(it) } else null
        // A reachable server that answers with something unusable (an HTML error page
        // parsed as JSON, a half written file) must not hide the cached or bundled
        // manifest: the first *valid* document wins.
        val manifest = listOfNotNull(fetched, cachedManifest(), readManifest())
            .firstNotNullOfOrNull { OtaManifest.parse(it) } ?: return null
        if (!manifest.isNewerThan(installedCode(), installed)) return null
        return UpdateInfo(
            versionName = manifest.versionName,
            notes = manifest.changelog,
            packs = manifest.packs.map { Pack(it.id, it.title, it.size, it.type, it.url, it.sha256, it.version) },
            // A minimum version the install no longer meets makes the update mandatory.
            immediate = manifest.mandatory || manifest.forcesUpdate(installedCode()),
            viaPlayCore = false,
            downloadUrl = manifest.apkUrl,
            sha256 = manifest.sha256,
            title = manifest.title,
            description = manifest.description,
        )
    }

    private fun playCoreInfo() = UpdateInfo(
        versionName = "PLAY STORE BUILD",
        notes = listOf(
            "Update tersedia melalui Google Play",
            "Perbaikan stabilitas engine & preset",
            "Optimasi latensi audio",
        ),
        packs = emptyList(),
        immediate = false,
        viaPlayCore = true,
    )

    private fun readManifest(): JSONObject = runCatching {
        val raw = context.assets.open("ota_manifest.json").bufferedReader().use { it.readText() }
        JSONObject(raw)
    }.getOrDefault(JSONObject())

    private fun fetchRemoteManifest(): JSONObject? {
        if (!useRemoteManifest) return null
        for (url in MANIFEST_URLS) {
            val parsed = runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                    setRequestProperty("Cache-Control", "no-cache")
                    // The contents API only returns the file itself for this header;
                    // raw/ and jsDelivr ignore it and serve the JSON anyway.
                    setRequestProperty("Accept", "application/vnd.github.raw")
                }
                connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    /** Starts a flexible Play Core download, or reports simulated progress otherwise. */
    fun startUpdate(
        onProgress: (Float) -> Unit,
        onComplete: (Boolean) -> Unit,
    ) {
        val manager = playCore
        val info = manager?.appUpdateInfo
        if (manager == null || info == null) {
            simulate(onProgress, onComplete)
            return
        }
        info.addOnSuccessListener { appInfo ->
            if (appInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                installListener?.let { runCatching { manager.unregisterListener(it) } }
                val listener = InstallStateUpdatedListener { state ->
                    when (state.installStatus()) {
                        com.google.android.play.core.install.model.InstallStatus.DOWNLOADING ->
                            onProgress(state.bytesDownloaded().toFloat() / state.totalBytesToDownload().coerceAtLeast(1).toFloat())
                        com.google.android.play.core.install.model.InstallStatus.DOWNLOADED ->
                            finishInstall(true, onComplete)
                        com.google.android.play.core.install.model.InstallStatus.FAILED,
                        com.google.android.play.core.install.model.InstallStatus.CANCELED ->
                            finishInstall(false, onComplete)
                        else -> Unit  // pending/installing: the flow is still running
                    }
                }
                installListener = listener
                manager.registerListener(listener)
                val activity = context as? android.app.Activity
                if (activity == null) {
                    simulate(onProgress, onComplete)
                    return@addOnSuccessListener
                }
                val options = com.google.android.play.core.appupdate.AppUpdateOptions
                    .newBuilder(AppUpdateType.FLEXIBLE)
                    .build()
                manager.startUpdateFlow(appInfo, activity, options)
                    .addOnFailureListener { finishInstall(false, onComplete) }
            } else {
                simulate(onProgress, onComplete)
            }
        }.addOnFailureListener { simulate(onProgress, onComplete) }
    }

    /**
     * A cancelled or failed Play Core flow used to leave the sheet on its spinner for
     * ever: no terminal status reached the callback and the listener stayed hooked.
     */
    private fun finishInstall(ok: Boolean, onComplete: (Boolean) -> Unit) {
        playCore?.let { manager ->
            installListener?.let { runCatching { manager.unregisterListener(it) } }
        }
        installListener = null
        onComplete(ok)
    }

    private fun simulate(onProgress: (Float) -> Unit, onComplete: (Boolean) -> Unit) {
        executor.execute {
            var progress = 0f
            while (progress < 1f) {
                Thread.sleep(90)
                progress = (progress + 0.06f).coerceAtMost(1f)
                onProgress(progress)
            }
            onComplete(true)
        }
    }

    companion object {
        /** Direct APK, not a web page: the sheet downloads and installs it in-app. */
        const val RELEASE_APK_URL =
            "https://github.com/kdsmedia/ALTOMAGIC/releases/latest/download/ALTOMAGIC-release.apk"

        /** Works before any GitHub release exists: the APK committed in the repo. */
        const val RAW_APK_URL =
            "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/ALTOMAGIC-release.apk"

        /** Same file through the GitHub web host, which some networks reach when raw is blocked. */
        const val GITHUB_APK_URL =
            "https://github.com/kdsmedia/ALTOMAGIC/raw/main/ALTOMEDIA/ALTOMAGIC-release.apk"

        /** CDN copy, used when both GitHub hosts are unreachable. */
        const val CDN_APK_URL =
            "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ALTOMEDIA/ALTOMAGIC-release.apk"

        /**
         * The contents API is the only GitHub endpoint that is not served from a
         * five minute edge cache, so a build published a minute ago is already
         * downloadable here while raw/ and jsDelivr still hand out the old file.
         */
        const val API_APK_URL =
            "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/ALTOMAGIC-release.apk?ref=main"

        /** Release manifest from the OTA guide: `ALTOMEDIA/version.json`. */
        const val VERSION_JSON_URL =
            "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/version.json"

        const val API_VERSION_JSON_URL =
            "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/version.json?ref=main"

        const val CDN_VERSION_JSON_URL =
            "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ALTOMEDIA/version.json"

        /** Package committed next to version.json, named as the guide documents it. */
        const val GUIDE_APK_URL =
            "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk"

        const val CDN_GUIDE_APK_URL =
            "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ALTOMEDIA/altomagic.apk"

        /**
         * The contents API is the one GitHub endpoint that is not served from a five
         * minute edge cache, so it is the only mirror guaranteed to hand out the bytes
         * that match a manifest published a minute ago.
         */
        const val API_GUIDE_APK_URL =
            "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/altomagic.apk?ref=main"

        const val API_MANIFEST_URL =
            "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ota/manifest.json?ref=main"

        const val DEFAULT_DOWNLOAD_URL = API_APK_URL
        const val MANIFEST_URL = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ota/manifest.json"

        val MANIFEST_URLS = listOf(
            API_VERSION_JSON_URL,
            VERSION_JSON_URL,
            CDN_VERSION_JSON_URL,
            API_MANIFEST_URL,
            MANIFEST_URL,
            "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ota/manifest.json",
        )

        /** Every mirror the sheet may try for the package, best first. */
        /**
         * Mirrors for a published content pack. A pack lives in the same repository as
         * the release, so the same three hosts serve it: the uncached contents API
         * first, then raw and jsDelivr for networks that rate-limit the API.
         */
        fun packMirrors(url: String): List<String> {
            // A raw URL carries the branch after the repository name; the mirrors below
            // name the branch themselves, so it must not be repeated in the path.
            val path = url.substringAfter("/kdsmedia/ALTOMAGIC/", "")
                .substringBefore('?')
                .removePrefix("main/")
                .removePrefix("master/")
            if (path.isEmpty()) return listOf(url)
            return listOf(
                "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/$path?ref=main",
                "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/$path",
                "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/$path",
            )
        }

        val APK_MIRRORS = listOf(
            API_GUIDE_APK_URL,
            GUIDE_APK_URL,
            CDN_GUIDE_APK_URL,
            RAW_APK_URL,
            GITHUB_APK_URL,
            CDN_APK_URL,
            API_APK_URL,
            RELEASE_APK_URL,
        )
        /** Short throttle: the sheet itself is not throttled, only the refresh. */
        private const val CHECK_INTERVAL_MS = 60 * 1000L

        /** Play Core gets this long before the channel manifest answers instead. */
        private const val PLAY_CORE_TIMEOUT_MS = 2500L
        private const val KEY_LAST_CHECK = "ota_last_check"
        private const val KEY_POSTPONED = "ota_postponed_version"
        private const val KEY_MANIFEST = "ota_cached_manifest"

        fun compareVersions(a: String, b: String): Int {
            val left = a.split(".").map { it.toIntOrNull() ?: 0 }
            val right = b.split(".").map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(left.size, right.size)) {
                val l = left.getOrElse(i) { 0 }
                val r = right.getOrElse(i) { 0 }
                if (l != r) return l.compareTo(r)
            }
            return 0
        }
    }
}
