package com.altomedia.altomagic.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * The pedal console's skin: one chamfered frame with a cyan -> magenta light pipe, dark navy
 * panels, glossy pills and a machined metal wordmark.
 *
 * The reference the owner supplied draws a single outer frame whose only cut corners are the
 * four outer ones, straight sides, a neon rail that runs blue on the left and magenta on the
 * right, and every control inside its own bevelled cell. All of it is painted here so the
 * twenty consoles share one implementation.
 */
object ConsoleSkin {
    const val NAVY_DEEP = 0xFF050B16.toInt()
    const val NAVY = 0xFF0A1526.toInt()
    const val NAVY_HI = 0xFF122238.toInt()
    const val CYAN = 0xFF35D6FF.toInt()
    const val CYAN_DEEP = 0xFF0E7FBF.toInt()
    const val MAGENTA = 0xFFFF3FD0.toInt()
    const val VIOLET = 0xFF8A5CFF.toInt()
    const val TEXT = 0xFFEAF6FF.toInt()
    const val MUTED = 0xFF8FA6BC.toInt()
    const val GREEN = 0xFF22D46B.toInt()
    const val RED = 0xFFE8443F.toInt()

    /** Chamfered path: only the four outer corners are cut, every side stays straight. */
    fun chamfer(rect: RectF, cut: Float, out: Path = Path()): Path {
        out.reset()
        val c = minOf(cut, minOf(rect.width(), rect.height()) * 0.4f)
        out.moveTo(rect.left + c, rect.top)
        out.lineTo(rect.right - c, rect.top)
        out.lineTo(rect.right, rect.top + c)
        out.lineTo(rect.right, rect.bottom - c)
        out.lineTo(rect.right - c, rect.bottom)
        out.lineTo(rect.left + c, rect.bottom)
        out.lineTo(rect.left, rect.bottom - c)
        out.lineTo(rect.left, rect.top + c)
        out.close()
        return out
    }
}

/** Background of a console sheet: one frame, straight sides, four chamfered corners. */
class ConsoleFrameDrawable : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.MITER
    }
    private val rect = RectF()
    private val path = Path()
    private val inner = Path()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        rect.set(bounds)
        ConsoleSkin.chamfer(rect, 26f, path)
        val inset = RectF(rect.left + 9f, rect.top + 9f, rect.right - 9f, rect.bottom - 9f)
        ConsoleSkin.chamfer(inset, 20f, inner)
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        // body: near-black navy with a lit top and a dark seat
        fill.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(0xFF0B1626.toInt(), ConsoleSkin.NAVY_DEEP, 0xFF04070D.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        fill.alpha = 255
        canvas.drawPath(path, fill)
        fill.shader = null

        // the light pipe: three passes, brightest at the edge, running blue -> magenta
        val grad = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(ConsoleSkin.CYAN, 0xFF3FA9FF.toInt(), ConsoleSkin.VIOLET, ConsoleSkin.MAGENTA),
            null,
            Shader.TileMode.CLAMP,
        )
        rail.shader = grad
        rail.strokeWidth = 11f
        rail.alpha = 46
        canvas.drawPath(path, rail)
        rail.strokeWidth = 5f
        rail.alpha = 120
        canvas.drawPath(path, rail)
        rail.strokeWidth = 2.2f
        rail.alpha = 255
        canvas.drawPath(path, rail)
        rail.shader = null

        // gunmetal collar inside the pipe, then the dark well the cells sit in
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = 5f
        fill.color = 0xFF16222F.toInt()
        canvas.drawPath(inner, fill)
        fill.strokeWidth = 1.2f
        fill.color = 0x66FFFFFF
        canvas.drawPath(inner, fill)
        fill.style = Paint.Style.FILL
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/**
 * Glossy 3D pill: RESET, ON/OFF, CLOSE and the pedal preset slots. It is a real [Button], so
 * the sheet's tests can find it by label and click it.
 */
class GlossPill @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : Button(context, attrs) {

    enum class Style { PRIMARY, ON, DANGER, NEUTRAL }

    var style: Style = Style.NEUTRAL
        set(value) {
            field = value
            invalidate()
        }

    /** A drawn symbol: the font glyphs for reset and power show as boxes on some phones. */
    var icon = 0
        set(value) {
            field = value
            val left = if (value == ICON_RESET || value == ICON_POWER) 40f else 16f
            setPadding(UiKit.dp(context, left), 0, UiKit.dp(context, 12f), 0)
            invalidate()
        }

    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFFFFFFF.toInt()
    }

    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gloss = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isAllCaps = false
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setTextColor(ConsoleSkin.TEXT)
        textSize = 12f
        letterSpacing = 0.10f
        background = null
        minHeight = 0
        minWidth = 0
        setPadding(UiKit.dp(context, 16f), UiKit.dp(context, 7f), UiKit.dp(context, 16f), UiKit.dp(context, 7f))
        stateListAnimator = null
    }

    private fun colours(): IntArray = when (style) {
        Style.PRIMARY -> intArrayOf(0xFF6FE4FF.toInt(), ConsoleSkin.CYAN_DEEP)
        Style.ON -> intArrayOf(0xFF63F59B.toInt(), 0xFF0F8B43.toInt())
        Style.DANGER -> intArrayOf(0xFFFF7C6E.toInt(), 0xFFA81612.toInt())
        Style.NEUTRAL -> intArrayOf(0xFF22405F.toInt(), 0xFF0A1524.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val inset = 2f
        rect.set(inset, inset, width - inset, height - inset)
        val radius = rect.height() / 2f
        val c = colours()
        // cast shadow, then the face, then the glass highlight on the upper half
        face.color = 0x66000000
        canvas.drawRoundRect(
            RectF(rect.left, rect.top + 2.5f, rect.right, rect.bottom + 2.5f), radius, radius, face,
        )
        face.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, c[0], c[1], Shader.TileMode.CLAMP)
        face.alpha = 255
        canvas.drawRoundRect(rect, radius, radius, face)
        face.shader = null
        gloss.shader = LinearGradient(
            0f, rect.top, 0f, rect.centerY(),
            intArrayOf(0x88FFFFFF.toInt(), 0x11FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )
        gloss.alpha = 255
        canvas.drawRoundRect(
            RectF(rect.left + 3f, rect.top + 2f, rect.right - 3f, rect.centerY()), radius, radius, gloss,
        )
        gloss.shader = null
        rim.strokeWidth = 1.6f
        rim.color = if (style == Style.NEUTRAL) 0xFF2F6FA8.toInt() else 0xCCFFFFFF.toInt()
        canvas.drawRoundRect(rect, radius, radius, rim)
        super.onDraw(canvas)
        drawIcon(canvas)
    }

    private fun drawIcon(canvas: Canvas) {
        if (icon == 0) return
        val r = height * 0.19f
        val cy = height / 2f
        val cx = if (icon == ICON_CLOSE) width / 2f else height * 0.55f
        mark.strokeWidth = height * 0.085f
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        when (icon) {
            ICON_CLOSE -> {
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, mark)
                canvas.drawLine(cx - r, cy + r, cx + r, cy - r, mark)
            }
            ICON_POWER -> {
                canvas.drawArc(oval, -55f, 290f, false, mark)
                canvas.drawLine(cx, cy - r * 1.3f, cx, cy - r * 0.15f, mark)
            }
            else -> {
                canvas.drawArc(oval, -150f, 300f, false, mark)
                canvas.drawLine(cx - r * 0.87f, cy - r * 0.5f, cx - r * 1.35f, cy - r * 0.95f, mark)
                canvas.drawLine(cx - r * 0.87f, cy - r * 0.5f, cx - r * 0.25f, cy - r * 0.6f, mark)
            }
        }
    }

    companion object {
        const val ICON_RESET = 1
        const val ICON_POWER = 2
        const val ICON_CLOSE = 3
    }
}

/** Machined metal wordmark: the pedal code in the console header. */
class MetalLabel @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var label: String = ""
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }

    override fun onDraw(canvas: Canvas) {
        if (label.isEmpty() || height <= 0) return
        var size = height * 0.86f
        paint.textSize = size
        val room = width.toFloat()
        val measured = paint.measureText(label)
        if (measured > room && measured > 0f) {
            size *= room / measured
            paint.textSize = size
        }
        val baseline = height / 2f + size * 0.35f
        // extrusion, then the silver face, then a white specular top edge
        paint.color = 0xFF06101C.toInt()
        for (i in 4 downTo 1) canvas.drawText(label, 0f, baseline + i * 0.9f, paint)
        paint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFC9D6E2.toInt(), 0xFF6E7F90.toInt(), 0xFFE8F2FA.toInt()),
            floatArrayOf(0f, 0.42f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        paint.alpha = 255
        canvas.drawText(label, 0f, baseline, paint)
        paint.shader = null
        paint.color = 0x99FFFFFF.toInt()
        canvas.drawText(label, 0f, baseline - 1.2f, paint)
    }
}

/** Chip for the character selector: lit cyan when active, dark navy with a neon rim when not. */
fun consoleChip(context: Context, label: String, active: Boolean, accent: Int = ConsoleSkin.CYAN): TextView =
    TextView(context).apply {
        text = label
        textSize = 14f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.08f
        gravity = Gravity.CENTER
        isAllCaps = false
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(UiKit.dp(context, 16f), UiKit.dp(context, 8f), UiKit.dp(context, 16f), UiKit.dp(context, 8f))
        paintChip(this, active, accent)
    }

/** Repaints a chip in place; the console calls this when the character changes. */
fun paintChip(chip: TextView, active: Boolean, accent: Int = ConsoleSkin.CYAN) {
    val context = chip.context
    if (active) {
        // The artwork fills the selected character with a blue gradient and keeps the
        // lettering white; a black label read as a disabled key.
        chip.setTextColor(ConsoleSkin.TEXT)
        chip.background = GlossFace(context, 0xFF2C86FF.toInt(), 0xFF0B3FA8.toInt(), lit = true)
    } else {
        chip.setTextColor(ConsoleSkin.TEXT)
        chip.background = GlossFace(context, ConsoleSkin.NAVY_HI, ConsoleSkin.NAVY, lit = false)
    }
}

/** Flat-ish pill background for chips and small keys. */
private class GlossFace(
    context: Context,
    private val top: Int,
    private val bottom: Int,
    private val lit: Boolean,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val radius = UiKit.dp(context, 14f).toFloat()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        rect.set(bounds)
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, top, bottom, Shader.TileMode.CLAMP)
        paint.alpha = 255
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null
        paint.shader = LinearGradient(
            0f, rect.top, 0f, rect.centerY(),
            intArrayOf(if (lit) 0x99FFFFFF.toInt() else 0x33FFFFFF, 0x00FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )
        paint.alpha = 255
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null
        rim.strokeWidth = 1.4f
        rim.color = if (lit) 0xCCFFFFFF.toInt() else 0xFF2A6FA8.toInt()
        canvas.drawRoundRect(rect, radius, radius, rim)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/** One parameter's cell: a bevelled panel with a lit top lip, the way the reference draws it. */
class ConsoleCell(context: Context, private val highlighted: Boolean = false) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val path = Path()
    private val cut = UiKit.dp(context, 7f).toFloat()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        rect.set(bounds)
        ConsoleSkin.chamfer(rect, cut, path)
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        fill.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(ConsoleSkin.NAVY_HI, 0xFF0A1420.toInt(), 0xFF060C15.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        fill.alpha = 255
        canvas.drawPath(path, fill)
        fill.shader = null
        // lit top lip and dark seat
        fill.color = 0x55FFFFFF.toInt()
        canvas.drawRect(rect.left + cut, rect.top, rect.right - cut, rect.top + 1.4f, fill)
        fill.color = 0x99000000.toInt()
        canvas.drawRect(rect.left + cut, rect.bottom - 1.6f, rect.right - cut, rect.bottom, fill)
        rim.strokeWidth = 1.6f
        rim.color = if (highlighted) 0xCC35D6FF.toInt() else 0xFF1E4A66.toInt()
        canvas.drawPath(path, rim)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/** The value window under a knob: dark glass with a cyan rim. */
class ConsoleValueChip(context: Context) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val radius = UiKit.dp(context, 7f).toFloat()

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        rect.set(bounds)
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        fill.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(0xFF0B1B2B.toInt(), 0xFF040A12.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        fill.alpha = 255
        canvas.drawRoundRect(rect, radius, radius, fill)
        fill.shader = null
        rim.strokeWidth = 1.4f
        rim.color = 0xAA35D6FF.toInt()
        canvas.drawRoundRect(rect, radius, radius, rim)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
