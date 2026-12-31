package com.altomedia.altomagic.ui

import android.content.Context
import android.view.View
import android.widget.FrameLayout

/**
 * Shrinks the whole console until it fits, so every pot is on screen without scrolling.
 * Android maps touches through the scale, so the knobs drag as before.
 */
internal class FitBox(
    context: Context,
    private val body: View,
    /** When set, lay out at this width and scale up or down, keeping the reference proportions. */
    private val designDp: Float = 0f,
) : FrameLayout(context) {

    init {
        addView(body)
    }

    /** Size of a designed body before scaling, or null when this box only shrinks. */
    fun designSize(): Pair<Int, Int>? {
        if (designDp <= 0f) return null
        val width = (designDp * resources.displayMetrics.density).toInt()
        body.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return width to body.measuredHeight
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        fun fit(width: Int) = body.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), free)
        if (designDp > 0f) {
            fit((designDp * resources.displayMetrics.density).toInt())
            setMeasuredDimension(w, if (h > 0) h else body.measuredHeight)
            return
        }
        fit(w)
        // Too tall: lay it out wider first, so the shrunk result still fills the popup.
        if (h > 0 && body.measuredHeight > h) fit((w * minOf(1.6f, body.measuredHeight / h.toFloat())).toInt())
        setMeasuredDimension(w, if (h > 0) h else body.measuredHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val bw = body.measuredWidth
        val bh = body.measuredHeight
        body.layout(0, 0, bw, bh)
        if (bw == 0 || bh == 0) return
        val scale = minOf(if (designDp > 0f) 2.5f else 1f, (r - l) / bw.toFloat(), (b - t) / bh.toFloat())
        body.pivotX = 0f
        body.pivotY = 0f
        body.scaleX = scale
        body.scaleY = scale
        body.translationX = ((r - l) - bw * scale) / 2f
        body.translationY = maxOf(0f, ((b - t) - bh * scale) / 2f)
    }
}
