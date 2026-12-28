package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.ApkUpdater
import com.altomedia.altomagic.ota.PackInstaller
import com.altomedia.altomagic.ota.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * End-to-end check of the in-app update path against the real GitHub mirror: the
 * download must produce an installable package with the version the manifest
 * advertises, otherwise the "UNDUH & PASANG" button dead-ends on device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaDownloadLiveTest {

    private companion object {
        const val BASE = "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA"
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun realMirrorServesAnInstallablePackage() {
        val done = CountDownLatch(1)
        val result = AtomicReference<ApkUpdater.Downloaded?>(null)
        val error = AtomicReference<String?>(null)
        val attempts = AtomicReference(0)
        ApkUpdater.downloadAny(
            context,
            // The release URL 404s until a GitHub release exists: the mirrors must cover it.
            listOf(
                UpdateManager.RELEASE_APK_URL,
                UpdateManager.API_APK_URL,
                UpdateManager.RAW_APK_URL,
                UpdateManager.GITHUB_APK_URL,
                UpdateManager.CDN_APK_URL,
            ),
            "live-test.apk",
            expectedVersion = null,
            onProgress = {},
            onAttempt = { index, _, _ -> attempts.set(index) },
            onDone = { file, message ->
                result.set(file)
                error.set(message)
                done.countDown()
            },
        )
        assertTrue("download timed out", done.await(300, TimeUnit.SECONDS))
        assertNull("download failed: ${error.get()}", error.get())
        val file = result.get()
        assertNotNull(file)
        assertTrue("not an apk", file!!.isPackage)
        assertTrue("too small", file.file.length() > 1_000_000)
        val info = context.packageManager.getPackageArchiveInfo(file.file.absolutePath, 0)
        assertEquals("com.altomedia.altomagic", info?.packageName)
        assertNotNull("no version in the served apk", info?.versionName)
        assertTrue("a dead mirror must not stop the chain", attempts.get() >= 2)
        // Whatever served it must be a real package, not an error page.
        assertNotNull(ApkUpdater.versionNameOf(context, file.file))
    }

    @Test
    fun aCachedMirrorIsAskedForAFreshCopy() {
        // GitHub serves the raw file from a 5 minute cache, so a brand new release
        // must be requested with its version or the sheet downloads the previous one.
        assertEquals(
            "${UpdateManager.RAW_APK_URL}?v=1.3.2",
            ApkUpdater.withCacheBust(UpdateManager.RAW_APK_URL, "1.3.2"),
        )
        assertEquals(
            UpdateManager.RELEASE_APK_URL,
            ApkUpdater.withCacheBust(UpdateManager.RELEASE_APK_URL, "1.3.2"),
        )
        assertEquals(
            "${UpdateManager.RAW_APK_URL}?x=1",
            ApkUpdater.withCacheBust("${UpdateManager.RAW_APK_URL}?x=1", "1.3.2"),
        )
    }

    @Test
    fun aStaleMirrorIsRejectedBeforeItCanInstall() {
        // Older package than the manifest advertises: the sheet must keep looking.
        assertTrue(ApkUpdater.meetsVersion("1.3.1", "1.3.1"))
        assertTrue(ApkUpdater.meetsVersion("1.3.1", "1.4.0"))
        assertTrue(!ApkUpdater.meetsVersion("1.3.1", "1.3.0"))
        assertTrue(!ApkUpdater.meetsVersion("1.3.1", null))
    }

    /**
     * The GET button end to end against the published mirror: download the content pack,
     * check its hash, install it, and expect the presets in the pack bank.
     */
    @Test
    fun thePublishedPackInstallsFromTheMirror() {
        // Read the published manifest the way the app does, then install what it offers.
        val manifest = java.net.URL("$BASE/version.json").readText()
        val pack = com.altomedia.altomagic.ota.OtaManifest
            .parse(org.json.JSONObject(manifest))
            ?.packs
            ?.firstOrNull()
        assertNotNull("the manifest must publish a pack", pack)
        assertTrue("the pack needs a hash before it can be verified", pack!!.sha256.length == 64)

        val done = CountDownLatch(1)
        val file = AtomicReference<java.io.File?>(null)
        val error = AtomicReference<String?>(null)
        ApkUpdater.downloadAny(
            context,
            UpdateManager.packMirrors(pack.url),
            "${pack.id}-${pack.version}.altopatch",
            expectedVersion = null,
            expectedSha256 = pack.sha256,
            requirePackage = false,
            onProgress = {},
            onDone = { result, message ->
                file.set(result?.file)
                error.set(message)
                done.countDown()
            },
        )
        assertTrue("pack download timed out", done.await(300, TimeUnit.SECONDS))
        assertNull("pack download failed: ${error.get()}", error.get())

        val saved = ApkUpdater.keepPack(context, file.get()!!, pack.id)
        val installed = PackInstaller.install(context, saved, pack.id)
        assertEquals("the pack must fill six slots", 6, installed.imported)
        val repo = PresetRepository(context)
        assertTrue(repo.preset(PackInstaller.PACK_BANK, 0).name.isNotBlank())
    }
}
