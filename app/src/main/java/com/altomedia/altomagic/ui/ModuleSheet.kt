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
        val size = UiKit.dp(context, 112f)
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
        val r = minOf(width, height) * 0.34f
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

        // ---- travel ring: a dark socket, then a cyan -> magenta light pipe
        rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        arc.strokeCap = Paint.Cap.ROUND
        arc.strokeWidth = 6f
        arc.shader = null
        arc.color = 0xFF101B28.toInt()
        canvas.drawArc(rect, 135f, 270f, false, arc)
        arc.shader = LinearGradient(
            cx - ringR, cy + ringR, cx + ringR, cy - ringR,
            intArrayOf(ConsoleSkin.CYAN, 0xFF3FA9FF.toInt(), ConsoleSkin.VIOLET, ConsoleSkin.MAGENTA),
            null,
            Shader.TileMode.CLAMP,
        )
        arc.alpha = 255
        canvas.drawArc(rect, 135f, 270f * norm, false, arc)
        arc.shader = null
        arc.alpha = 92
        arc.color = 0xFFFFFFFF.toInt()
        arc.strokeWidth = 1.4f
        canvas.drawArc(rect, 135f, 270f * norm, false, arc)
        arc.alpha = 255

        // ---- the knob itself: a turned aluminium dome in a dark collar
        body.color = 0xFF060A10.toInt()
        canvas.drawCircle(cx, cy, r * 1.06f, body)
        body.shader = RadialGradient(
            cx - r * 0.34f, cy - r * 0.42f, (r * 1.65f).coerceAtLeast(1f),
            intArrayOf(0xFFFBFDFF.toInt(), 0xFFC8D2DC.toInt(), 0xFF7C8894.toInt(), 0xFF2B323A.toInt()),
            floatArrayOf(0f, 0.36f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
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
        arc.strokeWidth = 3.4f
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
        text.color = ConsoleSkin.MUTED
        text.textSize = r * 0.27f
        text.textAlign = Paint.Align.LEFT
        canvas.drawText(short(param.min), cx - ringR * 0.98f, cy + ringR * 0.86f, text)
        text.textAlign = Paint.Align.RIGHT
        canvas.drawText(short(param.max), cx + ringR * 0.98f, cy + ringR * 0.86f, text)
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
        private const val SHEET_WIDTH_SHARE = 0.62f

        /** A console wants this much height; on a short screen it takes what there is. */
        private const val CONSOLE_MAX_DP = 720f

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
                setPadding(0, UiKit.dp(context, 2f), 0, UiKit.dp(context, 8f))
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
                LinearLayout.LayoutParams(UiKit.dp(context, 104f), UiKit.dp(context, 40f)),
            )
            titleRow.addView(
                View(context).apply { setBackgroundColor(ConsoleSkin.CYAN) },
                LinearLayout.LayoutParams(UiKit.dp(context, 2f), UiKit.dp(context, 30f)).apply {
                    marginStart = UiKit.dp(context, 10f)
                    marginEnd = UiKit.dp(context, 12f)
                },
            )
            titleRow.addView(
                UiKit.text(context, module.title, 17f, ConsoleSkin.CYAN, bold = true).apply {
                    letterSpacing = 0.08f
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
                    style = GlossPill.Style.NEUTRAL
                    setOnClickListener {
                        resetEverything()
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    UiKit.dp(context, 38f),
                ).apply { marginEnd = UiKit.dp(context, 8f) },
            )

            keyRow.addView(
                GlossPill(context).apply {
                    style = if (preset.isOn(module.id)) GlossPill.Style.ON else GlossPill.Style.DANGER
                    text = if (preset.isOn(module.id)) "ON" else "OFF"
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
                LinearLayout.LayoutParams(UiKit.dp(context, 74f), UiKit.dp(context, 38f)).apply {
                    marginEnd = UiKit.dp(context, 8f)
                },
            )
            keyRow.addView(
                GlossPill(context).apply {
                    text = "✕"
                    textSize = 16f
                    style = GlossPill.Style.DANGER
                    setOnClickListener { onClose() }
                },
                LinearLayout.LayoutParams(UiKit.dp(context, 46f), UiKit.dp(context, 38f)),
            )
            // One header line as in the reference, when the screen is wide enough for it.
            // The sheet is narrower than the screen (it is a fraction of it), so the test
            // is 800 dp: a 640 dp phone lands at ~500 px of sheet, where the three keys
            // next to the name overflowed by 11 px.
            val metrics = context.resources.displayMetrics
            if (metrics.widthPixels / metrics.density >= 800f) {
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
                    setPadding(0, 0, 0, UiKit.dp(context, 10f))
                }
                val active = preset.type(module.id)
                types.forEachIndexed { index, name ->
                    // The character key is cyan when it is in charge, whatever the pedal's
                    // own accent is: the reference lights the active key in cyan.
                    val chip = consoleChip(context, name, index == active, ConsoleSkin.CYAN)
                    chip.setOnClickListener {
                        preset.setType(module.id, index)
                        callback.onType(module.id, index)
                        for (i in 0 until chips.childCount) {
                            paintChip(chips.getChildAt(i) as TextView, i == index, ConsoleSkin.CYAN)
                        }
                    }
                    chips.addView(
                        chip,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply { marginEnd = UiKit.dp(context, 8f) },
                    )
                }
                body.addView(
                    android.widget.HorizontalScrollView(context).apply {
                        isHorizontalScrollBarEnabled = false
                        addView(chips)
                    },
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
                        11f,
                        if (highlighted) ConsoleSkin.CYAN else ConsoleSkin.TEXT,
                        bold = true,
                    ).apply {
                        gravity = Gravity.CENTER
                        letterSpacing = 0.08f
                        maxLines = 1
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
                val valueChip = UiKit.text(context, param.format(knob.value), 13f, ConsoleSkin.TEXT, bold = true).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                    setPadding(
                        UiKit.dp(context, 10f), UiKit.dp(context, 4f),
                        UiKit.dp(context, 10f), UiKit.dp(context, 4f),
                    )
                    background = ConsoleValueChip(context)
                }
                cell.addView(
                    valueChip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = UiKit.dp(context, 2f) },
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
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(context, 22f)),
                )
                cells.add(KnobCell(index, knob, slider, valueChip, param))
                return cell
            }

            fun addGroup(params: List<ParamDef>, mixGroup: Boolean) {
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
                val perRow = (availableWidth() / cellWidth).coerceIn(1, params.size.coerceAtMost(5))
                params.chunked(perRow).forEach { rowParams ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.START
                    }
                    rowParams.forEach { param ->
                        row.addView(
                            knobCell(param, module.indexOfParam(param), mixGroup),
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginEnd = UiKit.dp(context, 6f)
                                bottomMargin = UiKit.dp(context, 6f)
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
            addGroup(module.otherParams, mixGroup = false)
            addGroup(module.mixParams, mixGroup = true)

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
                UiKit.scroll(context, body),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )

            // ---- footer: the hint, then the close key
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(context, 8f), 0, 0)
            }
            footer.addView(
                UiKit.text(context, "Drag · ketuk 2x = reset", 10f, ConsoleSkin.MUTED),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            footer.addView(
                GlossPill(context).apply {
                    text = "CLOSE"
                    style = GlossPill.Style.PRIMARY
                    setOnClickListener { onClose() }
                },
                LinearLayout.LayoutParams(UiKit.dp(context, 120f), UiKit.dp(context, 40f)),
            )
            column.addView(footer)

            return UiKit.sheet(
                context,
                "CONSOLE · ${module.short}",
                column,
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
