package com.altomedia.altomagic.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.altomedia.altomagic.R

/**
 * The one brand image used everywhere: the launcher artwork
 * (drawable-nodpi/altomagic_logo.png, generated from the master by tools/make_icons.py).
 * Nothing in the app redraws the mark by hand, so panel, splash and popups always match
 * the icon the user sees on the home screen.
 */
object Logo {

    @Volatile
    private var cached: Bitmap? = null

    fun bitmap(context: Context): Bitmap? {
        cached?.let { return it }
        val loaded = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.altomagic_logo)
        }.getOrNull()
        cached = loaded
        return loaded
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }

    /** Draws the artwork centred in [box], keeping its aspect ratio. */
    fun draw(canvas: Canvas, context: Context, box: RectF): Boolean {
        val art = bitmap(context) ?: return false
        val side = minOf(box.width(), box.height())
        val left = box.left + (box.width() - side) / 2f
        val top = box.top + (box.height() - side) / 2f
        canvas.drawBitmap(art, null, RectF(left, top, left + side, top + side), paint)
        return true
    }
}
