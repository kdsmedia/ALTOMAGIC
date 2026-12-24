package com.altomedia.altomagic

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ota.ApkUpdater
import com.altomedia.altomagic.ota.UpdateManager
import com.altomedia.altomagic.ui.buildOtaSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
class ApkUpdaterTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun zipWith(entries: List<String>): File {
        val file = File.createTempFile("pkg", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(ByteArray(4096).also { java.util.Random(name.hashCode().toLong()).nextBytes(it) })
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun recognisesRealPackages() {
        assertTrue(ApkUpdater.looksLikePackage(zipWith(listOf("AndroidManifest.xml", "classes.dex"))))
        assertFalse(ApkUpdater.looksLikePackage(zipWith(listOf("index.html"))))
        assertFalse(ApkUpdater.looksLikePackage(File.createTempFile("empty", ".apk")))
    }

    @Test
    fun safeNameStripsPathsAndForcesApkSuffix() {
        assertEquals("update.apk", ApkUpdater.safeName("../../update"))
        assertEquals("altomagic-1.2.1.apk", ApkUpdater.safeName("altomagic-1.2.1.apk"))
        assertEquals("pack_1.apk", ApkUpdater.safeName("pack 1"))
        assertEquals("altomagic-update.apk", ApkUpdater.safeName("   "))
    }

    @Test
    fun staleMirrorPackagesAreRejected() {
        // A mirror that still serves the old build must not be installed: that would
        // keep the update popup asking for the same version forever.
        assertTrue(ApkUpdater.meetsVersion("1.2.4", "1.2.4"))
        assertTrue(ApkUpdater.meetsVersion("1.2.4", "1.3.0"))
        assertFalse(ApkUpdater.meetsVersion("1.2.4", "1.2.3"))
        assertFalse(ApkUpdater.meetsVersion("1.2.4", null))
        assertTrue(ApkUpdater.meetsVersion(null, "1.0.0"))
    }

    @Test
    fun contentPacksLandInFilesDir() {
        val zip = zipWith(listOf("presets.json"))
        val saved = ApkUpdater.keepPack(context, zip, "arena-rock")
        assertTrue(saved.exists())
        assertTrue(saved.parentFile!!.absolutePath.endsWith("/packs"))
        assertFalse(zip.exists())
    }

    @Test
    fun updateButtonDownloadsInsteadOfOpeningBrowser() {
        val info = UpdateManager.UpdateInfo(
            versionName = "9.9.9",
            notes = listOf("fix"),
            packs = emptyList(),
            immediate = false,
            viaPlayCore = false,
            downloadUrl = "https://example.invalid/altomagic.apk",
        )
        val view = buildOtaSheet(context, info, null) {}
        val button = findButton(view, "UNDUH & PASANG v9.9.9")
        assertNotNull(button)
        button!!.performClick()
        ShadowLooper.idleMainLooper()

        val started = shadowOf(context as android.app.Application).nextStartedActivity
        assertTrue(
            "OTA must never hand the user to a browser",
            started == null || started.action != Intent.ACTION_VIEW,
        )
    }

    private fun findButton(root: android.view.View, label: String): android.widget.Button? {
        if (root is android.widget.Button && root.text.toString() == label) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                findButton(root.getChildAt(i), label)?.let { return it }
            }
        }
        return null
    }
}
