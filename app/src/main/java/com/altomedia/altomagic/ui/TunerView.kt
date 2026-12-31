package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.audio.AudioEngine
import kotlin.math.abs
import kotlin.math.min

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

    private val frame = ConsoleFrameDrawable()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.labelType }
    private val rect = RectF()

    private var scale = 1f
    private var offX = 0f
    private var offY = 0f

    private val panel = RectF(330f, 90f, 1590f, 990f)
    private val closeRect = RectF(1480f, 120f, 1560f, 184f)
    private val minusRect = RectF(520f, 880f, 700f, 950f)
    private val plusRect = RectF(1220f, 880f, 1400f, 950f)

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

        // A stand-alone digital tuner: LED row on top, lit display, the six strings below.
        frame.setBounds(panel.left.toInt(), panel.top.toInt(), panel.right.toInt(), panel.bottom.toInt())
        frame.draw(canvas)
        val cx = panel.centerX()
        drawText(canvas, "TUNER GITAR", 390f, 166f, 38f, ConsoleSkin.CYAN, spacing = 0.16f)
        drawText(canvas, "OTOMATIS · SUARA DIBISUKAN", cx + 120f, 163f, 24f, Palette.AMBER, Paint.Align.CENTER)
        drawText(canvas, "✕", closeRect.centerX(), closeRect.centerY() + 16f, 46f, Palette.LABEL, Paint.Align.CENTER)

        val freq = AudioEngine.pitchHz
        val hasPitch = freq > 30f && AudioEngine.pitchConfidence > 0.25f
        val ratio = a4 / 440f
        // Which string is being tuned: the nearest one, if it is within a few semitones.
        val nearest = if (hasPitch) strings.indices.minByOrNull { abs(AudioEngine.cents(freq, strings[it].second * ratio)) } else null
        val string = nearest?.takeIf { abs(AudioEngine.cents(freq, strings[it].second * ratio)) < 250f }
        val target = when {
            string != null -> strings[string].second * ratio
            hasPitch -> AudioEngine.midiToFreq(Math.round(69.0 + 12.0 * kotlin.math.ln((freq / a4).toDouble()) / kotlin.math.ln(2.0)).toInt(), a4)
            else -> a4
        }
        val cents = if (hasPitch) AudioEngine.cents(freq, target) else 0f
        val inTune = hasPitch && abs(cents) < 4f
        val (note, octave) = if (hasPitch) AudioEngine.noteName(target, a4) else "–" to 0

        // LED meter: 21 lamps, one per 5 cents; the middle one is green.
        val lit = if (hasPitch) Math.round(cents.coerceIn(-50f, 50f) / 5f) else 99
        for (i in -10..10) {
            val x = cx + i * 52f
            val on = i == lit || (i == 0 && inTune)
            val color = if (i == 0) Palette.GREEN else if (abs(i) <= 3) Palette.AMBER else 0xFFFF3B45.toInt()
            fill.color = if (on) color else Palette.withAlpha(color, 45)
            rect.set(x - 18f, if (i == 0) 212f else 228f, x + 18f, 292f)
            canvas.drawRoundRect(rect, 8f, 8f, fill)
        }
        drawText(canvas, "♭ −50", cx - 520f, 334f, 26f, Palette.LABEL, Paint.Align.CENTER)
        drawText(canvas, "0", cx, 334f, 26f, Palette.LABEL, Paint.Align.CENTER)
        drawText(canvas, "+50 ♯", cx + 520f, 334f, 26f, Palette.LABEL, Paint.Align.CENTER)

        fill.color = 0xFF04141C.toInt()
        rect.set(390f, 354f, 1530f, 700f)
        canvas.drawRoundRect(rect, 22f, 22f, fill)
        val ink = if (inTune) Palette.GREEN else Palette.LCD_BRIGHT
        drawText(canvas, note, cx, 558f, 200f, ink, Paint.Align.CENTER)
        if (hasPitch) drawText(canvas, octave.toString(), cx + 200f, 558f, 60f, Palette.LCD_TEXT, Paint.Align.CENTER)
        drawText(canvas, if (string != null) "SENAR ${6 - string}" else "PETIK SATU SENAR", 420f, 408f, 32f, Palette.LCD_TEXT)
        drawText(canvas, if (hasPitch) "%.1f Hz".format(freq) else "— Hz", 1500f, 408f, 32f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)
        val advice = when {
            !hasPitch -> "MENUNGGU SINYAL"
            inTune -> "PAS"
            cents < 0f -> "KENCANGKAN  ▲  %+.0f cent".format(cents)
            else -> "KENDURKAN  ▼  %+.0f cent".format(cents)
        }
        drawText(canvas, advice, cx, 664f, 44f, ink, Paint.Align.CENTER)

        strings.forEachIndexed { i, (name, _) ->
            val x = cx + (i - 2.5f) * 190f
            val active = i == string
            fill.color = if (active) (if (inTune) Palette.GREEN else Palette.CYAN) else 0xFF131A20.toInt()
            rect.set(x - 82f, 730f, x + 82f, 850f)
            canvas.drawRoundRect(rect, 18f, 18f, fill)
            val c = if (active) 0xFF04141C.toInt() else Palette.LABEL
            drawText(canvas, name, x, 796f, 52f, c, Paint.Align.CENTER)
            drawText(canvas, "senar ${6 - i}", x, 834f, 22f, c, Paint.Align.CENTER)
        }

        drawButton(canvas, minusRect, "A4 −")
        drawButton(canvas, plusRect, "A4 +")
        drawText(canvas, "A4 = %.0f Hz".format(a4), cx, 928f, 34f, Palette.LCD_BRIGHT, Paint.Align.CENTER, mono = true)

        canvas.restore()
    }

    private fun drawButton(canvas: Canvas, r: RectF, label: String) {
        fill.color = 0xFF161C22.toInt()
        canvas.drawRoundRect(r, 8f, 8f, fill)
        stroke.color = 0xFF2A333C.toInt()
        stroke.strokeWidth = 1.2f
        canvas.drawRoundRect(r, 8f, 8f, stroke)
        drawText(canvas, label, r.centerX(), r.centerY() + 11f, 32f, Palette.LABEL, Paint.Align.CENTER, spacing = 0.10f)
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
