package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ui.Logo
import com.altomedia.altomagic.ui.PanelView
import com.altomedia.altomagic.ui.SplashView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Guards that every icon and every in-app logo is the supplied artwork. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrandingTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val densities = mapOf(
        "mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192,
    )

    /** Reads the shipped PNG itself, so density scaling cannot mask a missing asset. */
    private fun png(name: String, density: String): Bitmap? {
        val file = java.io.File("src/main/res/mipmap-$density/$name.png")
        if (!file.isFile) return null
        return android.graphics.BitmapFactory.decodeFile(file.absolutePath)
    }

    @Test
    fun inAppLogoIsTheMasterArtwork() {
        val art = Logo.bitmap(context)
        assertNotNull("drawable-nodpi/altomagic_logo.png must ship with the app", art)
        assertEquals(512, art!!.width)
        assertEquals(512, art.height)
        // The artwork is neon on black: it must contain bright, saturated pixels.
        var vivid = 0
        for (y in 0 until art.height step 8) {
            for (x in 0 until art.width step 8) {
                val c = art.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (maxOf(r, g, b) > 140 && maxOf(r, g, b) - minOf(r, g, b) > 60) vivid++
            }
        }
        assertTrue("logo must be the coloured artwork, not a flat placeholder", vivid > 200)
    }

    @Test
    fun everyLauncherDensityCarriesTheArtwork() {
        for ((density, size) in densities) {
            val icon = png("ic_launcher", density)
            assertNotNull("mipmap-$density/ic_launcher.png missing", icon)
            assertEquals("$density launcher size", size, icon!!.width)
            assertNotNull("mipmap-$density/ic_launcher_round.png missing", png("ic_launcher_round", density))
            val fg = png("ic_launcher_foreground", density)
            assertNotNull("mipmap-$density/ic_launcher_foreground.png missing", fg)
            assertTrue("$density foreground must be a real layer", fg!!.width > size)
        }
    }

    @Test
    fun adaptiveIconDeclaresBackgroundForegroundAndMonochrome() {
        val xml = java.io.File("src/main/res/mipmap-anydpi-v33/ic_launcher.xml").readText()
        assertTrue(xml.contains("@mipmap/ic_launcher_background"))
        assertTrue(xml.contains("@mipmap/ic_launcher_foreground"))
        assertTrue(xml.contains("<monochrome"))
    }

    @Test
    fun splashPaintsTheArtwork() {
        val splash = SplashView(context)
        splash.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        splash.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        splash.draw(Canvas(bitmap))
        assertTrue("splash must render the coloured artwork", vividPixels(bitmap, 810, 140, 1110, 440) > 100)
    }

    @Test
    fun panelBrandBadgePaintsTheArtwork() {
        val panel = PanelView(context)
        panel.powered = true
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))
        // The badge sits in the right column, next to the wordmark.
        val region = vividPixels(bitmap, 1536, 18, 1620, 102)
        java.io.FileOutputStream(java.io.File("/tmp/panel-full.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        java.io.FileOutputStream(java.io.File("/tmp/panel-badge.png")).use {
            Bitmap.createBitmap(bitmap, 1536, 18, 84, 84).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue("panel badge must be the artwork (vivid=$region)", region > 30)
    }

    private fun vividPixels(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        var vivid = 0
        for (y in top until bottom step 2) {
            for (x in left until right step 2) {
                if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) continue
                val c = bitmap.getPixel(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (maxOf(r, g, b) > 120 && maxOf(r, g, b) - minOf(r, g, b) > 45) vivid++
            }
        }
        return vivid
    }
}
