package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
        val size = UiKit.dp(context, 104f)
        setMeasuredDimension(
            resolveSize(size, widthMeasureSpec),
            resolveSize(size + UiKit.dp(context, 4f), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        // A gradient with a radius of zero throws IllegalArgumentException, and the
        // layout does hand this view a tiny size while the sheet is being measured.
        if (width < 9 || height < 9) return
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.40f
        val norm = param.toNorm(value).coerceIn(0f, 1f)

        if (highlighted) {
            val glow = minOf(r * 1.9f, minOf(cx, cy) - 2f).coerceAtLeast(1f)
            body.shader = RadialGradient(
                cx, cy, glow,
                intArrayOf(alpha(accent, 80), alpha(accent, 12), alpha(accent, 0)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, glow, body)
            body.shader = null
        }

        body.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.45f, (r * 1.7f).coerceAtLeast(1f),
            intArrayOf(0xFFE6ECF2.toInt(), 0xFF9AA2AA.toInt(), 0xFF3C4249.toInt(), 0xFF14171B.toInt()),
            floatArrayOf(0f, 0.42f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, body)
        body.shader = null

        body.shader = RadialGradient(
            cx, cy - r * 0.3f, (r * 0.95f).coerceAtLeast(1f),
            intArrayOf(0xFF2A2E34.toInt(), 0xFF0E1114.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.76f, body)
        body.shader = null

        rect.set(cx - r - 6f, cy - r - 6f, cx + r + 6f, cy + r + 6f)
        arc.strokeWidth = 4f
        arc.color = 0xFF2A3037.toInt()
        arc.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(rect, 135f, 270f, false, arc)
        arc.color = accent
        canvas.drawArc(rect, 135f, 270f * norm, false, arc)

        val angle = Math.toRadians((135f + 270f * norm).toDouble())
        arc.strokeWidth = 3f
        arc.color = 0xFFFFFFFF.toInt()
        canvas.drawLine(
            cx + (cos(angle) * (r * 0.28f)).toFloat(),
            cy + (sin(angle) * (r * 0.28f)).toFloat(),
            cx + (cos(angle) * (r * 0.78f)).toFloat(),
            cy + (sin(angle) * (r * 0.78f)).toFloat(),
            arc,
        )

        text.color = 0xFFF2F6FA.toInt()
        text.textSize = r * 0.32f
        canvas.drawText(param.format(value), cx, cy + r * 0.14f, text)
    }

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

            // Everything but the footer lives in this body. The console is laid out in dp,
            // so a landscape phone is shorter than a console with the preset bank: the
            // body scrolls and RESET/DONE stay pinned.
            val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            // ---- hero header
            val hero = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badge = TextView(context).apply {
                text = module.short.take(2)
                setTextColor(android.graphics.Color.BLACK)
                textSize = 16f
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                gravity = Gravity.CENTER
                background = UiKit.rounded(module.accent, UiKit.dp(context, 12f).toFloat())
            }
            hero.addView(badge, LinearLayout.LayoutParams(UiKit.dp(context, 46f), UiKit.dp(context, 46f)))
            val titles = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiKit.dp(context, 14f), 0, 0, 0)
            }
            titles.addView(UiKit.text(context, module.title, 22f, UiKit.TEXT, bold = true))
            titles.addView(
                UiKit.text(
                    context,
                    "${module.params.size} POT · ${module.mixParams.size} MIX · " +
                        if (module.alwaysOn) "ALWAYS ON" else "STOMPABLE",
                    11f,
                    UiKit.MUTED,
                ),
            )
            hero.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            if (!module.alwaysOn) {
                val state = UiKit.text(
                    context,
                    if (preset.isOn(module.id)) "ON" else "BYPASS",
                    12f,
                    if (preset.isOn(module.id)) android.graphics.Color.BLACK else UiKit.MUTED,
                    bold = true,
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(UiKit.dp(context, 18f), UiKit.dp(context, 9f), UiKit.dp(context, 18f), UiKit.dp(context, 9f))
                    background = if (preset.isOn(module.id)) {
                        UiKit.rounded(module.accent, UiKit.dp(context, 18f).toFloat())
                    } else {
                        UiKit.rounded(0xFF2C343D.toInt(), UiKit.dp(context, 18f).toFloat(), UiKit.STROKE)
                    }
                    if (Modules.isAlwaysOn(module.id)) {
                        text = "ALWAYS ON"
                        setTextColor(android.graphics.Color.BLACK)
                        background = UiKit.rounded(module.accent, UiKit.dp(context, 18f).toFloat())
                    }
                    setOnClickListener {
                        if (Modules.isAlwaysOn(module.id)) {
                            Toast.makeText(context, "GATE selalu aktif untuk menghilangkan noise", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val next = !preset.isOn(module.id)
                        preset.setOn(module.id, next)
                        callback.onToggle(module.id, next)
                        if (!next) {
                            // Its pots disappear with the bypass, so there is nothing left
                            // to mix: the console closes instead of hanging over nothing.
                            onClose()
                            return@setOnClickListener
                        }
                        text = if (next) "ON" else "BYPASS"
                        setTextColor(if (next) android.graphics.Color.BLACK else UiKit.MUTED)
                        background = if (next) {
                            UiKit.rounded(module.accent, UiKit.dp(context, 18f).toFloat())
                        } else {
                            UiKit.rounded(0xFF2C343D.toInt(), UiKit.dp(context, 18f).toFloat(), UiKit.STROKE)
                        }
                    }
                }
                hero.addView(state)
            }
            body.addView(hero)

            // ---- cabinet impulse. An IR replaces the analog speaker curve, so it belongs
            // at the top of the console: the LOW/HIGH CUT knobs below it stay in front.
            if (module.id == "cab") {
                body.addView(irCard(context, ir.name, ir.on, callback, module.id))
            }

            // ---- type selector
            module.types?.let { types ->
                val chips = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiKit.dp(context, 14f), 0, 0)
                }
                val active = preset.type(module.id)
                types.forEachIndexed { index, name ->
                    val chip = TextView(context).apply {
                        text = name
                        textSize = 11f
                        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                        letterSpacing = 0.10f
                        gravity = Gravity.CENTER
                        setPadding(
                            UiKit.dp(context, 14f), UiKit.dp(context, 8f),
                            UiKit.dp(context, 14f), UiKit.dp(context, 8f),
                        )
                        val color = module.typeColors?.getOrNull(index) ?: module.accent
                        setTextColor(if (index == active) android.graphics.Color.BLACK else UiKit.MUTED)
                        background = if (index == active) {
                            UiKit.rounded(color, UiKit.dp(context, 16f).toFloat())
                        } else {
                            UiKit.rounded(0xFF151A20.toInt(), UiKit.dp(context, 16f).toFloat(), UiKit.STROKE)
                        }
                        setOnClickListener {
                            preset.setType(module.id, index)
                            callback.onType(module.id, index)
                            for (i in 0 until chips.childCount) {
                                val child = chips.getChildAt(i) as TextView
                                val c = module.typeColors?.getOrNull(i) ?: module.accent
                                child.setTextColor(if (i == index) android.graphics.Color.BLACK else UiKit.MUTED)
                                child.background = if (i == index) {
                                    UiKit.rounded(c, UiKit.dp(context, 16f).toFloat())
                                } else {
                                    UiKit.rounded(0xFF151A20.toInt(), UiKit.dp(context, 16f).toFloat(), UiKit.STROKE)
                                }
                            }
                        }
                    }
                    chips.addView(chip, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = UiKit.dp(context, 8f) })
                }
                // A narrow sheet cannot hold four mode chips side by side.
                body.addView(
                    android.widget.HorizontalScrollView(context).apply {
                        isHorizontalScrollBarEnabled = false
                        addView(chips)
                    },
                )
            }

            // ---- knob sections: the MIX group first, then the rest
            class Cell(val index: Int, val knob: KnobView, val slider: android.widget.SeekBar)
            val cells = ArrayList<Cell>()
            val cellWidth = UiKit.dp(context, 126f)
            fun availableWidth(): Int =
                (context.resources.displayMetrics.widthPixels * SHEET_WIDTH_SHARE).toInt() -
                    UiKit.dp(context, 60f)

            fun sectionHeader(title: String, count: Int, accent: Boolean): View =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiKit.dp(context, 16f), 0, UiKit.dp(context, 6f))
                    addView(
                        UiKit.text(context, title, 11f, if (accent) module.accent else UiKit.MUTED, bold = true)
                            .apply { letterSpacing = 0.16f },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                    )
                    addView(UiKit.text(context, "$count POT", 10f, UiKit.MUTED, bold = true))
                }

            fun knobCell(param: ParamDef, index: Int, highlighted: Boolean): View {
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(
                        UiKit.dp(context, 4f), UiKit.dp(context, 6f),
                        UiKit.dp(context, 4f), UiKit.dp(context, 8f),
                    )
                }
                val knob = KnobView(context, param, module.accent, highlighted = highlighted).apply {
                    value = preset.value(module.id, index)
                    onCommit = { callback.onParamCommit(module.id, index) }
                }
                cell.addView(knob, LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT))
                cell.addView(
                    UiKit.text(
                        context,
                        param.label,
                        11f,
                        if (highlighted) module.accent else UiKit.TEXT,
                        bold = highlighted,
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, UiKit.dp(context, 4f), 0, 0)
                    },
                    LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT),
                )
                // Precision alternative to the knob: same parameter, one-pixel steps.
                val slider = android.widget.SeekBar(context).apply {
                    max = KnobView.SLIDER_STEPS
                    progress = Math.round(param.toNorm(preset.value(module.id, index)) * KnobView.SLIDER_STEPS).toInt()
                    setPadding(0, 0, 0, 0)
                    setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                            if (!fromUser) return
                            val v = param.fromNorm(value.toFloat() / KnobView.SLIDER_STEPS)
                            knob.syncFromSlider(v)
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
                    slider.syncFromKnob(param, newValue)
                }
                cell.addView(
                    slider,
                    LinearLayout.LayoutParams(cellWidth - UiKit.dp(context, 12f), UiKit.dp(context, 26f)),
                )
                cells.add(Cell(index, knob, slider))
                return cell
            }

            fun addGroup(params: List<ParamDef>, mixGroup: Boolean) {
                if (params.isEmpty()) return
                body.addView(
                    sectionHeader(
                        if (mixGroup) "MIX / OUTPUT" else "PARAMETER",
                        params.size,
                        mixGroup,
                    ),
                )
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = if (mixGroup) {
                        UiKit.rounded(0xFF10161C.toInt(), UiKit.dp(context, 12f).toFloat(), module.accent)
                    } else {
                        UiKit.rounded(0xFF10161C.toInt(), UiKit.dp(context, 12f).toFloat(), UiKit.STROKE)
                    }
                    setPadding(
                        UiKit.dp(context, 8f), UiKit.dp(context, 2f),
                        UiKit.dp(context, 8f), UiKit.dp(context, 6f),
                    )
                }
                // The console is dp sized: a phone sheet holds fewer pots per row than a
                // tablet one, and a row wider than the sheet would be clipped.
                val perRow = (availableWidth() / cellWidth).coerceIn(1, params.size.coerceAtMost(8))
                params.chunked(perRow).forEach { rowParams ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER
                    }
                    rowParams.forEach { param ->
                        row.addView(
                            knobCell(param, module.indexOfParam(param), mixGroup),
                            LinearLayout.LayoutParams(cellWidth, ViewGroup.LayoutParams.WRAP_CONTENT),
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

            addGroup(module.mixParams, mixGroup = true)
            addGroup(module.otherParams, mixGroup = false)

            // ---- per-pedal preset bank: the console of this pedal alone
            val store = ModulePresetStore(context)

            fun applyStoredConsole(index: Int) {
                val saved = store.slot(module.id, index) ?: return
                cells.forEach { cell ->
                    val param = module.params[cell.index]
                    val value = preset.value(module.id, cell.index)
                    cell.knob.value = value
                    cell.slider.progress =
                        Math.round(param.toNorm(value) * KnobView.SLIDER_STEPS).toInt()
                    callback.onParam(module.id, cell.index, value)
                    callback.onParamCommit(module.id, cell.index)
                }
                if (module.types != null) callback.onType(module.id, saved.type)
            }

            val presetHeader = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(context, 16f), 0, UiKit.dp(context, 6f))
            }
            presetHeader.addView(
                UiKit.text(context, "PEDAL PRESET", 11f, module.accent, bold = true)
                    .apply { letterSpacing = 0.16f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            presetHeader.addView(
                UiKit.text(context, "KETUK MUAT · TAHAN SIMPAN", 10f, UiKit.MUTED, bold = true),
            )
            body.addView(presetHeader)

            val slotRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, UiKit.dp(context, 4f))
            }
            val slotButtons = ArrayList<Button>()
            fun paintSlot(index: Int) {
                val button = slotButtons[index]
                val used = store.slot(module.id, index) != null
                button.text = if (used) "${ModulePresetStore.SLOT_LABELS[index]} ●" else ModulePresetStore.SLOT_LABELS[index]
                button.setTextColor(if (used) Color.BLACK else UiKit.TEXT)
                button.background = if (used) {
                    UiKit.rounded(module.accent, UiKit.dp(context, 8f).toFloat())
                } else {
                    UiKit.rounded(0xFF2C343D.toInt(), UiKit.dp(context, 8f).toFloat(), UiKit.STROKE)
                }
            }
            for (index in 0 until ModulePresetStore.SLOTS) {
                val label = ModulePresetStore.SLOT_LABELS[index]
                val button = UiKit.button(context, label).apply {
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
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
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

            // ---- footer
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(context, 8f), 0, 0)
            }
            footer.addView(
                UiKit.text(context, "Drag · ketuk 2x = reset", 10f, UiKit.MUTED),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            footer.addView(UiKit.button(context, "RESET").apply {
                setOnClickListener {
                    cells.forEach { cell ->
                        val param = module.params[cell.index]
                        preset.setValue(module.id, cell.index, param.default)
                        cell.knob.value = param.default
                        cell.slider.progress = Math.round(param.toNorm(param.default) * KnobView.SLIDER_STEPS).toInt()
                        callback.onParam(module.id, cell.index, param.default)
                        callback.onParamCommit(module.id, cell.index)
                    }
                }
            })
            footer.addView(UiKit.button(context, "DONE", primary = true).apply {
                setOnClickListener { onClose() }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = UiKit.dp(context, 8f) })
            column.addView(footer)

            return UiKit.sheet(
                context,
                "CONSOLE · ${module.short}",
                column,
                widthFraction = SHEET_WIDTH_SHARE,
                heightFraction = sheetHeightFraction(context),
            ) { onClose() }
        }
    }
}
