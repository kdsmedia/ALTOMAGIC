package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/** Boot screen: brand mark, power ring and the jack hint. */
class SplashView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onPowerOn: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.labelType }
    private val rect = RectF()

    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private val powerCenter = floatArrayOf(960f, 700f)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        scale = min(w / 1920f, h / 1080f)
        offX = (w - 1920f * scale) / 2f
        offY = (h - 1080f * scale) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        fill.shader = RadialGradient(
            960f, 420f, 900f,
            intArrayOf(0xFF141A21.toInt(), 0xFF07090C.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.shader = null

        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)

        // icon mark
        val markCenter = 960f
        fill.color = 0xFF0D1116.toInt()
        rect.set(markCenter - 96f, 150f, markCenter + 96f, 342f)
        canvas.drawRoundRect(rect, 34f, 34f, fill)
        stroke.color = 0xFF232B33.toInt()
        stroke.strokeWidth = 2f
        canvas.drawRoundRect(rect, 34f, 34f, stroke)

        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                markCenter - 60f, 180f, markCenter + 60f, 320f,
                intArrayOf(0xFF1FE3FF.toInt(), 0xFFB05BFF.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        val path = android.graphics.Path().apply {
            moveTo(markCenter, 182f)
            lineTo(markCenter + 44f, 312f)
            lineTo(markCenter + 22f, 312f)
            lineTo(markCenter, 248f)
            lineTo(markCenter - 22f, 312f)
            lineTo(markCenter - 44f, 312f)
            close()
        }
        canvas.drawPath(path, markPaint)

        // wordmark
        text.typeface = Palette.labelType
        text.textSize = 74f
        text.letterSpacing = 0.16f
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFF2F6FA.toInt()
        canvas.drawText("ALTOMAGIC", markCenter, 440f, text)

        text.textSize = 15f
        text.letterSpacing = 0.24f
        text.color = Palette.LABEL
        canvas.drawText("MULTI-FX PROCESSOR · PROFESSIONAL GUITAR ENGINE", markCenter, 478f, text)

        // power ring
        val cx = powerCenter[0]
        val cy = powerCenter[1]
        fill.shader = RadialGradient(
            cx, cy, 150f,
            intArrayOf(0x44FF7B00, 0x00FF7B00),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, 150f, fill)
        fill.shader = null
        stroke.color = 0xFF2A3038.toInt()
        stroke.strokeWidth = 2f
        canvas.drawCircle(cx, cy, 96f, stroke)
        stroke.color = Palette.AMBER
        stroke.strokeWidth = 3f
        rect.set(cx - 96f, cy - 96f, cx + 96f, cy + 96f)
        canvas.drawArc(rect, 130f, 250f, false, stroke)

        fill.color = 0xFF101418.toInt()
        canvas.drawCircle(cx, cy, 86f, fill)

        text.textSize = 26f
        text.letterSpacing = 0.18f
        text.color = 0xFFFFFFFF.toInt()
        canvas.drawText("POWER ON", cx, cy + 10f, text)

        text.textSize = 15f
        text.letterSpacing = 0.06f
        text.color = Palette.LABEL_DIM
        canvas.drawText(
            "Sambungkan gitar ke jack TRRS 3.5 mm (Mic In) atau USB OTG audio interface,",
            markCenter, 880f, text,
        )
        canvas.drawText(
            "lalu tekan POWER ON. Izin mikrofon diperlukan untuk rantai DSP langsung.",
            markCenter, 908f, text,
        )

        text.textSize = 12f
        text.letterSpacing = 0.18f
        text.color = Palette.LABEL_DIM
        canvas.drawText(
            "v${com.altomedia.altomagic.BuildConfig.VERSION_NAME} · BUILD ${com.altomedia.altomagic.BuildConfig.VERSION_CODE} · ANDROID 8.0+ · LANDSCAPE",
            markCenter,
            980f,
            text,
        )

        canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val x = (event.x - offX) / scale
            val y = (event.y - offY) / scale
            if (hypot(x - powerCenter[0], y - powerCenter[1]) < 140f) onPowerOn?.invoke()
        }
        return true
    }
}
