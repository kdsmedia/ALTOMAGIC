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
            intArrayOf(0xFF232A33.toInt(), 0xFF151A20.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.shader = null

        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)

        // brand artwork: exactly the launcher image, never a redrawn stand-in
        rect.set(960f - 150f, 140f, 960f + 150f, 440f)
        if (!Logo.draw(canvas, context, rect)) {
            fill.color = 0xFF1B222A.toInt()
            canvas.drawRoundRect(rect, 30f, 30f, fill)
        }

        // subtitle
        text.typeface = Palette.labelType
        text.textSize = 15f
        text.letterSpacing = 0.24f
        text.textAlign = Paint.Align.CENTER
        text.color = Palette.LABEL
        canvas.drawText("MULTI-FX PROCESSOR · PROFESSIONAL GUITAR ENGINE", 960f, 496f, text)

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
        rect.set(cx - 96f, cy - 96f, cx + 96f, cy + 96f)
        canvas.drawBitmap(powerArt, null, rect, powerPaint)

        text.textSize = 15f
        text.letterSpacing = 0.06f
        text.color = Palette.LABEL_DIM
        canvas.drawText(
            "Sambungkan gitar ke jack TRRS 3.5 mm (Mic In) atau USB OTG audio interface,",
            960f, 880f, text,
        )
        canvas.drawText(
            "lalu tekan POWER ON. Izin mikrofon diperlukan untuk rantai DSP langsung.",
            960f, 908f, text,
        )

        text.textSize = 12f
        text.letterSpacing = 0.18f
        text.color = Palette.LABEL_DIM
        canvas.drawText(
            "v${com.altomedia.altomagic.BuildConfig.VERSION_NAME} · BUILD ${com.altomedia.altomagic.BuildConfig.VERSION_CODE} · ANDROID 8.0+ · LANDSCAPE",
            960f,
            980f,
            text,
        )

        canvas.restore()
    }

    private val powerArt by lazy {
        android.graphics.BitmapFactory.decodeResource(resources, com.altomedia.altomagic.R.drawable.power_button)
    }
    private val powerPaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG,
    )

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
