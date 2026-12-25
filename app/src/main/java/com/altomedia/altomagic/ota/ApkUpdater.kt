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
import java.security.MessageDigest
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

    fun authority(context: Context): String = "${context.packageName}.provider"

    fun updatesDir(context: Context): File =
        File(context.cacheDir, "updates").apply { mkdirs() }

    /** True when the APK really is a ZIP whose manifest matches [packageName]. */
    fun isInstallable(context: Context, file: File, packageName: String = context.packageName): Boolean {
        if (!file.isFile || file.length() < 1024) return false
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return false
        return info.packageName == packageName
    }

    /** SHA-256 of [file] as 64 lowercase hex characters, or null when unreadable. */
    fun sha256Of(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var read = input.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** True when [expected] is a well formed hash and [file] matches it exactly. */
    fun verifySha256(file: File, expected: String): Boolean {
        val want = OtaManifest.normalizeSha256(expected)
        if (want.isEmpty()) return false
        return sha256Of(file) == want
    }

    /** True when [file] is an altopatch document: a JSON object or array, not a page. */
    fun looksLikePack(file: File): Boolean {
        if (!file.isFile || file.length() < 2) return false
        val head = runCatching { file.inputStream().use { input -> ByteArray(64).let { input.read(it).let { n -> String(it, 0, maxOf(n, 0)) } } } }
            .getOrNull()
            ?.trimStart()
            .orEmpty()
        return head.startsWith("{") || head.startsWith("[")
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
     * Streams [url] into the cache, following redirects by hand (GitHub bounces the
     * release URL to a signed CDN host, which HttpURLConnection refuses to follow).
     * Progress is 0..1 when the server sends a length, otherwise null so the sheet can
     * keep an indeterminate bar instead of freezing at zero.
     */
    fun download(
        context: Context,
        url: String,
        fileName: String,
        requirePackage: Boolean = true,
        onProgress: (Float?) -> Unit,
        onDone: (Downloaded?, String?) -> Unit,
    ) {
        val app = context.applicationContext
        executor.execute {
            val target = File(updatesDir(app), safeName(fileName))
            var connection: HttpURLConnection? = null
            try {
                connection = openFollowingRedirects(url)
                val code = connection.responseCode
                if (code !in 200..299) {
                    onDone(null, "SERVER MENJAWAB $code · ${hostOf(url)}")
                    return@execute
                }
                val total = connection.contentLengthLong
                updatesDir(app).listFiles()?.filter { it != target }?.forEach { it.delete() }
                connection.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var read = input.read(buffer)
                        while (read > 0) {
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            } else {
                                onProgress(null)
                            }
                            read = input.read(buffer)
                        }
                        output.flush()
                    }
                }
                val valid = if (requirePackage) looksLikePackage(target) else looksLikePack(target)
                if (!valid) {
                    target.delete()
                    val what = if (requirePackage) "PAKET APK" else "BERKAS PAKET"
                    onDone(null, "BERKAS BUKAN $what · ${hostOf(url)}")
                    return@execute
                }
                onDone(Downloaded(target, requirePackage), null)
            } catch (error: Exception) {
                target.delete()
                onDone(null, (error.message ?: error.javaClass.simpleName) + " · " + hostOf(url))
            } finally {
                connection?.disconnect()
            }
        }
    }

    /** Opens [url], hopping up to five redirects so http→https and CDN hosts work. */
    private fun openFollowingRedirects(url: String): HttpURLConnection {
        var current = url
        repeat(6) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                // Socket inactivity, not total time: a slow link that keeps sending
                // never trips it, while a dead mirror fails in half a minute instead
                // of holding the queue for a minute.
                readTimeout = 30_000
                setRequestProperty(
                    "Accept",
                    if (current.startsWith("https://api.github.com")) {
                        "application/vnd.github.raw"
                    } else {
                        "application/octet-stream"
                    },
                )
                setRequestProperty("User-Agent", "ALTOMAGIC-OTA")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("REDIRECT TANPA ALAMAT")
                current = if (location.startsWith("http")) {
                    location
                } else {
                    URL(URL(current), location).toString()
                }
                return@repeat
            }
            return connection
        }
        throw IllegalStateException("TERLALU BANYAK REDIRECT")
    }

    /**
     * Raw GitHub and jsDelivr cache for minutes, so a freshly pushed build is served
     * stale right when the sheet asks for it. A version query makes each release its
     * own cache entry.
     */
    fun withCacheBust(url: String, version: String?): String {
        if (version.isNullOrBlank() || url.contains('?')) return url
        val cached = url.contains("raw.githubusercontent.com") || url.contains("cdn.jsdelivr.net")
        return if (cached) "$url?v=$version" else url
    }

    /** Host part of [url] for the status line, without the scheme. */
    fun hostOf(url: String): String = runCatching { URL(url).host ?: url }.getOrDefault(url)

    /**
     * Tries each URL in order, twice per mirror, and stops at the first real package
     * whose version is at least [expectedVersion]. A stale mirror must never install an
     * older build: that would leave the popup asking for the same update forever.
     */
    fun downloadAny(
        context: Context,
        urls: List<String>,
        fileName: String,
        expectedVersion: String? = null,
        expectedSha256: String = "",
        requirePackage: Boolean = true,
        onProgress: (Float?) -> Unit,
        onAttempt: (Int, Int, String) -> Unit = { _, _, _ -> },
        onDone: (Downloaded?, String?) -> Unit,
    ) {
        val candidates = urls.filter { it.startsWith("http") }.distinct()
        if (candidates.isEmpty()) {
            onDone(null, "ALAMAT UNDUHAN TIDAK VALID")
            return
        }
        var lastError: String? = null
        fun attempt(index: Int, retry: Int) {
            if (index >= candidates.size) {
                onDone(null, lastError ?: "UNDUHAN GAGAL")
                return
            }
            onAttempt(index + 1, candidates.size, hostOf(candidates[index]))
            download(
                context,
                candidates[index],
                fileName,
                requirePackage = requirePackage,
                onProgress = onProgress,
                onDone = { result, error ->
                    if (result != null) {
                        // A published hash is the contract: the bytes must match it
                        // exactly. Only manifests without a hash fall back to reading
                        // the package metadata.
                        if (OtaManifest.normalizeSha256(expectedSha256).isNotEmpty()) {
                            if (verifySha256(result.file, expectedSha256)) {
                                onDone(result, null)
                                return@download
                            }
                            lastError = "SHA-256 TIDAK COCOK · ${hostOf(candidates[index])}"
                            result.file.delete()
                            attempt(index + 1, 0)
                            return@download
                        }
                        val served = versionNameOf(context, result.file)
                        if (meetsVersion(expectedVersion, served)) {
                            onDone(result, null)
                            return@download
                        }
                        lastError = "PAKET DI SERVER MASIH v${served ?: "?"}"
                        result.file.delete()
                        attempt(index + 1, 0)
                    } else {
                        lastError = error ?: "UNDUHAN GAGAL"
                        if (retry == 0) {
                            // A dropped connection is worth one more try on the same mirror.
                            executor.execute {
                                Thread.sleep(700)
                                attempt(index, 1)
                            }
                        } else {
                            attempt(index + 1, 0)
                        }
                    }
                },
            )
        }
        attempt(0, 0)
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
            com.altomedia.altomagic.Trail.line("pasang apk: minta izin sumber tak dikenal")
            pending = file
            requestInstallPermission(context)
            return false
        }
        // The system stops this process to install, so the trail records it explicitly.
        com.altomedia.altomagic.Trail.line("pasang apk: aplikasi ditutup sistem untuk memasang")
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
