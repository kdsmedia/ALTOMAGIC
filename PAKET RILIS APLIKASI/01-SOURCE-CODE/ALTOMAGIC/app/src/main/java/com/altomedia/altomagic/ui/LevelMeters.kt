package com.altomedia.altomagic.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import com.altomedia.altomagic.audio.AudioEngine

/**
 * INPUT / OUTPUT segmented meters for the SETING page, with the dB readout on the right.
 * The view polls [AudioEngine] while it is attached, so the sheet never needs a timer.
 */
class LevelMeters(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val cells = 14
    private val bar = RectF()
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            handler.postDelayed(this, 60L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(tick)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = UiKit.dp(context, 46f)
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val d = context.resources.displayMetrics.density
        val rowHeight = 12f * d
        val gap = 8f * d
        val labelWidth = 58f * d
        val valueWidth = 44f * d
        val meterLeft = labelWidth
        val meterRight = width - valueWidth
        val cellGap = 3f * d
        val cellWidth = (meterRight - meterLeft - cellGap * (cells - 1)) / cells

        listOf(
            "INPUT" to AudioEngine.inLevel,
            "OUTPUT" to AudioEngine.outLevel,
        ).forEachIndexed { index, (name, level) ->
            val top = index * (rowHeight + gap)
            label.textSize = 10f * d
            label.color = UiKit.MUTED
            canvas.drawText(name, 0f, top + rowHeight - 2f * d, label)

            val lit = (AudioEngine.meterFraction(level) * cells).toInt().coerceIn(0, cells)
            for (i in 0 until cells) {
                bar.set(
                    meterLeft + i * (cellWidth + cellGap),
                    top,
                    meterLeft + i * (cellWidth + cellGap) + cellWidth,
                    top + rowHeight,
                )
                paint.color = if (i < lit) segmentColor(i) else 0xFF2C343D.toInt()
                canvas.drawRoundRect(bar, 2f * d, 2f * d, paint)
            }

            val db = AudioEngine.linearToDb(level)
            text.textSize = 10f * d
            text.color = if (db > -1f) UiKit.AMBER else UiKit.MUTED
            canvas.drawText(if (level <= 0f) "-∞" else "%.0f".format(db), width.toFloat(), top + rowHeight - 2f * d, text)
        }
    }

    private fun segmentColor(index: Int): Int = when {
        index >= cells - 2 -> 0xFFFF4B3E.toInt()
        index >= cells - 5 -> UiKit.AMBER
        else -> 0xFF37C871.toInt()
    }
}
