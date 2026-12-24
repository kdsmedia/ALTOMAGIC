package com.altomedia.altomagic.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Paint

/** Shared colours, typefaces and paint helpers for the canvas-drawn hardware. */
object Palette {
    const val CHASSIS = 0xFF0B0D10.toInt()
    const val CHASSIS_HI = 0xFF16191E.toInt()
    const val DECK = 0xFF101317.toInt()
    const val PLATE_TOP = 0xFFE4E8EE.toInt()
    const val PLATE_BOTTOM = 0xFFB9C1CA.toInt()
    const val PLATE_TEXT = 0xFF10141A.toInt()
    const val PANEL = 0xFF171A1F.toInt()
    const val PANEL_HI = 0xFF1E2228.toInt()
    const val LABEL = 0xFFDCE4EC.toInt()
    const val LABEL_DIM = 0xFFA2ADB9.toInt()
    const val AMBER = 0xFFFF7B00.toInt()
    const val CYAN = 0xFF00E5FF.toInt()
    const val GREEN = 0xFF5CFF8A.toInt()
    const val RED = 0xFFE04B4B.toInt()
    const val LCD_BG = 0xFF04141C.toInt()
    const val LCD_TEXT = 0xFFB8F3FF.toInt()
    const val LCD_BRIGHT = 0xFFE6FEFF.toInt()

    val labelType: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val bodyType: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val monoType: Typeface = Typeface.create("monospace", Typeface.BOLD)

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    fun mix(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    fun fillPaint(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun strokePaint(color: Int, width: Float): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = width
        }
}
