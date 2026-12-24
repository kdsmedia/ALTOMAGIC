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
) {

    data class Pack(
        val id: String,
        val title: String,
        val size: String,
        val type: String,
        val url: String = "",
    )

    data class UpdateInfo(
        val versionName: String,
        val notes: List<String>,
        val packs: List<Pack>,
        val immediate: Boolean,
        val viaPlayCore: Boolean,
        val downloadUrl: String? = null,
        val progressOnly: Boolean = false,
    )

    private val playCore: AppUpdateManager? = if (usePlayCore) {
        runCatching { AppUpdateManagerFactory.create(context) }.getOrNull()
    } else {
        null
    }

    private val prefs = context.getSharedPreferences("altomagic", Context.MODE_PRIVATE)
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Raw availability query, used by the manual check in Settings. */
    fun check(onResult: (UpdateInfo?) -> Unit) {
        val manager = playCore
        if (manager == null) {
            queryChannel(onResult)
            return
        }
        runCatching {
            manager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                ) {
                    onResult(playCoreInfo())
                } else {
                    queryChannel(onResult)
                }
            }.addOnFailureListener { queryChannel(onResult) }
        }.onFailure { queryChannel(onResult) }
    }

    /**
     * Automatic launch/resume check: throttled, off the UI thread and de-duplicated
     * per advertised version, so the popup shows once per release.
     */
    fun checkAutomatically(force: Boolean = false, onResult: (UpdateInfo?) -> Unit) {
        if (!force) {
            val last = prefs.getLong(KEY_LAST_CHECK, 0L)
            if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) {
                onResult(null)
                return
            }
        }
        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        check { info ->
            if (info == null) {
                onResult(null)
                return@check
            }
            if (!force && prefs.getString(KEY_DISMISSED, null) == info.versionName) {
                onResult(null)
                return@check
            }
            onResult(info)
        }
    }

    /** Remembers that the user postponed this version. */
    fun dismiss(version: String) {
        prefs.edit().putString(KEY_DISMISSED, version).apply()
    }

    private val installed: String = installedVersionOverride ?: runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
    }.getOrDefault(BuildConfig.VERSION_NAME)

    fun installedVersion(): String = installed

    /** Reads the remote channel first, then the bundled snapshot, off the UI thread. */
    private fun queryChannel(onResult: (UpdateInfo?) -> Unit) {
        executor.execute {
            val info = internalUpdate()
            mainHandler.post { onResult(info) }
        }
    }

    private fun internalUpdate(): UpdateInfo? {
        val source = fetchRemoteManifest() ?: readManifest()
        val latest = source.optString("latest", installed)
        if (compareVersions(latest, installed) <= 0) return null
        val notes = source.optJSONArray("notes")?.let { arr ->
            (0 until arr.length()).map { arr.optString(it) }
        } ?: emptyList()
        val packs = source.optJSONArray("packs")?.let { arr ->
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Pack(
                    id = obj.optString("id"),
                    title = obj.optString("title"),
                    size = obj.optString("size"),
                    type = obj.optString("type"),
                    url = obj.optString("url"),
                )
            }
        } ?: emptyList()
        return UpdateInfo(
            versionName = latest,
            notes = notes,
            packs = packs,
            immediate = source.optString("mode", "flexible") == "immediate",
            viaPlayCore = false,
            downloadUrl = source.optString("apk", source.optString("url", DEFAULT_DOWNLOAD_URL))
                .ifBlank { DEFAULT_DOWNLOAD_URL },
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

    private fun fetchRemoteManifest(): JSONObject? = if (!useRemoteManifest) null else runCatching {
        val connection = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 3000
            readTimeout = 3000
            requestMethod = "GET"
            setRequestProperty("Cache-Control", "no-cache")
        }
        connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    }.getOrNull()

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
                val listener = InstallStateUpdatedListener { state ->
                    when (state.installStatus()) {
                        com.google.android.play.core.install.model.InstallStatus.DOWNLOADING ->
                            onProgress(state.bytesDownloaded().toFloat() / state.totalBytesToDownload().coerceAtLeast(1).toFloat())
                        com.google.android.play.core.install.model.InstallStatus.DOWNLOADED -> onComplete(true)
                        com.google.android.play.core.install.model.InstallStatus.FAILED -> onComplete(false)
                    }
                }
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
            } else {
                simulate(onProgress, onComplete)
            }
        }.addOnFailureListener { simulate(onProgress, onComplete) }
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

        const val DEFAULT_DOWNLOAD_URL = RAW_APK_URL
        const val MANIFEST_URL = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ota/manifest.json"
        private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val KEY_LAST_CHECK = "ota_last_check"
        private const val KEY_DISMISSED = "ota_dismissed_version"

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
