package com.altomedia.altomagic

import com.altomedia.altomagic.ota.OtaManifest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The release manifest is the contract between the repo and every installed build. */
@RunWith(RobolectricTestRunner::class)
class OtaManifestTest {

    private val versionJson = """
        {
          "app_name": "ALTOMAGIC",
          "version_name": "1.4.2",
          "version_code": 19,
          "minimum_version_code": 18,
          "mandatory": false,
          "apk_file": "altomagic.apk",
          "apk_url": "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk",
          "sha256": "9453297CD8C803C113A02209731730F1C19B9CD68DCF63CF18F764954DD8B360",
          "title": "Pembaruan ALTOMAGIC",
          "description": "Perbaikan suara dan OTA.",
          "changelog": ["Suara bersih", "Tombol GET berfungsi"]
        }
    """.trimIndent()

    @Test
    fun readsTheDocumentedVersionJson() {
        val manifest = OtaManifest.parse(JSONObject(versionJson))!!
        assertEquals("1.4.2", manifest.versionName)
        assertEquals(19, manifest.versionCode)
        assertEquals(18, manifest.minimumVersionCode)
        assertEquals("https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk", manifest.apkUrl)
        assertEquals("9453297cd8c803c113a02209731730f1c19b9cd68dcf63cf18f764954dd8b360", manifest.sha256)
        assertEquals(listOf("Suara bersih", "Tombol GET berfungsi"), manifest.changelog)
        assertEquals("Perbaikan suara dan OTA.", manifest.description)
        assertFalse(manifest.mandatory)
    }

    @Test
    fun acceptsTheLegacyChannelManifest() {
        val legacy = JSONObject(
            """
            {"channel":"stable","latest":"1.4.2","mode":"flexible",
             "apk":"https://api.github.com/repos/kdsmedia/ALTOMAGIC/contents/ALTOMEDIA/altomagic.apk?ref=main",
             "notes":["catatan"]}
            """.trimIndent(),
        )
        val manifest = OtaManifest.parse(legacy)!!
        assertEquals("1.4.2", manifest.versionName)
        assertEquals(0, manifest.versionCode)
        assertEquals(listOf("catatan"), manifest.changelog)
        assertTrue(manifest.isNewerThan(0, "1.4.1"))
    }

    @Test
    fun refusesAnApkHostedSomewhereElse() {
        val tampered = JSONObject(versionJson).apply {
            put("apk_url", "https://evil.example.com/altomagic.apk")
        }
        assertNull(OtaManifest.parse(tampered))
        val insecure = JSONObject(versionJson).apply {
            put("apk_url", "http://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk")
        }
        assertNull(OtaManifest.parse(insecure))
    }

    @Test
    fun refusesADocumentThatIsNotAManifest() {
        assertNull(OtaManifest.parse(null))
        assertNull(OtaManifest.parse(JSONObject("{}")))
        assertNull(OtaManifest.parse(JSONObject("""{"error":"Not Found"}""")))
        // A version without a usable package URL cannot be installed.
        assertNull(OtaManifest.parse(JSONObject("""{"version_name":"2.0.0","version_code":20}""")))
    }

    @Test
    fun versionCodeDecidesAndNameIsTheFallback() {
        val manifest = OtaManifest.parse(JSONObject(versionJson))!!
        assertTrue(manifest.isNewerThan(18, "1.4.1"))
        assertFalse(manifest.isNewerThan(19, "1.4.2"))
        // The installed build no longer meets the minimum, so the update is forced.
        assertFalse(manifest.forcesUpdate(18))
        assertTrue(manifest.forcesUpdate(17))
        val byName = OtaManifest.parse(
            JSONObject("""{"version_name":"1.10.0","apk_url":"https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/altomagic.apk"}"""),
        )!!
        assertTrue(byName.isNewerThan(0, "1.9.9"))
        assertFalse(byName.isNewerThan(0, "1.10.0"))
    }

    @Test
    fun dropsPacksWithoutADownloadableUrl() {
        val withPacks = JSONObject(versionJson).apply {
            put(
                "packs",
                org.json.JSONArray()
                    .put(JSONObject().put("id", "real").put("title", "REAL").put("url", "https://raw.githubusercontent.com/kdsmedia/ALTOMAGIC/main/ALTOMEDIA/packs/real.zip"))
                    .put(JSONObject().put("id", "dead").put("title", "DEAD")),
            )
        }
        val packs = OtaManifest.parse(withPacks)!!.packs
        assertEquals(1, packs.size)
        assertEquals("real", packs[0].id)
    }

    @Test
    fun sha256MustBeSixtyFourHexCharacters() {
        assertEquals("", OtaManifest.normalizeSha256(null))
        assertEquals("", OtaManifest.normalizeSha256("GANTI_DENGAN_SHA256_APK_64_KARAKTER"))
        assertEquals("", OtaManifest.normalizeSha256("abc123"))
        val good = "9453297cd8c803c113a02209731730f1c19b9cd68dcf63cf18f764954dd8b360"
        assertEquals(good, OtaManifest.normalizeSha256(" $good "))
    }

    @Test
    fun thePublishedManifestDescribesTheContentPack() {
        val published = java.io.File("../ALTOMEDIA/version.json")
            .let { if (it.exists()) it else java.io.File("ALTOMEDIA/version.json") }
        assertTrue("the published manifest is missing", published.exists())
        val manifest = OtaManifest.parse(JSONObject(published.readText()))!!
        val pack = manifest.packs.singleOrNull()
        assertTrue("the release must offer the content pack", pack != null)
        assertEquals("preset-metal-lead-vol1", pack!!.id)
        assertTrue("a pack without a hash cannot be verified", pack.sha256.length == 64)
        assertTrue(pack.url.endsWith(".altopatch"))
        assertTrue("the pack needs a revision so it can be re-offered", pack.version.isNotBlank())
        // The file the manifest points at is committed next to it.
        val file = java.io.File(published.parentFile, "packs/preset-metal-lead-vol1.altopatch")
        assertTrue("the pack file must be in the repo", file.exists())
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
        assertEquals("the manifest hash must match the pack file", digest, pack.sha256)
    }
}
