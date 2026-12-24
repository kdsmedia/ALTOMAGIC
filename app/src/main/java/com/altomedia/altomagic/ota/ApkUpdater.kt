package com.altomedia.altomagic.ota

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipFile

/**
 * Downloads an update package straight into the app cache and hands it to the
 * system package installer. Nothing here opens a browser: the sheet stays in the
 * foreground, shows progress and installs the moment the file is verified.
 */
object ApkUpdater {

    /** Result of a finished download. */
    data class Downloaded(val file: File, val isPackage: Boolean)

    private val executor = Executors.newSingleThreadExecutor()
    private var pending: File? = null

    fun authority(context: Context): String = "${context.packageName}.updates"

    fun updatesDir(context: Context): File =
        File(context.cacheDir, "updates").apply { mkdirs() }

    /** True when the APK really is a ZIP whose manifest matches [packageName]. */
    fun isInstallable(context: Context, file: File, packageName: String = context.packageName): Boolean {
        if (!file.isFile || file.length() < 1024) return false
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return false
        return info.packageName == packageName
    }

    fun looksLikePackage(file: File): Boolean {
        if (!file.isFile || file.length() < 1024) return false
        return runCatching {
            ZipFile(file).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null && zip.getEntry("classes.dex") != null
            }
        }.getOrDefault(false)
    }

    /**
     * Streams [url] into the cache. Progress is reported 0..1 on the calling thread's
     * looper, and [onDone] receives the file or a human readable error.
     */
    fun download(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Float) -> Unit,
        onDone: (Downloaded?, String?) -> Unit,
    ) {
        val app = context.applicationContext
        executor.execute {
            val target = File(updatesDir(app), safeName(fileName))
            val previous = updatesDir(app).listFiles()?.filter { it != target }
            previous?.forEach { it.delete() }
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "ALTOMAGIC-OTA")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    onDone(null, "SERVER MENJAWAB $code")
                    return@execute
                }
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var read = input.read(buffer)
                        while (read > 0) {
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            read = input.read(buffer)
                        }
                        output.flush()
                    }
                }
                onDone(Downloaded(target, looksLikePackage(target)), null)
            } catch (error: Exception) {
                target.delete()
                onDone(null, error.message ?: "UNDUHAN GAGAL")
            } finally {
                connection?.disconnect()
            }
        }
    }

    /**
     * Tries each URL in order and stops at the first real package, so a release that
     * only exists as a repo file still installs instead of dead-ending on a 404.
     */
    fun downloadAny(
        context: Context,
        urls: List<String>,
        fileName: String,
        expectedVersion: String? = null,
        onProgress: (Float) -> Unit,
        onDone: (Downloaded?, String?) -> Unit,
    ) {
        val candidates = urls.filter { it.startsWith("http") }.distinct()
        if (candidates.isEmpty()) {
            onDone(null, "ALAMAT UNDUHAN TIDAK VALID")
            return
        }
        var lastError: String? = null
        fun attempt(index: Int) {
            if (index >= candidates.size) {
                onDone(null, lastError ?: "UNDUHAN GAGAL")
                return
            }
            download(
                context,
                candidates[index],
                fileName,
                onProgress = onProgress,
                onDone = { result, error ->
                    if (result != null && result.isPackage) {
                        val served = versionNameOf(context, result.file)
                        if (meetsVersion(expectedVersion, served)) {
                            onDone(result, null)
                            return@download
                        }
                        // A stale mirror must never install an older build: that would
                        // leave the popup asking for the same update forever.
                        lastError = "PAKET DI SERVER MASIH v${served ?: "?"}"
                        result.file.delete()
                        attempt(index + 1)
                    } else {
                        lastError = error ?: "BERKAS BUKAN APK"
                        result?.file?.delete()
                        attempt(index + 1)
                    }
                },
            )
        }
        attempt(0)
    }

    /** Version advertised by a downloaded package, or null when it is not readable. */
    fun versionNameOf(context: Context, file: File): String? = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.versionName
    }.getOrNull()

    /** True when [actual] is at least [expected]; a null [expected] accepts anything. */
    fun meetsVersion(expected: String?, actual: String?): Boolean {
        if (expected.isNullOrBlank()) return true
        if (actual.isNullOrBlank()) return false
        return UpdateManager.compareVersions(actual, expected) >= 0
    }

    /** True when this install is allowed to hand APKs to the package installer. */
    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** Opens the "install unknown apps" screen for this app. */
    fun requestInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * Fires the system installer. Returns false when the platform refuses, so the
     * sheet can ask for the unknown-sources permission instead of failing silently.
     */
    fun install(context: Context, file: File): Boolean {
        if (!canInstall(context)) {
            pending = file
            requestInstallPermission(context)
            return false
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, authority(context), file)
        }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Called from onResume: installs the package the user was asked to allow. */
    fun installPending(context: Context): Boolean {
        val file = pending ?: return false
        if (!file.isFile) {
            pending = null
            return false
        }
        if (!canInstall(context)) return false
        pending = null
        return install(context, file)
    }

    fun hasPending(): Boolean = pending?.isFile == true

    /** Content packs that are not APKs land in files/packs for the preset loader. */
    fun keepPack(context: Context, file: File, packId: String): File {
        val dir = File(context.filesDir, "packs").apply { mkdirs() }
        val ext = file.name.substringAfterLast('.', "zip")
        val target = File(dir, "${safeName(packId).removeSuffix(".apk")}.$ext")
        runCatching {
            if (target.exists()) target.delete()
            file.copyTo(target, overwrite = true)
            file.delete()
        }
        return target
    }

    /** Keeps the cache tidy and stops a malicious URL from escaping the folder. */
    fun safeName(name: String): String {
        val cleaned = name.trim().substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val base = if (cleaned.any { it.isLetterOrDigit() }) cleaned else "altomagic-update"
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }
}
