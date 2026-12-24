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
    fun presetBankLoadsAll200Slots() {
        val repo = PresetRepository(context)
        assertEquals(200, repo.all().size)
        val first = repo.preset(1, 0)
        assertEquals("CLEAN · SPARKLE", first.name)
        assertTrue(first.isOn("comp"))
        assertEquals(Modules.ALL.size, first.values.size)
        val metal = repo.preset(4, 3)
        assertTrue(metal.name.isNotBlank())
        assertTrue(metal.isOn("dist"))
        assertEquals(4, metal.bank)
        assertEquals("20-J", repo.preset(20, 9).slotLabel)
    }

    /**
     * The gate never leaves the chain, so its potentiometers live in the strip under
     * POWER. They must be hittable there and must write through to the preset.
     */
    @Test
    fun gatePotentiometersSitUnderPowerAndRespond() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(1, 0).copy()
        view.powered = true
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)

        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val before = view.preset.value(gate.id, 0)
        val touched = mutableListOf<Int>()
        view.listener = object : PanelView.Listener {
            override fun onParam(moduleIndex: Int, paramIndex: Int, value: Float) {
                touched.add(paramIndex)
            }
            override fun onParamCommit(moduleIndex: Int, paramIndex: Int) = Unit
            override fun onFoot(foot: com.altomedia.altomagic.model.FootDef) = Unit
            override fun onNav(action: String) = Unit
            override fun onType(moduleId: String, typeIndex: Int) = Unit
            override fun onEncoder(delta: Float) = Unit
            override fun onLcdTap() = Unit
            override fun onSettings(moduleId: String) = Unit
        }

        // Strip geometry: 20..240 wide, knobs on the row 62 px below its top.
        val knobX = 20f + 6f + ((240f - 20f - 12f) / gate.primaryParams.size) * 0.5f
        val knobY = 260f + 52f
        val now = android.os.SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, knobX, knobY, 0)
        val move = android.view.MotionEvent.obtain(now, now + 16, android.view.MotionEvent.ACTION_MOVE, knobX, knobY - 70f, 0)
        val up = android.view.MotionEvent.obtain(now, now + 32, android.view.MotionEvent.ACTION_UP, knobX, knobY - 70f, 0)
        view.onTouchEvent(down)
        view.onTouchEvent(move)
        view.onTouchEvent(up)

        assertTrue("the gate threshold knob did not receive the drag", touched.contains(0))
        assertTrue(
            "dragging up must raise the gate threshold",
            view.preset.value(gate.id, 0) > before,
        )
        down.recycle()
        move.recycle()
        up.recycle()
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
    fun panelRendersLastDeckPage() {
        val repo = PresetRepository(context)
        val view = PanelView(context)
        view.preset = repo.preset(20, 9).copy()
        view.bank = 20
        view.slot = 9
        view.deckPage = Modules.PAGE_COUNT - 1
        view.powered = true
        view.presetActive = true
        view.bankNames = repo.bank(20).map { it.name }
        render(view, "/tmp/panel-deck-last.png")
        // The four newest blocks must be on that page and be hittable.
        val page = Modules.page(Modules.PAGE_COUNT - 1).map { it.id }
        assertTrue(page.contains("eq7"))
        assertTrue(page.contains("limiter"))
        assertTrue(Modules.bottomFoot(Modules.PAGE_COUNT - 1).size == Modules.page(Modules.PAGE_COUNT - 1).size)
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
        for (id in listOf("drive", "preamp", "chorus", "delay", "gate", "global", "shimmer", "eq7")) {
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
