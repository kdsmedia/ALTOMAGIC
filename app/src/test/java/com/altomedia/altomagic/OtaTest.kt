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
        // A package URL may carry a query (the contents API needs ?ref=), but it must
        // still point at an .apk and not at a release page.
        assertTrue(info.downloadUrl!!.contains(".apk"))
        assertTrue(!info.downloadUrl!!.contains("/releases/tag/"))
        assertTrue(UpdateManager.compareVersions(info.versionName, manager.installedVersion()) > 0)
    }

    @Test
    fun postponedVersionShowsAgainOnNextLaunch() {
        val manager = manager()
        val first = query(manager, force = false)
        assertNotNull("outdated install must be offered the update", first)
        manager.dismiss(first!!.versionName)
        // NANTI only closes the sheet: the reminder comes back while still outdated.
        val again = query(manager, force = false)
        assertNotNull("popup must return on the next launch", again)
        assertEquals(first.versionName, again!!.versionName)
    }

    @Test
    fun cachedManifestAnswersWithoutNetwork() {
        val manager = manager()
        val info = query(manager, force = false)
        assertNotNull(info)
        // A second manager (fresh process, same prefs) still knows the update at once.
        val relaunched = UpdateManager(
            context,
            usePlayCore = false,
            useRemoteManifest = false,
            installedVersionOverride = "1.0.0",
        )
        assertNotNull(query(relaunched, force = false))
    }

    @Test
    fun downloadShowsProgressBarImmediately() {
        val info = UpdateManager.UpdateInfo(
            versionName = "9.9.9",
            notes = listOf("fix"),
            packs = emptyList(),
            immediate = false,
            viaPlayCore = false,
            downloadUrl = "https://example.invalid/altomagic.apk",
        )
        val view = com.altomedia.altomagic.ui.buildOtaSheet(context, info, null) {}
        val bar = findProgress(view)
        assertNotNull("sheet must carry a download progress bar", bar)
        assertEquals(android.view.View.GONE, bar!!.visibility)
        findButton(view, "UNDUH & PASANG v${info.versionName}")!!.performClick()
        assertEquals("progress bar must appear while downloading", android.view.View.VISIBLE, bar.visibility)
    }

    @Test
    fun manualCheckReportsWhenTheBuildIsCurrent() {
        val manager = UpdateManager(
            context,
            usePlayCore = false,
            useRemoteManifest = false,
            installedVersionOverride = BuildConfig.VERSION_NAME,
        )
        var answered = false
        var info: UpdateManager.UpdateInfo? = null
        val latch = CountDownLatch(1)
        manager.checkAutomatically(force = true) {
            answered = true
            info = it
            latch.countDown()
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (latch.count > 0 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("a manual check must always answer", answered)
        assertNull("no update when the channel matches the install", info)
    }

    @Test
    fun otaSheetKeepsTheDownloadButtonOnScreen() {
        // Seven long notes plus three packs: the case that used to push the button off a
        // landscape phone screen, leaving no UPDATE control at all.
        val info = UpdateManager.UpdateInfo(
            versionName = "9.9.9",
            notes = List(7) {
                "Catatan rilis panjang nomor ${it + 1} yang membungkus ke beberapa baris " +
                    "supaya tinggi popup melewati layar ponsel landscape 16:9"
            },
            packs = List(3) {
                UpdateManager.Pack("pack-$it", "PACK $it", "1.0 MB", "MODULAR CONTENT")
            },
            immediate = false,
            viaPlayCore = false,
            downloadUrl = UpdateManager.DEFAULT_DOWNLOAD_URL,
        )
        for ((w, h) in listOf(1920 to 1080, 2400 to 1080, 1280 to 720)) {
            val view = com.altomedia.altomagic.ui.buildOtaSheet(context, info, null) {}
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, w, h)
            val button = findButton(view, "UNDUH & PASANG v9.9.9")
            assertNotNull("${w}x$h must still offer the update button", button)
            if (h == 1080) {
                val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                java.io.FileOutputStream(java.io.File("/tmp/ota-sheet-long.png")).use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            val rect = android.graphics.Rect()
            button!!.getGlobalVisibleRect(rect)
            assertTrue(
                "${w}x$h: update button is off screen ($rect)",
                rect.bottom <= h && rect.top >= 0 && rect.width() > 0 && rect.height() > 0,
            )
        }
    }

    private fun findProgress(view: android.view.View): android.widget.ProgressBar? {
        if (view is android.widget.ProgressBar) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findProgress(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun findButton(view: android.view.View, label: String): android.widget.Button? {
        if (view is android.widget.Button && view.text.toString() == label) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) findButton(view.getChildAt(i), label)?.let { return it }
        }
        return null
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
        assertTrue(
            "popup must offer the download button",
            labels.any { it.startsWith("UNDUH & PASANG") },
        )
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
