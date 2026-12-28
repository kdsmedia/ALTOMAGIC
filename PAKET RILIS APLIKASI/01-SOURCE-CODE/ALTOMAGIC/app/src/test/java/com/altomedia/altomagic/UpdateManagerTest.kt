package com.altomedia.altomagic

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ota.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The update decision itself: what the sheet is offered, from the bundled manifest. */
@RunWith(RobolectricTestRunner::class)
class UpdateManagerTest {

    private fun manager(installedCode: Int, installedName: String = "1.4.1") = UpdateManager(
        ApplicationProvider.getApplicationContext<Context>(),
        usePlayCore = false,
        useRemoteManifest = false,
        installedVersionOverride = installedName,
        installedCodeOverride = installedCode,
    )

    private fun check(m: UpdateManager): UpdateManager.UpdateInfo? {
        var info: UpdateManager.UpdateInfo? = null
        var answered = false
        m.check { info = it; answered = true }
        val deadline = System.currentTimeMillis() + 20_000
        while (!answered && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("the check must answer", answered)
        return info
    }

    @Test
    fun anOlderInstallIsOfferedTheBundledRelease() {
        val info = check(manager(installedCode = 18))
        assertNotNull("an older build must see the update", info)
        assertEquals(BuildConfig.VERSION_NAME, info!!.versionName)
        assertEquals(
            "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk",
            info.downloadUrl,
        )
        // The bundled snapshot names the package; the hash comes with the network copy.
        assertTrue(info.sha256.isEmpty() || info.sha256.length == 64)
        assertTrue("the sheet needs the release notes", info.notes.isNotEmpty())
        // The bundled snapshot offers the same content pack as the published manifest.
        assertEquals(listOf("preset-metal-lead-vol1"), info.packs.map { it.id })
    }

    @Test
    fun theCurrentBuildIsNotOfferedAnUpdate() {
        assertNull(
            check(manager(installedCode = BuildConfig.VERSION_CODE, installedName = BuildConfig.VERSION_NAME)),
        )
        // A release that bumps only the name still reaches the devices.
        assertNotNull(check(manager(installedCode = BuildConfig.VERSION_CODE, installedName = "0.0.1")))
    }

    @Test
    fun aBrokenCachedManifestFallsBackToTheBundledOne() {
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("altomagic", Context.MODE_PRIVATE)
            .edit()
            .putString("ota_cached_manifest", """{"version_name":"9.9.9","apk_url":"https://evil.example.com/x.apk"}""")
            .apply()
        val info = check(manager(installedCode = 18))
        assertNotNull("an unusable cached manifest must not hide the bundled one", info)
        assertEquals(BuildConfig.VERSION_NAME, info!!.versionName)
        assertFalse(info.downloadUrl!!.contains("evil.example.com"))
    }

    @Test
    fun theBundledManifestMatchesThePublishedRelease() {
        val info = check(manager(installedCode = 0))!!
        val bundled = java.io.File("src/main/assets/ota_manifest.json").takeIf { it.exists() }
            ?: java.io.File("app/src/main/assets/ota_manifest.json")
        assertTrue("the bundled manifest must ship with the app", bundled.exists())
        val published = java.io.File("../ALTOMEDIA/version.json").takeIf { it.exists() }
            ?: java.io.File("ALTOMEDIA/version.json")
        assertTrue("the release manifest must exist in the repo", published.exists())
        val release = org.json.JSONObject(published.readText())
        assertEquals(release.getString("version_name"), info.versionName)
        assertEquals(release.getString("apk_url"), info.downloadUrl)
        // The bundled copy travels inside the APK, so it cannot hash the APK that holds
        // it: it names the package, and the network manifest supplies the hash.
        assertTrue(info.sha256.isEmpty())
    }

    @Test
    fun packMirrorsNameTheBranchOnce() {
        val mirrors = UpdateManager.packMirrors(
            "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch",
        )
        assertEquals(
            listOf(
                "https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch?ref=main",
                "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch",
                "https://cdn.jsdelivr.net/gh/kdsmedia/ALTOMAGIC@main/ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch",
            ),
            mirrors,
        )
    }
}
