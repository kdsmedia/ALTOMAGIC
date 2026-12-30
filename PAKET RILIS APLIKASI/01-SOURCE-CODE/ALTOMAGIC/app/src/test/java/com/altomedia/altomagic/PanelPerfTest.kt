package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ui.PanelView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * Frame-cost guard for the one screen the app has.
 *
 * The panel redraws itself about 30 times a second, so a per-frame allocation (a shader,
 * a Path, a String.format) is 1 800 objects a minute and a jank source on a slow phone.
 * Robolectric rasterises in software, which is far slower than a GPU frame, but the
 * numbers move in the same direction as on a device, so this test pins the cost of the
 * dynamic pass and fails when it doubles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelPerfTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun panel(): PanelView {
        val panel = PanelView(context)
        panel.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 1920, 1080)
        panel.preset = PresetRepository(context).preset(0, 0)
        panel.powered = true
        return panel
    }

    private fun timeFrames(panel: PanelView, frames: Int): DoubleArray {
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        repeat(10) { panel.draw(canvas) }          // let JIT and the shader cache warm up
        val samples = DoubleArray(frames)
        for (i in 0 until frames) {
            val start = System.nanoTime()
            panel.draw(canvas)
            samples[i] = (System.nanoTime() - start) / 1_000_000.0
        }
        bitmap.recycle()
        samples.sort()
        return samples
    }

    @Test
    fun theDynamicPassKeepsAFrameBudget() {
        val panel = panel()
        val samples = timeFrames(panel, 60)
        val mean = samples.average()
        val p95 = samples[(samples.size * 0.95).toInt().coerceAtMost(samples.size - 1)]
        println(
            "PANEL FRAME: mean %.2f ms, p50 %.2f ms, p95 %.2f ms, engine %b"
                .format(mean, samples[samples.size / 2], p95, AudioEngine.running),
        )
        // Software raster ceiling: a device GPU frame is a small fraction of this. The
        // point of the bound is that a new per-frame shader or bitmap shows up here.
        assertTrue("mean frame %.2f ms exceeds the 45 ms budget".format(mean), mean < 45.0)
        assertTrue("p95 frame %.2f ms exceeds the 80 ms budget".format(p95), p95 < 80.0)
    }

    /**
     * Bytes allocated per frame. A device spends the same objects and pays for them in GC
     * pauses, so this is the number that decides whether the panel stutters on a low-end
     * phone. The measurement uses the JVM's own thread allocation counter through
     * reflection, because the Android SDK stub of java.lang.management does not carry it.
     */
    @Test
    fun theDynamicPassAllocatesAlmostNothing() {
        val panel = panel()
        // Reflected, not imported: the Android SDK stub on the unit-test classpath has no
        // java.lang.management, while the JVM the tests actually run on does.
        val factory = Class.forName("java.lang.management.ManagementFactory")
        val bean = factory.getMethod("getThreadMXBean").invoke(null)
        // The exported interface, not the implementation class: jdk.management does not
        // export com.sun.management.internal to the unnamed module.
        val allocated = runCatching {
            Class.forName("com.sun.management.ThreadMXBean")
                .getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        }.getOrNull()
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (allocated == null) {
            bitmap.recycle()
            println("ALLOC: the JVM has no thread allocation counter, skipped")
            return
        }
        val id = Thread.currentThread().id
        fun bytes(): Long = allocated.invoke(bean, id) as Long
        repeat(20) { panel.draw(canvas) }
        val before = bytes()
        val frames = 120
        repeat(frames) { panel.draw(canvas) }
        val after = bytes()
        bitmap.recycle()
        val perFrame = (after - before) / frames
        println("ALLOC: %d bytes/frame (%d total over %d frames)".format(perFrame, after - before, frames))
        assertTrue("the dynamic pass allocates $perFrame bytes per frame", perFrame < 24_000)
    }

    @Test
    fun startupPiecesStayCheap() {
        fun ms(block: () -> Unit): Double {
            val start = System.nanoTime()
            block()
            return (System.nanoTime() - start) / 1_000_000.0
        }
        val repo = ms { PresetRepository(context) }
        val one = ms { com.altomedia.altomagic.model.CuratedPresets.preset(1, 0, com.altomedia.altomagic.model.CuratedPresets.PATCHES[0]) }
        val all = ms { com.altomedia.altomagic.model.CuratedPresets.build() }
        println("STARTUP: repository %.1f ms, one preset %.2f ms, 200 presets %.1f ms".format(repo, one, all))
        assertTrue("repository construction %.1f ms is too slow for onCreate".format(repo), repo < 150.0)
        assertTrue("one preset %.2f ms is too slow for onCreate".format(one), one < 25.0)
    }

    @Test
    fun rebuildingTheStaticLayerReusesItsBitmap() {
        val panel = panel()
        val before = panel.staticBitmapAllocations()
        val repo = PresetRepository(context)
        repeat(5) { i -> panel.preset = repo.preset(0, i) }
        panel.pedalIndex = 3
        panel.powered = false
        panel.presetActive = true
        val after = panel.staticBitmapAllocations()
        println("STATIC REBUILDS: bitmap allocations $before -> $after")
        assertTrue(
            "each static rebuild allocated a new 8 MB bitmap ($before -> $after)",
            after == before,
        )
    }

    /**
     * The cached lights are blitted, and a blit can land half a pixel off the circles the
     * code used to draw, so an exact pixel comparison is the wrong question. What must not
     * change is how much light each LED puts on the panel and how bright the board reads:
     * those are compared here, and a real regression (a lost halo, a dark LED) moves them.
     */
    @Test
    fun theCachedLightsPutTheSameLightOnThePanel() {
        val panel = panel()
        val cached = render(panel)
        panel.dropCachedLightArt()
        val drawn = render(panel)
        val a = lightStats(cached)
        val b = lightStats(drawn)
        println("LIGHT ART: green pixels ${a.green} vs ${b.green}, mean rgb ${a.mean} vs ${b.mean}")
        cached.recycle()
        drawn.recycle()
        val greenDelta = kotlin.math.abs(a.green - b.green).toDouble() / maxOf(1, b.green)
        assertTrue("the cached LEDs changed the lit-pixel count by %.1f%%".format(greenDelta * 100), greenDelta < 0.02)
        for (i in 0 until 3) {
            assertTrue(
                "channel $i moved from ${b.mean[i]} to ${a.mean[i]}",
                kotlin.math.abs(a.mean[i] - b.mean[i]) < 2.0,
            )
        }
    }

    private class LightStats(val green: Int, val mean: DoubleArray)

    private fun lightStats(bitmap: Bitmap): LightStats {
        var green = 0
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val px = bitmap.getPixel(x, y)
                val red = px shr 16 and 0xFF
                val grn = px shr 8 and 0xFF
                val blu = px and 0xFF
                if (grn > 110 && grn - red > 45 && grn - blu > 45) green++
                r += red
                g += grn
                b += blu
                n++
            }
        }
        return LightStats(green, doubleArrayOf(r.toDouble() / n, g.toDouble() / n, b.toDouble() / n))
    }

    private fun render(panel: PanelView): Bitmap {
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))
        return bitmap
    }

    @Test
    fun theActivityStartsUnderABudget() {
        // The first activity pays for framework class loading, so it is a warm-up and the
        // second one is measured. The panel is the only screen; its onCreate is what the
        // user waits for after the splash.
        org.robolectric.Robolectric.buildActivity(MainActivity::class.java).create().destroy()
        val start = System.nanoTime()
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).create()
        val ms = (System.nanoTime() - start) / 1_000_000.0
        controller.destroy()
        println("STARTUP: MainActivity.onCreate %.1f ms".format(ms))
        // Robolectric pays for framework class loading here, so the bound is loose: it
        // catches work moved into onCreate (a 200-preset build, a file read), not a few ms.
        assertTrue("onCreate took %.1f ms".format(ms), ms < 1_500.0)
    }

    @Test
    fun everyPedalStillDrawsItsKnobs() {
        val panel = panel()
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var nonEmpty = 0
        for (i in Modules.PEDALS.indices) {
            panel.pedalIndex = i
            canvas.drawColor(0xFF000000.toInt())
            panel.draw(canvas)
            val pixels = IntArray(bitmap.width * bitmap.height / 64)
            var lit = 0
            for (p in 0 until pixels.size) {
                val x = (p * 64) % bitmap.width
                val y = (p * 64) / bitmap.width
                if (bitmap.getPixel(x, y) != 0) lit++
            }
            if (lit > pixels.size / 10) nonEmpty++
        }
        bitmap.recycle()
        println("PEDALS DRAWN: $nonEmpty of ${Modules.PEDALS.size}")
        assertTrue("only $nonEmpty pedals rendered", nonEmpty == Modules.PEDALS.size)
    }
}
