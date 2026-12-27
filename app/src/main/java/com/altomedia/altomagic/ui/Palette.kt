package com.altomedia.altomagic.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Paint

/** Shared colours, typefaces and paint helpers for the canvas-drawn hardware. */
object Palette {
    const val CHASSIS = 0xFF050C15.toInt()
    const val CHASSIS_HI = 0xFF0B1A28.toInt()
    const val DECK = 0xFF081522.toInt()
    const val PLATE_TOP = 0xFFE4E8EE.toInt()
    const val PLATE_BOTTOM = 0xFFB9C1CA.toInt()
    const val PLATE_TEXT = 0xFF10141A.toInt()
    const val PANEL = 0xFF0D2033.toInt()
    const val PANEL_HI = 0xFF153650.toInt()
    const val LABEL = 0xFFF2F8FF.toInt()
    const val LABEL_DIM = 0xFF9DB4C9.toInt()
    const val AMBER = 0xFFF0A93B.toInt()
    const val CYAN = 0xFF35D6FF.toInt()
    const val GREEN = 0xFF57F5A0.toInt()
    const val RED = 0xFFE8443F.toInt()
    const val LCD_BG = 0xFF0A2C45.toInt()

    /**
     * The glass has its own palette: warm amber phosphor against the panel's cool white and
     * steel, so a glance tells printed hardware from what the display is saying. Nothing
     * outside the bezel uses these.
     */
    const val LCD_TEXT = 0xFFFFC46B.toInt()
    const val LCD_BRIGHT = 0xFFFFF3D6.toInt()
    const val LCD_DIM = 0xFFB4863F.toInt()
    const val LCD_ON = 0xFF7CFFC4.toInt()

    /**
     * Brushed silver for the panel keys: a bright top face, a shaded seat and a graphite
     * side, with dark engraved lettering. The keys read as machined aluminium.
     */
    const val SILVER_HI = 0xFFFBFDFF.toInt()
    const val SILVER = 0xFFD9DFE6.toInt()
    const val SILVER_LO = 0xFF9BA5B1.toInt()
    const val SILVER_SEAT = 0xFF78828E.toInt()
    const val SILVER_EDGE = 0xFF39424C.toInt()
    const val SILVER_SIDE = 0xFF5E6873.toInt()
    const val ENGRAVE = 0xFF242A31.toInt()

    /**
     * The display's light pipe: the neon rail that hugs the bezel, blue at the left and
     * magenta at the right, exactly like the reference artwork.
     */
    const val NEON_BLUE = 0xFF2E9BFF.toInt()
    const val NEON_CYAN = 0xFF35D6FF.toInt()
    const val NEON_INDIGO = 0xFF6A6BFF.toInt()
    const val NEON_VIOLET = 0xFFB84BFF.toInt()
    const val NEON_MAGENTA = 0xFFF03BFF.toInt()
    const val GUNMETAL_HI = 0xFF39434F.toInt()
    const val GUNMETAL = 0xFF232C36.toInt()
    const val GUNMETAL_LO = 0xFF11171E.toInt()

    /** Glass pane of a pedal block and plate, straight from the layout mockup. */
    const val GLASS_TOP = 0xFF14314A.toInt()
    const val GLASS_BOT = 0xFF07131F.toInt()
    const val EDGE = 0xFF1E4A66.toInt()
    const val EDGE_DIM = 0xFF17384F.toInt()

    val labelType: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val bodyType: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val monoType: Typeface = Typeface.create("monospace", Typeface.BOLD)

    /** The wordmark's cut: the black-weight grotesque, the heaviest modern family on the device. */
    val brandType: Typeface = Typeface.create("sans-serif-black", Typeface.BOLD)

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
