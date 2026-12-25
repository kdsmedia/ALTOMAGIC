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
            if (width > 0) layoutMixer()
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

    /**
     * One pedal block of the bank: its own frame, header, status lamp, the knob of
     * its primary parameter and the value printed under it.
     */
    private class DeckSlot(
        val pedalIndex: Int,
        val module: ModuleDef,
        val frameRect: RectF = RectF(),
        val nameRect: RectF = RectF(),
        val bodyRect: RectF = RectF(),
        var knobCy: Float = 0f,
        var primaryIndex: Int = 0,
    )

    private val slots = ArrayList<DeckSlot>()
    private class NavHit(val action: String, val rect: RectF)
    private class LegendHit(val moduleId: String, val index: Int, val rect: RectF)

    private val knobs = ArrayList<KnobHit>()

    /** One block of the ACTIVE PEDAL MIXER: a pedal that is on, with its own pots. */
    private class MixerBlock(val module: ModuleDef, var top: Float, var height: Float = 0f) {
        val pillRect = RectF()
    }

    private val mixerBlocks = ArrayList<MixerBlock>()

    /** Height of the pedal name plate, measured from the top of a block. */
    private val NAME_PLATE_BOTTOM = 47f
    private val mixerViewport = RectF()
    private var mixerContent = 0f
    private var mixerScroll = 0f
    private var scrollGrabY = 0f
    private var scrollGrabStart = 0f
    private var scrollGrab = false
    private var scrollMoved = false

    /** Deck index used by knobs that belong to the gate strip instead of a deck plate. */
    private val GATE_DECK = -1

    /** Bank knobs get their own index range so they never clash with the two plates. */
    private val DECK_KNOB_BASE = 1000
    private val DECK_COLS = 10
    private val DECK_SLOTS = DECK_COLS * 2
    private val DECK_KNOB_RADIUS = 50f
    private val TWO_PI = (2.0 * Math.PI).toFloat()
    private val feet = ArrayList<FootHit>()
    private val navs = ArrayList<NavHit>()
    private val legends = ArrayList<LegendHit>()
    private val panels = ArrayList<RectF>()
    private val lcdRect = RectF()
    private val plateRect = RectF()
    private val brandRect = RectF()
    private val navRect = RectF()
    private val pageRect = RectF()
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
            action != "volUp" && action != "volDown" &&
            action != "mixerUp" && action != "mixerDown"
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

        // The mockup's five columns, kept as fractions of the design width so a 20:9
        // phone widens the picture instead of stretching it: pedal plate, menu stack,
        // display with its transport, page stack, brand and output cluster.
        val w = designW
        plateRect.set(w * 0.005f, 5f, w * 0.250f, 446f)
        brandRect.set(w * 0.800f, 5f, w - 10f, 446f)
        val navLeft = w * 0.257f
        val navRight = w * 0.384f
        val pageLeft = w * 0.685f
        val pageRight = w * 0.796f
        navRect.set(navLeft - 6f, 5f, navRight + 6f, 446f)
        pageRect.set(lcdRect.left - 8f, 5f, pageRight + 6f, 446f)
        lcdRect.set(w * 0.387f, 5f, w * 0.679f, 446f)
        panels.add(RectF(plateRect))

        // Preset transport: two arrows and OFF, inside the display block, under the screen.
        val transportTop = 382f
        val tLeft = lcdRect.left + 14f
        val tW = (lcdRect.right - 14f - tLeft) / 3f
        listOf("presetPrev", "presetOff", "presetNext").forEachIndexed { i, action ->
            val left = tLeft + tW * i
            navs.add(NavHit(action, RectF(left + 4f, transportTop, left + tW - 4f, transportTop + 50f)))
        }

        // TUNER, MENU, EDIT, SAVE on the left of the screen; TEMPO and the page keys on
        // the right. Same height and rhythm on both sides.
        val menuH = 74f
        val menuGap = 26f
        listOf("tuner", "menu", "edit", "save").forEachIndexed { i, action ->
            val top = 40f + i * (menuH + menuGap)
            navs.add(NavHit(action, RectF(navLeft + 10f, top, navRight - 10f, top + menuH)))
        }
        listOf("tap", "pageDown", "pageUp", "pedals").forEachIndexed { i, action ->
            val top = 40f + i * (menuH + menuGap)
            navs.add(NavHit(action, RectF(pageLeft + 10f, top, pageRight - 10f, top + menuH)))
        }

        // ---- output cluster inside the brand block
        val meterLeft = brandRect.left + 14f
        val meterRight = brandRect.right - 96f
        meterRect.set(meterLeft, 186f, meterRight, 212f)
        ctrlCx = brandRect.right - 54f
        ctrlCy = 200f

        // MOD / GATE / MIX: the three always-on controls a player reaches for mid-song.
        gateRect.set(meterLeft, 292f, meterLeft + 232f, 404f)
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val gateIndex = Modules.indexOf(gate.id)
        navs.add(
            NavHit(
                "settings:${gate.id}",
                RectF(gateRect.right - 28f, gateRect.top + 4f, gateRect.right - 8f, gateRect.top + 24f),
            ),
        )
        val gateKnobs = gate.primaryParams
        val gateStep = gateRect.width() / gateKnobs.size
        gateKnobs.forEachIndexed { pi, _ ->
            knobs.add(
                KnobHit(
                    GATE_DECK,
                    gateIndex,
                    pi,
                    gateRect.left + gateStep * (pi + 0.5f),
                    gateRect.top + 62f,
                    24f,
                ),
            )
        }

        // TUNING: the app volume, up key, readout, down key.
        volRect.set(gateRect.right + 14f, 306f, brandRect.right - 8f, 396f)
        val volCell = volRect.width() / 3f
        volReadRect.set(volRect.left + volCell + 2f, volRect.top + 6f, volRect.right - volCell - 2f, volRect.bottom - 6f)
        navs.add(NavHit("volUp", RectF(volRect.left + 2f, volRect.top + 4f, volRect.left + volCell - 2f, volRect.bottom - 4f)))
        navs.add(NavHit("volDown", RectF(volRect.right - volCell + 2f, volRect.top + 4f, volRect.right - 2f, volRect.bottom - 4f)))

        // ---- ACTIVE PEDAL MIXER: one block per pedal that is on, in board order,
        // scrolling inside the panel when the blocks do not fit.
        mixerViewport.set(
            plateRect.left + 10f,
            plateRect.top + 86f,
            plateRect.right - 52f,
            plateRect.bottom - 10f,
        )
        // < > keys: hold or tap them to walk the mixer list when the blocks do not fit.
        navs.add(NavHit("mixerUp", RectF(plateRect.right - 44f, plateRect.bottom - 98f, plateRect.right - 12f, plateRect.bottom - 54f)))
        navs.add(NavHit("mixerDown", RectF(plateRect.right - 44f, plateRect.bottom - 50f, plateRect.right - 12f, plateRect.bottom - 6f)))
        layoutMixer()

        // ---- the pedalboard header: PEDAL on the left, the deck tag in the middle and
        // nothing on the right. The board never pages: all twenty pedals are always up.

        // ---- the twenty blocks
        slots.clear()
        val bankTop = 541f
        val bankGapX = 10f
        val bankW = (w - 24f - bankGapX * (DECK_COLS - 1)) / DECK_COLS
        val rowTop = 541f
        val rowBottom = 1030f
        val bankH = (rowBottom - rowTop - 8f) / 2f
        for (bankRow in 0 until 2) {
            val slotTop = rowTop + bankRow * (bankH + 8f)
            for (bankCol in 0 until DECK_COLS) {
                val index = bankRow * DECK_COLS + bankCol
                val module = Modules.BOARD.getOrNull(index) ?: continue
                val slotLeft = 12f + bankCol * (bankW + bankGapX)
                val slot = DeckSlot(index, module)
                slot.frameRect.set(slotLeft, slotTop, slotLeft + bankW, slotTop + bankH)
                slot.nameRect.set(slot.frameRect.left + 6f, slot.frameRect.top + 6f, slot.frameRect.right - 6f, slot.frameRect.top + 30f)
                val switchCx = slotLeft + bankW / 2f
                // Centre the disc in the band between the name plate and the LED row, so
                // the switch reads as the middle of the block instead of riding high.
                val ledBand = 40f
                val switchCy = slotTop + (NAME_PLATE_BOTTOM + bankH - ledBand) / 2f
                val switchR = minOf(bankW, bankH) * 0.285f
                slot.bodyRect.set(switchCx - switchR, switchCy - switchR, switchCx + switchR, switchCy + switchR)
                slot.knobCy = switchCy
                slot.primaryIndex = module.params.indexOf(module.primaryParams.first())
                slots.add(slot)
                feet.add(
                    FootHit(
                        FootDef(module.id, FootKind.FX, module.short, moduleId = module.id, index = bankCol),
                        slot.nameRect.centerX(),
                        slot.nameRect.centerY(),
                        RectF(slot.frameRect),
                    )
                )
            }
        }

        // POWER closes the bottom strip.
        navs.add(NavHit("exit", RectF(designW - 74f, 1036f, designW - 14f, 1076f)))
    }

    private val deckPage: Int get() = pedalIndex / DECK_SLOTS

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
        drawStrip(c)
        drawBlockFrames(c)
        drawLcdFrame(c)
        drawNavStatic(c)
        drawBrand(c)
        drawMeterFrame(c)
        drawGateStripStatic(c)
        drawVolumeStatic(c)
        drawPanelsStatic(c)
        drawDeckPager(c)
        drawDeckStatic(c)
        staticLayer = bitmap
    }

    private fun drawChassis(c: Canvas) {
        fill.shader = null
        fill.color = Palette.CHASSIS
        c.drawRect(0f, 0f, designW, DESIGN_H, fill)

        // One soft pane behind the top row: the mockup lights the middle of the panel
        // and lets the corners fall away, which is what makes the glass read as glass.
        fill.shader = RadialGradient(
            designW * 0.45f, 210f, designW * 0.62f,
            intArrayOf(0xFF0E2437.toInt(), 0x00050C15),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, designW, 470f, fill)
        fill.shader = null

        // The bank sits on its own slightly darker deck.
        fill.shader = LinearGradient(
            0f, 470f, 0f, 1040f,
            intArrayOf(0xFF081522.toInt(), 0xFF050E18.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 470f, designW, 1040f, fill)
        fill.shader = null
        stroke.color = 0xFF123049.toInt()
        stroke.strokeWidth = 1.2f
        c.drawLine(14f, 470f, designW - 14f, 470f, stroke)
    }

    /**
     * The status strip along the bottom edge: the bank that is playing, the four
     * machine lamps and the POWER key.
     */
    /**
     * Four blocks make the top row: the pedal plate, the menu stack, the display with its
     * transport and the brand cluster. They share one top edge and one floor, so the row
     * reads as hardware panels rather than floating keys.
     */
    /**
     * Four blocks make the top row: the pedal plate, the menu stack, the display with the
     * page stack on its right, and the brand cluster. They share one top edge and one
     * floor, so the row reads as hardware panels rather than floating keys.
     */
    private fun drawBlockFrames(c: Canvas) {
        listOf(navRect, pageRect, brandRect).forEach { r ->
            fill.shader = LinearGradient(
                r.left, r.top, r.left, r.bottom,
                intArrayOf(Palette.GLASS_TOP, 0xFF0A1B2A.toInt(), Palette.GLASS_BOT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(r, 10f, 10f, fill)
            fill.shader = null
            stroke.color = Palette.withAlpha(Palette.CYAN, 45)
            stroke.strokeWidth = 3.4f
            c.drawRoundRect(r, 11f, 11f, stroke)
            stroke.color = Palette.EDGE
            stroke.strokeWidth = 1.4f
            c.drawRoundRect(r, 10f, 10f, stroke)
        }
    }

    private fun drawStrip(c: Canvas) {
        val top = 1032f
        fill.shader = LinearGradient(
            0f, top, 0f, DESIGN_H,
            intArrayOf(0xFF0A1B2B.toInt(), 0xFF071320.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, top, designW, DESIGN_H, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(Palette.CYAN, 90)
        stroke.strokeWidth = 1.2f
        c.drawLine(14f, top, designW - 14f, top, stroke)

        fill.color = Palette.CYAN
        c.drawCircle(26f, 1056f, 6f, fill)
        fill.color = Palette.withAlpha(Palette.CYAN, 70)
        c.drawCircle(26f, 1056f, 11f, fill)

        drawText(
            c,
            "BANK %02d  -  %s".format(bank, if (presetActive) preset.name else "MANUAL MODE"),
            42f,
            1061f,
            13f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.14f,
        )
        listOf("SIGNAL", "PEAK", "CLIP", "BYPASS").forEachIndexed { i, label ->
            val cx = designW - 470f + i * 92f
            stroke.color = Palette.EDGE
            stroke.strokeWidth = 1.2f
            c.drawCircle(cx, 1056f, 5.5f, stroke)
            drawText(c, label, cx + 10f, 1059f, 8f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.10f)
        }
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
        val up = navs.first { it.action == "volUp" }.rect
        val down = navs.first { it.action == "volDown" }.rect
        fill.color = 0xFF0A2337.toInt()
        c.drawRoundRect(volReadRect, 4f, 4f, fill)
        stroke.color = Palette.withAlpha(Palette.CYAN, 80)
        stroke.strokeWidth = 1f
        c.drawRoundRect(volReadRect, 4f, 4f, stroke)
        drawVolumeKey(c, up, up = true)
        drawVolumeKey(c, down, up = false)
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
        val tint = if (on) Palette.GREEN else Palette.RED
        val cx = r.centerX()
        val cy = r.centerY()
        val radius = 15f
        if (on) {
            fill.shader = RadialGradient(
                cx, cy, radius * 2f,
                intArrayOf(Palette.withAlpha(tint, 110), Palette.withAlpha(tint, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, radius * 2f, fill)
            fill.shader = null
        }
        fill.shader = RadialGradient(
            cx - radius * 0.35f, cy - radius * 0.4f, radius * 1.7f,
            intArrayOf(
                Palette.withAlpha(tint, if (on) 255 else 200),
                Palette.withAlpha(tint, if (on) 190 else 120),
                0xFF101A24.toInt(),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, radius, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 70)
        stroke.strokeWidth = 1.2f
        c.drawCircle(cx, cy, radius - 1f, stroke)
        // power glyph: a ring broken at the top with a stem through the gap
        stroke.color = 0xFF07131F.toInt()
        stroke.strokeWidth = 2f
        rect.set(cx - 6f, cy - 6f, cx + 6f, cy + 6f)
        c.drawArc(rect, -70f, 320f, false, stroke)
        stroke.strokeWidth = 2f
        c.drawLine(cx, cy - 8f, cx, cy - 1f, stroke)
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
        if (accent != null) {
            fill.shader = RadialGradient(
                r.centerX(), r.centerY(), r.width() * 0.9f,
                intArrayOf(Palette.withAlpha(accent, 40), Palette.withAlpha(accent, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(r, 6f, 6f, fill)
            fill.shader = null
        }
        fill.color = 0x33000000
        c.drawRoundRect(RectF(r.left + 1f, r.top + 3f, r.right + 1f, r.bottom + 3f), 6f, 6f, fill)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF15334C.toInt(), 0xFF0A1C2C.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 6f, 6f, fill)
        fill.shader = null
        fill.color = 0x18FFFFFF
        c.drawRoundRect(RectF(r.left + 1.5f, r.top + 1.5f, r.right - 1.5f, r.top + 3f), 4f, 4f, fill)
        stroke.color = accent?.let { Palette.withAlpha(it, 235) } ?: Palette.EDGE
        stroke.strokeWidth = if (accent != null) 2f else 1.2f
        c.drawRoundRect(r, 6f, 6f, stroke)
        if (accent != null) {
            fill.color = accent
            c.drawCircle(r.left + 14f, r.centerY(), 3.6f, fill)
        }
        drawText(
            c,
            label,
            if (accent != null) r.centerX() + 7f else r.centerX(),
            r.centerY() + 5f,
            13f,
            accent ?: Palette.LABEL,
            Paint.Align.CENTER,
            spacing = 0.14f,
        )
    }

    private fun drawBrand(c: Canvas) {
        val b = brandRect
        drawText(
            c,
            "USB OTG   ·   v${com.altomedia.altomagic.BuildConfig.VERSION_NAME}",
            b.right - 6f,
            b.top + 16f,
            10f,
            Palette.LABEL_DIM,
            Paint.Align.RIGHT,
            spacing = 0.08f,
        )

        // The launcher artwork sits beside the wordmark so the panel wears the same
        // logo as the icon on the home screen.
        rect.set(b.left + 8f, b.top + 24f, b.left + 96f, b.top + 112f)
        if (!Logo.draw(c, context, rect)) {
            fill.color = 0xFF0E2337.toInt()
            c.drawRoundRect(rect, 12f, 12f, fill)
        }
        drawText(c, "ALTOMAC", b.left + 106f, b.top + 66f, 30f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.06f)
        drawText(
            c,
            "MULTI - PROCESSOR - GUITAR EFFECTS",
            b.left + 106f,
            b.top + 86f,
            8f,
            Palette.LABEL_DIM,
            Paint.Align.LEFT,
            spacing = 0.10f,
        )
        drawText(c, "ALTOMAGIC", b.left + 106f, b.top + 118f, 21f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)

        drawText(c, "IN / OUT LEVEL", meterRect.left, meterRect.top - 10f, 9.5f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.12f)
        drawText(c, "CHECK", ctrlCx, ctrlCy + 46f, 9f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.04f)
        drawText(c, "TUNING", volRect.centerX(), volRect.top - 12f, 9.5f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.14f)
    }

    private fun drawMeterFrame(c: Canvas) {
        fill.color = 0xFF07131F.toInt()
        rect.set(meterRect)
        c.drawRoundRect(rect, 3f, 3f, fill)
        stroke.color = Palette.EDGE_DIM
        stroke.strokeWidth = 1f
        c.drawRoundRect(rect, 3f, 3f, stroke)
        val labels = listOf("-60", "-48", "-36", "-24", "-12", "0")
        labels.forEachIndexed { i, label ->
            val x = meterRect.left + (meterRect.width() - 10f) * (i / (labels.size - 1f))
            drawText(c, label, x, meterRect.bottom + 14f, 8f, Palette.LABEL_DIM, Paint.Align.CENTER, mono = true)
        }
        // CHECK knob housing
        fill.color = 0xFF07131F.toInt()
        c.drawCircle(ctrlCx, ctrlCy, 34f, fill)
        stroke.color = Palette.EDGE_DIM
        stroke.strokeWidth = 1.2f
        c.drawCircle(ctrlCx, ctrlCy, 34f, stroke)
    }

    private fun drawDeckPager(c: Canvas) {
        drawText(
            c,
            "PEDAL",
            22f,
            516f,
            13f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.16f,
        )
        drawText(
            c,
            "<IND - GLOBAL>",
            designW * 0.300f,
            516f,
            12f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.12f,
        )
    }

    /** The mixer panel frame; the blocks inside it are painted every frame. */
    private fun drawPanelsStatic(c: Canvas) {
        val p = plateRect
        fill.shader = LinearGradient(
            p.left, p.top, p.left, p.bottom,
            intArrayOf(Palette.GLASS_TOP, 0xFF0A1B2A.toInt(), Palette.GLASS_BOT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(p, 10f, 10f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(Palette.CYAN, 55)
        stroke.strokeWidth = 4f
        c.drawRoundRect(p, 11f, 11f, stroke)
        stroke.color = Palette.EDGE
        stroke.strokeWidth = 1.6f
        c.drawRoundRect(p, 10f, 10f, stroke)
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

    private fun drawDeckStatic(c: Canvas) {
        slots.forEach { slot ->
            val f = slot.frameRect
            val box = RectF(f.left + 4f, f.top + 4f, f.right - 4f, f.bottom - 4f)
            fill.shader = LinearGradient(
                box.left, box.top, box.left, box.bottom,
                intArrayOf(Palette.GLASS_TOP, 0xFF0B1E2F.toInt(), Palette.GLASS_BOT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(box, 12f, 12f, fill)
            fill.shader = null
            stroke.color = Palette.withAlpha(0xFF3E7CA8.toInt(), 210)
            stroke.strokeWidth = 2.4f
            c.drawRoundRect(box, 12f, 12f, stroke)

            // name plate: a dark bar inset at the top of the block
            val plate = RectF(box.left + 9f, box.top + 8f, box.right - 9f, box.top + NAME_PLATE_BOTTOM - 2f)
            fill.color = 0xFF0A1B2A.toInt()
            c.drawRoundRect(plate, 7f, 7f, fill)
            stroke.color = Palette.withAlpha(0xFF3E7CA8.toInt(), 170)
            stroke.strokeWidth = 1.6f
            c.drawRoundRect(plate, 7f, 7f, stroke)

            textPaint.typeface = Palette.labelType
            textPaint.textSize = 15f
            textPaint.letterSpacing = 0.06f
            // long names shrink to the plate instead of spilling over its edge
            val room = plate.width() - 12f
            val wide = textPaint.measureText(slot.module.short)
            if (wide > room) textPaint.textSize = 15f * room / wide
            textPaint.color = Palette.LABEL
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.isFakeBoldText = true
            c.drawText(slot.module.short, plate.centerX(), plate.centerY() + 5.5f, textPaint)
            textPaint.isFakeBoldText = false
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
            drawMixer(canvas)
            drawDeckGlow(canvas)
            drawDeckSwitches(canvas)
            drawGateStripDynamic(canvas)
            drawLegends(canvas)
            drawMeter(canvas)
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
            val cx = designW - 470f + i * 92f
            val color = colors[i]
            if (on) {
                fill.shader = RadialGradient(
                    cx, 1056f, 20f,
                    intArrayOf(Palette.withAlpha(color, 190), Palette.withAlpha(color, 0)),
                    null,
                    Shader.TileMode.CLAMP,
                )
                c.drawCircle(cx, 1056f, 20f, fill)
                fill.shader = null
            }
            fill.color = if (on) color else 0xFF20313F.toInt()
            c.drawCircle(cx, 1056f, 5.5f, fill)
        }
    }

    private fun drawLcdDynamic(c: Canvas) {
        val left = lcdRect.left + 18f
        val right = lcdRect.right - 18f
        val top = lcdRect.top
        val module = deckModules.first()
        val on = preset.isOn(module.id)

        drawText(c, "BANK %02d".format(bank), left, top + 40f, 13f, Palette.LCD_TEXT, Paint.Align.LEFT, spacing = 0.14f)
        drawText(
            c,
            if (presetActive) "PRESET ${preset.slotLabel}" else "PRESET OFF",
            right,
            top + 40f,
            13f,
            if (presetActive) Palette.LCD_TEXT else Palette.AMBER,
            Paint.Align.RIGHT,
            spacing = 0.14f,
        )
        drawText(
            c,
            fitText(if (presetActive) preset.name else "MANUAL MODE", right - left - 120f, 30f),
            left,
            top + 96f,
            31f,
            Palette.LCD_BRIGHT,
            Paint.Align.LEFT,
            spacing = 0.02f,
        )
        drawText(c, "%.0f BPM".format(preset.tempo), right, top + 92f, 17f, Palette.LCD_BRIGHT, Paint.Align.RIGHT, mono = true)

        // Two state blocks, exactly where the mockup puts them: the selected pedal and
        // the global block that colours the whole chain.
        val blockTop = top + 118f
        val blockBottom = top + 182f
        val split = left + (right - left) * 0.40f
        rect.set(left, blockTop, split - 6f, blockBottom)
        fill.color = if (on) Palette.withAlpha(Palette.CYAN, 26) else 0x33060F18
        c.drawRoundRect(rect, 5f, 5f, fill)
        stroke.color = if (on) Palette.withAlpha(Palette.LABEL, 200) else Palette.EDGE
        stroke.strokeWidth = 1.4f
        c.drawRoundRect(rect, 5f, 5f, stroke)
        drawText(c, module.short, rect.centerX(), blockTop + 24f, 13f, Palette.LCD_BRIGHT, Paint.Align.CENTER, spacing = 0.08f)
        drawText(
            c,
            if (on) "ON" else "OFF",
            rect.centerX(),
            blockTop + 44f,
            11f,
            if (on) Palette.CYAN else Palette.LCD_TEXT,
            Paint.Align.CENTER,
            spacing = 0.10f,
        )

        val global = Modules.byId("global")
        val globalOn = preset.isOn(global.id) || global.alwaysOn
        rect.set(split + 6f, blockTop, right, blockBottom)
        fill.shader = if (globalOn) {
            LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                intArrayOf(0xFFB77A18.toInt(), 0xFF7A4C06.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        } else {
            null
        }
        fill.color = if (globalOn) fill.color else 0x33060F18
        c.drawRoundRect(rect, 5f, 5f, fill)
        fill.shader = null
        stroke.color = if (globalOn) Palette.withAlpha(Palette.AMBER, 235) else Palette.EDGE
        stroke.strokeWidth = 1.4f
        c.drawRoundRect(rect, 5f, 5f, stroke)
        drawText(
            c,
            "GLOBAL",
            rect.centerX(),
            blockTop + 24f,
            13f,
            if (globalOn) Palette.LCD_BRIGHT else Palette.LCD_TEXT,
            Paint.Align.CENTER,
            spacing = 0.08f,
        )
        drawText(
            c,
            if (globalOn) "ON" else "OFF",
            rect.centerX(),
            blockTop + 44f,
            11f,
            if (globalOn) Palette.LCD_BRIGHT else Palette.LCD_TEXT,
            Paint.Align.CENTER,
            spacing = 0.10f,
        )

        drawText(
            c,
            "${module.short.lowercase()} : ${if (on) "GLOBAL" else "OFF"}",
            left,
            top + 212f,
            10f,
            Palette.LCD_TEXT,
            Paint.Align.LEFT,
            mono = true,
        )
        drawText(
            c,
            "$DECK_SLOTS PEDAL PER BANK · HALAMAN ${deckPage + 1}/${(Modules.PEDALS.size + DECK_SLOTS - 1) / DECK_SLOTS} · URUT ${preset.chainOrder.indexOfFirst { it == module.id } + 1}",
            left,
            top + 234f,
            9.5f,
            Palette.withAlpha(Palette.LCD_TEXT, 190),
            Paint.Align.LEFT,
            spacing = 0.08f,
        )

        // The chain read-out walks the preset order and is cut to fit beside PAGE.
        val chainText = "CHAIN ▸ " + preset.chainOrder
            .filter { preset.isOn(it) }
            .joinToString(" · ") { Modules.byId(it).short }
        drawText(
            c,
            fitText(chainText, right - left - 78f, 9.5f),
            left,
            top + 300f,
            9.5f,
            Palette.LCD_TEXT,
            Paint.Align.LEFT,
            mono = true,
        )
        drawText(c, "PAGE ${lcdPage + 1}/4", right, top + 300f, 9.5f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)
    }

    /** Plate, ticks and labels for the gate strip under POWER. */
    private fun drawGateStripStatic(c: Canvas) {
        val r = gateRect
        fill.shader = LinearGradient(
            r.left, r.top - 22f, r.left, r.bottom + 8f,
            intArrayOf(0xCC123049.toInt(), 0xCC081725.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(RectF(r.left - 8f, r.top - 22f, r.right + 8f, r.bottom + 8f), 9f, 9f, fill)
        fill.shader = null
        stroke.color = Palette.EDGE
        stroke.strokeWidth = 1.4f
        c.drawRoundRect(RectF(r.left - 8f, r.top - 22f, r.right + 8f, r.bottom + 8f), 8f, 8f, stroke)
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val step = r.width() / gate.primaryParams.size
        gate.primaryParams.forEachIndexed { i, param ->
            drawText(
                c,
                param.label,
                r.left + step * (i + 0.5f),
                r.top + 26f,
                9f,
                Palette.LABEL,
                Paint.Align.CENTER,
                spacing = 0.10f,
            )
        }
    }

    private fun drawGateStripDynamic(c: Canvas) {
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val step = gateRect.width() / gate.primaryParams.size
        gate.primaryParams.forEachIndexed { i, param ->
            val knob = knobs.firstOrNull { it.moduleIndex == Modules.indexOf(gate.id) && it.paramIndex == i } ?: return@forEachIndexed
            drawText(
                c,
                param.format(preset.value(gate.id, i)),
                gateRect.left + step * (i + 0.5f),
                knob.cy + knob.r + 20f,
                9.5f,
                Palette.LABEL,
                Paint.Align.CENTER,
                mono = true,
            )
        }
    }

    /**
     * One button per pedal, drawn as the stompbox of the mockup: a knurled metal collar,
     * a hex plate, the amber ring that lights when the pedal is on, a brushed dome in the
     * middle and a blue LED below it. Nothing else sits on the block.
     */
    private fun drawDeckSwitches(c: Canvas) {
        slots.forEach { slot ->
            val on = preset.isOn(slot.module.id)
            val b = slot.bodyRect
            val cx = b.centerX()
            val cy = b.centerY()
            val r = b.width() / 2f
            if (r <= 2f) return@forEach
            val f = slot.frameRect
            val rim = if (on) 255 else 105

            // the switch sits proud of the block: shadow, then the knurled collar
            fill.shader = null
            fill.color = 0x77000000
            c.drawCircle(cx, cy + r * 0.16f, r * 1.02f, fill)
            fill.shader = RadialGradient(
                cx - r * 0.30f, cy - r * 0.34f, r * 1.45f,
                intArrayOf(
                    Palette.withAlpha(0xFFF2F6F9.toInt(), rim),
                    Palette.withAlpha(0xFFB4BEC7.toInt(), rim),
                    Palette.withAlpha(0xFF77828C.toInt(), rim),
                    Palette.withAlpha(0xFF454F58.toInt(), rim),
                ),
                floatArrayOf(0f, 0.45f, 0.8f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r, fill)
            fill.shader = null
            // knurling: fine teeth around the whole circumference
            stroke.strokeWidth = 1.6f
            for (k in 0 until 132) {
                val ang = (k / 132f) * TWO_PI
                val kx = cos(ang)
                val ky = sin(ang)
                stroke.color = if (k % 2 == 0) {
                    Palette.withAlpha(0xFFFBFDFF.toInt(), rim / 2)
                } else {
                    Palette.withAlpha(0xFF12181D.toInt(), rim / 2)
                }
                c.drawLine(cx + kx * r * 0.90f, cy + ky * r * 0.90f, cx + kx * r * 0.995f, cy + ky * r * 0.995f, stroke)
            }
            stroke.color = Palette.withAlpha(0xFF2B333B.toInt(), rim)
            stroke.strokeWidth = 1.4f
            c.drawCircle(cx, cy, r * 0.995f, stroke)
            // groove between collar and plate
            fill.color = Palette.withAlpha(0xFF14191E.toInt(), rim)
            c.drawCircle(cx, cy, r * 0.87f, fill)

            // the hex plate the lamp ring runs around
            val plate = Path()
            val plateR = r * 0.84f
            for (k in 0 until 6) {
                val ang = Math.toRadians(30.0 + k * 60.0).toFloat()
                val px = cx + cos(ang) * plateR
                val py = cy + sin(ang) * plateR
                if (k == 0) plate.moveTo(px, py) else plate.lineTo(px, py)
            }
            plate.close()
            fill.shader = LinearGradient(
                cx, cy - plateR, cx, cy + plateR,
                intArrayOf(
                    Palette.withAlpha(0xFFF7FAFC.toInt(), rim),
                    Palette.withAlpha(0xFFC3CDD6.toInt(), rim),
                    Palette.withAlpha(0xFF848F99.toInt(), rim),
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawPath(plate, fill)
            fill.shader = null
            stroke.color = Palette.withAlpha(0xFF39424B.toInt(), rim)
            stroke.strokeWidth = 1.2f
            c.drawPath(plate, stroke)

            // the amber ring: the only light on the button, dead when the pedal is off
            val ringR = r * 0.70f
            if (on) {
                for (pass in 3 downTo 1) {
                    stroke.color = Palette.withAlpha(0xFFFF7A18.toInt(), 40 + pass * 12)
                    stroke.strokeWidth = r * 0.13f + pass * r * 0.10f
                    c.drawCircle(cx, cy, ringR, stroke)
                }
            }
            stroke.color = if (on) 0xFFFF8A1E.toInt() else Palette.withAlpha(0xFF4C3A20.toInt(), 190)
            stroke.strokeWidth = r * 0.13f
            c.drawCircle(cx, cy, ringR, stroke)
            if (on) {
                stroke.color = 0xFFFFCE86.toInt()
                stroke.strokeWidth = r * 0.045f
                c.drawCircle(cx, cy, ringR, stroke)
            }

            // brushed dome
            fill.shader = RadialGradient(
                cx - r * 0.14f, cy - r * 0.16f, r * 0.95f,
                intArrayOf(
                    Palette.withAlpha(0xFFFFFFFF.toInt(), rim),
                    Palette.withAlpha(0xFFE3EAEF.toInt(), rim),
                    Palette.withAlpha(0xFFB0BBC4.toInt(), rim),
                    Palette.withAlpha(0xFF6E7883.toInt(), rim),
                ),
                floatArrayOf(0f, 0.4f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r * 0.58f, fill)
            fill.shader = null
            // spun metal: faint concentric turns
            stroke.strokeWidth = 0.8f
            stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 16)
            for (k in 1..10) c.drawCircle(cx, cy, r * 0.58f * (k / 11f), stroke)
            stroke.color = Palette.withAlpha(0xFF39424B.toInt(), rim)
            stroke.strokeWidth = 1.3f
            c.drawCircle(cx, cy, r * 0.58f, stroke)

            // blue LED under the switch, bottom left of the block
            val lx = f.left + f.width() * 0.22f
            val ly = f.top + f.height() - 32f
            if (on) {
                fill.shader = RadialGradient(
                    lx, ly, r * 0.72f,
                    intArrayOf(
                        Palette.withAlpha(0xFF23E05C.toInt(), 150),
                        Palette.withAlpha(0xFF1FD652.toInt(), 70),
                        0x00000000,
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
                c.drawCircle(lx, ly, r * 0.72f, fill)
                fill.shader = null
            }
            fill.shader = RadialGradient(
                lx - 2.5f, ly - 2.5f, 9f,
                intArrayOf(
                    if (on) 0xFFEFFFF2.toInt() else 0xFF23303C.toInt(),
                    if (on) 0xFF2BE465.toInt() else 0xFF16202A.toInt(),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(lx, ly, 8f, fill)
            fill.shader = null
            stroke.color = if (on) Palette.withAlpha(0xFFFFFFFF.toInt(), 220) else 0xFF2C3A46.toInt()
            stroke.strokeWidth = 1.2f
            c.drawCircle(lx, ly, 8f, stroke)
        }
    }

    /** Chromed, knurled pedal switch: bright when the pedal is on, dull when bypassed. */
    private fun drawFootswitch(c: Canvas, cx: Float, cy: Float, r: Float, accent: Int, on: Boolean) {
        val alpha = if (on) 255 else 120
        fill.shader = null
        fill.color = 0x55000000
        c.drawOval(RectF(cx - r * 0.95f, cy + r * 0.45f, cx + r * 0.95f, cy + r * 1.15f), fill)
        if (on) {
            fill.shader = RadialGradient(
                cx, cy, r * 1.9f,
                intArrayOf(Palette.withAlpha(accent, 80), 0x00000000),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r * 1.9f, fill)
            fill.shader = null
        }
        fill.shader = RadialGradient(
            cx - r * 0.32f, cy - r * 0.38f, r * 1.35f,
            intArrayOf(
                Palette.withAlpha(0xFFF4F9FD.toInt(), alpha),
                Palette.withAlpha(0xFFB9C4CE.toInt(), alpha),
                Palette.withAlpha(0xFF6A747D.toInt(), alpha),
                Palette.withAlpha(0xFF2B3238.toInt(), alpha),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null
        // knurled rim: alternating light and dark spokes
        stroke.strokeWidth = 1.3f
        for (i in 0 until 44) {
            val a = (i / 44f) * TWO_PI
            val kx = cos(a)
            val ky = sin(a)
            stroke.color = if (i % 2 == 0) {
                Palette.withAlpha(0xFFF8FCFF.toInt(), alpha / 2)
            } else {
                Palette.withAlpha(0xFF10161B.toInt(), alpha / 2)
            }
            c.drawLine(
                cx + kx * r * 0.80f, cy + ky * r * 0.80f,
                cx + kx * r * 0.99f, cy + ky * r * 0.99f,
                stroke,
            )
        }
        stroke.color = Palette.withAlpha(0xFF0B1015.toInt(), alpha)
        stroke.strokeWidth = 1.2f
        c.drawCircle(cx, cy, r * 0.99f, stroke)
        fill.shader = RadialGradient(
            cx - r * 0.24f, cy - r * 0.30f, r * 0.95f,
            intArrayOf(
                Palette.withAlpha(0xFFFDFFFF.toInt(), alpha),
                Palette.withAlpha(0xFFCFD9E1.toInt(), alpha),
                Palette.withAlpha(0xFF8A949D.toInt(), alpha),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r * 0.60f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(0xFF39424B.toInt(), alpha)
        stroke.strokeWidth = 1.1f
        c.drawCircle(cx, cy, r * 0.60f, stroke)
        if (on) {
            stroke.color = Palette.withAlpha(accent, 210)
            stroke.strokeWidth = 2f
            c.drawCircle(cx, cy, r + 1.5f, stroke)
        }
    }

    private fun drawKnobs(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            val on = preset.isOn(module.id)
            knobs.filter { it.deckIndex == di }.forEach { knob ->
                val param = module.params[knob.paramIndex]
                drawKnob(c, knob, param.toNorm(preset.value(module.id, knob.paramIndex)), on, Palette.CYAN)
            }
        }
    }

    /** Ticks and captions are part of the pot block: a bypassed pedal shows neither. */
    private fun drawKnobTicksAndLabels(c: Canvas) {
        deckModules.forEachIndexed { di, module ->
            module.primaryParams.forEach { param ->
                val knob = knobs.firstOrNull { it.deckIndex == di && it.paramIndex == module.params.indexOf(param) }
                    ?: return@forEachIndexed
                val live = preset.isOn(module.id) || module.alwaysOn
                drawKnobTicks(c, knob)
                drawText(
                    c,
                    param.label,
                    knob.cx,
                    knob.cy + knob.r + 19f,
                    11f,
                    if (live) Palette.LABEL else Palette.LABEL_DIM,
                    Paint.Align.CENTER,
                    spacing = 0.06f,
                )
                drawText(
                    c,
                    param.format(preset.value(module.id, module.params.indexOf(param))),
                    knob.cx,
                    knob.cy + knob.r + 34f,
                    11f,
                    if (live) Palette.LABEL else Palette.LABEL_DIM,
                    Paint.Align.CENTER,
                    mono = true,
                )
            }
        }
    }

    /**
     * Per-plate state that changes at runtime: the ON/BYPASS pill in the header, the
     * little pedal drawing beside the pots, and - for a bypassed pedal - the veil that
     * says its controls are waiting, instead of replacing the pots with text.
     */
    /** Rebuilds the mixer blocks and their pots for the current scroll offset. */
    private fun layoutMixer() {
        knobs.removeAll { it.deckIndex >= 0 }
        mixerBlocks.clear()
        val view = mixerViewport
        val active = Modules.PEDALS.filter { preset.isOn(it.id) }
        var y = 0f
        active.forEach { module ->
            val block = MixerBlock(module, y)
            val cols = 3
            val rows = ((module.primaryParams.size + cols - 1) / cols).coerceAtLeast(1)
            val headerH = 32f
            val cellH = 108f
            val cellW = (view.width() - 12f) / cols
            block.height = headerH + rows * cellH + 8f
            block.pillRect.set(view.right - 74f, view.top + y + 6f, view.right - 8f, view.top + y + 28f)
            module.primaryParams.forEachIndexed { pi, param ->
                val cx = view.left + 6f + cellW * (pi % cols + 0.5f)
                val cy = view.top + y + headerH + cellH * (pi / cols + 0.5f) - mixerScroll
                // A pot scrolled out of the panel is not there, and must not answer a
                // drag that belongs to the pedalboard underneath.
                if (cy + 24f <= view.top || cy - 24f >= view.bottom) return@forEachIndexed
                knobs.add(KnobHit(0, Modules.indexOf(module.id), module.params.indexOf(param), cx, cy, 24f))
            }
            mixerBlocks.add(block)
            y += block.height + 10f
        }
        mixerContent = if (active.isEmpty()) 0f else y - 10f
        mixerScroll = mixerScroll.coerceIn(0f, maxScroll())
    }

    /** Where the mixer list sits, for tests and for the scroll keys. */
    val mixerScrollOffset: Float get() = mixerScroll

    private fun maxScroll(): Float = (mixerContent - mixerViewport.height()).coerceAtLeast(0f)

    /** Steps the mixer list by one block; the keys repeat while they are held. */
    private fun scrollMixer(direction: Int) {
        val step = mixerViewport.height() * 0.8f
        val next = (mixerScroll + direction * step).coerceIn(0f, maxScroll())
        if (next == mixerScroll) return
        mixerScroll = next
        layoutMixer()
        invalidate()
    }

    /**
     * ACTIVE PEDAL MIXER: the header counts the pedals that are on, and one block per
     * active pedal follows in board order. Nothing is drawn for a bypassed pedal, and the
     * list scrolls inside the panel when the blocks do not fit.
     */
    private fun drawMixer(c: Canvas) {
        val p = plateRect
        val active = Modules.PEDALS.count { preset.isOn(it.id) }
        drawText(
            c,
            "ACTIVE PEDAL MIXER",
            p.left + 16f,
            p.top + 32f,
            16f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.04f,
        )
        drawText(c, "ACTIVE: %02d".format(active), p.left + 16f, p.top + 54f, 9.5f, Palette.LCD_TEXT, Paint.Align.LEFT, mono = true)
        drawText(c, "MIXERS: %02d".format(active), p.left + 118f, p.top + 54f, 9.5f, Palette.LCD_TEXT, Paint.Align.LEFT, mono = true)
        fill.shader = null
        fill.color = if (active > 0) Palette.CYAN else 0xFF33414D.toInt()
        c.drawCircle(p.right - 22f, p.top + 24f, 5f, fill)
        if (active > 0) {
            fill.color = Palette.withAlpha(Palette.CYAN, 70)
            c.drawCircle(p.right - 22f, p.top + 24f, 10f, fill)
        }
        stroke.color = Palette.withAlpha(Palette.CYAN, 60)
        stroke.strokeWidth = 1f
        c.drawLine(p.left + 12f, p.top + 66f, p.right - 12f, p.top + 66f, stroke)

        if (active == 0) {
            drawText(
                c,
                "NO ACTIVE PEDAL",
                p.centerX(),
                mixerViewport.centerY(),
                12f,
                Palette.LABEL_DIM,
                Paint.Align.CENTER,
                spacing = 0.10f,
            )
            return
        }

        c.save()
        c.clipRect(mixerViewport)
        mixerBlocks.forEach { block -> drawMixerBlock(c, block) }
        c.restore()
        drawMixerScrollBar(c)
        drawMixerKeys(c)
    }

    private fun drawMixerBlock(c: Canvas, block: MixerBlock) {
        val view = mixerViewport
        val top = view.top + block.top - mixerScroll
        if (top > view.bottom || top + block.height < view.top) return
        val r = RectF(view.left, top, view.right, top + block.height)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF12304A.toInt(), 0xFF0A1D2E.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 8f, 8f, fill)
        fill.shader = null
        stroke.color = Palette.EDGE
        stroke.strokeWidth = 1.2f
        c.drawRoundRect(r, 8f, 8f, stroke)

        // header: pedal name and its ON pill
        drawText(
            c,
            block.module.short,
            r.left + 14f,
            top + 22f,
            12f,
            Palette.LABEL,
            Paint.Align.LEFT,
            spacing = 0.08f,
        )
        val pill = RectF(r.right - 74f, top + 6f, r.right - 8f, top + 28f)
        fill.shader = LinearGradient(
            pill.left, pill.top, pill.left, pill.bottom,
            intArrayOf(0xFFFF5A50.toInt(), 0xFFB3161C.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(pill, 11f, 11f, fill)
        fill.shader = null
        drawText(c, "ON", pill.centerX(), pill.centerY() + 4.5f, 10f, 0xFFFFFFFF.toInt(), Paint.Align.CENTER, spacing = 0.08f)
        stroke.color = Palette.withAlpha(Palette.CYAN, 50)
        stroke.strokeWidth = 1f
        c.drawLine(r.left + 10f, top + 32f, r.right - 10f, top + 32f, stroke)

        block.module.primaryParams.forEach { param ->
            val pi = block.module.params.indexOf(param)
            val knob = knobs.firstOrNull { it.moduleIndex == Modules.indexOf(block.module.id) && it.paramIndex == pi }
                ?: return@forEach
            drawKnob(c, knob, param.toNorm(preset.value(block.module.id, pi)), true, Palette.CYAN)
            val chipTop = knob.cy + knob.r + 7f
            val chipW = knob.r * 2f + 30f
            rect.set(knob.cx - chipW / 2f, chipTop, knob.cx + chipW / 2f, chipTop + 30f)
            fill.shader = null
            fill.color = 0xD9061119.toInt()
            c.drawRoundRect(rect, 4f, 4f, fill)
            drawText(c, param.label, knob.cx, chipTop + 12.5f, 9.5f, Palette.LABEL, Paint.Align.CENTER, spacing = 0.02f)
            drawText(
                c,
                param.format(preset.value(block.module.id, pi)),
                knob.cx,
                chipTop + 24.5f,
                10f,
                Palette.LCD_BRIGHT,
                Paint.Align.CENTER,
                mono = true,
            )
        }
    }

    /** The < > column: tap or hold to walk the blocks, dimmed at the ends of the list. */
    private fun drawMixerKeys(c: Canvas) {
        val up = navs.first { it.action == "mixerUp" }.rect
        val down = navs.first { it.action == "mixerDown" }.rect
        val canUp = mixerScroll > 0f
        val canDown = mixerScroll < maxScroll()
        listOf(Triple(up, true, canUp), Triple(down, false, canDown)).forEach { (r, isUp, enabled) ->
            fill.shader = null
            fill.color = if (enabled) 0xFF123049.toInt() else 0xFF0A1723.toInt()
            c.drawRoundRect(r, 6f, 6f, fill)
            stroke.color = if (enabled) Palette.withAlpha(Palette.CYAN, 220) else Palette.EDGE_DIM
            stroke.strokeWidth = 1.4f
            c.drawRoundRect(r, 6f, 6f, stroke)
            val cx = r.centerX()
            val cy = r.centerY()
            val s = 7f
            path.reset()
            if (isUp) {
                path.moveTo(cx, cy - s)
                path.lineTo(cx + s, cy + s * 0.7f)
                path.lineTo(cx - s, cy + s * 0.7f)
            } else {
                path.moveTo(cx, cy + s)
                path.lineTo(cx + s, cy - s * 0.7f)
                path.lineTo(cx - s, cy - s * 0.7f)
            }
            path.close()
            fill.color = if (enabled) Palette.CYAN else 0xFF3A4A58.toInt()
            c.drawPath(path, fill)
        }
    }

    /** A thin thumb on the right edge tells the player there is more than one screen. */
    private fun drawMixerScrollBar(c: Canvas) {
        val max = maxScroll()
        if (max <= 0f) return
        val view = mixerViewport
        val trackTop = view.top + 2f
        val trackBottom = view.bottom - 2f
        fill.color = Palette.withAlpha(0xFF0A1B2A.toInt(), 200)
        c.drawRoundRect(RectF(view.right - 5f, trackTop, view.right - 1f, trackBottom), 2f, 2f, fill)
        val h = (trackBottom - trackTop) * (view.height() / mixerContent)
        val y = trackTop + (trackBottom - trackTop - h) * (mixerScroll / max)
        fill.color = Palette.withAlpha(Palette.CYAN, 190)
        c.drawRoundRect(RectF(view.right - 5f, y, view.right - 1f, y + h), 2f, 2f, fill)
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
        val alpha = if (enabled) 255 else 120

        if (enabled) {
            fill.shader = RadialGradient(
                cx, cy, r + 22f,
                intArrayOf(Palette.withAlpha(accent, 120), Palette.withAlpha(accent, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r + 22f, fill)
            fill.shader = null
            stroke.color = Palette.withAlpha(accent, 210)
            stroke.strokeWidth = 3f
            c.drawCircle(cx, cy, r + 5f, stroke)
        }

        fill.color = Palette.withAlpha(0xFF04080C.toInt(), alpha)
        c.drawCircle(cx, cy, r + 3f, fill)

        // Brushed chrome: the light comes from the top left, so the highlight sits up
        // there and the bottom of the cap stays dark.
        fill.shader = RadialGradient(
            cx - r * 0.34f, cy - r * 0.42f, r * 1.75f,
            intArrayOf(
                Palette.withAlpha(0xFFF7FBFF.toInt(), alpha),
                Palette.withAlpha(0xFFCBD4DD.toInt(), alpha),
                Palette.withAlpha(0xFF8B959F.toInt(), alpha),
                Palette.withAlpha(0xFF444C55.toInt(), alpha),
            ),
            floatArrayOf(0f, 0.40f, 0.74f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        // knurled rim
        for (i in 0 until 44) {
            val a = Math.toRadians((i * 360.0 / 44))
            stroke.color = Palette.withAlpha(if (i % 2 == 0) 0xFF2A3138.toInt() else 0xFF9AA4AE.toInt(), alpha / 2)
            stroke.strokeWidth = 1f
            c.drawLine(
                cx + (cos(a) * (r - 3.5f)).toFloat(),
                cy + (sin(a) * (r - 3.5f)).toFloat(),
                cx + (cos(a) * (r - 0.5f)).toFloat(),
                cy + (sin(a) * (r - 0.5f)).toFloat(),
                stroke,
            )
        }

        fill.shader = RadialGradient(
            cx - r * 0.3f, cy - r * 0.35f, r * 1.2f,
            intArrayOf(Palette.withAlpha(0xFFE9F0F7.toInt(), alpha), Palette.withAlpha(0xFF7E8892.toInt(), alpha)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r * 0.74f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(0xFF39424B.toInt(), alpha)
        stroke.strokeWidth = 1.2f
        c.drawCircle(cx, cy, r * 0.74f, stroke)

        // travel ring: dark track, accent arc up to the current value
        rect.set(cx - r - 5f, cy - r - 5f, cx + r + 5f, cy + r + 5f)
        stroke.color = Palette.withAlpha(0xFF1B2B3A.toInt(), alpha)
        stroke.strokeWidth = 3.4f
        c.drawArc(rect, 135f, 270f, false, stroke)
        if (enabled) {
            stroke.color = Palette.withAlpha(accent, 240)
            stroke.strokeWidth = 3.4f
            c.drawArc(rect, 135f, 270f * norm, false, stroke)
        }

        val angle = Math.toRadians((135f + 270f * norm).toDouble())
        stroke.color = Palette.withAlpha(0xFF10171D.toInt(), alpha)
        stroke.strokeWidth = 3f
        stroke.strokeCap = Paint.Cap.ROUND
        c.drawLine(
            cx + (cos(angle) * (r * 0.24f)).toFloat(),
            cy + (sin(angle) * (r * 0.24f)).toFloat(),
            cx + (cos(angle) * (r * 0.66f)).toFloat(),
            cy + (sin(angle) * (r * 0.66f)).toFloat(),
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

            val panel = panels.getOrNull(mi) ?: return@forEachIndexed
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

    /** Neon halo around the knob of every pedal that is on, like the reference board. */
    /** ON pedals glow: an accent halo under the switch and a lit border on the block. */
    private fun drawDeckGlow(c: Canvas) {
        slots.forEach { slot ->
            if (!preset.isOn(slot.module.id)) return@forEach
            val b = slot.bodyRect
            if (b.width() <= 2f) return@forEach
            fill.shader = RadialGradient(
                b.centerX(), b.centerY(), b.width() * 0.95f,
                intArrayOf(Palette.withAlpha(0xFFFF8A1E.toInt(), 62), Palette.withAlpha(0xFFFF8A1E.toInt(), 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(RectF(b.left - 10f, b.top - 10f, b.right + 10f, b.bottom + 10f), 16f, 16f, fill)
            fill.shader = null
        }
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
                if (mixerViewport.contains(x, y)) {
                    scrollGrab = true
                    scrollMoved = false
                    scrollGrabY = y
                    scrollGrabStart = mixerScroll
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
                if (scrollGrab && dragKnob == null) {
                    val target = scrollGrabStart + (scrollGrabY - y)
                    if (abs(target - scrollGrabStart) > 3f) scrollMoved = true
                    if (scrollMoved) {
                        val clamped = target.coerceIn(0f, maxScroll())
                        if (clamped != mixerScroll) {
                            mixerScroll = clamped
                            layoutMixer()
                            invalidate()
                        }
                    }
                    return true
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
                if (scrollGrab) {
                    scrollGrab = false
                    if (!scrollMoved) {
                        // A tap that was not a scroll hits a block's ON pill: the pedal
                        // switches off and its block leaves the mixer.
                        val block = mixerBlocks.firstOrNull { b ->
                            val top = mixerViewport.top + b.top - mixerScroll
                            RectF(mixerViewport.left, top, mixerViewport.right, top + b.height).contains(x, y) &&
                                x > mixerViewport.right - 84f && y < top + 32f
                        }
                        if (block != null) {
                            selectPedal(block.module.id)
                            listener?.onFoot(
                                FootDef(block.module.id, FootKind.FX, block.module.short, moduleId = block.module.id, index = 0),
                            )
                        }
                    }
                    return true
                }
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
                    foot.foot.moduleId?.let { if (foot.foot.kind == FootKind.FX) selectPedal(it) }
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
                        nav.action == "mixerUp" -> scrollMixer(-1)
                        nav.action == "mixerDown" -> scrollMixer(1)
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
                scrollGrab = false
                scrollMoved = false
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

    /** Trims a fixed-width caption with an ellipsis instead of letting it run into its neighbour. */
    private fun fitText(text: String, maxWidth: Float, size: Float): String {
        textPaint.typeface = Palette.monoType
        textPaint.textSize = size
        if (textPaint.measureText(text) <= maxWidth) return text
        var cut = text.length
        while (cut > 4 && textPaint.measureText(text.substring(0, cut) + "…") > maxWidth) cut--
        return text.substring(0, cut) + "…"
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
