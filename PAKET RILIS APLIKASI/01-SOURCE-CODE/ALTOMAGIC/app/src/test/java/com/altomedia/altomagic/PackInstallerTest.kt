package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.PackInstaller
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** GET on a content pack has to change the presets the player can load. */
@RunWith(RobolectricTestRunner::class)
class PackInstallerTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var prefs: android.content.SharedPreferences

    @Before
    fun clean() {
        prefs = ctx.getSharedPreferences("altomagic", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun pack(vararg names: String): File {
        val array = JSONArray()
        names.forEachIndexed { index, name ->
            array.put(
                JSONObject().apply {
                    put("bank", 3)
                    put("slot", index)
                    put("name", name)
                    put("genre", "Metal")
                    put("params", JSONObject())
                },
            )
        }
        val file = File.createTempFile("pack", ".altopatch")
        file.writeText(JSONObject().apply { put("format", "altopatch"); put("presets", array) }.toString())
        return file
    }

    @Test
    fun aPackLandsInThePackBank() {
        val result = PackInstaller.install(ctx, pack("METAL 1", "METAL 2"), "pack-a")
        assertEquals(2, result.imported)
        assertEquals(PackInstaller.PACK_BANK, result.bank)
        val repo = PresetRepository(ctx)
        assertEquals("METAL 1", repo.preset(PackInstaller.PACK_BANK, 0).name)
        assertEquals("METAL 2", repo.preset(PackInstaller.PACK_BANK, 1).name)
        // The pack slots are user presets, so they survive a restart.
        val relaunched = PresetRepository(ctx)
        assertEquals("METAL 2", relaunched.preset(PackInstaller.PACK_BANK, 1).name)
        assertEquals(2, PackInstaller.installedCount(ctx, "pack-a"))
    }

    @Test
    fun aSecondPackDoesNotOverwriteTheFirst() {
        PackInstaller.install(ctx, pack("METAL 1", "METAL 2"), "pack-a")
        val result = PackInstaller.install(ctx, pack("LEAD 1"), "pack-b")
        assertEquals(1, result.imported)
        val repo = PresetRepository(ctx)
        assertEquals("METAL 1", repo.preset(PackInstaller.PACK_BANK, 0).name)
        assertEquals("LEAD 1", repo.preset(PackInstaller.PACK_BANK, 2).name)
    }

    @Test
    fun aFileThatIsNotAPackImportsNothing() {
        val junk = File.createTempFile("pack", ".altopatch").apply { writeText("<html>404</html>") }
        val result = PackInstaller.install(ctx, junk, "broken")
        assertEquals(0, result.imported)
        assertTrue(result.isEmpty)
        assertEquals(0, PackInstaller.installedCount(ctx, "broken"))
    }

    @Test
    fun thePublishedPackLoads() {
        // The pack committed in ALTOMEDIA/packs must stay readable by the app.
        val published = File("src/main/../../ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch")
            .let { if (it.exists()) it else File("../ALTOMEDIA/packs/preset-metal-lead-vol1.altopatch") }
        assertTrue("the published pack is missing", published.exists())
        val result = PackInstaller.install(ctx, published, "preset-metal-lead-vol1")
        assertEquals(6, result.imported)
        val repo = PresetRepository(ctx)
        assertEquals("METAL LEAD 1", repo.preset(PackInstaller.PACK_BANK, 0).name)
        assertTrue("pack presets must not overwrite shipped ones", !repo.isUser(1, 0))
    }

    @Test
    fun theDownloaderAcceptsAPackFile() {
        // A pack is JSON, not an APK: the downloader must not throw it away as corrupt.
        val file = pack("Downloadable")
        assertTrue(com.altomedia.altomagic.ota.ApkUpdater.looksLikePack(file))
        assertTrue(!com.altomedia.altomagic.ota.ApkUpdater.looksLikePackage(file))
        val page = File(ctx.cacheDir, "error.html").apply { writeText("<!doctype html><h1>404</h1>") }
        assertTrue("an error page must not pass as a pack", !com.altomedia.altomagic.ota.ApkUpdater.looksLikePack(page))
        page.delete()
    }
}
