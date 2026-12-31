package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.altomedia.altomagic.model.ModuleDef
import com.altomedia.altomagic.model.ModulePresetStore
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.ParamDef
import com.altomedia.altomagic.model.Preset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Large hardware-style knob used inside [ModuleSheet]. Drag vertically to change,
 * double-tap to return to the factory default.
 */
class KnobView @JvmOverloads constructor(
    context: Context,
    private val param: ParamDef,
    private val accent: Int,
    private val highlighted: Boolean = false,
) : View(context) {

    var value: Float = param.default
        set(newValue) {
            field = newValue.coerceIn(param.min, param.max)
            invalidate()
        }

    var onValueChange: ((Float) -> Unit)? = null
    var onCommit: (() -> Unit)? = null

    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private var startY = 0f
    private var startNorm = 0f
    private var lastTapAt = 0L
    private var dragging = false

    init {
        isClickable = true
        contentDescription = param.label
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = UiKit.dp(context, 148f)
        setMeasuredDimension(
            resolveSize(size, widthMeasureSpec),
            resolveSize(size, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        // A gradient with a radius of zero throws IllegalArgumentException, and the
        // layout does hand this view a tiny size while the sheet is being measured.
        if (width < 9 || height < 9) return
        val cx = width / 2f
        val cy = height / 2f
        // The ring needs room for its min/max labels under the travel.
        val r = minOf(width, height) * 0.30f
        val norm = param.toNorm(value).coerceIn(0f, 1f)
        val ringR = r * 1.30f

        if (highlighted) {
            val glow = minOf(r * 2.0f, minOf(cx, cy) - 2f).coerceAtLeast(1f)
            body.shader = RadialGradient(
                cx, cy, glow,
                intArrayOf(alpha(accent, 80), alpha(accent, 12), alpha(accent, 0)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, glow, body)
            body.shader = null
        }

        // ---- travel ring as in the reference: cyan up to the value, magenta for the rest
        rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        arc.shader = null
        arc.strokeCap = Paint.Cap.ROUND
        val split = 270f * norm
        for ((thick, a) in listOf(r * 0.38f to 60, r * 0.22f to 255)) {
            arc.strokeWidth = thick
            arc.color = alpha(ConsoleSkin.MAGENTA, a)
            canvas.drawArc(rect, 135f + split, 270f - split, false, arc)
            arc.color = alpha(ConsoleSkin.CYAN, a)
            canvas.drawArc(rect, 135f, split, false, arc)
        }
        arc.alpha = 255

        // ---- the knob itself: a turned aluminium dome in a dark collar
        body.color = 0xFF060A10.toInt()
        canvas.drawCircle(cx, cy, r * 1.06f, body)
        // brushed silver: the light sweeps round the face
        body.shader = android.graphics.SweepGradient(
            cx, cy,
            intArrayOf(
                0xFFE9EDF1.toInt(), 0xFF8D949C.toInt(), 0xFFF7F9FB.toInt(), 0xFF9AA1A9.toInt(),
                0xFFFFFFFF.toInt(), 0xFF8D949C.toInt(), 0xFFE9EDF1.toInt(),
            ),
            null,
        )
        body.alpha = 255
        canvas.drawCircle(cx, cy, r, body)
        body.shader = null
        // spun-metal turns, the detail that reads as machined
        body.style = Paint.Style.STROKE
        body.strokeWidth = 0.9f
        var ring = r * 0.24f
        while (ring < r * 0.94f) {
            body.color = if (ring / r < 0.6f) 0x18FFFFFF else 0x22000000
            canvas.drawCircle(cx, cy, ring, body)
            ring += 2.6f
        }
        body.style = Paint.Style.FILL
        // top specular and bottom seat
        body.shader = RadialGradient(
            cx, cy - r * 0.52f, (r * 0.75f).coerceAtLeast(1f),
            intArrayOf(0x8AFFFFFF.toInt(), 0x00FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )
        body.alpha = 255
        canvas.drawCircle(cx, cy, r, body)
        body.shader = null
        body.color = 0x33000000
        canvas.drawCircle(cx, cy + r * 0.34f, r * 0.86f, body)

        // ---- cyan pointer
        val angle = Math.toRadians((135f + 270f * norm).toDouble())
        arc.strokeWidth = r * 0.14f
        arc.strokeCap = Paint.Cap.ROUND
        arc.color = ConsoleSkin.CYAN
        canvas.drawLine(
            cx + (cos(angle) * (r * 0.24f)).toFloat(),
            cy + (sin(angle) * (r * 0.24f)).toFloat(),
            cx + (cos(angle) * (r * 0.86f)).toFloat(),
            cy + (sin(angle) * (r * 0.86f)).toFloat(),
            arc,
        )

        // ---- the two ends of the travel, printed where the arc starts and stops
        text.color = ConsoleSkin.TEXT
        text.textSize = r * 0.46f
        text.textAlign = Paint.Align.LEFT
        canvas.drawText(short(param.min), cx - ringR * 1.06f, cy + ringR * 1.06f, text)
        text.textAlign = Paint.Align.RIGHT
        canvas.drawText(short(param.max), cx + ringR * 1.06f, cy + ringR * 1.06f, text)
        text.textAlign = Paint.Align.CENTER
    }

    /** The travel ends are printed without decimals: 0.5 Q beside 12 Q would not fit. */
    private fun short(v: Float): String =
        if (abs(v) >= 100f || v == Math.round(v).toFloat()) Math.round(v).toString() else "%.1f".format(v)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val now = SystemClock.uptimeMillis()
                if (now - lastTapAt < 300) {
                    value = param.default
                    onValueChange?.invoke(value)
                    onCommit?.invoke()
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    lastTapAt = 0L
                    return true
                }
                lastTapAt = now
                startY = event.y
                startNorm = param.toNorm(value)
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val delta = (startY - event.y) / UiKit.dp(context, 190f).toFloat()
                if (abs(delta) > 0.002f) {
                    value = param.fromNorm((startNorm + delta).coerceIn(0f, 1f))
                    onValueChange?.invoke(value)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    onCommit?.invoke()
                    performClick()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Slider moved: redraw the knob without echoing the change back. */
    fun syncFromSlider(newValue: Float) {
        value = newValue
    }

    companion object {
        const val SLIDER_STEPS = 1000
    }

    private fun alpha(color: Int, a: Int): Int =
        (color and 0x00FFFFFF) or ((a.coerceIn(0, 255)) shl 24)
}

/** Knob moved by the finger: pull the slider along without firing its listener. */
private fun android.widget.SeekBar.syncFromKnob(param: ParamDef, value: Float) {
    val step = Math.round(param.toNorm(value) * KnobView.SLIDER_STEPS).toInt()
    if (step != progress) progress = step
}

/** What the cabinet card shows: the stored impulse's name and whether it is in use. */
data class IrState(val name: String? = null, val on: Boolean = false)

/**
 * Module console: opens from the small button in a plate header and exposes every
 * potentiometer of that module at full size, with MIX called out.
 */
class ModuleSheet(
    context: Context,
    private val module: ModuleDef,
    private val preset: Preset,
    private val callback: Callback,
    private val ir: IrState = IrState(),
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    interface Callback {
        fun onParam(moduleId: String, paramIndex: Int, value: Float)
        fun onParamCommit(moduleId: String, paramIndex: Int)
        fun onType(moduleId: String, typeIndex: Int)
        fun onToggle(moduleId: String, enabled: Boolean)

        /** Opens the file picker for a cabinet impulse (cabinet block only). */
        fun onLoadIr(moduleId: String) {}
        fun onClearIr(moduleId: String) {}
        fun onToggleIr(moduleId: String, on: Boolean) {}
    }

    init {
        setContentView(
            create(context, module, preset, callback, ir) { dismiss() },
        )
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    companion object {
        /** Kept in step with the widthFraction handed to UiKit.sheet. */
        private const val SHEET_WIDTH_SHARE = 0.86f

        /** A console wants this much height; on a short screen it takes what there is. */
        private const val CONSOLE_MAX_DP = 900f

        private fun sheetHeightFraction(context: Context): Float {
            val metrics = context.resources.displayMetrics
            val screenDp = metrics.heightPixels / metrics.density
            return minOf(0.96f, CONSOLE_MAX_DP / screenDp)
        }

        private fun irCard(
            context: Context,
            irName: String?,
            irOn: Boolean,
            callback: Callback,
            moduleId: String,
        ): View {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiKit.dp(context, 12f), UiKit.dp(context, 10f), UiKit.dp(context, 12f), UiKit.dp(context, 10f))
                background = UiKit.rounded(0xFF141C26.toInt(), UiKit.dp(context, 12f).toFloat(), UiKit.STROKE)
            }
            val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            head.addView(
                UiKit.text(context, "IR KABINET", 12f, UiKit.MUTED, bold = true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            head.addView(
                UiKit.text(
                    context,
                    when {
                        irName == null -> "BELUM ADA"
                        irOn -> "AKTIF"
                        else -> "MATI"
                    },
                    12f,
                    if (irName != null && irOn) 0xFF7CFFC4.toInt() else UiKit.MUTED,
                    bold = true,
                ),
            )
            card.addView(head)
            card.addView(
                UiKit.text(
                    context,
                    irName ?: "Muat berkas .wav hasil capture kabinet Anda sendiri.",
                    13f,
                    UiKit.TEXT,
                ),
            )
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(context, 8f), 0, 0)
            }
            row.addView(
                sheetButton(context, if (irName == null) "MUAT .WAV" else "GANTI .WAV") {
                    callback.onLoadIr(moduleId)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            if (irName != null) {
                row.addView(
                    sheetButton(context, if (irOn) "MATIKAN" else "NYALAKAN") {
                        callback.onToggleIr(moduleId, !irOn)
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = UiKit.dp(context, 8f)
                    },
                )
                row.addView(
                    sheetButton(context, "HAPUS") { callback.onClearIr(moduleId) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = UiKit.dp(context, 8f)
                    },
                )
            }
            card.addView(row)
            return card
        }

        private fun sheetButton(context: Context, label: String, onClick: () -> Unit): TextView =
            UiKit.text(context, label, 12f, UiKit.TEXT, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(UiKit.dp(context, 10f), UiKit.dp(context, 9f), UiKit.dp(context, 10f), UiKit.dp(context, 9f))
                background = UiKit.rounded(0xFF223040.toInt(), UiKit.dp(context, 10f).toFloat(), UiKit.STROKE)
                isClickable = true
                setOnClickListener { onClick() }
            }

        fun create(
            context: Context,
            module: ModuleDef,
            preset: Preset,
            callback: Callback,
            ir: IrState = IrState(),
            onClose: () -> Unit,
        ): View {
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            // Everything but the footer lives in this body: a landscape phone is shorter
            // than a ten-knob console plus its preset bank, so the grid scrolls and the
            // footer stays pinned.
            val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            // ---- header: code in machined metal, the pedal's own name in cyan, then the
            // three keys the reference prints: RESET, ON/OFF and CLOSE.
            val hero = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                // The header sits on its own raised bar, as in the reference.
                background = UiKit.rounded(
                    0xFF0A1C38.toInt(), UiKit.dp(context, 10f).toFloat(), 0xFF1E5AA8.toInt(), 2f,
                )
                setPadding(UiKit.dp(context, 18f), UiKit.dp(context, 5f), UiKit.dp(context, 8f), UiKit.dp(context, 5f))
            }
            // A phone sheet is ~340 dp wide, so the code and the name take one row and the
            // three keys take the next: the reference prints them on a single line, which
            // only a tablet can hold.
            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(
                MetalLabel(context).apply { label = module.short },
                LinearLayout.LayoutParams(UiKit.dp(context, 138f), UiKit.dp(context, 52f)),
            )
            titleRow.addView(
                View(context).apply { setBackgroundColor(ConsoleSkin.CYAN) },
                LinearLayout.LayoutParams(UiKit.dp(context, 3f), UiKit.dp(context, 46f)).apply {
                    marginStart = UiKit.dp(context, 10f)
                    marginEnd = UiKit.dp(context, 12f)
                },
            )
            titleRow.addView(
                UiKit.text(context, module.title, 28f, ConsoleSkin.CYAN, bold = true).apply {
                    letterSpacing = 0.02f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    typeface = Typeface.create("sans-serif-condensed", Typeface.ITALIC or Typeface.BOLD)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            hero.addView(titleRow)
            val keyRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, UiKit.dp(context, 6f), 0, 0)
            }

            val cells = ArrayList<KnobCell>()
            fun resetEverything() {
                cells.forEach { cell ->
                    val param = module.params[cell.index]
                    preset.setValue(module.id, cell.index, param.default)
                    cell.setValue(param.default)
                    callback.onParam(module.id, cell.index, param.default)
                    callback.onParamCommit(module.id, cell.index)
                }
            }

            keyRow.addView(
                GlossPill(context).apply {
                    text = "RESET"
                    icon = GlossPill.ICON_RESET
                    textSize = 18f
                    style = GlossPill.Style.NEUTRAL
                    setOnClickListener {
                        resetEverything()
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                },
                LinearLayout.LayoutParams(
                    UiKit.dp(context, 130f),
                    UiKit.dp(context, 52f),
                ).apply { marginEnd = UiKit.dp(context, 9f) },
            )

            keyRow.addView(
                GlossPill(context).apply {
                    style = if (preset.isOn(module.id)) GlossPill.Style.ON else GlossPill.Style.DANGER
                    text = if (preset.isOn(module.id)) "ON" else "OFF"
                    icon = GlossPill.ICON_POWER
                    textSize = 18f
                    if (Modules.isAlwaysOn(module.id)) {
                        text = "ON"
                        style = GlossPill.Style.ON
                    }
                    setOnClickListener {
                        if (Modules.isAlwaysOn(module.id)) {
                            Toast.makeText(context, "GATE selalu aktif untuk menghilangkan noise", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val next = !preset.isOn(module.id)
                        preset.setOn(module.id, next)
                        callback.onToggle(module.id, next)
                        text = if (next) "ON" else "OFF"
                        style = if (next) GlossPill.Style.ON else GlossPill.Style.DANGER
                        if (!next) {
                            // A bypassed pedal has no pots on the board, so the console
                            // closes instead of hanging over nothing.
                            onClose()
                        }
                    }
                },
                LinearLayout.LayoutParams(UiKit.dp(context, 115f), UiKit.dp(context, 52f)).apply {
                    marginEnd = UiKit.dp(context, 8f)
                },
            )
            keyRow.addView(
                GlossPill(context).apply {
                    text = ""
                    contentDescription = "✕"
                    icon = GlossPill.ICON_CLOSE
                    style = GlossPill.Style.DANGER
                    setOnClickListener { onClose() }
                },
                LinearLayout.LayoutParams(UiKit.dp(context, 52f), UiKit.dp(context, 52f)),
            )
            // One header line as in the reference, when the screen is wide enough for it.
            // The sheet is narrower than the screen (it is a fraction of it), so the test
            // is 800 dp: a 640 dp phone lands at ~500 px of sheet, where the three keys
            // next to the name overflowed by 11 px.
            val metrics = context.resources.displayMetrics
            if (metrics.widthPixels > 0) {
                titleRow.addView(
                    keyRow.apply { setPadding(0, 0, 0, 0) },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            } else {
                hero.addView(keyRow)
            }
            column.addView(hero)

            // ---- cabinet impulse. An IR replaces the analog speaker curve, so it belongs
            // at the top of the console: the LOW/HIGH CUT knobs below it stay in front.
            if (module.id == "cab") {
                body.addView(irCard(context, ir.name, ir.on, callback, module.id))
            }

            // ---- character selector: a lit cyan pill when active, dark navy with a neon
            // rim when not. The click writes the type into the preset and into the engine.
            module.types?.let { types ->
                val chips = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(UiKit.dp(context, 8f), UiKit.dp(context, 8f), UiKit.dp(context, 8f), UiKit.dp(context, 8f))
                }
                val active = preset.type(module.id)
                // Same order as the reference; the stored index of each character is unchanged.
                val order = if (module.id == "dist") listOf(1, 0, 3, 2) else types.indices.toList()
                order.forEachIndexed { slot, index ->
                    val name = types[index]
                    // The character key is cyan when it is in charge, whatever the pedal's
                    // own accent is: the reference lights the active key in cyan.
                    val chip = consoleChip(context, name, index == active, ConsoleSkin.CYAN)
                    chip.setOnClickListener {
                        preset.setType(module.id, index)
                        callback.onType(module.id, index)
                        for (i in 0 until chips.childCount) {
                            paintChip(chips.getChildAt(i) as TextView, order[i] == index, ConsoleSkin.CYAN)
                        }
                    }
                    chip.textSize = 18f
                    chips.addView(
                        chip,
                        LinearLayout.LayoutParams(0, UiKit.dp(context, 42f), 1f).apply {
                            if (slot < order.lastIndex) marginEnd = UiKit.dp(context, 13f)
                        },
                    )
                }
                body.addView(
                    chips,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }

            // ---- the mixer grid: one bevelled cell per parameter
            val cellWidth = UiKit.dp(context, 150f)
            fun availableWidth(): Int =
                (context.resources.displayMetrics.widthPixels * SHEET_WIDTH_SHARE).toInt() -
                    UiKit.dp(context, 76f)

            fun knobCell(param: ParamDef, index: Int, highlighted: Boolean): View {
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(
                        UiKit.dp(context, 4f), UiKit.dp(context, 8f),
                        UiKit.dp(context, 4f), UiKit.dp(context, 8f),
                    )
                    background = ConsoleCell(context, highlighted)
                }
                cell.addView(
                    UiKit.text(
                        context,
                        param.label,
                        14f,
                        if (highlighted) ConsoleSkin.CYAN else ConsoleSkin.TEXT,
                        bold = true,
                    ).apply {
                        gravity = Gravity.CENTER
                        letterSpacing = 0.04f
                        maxLines = 1
                        setPadding(0, UiKit.dp(context, 3f), 0, UiKit.dp(context, 3f))
                        background = UiKit.rounded(
                            0xFF0B1A33.toInt(), UiKit.dp(context, 8f).toFloat(), 0xFF2A5C9C.toInt(), 2f,
                        )
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
                val knob = KnobView(context, param, ConsoleSkin.CYAN, highlighted = highlighted).apply {
                    value = preset.value(module.id, index)
                    onCommit = { callback.onParamCommit(module.id, index) }
                }
                cell.addView(
                    knob,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
                // value window: the number the player reads
                val valueChip = UiKit.text(context, param.format(knob.value), 16f, ConsoleSkin.TEXT, bold = true).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                    setPadding(
                        UiKit.dp(context, 10f), UiKit.dp(context, 4f),
                        UiKit.dp(context, 10f), UiKit.dp(context, 4f),
                    )
                    background = UiKit.rounded(
                        0xFF04101F.toInt(), UiKit.dp(context, 10f).toFloat(), ConsoleSkin.CYAN, 3f,
                    )
                }
                cell.addView(
                    valueChip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = UiKit.dp(context, 2f)
                        marginStart = UiKit.dp(context, 20f)
                        marginEnd = UiKit.dp(context, 20f)
                    },
                )
                // Precision track under the chip: same parameter, 1000 steps.
                val slider = android.widget.SeekBar(context).apply {
                    // The reference shows knobs only; the knob itself takes the drag.
                    visibility = View.GONE
                    max = KnobView.SLIDER_STEPS
                    progress = Math.round(param.toNorm(preset.value(module.id, index)) * KnobView.SLIDER_STEPS).toInt()
                    setPadding(0, 0, 0, 0)
                    setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                            if (!fromUser) return
                            val v = param.fromNorm(value.toFloat() / KnobView.SLIDER_STEPS)
                            knob.syncFromSlider(v)
                            valueChip.text = param.format(v)
                            preset.setValue(module.id, index, v)
                            callback.onParam(module.id, index, v)
                        }

                        override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                        override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {
                            callback.onParamCommit(module.id, index)
                        }
                    })
                }
                knob.onValueChange = { newValue ->
                    preset.setValue(module.id, index, newValue)
                    callback.onParam(module.id, index, newValue)
                    valueChip.text = param.format(newValue)
                    slider.syncFromKnob(param, newValue)
                }
                cell.addView(
                    slider,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(context, 32f)),
                )
                cells.add(KnobCell(index, knob, slider, valueChip, param))
                return cell
            }

            fun addGroup(params: List<ParamDef>) {
                if (params.isEmpty()) return
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        UiKit.dp(context, 6f), UiKit.dp(context, 4f),
                        UiKit.dp(context, 6f), UiKit.dp(context, 6f),
                    )
                }
                // The console is dp sized: a phone sheet holds fewer pots per row than a
                // tablet one. The cells then share the row (weight 1) instead of keeping a
                // fixed width, so a row can never be wider than the card that holds it -
                // the sheet is sized from the room the window gives it, which is not the
                // same number as displayMetrics.
                // Two rows as in the reference: 10 knobs make 5 columns, fewer make fewer.
                val perRow = ((params.size + 1) / 2).coerceIn(3, 6)
                params.chunked(perRow).forEach { rowParams ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.START
                    }
                    rowParams.forEach { param ->
                        row.addView(
                            knobCell(param, module.indexOfParam(param), param.id in module.mixIds),
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginEnd = UiKit.dp(context, 6f)
                                bottomMargin = UiKit.dp(context, 6f)
                            },
                        )
                    }
                    // A half-filled row keeps its cells the same width as a full one.
                    repeat(perRow - rowParams.size) {
                        row.addView(
                            View(context),
                            LinearLayout.LayoutParams(0, 1, 1f).apply {
                                marginEnd = UiKit.dp(context, 6f)
                            },
                        )
                    }
                    card.addView(row)
                }
                body.addView(
                    card,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }

            // The grid runs in the pedal's own order and the MIX / OUTPUT pots close it,
            // so the first cell is the pedal's main control, the way the reference prints it.
            // Every pot the pedal owns, in the spec's order, in one grid: the reference
            // draws one cell per knob and no separate mix row.
            addGroup(module.ordered)

            // ---- per-pedal preset bank: the console of this pedal alone
            val store = ModulePresetStore(context)

            fun applyStoredConsole(index: Int) {
                val saved = store.slot(module.id, index) ?: return
                cells.forEach { cell ->
                    val value = preset.value(module.id, cell.index)
                    cell.setValue(value)
                    callback.onParam(module.id, cell.index, value)
                    callback.onParamCommit(module.id, cell.index)
                }
                if (module.types != null) callback.onType(module.id, saved.type)
            }

            val slotRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(context, 6f), 0, 0)
            }
            val slotButtons = ArrayList<GlossPill>()
            fun paintSlot(index: Int) {
                val button = slotButtons[index]
                val used = store.slot(module.id, index) != null
                button.text = if (used) "${ModulePresetStore.SLOT_LABELS[index]} ●" else ModulePresetStore.SLOT_LABELS[index]
                button.style = if (used) GlossPill.Style.PRIMARY else GlossPill.Style.NEUTRAL
            }
            for (index in 0 until ModulePresetStore.SLOTS) {
                val label = ModulePresetStore.SLOT_LABELS[index]
                val button = GlossPill(context).apply {
                    text = label
                    style = GlossPill.Style.NEUTRAL
                    setOnClickListener {
                        if (!store.load(module.id, index, preset)) {
                            Toast.makeText(context, "SLOT $label KOSONG", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        applyStoredConsole(index)
                        Toast.makeText(context, "SLOT $label DIMUAT", Toast.LENGTH_SHORT).show()
                    }
                    setOnLongClickListener {
                        if (store.save(module.id, index, preset) != null) paintSlot(index)
                        Toast.makeText(context, "SLOT $label TERSIMPAN", Toast.LENGTH_SHORT).show()
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        true
                    }
                }
                slotButtons.add(button)
                paintSlot(index)
                slotRow.addView(
                    button,
                    LinearLayout.LayoutParams(0, UiKit.dp(context, 38f), 1f).apply {
                        marginEnd = UiKit.dp(context, 8f)
                    },
                )
            }
            body.addView(
                slotRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )

            // The body takes whatever height the header and footer leave.
            column.addView(
                body,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )

            // The artwork has no footer: the X in the header is the close key, and the
            // grid gets every pixel the sheet has.
            return UiKit.sheet(
                context,
                "CONSOLE · ${module.short}",
                FitBox(context, column, designDp = 820f),
                widthFraction = SHEET_WIDTH_SHARE,
                heightFraction = sheetHeightFraction(context),
                console = true,
            ) { onClose() }
        }
    }
}

/** One potentiometer of the console grid: the knob, its track and the value window. */
private class KnobCell(
    val index: Int,
    private val knob: KnobView,
    private val slider: android.widget.SeekBar,
    private val chip: TextView,
    private val param: ParamDef,
) {
    fun setValue(value: Float) {
        knob.value = value
        chip.text = param.format(value)
        slider.progress = Math.round(param.toNorm(value) * KnobView.SLIDER_STEPS).toInt()
    }
}
