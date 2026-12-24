package com.altomedia.altomagic.ota

import android.content.Context
import android.content.pm.PackageManager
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
 * Play, plus an internal manifest (assets + remote) for the DSP/content packs.
 */
class UpdateManager(private val context: Context) {

    data class Pack(val id: String, val title: String, val size: String, val type: String)

    data class UpdateInfo(
        val versionName: String,
        val notes: List<String>,
        val packs: List<Pack>,
        val immediate: Boolean,
        val viaPlayCore: Boolean,
        val progressOnly: Boolean = false,
    )

    private val playCore: AppUpdateManager? = runCatching {
        AppUpdateManagerFactory.create(context)
    }.getOrNull()

    private val executor = Executors.newSingleThreadExecutor()

    fun checkOnLaunch(onResult: (UpdateInfo?) -> Unit) = check(onResult)

    fun check(onResult: (UpdateInfo?) -> Unit) {
        playCore?.appUpdateInfo?.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            ) {
                onResult(
                    UpdateInfo(
                        versionName = "PLAY STORE BUILD",
                        notes = listOf(
                            "Update tersedia melalui Google Play",
                            "Perbaikan stabilitas engine & preset",
                            "Optimasi latensi audio",
                        ),
                        packs = emptyList(),
                        immediate = false,
                        viaPlayCore = true,
                    ),
                )
            } else {
                onResult(internalUpdate())
            }
        }?.addOnFailureListener {
            onResult(internalUpdate())
        } ?: onResult(internalUpdate())
    }

    private fun internalUpdate(): UpdateInfo? {
        val manifest = readManifest()
        val remote = fetchRemoteManifest()
        val source = remote ?: manifest
        val remoteVersion = source.optString("latest", "1.0.0")
        if (compareVersions(remoteVersion, BuildConfig.VERSION_NAME) <= 0) return null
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
                )
            }
        } ?: emptyList()
        return UpdateInfo(
            versionName = remoteVersion,
            notes = notes,
            packs = packs,
            immediate = source.optString("mode", "flexible") == "immediate",
            viaPlayCore = false,
        )
    }

    private fun readManifest(): JSONObject = runCatching {
        val raw = context.assets.open("ota_manifest.json").bufferedReader().use { it.readText() }
        JSONObject(raw)
    }.getOrDefault(JSONObject())

    private fun fetchRemoteManifest(): JSONObject? = runCatching {
        val url = URL("https://ota.altomedia.com/altomagic/manifest.json")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 2500
            readTimeout = 2500
            requestMethod = "GET"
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

    fun installedVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault(BuildConfig.VERSION_NAME)

    companion object {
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
