package com.altomedia.altomagic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.ui.ModuleSheet
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The pedal console on a real landscape phone: 360 dp of height, 640 dp of width. The
 * console is laid out in dp, so a two row pedal plus the preset bank is taller and wider
 * than the screen - the knobs scroll and the footer stays pinned.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h360dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModuleSheetFitTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val callback = object : ModuleSheet.Callback {
        override fun onParam(moduleId: String, paramIndex: Int, value: Float) = Unit
        override fun onParamCommit(moduleId: String, paramIndex: Int) = Unit
        override fun onType(moduleId: String, typeIndex: Int) = Unit
        override fun onToggle(moduleId: String, enabled: Boolean) = Unit
    }

    private fun render(id: String): View {
        val metrics = context.resources.displayMetrics
        val preset = Preset.blank()
        val module = Modules.byId(id)
        preset.setOn(module.id, true)
        val view = ModuleSheet.create(context, module, preset, callback) {}
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/console-phone-$id.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return view
    }

    private fun bottomInRoot(root: View, target: View): Int {
        var top = 0
        var v: View? = target
        while (v != null) {
            top += v.top
            if (v === root) break
            v = v.parent as? View
        }
        return top + target.height
    }

    private fun rightInRoot(root: View, target: View): Int {
        var left = 0
        var v: View? = target
        while (v != null) {
            left += v.left
            if (v === root) break
            v = v.parent as? View
        }
        return left + target.width
    }

    private fun findButton(root: View, label: String): Button? {
        if (root is Button && root.text.toString() == label) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findButton(root.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    private fun insideScroll(view: View, stop: View): Boolean {
        var parent = view.parent as? View
        while (parent != null && parent !== stop) {
            if (parent is ScrollView || parent is android.widget.HorizontalScrollView) return true
            parent = parent.parent as? View
        }
        return false
    }

    private fun countScrolls(root: View): Int {
        var count = if (root is ScrollView) 1 else 0
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) count += countScrolls(root.getChildAt(i))
        }
        return count
    }

    @Test
    fun theConsoleFitsALandscapePhone() {
        val metrics = context.resources.displayMetrics
        for (id in listOf("eq", "eq7", "drive", "rotary", "global", "gate")) {
            val view = render(id)
            val panel = (view as ViewGroup).getChildAt(0)
            // The artwork closes from the header's X, so the console has no footer: the
            // grid itself has to stay inside the sheet.
            val bottom = bottomInRoot(view, panel)
            assertTrue(
                "$id: the console ends at ${bottom}px, the screen is ${metrics.heightPixels}px",
                bottom <= metrics.heightPixels,
            )
            assertTrue(
                "$id: the sheet is ${panel.height}px tall, the screen is ${metrics.heightPixels}px",
                panel.height <= metrics.heightPixels,
            )
            assertTrue(
                "$id: the sheet is ${panel.width}px wide, the screen is ${metrics.widthPixels}px",
                panel.width <= metrics.widthPixels,
            )
        }
    }

    @Test
    fun noControlOverflowsTheSheet() {
        for (id in listOf("eq", "eq7", "rotary", "chorus")) {
            val view = render(id)
            val panel = (view as ViewGroup).getChildAt(0)
            fun walk(v: View) {
                // Scrolled content is allowed to extend past its viewport; everything
                // else has to sit inside the sheet.
                // FitBox content is scaled; its on-screen size is checked in its own test below.
                if (v !== view && v !== panel && !insideScroll(v, panel) &&
                    generateSequence(v.parent) { it.parent }.none { it is com.altomedia.altomagic.ui.FitBox }
                ) {
                    val right = rightInRoot(view, v)
                    assertTrue(
                        "$id: ${v.javaClass.simpleName} reaches ${right}px, past the sheet at ${panel.right}px",
                        right <= panel.right + 2,
                    )
                    val bottom = bottomInRoot(view, v)
                    assertTrue(
                        "$id: ${v.javaClass.simpleName} ends at ${bottom}px, past the sheet at ${panel.bottom}px",
                        bottom <= panel.bottom + 2,
                    )
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(panel)
        }
    }

    @Test
    fun everyKnobShowsAtOnceWithoutScrolling() {
        for (id in listOf("eq", "dist", "comp")) {
            val view = render(id)
            fun find(v: View): com.altomedia.altomagic.ui.FitBox? =
                v as? com.altomedia.altomagic.ui.FitBox
                    ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            val box = requireNotNull(find(view)) { "$id: the console has no FitBox" }
            val body = box.getChildAt(0)
            assertTrue("$id: too tall", body.height * body.scaleY <= box.height + 2)
            assertTrue("$id: too wide", body.width * body.scaleX <= box.width + 2)
        }
    }
}
