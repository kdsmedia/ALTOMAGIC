package com.altomedia.altomagic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.ui.KnobView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max

/** Every custom view must survive being drawn at any size the layout hands it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ViewSizeAuditTest {
    private val sizes = listOf(0 to 0, 1 to 1, 2 to 2, 3 to 3, 4 to 4, 7 to 7, 40 to 44, 104 to 108)

    @Test
    fun aKnobSurvivesEverySize() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val param = Modules.byId("comp").params[0]
        sizes.forEach { (w, h) ->
            val view = KnobView(ctx, param, 0xFFFF7B00.toInt(), highlighted = true)
            draw(view, w, h)
            val plain = KnobView(ctx, param, 0xFFFF7B00.toInt())
            draw(plain, w, h)
        }
    }

    private fun draw(view: View, w: Int, h: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
    }
}
