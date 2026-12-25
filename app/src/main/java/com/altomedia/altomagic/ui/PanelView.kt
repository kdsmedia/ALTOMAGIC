package com.altomedia.altomagic.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.model.FootDef
import com.altomedia.altomagic.model.FootKind
import com.altomedia.altomagic.model.ModuleDef
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * The hardware panel drawn on a single canvas in a fixed 1920x1080 design space.
 * The chassis is cached in a bitmap; knobs, LEDs, LCD and meters repaint on a tick.
 */
class PanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onParam(moduleIndex: Int, paramIndex: Int, value: Float)
        fun onParamCommit(moduleIndex: Int, paramIndex: Int)
        fun onFoot(foot: FootDef)

        /** Footswitch held past [FOOT_HOLD_MS] on a pedal that is on: open its mixer. */
        fun onFootHold(foot: FootDef)
        fun onNav(action: String)
        fun onType(moduleId: String, typeIndex: Int)
        fun onLcdTap()
        fun onSettings(moduleId: String)
    }

    var listener: Listener? = null

    var preset: Preset = Preset.blank()
        set(value) {
            field = value
            invalidate()
        }

    var bank: Int = 1
        set(value) {
            field = value
            invalidate()
        }

    var slot: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var lcdPage: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    /** Which of the 20 pedals the knob deck is showing. */
    var pedalIndex: Int = 0
        set(value) {
            val next = value.coerceIn(0, Modules.PEDALS.size - 1)
            if (next == field) return
            field = next
            if (width > 0) {
                buildGeometry()
                renderStatic()
            }
            invalidate()
        }

    /** The selected pedal's console plus the pinned global block. */
    val deckModules: List<ModuleDef> get() = Modules.deck(pedalIndex)

    /** True while a stored preset drives the chain; false in manual mode. */
    var presetActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // The ON/OFF key under the display is painted in the cached layer, so it has
            // to be drawn again or it keeps the colour it had at startup.
            if (width > 0) renderStatic()
            invalidate()
        }

    var powered: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            // The POWER key lives in the cached layer, so it has to be drawn again.
            if (width > 0) renderStatic()
            invalidate()
        }

    var activeScene: Int = -1
    var ctrlOn: BooleanArray = BooleanArray(4)

    var bankNames: List<String> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private class KnobHit(
        val deckIndex: Int,
        val moduleIndex: Int,
        val paramIndex: Int,
        val cx: Float,
        val cy: Float,
        val r: Float,
    )

    private class FootHit(val foot: FootDef, val cx: Float, val cy: Float, val rect: RectF)
    private class NavHit(val action: String, val rect: RectF)
    private class LegendHit(val moduleId: String, val index: Int, val rect: RectF)

    private val knobs = ArrayList<KnobHit>()

    /** Deck index used by knobs that belong to the gate strip instead of a deck plate. */
    private val GATE_DECK = -1
    private val feet = ArrayList<FootHit>()
    private val navs = ArrayList<NavHit>()
    private val legends = ArrayList<LegendHit>()
    private val panels = ArrayList<RectF>()
    private val lcdRect = RectF()
    private val meterRect = RectF()
    private val gateRect = RectF()
    private val volRect = RectF()
    private val volReadRect = RectF()
    private var ctrlCx = 0f
    private var ctrlCy = 0f

    private var scale = 1f
    /** Design-space width for the current screen: 1920 on 16:9, wider on tall phones. */
    private var designW = DESIGN_W
    private var offX = 0f
    private var offY = 0f
    private var staticLayer: Bitmap? = null
    private var noiseShader: Shader? = null

    private var dragKnob: KnobHit? = null
    private var dragStartY = 0f
    private var dragStartNorm = 0f
    private var dragMoved = false
    private var bubbleText: String? = null
    private var bubbleUntil = 0L
    private var bubbleKnob: KnobHit? = null
    private var pressedFoot: FootHit? = null
    private var pressedNav: NavHit? = null
    /** Holding a preset arrow scrolls the library instead of needing 594 taps. */
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatAction: String? = null
    private var repeatFired = false
    private val repeatTick = object : Runnable {
        override fun run() {
            val action = repeatAction ?: return
            repeatFired = true
            listener?.onNav(action)
            repeatHandler.postDelayed(this, REPEAT_MS)
        }
    }
    private var pressedLegend: LegendHit? = null
    private var footHoldFired = false
    private var footDownAt = 0L
    private val holdHandler = Handler(Looper.getMainLooper())
    private val footHoldTick = object : Runnable {
        override fun run() {
            val foot = pressedFoot ?: return
            if (foot.foot.kind != FootKind.FX) return
            footHoldFired = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            listener?.onFootHold(foot.foot)
        }
    }
    private var lastTapKnob: KnobHit? = null
    private var lastTapAt = 0L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.labelType }
    private val rect = RectF()
    private val path = Path()

    private val animator = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 33)
        }
    }

    init {
        isClickable = true
        buildNoise()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(animator)
    }

    private fun startRepeat(action: String?) {
        stopRepeat()
        if (action != "presetPrev" && action != "presetNext" &&
            action != "volUp" && action != "volDown"
        ) {
            return
        }
        repeatAction = action
        repeatHandler.postDelayed(repeatTick, REPEAT_DELAY_MS)
    }

    /** Cancels the repeat and reports whether it had already stepped. */
    private fun stopRepeat(): Boolean {
        repeatHandler.removeCallbacks(repeatTick)
        val fired = repeatFired
        repeatAction = null
        repeatFired = false
        return fired
    }

    override fun onDetachedFromWindow() {
        stopRepeat()
        holdHandler.removeCallbacks(footHoldTick)
        removeCallbacks(animator)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val byWidth = w / DESIGN_W
        val byHeight = h / DESIGN_H
        scale = min(byWidth, byHeight)
        // Wider than 16:9 (20:9 phones): keep the height and widen the design space
        // instead of leaving bars on both sides.
        designW = if (byHeight <= byWidth) w / scale else DESIGN_W
        offX = (w - designW * scale) / 2f
        offY = (h - DESIGN_H * scale) / 2f
        buildGeometry()
        renderStatic()
    }

    // ---------------------------------------------------------------- geometry

    private fun buildGeometry() {
        knobs.clear()
        feet.clear()
        navs.clear()
        legends.clear()
        panels.clear()

        // The display owns the centre of the panel: menu stacks sit on both sides and
        // the preset transport runs directly under it.
        val cx = designW / 2f
        lcdRect.set(cx - LCD_W / 2f, 44f, cx + LCD_W / 2f, 306f)
        val transportTop = lcdRect.bottom + 12f
        val tW = LCD_W / 3f
        // Two arrows and OFF: they walk every preset in the library, bank after bank.
        listOf("presetPrev", "presetOff", "presetNext").forEachIndexed { i, action ->
            val left = lcdRect.left + tW * i
            navs.add(NavHit(action, RectF(left + 3f, transportTop, left + tW - 3f, transportTop + 46f)))
        }

        // TUNER and TEMPO sit first on each side, right against the display.
        listOf("tuner", "menu", "edit", "save").forEachIndexed { i, action ->
            val top = lcdRect.top + i * (MENU_H + MENU_GAP)
            navs.add(NavHit(action, RectF(lcdRect.left - MENU_GAP - MENU_W, top, lcdRect.left - MENU_GAP, top + MENU_H)))
        }
        listOf("tap", "pageDown", "pageUp", "pedals").forEachIndexed { i, action ->
            val top = lcdRect.top + i * (MENU_H + MENU_GAP)
            navs.add(NavHit(action, RectF(lcdRect.right + MENU_GAP, top, lcdRect.right + MENU_GAP + MENU_W, top + MENU_H)))
        }
        // POWER closes the left column, level with the volume row on the right: the gate
        // moved out of this corner, so the key sits where the column ends.
        navs.add(NavHit("exit", RectF(20f, 262f, 240f, 314f)))

        meterRect.set(designW - 346f, 158f, designW - 100f, 186f)
        ctrlCx = designW - 54f
        ctrlCy = 176f

        // Gate potentiometers live in the right cluster, right of the meter and beside
        // the volume keys: the gate never leaves the chain, so its three controls belong
        // next to the output stage, not in a deck page.
        gateRect.set(designW - 346f, 226f, designW - 156f, 342f)
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val gateIndex = Modules.indexOf(gate.id)
        // Attack, hold and depth stay in the module console behind the chevron; the
        // strip keeps the three knobs a player reaches for mid-song.
        navs.add(
            NavHit(
                "settings:${gate.id}",
                RectF(gateRect.right - 30f, gateRect.top + 8f, gateRect.right - 10f, gateRect.top + 30f),
            ),
        )
        val gateKnobs = gate.primaryParams
        val gateStep = (gateRect.width() - 12f) / gateKnobs.size
        gateKnobs.forEachIndexed { pi, _ ->
            knobs.add(
                KnobHit(
                    GATE_DECK,
                    gateIndex,
                    pi,
                    gateRect.left + 6f + gateStep * (pi + 0.5f),
                    gateRect.top + 46f,
                    18f,
                ),
            )
        }

        // App volume: one row of three - up, readout, down - beside the gate block.
        volRect.set(designW - 148f, 254f, designW - 24f, 314f)
        val volCell = volRect.width() / 3f
        volReadRect.set(volRect.left + volCell + 3f, volRect.top + 8f, volRect.right - volCell - 3f, volRect.bottom - 8f)
        navs.add(
            NavHit("volUp", RectF(volRect.left + 4f, volRect.top + 6f, volRect.left + volCell - 3f, volRect.bottom - 6f)),
        )
        navs.add(
            NavHit("volDown", RectF(volRect.right - volCell + 3f, volRect.top + 6f, volRect.right - 4f, volRect.bottom - 6f)),
        )

        val rowTop = 380f
        val rowBottom = 600f
        val gap = 6f
        val deck = deckModules
        val totalWeight = deck.sumOf { it.weight.toDouble() }.toFloat()
        val usable = designW - 32f - gap * (deck.size - 1)
        var x = 16f
        deck.forEachIndexed { di, module ->
            val w = usable * (module.weight / totalWeight)
            val panelRect = RectF(x, rowTop, x + w, rowBottom)
            panels.add(panelRect)

            // Settings button lives in the plate header, right aligned.
            navs.add(NavHit("settings:${module.id}", RectF(panelRect.right - 30f, rowTop + 12f, panelRect.right - 10f, rowTop + 32f)))

            val cols = module.cols
            val rows = ceil(module.primaryParams.size / cols.toFloat()).toInt()
            val bodyTop = rowTop + 44f
            val bodyBottom = rowBottom - 52f
            val cellW = w / cols
            val cellH = (bodyBottom - bodyTop) / rows
            module.primaryParams.forEachIndexed { pi, param ->
                val c = pi % cols
                val r = pi / cols
                val cx = panelRect.left + cellW * (c + 0.5f)
                val cy = bodyTop + cellH * (r + 0.5f) - 2f
                val radius = min(min(cellW * 0.27f, cellH * 0.28f), 26f)
                knobs.add(KnobHit(di, Modules.indexOf(module.id), module.params.indexOf(param), cx, cy, radius))
            }
            module.types?.forEachIndexed { ti, _ ->
                val ly = rowBottom - 34f + ti * 10.5f
                legends.add(
                    LegendHit(module.id, ti, RectF(panelRect.left + 12f, ly - 9f, panelRect.right - 10f, ly + 1f))
                )
            }
            x += w + gap
        }

        // Deck pager strip between the plates and the footswitch rows.
        navs.add(NavHit("deckPrev", RectF(designW - 400f, 608f, designW - 260f, 636f)))
        navs.add(NavHit("deckNext", RectF(designW - 250f, 608f, designW - 110f, 636f)))

        val deckTop = 644f
        val rowH = (DESIGN_H - deckTop - 10f) / 2f
        listOf(Modules.pedalFoot(0), Modules.pedalFoot(1)).forEachIndexed { row, list ->
            val top = deckTop + 6f + row * rowH
            val cellW = (designW - 24f) / list.size
            val contentTop = top + (rowH - 196f) / 2f
            list.forEachIndexed { i, foot ->
                val left = 12f + cellW * i
                val cx = left + cellW * 0.5f
                val cy = contentTop + 101f
                feet.add(
                    FootHit(
                        foot,
                        cx,
                        cy,
                        RectF(left + 3f, contentTop, left + cellW - 3f, contentTop + 196f),
                    )
                )
            }
        }
    }

    /** Moves the knob deck to another pedal. Selection is visual only. */
    fun stepPedal(delta: Int) {
        val n = Modules.PEDALS.size
        pedalIndex = ((pedalIndex + delta) % n + n) % n
        buildGeometry()
        renderStatic()
        invalidate()
    }

    /** Shows [moduleId]'s console on the deck, if it is one of the 20 pedals. */
    fun selectPedal(moduleId: String) {
        if (Modules.PEDALS.none { it.id == moduleId }) return
        pedalIndex = Modules.pedalIndex(moduleId)
        buildGeometry()
        renderStatic()
        invalidate()
    }

    private fun buildNoise() {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        val random = java.util.Random(7)
        for (y in 0 until size) {
            paint.color = Color.argb(6 + random.nextInt(8), 255, 255, 255)
            canvas.drawLine(0f, y.toFloat(), size.toFloat(), y.toFloat(), paint)
        }
        for (i in 0 until 2200) {
            paint.color = Color.argb(4 + random.nextInt(10), 255, 255, 255)
            canvas.drawPoint(random.nextInt(size).toFloat(), random.nextInt(size).toFloat(), paint)
        }
        noiseShader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // ------------------------------------------------------------- static layer

    private fun renderStatic() {
        val bitmap = Bitmap.createBitmap(designW.toInt(), DESIGN_H.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        drawChassis(c)
        drawRail(c)
        drawStatusStatic(c)
        drawLcdFrame(c)
        drawNavStatic(c)
        drawBrand(c)
        drawMeterFrame(c)
        drawGateStripStatic(c)
        drawVolumeStatic(c)
        drawPanelsStatic(c)
        drawDeckPager(c)
        drawFootStatic(c)
        staticLayer = bitmap
    }

    private fun drawChassis(c: Canvas) {
        fill.shader = LinearGradient(
            0f, 0f, 0f, DESIGN_H,
            intArrayOf(Palette.CHASSIS_HI, Palette.CHASSIS, 0xFF141A21.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, designW, DESIGN_H, fill)
        noiseShader?.let {
            fill.shader = it
            c.drawRect(0f, 0f, designW, DESIGN_H, fill)
        }
        fill.shader = null

        fill.shader = LinearGradient(
            0f, 44f, 0f, 352f,
            intArrayOf(0xFF20262E.toInt(), 0xFF181E25.toInt(), 0xFF1E242C.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 44f, designW, 352f, fill)
        fill.shader = null
        stroke.color = 0xFF3A424C.toInt()
        stroke.strokeWidth = 1.2f
        c.drawLine(0f, 44f, designW, 44f, stroke)
        c.drawLine(0f, 352f, designW, 352f, stroke)

        stroke.color = Palette.AMBER
        stroke.strokeWidth = 1.6f
        stroke.alpha = 200
        c.drawLine(14f, 162f, 330f, 162f, stroke)
        stroke.alpha = 255

        fill.shader = LinearGradient(
            0f, 352f, 0f, DESIGN_H,
            intArrayOf(0xFF20262E.toInt(), 0xFF2C343E.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 352f, designW, DESIGN_H, fill)
        fill.shader = null

        for ((sx, sy) in listOf(18f to 18f, designW - 18f to 18f, 18f to 1062f, designW - 18f to 1062f)) {
            fill.color = 0xFF2E353E.toInt()
            c.drawCircle(sx, sy, 6f, fill)
            stroke.color = 0xFF454E59.toInt()
            stroke.strokeWidth = 1.2f
            c.drawCircle(sx, sy, 6f, stroke)
            stroke.color = 0xFF535D68.toInt()
            c.drawLine(sx - 4f, sy, sx + 4f, sy, stroke)
        }
    }

    private fun drawRail(c: Canvas) {
        fill.color = 0xFF212830.toInt()
        c.drawRect(0f, 0f, designW, 44f, fill)
        stroke.color = 0xFF1E2227.toInt()
        stroke.strokeWidth = 1f
        c.drawLine(0f, 44f, designW, 44f, stroke)

        drawText(c, "INPUT · TRRS 3.5 mm", 16f, 27f, 10f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)
        fill.color = if (AudioEngine.hasInput) Palette.GREEN else Palette.AMBER
        c.drawCircle(196f, 23f, 4.5f, fill)
        drawText(c, if (AudioEngine.hasInput) "MIC IN" else "DEMO MODE", 208f, 27f, 10f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)

        drawText(
            c,
            "ALTOMAGIC  ·  CYBER-INDUSTRIAL AUDIO PLATFORM  ·  OTA READY",
            designW / 2f,
            27f,
            10f,
            Palette.LABEL_DIM,
            Paint.Align.CENTER,
            spacing = 0.16f,
        )
        drawText(c, "USB OTG", designW - 182f, 27f, 10f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)
        drawText(c, "DC 9V", designW - 102f, 27f, 10f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)
        drawText(
            c,
            "v${com.altomedia.altomagic.BuildConfig.VERSION_NAME}",
            designW - 44f,
            27f,
            10f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.10f,
        )
    }

    private fun drawStatusStatic(c: Canvas) {
        val labels = listOf("SIGNAL", "PEAK", "CLIP", "BYPASS")
        labels.forEachIndexed { i, label ->
            val cx = 26f + i * 76f
            stroke.color = 0xFF414B56.toInt()
            stroke.strokeWidth = 1f
            c.drawCircle(cx, 66f, 7f, stroke)
            drawText(c, label, cx + 12f, 70f, 9f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.12f)
        }
        val rows = listOf(
            "DSP CORE" to "WDF · 4× OS",
            "ENGINE" to "OBOE · NDK",
            "LATENCY" to "",
            "RATE / BUF" to "",
        )
        rows.forEachIndexed { i, row ->
            val y = 96f + i * 17f
            drawText(c, row.first, 20f, y, 9f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.12f)
            if (row.second.isNotEmpty()) {
                drawText(c, row.second, 320f, y, 9f, Palette.LABEL, Paint.Align.RIGHT, mono = true)
            }
        }
    }

    private fun drawLcdFrame(c: Canvas) {
        rect.set(lcdRect)
        fill.shader = RadialGradient(
            rect.centerX(), rect.centerY(), 340f,
            intArrayOf(Palette.withAlpha(Palette.CYAN, 34), Palette.withAlpha(Palette.CYAN, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(RectF(rect.left - 18f, rect.top - 18f, rect.right + 18f, rect.bottom + 18f), 16f, 16f, fill)
        fill.shader = null
        fill.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(0xFF0A2430.toInt(), 0xFF051821.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(rect, 8f, 8f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(Palette.CYAN, 40)
        stroke.strokeWidth = 5f
        c.drawRoundRect(rect, 9f, 9f, stroke)
        stroke.color = 0xFF0E5A72.toInt()
        stroke.strokeWidth = 1.6f
        c.drawRoundRect(rect, 8f, 8f, stroke)
        fill.color = Palette.withAlpha(Palette.CYAN, 9)
        var y = rect.top + 6f
        while (y < rect.bottom - 4f) {
            c.drawRect(rect.left + 4f, y, rect.right - 4f, y + 1f, fill)
            y += 4f
        }
    }

    private fun drawNavStatic(c: Canvas) {
        navs.filter { it.action in NAV_ACTIONS }.forEach { nav ->
            when (nav.action) {
                "exit" -> drawPower(c, nav.rect)
                "presetPrev" -> drawTransport(c, nav.rect, "◀")
                "presetOff" -> drawTransport(
                    c,
                    nav.rect,
                    if (presetActive) "ON" else "OFF",
                    accent = if (presetActive) 0xFF39E06A.toInt() else 0xFFE04B4B.toInt(),
                )
                "presetNext" -> drawTransport(c, nav.rect, "▶")
                "tuner" -> drawButton(c, nav.rect, "TUNER", accent = Palette.CYAN)
                "volUp" -> drawVolumeKey(c, nav.rect, up = true)
                "volDown" -> drawVolumeKey(c, nav.rect, up = false)
                "tap" -> drawButton(c, nav.rect, "TEMPO", accent = Palette.AMBER)
                else -> drawButton(c, nav.rect, navLabel(nav.action))
            }
        }
    }

    /**
     * The app volume sits beside the gate as one row: a key up, a readout, a key down.
     * It replaces the old ENCODER dial, which did the same job with a drag.
     */
    private fun drawVolumeStatic(c: Canvas) {
        val r = volRect
        fill.shader = null
        fill.color = 0x66000000
        c.drawRoundRect(RectF(r.left + 3f, r.top + 6f, r.right + 3f, r.bottom + 6f), 8f, 8f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(Palette.PANEL_HI, Palette.PANEL, 0xFF13161A.toInt()),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 7f, 7f, fill)
        fill.shader = null
        stroke.color = 0xFF000000.toInt()
        stroke.strokeWidth = 1f
        c.drawRoundRect(r, 7f, 7f, stroke)

        fill.color = 0xFF0A2430.toInt()
        c.drawRoundRect(volReadRect, 4f, 4f, fill)
        stroke.color = Palette.withAlpha(Palette.CYAN, 70)
        stroke.strokeWidth = 1f
        c.drawRoundRect(volReadRect, 4f, 4f, stroke)

        drawText(c, "VOLUME", r.centerX(), r.top - 9f, 9f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.14f)
    }

    /** The percentage between the two volume keys. */
    private fun drawVolumeDynamic(c: Canvas) {
        drawText(
            c,
            "%.0f%%".format(preset.value("global", 1)),
            volReadRect.centerX(),
            volReadRect.centerY() + 5f,
            12f,
            Palette.CYAN,
            Paint.Align.CENTER,
            mono = true,
        )
    }

    /** A raised key carrying one volume triangle. */
    private fun drawVolumeKey(c: Canvas, r: RectF, up: Boolean) {
        drawButton(c, r, "")
        val cx = r.centerX()
        val cy = r.centerY()
        val s = 8f
        path.reset()
        if (up) {
            path.moveTo(cx, cy - s)
            path.lineTo(cx + s, cy + s)
            path.lineTo(cx - s, cy + s)
        } else {
            path.moveTo(cx, cy + s)
            path.lineTo(cx + s, cy - s)
            path.lineTo(cx - s, cy - s)
        }
        path.close()
        fill.shader = null
        fill.color = Palette.CYAN
        c.drawPath(path, fill)
    }

    /**
     * POWER: a raised, domed key. Green with a soft halo when the chain is running,
     * red when it is not, so the state reads from across a stage.
     */
    private fun drawPower(c: Canvas, r: RectF) {
        val on = powered
        val tint = if (on) 0xFF39E06A.toInt() else 0xFFE04B4B.toInt()
        val cx = r.centerX()
        val cy = r.centerY()
        val radius = r.height() * 0.40f

        fill.color = 0x66000000
        c.drawRoundRect(RectF(r.left + 1f, r.top + 4f, r.right + 1f, r.bottom + 4f), 7f, 7f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF3B434D.toInt(), 0xFF232A32.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 7f, 7f, fill)
        fill.shader = null

        if (on) {
            fill.shader = RadialGradient(
                cx, cy, radius * 2.1f,
                intArrayOf(Palette.withAlpha(tint, 120), Palette.withAlpha(tint, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, radius * 2.1f, fill)
            fill.shader = null
        }

        // The dome: light from the top left, shadow at the bottom right.
        fill.shader = RadialGradient(
            cx - radius * 0.35f, cy - radius * 0.40f, radius * 1.7f,
            intArrayOf(
                Palette.withAlpha(tint, if (on) 255 else 190),
                Palette.withAlpha(tint, if (on) 210 else 120),
                0xFF1A1E23.toInt(),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, radius, fill)
        fill.shader = null
        stroke.color = 0xCC000000.toInt()
        stroke.strokeWidth = 2f
        c.drawCircle(cx, cy, radius, stroke)
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 60)
        stroke.strokeWidth = 1.2f
        c.drawCircle(cx, cy - radius * 0.08f, radius * 0.82f, stroke)

        drawText(
            c,
            if (on) "POWER ON" else "POWER OFF",
            cx + radius + 16f,
            cy + 5f,
            12f,
            if (on) 0xFF7CFFA8.toInt() else 0xFFFF8A8A.toInt(),
            Paint.Align.LEFT,
            spacing = 0.10f,
        )
    }

    /** Big preset transport key: the three buttons under the LCD. */
    private fun drawTransport(c: Canvas, r: RectF, label: String, accent: Int? = null) {
        fill.color = 0x55000000
        c.drawRoundRect(RectF(r.left + 1f, r.top + 3f, r.right + 1f, r.bottom + 3f), 6f, 6f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            if (accent != null) {
                intArrayOf(Palette.withAlpha(accent, 90), 0xFF232A32.toInt())
            } else {
                intArrayOf(0xFF3C444E.toInt(), 0xFF232A32.toInt())
            },
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 6f, 6f, fill)
        fill.shader = null
        stroke.color = accent?.let { Palette.withAlpha(it, 220) } ?: Palette.withAlpha(Palette.CYAN, 130)
        stroke.strokeWidth = if (accent != null) 2.2f else 1.4f
        c.drawRoundRect(r, 6f, 6f, stroke)
        drawText(
            c,
            label,
            r.centerX(),
            r.centerY() + 8f,
            22f,
            accent ?: Palette.LABEL,
            Paint.Align.CENTER,
            spacing = 0.10f,
        )
    }

    private fun navLabel(action: String): String = when (action) {
        "menu" -> "MENU"
        "edit" -> "EDIT"
        "exit" -> "POWER"
        "tuner" -> "TUNER"
        "tap" -> "TEMPO"
        "pedals" -> "PEDAL"
        "pageDown" -> "◀  PAGE"
        "pageUp" -> "PAGE  ▶"
        "save" -> "SAVE"
        else -> action.uppercase()
    }

    private fun drawButton(c: Canvas, r: RectF, label: String, accent: Int? = null) {
        fill.color = 0x55000000
        c.drawRoundRect(RectF(r.left + 1f, r.top + 3f, r.right + 1f, r.bottom + 3f), 5f, 5f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF3B434D.toInt(), 0xFF2B323B.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 5f, 5f, fill)
        fill.shader = null
        stroke.color = accent?.let { Palette.withAlpha(it, 170) } ?: 0xFF454F5A.toInt()
        stroke.strokeWidth = if (accent != null) 1.4f else 1f
        c.drawRoundRect(r, 5f, 5f, stroke)
        if (accent != null) {
            fill.color = accent
            c.drawCircle(r.left + 12f, r.centerY(), 3.2f, fill)
        }
        drawText(
            c,
            label,
            if (accent != null) r.centerX() + 6f else r.centerX(),
            r.centerY() + 4f,
            12f,
            accent ?: Palette.LABEL,
            Paint.Align.CENTER,
            spacing = 0.16f,
        )
    }

    private fun drawBrand(c: Canvas) {
        // The launcher artwork sits beside the wordmark so the panel wears the same
        // logo as the icon on the home screen.
        rect.set(meterRect.left, 18f, meterRect.left + 84f, 102f)
        if (!Logo.draw(c, context, rect)) {
            fill.color = 0xFF222A32.toInt()
            c.drawRoundRect(rect, 12f, 12f, fill)
        }
        drawText(c, "ALTOMAGIC", designW - 24f, 70f, 42f, 0xFFF4F8FC.toInt(), Paint.Align.RIGHT, spacing = 0.12f)
        drawText(
            c,
            "MULTI-FX PROCESSOR · GUITAR ENGINE",
            designW - 24f,
            94f,
            9f,
            Palette.LABEL,
            Paint.Align.RIGHT,
            spacing = 0.18f,
        )
        drawText(c, "IN / OUT LEVEL", meterRect.left, 146f, 9f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.14f)
        drawText(c, "CTRLS", ctrlCx, ctrlCy + 42f, 9f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.14f)
    }

    private fun drawMeterFrame(c: Canvas) {
        fill.color = 0xFF1B2128.toInt()
        rect.set(meterRect)
        c.drawRoundRect(rect, 4f, 4f, fill)
        stroke.color = 0xFF414B56.toInt()
        stroke.strokeWidth = 1f
        c.drawRoundRect(rect, 4f, 4f, stroke)
        val labels = listOf("-60", "-40", "-30", "-20", "-12", "-6", "0")
        labels.forEachIndexed { i, label ->
            val x = meterRect.left + 4f + (meterRect.width() - 8f) * (i / (labels.size - 1f))
            drawText(c, label, x, meterRect.bottom + 15f, 8f, Palette.LABEL_DIM, Paint.Align.CENTER, mono = true)
        }
        fill.color = 0xFF1E252D.toInt()
        c.drawCircle(ctrlCx, ctrlCy, 36f, fill)
        stroke.color = 0xFF414B56.toInt()
        stroke.strokeWidth = 1.2f
        c.drawCircle(ctrlCx, ctrlCy, 36f, stroke)
    }

    private fun drawPanelsStatic(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            val r = panels[di]
            fill.shader = null
            fill.color = 0x66000000
            c.drawRoundRect(RectF(r.left + 3f, r.top + 6f, r.right + 3f, r.bottom + 6f), 8f, 8f, fill)
            fill.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom,
                intArrayOf(Palette.PANEL_HI, Palette.PANEL, 0xFF13161A.toInt()),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(r, 7f, 7f, fill)
            fill.shader = null
            stroke.color = 0xFF000000.toInt()
            stroke.strokeWidth = 1f
            c.drawRoundRect(r, 7f, 7f, stroke)

            val plate = RectF(r.left + 10f, r.top + 8f, r.right - 10f, r.top + 34f)
            fill.shader = LinearGradient(
                plate.left, plate.top, plate.left, plate.bottom,
                intArrayOf(Palette.PLATE_TOP, Palette.PLATE_BOTTOM),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(plate, 4f, 4f, fill)
            fill.shader = null
            fill.color = module.accent
            c.drawCircle(plate.left + 10f, plate.centerY(), 3f, fill)
            drawText(
                c,
                module.title,
                (plate.left + 16f + plate.right - 26f) / 2f,
                plate.centerY() + 4.5f,
                10.5f,
                Palette.PLATE_TEXT,
                Paint.Align.CENTER,
                spacing = 0.06f,
            )

            drawSettingsButton(c, r, module)
            drawText(
                c,
                "${module.primaryParams.size}/${module.params.size}",
                r.right - 10f,
                r.bottom - 8f,
                7f,
                Palette.LABEL_DIM,
                Paint.Align.RIGHT,
                spacing = 0.08f,
            )

            stroke.color = 0xFF3A424C.toInt()
            stroke.strokeWidth = 1f
            c.drawLine(r.left + 12f, r.bottom - 48f, r.right - 12f, r.bottom - 48f, stroke)
        }
    }

    private fun drawKnobTicks(c: Canvas, knob: KnobHit) {
        val tickCount = 11
        for (i in 0 until tickCount) {
            val a = Math.toRadians((-135f + 270f * i / (tickCount - 1f)).toDouble())
            val r1 = knob.r + 6f
            val r2 = knob.r + 10f
            stroke.color = if (i == 0 || i == tickCount - 1) Palette.LABEL_DIM else 0xFF3A4048.toInt()
            stroke.strokeWidth = 1f
            c.drawLine(
                knob.cx + (cos(a) * r1).toFloat(),
                knob.cy + (sin(a) * r1).toFloat(),
                knob.cx + (cos(a) * r2).toFloat(),
                knob.cy + (sin(a) * r2).toFloat(),
                stroke,
            )
        }
    }

    private fun drawDeckPager(c: Canvas) {
        val y = 622f
        drawText(
            c,
            "PEDAL ${pedalIndex + 1}/${Modules.PEDALS.size}",
            24f,
            y,
            10f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.16f,
        )
        drawText(
            c,
            deckModules.joinToString("  ·  ") { it.short },
            232f,
            y,
            9f,
            Palette.LABEL_DIM,
            Paint.Align.LEFT,
            spacing = 0.08f,
        )
        navs.filter { it.action.startsWith("deck") }.forEach { hit ->
            drawButton(
                c,
                hit.rect,
                if (hit.action == "deckPrev") "◀  PREV" else "NEXT  ▶",
            )
        }
    }

    private fun drawFootStatic(c: Canvas) {
        feet.forEach { foot ->
            val r = foot.rect
            val scribble = RectF(r.left + 6f, r.top + 2f, r.right - 6f, r.top + 46f)
            fill.color = 0xFF1E252D.toInt()
            c.drawRoundRect(scribble, 3f, 3f, fill)
            stroke.color = 0xFF3F4853.toInt()
            stroke.strokeWidth = 1f
            c.drawRoundRect(scribble, 3f, 3f, stroke)

            fill.color = 0x77000000
            c.drawOval(RectF(foot.cx - 42f, foot.cy + 30f, foot.cx + 42f, foot.cy + 56f), fill)
            fill.shader = RadialGradient(
                foot.cx - 10f, foot.cy - 14f, 52f,
                intArrayOf(0xFFE4E9EF.toInt(), 0xFFA8B0B8.toInt(), 0xFF4A5058.toInt(), 0xFF1B1E22.toInt()),
                floatArrayOf(0f, 0.42f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(foot.cx, foot.cy, 46f, fill)
            fill.shader = null
            stroke.color = 0xFF0A0B0D.toInt()
            stroke.strokeWidth = 2f
            c.drawCircle(foot.cx, foot.cy, 46f, stroke)
            fill.shader = RadialGradient(
                foot.cx, foot.cy - 8f, 26f,
                intArrayOf(0xFF3A4046.toInt(), 0xFF1A1D21.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(foot.cx, foot.cy - 1f, 29f, fill)
            fill.shader = null

            if (foot.foot.kind == FootKind.FX ||
                foot.foot.kind == FootKind.PRESET_PREV ||
                foot.foot.kind == FootKind.PRESET_OFF ||
                foot.foot.kind == FootKind.PRESET_NEXT
            ) {
                drawText(
                    c,
                    captionFor(foot.foot),
                    foot.cx,
                    foot.cy + 70f,
                    9.5f,
                    Palette.LABEL,
                    Paint.Align.CENTER,
                    spacing = 0.10f,
                )
            }
        }

        if (feet.size > 1) {
            val a = feet[0]
            val b = feet[1]
            stroke.color = 0xFF3A4048.toInt()
            stroke.strokeWidth = 1.5f
            c.drawLine(a.cx, a.cy - 40f, b.cx, b.cy - 40f, stroke)
        }
    }

    private fun captionFor(foot: FootDef): String = when (foot.kind) {
        FootKind.BANK_DOWN -> "BANK DOWN"
        FootKind.BANK_UP -> "BANK UP"
        FootKind.TUNER -> "TUNER"
        FootKind.TAP -> "TAP TEMPO"
        FootKind.SCENE -> "SCENE ${foot.index + 1}"
        FootKind.CTRL -> "CTRL ${foot.index + 1}"
        FootKind.FX -> Modules.byId(foot.moduleId!!).code
        FootKind.PRESET -> "PRESET ${Modules.SLOTS[foot.index]}"
        FootKind.PRESET_PREV -> "PRESET −"
        FootKind.PRESET_OFF -> "PRESET OFF"
        FootKind.PRESET_NEXT -> "PRESET +"
    }

    // ------------------------------------------------------------ dynamic layer

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF2C343D.toInt())
        canvas.save()
        canvas.translate(offX, offY)
        canvas.scale(scale, scale)
        staticLayer?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        if (powered) {
            drawStatusDynamic(canvas)
            drawLcdDynamic(canvas)
            drawBypassedPlates(canvas)
            drawKnobTicksAndLabels(canvas)
            drawKnobs(canvas)
            drawGateStripDynamic(canvas)
            drawLegends(canvas)
            drawMeter(canvas)
            drawFootDynamic(canvas)
            drawVolumeDynamic(canvas)
            drawControlKnob(canvas)
            drawBubble(canvas)
        } else {
            drawStandby(canvas)
        }
        canvas.restore()
    }

    private fun drawStandby(c: Canvas) {
        fill.color = 0xC0080A0C.toInt()
        c.drawRect(0f, 0f, designW, DESIGN_H, fill)
        drawText(c, "STANDBY", DESIGN_W / 2f, DESIGN_H / 2f, 46f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.40f)
    }

    private fun drawStatusDynamic(c: Canvas) {
        val signal = AudioEngine.inLevel
        val peak = AudioEngine.peakLevel
        val leds = listOf(
            signal > 0.0015f,
            peak > 0.72f,
            peak > 0.97f,
            Modules.ALL.none { !it.alwaysOn && preset.isOn(it.id) },
        )
        val colors = listOf(Palette.GREEN, Palette.AMBER, Palette.RED, Palette.CYAN)
        leds.forEachIndexed { i, on ->
            val cx = 26f + i * 76f
            val color = colors[i]
            if (on) {
                fill.shader = RadialGradient(
                    cx, 66f, 22f,
                    intArrayOf(Palette.withAlpha(color, 200), Palette.withAlpha(color, 0)),
                    null,
                    Shader.TileMode.CLAMP,
                )
                c.drawCircle(cx, 66f, 22f, fill)
                fill.shader = null
            }
            fill.color = if (on) color else 0xFF3B434D.toInt()
            c.drawCircle(cx, 66f, 5.5f, fill)
        }

        drawText(c, "%.0f ms".format(AudioEngine.latencyMs), 320f, 130f, 9f, Palette.LABEL, Paint.Align.RIGHT, mono = true)
        drawText(
            c,
            "%.1f kHz / %s".format(AudioEngine.sampleRate / 1000f, if (AudioEngine.xruns > 0) "XR" else "LOW"),
            320f,
            147f,
            9f,
            Palette.LABEL,
            Paint.Align.RIGHT,
            mono = true,
        )
    }

    private fun drawLcdDynamic(c: Canvas) {
        val left = lcdRect.left + 22f
        val right = lcdRect.right - 22f
        val top = lcdRect.top
        drawText(c, "BANK %02d".format(bank), left, top + 30f, 13f, Palette.LCD_TEXT, Paint.Align.LEFT, spacing = 0.16f)
        drawText(
            c,
            if (presetActive) {
                "PRESET %s · %03d/%d".format(
                    preset.slotLabel,
                    (bank - 1) * Modules.SLOTS.size + slot + 1,
                    Modules.BANK_COUNT * Modules.SLOTS.size,
                )
            } else {
                "PRESET OFF"
            },
            right,
            top + 30f,
            13f,
            if (presetActive) Palette.LCD_TEXT else Palette.AMBER,
            Paint.Align.RIGHT,
            spacing = 0.16f,
        )
        drawText(
            c,
            if (presetActive) preset.name else "MANUAL MODE",
            left,
            top + 76f,
            34f,
            Palette.LCD_BRIGHT,
            Paint.Align.LEFT,
            spacing = 0.04f,
        )
        drawText(c, "%.0f BPM".format(preset.tempo), right, top + 74f, 16f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)

        if (lcdPage == 0) {
            val modules = deckModules
            val cellW = (right - left) / modules.size
            modules.forEachIndexed { i, m ->
                val cellX = left + cellW * i
                val on = preset.isOn(m.id)
                rect.set(cellX + 2f, top + 94f, cellX + cellW - 4f, top + 146f)
                fill.color = if (on) Palette.withAlpha(m.accent, 46) else 0x33000000
                c.drawRoundRect(rect, 4f, 4f, fill)
                stroke.color = if (on) Palette.withAlpha(m.accent, 210) else 0xFF2A5566.toInt()
                stroke.strokeWidth = 1.2f
                c.drawRoundRect(rect, 4f, 4f, stroke)
                drawText(
                    c,
                    m.short,
                    cellX + cellW / 2f - 1f,
                    top + 117f,
                    11f,
                    if (on) Palette.LCD_BRIGHT else Palette.LCD_TEXT,
                    Paint.Align.CENTER,
                    spacing = 0.04f,
                )
                val subtitle = if (m.types == null) (if (on) "ON" else "OFF") else preset.typeName(m.id).take(11)
                drawText(
                    c,
                    subtitle,
                    cellX + cellW / 2f - 1f,
                    top + 136f,
                    8f,
                    if (on) Palette.LCD_TEXT else 0xFF4E7C8C.toInt(),
                    Paint.Align.CENTER,
                )
            }
            val chain = deckModules.joinToString(" › ") { m ->
                if (preset.isOn(m.id)) m.short else m.short.lowercase()
            }
            drawText(c, chain, left, top + 172f, 10f, Palette.LCD_TEXT, Paint.Align.LEFT, mono = true)
            drawText(
                c,
                "${Modules.PEDALS.size} PEDALS · ${Modules.PEDALS_PER_ROW} PER ROW",
                left,
                top + 194f,
                9.5f,
                Palette.LCD_BRIGHT,
                Paint.Align.LEFT,
                spacing = 0.10f,
            )
        } else {
            val deck = deckModules
            val module = deck[(lcdPage * 3 - 1).coerceIn(0, deck.size - 1)]
            val params = module.params
            val cellW = (right - left) / params.size
            params.forEachIndexed { i, p ->
                val cellX = left + cellW * i
                val value = preset.value(module.id, i)
                rect.set(cellX + 2f, top + 94f, cellX + cellW - 4f, top + 176f)
                fill.color = 0x33000000
                c.drawRoundRect(rect, 4f, 4f, fill)
                stroke.color = 0xFF2A5566.toInt()
                stroke.strokeWidth = 1f
                c.drawRoundRect(rect, 4f, 4f, stroke)
                drawText(c, p.label, cellX + cellW / 2f - 1f, top + 112f, 8.5f, Palette.LCD_TEXT, Paint.Align.CENTER)
                drawText(
                    c,
                    p.format(value),
                    cellX + cellW / 2f - 1f,
                    top + 144f,
                    15f,
                    Palette.LCD_BRIGHT,
                    Paint.Align.CENTER,
                    mono = true,
                )
                val norm = p.toNorm(value)
                rect.set(cellX + 8f, top + 158f, cellX + cellW - 9f, top + 164f)
                fill.color = 0xFF123844.toInt()
                c.drawRoundRect(rect, 3f, 3f, fill)
                rect.right = rect.left + rect.width() * norm
                fill.color = module.accent
                c.drawRoundRect(rect, 3f, 3f, fill)
            }
            drawText(c, module.title, left, top + 196f, 11f, Palette.LCD_BRIGHT, Paint.Align.LEFT, spacing = 0.10f)
        }

        drawText(
            c,
            "CHAIN ▸ %s".format(Modules.ALL.filter { preset.isOn(it.id) }.joinToString(" · ") { it.short }),
            left,
            lcdRect.bottom - 14f,
            9f,
            Palette.LCD_TEXT,
            Paint.Align.LEFT,
            mono = true,
        )
        drawText(c, "PAGE ${lcdPage + 1}/4", right, lcdRect.bottom - 14f, 9f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)
    }

    /** Plate, ticks and labels for the gate strip under POWER. */
    private fun drawGateStripStatic(c: Canvas) {
        val r = gateRect
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        fill.shader = null
        fill.color = 0x66000000
        c.drawRoundRect(RectF(r.left + 3f, r.top + 6f, r.right + 3f, r.bottom + 6f), 8f, 8f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(Palette.PANEL_HI, Palette.PANEL, 0xFF13161A.toInt()),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 7f, 7f, fill)
        fill.shader = null
        stroke.color = 0xFF000000.toInt()
        stroke.strokeWidth = 1f
        c.drawRoundRect(r, 7f, 7f, stroke)

        val plate = RectF(r.left + 10f, r.top + 8f, r.right - 10f, r.top + 28f)
        fill.shader = LinearGradient(
            plate.left, plate.top, plate.left, plate.bottom,
            intArrayOf(Palette.PLATE_TOP, Palette.PLATE_BOTTOM),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(plate, 4f, 4f, fill)
        fill.shader = null
        fill.color = gate.accent
        c.drawCircle(plate.left + 10f, plate.centerY(), 3f, fill)
        drawSettingsButton(c, plate, gate, plate.right - 14f, plate.centerY())
        drawText(
            c,
            gate.title,
            plate.centerX() + 5f,
            plate.centerY() + 4.5f,
            10.5f,
            Palette.PLATE_TEXT,
            Paint.Align.CENTER,
            spacing = 0.06f,
        )

        knobs.filter { it.deckIndex == GATE_DECK }.forEach { knob ->
            drawKnobTicks(c, knob)
            drawText(
                c,
                gate.params[knob.paramIndex].label,
                knob.cx,
                r.top + 86f,
                7.5f,
                Palette.LABEL_DIM,
                Paint.Align.CENTER,
                spacing = 0.10f,
            )
        }
    }

    /** Live gate knob positions and values. */
    private fun drawGateStripDynamic(c: Canvas) {
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        knobs.filter { it.deckIndex == GATE_DECK }.forEach { knob ->
            val param = gate.params[knob.paramIndex]
            val value = preset.value(gate.id, knob.paramIndex)
            drawKnob(c, knob, param.toNorm(value), true, gate.accent)
            drawText(
                c,
                param.format(value),
                knob.cx,
                gateRect.top + 99f,
                8f,
                Palette.CYAN,
                Paint.Align.CENTER,
                spacing = 0.06f,
            )
        }
    }

    /**
     * Deck pots. A bypassed pedal shows none of them: its controls are hidden, not just
     * dimmed, and the plate carries a note in their place.
     */
    private fun drawKnobs(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            if (!preset.isOn(module.id)) return@forEachIndexed
            knobs.filter { it.deckIndex == di }.forEach { knob ->
                val param = module.params[knob.paramIndex]
                drawKnob(c, knob, param.toNorm(preset.value(module.id, knob.paramIndex)), true, module.accent)
            }
        }
    }

    /** Ticks and captions are part of the pot block: a bypassed pedal shows neither. */
    private fun drawKnobTicksAndLabels(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            if (!preset.isOn(module.id)) return@forEachIndexed
            module.primaryParams.forEach { param ->
                val knob = knobs.firstOrNull { it.deckIndex == di && it.paramIndex == module.params.indexOf(param) }
                    ?: return@forEach
                drawKnobTicks(c, knob)
                drawText(
                    c,
                    param.label,
                    knob.cx,
                    knob.cy + knob.r + 18f,
                    8.5f,
                    Palette.LABEL_DIM,
                    Paint.Align.CENTER,
                    spacing = 0.08f,
                )
            }
        }
    }

    /** Placeholder on the plate of a bypassed pedal, where its pots would be. */
    private fun drawBypassedPlates(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            if (preset.isOn(module.id) || module.alwaysOn) return@forEachIndexed
            val plate = panels.getOrNull(di) ?: return@forEachIndexed
            val notch = RectF(plate.left + 14f, plate.top + 58f, plate.right - 14f, plate.bottom - 22f)
            fill.shader = null
            fill.color = 0x33000000
            c.drawRoundRect(notch, 8f, 8f, fill)
            stroke.color = Palette.withAlpha(module.accent, 60)
            stroke.strokeWidth = 1.2f
            c.drawRoundRect(notch, 8f, 8f, stroke)
            drawText(
                c,
                "BYPASS · POTENSIO DISEMBUNYIKAN",
                notch.centerX(),
                notch.centerY() - 2f,
                12f,
                Palette.LABEL_DIM,
                Paint.Align.CENTER,
                spacing = 0.14f,
            )
            drawText(
                c,
                "tekan pedal untuk menyalakan",
                notch.centerX(),
                notch.centerY() + 18f,
                9.5f,
                Palette.LABEL_DIM,
                Paint.Align.CENTER,
                spacing = 0.10f,
            )
        }
    }

    private fun drawSettingsButton(
        c: Canvas,
        plate: RectF,
        module: ModuleDef,
        cx: Float = plate.right - 20f,
        cy: Float = plate.top + 22f,
    ) {
        fill.color = 0xFF1A1E24.toInt()
        c.drawCircle(cx, cy, 9f, fill)
        stroke.color = 0xFF333941.toInt()
        stroke.strokeWidth = 1f
        c.drawCircle(cx, cy, 9f, stroke)
        // Three slider lines: the "open module console" glyph.
        for (i in 0 until 3) {
            val y = cy - 4f + i * 4f
            stroke.color = 0xFFB9C0C8.toInt()
            stroke.strokeWidth = 1.2f
            c.drawLine(cx - 4.5f, y, cx + 4.5f, y, stroke)
            fill.color = module.accent
            c.drawCircle(cx - 1.5f + i * 3f, y, 1.3f, fill)
        }
    }

    private fun drawKnob(c: Canvas, knob: KnobHit, norm: Float, enabled: Boolean, accent: Int) {
        val cx = knob.cx
        val cy = knob.cy
        val r = knob.r
        val alpha = if (enabled) 255 else 130

        fill.color = Palette.withAlpha(0xFF05060A.toInt(), alpha)
        c.drawCircle(cx, cy, r + 3f, fill)

        fill.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.45f, r * 1.6f,
            intArrayOf(
                Palette.withAlpha(0xFFDDE3EA.toInt(), alpha),
                Palette.withAlpha(0xFF8E959D.toInt(), alpha),
                Palette.withAlpha(0xFF3A3F45.toInt(), alpha),
                Palette.withAlpha(0xFF16191D.toInt(), alpha),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        fill.shader = RadialGradient(
            cx, cy - r * 0.3f, r * 0.9f,
            intArrayOf(Palette.withAlpha(0xFF2A2E34.toInt(), alpha), Palette.withAlpha(0xFF2B323B.toInt(), alpha)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r * 0.78f, fill)
        fill.shader = null

        rect.set(cx - r - 4f, cy - r - 4f, cx + r + 4f, cy + r + 4f)
        stroke.color = Palette.withAlpha(0xFF2B3037.toInt(), alpha)
        stroke.strokeWidth = 3f
        c.drawArc(rect, 135f, 270f, false, stroke)
        if (enabled) {
            stroke.color = Palette.withAlpha(accent, 235)
            stroke.strokeWidth = 3f
            c.drawArc(rect, 135f, 270f * norm, false, stroke)
        }

        val angle = Math.toRadians((135f + 270f * norm).toDouble())
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), alpha)
        stroke.strokeWidth = 2.6f
        stroke.strokeCap = Paint.Cap.ROUND
        c.drawLine(
            cx + (cos(angle) * (r * 0.30f)).toFloat(),
            cy + (sin(angle) * (r * 0.30f)).toFloat(),
            cx + (cos(angle) * (r * 0.80f)).toFloat(),
            cy + (sin(angle) * (r * 0.80f)).toFloat(),
            stroke,
        )
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawLegends(c: Canvas) {
        deckModules.forEachIndexed { mi, module ->
            val types = module.types
            if (types != null && preset.isOn(module.id)) {
                val active = preset.type(module.id)
                for (ti in types.indices) {
                    val hit = legends.firstOrNull { it.moduleId == module.id && it.index == ti } ?: continue
                    val on = ti == active && preset.isOn(module.id)
                    fill.color = if (on) module.typeColors?.getOrNull(ti) ?: module.accent else 0xFF3A4048.toInt()
                    c.drawCircle(hit.rect.left + 4f, hit.rect.centerY(), 2.6f, fill)
                    drawText(
                        c,
                        types[ti],
                        hit.rect.left + 12f,
                        hit.rect.bottom - 1f,
                        7.5f,
                        if (on) Palette.LABEL else 0xFF5A626B.toInt(),
                        Paint.Align.LEFT,
                        spacing = 0.06f,
                    )
                }
            }

            val panel = panels[mi]
            when (module.id) {
                "gate" -> {
                    val open = AudioEngine.gateOpen
                    fill.color = if (open) Palette.GREEN else Palette.RED
                    c.drawCircle(panel.left + 18f, panel.bottom - 16f, 3.4f, fill)
                    drawText(
                        c,
                        "GATE OPEN · ALWAYS ON",
                        panel.left + 27f,
                        panel.bottom - 13f,
                        7.5f,
                        if (open) Palette.GREEN else Palette.LABEL_DIM,
                        Paint.Align.LEFT,
                        spacing = 0.08f,
                    )
                }
                "comp" -> {
                    drawText(c, "GR", panel.left + 14f, panel.bottom - 13f, 7.5f, Palette.LABEL_DIM, Paint.Align.LEFT)
                    val gr = AudioEngine.gainReductionDb.coerceIn(0f, 18f)
                    for (i in 0 until 10) {
                        val lit = gr / 18f * 10 > i
                        fill.color = if (lit) Palette.AMBER else 0xFF414B56.toInt()
                        val bx = panel.left + 30f + i * 5.5f
                        c.drawRect(bx, panel.bottom - 20f, bx + 4f, panel.bottom - 12f, fill)
                    }
                }
                "wah" -> {
                    val x0 = panel.left + 14f
                    val x1 = panel.right - 14f
                    val y = panel.bottom - 16f
                    stroke.color = 0xFF414B56.toInt()
                    stroke.strokeWidth = 2f
                    c.drawLine(x0, y, x1, y, stroke)
                    val norm = Modules.byId("wah").params[3].toNorm(preset.value("wah", 3))
                    fill.color = Palette.AMBER
                    c.drawCircle(x0 + (x1 - x0) * norm, y, 3.5f, fill)
                    drawText(c, "SWEEP", x0, y - 6f, 7f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.10f)
                }
                "global" -> {
                    fill.color = if (AudioEngine.hasInput) Palette.GREEN else Palette.LABEL_DIM
                    c.drawCircle(panel.left + 18f, panel.bottom - 16f, 3.4f, fill)
                    drawText(
                        c,
                        "PHONES",
                        panel.left + 27f,
                        panel.bottom - 13f,
                        7.5f,
                        Palette.LABEL_DIM,
                        Paint.Align.LEFT,
                        spacing = 0.08f,
                    )
                }
            }
        }
    }

    private fun drawMeter(c: Canvas) {
        val left = meterRect.left + 4f
        val right = meterRect.right - 4f
        val top = meterRect.top + 4f
        val bottom = meterRect.bottom - 4f
        val segments = 28
        val segW = (right - left) / segments
        val level = AudioEngine.meterFraction(AudioEngine.outLevel)
        for (i in 0 until segments) {
            val x = left + i * segW
            val lit = level * segments > i
            val color = when {
                i >= segments - 3 -> Palette.RED
                i >= segments - 8 -> Palette.AMBER
                else -> Palette.GREEN
            }
            fill.color = if (lit) color else 0xFF3A434E.toInt()
            c.drawRect(x + 1f, top, x + segW - 1.5f, bottom, fill)
        }
        val peakX = left + (right - left) * AudioEngine.meterFraction(AudioEngine.peakLevel)
        fill.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 200)
        c.drawRect(peakX - 1f, top - 2f, peakX + 1f, bottom + 2f, fill)
        drawText(
            c,
            "%.1f dB".format(AudioEngine.linearToDb(AudioEngine.peakLevel)),
            meterRect.right,
            146f,
            9f,
            Palette.LABEL,
            Paint.Align.RIGHT,
            mono = true,
        )
    }

    private fun drawControlKnob(c: Canvas) {
        val cx = ctrlCx
        val cy = ctrlCy
        val volume = preset.value("global", 1) / 100f
        fill.shader = RadialGradient(
            cx - 10f, cy - 12f, 40f,
            intArrayOf(0xFFC7CED6.toInt(), 0xFF848C95.toInt(), 0xFF2B2F34.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, 28f, fill)
        fill.shader = null
        stroke.color = 0xFF0A0B0D.toInt()
        stroke.strokeWidth = 1.6f
        c.drawCircle(cx, cy, 28f, stroke)
        val angle = Math.toRadians((135f + 270f * volume).toDouble())
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 2.6f
        stroke.strokeCap = Paint.Cap.ROUND
        c.drawLine(
            cx + (cos(angle) * 8).toFloat(),
            cy + (sin(angle) * 8).toFloat(),
            cx + (cos(angle) * 22).toFloat(),
            cy + (sin(angle) * 22).toFloat(),
            stroke,
        )
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun drawFootDynamic(c: Canvas) {
        feet.forEach { foot ->
            val on = when (foot.foot.kind) {
                FootKind.FX -> preset.isOn(foot.foot.moduleId!!)
                FootKind.PRESET -> foot.foot.index == slot
                FootKind.SCENE -> foot.foot.index == activeScene
                FootKind.CTRL -> ctrlOn[foot.foot.index]
                FootKind.PRESET_OFF -> presetActive
                else -> false
            }
            val accent = when (foot.foot.kind) {
                FootKind.FX -> Modules.byId(foot.foot.moduleId!!).accent
                FootKind.PRESET, FootKind.PRESET_PREV, FootKind.PRESET_NEXT -> Palette.CYAN
                FootKind.SCENE -> Palette.AMBER
                FootKind.CTRL -> Palette.GREEN
                FootKind.PRESET_OFF -> Palette.AMBER
                else -> Palette.CYAN
            }
            if (on) {
                fill.shader = RadialGradient(
                    foot.cx, foot.cy, 78f,
                    intArrayOf(Palette.withAlpha(accent, 115), Palette.withAlpha(accent, 0)),
                    null,
                    Shader.TileMode.CLAMP,
                )
                c.drawCircle(foot.cx, foot.cy, 78f, fill)
                fill.shader = null
                stroke.color = Palette.withAlpha(accent, 235)
                stroke.strokeWidth = 3.4f
                c.drawCircle(foot.cx, foot.cy, 49f, stroke)
            } else {
                stroke.color = 0xFF3A434E.toInt()
                stroke.strokeWidth = 2.2f
                c.drawCircle(foot.cx, foot.cy, 49f, stroke)
            }

            val label = when (foot.foot.kind) {
                FootKind.FX -> Modules.byId(foot.foot.moduleId!!).short
                FootKind.PRESET ->
                    if (foot.foot.index == slot) preset.name else bankNames.getOrElse(foot.foot.index) { "PRESET ${Modules.SLOTS[foot.foot.index]}" }
                FootKind.TAP -> "%.0f BPM".format(preset.tempo)
                FootKind.TUNER -> "TUNER"
                FootKind.SCENE -> "SCENE ${foot.foot.index + 1}"
                FootKind.CTRL -> CTRL_LABELS[foot.foot.index] + if (ctrlOn[foot.foot.index]) " ON" else ""
                FootKind.BANK_DOWN -> "BANK DOWN"
                FootKind.BANK_UP -> "BANK UP"
                FootKind.PRESET_PREV -> "◀  PREV"
                FootKind.PRESET_OFF -> if (presetActive) "PRESET ON" else "MANUAL"
                FootKind.PRESET_NEXT -> "NEXT  ▶"
            }
            drawText(
                c,
                label.take(15),
                foot.cx,
                foot.rect.top + 30f,
                8.5f,
                if (on) Palette.LCD_BRIGHT else Palette.LABEL,
                Paint.Align.CENTER,
                spacing = 0.04f,
            )
        }
        drawText(
            c,
            if (presetActive) {
                "BANK %02d · PRESET %s · %s".format(bank, preset.slotLabel, preset.name)
            } else {
                "BANK %02d · MANUAL MODE".format(bank)
            },
            42f,
            DESIGN_H - 10f,
            10f,
            if (presetActive) Palette.AMBER else Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.12f,
        )
    }

    private fun drawBubble(c: Canvas) {
        val text = bubbleText ?: return
        if (SystemClock.uptimeMillis() > bubbleUntil) {
            bubbleText = null
            return
        }
        val knob = dragKnob ?: bubbleKnob ?: return
        textPaint.typeface = Palette.monoType
        textPaint.textSize = 13f
        val w = textPaint.measureText(text) + 20f
        val x = (knob.cx - w / 2f).coerceIn(6f, designW - w - 6f)
        val y = knob.cy - knob.r - 42f
        rect.set(x, y, x + w, y + 26f)
        fill.color = 0xF205080B.toInt()
        c.drawRoundRect(rect, 5f, 5f, fill)
        stroke.color = Palette.AMBER
        stroke.strokeWidth = 1.2f
        c.drawRoundRect(rect, 5f, 5f, stroke)
        textPaint.color = Palette.AMBER
        textPaint.textAlign = Paint.Align.CENTER
        c.drawText(text, rect.centerX(), rect.centerY() + 5f, textPaint)
    }

    // ------------------------------------------------------------------ touch

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!powered) return false
        val x = (event.x - offX) / scale
        val y = (event.y - offY) / scale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Inside an explicit key only the knob's own radius counts: the gate
                // chevron sits 31 px from its last pot, and the 24 px finger slop used
                // to swallow it.
                val onKey = navs.any { it.rect.contains(x, y) }
                val slop = if (onKey) 0f else 24f
                val knob = knobs.firstOrNull { hit ->
                    if (!preset.isOn(Modules.ALL[hit.moduleIndex].id)) return@firstOrNull false
                    hypot(x - hit.cx, y - hit.cy) <= hit.r + slop
                }
                if (knob != null) {
                    val module = Modules.ALL[knob.moduleIndex]
                    val param = module.params[knob.paramIndex]
                    val now = SystemClock.uptimeMillis()
                    if (lastTapKnob == knob && now - lastTapAt < 320) {
                        val def = param.default
                        preset.setValue(module.id, knob.paramIndex, def)
                        listener?.onParam(knob.moduleIndex, knob.paramIndex, def)
                        listener?.onParamCommit(knob.moduleIndex, knob.paramIndex)
                        showBubble(knob, param.format(def))
                        lastTapAt = 0L
                        return true
                    }
                    lastTapKnob = knob
                    lastTapAt = now
                    dragKnob = knob
                    bubbleKnob = knob
                    dragStartY = y
                    dragStartNorm = param.toNorm(preset.value(module.id, knob.paramIndex))
                    dragMoved = false
                    showBubble(knob, param.format(preset.value(module.id, knob.paramIndex)))
                    return true
                }
                pressedFoot = feet.firstOrNull { it.rect.contains(x, y) }
                footDownAt = SystemClock.uptimeMillis()
                holdHandler.removeCallbacks(footHoldTick)
                footHoldFired = false
                pressedFoot?.let { foot ->
                    // A held switch opens the pedal mixer, but only for a pedal that is
                    // already on: on a bypassed pedal there is nothing to mix yet.
                    val id = foot.foot.moduleId
                    if (foot.foot.kind == FootKind.FX && id != null && preset.isOn(id)) {
                        holdHandler.postDelayed(footHoldTick, FOOT_HOLD_MS)
                    }
                }
                pressedNav = navs.firstOrNull { it.rect.contains(x, y) }
                startRepeat(pressedNav?.action)
                pressedLegend = legends.firstOrNull { it.rect.contains(x, y) }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val held = pressedFoot
                if (held != null && !held.rect.contains(x, y)) {
                    holdHandler.removeCallbacks(footHoldTick)
                }
                dragKnob?.let { knob ->
                    val module = Modules.ALL[knob.moduleIndex]
                    val param = module.params[knob.paramIndex]
                    val delta = (dragStartY - y) / 210f
                    if (abs(delta) > 0.008f) dragMoved = true
                    val norm = (dragStartNorm + delta).coerceIn(0f, 1f)
                    val value = param.fromNorm(norm)
                    preset.setValue(module.id, knob.paramIndex, value)
                    listener?.onParam(knob.moduleIndex, knob.paramIndex, value)
                    showBubble(knob, param.format(value))
                    return true
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                dragKnob?.let { knob ->
                    if (dragMoved) listener?.onParamCommit(knob.moduleIndex, knob.paramIndex)
                    dragKnob = null
                    bubbleUntil = SystemClock.uptimeMillis() + 800
                    return true
                }
                val foot = feet.firstOrNull { it.rect.contains(x, y) }
                holdHandler.removeCallbacks(footHoldTick)
                if (foot != null && foot === pressedFoot) {
                    pressedFoot = null
                    performClick()
                    val held = SystemClock.uptimeMillis() - footDownAt >= FOOT_HOLD_MS
                    // A long press is never also a short press: on an active pedal it
                    // already opened the mixer, and on a bypassed one it stays inert
                    // because the pedal has to be switched on before it can be mixed.
                    if (footHoldFired || (held && foot.foot.kind == FootKind.FX)) {
                        footHoldFired = false
                        return true
                    }
                    listener?.onFoot(foot.foot)
                    return true
                }
                pressedFoot = null
                val nav = navs.firstOrNull { it.rect.contains(x, y) }
                if (nav != null && nav === pressedNav) {
                    pressedNav = null
                    val heldAction = repeatAction
                    val repeated = stopRepeat()
                    when {
                        nav.action.startsWith("settings:") ->
                            listener?.onSettings(nav.action.removePrefix("settings:"))
                        nav.action == "deckPrev" || nav.action == "pageDown" -> stepPedal(-1)
                        nav.action == "deckNext" || nav.action == "pageUp" -> stepPedal(1)
                        // A held arrow already stepped on its own.
                        repeated && nav.action == heldAction -> Unit
                        else -> listener?.onNav(nav.action)
                    }
                    return true
                }
                val legend = legends.firstOrNull {
                    it.rect.contains(x, y) && preset.isOn(it.moduleId)
                }
                if (legend != null && legend === pressedLegend) {
                    pressedLegend = null
                    listener?.onType(legend.moduleId, legend.index)
                    return true
                }
                if (lcdRect.contains(x, y)) {
                    listener?.onLcdTap()
                    return true
                }
                pressedFoot = null
                pressedNav = null
                pressedLegend = null
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragKnob = null
                pressedFoot = null
                holdHandler.removeCallbacks(footHoldTick)
                pressedFoot = null
                pressedNav = null
                pressedLegend = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun showBubble(knob: KnobHit, text: String) {
        bubbleKnob = knob
        bubbleText = text
        bubbleUntil = SystemClock.uptimeMillis() + 1200
    }

    private fun drawText(
        c: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        align: Paint.Align = Paint.Align.LEFT,
        mono: Boolean = false,
        spacing: Float = 0f,
    ) {
        textPaint.typeface = if (mono) Palette.monoType else Palette.labelType
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = align
        textPaint.letterSpacing = spacing
        c.drawText(text, x, y, textPaint)
    }

    companion object {
        const val DESIGN_W = 1920f
        const val DESIGN_H = 1080f
        /** Width of the centred LCD; the menu stacks flank it. */
        private const val LCD_W = 860f
        private const val MENU_W = 156f
        private const val MENU_H = 56f
        private const val MENU_GAP = 12f
        val CTRL_LABELS = listOf("LEAD BOOST", "DLY FREEZE", "MOD SWELL", "AMP CH")
        /** Press length that turns a footswitch tap into "open the pedal mixer". */
        const val FOOT_HOLD_MS = 500L
        private const val REPEAT_DELAY_MS = 420L
        private const val REPEAT_MS = 70L
        private val NAV_ACTIONS = setOf(
            "menu", "edit", "exit", "tuner", "tap", "pageDown", "pageUp", "save",
            "presetPrev", "presetOff", "presetNext", "pedals", "volUp", "volDown",
        )
    }
}
