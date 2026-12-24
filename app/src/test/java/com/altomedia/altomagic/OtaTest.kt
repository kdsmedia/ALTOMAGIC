package com.altomedia.altomagic

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ota.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OtaTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun manager(): UpdateManager {
        context.getSharedPreferences("altomagic", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        return UpdateManager(
            context,
            usePlayCore = false,
            useRemoteManifest = false,
            installedVersionOverride = "1.0.0",
        )
    }

    /** Runs the async channel query while pumping the main looper. */
    private fun query(manager: UpdateManager, force: Boolean): UpdateManager.UpdateInfo? {
        var result: UpdateManager.UpdateInfo? = null
        val latch = CountDownLatch(1)
        manager.checkAutomatically(force) {
            result = it
            latch.countDown()
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (latch.count > 0 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("OTA check did not answer", latch.await(0, TimeUnit.MILLISECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        return result
    }

    @Test
    fun channelManifestIsNewerThanInstalledBuild() {
        val manager = manager()
        val info = query(manager, force = true)
        assertNotNull("bundled channel must advertise a newer build", info)
        assertEquals(BuildConfig.VERSION_NAME, info!!.versionName)
        assertTrue(info.notes.isNotEmpty())
        // The sheet installs in-app, so the manifest must point at a package, not a page.
        assertTrue(info.downloadUrl!!.startsWith("https://"))
        assertTrue(info.downloadUrl!!.endsWith(".apk"))
        assertTrue(UpdateManager.compareVersions(info.versionName, manager.installedVersion()) > 0)
    }

    @Test
    fun postponedVersionIsNotShownAgain() {
        val manager = manager()
        val first = query(manager, force = false)
        assertNotNull(first)
        manager.dismiss(first!!.versionName)
        assertNull("dismissed version must stay quiet", query(manager, force = false))
        assertNotNull("manual check still works", query(manager, force = true))
    }

    @Test
    fun updateSheetRendersWithChannelInfo() {
        val info = UpdateManager.UpdateInfo(
            versionName = "1.1.1",
            notes = listOf("OTA otomatis", "Konsol modul 16 blok FX", "Optimasi latensi"),
            packs = listOf(UpdateManager.Pack("alt-ir-4x12", "ALT 4x12 IR COLLECTION", "12.4 MB", "MODULAR CONTENT")),
            immediate = false,
            viaPlayCore = false,
            downloadUrl = UpdateManager.DEFAULT_DOWNLOAD_URL,
        )
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val view = com.altomedia.altomagic.ui.buildOtaSheet(activity, info, manager()) {}
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        java.io.FileOutputStream(java.io.File("/tmp/ota-sheet.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }

        assertTrue(java.io.File("/tmp/ota-sheet.png").length() > 10_000)

        val labels = labelsOf(view)
        assertTrue("popup must offer the Update Aplikasi button", "Update Aplikasi" in labels)
        assertTrue("popup must offer a postpone button", "NANTI" in labels)
    }

    private fun labelsOf(view: android.view.View): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: android.view.View) {
            when (node) {
                is android.widget.TextView -> node.text?.toString()?.let { out += it }
            }
            if (node is android.view.ViewGroup) {
                for (i in 0 until node.childCount) walk(node.getChildAt(i))
            }
        }
        walk(view)
        return out
    }

    @Test
    fun updatePopupOpensAutomaticallyOnLaunch() {
        MainActivity.otaManagerFactory = { ctx ->
            UpdateManager(ctx, usePlayCore = false, useRemoteManifest = false, installedVersionOverride = "1.0.0")
        }
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4))
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("OTA popup must open by itself", dialog is com.altomedia.altomagic.ui.OtaSheet)
        assertTrue("OTA popup must be visible", dialog?.isShowing == true)
        dialog?.dismiss()
        MainActivity.otaManagerFactory = null
        controller.pause().stop().destroy()
    }

    @Test
    fun versionComparisonHandlesPadding() {
        assertEquals(0, UpdateManager.compareVersions("1.1.0", "1.1"))
        assertTrue(UpdateManager.compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(UpdateManager.compareVersions("1.0.0", "1.0.1") < 0)
    }
}
