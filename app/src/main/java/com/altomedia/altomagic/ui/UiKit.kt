package com.altomedia.altomagic.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.altomedia.altomagic.R

/** Small helpers that give the native dialogs the same industrial dark styling. */
object UiKit {

    const val BG = 0xFF171C22.toInt()
    const val CARD = 0xFF222932.toInt()
    const val STROKE = 0xFF3B444F.toInt()
    const val TEXT = 0xFFF0F5FA.toInt()
    const val MUTED = 0xFFB4C0CC.toInt()
    const val AMBER = 0xFFFF7B00.toInt()
    const val CYAN = 0xFF00E5FF.toInt()

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    fun rounded(color: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Float = 1f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeColor != null) setStroke(strokeWidth.toInt().coerceAtLeast(1), strokeColor)
        }

    fun text(context: Context, value: String, size: Float, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            setTextColor(color)
            textSize = size
            if (bold) setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD))
            includeFontPadding = false
        }

    /** Section header that sits above a card, like the SETING page of the mockup. */
    fun section(context: Context, value: String): TextView =
        text(context, value.uppercase(), 12f, AMBER, bold = true).apply {
            letterSpacing = 0.14f
            setPadding(dp(context, 4f), dp(context, 10f), 0, dp(context, 8f))
        }

    /**
     * Title + live value on one line, slider underneath. The callback fires while the
     * thumb moves so the engine follows the finger.
     */
    fun slider(
        context: Context,
        title: String,
        value: String,
        min: Float,
        max: Float,
        initial: Float,
        steps: Int = 0,
        hint: String? = null,
        onChange: (Float) -> Unit,
    ): LinearLayout {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(text(context, title.uppercase(), 14f, TEXT, bold = true).apply { letterSpacing = 0.06f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val valueView = text(context, value, 14f, AMBER, bold = true)
        head.addView(valueView)
        column.addView(head)
        val bar = android.widget.SeekBar(context, null, android.R.attr.seekBarStyle).apply {
            this.max = if (steps > 0) steps else 100
            progress = if (steps > 0) {
                (((initial - min) / (max - min)) * steps).toInt().coerceIn(0, steps)
            } else {
                (((initial - min) / (max - min)) * 100f).toInt().coerceIn(0, 100)
            }
            setPadding(0, dp(context, 4f), 0, 0)
            progressTintList = android.content.res.ColorStateList.valueOf(AMBER)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF39414B.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(AMBER)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seek: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    val fraction = if (steps > 0) progress.toFloat() / steps else progress / 100f
                    val current = min + (max - min) * fraction
                    valueView.text = formatValue(current)
                    onChange(current)
                }
                override fun onStartTrackingTouch(seek: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(seek: android.widget.SeekBar?) = Unit
            })
        }
        column.addView(bar)
        if (hint != null) {
            column.addView(
                text(context, hint, 11f, MUTED).apply { setPadding(0, dp(context, 2f), 0, dp(context, 2f)) },
            )
        }
        return column
    }

    /** Pill row: one option highlighted, the rest muted. */
    fun segmented(
        context: Context,
        title: String?,
        options: List<String>,
        selected: Int,
        onSelect: (Int) -> Unit,
    ): LinearLayout {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (title != null) {
            column.addView(label(context, title).apply { setPadding(0, dp(context, 2f), 0, dp(context, 6f)) })
        }
        val track = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(0xFF2C343D.toInt(), dp(context, 22f).toFloat(), STROKE)
            setPadding(dp(context, 4f), dp(context, 4f), dp(context, 4f), dp(context, 4f))
        }
        val buttons = ArrayList<TextView>()
        options.forEachIndexed { index, option ->
            val cell = text(context, option, 12f, if (index == selected) TEXT else MUTED, bold = true).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.06f
                setPadding(0, dp(context, 8f), 0, dp(context, 8f))
                background = if (index == selected) {
                    rounded(AMBER, dp(context, 18f).toFloat())
                } else {
                    null
                }
                setOnClickListener {
                    buttons.forEachIndexed { i, view ->
                        view.background = if (i == index) rounded(AMBER, dp(context, 18f).toFloat()) else null
                        view.setTextColor(if (i == index) Color.BLACK else MUTED)
                    }
                    onSelect(index)
                }
                if (index == selected) setTextColor(Color.BLACK)
            }
            buttons += cell
            track.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        column.addView(track)
        return column
    }

    fun label(context: Context, value: String): TextView =
        text(context, value.uppercase(), 11f, MUTED, bold = true).apply { letterSpacing = 0.16f }

    fun card(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dp(context, 10f).toFloat(), STROKE)
            setPadding(dp(context, 16f), dp(context, 14f), dp(context, 16f), dp(context, 14f))
        }

    fun button(context: Context, label: String, primary: Boolean = false): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(if (primary) Color.BLACK else TEXT)
            textSize = 12f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.12f
            background = if (primary) {
                rounded(AMBER, dp(context, 8f).toFloat())
            } else {
                rounded(0xFF2C343D.toInt(), dp(context, 8f).toFloat(), STROKE)
            }
            minHeight = dp(context, 40f)
            setPadding(dp(context, 18f), dp(context, 8f), dp(context, 18f), dp(context, 8f))
        }

    fun toggleRow(context: Context, title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 10f), 0, dp(context, 10f))
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(text(context, title, 14f))
        if (hint != null) column.addView(text(context, hint, 11f, MUTED).apply { setPadding(0, dp(context, 2f), 0, 0) })
        row.addView(column)
        val switch = Switch(context).apply {
            isChecked = checked
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(AMBER, 0xFF6B7480.toInt()),
            )
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x66FF7B00, 0xFF39414B.toInt()),
            )
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(switch)
        return row
    }

    fun row(
        context: Context,
        title: String,
        subtitle: String? = null,
        value: String? = null,
        onClick: (() -> Unit)? = null,
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 11f), 0, dp(context, 11f))
            if (onClick != null) setOnClickListener { onClick() }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(text(context, title, 14f))
        if (subtitle != null) {
            column.addView(text(context, subtitle, 11f, MUTED).apply { setPadding(0, dp(context, 2f), 0, 0) })
        }
        row.addView(column)
        if (value != null) row.addView(text(context, value, 12f, MUTED, bold = true))
        if (onClick != null) {
            row.addView(text(context, "›", 20f, MUTED).apply { setPadding(dp(context, 10f), 0, 0, 0) })
        }
        return row
    }

    private fun formatValue(value: Float): String =
        if (kotlin.math.abs(value - Math.round(value).toFloat()) < 0.05f) {
            Math.round(value).toString()
        } else {
            "%.1f".format(value)
        }

    fun sheet(
        context: Context,
        title: String,
        content: View,
        widthFraction: Float = 0.88f,
        wrapHeight: Boolean = false,
        heightFraction: Float = 0.9f,
        console: Boolean = false,
        onClose: () -> Unit,
    ): View {
        val root = SheetRoot(context, widthFraction, heightFraction, wrapHeight).apply {
            setBackgroundColor(0xD9050709.toInt())
            setPadding(dp(context, 24f), dp(context, 18f), dp(context, 24f), dp(context, 18f))
        }
        // Every popup wears the display's frame: one chamfered plate with the neon rail.
        // The console variant prints its own header, so it hides the sheet's.
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ConsoleFrameDrawable()
            setPadding(dp(context, 26f), dp(context, 20f), dp(context, 26f), dp(context, 18f))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (console) visibility = View.GONE
        }
        header.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.altomagic_logo)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(context, 34f), dp(context, 34f)).apply {
                    marginEnd = dp(context, 12f)
                }
            },
        )
        header.addView(
            text(context, title.uppercase(), 18f, ConsoleSkin.CYAN, bold = true).apply {
                letterSpacing = 0.12f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        header.addView(
            text(context, "✕", 22f, ConsoleSkin.RED, bold = true).apply {
                setPadding(dp(context, 16f), dp(context, 2f), dp(context, 6f), dp(context, 2f))
                setOnClickListener { onClose() }
            },
        )
        sheet.addView(header)
        if (wrapHeight) {
            sheet.addView(
                content,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(context, 12f)
                },
            )
        } else {
            sheet.addView(
                content,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    topMargin = dp(context, 14f)
                },
            )
        }
        root.addView(sheet, FrameLayout.LayoutParams(0, 0).apply { gravity = Gravity.CENTER })
        return root
    }

    /**
     * Full screen container for a sheet. It sizes the sheet from the room it is actually
     * measured with, not from displayMetrics: in landscape a cutout or the navigation bar
     * can leave the window narrower than the display, and a sheet sized from the display
     * is then clipped left and right.
     */
    class SheetRoot(
        context: Context,
        private val widthFraction: Float,
        private val heightFraction: Float,
        private val wrapHeight: Boolean,
    ) : FrameLayout(context) {

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val sheet = getChildAt(0)
            if (sheet != null) {
                val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                val height = MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom
                var targetWidth = (width * widthFraction).toInt()
                var targetHeight = if (wrapHeight) {
                    ViewGroup.LayoutParams.WRAP_CONTENT
                } else {
                    (height * heightFraction).toInt()
                }
                // A designed console: the neon frame hugs the content, with no empty margins.
                val panel = sheet as? ViewGroup
                val design = panel?.let { p ->
                    (0 until p.childCount).firstNotNullOfOrNull { p.getChildAt(it) as? FitBox }?.designSize()
                }
                if (design != null && design.second > 0 && width > 0 && height > 0) {
                    // The console may use almost the whole screen.
                    val margin = (4 * resources.displayMetrics.density).toInt()
                    setPadding(margin, margin, margin, margin)
                    val fullW = MeasureSpec.getSize(widthMeasureSpec) - 2 * margin
                    val fullH = MeasureSpec.getSize(heightMeasureSpec) - 2 * margin
                    val box = (0 until panel.childCount).map { panel.getChildAt(it) }.first { it is FitBox }
                    val edgeX = panel.paddingLeft + panel.paddingRight
                    val edgeY = panel.paddingTop + panel.paddingBottom +
                        (box.layoutParams as MarginLayoutParams).topMargin
                    val scale = minOf(
                        (fullW - edgeX) / design.first.toFloat(),
                        (fullH - edgeY) / design.second.toFloat(),
                        2.5f,
                    )
                    targetWidth = kotlin.math.ceil(design.first * scale).toInt() + edgeX
                    targetHeight = kotlin.math.ceil(design.second * scale).toInt() + edgeY
                }
                val params = sheet.layoutParams
                if (width > 0 && height > 0 && (params.width != targetWidth || params.height != targetHeight)) {
                    params.width = targetWidth
                    params.height = targetHeight
                    sheet.layoutParams = params
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    /**
     * Scroll view that hugs its content but never grows past [capPx], so a sheet that
     * wraps its height can still pin its buttons on screen when the body is long. The
     * cap is writable: a sheet measures its fixed rows after layout and gives the body
     * whatever room is left.
     */
    class CappedScroll(context: Context) : ScrollView(context) {
        var capPx: Int = 0

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (capPx <= 0) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                return
            }
            val size = MeasureSpec.getSize(heightMeasureSpec)
            val cap = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                capPx
            } else {
                minOf(capPx, size)
            }
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
        }
    }

    fun scroll(context: Context, child: View, maxHeightPx: Int = 0): CappedScroll =
        CappedScroll(context).apply {
            capPx = maxHeightPx
            isFillViewport = true
            addView(child)
        }
}
