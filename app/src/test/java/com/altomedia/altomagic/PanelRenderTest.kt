package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ui.ModuleSheet
import com.altomedia.altomagic.ui.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelRenderTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun presetBankLoadsAll594Slots() {
        val repo = PresetRepository(context)
        assertEquals(594, repo.all().size)
        val first = repo.preset(1, 0)
        assertEquals("MIDNIGHT STACK", first.name)
        assertTrue(first.isOn("drive"))
        assertEquals(Modules.ALL.size, first.values.size)
        val generated = repo.preset(7, 3)
        assertTrue(generated.name.isNotBlank())
        assertEquals(7, generated.bank)
    }

    private fun render(view: PanelView, name: String, w: Int = 1920, h: Int = 1080) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File(name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue(out.length() > 10_000)
    }

    @Test
    fun panelRendersToBitmap() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.bank = 1
        view.slot = 0
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-render.png")
    }

    @Test
    fun panelRendersSecondDeckPage() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 2).copy()
        view.bank = 1
        view.slot = 2
        view.deckPage = 1
        view.powered = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-deck2.png")
    }

    @Test
    fun manualModeRenders() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.bank = 3
        view.slot = 1
        view.powered = true
        view.presetActive = false
        view.bankNames = repo.bank(3).map { it.name }
        render(view, "/tmp/panel-manual.png")
    }

    @Test
    fun panelFillsWidePhoneAspect() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(2, 3).copy()
        view.bank = 2
        view.slot = 3
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(2).map { it.name }
        render(view, "/tmp/panel-wide.png", w = 2400, h = 1080)
    }

    @Test
    fun moduleConsoleRenders() {
        val repo = PresetRepository(context)
        val preset = repo.preset(1, 0).copy()
        val callback = object : ModuleSheet.Callback {
            override fun onParam(moduleId: String, paramIndex: Int, value: Float) = Unit
            override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onToggle(moduleId: String, enabled: Boolean) = Unit
        }
        for (id in listOf("drive", "amp", "chorus", "delay", "gate", "global")) {
            val view = ModuleSheet.create(context, Modules.byId(id), preset, callback) {}
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, 1920, 1080)
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            FileOutputStream(File("/tmp/console-$id.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun panelRendersLcdParamPage() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 1).copy()
        view.bank = 1
        view.slot = 1
        view.lcdPage = 2
        view.powered = true
        view.bankNames = repo.bank(1).map { it.name }
        render(view, "/tmp/panel-render-page.png")
    }
}
