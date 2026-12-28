package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.audio.AudioEngine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Chromatic tuner overlay: pitch tracking, cents gauge and string guide. */
class TunerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onClose()
        fun onReferenceChanged(a4: Float)
    }

    var listener: Listener? = null
    var a4: Float = 440f
        set(value) {
            field = value
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.labelType }
    private val rect = RectF()

    private var scale = 1f
    private var offX = 0f
    private var offY = 0f

    private val panel = RectF(430f, 250f, 1490f, 830f)
    private val closeRect = RectF(1400f, 268f, 1470f, 310f)
    private val minusRect = RectF(560f, 700f, 650f, 748f)
    private val plusRect = RectF(840f, 700f, 930f, 748f)

    private val strings = listOf("E2" to 82.41f, "A2" to 110f, "D3" to 146.83f, "G3" to 196f, "B3" to 246.94f, "E4" to 329.63f)

    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 40)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scale = min(w / 1920f, h / 1080f)
        offX = (w - 1920f * scale) / 2f
        offY = (h - 1080f * scale) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        fill.color = 0xC0040608.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)

        fill.shader = LinearGradient(
            panel.left, panel.top, panel.left, panel.bottom,
            intArrayOf(0xFF10151A.toInt(), 0xFF090C10.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(panel, 16f, 16f, fill)
        fill.shader = null
        stroke.color = 0xFF2A323A.toInt()
        stroke.strokeWidth = 2f
        canvas.drawRoundRect(panel, 16f, 16f, stroke)

        drawText(canvas, "TUNER · CHROMATIC", panel.left + 34f, panel.top + 48f, 20f, Palette.LABEL, spacing = 0.18f)
        drawText(canvas, "AUTO-MUTE ACTIVE", panel.centerX(), panel.top + 48f, 14f, Palette.AMBER, Paint.Align.CENTER, spacing = 0.16f)
        drawText(canvas, "✕", closeRect.centerX(), closeRect.centerY() + 8f, 24f, Palette.LABEL, Paint.Align.CENTER)

        val freq = AudioEngine.pitchHz
        val confidence = AudioEngine.pitchConfidence
        val hasPitch = freq > 30f && confidence > 0.25f
        val (note, octave) = if (hasPitch) AudioEngine.noteName(freq, a4) else "-" to 0
        val target = if (hasPitch) {
            val midi = Math.round(69.0 + 12.0 * kotlin.math.ln((freq / a4).toDouble()) / kotlin.math.ln(2.0)).toInt()
            AudioEngine.midiToFreq(midi, a4)
        } else a4
        val cents = if (hasPitch) AudioEngine.cents(freq, target) else 0f
        val inTune = hasPitch && abs(cents) < 5f

        // note dial
        val dialX = panel.centerX()
        val dialY = panel.top + 210f
        fill.shader = RadialGradient(
            dialX, dialY - 20f, 150f,
            intArrayOf(0x3300E5FF, 0x00000000),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(dialX, dialY, 150f, fill)
        fill.shader = null
        stroke.color = if (inTune) Palette.GREEN else Palette.withAlpha(Palette.CYAN, 140)
        stroke.strokeWidth = 2.4f
        canvas.drawCircle(dialX, dialY, 118f, stroke)
        stroke.color = Palette.withAlpha(Palette.CYAN, 60)
        stroke.strokeWidth = 1.2f
        canvas.drawCircle(dialX, dialY, 104f, stroke)

        drawText(
            canvas,
            note,
            dialX,
            dialY + 26f,
            92f,
            if (inTune) Palette.GREEN else Palette.LCD_BRIGHT,
            Paint.Align.CENTER,
            spacing = 0.02f,
        )
        drawText(canvas, if (hasPitch) octave.toString() else "", dialX + 74f, dialY + 26f, 26f, Palette.LCD_TEXT, Paint.Align.CENTER)

        // cents gauge
        val gaugeLeft = panel.left + 90f
        val gaugeRight = panel.right - 90f
        val gaugeY = panel.top + 400f
        fill.color = 0xFF0B1A22.toInt()
        rect.set(gaugeLeft, gaugeY - 26f, gaugeRight, gaugeY + 26f)
        canvas.drawRoundRect(rect, 10f, 10f, fill)
        stroke.color = 0xFF1D3A46.toInt()
        stroke.strokeWidth = 1.4f
        canvas.drawRoundRect(rect, 10f, 10f, stroke)
        for (i in -5..5) {
            val x = gaugeLeft + (gaugeRight - gaugeLeft) * ((i + 5) / 10f)
            val tall = i == 0
            stroke.color = if (tall) Palette.CYAN else Palette.withAlpha(Palette.CYAN, 90)
            stroke.strokeWidth = if (tall) 2f else 1f
            canvas.drawLine(x, gaugeY - if (tall) 22f else 12f, x, gaugeY + if (tall) 22f else 12f, stroke)
        }
        val needleX = gaugeLeft + (gaugeRight - gaugeLeft) * ((cents.coerceIn(-50f, 50f) + 50f) / 100f)
        fill.color = if (inTune) Palette.GREEN else Palette.AMBER
        rect.set(needleX - 3f, gaugeY - 30f, needleX + 3f, gaugeY + 30f)
        canvas.drawRoundRect(rect, 3f, 3f, fill)

        drawText(
            canvas,
            if (hasPitch) "%+.0f cent".format(cents) else "— cent",
            panel.centerX(),
            gaugeY + 78f,
            26f,
            if (inTune) Palette.GREEN else Palette.LCD_BRIGHT,
            Paint.Align.CENTER,
            mono = true,
        )
        drawText(
            canvas,
            if (hasPitch) "%.2f Hz".format(freq) else "— Hz",
            panel.centerX(),
            gaugeY + 104f,
            14f,
            Palette.LCD_TEXT,
            Paint.Align.CENTER,
            mono = true,
        )

        // string guide
        val stringY = panel.bottom - 150f
        val spacing = 96f
        val startX = panel.centerX() - spacing * (strings.size - 1) / 2f
        strings.forEachIndexed { i, (name, freqTarget) ->
            val x = startX + spacing * i
            val active = hasPitch && abs(AudioEngine.cents(freq, freqTarget)) < 60f
            rect.set(x - 34f, stringY - 26f, x + 34f, stringY + 26f)
            fill.color = if (active) Palette.CYAN else 0xFF131A20.toInt()
            canvas.drawRoundRect(rect, 8f, 8f, fill)
            stroke.color = if (active) Palette.CYAN else 0xFF26303A.toInt()
            stroke.strokeWidth = 1.2f
            canvas.drawRoundRect(rect, 8f, 8f, stroke)
            drawText(
                canvas,
                name,
                x,
                stringY + 6f,
                14f,
                if (active) 0xFF04141C.toInt() else Palette.LABEL,
                Paint.Align.CENTER,
                mono = true,
            )
        }

        // reference
        drawButton(canvas, minusRect, "A4 −")
        drawButton(canvas, plusRect, "A4 +")
        drawText(canvas, "A4 = %.0f Hz".format(a4), panel.centerX(), minusRect.centerY() + 8f, 18f, Palette.LCD_BRIGHT, Paint.Align.CENTER, mono = true)
        drawText(
            canvas,
            "PETIK SENAR · DETEKSI PITCH AUTOKORELASI · ENGINE DIMUTE SELAMA TUNING",
            panel.centerX(),
            panel.bottom - 42f,
            11f,
            Palette.LABEL_DIM,
            Paint.Align.CENTER,
            spacing = 0.10f,
        )

        canvas.restore()
    }

    private fun drawButton(canvas: Canvas, r: RectF, label: String) {
        fill.color = 0xFF161C22.toInt()
        canvas.drawRoundRect(r, 8f, 8f, fill)
        stroke.color = 0xFF2A333C.toInt()
        stroke.strokeWidth = 1.2f
        canvas.drawRoundRect(r, 8f, 8f, stroke)
        drawText(canvas, label, r.centerX(), r.centerY() + 6f, 15f, Palette.LABEL, Paint.Align.CENTER, spacing = 0.10f)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return true
        val x = (event.x - offX) / scale
        val y = (event.y - offY) / scale
        when {
            closeRect.contains(x, y) -> listener?.onClose()
            minusRect.contains(x, y) -> listener?.onReferenceChanged((a4 - 1f).coerceIn(435f, 445f))
            plusRect.contains(x, y) -> listener?.onReferenceChanged((a4 + 1f).coerceIn(435f, 445f))
            !panel.contains(x, y) -> listener?.onClose()
        }
        return true
    }

    private fun drawText(
        c: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        align: Paint.Align = Paint.Align.LEFT,
        mono: Boolean = false,
        spacing: Float = 0f,
    ) {
        text.typeface = if (mono) Palette.monoType else Palette.labelType
        text.textSize = size
        text.color = color
        text.textAlign = align
        text.letterSpacing = spacing
        c.drawText(value, x, y, text)
    }
}
