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
import android.graphics.PorterDuff
import android.graphics.PointF
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.altomedia.altomagic.CrashLog
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.audio.AudioSettings
import com.altomedia.altomagic.model.FootDef
import com.altomedia.altomagic.model.FootKind
import com.altomedia.altomagic.model.ModuleDef
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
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

        /** A vertical fader moved: [param] 0 is the input gain in dB, 1 the output volume in %. */
        fun onFader(param: Int, value: Float) = Unit

        /** A fader was released: give the finger a tick. */
        fun onFaderCommit() = Unit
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

    /** What the glass says while the unit is off; MainActivity names the missing cable. */
    var standbyHint: String = "TEKAN POWER UNTUK MENYALAKAN"
        set(value) {
            if (field == value) return
            field = value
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
        /** Finger radius; 0 means "the drawn radius plus the usual slop". */
        val hitR: Float = 0f,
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

    /** Height of the pedal name plate, measured from the top of a block. */
    private val NAME_PLATE_BOTTOM = 47f

    /** Deck index used by knobs that belong to the gate strip instead of a deck plate. */
    private val GATE_DECK = -1

    /** The seven gate pots, in the order the panel prints them (four, then three). */
    private val GATE_POT_ORDER = listOf(
        "threshold", "decay", "attack", "hold", "depth", "sens", "hysteresis",
    )

    /** Drawn radius of a gate pot, and the two row baselines inside the bay. */
    private val GATE_POT_R = 29f
    private val GATE_ROW_1 = 64f
    private val GATE_ROW_2 = 152f
    private val GATE_RAIL_H = 30f

    private val DECK_COLS = 10
    private val TWO_PI = (2.0 * Math.PI).toFloat()
    private val DECK_SLOTS = DECK_COLS * 2
    private val feet = ArrayList<FootHit>()
    private val navs = ArrayList<NavHit>()
    private val legends = ArrayList<LegendHit>()
    private val lcdRect = RectF()

    /** The display's bezel plate; [lcdRect] is the glass sunk inside it. */
    private val screenRect = RectF()
    private val plateRect = RectF()
    private val brandRect = RectF()
    private val pageRect = RectF()
    private val meterRect = RectF()
    private val inMeterRect = RectF()
    private val gateRect = RectF()
    /** Centre of each gate pot, in panel order, so a test can touch the real targets. */
    private val gatePots = ArrayList<PointF>()

    /** Where the gate pot [slot] sits; null before the first layout. */
    internal fun gatePotCentre(slot: Int): PointF? = gatePots.getOrNull(slot)

    /** Centre of the key [action], so a test can press the real target. */
    internal fun keyCentre(action: String): PointF? =
        navs.firstOrNull { it.action == action }?.let { PointF(it.rect.centerX(), it.rect.centerY()) }
    private val spectrumRect = RectF()

    /** Width of the dB scale gutter on the left of the graph; no bar enters it. */
    private val SCALE_GUTTER = 20f

    /**
     * One fader of the block: the groove, the column a finger owns and the value it eases
     * towards the preset's. [param] is the global block's param index.
     */
    private class Fader(val label: String, val param: Int, val min: Float, val max: Float, val unit: String) {
        val rect = RectF()
        val hit = RectF()
        var drag = false
        var shown = -1f

        fun text(value: Float): String =
            if (unit == "%") "%.0f%%".format(value) else "%.0f dB".format(value)

        /** The bare number beside the groove; dB gets an explicit plus on the way up. */
        fun scaleLabel(value: Float): String =
            if (unit == "%") "%.0f".format(value) else if (value <= 0f) "0" else "+%.0f".format(value)
    }

    private val outputFader = Fader("OUTPUT", 1, 0f, 100f, "%")
    private val gainFader = Fader("INPUT", 0, AudioSettings.MIN_GAIN, AudioSettings.MAX_GAIN, "dB")
    private val faders = listOf(outputFader, gainFader)

    private val spectrumValues = FloatArray(AudioEngine.SPECTRUM_VALUES)
    private val spectrumPath = Path()
    private var spectrumLive = false
    private var livePulse = 0f
    private var inPeak = 0f

    /** Preview bands for tests and for the render harness; null means the live engine. */
    internal var spectrumPreview: FloatArray? = null

    /** Preview meters: linear IN, OUT, peak and the reduction in dB; null is the engine. */
    internal var meterPreview: FloatArray? = null

    /** Preview of the gate lamp, so the pill paints without a running stream. */
    internal var gateOpenPreview: Boolean? = null

    /** Test hook: the hit rect of one panel key, in design units. */
    internal fun keyRect(action: String): RectF? =
        navs.firstOrNull { it.action == action }?.let { RectF(it.rect) }

    /** Test hook: the display's bezel plate and the glass sunk inside it. */
    internal fun screenFrames(): List<RectF> = listOf(RectF(screenRect), RectF(lcdRect))

    /** Every block that wears [drawModuleFrame], so a test can walk the panel. */
    internal fun blockFrames(): List<RectF> =
        listOf(RectF(plateRect), RectF(pageRect), RectF(brandRect)) +
            slots.map { RectF(it.frameRect) }

    private var scale = 1f
    /** Design-space width for the current screen: 1920 on 16:9, wider on tall phones. */
    private var designW = DESIGN_W
    private var offX = 0f
    private var offY = 0f
    private var staticLayer: Bitmap? = null
    private var staticAllocations = 0

    // The deck LEDs and the POWER halo never move, only their colour does, so the light
    // itself is rendered once per geometry and blitted after that. Before this they built
    // 40 RadialGradients a frame, which is what a slow phone feels as a stutter.
    private var ledOn: Bitmap? = null
    private var ledOff: Bitmap? = null
    private var ledHalf = 0f
    private var powerHalo: Bitmap? = null
    private var powerHaloRadius = 0f
    private var powerHaloHalf = 0f
    private var powerHaloTint = 0
    private val powerHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var switchOn: Bitmap? = null
    private var switchOff: Bitmap? = null
    private var glowArt: Bitmap? = null
    private var glowHalf = 0f
    private var artR = 0f
    private var artPad = 0f
    private val dstRect = RectF()
    private var drawFailureRecorded = false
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
    private var lastFrameAt = 0L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.labelType }
    private val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Palette.brandType }
    private val rect = RectF()
    private val path = Path()

    private val animator = object : Runnable {
        override fun run() {
            // The panel is the only thing ticking while the board is on screen, so it is
            // also what refreshes the meters and the spectrum. Everything below is timed
            // from the clock, not from the frame count, so a slower tick on an idle panel
            // moves the same amount per second.
            val now = SystemClock.uptimeMillis()
            val step = if (lastFrameAt == 0L) {
                1f
            } else {
                ((now - lastFrameAt).toFloat() / FRAME_MS).coerceIn(0.25f, 3f)
            }
            lastFrameAt = now
            AudioEngine.poll()
            spectrumLive = AudioEngine.running
            faders.forEach { fader ->
                val target = preset.value("global", fader.param).coerceIn(fader.min, fader.max)
                fader.shown = if (fader.shown < 0f) {
                    target
                } else {
                    fader.shown + (target - fader.shown) * min(1f, 0.35f * step)
                }
                if (abs(target - fader.shown) < 0.4f) fader.shown = target
            }
            livePulse = (livePulse + 0.09f * step) % TWO_PI
            if (powered) {
                invalidate()
            } else {
                // Standby is a still picture plus the lit switch: repainting the whole
                // panel thirty times a second for one LED is what drained the battery.
                invalidatePowerKey()
            }
            postDelayed(this, if (powered && AudioEngine.running) FRAME_MS else IDLE_FRAME_MS)
        }
    }

    /** Repaints only the POWER switch and its halo. */
    private fun invalidatePowerKey() {
        val key = navs.firstOrNull { it.action == "power" }
        if (key == null) {
            invalidate()
            return
        }
        val pad = powerHaloHalf + 6f
        invalidate(
            (offX + (key.rect.left - pad) * scale).toInt(),
            (offY + (key.rect.top - pad) * scale).toInt(),
            (offX + (key.rect.right + pad) * scale).toInt(),
            (offY + (key.rect.bottom + pad) * scale).toInt(),
        )
    }

    init {
        isClickable = true
        buildNoise()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameAt = 0L
        post(animator)
    }

    private fun startRepeat(action: String?) {
        stopRepeat()
        if (action != "presetPrev" && action != "presetNext") {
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

        // The mockup's five columns, kept as fractions of the design width so a 20:9
        // phone widens the picture instead of stretching it: pedal plate, menu stack,
        // display with its transport, page stack, brand and output cluster.
        val w = designW
        plateRect.set(w * 0.005f, 5f, w * 0.250f, 446f)
        brandRect.set(w * 0.800f, 5f, w - 10f, 446f)
        val navLeft = w * 0.257f
        val navRight = w * 0.384f
        val pageRight = w * 0.796f

        // The display block: a bezel plate with the glass sunk into it, the transport row
        // under the glass and the page keys beside it.
        val screenLeft = w * 0.387f
        val screenRight = w * 0.679f
        screenRect.set(screenLeft, 12f, screenRight, 352f)
        lcdRect.set(screenRect.left + 16f, screenRect.top + 16f, screenRect.right - 16f, screenRect.bottom - 16f)
        // The page block stops short of the brand head for the same reason it stops short
        // of the menu block: eight units of chassis keep both neon rails legible.
        // One middle block carries the display and the keys on both sides of it, so the
        // top row reads as three blocks - left, centre, right - not four.
        pageRect.set(navLeft - 6f, 5f, brandRect.left - 8f, 446f)

        // One key size for both stacks and the transport row: every button on the panel
        // is the same part, only its label changes.
        val keyW = 200f
        val keyH = 74f
        val keyGap = 26f

        // Preset transport: two arrows and OFF, inside the display block, under the glass.
        val transportTop = 364f
        val tLeft = lcdRect.left
        val tW = (lcdRect.right - tLeft) / 3f
        listOf("presetPrev", "presetOff", "presetNext").forEachIndexed { i, action ->
            val left = tLeft + tW * i
            navs.add(NavHit(action, RectF(left + 4f, transportTop, left + tW - 4f, transportTop + keyH)))
        }

        // TUNER and MENU on the left of the screen; POWER and the arrow pair on the
        // right - the switch sits at the top of the column, where a hardware unit puts it.
        // SAVE and PEDAL are gone by the owner's instruction, so rows 2 and 3 of the left
        // stack and row 3 of the right stack are held empty.
        val menuCx = (navLeft + navRight) / 2f
        val pageEdge = pageRight - 10f
        listOf(0 to "tuner", 1 to "menu").forEach { (row, action) ->
            val top = 40f + row * (keyH + keyGap)
            navs.add(NavHit(action, RectF(menuCx - keyW / 2f, top, menuCx + keyW / 2f, top + keyH)))
        }
        listOf(0 to "power", 1 to "deckStep").forEach { (row, action) ->
            val top = 40f + row * (keyH + keyGap)
            // The mains switch is the one key that is bigger than a key: it stands proud
            // of its row by POWER_OVERHANG on both sides, and its hit rect follows.
            val over = if (action == "power") POWER_OVERHANG else 0f
            navs.add(NavHit(action, RectF(pageEdge - keyW, top - over, pageEdge, top + keyH + over)))
        }

        // ---- master section inside the brand block: the head, the two ladders and the
        // gate deck. The gutters keep the ladders clear of their labels and values.
        val masterLeft = brandRect.left + 14f
        val masterRight = brandRect.right - 14f
        inMeterRect.set(masterLeft + 28f, 138f, masterRight - 48f, 156f)
        meterRect.set(masterLeft + 28f, 168f, masterRight - 48f, 186f)

        // The gate is the one always-on pedal a player reaches for mid-song, so its pots
        // get the biggest targets on the panel: seven of them, four on the top row and
        // three centred under them. The bay grew down to 442 to hold the second row; the
        // meter above it and the board below it did not move.
        gateRect.set(masterLeft, 204f, masterRight, 438f)
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        val gateIndex = Modules.indexOf(gate.id)
        navs.add(
            NavHit(
                "settings:${gate.id}",
                RectF(gateRect.right - 31f, gateRect.top + 5f, gateRect.right - 9f, gateRect.top + 29f),
            ),
        )
        val gateStep = gateRect.width() / 4f
        // A pot's finger area stops half a step short of its neighbour: four pots on a
        // 346-unit bay sit 86 apart, and the 24-unit slop would otherwise reach into the
        // next one and answer the wrong parameter.
        val gateHit = minOf(GATE_POT_R + 24f, gateStep * 0.5f - 2f)
        gatePots.clear()
        GATE_POT_ORDER.forEachIndexed { slot, paramId ->
            val row = if (slot < 4) 0 else 1
            val inRow = if (row == 0) slot else slot - 4
            val cx = gateRect.left + gateStep * (if (row == 0) inRow + 0.5f else inRow + 1f)
            val cy = gateRect.top + if (row == 0) GATE_ROW_1 else GATE_ROW_2
            val paramIndex = gate.params.indexOfFirst { it.id == paramId }
            if (paramIndex < 0) return@forEachIndexed
            gatePots.add(PointF(cx, cy))
            knobs.add(KnobHit(GATE_DECK, gateIndex, paramIndex, cx, cy, GATE_POT_R, gateHit))
        }

        // The left block carries the live spectrum and the volume fader; the pedal
        // mixer lives in its own popup.
        val plate = plateRect
        spectrumRect.set(plate.left + 16f, plate.top + 70f, plate.right - 156f, plate.bottom - 46f)
        faders.forEachIndexed { i, fader ->
            val cx = plate.right - 114f + i * 64f
            fader.rect.set(cx - 8f, plate.top + 88f, cx + 8f, plate.bottom - 100f)
            fader.hit.set(cx - 27f, fader.rect.top - 16f, cx + 27f, fader.rect.bottom + 16f)
        }

        // ---- the pedalboard header: PEDAL on the left, the deck tag in the middle and
        // nothing on the right. The board never pages: all twenty pedals are always up.

        // ---- the twenty blocks
        slots.clear()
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

    /** How many 1920x1080 bitmaps the static layer has allocated; the perf test reads it. */
    internal fun staticBitmapAllocations(): Int = staticAllocations

    /**
     * Drops the cached LED and halo art so the next frame paints them from code again. The
     * perf test renders both paths and compares them, which is what proves the cache did
     * not change a pixel.
     */
    internal fun dropCachedLightArt() {
        ledOn = null
        ledOff = null
        powerHalo = null
        powerHaloTint = 0
        powerHaloPaint.colorFilter = null
    }

    private fun renderStatic() {
        // The chassis pass paints every pixel of the design space, so a reused bitmap needs
        // no clear - and it saves the 8 MB allocation a preset or pedal change used to make.
        val width = designW.toInt().coerceAtLeast(1)
        val height = DESIGN_H.toInt().coerceAtLeast(1)
        val cached = staticLayer
        val bitmap = if (cached != null && !cached.isRecycled &&
            cached.width == width && cached.height == height
        ) {
            cached
        } else {
            staticAllocations++
            cached?.recycle()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
        val c = Canvas(bitmap)
        drawChassis(c)
        drawStrip(c)
        drawBlockFrames(c)
        drawLcdFrame(c)
        drawNavStatic(c)
        drawBrand(c)
        drawMeterFrame(c)
        drawGateStripStatic(c)
        drawPanelsStatic(c)
        drawSpectrumStatic(c)
        faders.forEach { drawFaderStatic(c, it) }
        drawDeckPager(c)
        drawDeckStatic(c)
        staticLayer = bitmap
        buildSwitchArt()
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
        // Every block wears the display's own frame, so the panel is one hardware family:
        // menu stack, page stack and the brand/master head.
        listOf(pageRect, brandRect).forEach { r -> drawModuleFrame(c, r) }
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
        // The strip ends with the unit's power lamp: green while the chain runs.
        val powerCx = designW - 470f + 4 * 92f
        val powerTint = if (powered) Palette.GREEN else Palette.RED
        if (powered) {
            fill.alpha = 255
            fill.shader = RadialGradient(
                powerCx, 1056f, 14f,
                intArrayOf(Palette.withAlpha(powerTint, 120), Palette.withAlpha(powerTint, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(powerCx, 1056f, 14f, fill)
            fill.shader = null
        }
        fill.color = powerTint
        c.drawCircle(powerCx, 1056f, 5.5f, fill)
        drawText(c, "POWER", powerCx + 10f, 1059f, 8f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)
    }

    /** An octagonal plate: the reference hardware cuts its corners at 45 degrees. */
    private fun chamfer(r: RectF, cut: Float): Path {
        val p = Path()
        p.moveTo(r.left + cut, r.top)
        p.lineTo(r.right - cut, r.top)
        p.lineTo(r.right, r.top + cut)
        p.lineTo(r.right, r.bottom - cut)
        p.lineTo(r.right - cut, r.bottom)
        p.lineTo(r.left + cut, r.bottom)
        p.lineTo(r.left, r.bottom - cut)
        p.lineTo(r.left, r.top + cut)
        p.close()
        return p
    }

    /**
     * The display, built like the reference artwork: a chamfered gunmetal bezel with panel
     * seams, a neon light pipe that runs blue on the left and magenta on the right, and a
     * deep blue-black glass sunk inside it. The glass rect is [lcdRect], the plate
     * [screenRect].
     */
    /**
     * The display's frame, worn by every block on the panel: a cast shadow, a dark body,
     * the neon light pipe (blue on the left, magenta on the right, three passes under a
     * white filament) and a gunmetal collar with a lit top lip and a dark seat. The
     * thicknesses scale with the block, so a 126-unit pedal cell and the 470-unit left
     * block read as the same hardware.
     */
    private fun drawModuleFrame(c: Canvas, r: RectF) {
        val m = minOf(r.width(), r.height())
        val cut = (m * 0.076f).coerceIn(9f, LCD_CHAMFER)
        val collar = (m * 0.024f).coerceIn(5f, 9f)
        val k = (m / 340f).coerceIn(0.55f, 1f)
        val plate = chamfer(r, cut)

        fill.color = 0x77000000
        c.drawPath(chamfer(RectF(r.left + 3f, r.top + 5f, r.right + 3f, r.bottom + 7f), cut), fill)
        fill.color = 0xFF070C12.toInt()
        c.drawPath(plate, fill)

        // Interior glass, one step below the collar.
        val inner = chamfer(
            RectF(r.left + collar, r.top + collar, r.right - collar, r.bottom - collar),
            (cut - collar).coerceAtLeast(4f),
        )
        fill.alpha = 255
        fill.shader = LinearGradient(
            r.left, r.top + collar, r.left, r.bottom - collar,
            intArrayOf(Palette.GLASS_TOP, 0xFF0A1B2A.toInt(), Palette.GLASS_BOT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawPath(inner, fill)
        fill.shader = null
        // Dark lip on top of the well, lit hairline at its bottom: the interior is sunk.
        stroke.color = 0xFF000000.toInt()
        stroke.strokeWidth = 2f
        c.drawPath(inner, stroke)
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 26)
        stroke.strokeWidth = 1f
        c.drawPath(
            chamfer(
                RectF(r.left + collar, r.top + collar, r.right - collar, r.bottom - collar - 1.5f),
                (cut - collar).coerceAtLeast(4f),
            ),
            stroke,
        )

        // Gunmetal collar: bright at the top lip, seated at the bottom.
        val collarPath = chamfer(
            RectF(r.left + collar * 0.5f, r.top + collar * 0.5f, r.right - collar * 0.5f, r.bottom - collar * 0.5f),
            cut - collar * 0.5f,
        )
        fill.shader = LinearGradient(
            0f, r.top, 0f, r.bottom,
            intArrayOf(Palette.GUNMETAL_HI, Palette.GUNMETAL, Palette.GUNMETAL_LO),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        stroke.shader = fill.shader
        stroke.strokeWidth = collar
        c.drawPath(collarPath, stroke)
        stroke.shader = null
        fill.shader = null

        // The light pipe, at the same three passes the display uses.
        fill.shader = LinearGradient(
            r.left, 0f, r.right, 0f,
            intArrayOf(
                Palette.NEON_BLUE, Palette.NEON_CYAN, Palette.NEON_INDIGO,
                Palette.NEON_VIOLET, Palette.NEON_MAGENTA,
            ),
            floatArrayOf(0f, 0.26f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        stroke.shader = fill.shader
        fill.shader = null
        stroke.strokeWidth = 11f * k
        stroke.alpha = 44
        c.drawPath(plate, stroke)
        stroke.alpha = 110
        stroke.strokeWidth = 5.5f * k
        c.drawPath(plate, stroke)
        stroke.alpha = 255
        stroke.strokeWidth = 2.2f * k
        c.drawPath(plate, stroke)
        stroke.shader = null
        stroke.color = 0xCCFFFFFF.toInt()
        stroke.strokeWidth = 1f * k
        stroke.alpha = 110
        c.drawPath(plate, stroke)
        stroke.alpha = 255

        // Two short seams on the collar corners, the machined detail the display has.
        stroke.color = 0x99000000.toInt()
        stroke.strokeWidth = 1.2f
        val reach = cut
        listOf(
            r.left + collar to r.top + collar,
            r.right - collar to r.top + collar,
            r.left + collar to r.bottom - collar,
            r.right - collar to r.bottom - collar,
        ).forEach { (cx, cy) ->
            val dx = if (cx < r.centerX()) 1f else -1f
            val dy = if (cy < r.centerY()) 1f else -1f
            c.drawLine(cx + dx * 2f, cy + dy * 2f, cx + dx * (reach - 2f), cy + dy * (reach - 2f), stroke)
        }
    }

    private fun drawLcdFrame(c: Canvas) {
        val s = screenRect
        val g = lcdRect
        val plate = chamfer(s, LCD_CHAMFER)
        val rail = chamfer(RectF(s.left + 3f, s.top + 3f, s.right - 3f, s.bottom - 3f), LCD_CHAMFER - 1f)

        // Cast shadow, then the dark body the light pipe sits on.
        fill.color = 0x77000000
        rect.set(s.left + 3f, s.top + 7f, s.right + 3f, s.bottom + 9f)
        c.drawPath(chamfer(rect, LCD_CHAMFER), fill)
        fill.color = 0xFF070C12.toInt()
        c.drawPath(plate, fill)

        // The light pipe: a wide halo under a bright filament, so the rail glows instead
        // of looking like a printed stripe. Blue at the left, magenta at the right.
        fill.shader = LinearGradient(
            s.left, 0f, s.right, 0f,
            intArrayOf(
                Palette.NEON_BLUE, Palette.NEON_CYAN, Palette.NEON_INDIGO,
                Palette.NEON_VIOLET, Palette.NEON_MAGENTA,
            ),
            floatArrayOf(0f, 0.26f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        stroke.shader = fill.shader
        stroke.strokeWidth = 11f
        stroke.alpha = 44
        c.drawPath(plate, stroke)
        stroke.alpha = 110
        stroke.strokeWidth = 5.5f
        c.drawPath(plate, stroke)
        stroke.alpha = 255
        stroke.strokeWidth = 2.2f
        c.drawPath(plate, stroke)
        stroke.strokeWidth = 1f
        stroke.color = 0xCCFFFFFF.toInt()
        stroke.shader = null
        stroke.alpha = 120
        c.drawPath(plate, stroke)
        stroke.alpha = 255

        // Bezel plate: gunmetal, lit along the top lip and dark at the seat.
        val bezel = chamfer(RectF(s.left + 9f, s.top + 9f, s.right - 9f, s.bottom - 9f), LCD_CHAMFER - 3f)
        fill.shader = LinearGradient(
            0f, s.top + 9f, 0f, s.bottom - 9f,
            intArrayOf(Palette.GUNMETAL_HI, Palette.GUNMETAL, Palette.GUNMETAL_LO),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawPath(bezel, fill)
        fill.shader = null
        stroke.shader = null
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 60)
        stroke.strokeWidth = 1.3f
        c.drawPath(bezel, stroke)
        stroke.color = 0xCC000000.toInt()
        stroke.strokeWidth = 1.4f
        rect.set(s.left + 9f, s.top + 9f, s.right - 9f, s.bottom - 9f)
        c.drawPath(chamfer(RectF(rect.left + 1.2f, rect.top + 1.2f, rect.right + 1.2f, rect.bottom + 1.2f), LCD_CHAMFER - 3f), stroke)

        // Panel seams: the moulding is split at the four corners and the two mid points,
        // which is what makes the plate read as machined rather than drawn.
        stroke.color = 0x99000000.toInt()
        stroke.strokeWidth = 1.2f
        val inset = 9f
        listOf(
            s.left + inset to s.top + inset,
            s.right - inset to s.top + inset,
            s.left + inset to s.bottom - inset,
            s.right - inset to s.bottom - inset,
        ).forEach { (cx, cy) ->
            val dx = if (cx < s.centerX()) 1f else -1f
            val dy = if (cy < s.centerY()) 1f else -1f
            c.drawLine(cx + dx * 3f, cy + dy * 3f, cx + dx * (LCD_CHAMFER - 2f), cy + dy * (LCD_CHAMFER - 2f), stroke)
        }
        c.drawLine(s.centerX(), s.top + inset, s.centerX(), s.top + inset + 5f, stroke)
        c.drawLine(s.centerX(), s.bottom - inset, s.centerX(), s.bottom - inset - 5f, stroke)
        c.drawLine(s.left + inset, s.centerY(), s.left + inset + 5f, s.centerY(), stroke)
        c.drawLine(s.right - inset, s.centerY(), s.right - inset - 5f, s.centerY(), stroke)

        // The well, one step down, with a dark lip on top and a lit one at the bottom.
        val well = chamfer(RectF(s.left + 15f, s.top + 15f, s.right - 15f, s.bottom - 15f), LCD_CHAMFER - 5f)
        fill.color = 0xFF04080D.toInt()
        c.drawPath(well, fill)
        stroke.color = 0xFF000000.toInt()
        stroke.strokeWidth = 2.4f
        c.drawPath(well, stroke)
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 26)
        stroke.strokeWidth = 1f
        c.drawPath(chamfer(RectF(s.left + 15f, s.top + 15f, s.right - 15f, s.bottom - 16.5f), LCD_CHAMFER - 5f), stroke)

        // Glass: deep blue-black, a soft sheen at the top, a vignette at the corners.
        val pane = chamfer(g, LCD_CHAMFER - 6f)
        fill.shader = LinearGradient(
            0f, g.top, 0f, g.bottom,
            intArrayOf(0xFF1A2A38.toInt(), 0xFF0C141D.toInt(), 0xFF05090E.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawPath(pane, fill)
        fill.shader = RadialGradient(
            g.centerX(), g.top + g.height() * 0.30f, g.width() * 0.72f,
            intArrayOf(0x332C4A63, 0x00000000),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawPath(pane, fill)
        fill.shader = null
        stroke.color = 0xE6000000.toInt()
        stroke.strokeWidth = 2.6f
        c.drawPath(pane, stroke)
        stroke.color = Palette.withAlpha(Palette.CYAN, 40)
        stroke.strokeWidth = 1f
        c.drawPath(chamfer(RectF(g.left + 1.5f, g.top + 1.5f, g.right - 1.5f, g.bottom - 1.5f), LCD_CHAMFER - 7f), stroke)

        // One diagonal reflection across the top left, clipped to the pane.
        c.save()
        c.clipPath(pane)
        fill.alpha = 255
        fill.shader = LinearGradient(
            g.left, g.top, g.left + g.width() * 0.62f, g.bottom,
            intArrayOf(0x1AFFFFFF, 0x00FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(g.left, g.top, g.right, g.bottom, fill)
        fill.shader = null
        fill.color = 0x0AFFFFFF
        c.drawRect(g.left, g.top, g.right, g.top + 20f, fill)
        c.restore()
    }

    private fun drawNavStatic(c: Canvas) {
        navs.filter { it.action in NAV_ACTIONS }.forEach { nav ->
            when (nav.action) {
                "power" -> drawPowerKey(c, nav.rect)
                "presetPrev" -> drawTransport(c, nav.rect, "◀")
                "presetOff" -> drawTransport(
                    c,
                    nav.rect,
                    if (presetActive) "ON" else "OFF",
                    accent = if (presetActive) 0xFF39E06A.toInt() else 0xFFE04B4B.toInt(),
                )
                "presetNext" -> drawTransport(c, nav.rect, "▶")
                "tuner" -> drawButton(c, nav.rect, "TUNER", accent = Palette.CYAN)
                "deckStep" -> drawDeckStepKey(c, nav.rect)
                else -> drawButton(c, nav.rect, navLabel(nav.action))
            }
        }
    }

    /**
     * POWER: a round push button, the way a real unit mounts its mains switch - a turned
     * aluminium dome with the glyph engraved into it and a channel around the rim that
     * carries the RGB LED. The dome is static; the LED ring is drawn live in
     * [drawPowerLed] because it cycles.
     */
    private fun drawPowerKey(c: Canvas, r: RectF) {
        val cx = r.centerX()
        val cy = r.centerY()
        val radius = powerRadius(r)
        fill.color = 0x8C000000.toInt()
        c.drawCircle(cx + 1.5f, cy + 7f, radius, fill)

        // The wall the button stands on: it is a push button, so it sits proud of the panel.
        fill.alpha = 255
        fill.shader = LinearGradient(
            0f, cy - radius, 0f, cy + radius + 6f,
            intArrayOf(Palette.SILVER_SIDE, 0xFF2B323A.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy + 5f, radius, fill)
        fill.shader = null

        // The dome: turned aluminium, lit from the top left.
        fill.shader = RadialGradient(
            cx - radius * 0.38f, cy - radius * 0.42f, radius * 1.55f,
            intArrayOf(Palette.SILVER_HI, Palette.SILVER, Palette.SILVER_LO, Palette.SILVER_SEAT),
            floatArrayOf(0f, 0.34f, 0.74f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, radius, fill)
        fill.shader = null

        // Spun-metal turns: concentric passes, which is what makes it read as turned metal.
        var turn = radius - 2f
        var light = true
        while (turn > 6f) {
            stroke.color = if (light) 0x14FFFFFF else 0x14101620
            stroke.strokeWidth = 1f
            c.drawCircle(cx, cy, turn, stroke)
            turn -= 2.4f
            light = !light
        }
        stroke.color = Palette.SILVER_EDGE
        stroke.strokeWidth = 1.4f
        c.drawCircle(cx, cy, radius, stroke)

        // The LED channel around the rim, sunk so the light sits inside the metal.
        stroke.color = 0xFF1A2128.toInt()
        stroke.strokeWidth = 6f
        c.drawCircle(cx, cy, radius - 4.5f, stroke)
        stroke.color = 0x66000000.toInt()
        stroke.strokeWidth = 1.2f
        c.drawCircle(cx, cy, radius - 1.6f, stroke)

        // Engraved glyph, centred in the dome: dark ink with a light lip under it. No
        // caption - the switch is the symbol, the way a hardware power button is.
        val glyph = radius * 0.33f
        stroke.color = 0x66FFFFFF
        stroke.strokeWidth = 3.4f
        rect.set(cx - glyph, cy - glyph * 0.86f, cx + glyph, cy + glyph * 1.14f)
        c.drawArc(rect, -62f, 304f, false, stroke)
        c.drawLine(cx, cy - glyph * 1.28f, cx, cy - glyph * 0.06f, stroke)
        stroke.color = Palette.ENGRAVE
        rect.set(cx - glyph, cy - glyph * 0.92f, cx + glyph, cy + glyph * 1.08f)
        c.drawArc(rect, -62f, 304f, false, stroke)
        c.drawLine(cx, cy - glyph * 1.34f, cx, cy - glyph * 0.12f, stroke)
    }

    /** Radius of the round POWER button, inscribed in its hit rect. */
    private fun powerRadius(r: RectF): Float = min(r.width(), r.height()) / 2f - 2f

    /** The clock the power lens animates against; tests pin it to sample the wheel. */
    internal var powerLedClock: Long? = null

    /**
     * The hue of the POWER lens: a full sweep of the wheel every [LED_CYCLE_MS] while the
     * chain runs. Powered down it stays a dim red, so the switch can still be found.
     */
    internal fun powerLedColor(atMillis: Long): Int {
        if (!powered) return Palette.RED
        val hue = (atMillis % LED_CYCLE_MS) / LED_CYCLE_MS.toFloat() * 360f
        return Color.HSVToColor(floatArrayOf(hue, 0.82f, 1f))
    }

    /** The same lens breathes, so it reads as a live LED rather than a painted dot. */
    internal fun powerLedPulse(atMillis: Long): Float {
        if (!powered) return 0.78f
        val phase = (atMillis % LED_CYCLE_MS) / LED_CYCLE_MS.toFloat() * 4f * PI.toFloat()
        return 0.62f + 0.38f * (0.5f + 0.5f * sin(phase))
    }

    /** POWER LED: the channel around the dome, lit by the cycling hue and breathing. */
    private fun drawPowerLed(c: Canvas) {
        val key = navs.firstOrNull { it.action == "power" } ?: return
        val at = powerLedClock ?: SystemClock.uptimeMillis()
        val tint = powerLedColor(at)
        val pulse = powerLedPulse(at)
        val cx = key.rect.centerX()
        val cy = key.rect.centerY()
        val radius = powerRadius(key.rect)
        val ring = radius - 4.5f

        // The halo spills onto the panel *around* the button, never across the dome. It is
        // a white annulus rendered once per geometry and tinted here, so a 30 fps LED costs
        // one blit instead of a new Path and a new RadialGradient every frame.
        val halo = powerHalo
        if (halo != null && !halo.isRecycled && abs(radius - powerHaloRadius) < 0.5f) {
            if (tint != powerHaloTint) {
                powerHaloTint = tint
                powerHaloPaint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            }
            powerHaloPaint.alpha = (pulse * 255f).toInt().coerceIn(0, 255)
            c.drawBitmap(halo, cx - powerHaloHalf, cy - powerHaloHalf, powerHaloPaint)
        } else {
            fill.alpha = 255
            fill.shader = RadialGradient(
                cx, cy, radius * 1.38f,
                intArrayOf(Palette.withAlpha(tint, (150 * pulse).toInt()), Palette.withAlpha(tint, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            val ring = Path()
            ring.addCircle(cx, cy, radius * 1.38f, Path.Direction.CW)
            ring.addCircle(cx, cy, radius + 0.5f, Path.Direction.CW)
            ring.fillType = Path.FillType.EVEN_ODD
            c.drawPath(ring, fill)
            fill.shader = null
        }

        stroke.color = Palette.withAlpha(tint, (255 * pulse).toInt().coerceIn(0, 255))
        stroke.strokeWidth = 3.4f
        c.drawCircle(cx, cy, ring, stroke)
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), (120 * pulse).toInt())
        stroke.strokeWidth = 1.1f
        c.drawCircle(cx, cy, ring, stroke)
    }

    /** A copy of [r], pulled in by [d] on every side. */
    private fun inset(r: RectF, d: Float): RectF =
        RectF(r.left + d, r.top + d, r.right - d, r.bottom - d)

    /**
     * A panel key: the display's frame in miniature - the same chamfered plate, the same
     * neon light pipe running blue to magenta, the same gunmetal collar - wrapped around a
     * raised machined-aluminium cap with dark engraved lettering. Every key on the panel is
     * this one part, so [buildGeometry] alone decides the size; [textSize] is the only
     * per-key difference besides the accent LED.
     */
    private fun drawKeycap(
        c: Canvas,
        r: RectF,
        label: String,
        accent: Int? = null,
        textSize: Float = 14f,
    ) {
        val cut = KEY_CHAMFER
        val plate = chamfer(r, cut)

        fill.color = 0x8C000000.toInt()
        rect.set(r.left + 1.5f, r.top + 5f, r.right + 2.5f, r.bottom + 7f)
        c.drawPath(chamfer(rect, cut), fill)

        // The dark body the light pipe sits on, then the rail itself: three passes, exactly
        // like the display's, so the family reads as one product.
        fill.alpha = 255
        fill.color = 0xFF070C12.toInt()
        c.drawPath(plate, fill)
        fill.shader = LinearGradient(
            r.left, 0f, r.right, 0f,
            intArrayOf(
                Palette.NEON_BLUE, Palette.NEON_CYAN, Palette.NEON_INDIGO,
                Palette.NEON_VIOLET, Palette.NEON_MAGENTA,
            ),
            floatArrayOf(0f, 0.26f, 0.52f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        stroke.shader = fill.shader
        stroke.strokeWidth = 8f
        stroke.alpha = 40
        c.drawPath(plate, stroke)
        stroke.alpha = 110
        stroke.strokeWidth = 4f
        c.drawPath(plate, stroke)
        stroke.alpha = 255
        stroke.strokeWidth = 1.8f
        c.drawPath(plate, stroke)
        stroke.shader = null
        stroke.alpha = 255

        // Gunmetal collar: the bezel, one step in from the rail.
        val collar = chamfer(inset(r, 4f), cut - 1.5f)
        fill.shader = LinearGradient(
            0f, r.top + 4f, 0f, r.bottom - 4f,
            intArrayOf(Palette.GUNMETAL_HI, Palette.GUNMETAL, Palette.GUNMETAL_LO),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawPath(collar, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 46)
        stroke.strokeWidth = 1f
        c.drawPath(collar, stroke)

        // The cap: machined aluminium, raised out of the collar.
        val cap = chamfer(inset(r, 8f), cut - 3f)
        fill.shader = LinearGradient(
            0f, r.top + 8f, 0f, r.bottom - 8f,
            intArrayOf(Palette.SILVER_HI, Palette.SILVER, Palette.SILVER_LO, Palette.SILVER_SEAT),
            floatArrayOf(0f, 0.28f, 0.70f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawPath(cap, fill)
        fill.shader = null

        c.save()
        c.clipPath(cap)
        // Brushed grain, a few faint horizontal passes.
        var grain = r.top + 10f
        var light = true
        while (grain < r.bottom - 8f) {
            fill.color = if (light) 0x0EFFFFFF else 0x0C1A2028
            c.drawRect(r.left, grain, r.right, grain + 1f, fill)
            grain += 3f
            light = !light
        }
        // A soft highlight across the upper third, the way a domed cap catches the light.
        fill.alpha = 255
        fill.shader = RadialGradient(
            r.left + r.width() * 0.35f, r.top + 9f, r.width() * 0.75f,
            intArrayOf(0x4DFFFFFF, 0x00FFFFFF),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(r, fill)
        fill.shader = null
        // Inner shade at the seat, so the cap reads as pressed metal.
        fill.shader = LinearGradient(
            0f, r.bottom - r.height() * 0.40f, 0f, r.bottom - 8f,
            intArrayOf(0x00101820, 0x3D101820),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(r, fill)
        fill.shader = null
        c.restore()

        if (accent != null) {
            fill.alpha = 255
            fill.shader = RadialGradient(
                r.left + 22f, r.centerY(), 28f,
                intArrayOf(Palette.withAlpha(accent, 70), Palette.withAlpha(accent, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawPath(cap, fill)
            fill.shader = null
        }

        // Bevel: light along the top and left of the cap, shadow along the bottom.
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 220)
        stroke.strokeWidth = 1.5f
        c.drawLine(r.left + 14f, r.top + 9.6f, r.right - 14f, r.top + 9.6f, stroke)
        stroke.color = 0xC03A424B.toInt()
        stroke.strokeWidth = 1.6f
        c.drawLine(r.left + 14f, r.bottom - 9.6f, r.right - 14f, r.bottom - 9.6f, stroke)
        stroke.color = Palette.SILVER_EDGE
        stroke.strokeWidth = 1.2f
        c.drawPath(cap, stroke)

        if (accent != null) {
            val lx = r.left + 22f
            fill.alpha = 255
            fill.shader = RadialGradient(
                lx, r.centerY(), 13f,
                intArrayOf(Palette.withAlpha(accent, 190), Palette.withAlpha(accent, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(lx, r.centerY(), 13f, fill)
            fill.shader = null
            fill.color = accent
            c.drawCircle(lx, r.centerY(), 4.2f, fill)
            fill.color = 0xB3FFFFFF.toInt()
            c.drawCircle(lx - 1.3f, r.centerY() - 1.3f, 1.5f, fill)
        }

        // Engraved lettering: dark ink with a light lip under it, as on machined metal.
        val cx = if (accent != null) r.centerX() + 10f else r.centerX()
        val baseline = r.centerY() + textSize * 0.36f
        drawText(c, label, cx, baseline + 1.2f, textSize, 0x66FFFFFF, Paint.Align.CENTER, spacing = 0.14f)
        drawText(c, label, cx, baseline, textSize, Palette.ENGRAVE, Paint.Align.CENTER, spacing = 0.14f)
    }

    /** Big preset transport key: the three buttons under the display. */
    private fun drawTransport(c: Canvas, r: RectF, label: String, accent: Int? = null) {
        drawKeycap(c, r, label, accent, textSize = 32f)
    }

    private fun navLabel(action: String): String = when (action) {
        "menu" -> "MENU"
        "tuner" -> "TUNER"
        else -> action.uppercase()
    }

    /**
     * The arrow pair: one keycap, a left arrow on its left half and a right arrow on its
     * right half. Tapping either half steps the selected pedal, which is what the owner
     * asked for in place of TEMPO - tap tempo is still on the TAP footswitch.
     */
    private fun drawDeckStepKey(c: Canvas, r: RectF) {
        drawKeycap(c, r, "", Palette.AMBER)
        textPaint.color = Palette.LABEL
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 30f
        val baseline = r.centerY() + 11f
        c.drawText("\u25C0", r.left + r.width() * 0.27f, baseline, textPaint)
        c.drawText("\u25B6", r.left + r.width() * 0.73f, baseline, textPaint)
        // A hairline between the halves says which half a finger is on.
        fill.color = 0x66102A3C
        c.drawRect(r.centerX() - 0.6f, r.top + 12f, r.centerX() + 0.6f, r.bottom - 12f, fill)
        fill.color = 0
    }

    private fun drawButton(c: Canvas, r: RectF, label: String, accent: Int? = null) {
        drawKeycap(c, r, label, accent, textSize = 20f)
    }

    /** The master section's head: the launcher artwork, the wordmark and the two chips. */
    private fun drawBrand(c: Canvas) {
        val b = brandRect
        val left = b.left + 14f
        val right = b.right - 14f
        rect.set(left, 10f, right, 112f)
        fill.shader = LinearGradient(
            left, 10f, left, 112f,
            intArrayOf(0xFF0E2438.toInt(), 0xFF071523.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(rect, 10f, 10f, fill)
        fill.shader = null
        // lit top lip and dark bottom lip: the plate reads as standing off the chassis
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 30)
        stroke.strokeWidth = 1.2f
        c.drawLine(left + 12f, 11.6f, right - 12f, 11.6f, stroke)
        stroke.color = 0xFF02080E.toInt()
        stroke.strokeWidth = 1.4f
        c.drawLine(left + 12f, 110.4f, right - 12f, 110.4f, stroke)
        stroke.color = Palette.EDGE_DIM
        stroke.strokeWidth = 1f
        c.drawRoundRect(rect, 10f, 10f, stroke)

        // The launcher artwork sits beside the wordmark so the panel wears the same logo
        // as the icon on the home screen.
        rect.set(left + 8f, 17f, left + 87f, 98f)
        if (!Logo.draw(c, context, rect)) {
            fill.color = 0xFF0E2337.toInt()
            c.drawRoundRect(rect, 12f, 12f, fill)
        }
        // One wordmark, never two: ALTOMAGIC is the brand. The badge is drawn with an
        // extrusion, a metal face and a cyan underglow so it reads as 3D hardware.
        drawWordmark(c, "ALTOMAGIC", RectF(left + 96f, 32f, right - 6f, 82f))
        fill.shader = LinearGradient(
            left + 96f, 0f, right, 0f,
            intArrayOf(Palette.CYAN, Palette.withAlpha(Palette.CYAN, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(left + 96f, 88f, right - 6f, 90f, fill)
        fill.shader = null
        drawText(
            c,
            "MULTI - PROCESSOR - GUITAR EFFECTS",
            left + 96f,
            103f,
            7.2f,
            Palette.LABEL_DIM,
            Paint.Align.LEFT,
            spacing = 0.08f,
        )

        drawChip(
            c,
            RectF(right - 74f, 16f, right - 8f, 32f),
            "v${com.altomedia.altomagic.BuildConfig.VERSION_NAME}",
            Palette.CYAN,
        )
        drawChip(c, RectF(right - 142f, 16f, right - 80f, 32f), "USB OTG", Palette.LABEL_DIM)
    }

    /**
     * The ALTOMAGIC wordmark as a 3D badge: black-weight letterforms over an extruded
     * depth, a brushed metal face, a specular bevel and a cyan underglow. The size is
     * fitted to [box] so a long word never runs into the version chips.
     */
    private fun drawWordmark(c: Canvas, text: String, box: RectF) {
        val p = brandPaint
        p.typeface = Palette.brandType
        p.textAlign = Paint.Align.LEFT
        p.letterSpacing = 0.06f
        p.style = Paint.Style.FILL
        p.shader = null
        p.clearShadowLayer()

        var size = box.height() * 0.92f
        p.textSize = size
        val room = box.width()
        val measured = p.measureText(text)
        if (measured > room && measured > 0f) {
            size *= room / measured
            p.textSize = size
        }
        val x = box.left
        val base = box.bottom - size * 0.06f
        val capTop = base - size * 0.74f
        val depth = maxOf(2f, size * 0.10f)

        // Extrusion: every copy drops a hair lower and darker, so the mark stands off the
        // plate the way a machined badge catches the light on its edge.
        val steps = 8
        for (i in steps downTo 1) {
            p.color = Palette.mix(0xFF1E5075.toInt(), 0xFF01080F.toInt(), (i - 1) / (steps - 1f))
            c.drawText(text, x, base + depth * i / steps, p)
        }

        // Cyan underglow: the neon the rest of the panel is lit with.
        p.color = Palette.withAlpha(Palette.CYAN, 120)
        p.setShadowLayer(size * 0.28f, 0f, size * 0.10f, Palette.withAlpha(Palette.CYAN, 160))
        c.drawText(text, x, base + depth * 0.3f, p)
        p.clearShadowLayer()

        // Face: a hot specular lip, brushed steel through the body, cyan at the foot.
        p.shader = LinearGradient(
            0f, capTop, 0f, base + depth,
            intArrayOf(
                0xFFFFFFFF.toInt(),
                0xFFEAF4FB.toInt(),
                0xFFC2D9E7.toInt(),
                0xFF87B4CB.toInt(),
                0xFF4E93B4.toInt(),
            ),
            floatArrayOf(0f, 0.16f, 0.52f, 0.84f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawText(text, x, base, p)
        p.shader = null

        // Bevel: a dark seat under the glyphs, then the lit chrome edge on top of them.
        p.style = Paint.Style.STROKE
        p.strokeWidth = maxOf(0.8f, size * 0.028f)
        p.color = 0x77010A12
        c.drawText(text, x, base + 0.9f, p)
        p.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 150)
        c.drawText(text, x, base - 0.9f, p)
        p.style = Paint.Style.FILL

        p.letterSpacing = 0f
    }

    /** A header chip: brushed plate, hairline edge and mono text. */
    private fun drawChip(c: Canvas, r: RectF, label: String, ink: Int) {
        fill.shader = LinearGradient(
            0f, r.top, 0f, r.bottom,
            intArrayOf(0xFF162C3E.toInt(), 0xFF081420.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(ink, 90)
        stroke.strokeWidth = 1f
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, stroke)
        drawText(c, label, r.centerX(), r.centerY() + 2.6f, 7f, ink, Paint.Align.CENTER, mono = true, spacing = 0.04f)
    }

    /** A recessed bay: dark gradient, a black lip at the top and a light one at the bottom. */
    private fun drawWell(c: Canvas, r: RectF, radius: Float) {
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF030B12.toInt(), 0xFF0B1E2D.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, radius, radius, fill)
        fill.shader = null
        stroke.color = 0x99000000.toInt()
        stroke.strokeWidth = 1.4f
        c.drawRoundRect(r, radius, radius, stroke)
        stroke.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 22)
        stroke.strokeWidth = 1f
        c.drawLine(r.left + radius, r.bottom - 1.2f, r.right - radius, r.bottom - 1.2f, stroke)
    }

    /**
     * The left block's furniture: title, live lamp, the recessed glass of the graph, its
     * dB grid and the frequency ticks. Painted once into the static layer, so the moving
     * bars are all that repaint on a tick.
     */
    private fun drawSpectrumStatic(c: Canvas) {
        val plate = plateRect
        val r = spectrumRect
        drawText(c, "SPECTRUM", plate.left + 16f, plate.top + 30f, 15f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.10f)
        drawText(
            c,
            "LIVE ANALYSER  ·  40 Hz – 16 kHz",
            plate.left + 16f,
            plate.top + 50f,
            8.5f,
            Palette.LABEL_DIM,
            Paint.Align.LEFT,
            mono = true,
        )
        stroke.color = Palette.withAlpha(Palette.CYAN, 45)
        stroke.strokeWidth = 1f
        c.drawLine(plate.left + 14f, plate.top + 60f, plate.right - 14f, plate.top + 60f, stroke)
        drawText(c, "LIVE", plate.left + 124f, plate.top + 30f, 8.5f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.14f)

        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.bottom,
            intArrayOf(0xFF04121B.toInt(), 0xFF061A26.toInt(), 0xFF020B12.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, 6f, 6f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(Palette.CYAN, 60)
        stroke.strokeWidth = 1.2f
        c.drawRoundRect(r, 6f, 6f, stroke)

        // dB grid across the plot, the numbers in a gutter the bars never reach
        val dbLabels = listOf("-12", "-24", "-36", "-48")
        dbLabels.forEachIndexed { i, label ->
            val y = r.top + r.height() * (i + 1) / (dbLabels.size + 1f)
            fill.color = 0x12FFFFFF
            c.drawRect(r.left + SCALE_GUTTER, y, r.right - 4f, y + 1f, fill)
            drawText(c, label, r.left + SCALE_GUTTER - 4f, y + 2.5f, 7f, 0x6EFFFFFF, Paint.Align.RIGHT, mono = true)
        }

        // frequency marks under the graph, spaced the way the bands are
        val top = 16000f
        listOf("60" to 60f, "250" to 250f, "1k" to 1000f, "4k" to 4000f, "10k" to 10000f).forEach { (label, hz) ->
            val t = ln(hz / 40f) / ln(top / 40f)
            val x = r.left + SCALE_GUTTER + (r.right - 2f - r.left - SCALE_GUTTER) * t
            fill.color = Palette.withAlpha(Palette.CYAN, 70)
            c.drawRect(x, r.bottom - 7f, x + 1f, r.bottom - 2f, fill)
            drawText(c, label, x, r.bottom + 13f, 7.5f, Palette.LABEL_DIM, Paint.Align.CENTER, mono = true)
        }
    }

    /** GATE OPEN and the compressor's gain reduction, under the gate pots. */
    /** A fader's groove and its scale; the cap and the fill move, so they are dynamic. */
    private fun drawFaderStatic(c: Canvas, fader: Fader) {
        val plate = plateRect
        val f = fader.rect
        val cx = f.centerX()
        drawText(c, fader.label, cx, plate.top + 74f, 8.5f, Palette.LABEL_DIM, Paint.Align.CENTER, spacing = 0.10f)
        fill.shader = LinearGradient(
            f.left, 0f, f.right, 0f,
            intArrayOf(0xFF02090E.toInt(), 0xFF0A2231.toInt(), 0xFF02090E.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(f, 8f, 8f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(Palette.CYAN, 40)
        stroke.strokeWidth = 1f
        c.drawRoundRect(f, 8f, 8f, stroke)
        for (i in 0..10) {
            val y = f.bottom - f.height() * i / 10f
            val long = i % 5 == 0
            stroke.color = if (long) Palette.withAlpha(Palette.CYAN, 130) else 0xFF2A3A46.toInt()
            stroke.strokeWidth = if (long) 1.4f else 1f
            c.drawLine(f.left - if (long) 13f else 8f, y, f.left - 4f, y, stroke)
        }
        drawText(c, fader.scaleLabel(fader.max), f.left - 17f, f.top + 4f, 6.5f, Palette.LABEL_DIM, Paint.Align.RIGHT, mono = true)
        drawText(c, fader.scaleLabel(fader.min), f.left - 17f, f.bottom + 1f, 6.5f, Palette.LABEL_DIM, Paint.Align.RIGHT, mono = true)
    }

    /** MASTER LEVEL's furniture: the two bays, their gutter labels and the dB scale. */
    private fun drawMeterFrame(c: Canvas) {
        drawText(c, "MASTER LEVEL", brandRect.left + 14f, 130f, 9.5f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.14f)
        listOf(inMeterRect to "IN", meterRect to "OUT").forEach { (bay, name) ->
            drawWell(c, bay, 4f)
            drawText(c, name, bay.left - 6f, bay.centerY() + 3f, 7.5f, Palette.LABEL_DIM, Paint.Align.RIGHT, spacing = 0.08f)
        }
        val labels = listOf("-60", "-48", "-36", "-24", "-12", "0")
        labels.forEachIndexed { i, label ->
            val x = meterRect.left + (meterRect.width() - 2f) * (i / (labels.size - 1f))
            drawText(c, label, x, meterRect.bottom + 12f, 7.5f, Palette.LABEL_DIM, Paint.Align.CENTER, mono = true)
        }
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

    /** The left block frame. It is deliberately empty: the pedal mixer lives in its popup. */
    private fun drawPanelsStatic(c: Canvas) {
        drawModuleFrame(c, plateRect)
    }

    private fun drawDeckStatic(c: Canvas) {
        slots.forEach { slot ->
            val f = slot.frameRect
            val box = RectF(f.left + 4f, f.top + 4f, f.right - 4f, f.bottom - 4f)
            drawModuleFrame(c, f)
            // name plate: a dark bar inset at the top of the block
            val plate = RectF(box.left + 9f, box.top + 8f, box.right - 9f, box.top + NAME_PLATE_BOTTOM - 2f)
            fill.color = 0xFF0A1B2A.toInt()
            c.drawRoundRect(plate, 7f, 7f, fill)
            stroke.color = Palette.withAlpha(0xFF3E7CA8.toInt(), 170)
            stroke.strokeWidth = 1.6f
            c.drawRoundRect(plate, 7f, 7f, stroke)

            textPaint.typeface = Palette.labelType
            textPaint.textSize = DECK_NAME_TEXT
            textPaint.letterSpacing = 0.06f
            // long names shrink to the plate instead of spilling over its edge
            val room = plate.width() - 10f
            val wide = textPaint.measureText(slot.module.short)
            if (wide > room) textPaint.textSize = DECK_NAME_TEXT * room / wide
            textPaint.color = Palette.LABEL
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.isFakeBoldText = true
            c.drawText(
                slot.module.short,
                plate.centerX(),
                plate.centerY() + textPaint.textSize * 0.36f,
                textPaint,
            )
            textPaint.isFakeBoldText = false
        }
    }

    // ------------------------------------------------------------ dynamic layer

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF2C343D.toInt())
        val depth = canvas.save()
        try {
            canvas.translate(offX, offY)
            canvas.scale(scale, scale)
            staticLayer?.let { canvas.drawBitmap(it, 0f, 0f, null) }
            // Standby keeps the whole panel on screen and usable; only the POWER tint says off.
            drawStatusDynamic(canvas)
            drawLcdDynamic(canvas)
            drawDeckGlow(canvas)
            drawDeckSwitches(canvas)
            drawGateStripDynamic(canvas)
            drawLegends(canvas)
            drawMeter(canvas)
            drawSpectrum(canvas)
            faders.forEach { drawFader(canvas, it) }
            drawBubble(canvas)
            drawPowerLed(canvas)
        } catch (error: Throwable) {
            // A draw that throws would close the app on the spot; record it once instead.
            if (!drawFailureRecorded) {
                drawFailureRecorded = true
                CrashLog.record(context, "onDraw", error)
            }
        } finally {
            canvas.restoreToCount(depth)
        }
    }

    /**
     * The unit powered down: the panel goes dark like real hardware, and only the switch
     * stays lit so it can be found and pressed again. Nothing here leaves the app.
     */
    private fun drawStandby(c: Canvas) {
        fill.color = 0xE604070C.toInt()
        c.drawRect(0f, 0f, designW, DESIGN_H, fill)
        drawPowerLed(c)
        // The unit's own screen says what to do next, the way a dark rig does.
        drawText(
            c,
            "STANDBY",
            lcdRect.centerX(),
            lcdRect.centerY() - 4f,
            30f,
            Palette.LCD_TEXT,
            Paint.Align.CENTER,
            spacing = 0.34f,
        )
        drawText(
            c,
            "TEKAN POWER UNTUK MENYALAKAN",
            lcdRect.centerX(),
            lcdRect.centerY() + 34f,
            15f,
            Palette.LCD_DIM,
            Paint.Align.CENTER,
            spacing = 0.16f,
        )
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

    /**
     * LCD text: the glass palette plus a phosphor glow, so the readout looks lit rather
     * than printed. The shadow layer is cleared afterwards, because [textPaint] is shared.
     */
    private fun drawLcdText(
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
        textPaint.setShadowLayer(size * 0.30f, 0f, 0f, Palette.withAlpha(color, 90))
        drawText(c, text, x, y, size, color, align, mono, spacing)
        textPaint.clearShadowLayer()
    }

    /** Width of a string in the LCD's own type, so icons can sit beside right-aligned ink. */
    private fun lcdWidth(text: String, size: Float, mono: Boolean = false, spacing: Float = 0f): Float {
        textPaint.typeface = if (mono) Palette.monoType else Palette.labelType
        textPaint.textSize = size
        textPaint.letterSpacing = spacing
        return textPaint.measureText(text)
    }

    /**
     * Fits [text] into [maxWidth] in the glass's own type: shrink the size first, only trim
     * as a last resort. `fitText` measures with the mono face, so it trimmed names that the
     * condensed face prints in full.
     */
    private fun lcdFit(text: String, maxWidth: Float, size: Float, minSize: Float = 24f,
                       mono: Boolean = false, spacing: Float = 0f): Pair<String, Float> {
        var s = size
        while (s > minSize && lcdWidth(text, s, mono, spacing) > maxWidth) s -= 1f
        if (lcdWidth(text, s, mono, spacing) <= maxWidth) return text to s
        var cut = text.length
        while (cut > 4 && lcdWidth(text.substring(0, cut) + "…", s, mono, spacing) > maxWidth) cut--
        return text.substring(0, cut) + "…" to s
    }

    /** A small status lamp: a lit core inside a faint ring, no chip or plate around it. */
    private fun drawLcdLamp(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        fill.alpha = 255
        fill.shader = RadialGradient(
            cx, cy, r * 3.2f,
            intArrayOf(Palette.withAlpha(color, 120), Palette.withAlpha(color, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(cx, cy, r * 3.2f, fill)
        fill.shader = null
        fill.color = Palette.withAlpha(color, 255)
        c.drawCircle(cx, cy, r, fill)
        fill.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 210)
        c.drawCircle(cx - r * 0.25f, cy - r * 0.25f, r * 0.42f, fill)
        fill.alpha = 255
    }

    /**
     * A metronome whose needle leans with the beat and whose body lights on the downbeat.
     * The phase comes from the preset tempo, so the display ticks with the patch.
     */
    private fun drawMetronome(c: Canvas, left: Float, cy: Float, size: Float, tempo: Float, lit: Boolean) {
        val beatMs = (60_000f / tempo.coerceIn(30f, 300f))
        val phase = (SystemClock.uptimeMillis() % beatMs.toLong()).toFloat() / beatMs
        val swing = 0.9f - phase * 1.8f
        val base = cy + size * 0.5f
        val apex = cy - size * 0.42f
        val ink = if (lit) Palette.LCD_TEXT else Palette.LCD_DIM
        stroke.shader = null
        stroke.color = ink
        stroke.strokeWidth = size * 0.09f
        c.drawLine(left, base, left + size * 0.5f, apex, stroke)
        c.drawLine(left + size * 0.5f, apex, left + size, base, stroke)
        c.drawLine(left + size * 0.16f, base, left + size * 0.84f, base, stroke)
        stroke.color = if (lit) Palette.LCD_ON else ink
        stroke.strokeWidth = size * 0.10f
        c.drawLine(
            left + size * 0.5f,
            base - size * 0.06f,
            left + size * 0.5f + swing * size * 0.36f,
            apex + size * 0.22f,
            stroke,
        )
        fill.color = if (lit) Palette.LCD_ON else Palette.LCD_DIM
        c.drawCircle(left + size * 0.5f + swing * size * 0.36f, apex + size * 0.20f, size * 0.07f, fill)
    }

    /** A link, for the signal chain: two interlocking arcs. */
    private fun drawChainLink(c: Canvas, left: Float, cy: Float, size: Float, color: Int) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = size * 0.14f
        rect.set(left, cy - size * 0.34f, left + size * 0.62f, cy + size * 0.34f)
        c.drawArc(rect, 40f, 280f, false, stroke)
        rect.set(left + size * 0.42f, cy - size * 0.34f, left + size * 1.04f, cy + size * 0.34f)
        c.drawArc(rect, 220f, 280f, false, stroke)
    }

    /** Three stacked leaves, the read-out's page marker. */
    private fun drawPageIcon(c: Canvas, left: Float, cy: Float, size: Float, color: Int) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = size * 0.12f
        for (i in 0..2) {
            val y = cy - size * 0.42f + i * size * 0.34f
            c.drawLine(left, y, left + size, y, stroke)
        }
    }

    /** A diamond marks the global block: the one stage no pedal order can move. */
    private fun drawDiamond(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val path = Path()
        path.moveTo(cx, cy - r)
        path.lineTo(cx + r, cy)
        path.lineTo(cx, cy + r)
        path.lineTo(cx - r, cy)
        path.close()
        fill.shader = null
        fill.alpha = 255
        fill.color = color
        c.drawPath(path, fill)
        fill.alpha = 255
    }

    /** A hairline separator: the read-out is ruled like a panel legend, never boxed. */
    private fun drawLcdRule(c: Canvas, left: Float, right: Float, y: Float) {
        stroke.shader = null
        stroke.strokeWidth = 1f
        stroke.color = Palette.withAlpha(Palette.LCD_TEXT, 70)
        c.drawLine(left, y, right, y, stroke)
        stroke.color = Palette.withAlpha(Palette.LCD_TEXT, 150)
        c.drawLine(left, y, left + (right - left) * 0.18f, y, stroke)
        stroke.alpha = 255
    }

    private fun drawLcdDynamic(c: Canvas) {
        val left = lcdRect.left + 26f
        val right = lcdRect.right - 26f
        val top = lcdRect.top
        val module = deckModules.first()
        val on = preset.isOn(module.id)
        val global = Modules.byId("global")
        val globalOn = preset.isOn(global.id) || global.alwaysOn

        // Header: the bank on the left, the slot on the right, each with its own lamp.
        drawLcdLamp(c, left + 4f, top + 37f, 4f, if (presetActive) Palette.LCD_ON else Palette.LCD_DIM)
        drawLcdText(c, "BANK %02d".format(bank), left + 18f, top + 43f, 17f, Palette.LCD_TEXT, spacing = 0.16f)
        val slotText = if (presetActive) "PRESET ${preset.slotLabel}" else "PRESET OFF"
        val slotInk = if (presetActive) Palette.LCD_ON else Palette.LCD_DIM
        drawLcdText(c, slotText, right, top + 43f, 17f, slotInk, Paint.Align.RIGHT, spacing = 0.16f)
        drawLcdLamp(
            c,
            right - lcdWidth(slotText, 17f, spacing = 0.16f) - 12f,
            top + 37f,
            3.4f,
            if (presetActive) Palette.LCD_ON else Palette.RED,
        )

        // The patch name is the biggest thing on the glass, and the tempo its counterweight.
        val name = if (presetActive) preset.name else "MANUAL MODE"
        val bpm = "%.0f".format(preset.tempo)
        val bpmUnit = lcdWidth("BPM", 13f, spacing = 0.12f)
        val bpmW = lcdWidth(bpm, 21f, mono = true)
        val metroCx = right - bpmUnit - bpmW - 78f
        val (titleText, titleSize) = lcdFit(name, metroCx - 26f - left, 36f, spacing = 0.02f)
        drawLcdText(c, titleText, left, top + 108f, titleSize, Palette.LCD_BRIGHT, spacing = 0.02f)
        drawLcdText(c, bpm, right - bpmUnit - 10f, top + 104f, 21f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)
        drawLcdText(c, "BPM", right, top + 104f, 13f, Palette.LCD_DIM, Paint.Align.RIGHT, spacing = 0.12f)
        drawMetronome(c, metroCx, top + 96f, 24f, preset.tempo, presetActive)

        drawLcdRule(c, left, right, top + 132f)

        // State row: lamps and words, the way a rack unit prints its status. No boxes.
        var x = left
        drawLcdLamp(c, x + 5f, top + 168f, 4.6f, if (on) Palette.LCD_ON else Palette.LCD_DIM)
        drawLcdText(c, module.short, x + 20f, top + 175f, 19f, if (on) Palette.LCD_BRIGHT else Palette.LCD_DIM, spacing = 0.10f)
        x += 20f + lcdWidth(module.short, 19f, spacing = 0.10f) + 12f
        drawLcdText(c, if (on) "ON" else "OFF", x, top + 175f, 15f, if (on) Palette.LCD_ON else Palette.LCD_DIM, spacing = 0.14f)
        x += lcdWidth("OFF", 15f, spacing = 0.14f) + 22f
        stroke.shader = null
        stroke.color = Palette.withAlpha(Palette.LCD_TEXT, 60)
        stroke.strokeWidth = 1f
        c.drawLine(x, top + 159f, x, top + 180f, stroke)
        x += 20f
        drawDiamond(c, x + 5f, top + 168f, 5.2f, if (globalOn) Palette.AMBER else Palette.LCD_DIM)
        drawLcdText(c, "GLOBAL", x + 20f, top + 175f, 19f, if (globalOn) Palette.LCD_BRIGHT else Palette.LCD_DIM, spacing = 0.10f)
        x += 20f + lcdWidth("GLOBAL", 19f, spacing = 0.10f) + 12f
        drawLcdText(c, if (globalOn) "ON" else "OFF", x, top + 175f, 15f, if (globalOn) Palette.LCD_ON else Palette.LCD_DIM, spacing = 0.14f)

        drawLcdRule(c, left, right, top + 188f)

        // Routing line: which pedal, where it sits, and which page of the board is up.
        val route = "%s › GLOBAL".format(module.short)
        drawLcdText(c, route, left, top + 222f, 14f, Palette.LCD_TEXT, mono = true)
        val pages = (Modules.PEDALS.size + DECK_SLOTS - 1) / DECK_SLOTS
        val deckInfo = "HALAMAN ${deckPage + 1}/$pages · URUT ${preset.chainOrder.indexOfFirst { it == module.id } + 1}"
        drawLcdText(c, deckInfo, right, top + 222f, 13f, Palette.withAlpha(Palette.LCD_TEXT, 190), Paint.Align.RIGHT, spacing = 0.08f)

        // Chain read-out: the link icon, then the pedals in the order they are heard.
        val chain = preset.chainOrder.filter { preset.isOn(it) }.joinToString(" › ") { Modules.byId(it).short }
        val pageText = "PAGE ${lcdPage + 1}/4"
        val pageW = lcdWidth(pageText, 14f, mono = true) + 34f
        drawChainLink(c, left, top + 262f, 16f, Palette.LCD_TEXT)
        val (chainText, chainSize) = lcdFit(chain, right - left - 28f - pageW, 14f, 11f, mono = true)
        drawLcdText(c, chainText, left + 28f, top + 267f, chainSize, Palette.LCD_TEXT, mono = true)
        drawPageIcon(c, right - pageW + 2f, top + 262f, 14f, Palette.LCD_DIM)
        drawLcdText(c, pageText, right, top + 267f, 14f, Palette.LCD_TEXT, Paint.Align.RIGHT, mono = true)

        // The glass's own output meter: one thin lit rule with its number, the way a
        // modern unit shows level - no box, no bar graph.
        val outLinear = meterPreview?.getOrNull(1) ?: AudioEngine.outLevel
        val level = AudioEngine.meterFraction(outLinear)
        val outDb = AudioEngine.linearToDb(outLinear)
        drawLcdText(c, "OUT", left, top + 294f, 11f, Palette.LCD_DIM, spacing = 0.16f)
        drawLcdText(
            c,
            "%.1f dB".format(outDb),
            right,
            top + 294f,
            11f,
            if (outDb > -1f) Palette.RED else Palette.LCD_TEXT,
            Paint.Align.RIGHT,
            mono = true,
        )
        val trackY = top + 300f
        fill.shader = null
        fill.alpha = 255
        fill.color = Palette.withAlpha(Palette.LCD_TEXT, 40)
        c.drawRect(left, trackY, right, trackY + 2f, fill)
        fill.alpha = 255
        if (level > 0.001f) {
            val lit = left + (right - left) * level
            // The translucent track left alpha 40 on the paint; a shader inherits it.
            fill.alpha = 255
            fill.shader = LinearGradient(
                left, 0f, right, 0f,
                intArrayOf(Palette.LCD_ON, Palette.LCD_TEXT, Palette.AMBER, Palette.RED),
                floatArrayOf(0f, 0.55f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRect(left, trackY - 0.5f, lit, trackY + 2.5f, fill)
            fill.shader = null
        }
        fill.alpha = 255
        stroke.alpha = 255
    }

    /** Plate, ticks and labels for the gate strip under POWER. */
    /** The gate deck: a recessed bay with its own rail, status pill, gear and pot labels. */
    private fun drawGateStripStatic(c: Canvas) {
        val r = gateRect
        drawWell(c, r, 12f)
        fill.shader = LinearGradient(
            r.left, r.top, r.left, r.top + GATE_RAIL_H,
            intArrayOf(0xFF0F2A3E.toInt(), 0x00122E42),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(
            RectF(r.left + 1.5f, r.top + 1.5f, r.right - 1.5f, r.top + GATE_RAIL_H),
            10f,
            10f,
            fill,
        )
        fill.shader = null
        drawText(c, "NOISE GATE", r.left + 13f, r.top + 15f, 10f, Palette.LABEL, Paint.Align.LEFT, spacing = 0.14f)
        drawText(
            c,
            "ALWAYS IN THE CHAIN",
            r.left + 13f,
            r.top + 26f,
            7f,
            Palette.LABEL_DIM,
            Paint.Align.LEFT,
            spacing = 0.08f,
        )
        // the status pill's socket; the dynamic layer fills it
        rect.set(r.right - 106f, r.top + 6f, r.right - 38f, r.top + 26f)
        fill.color = 0xFF061019.toInt()
        c.drawRoundRect(rect, 10f, 10f, fill)
        stroke.color = Palette.EDGE_DIM
        stroke.strokeWidth = 1f
        c.drawRoundRect(rect, 10f, 10f, stroke)
        drawSettingsButton(c, r, Modules.byId(Modules.ALWAYS_ON_ID), r.right - 20f, r.top + 16f)

        // gain-reduction rail along the bottom of the bay
        rect.set(r.left + 36f, r.bottom - 22f, r.right - 13f, r.bottom - 12f)
        fill.color = 0xFF061019.toInt()
        c.drawRoundRect(rect, 3f, 3f, fill)
        drawText(c, "GR", r.left + 13f, r.bottom - 13f, 7.5f, Palette.LABEL_DIM, Paint.Align.LEFT, spacing = 0.08f)
    }

    /** The gate's live face: knob values, the OPEN/CLOSED pill and the reduction bar. */
    private fun drawGateStripDynamic(c: Canvas) {
        val r = gateRect
        val gate = Modules.byId(Modules.ALWAYS_ON_ID)
        knobs.filter { it.deckIndex == GATE_DECK }.forEach { knob ->
            val param = gate.params.getOrNull(knob.paramIndex) ?: return@forEach
            drawKnob(c, knob, param.toNorm(preset.value(gate.id, knob.paramIndex)), true, Palette.CYAN)
            // The name and the value are painted here, not in the cached layer: the knob's
            // glow reaches 22 units past its rim and would wash them out.
            drawText(
                c,
                param.label,
                knob.cx,
                knob.cy + knob.r + 12f,
                10f,
                Palette.LABEL_DIM,
                Paint.Align.CENTER,
                spacing = 0.06f,
            )
            drawText(
                c,
                param.format(preset.value(gate.id, knob.paramIndex)),
                knob.cx,
                knob.cy + knob.r + 25f,
                11.5f,
                Palette.LABEL,
                Paint.Align.CENTER,
                mono = true,
            )
        }

        val open = gateOpenPreview ?: AudioEngine.gateOpen
        val ink = if (open) Palette.GREEN else Palette.RED
        val pill = RectF(r.right - 106f, r.top + 6f, r.right - 38f, r.top + 26f)
        fill.shader = LinearGradient(
            pill.left, pill.top, pill.left, pill.bottom,
            intArrayOf(Palette.withAlpha(ink, 70), Palette.withAlpha(ink, 16)),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(pill, 10f, 10f, fill)
        fill.shader = null
        stroke.color = Palette.withAlpha(ink, 150)
        stroke.strokeWidth = 1f
        c.drawRoundRect(pill, 10f, 10f, stroke)
        fill.shader = RadialGradient(
            pill.left + 11f, pill.centerY(), 11f,
            intArrayOf(Palette.withAlpha(ink, 210), 0x00000000),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawCircle(pill.left + 11f, pill.centerY(), 11f, fill)
        fill.shader = null
        fill.color = if (open) 0xFFC9FFDC.toInt() else 0xFFFFC4C4.toInt()
        c.drawCircle(pill.left + 11f, pill.centerY(), 3.2f, fill)
        drawText(
            c,
            if (open) "OPEN" else "CLOSED",
            pill.left + 19f,
            pill.centerY() + 2.8f,
            7.5f,
            ink,
            Paint.Align.LEFT,
            spacing = 0.10f,
        )

        // Gain reduction: it can never exceed 18 dB in the DSP, so the rail is 0..18.
        val gr = (meterPreview?.getOrNull(3) ?: AudioEngine.gainReductionDb).coerceIn(0f, 18f)
        val bay = RectF(r.left + 36f, r.bottom - 24f, r.right - 13f, r.bottom - 12f)
        val segments = 18
        val segW = bay.width() / segments
        for (i in 0 until segments) {
            val lit = gr / 18f * segments > i
            val x = bay.left + i * segW
            fill.color = when {
                lit && i >= segments - 4 -> Palette.RED
                lit -> Palette.AMBER
                else -> 0xFF14222E.toInt()
            }
            c.drawRoundRect(RectF(x + 0.8f, bay.top + 1f, x + segW - 0.8f, bay.bottom - 1f), 1.6f, 1.6f, fill)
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
            if (b.width() <= 2f) return@forEach
            val r = b.width() / 2f
            val art = if (on) switchOn else switchOff
            if (art != null && abs(r - artR) < 0.5f) {
                dstRect.set(b.left - artPad, b.top - artPad, b.right + artPad, b.bottom + artPad)
                c.drawBitmap(art, null, dstRect, null)
            } else {
                drawSwitch(c, b.centerX(), b.centerY(), r, on)
            }
            drawLed(c, slot.frameRect, r, on)
        }
    }

    /** Green with a halo when the pedal is live, dark and dead when it is bypassed. */
    private fun drawLed(c: Canvas, f: RectF, r: Float, on: Boolean) {
        val lx = f.left + f.width() * 0.22f
        val ly = f.top + f.height() - 32f
        val art = if (on) ledOn else ledOff
        if (art != null && !art.isRecycled && abs(r - artR) < 0.5f) {
            c.drawBitmap(art, lx - ledHalf, ly - ledHalf, null)
            return
        }
        drawLedInto(c, lx, ly, r, on)
    }

    /** The LED itself: a halo, a lit core and its rim, at ([lx], [ly]). */
    private fun drawLedInto(c: Canvas, lx: Float, ly: Float, r: Float, on: Boolean) {
        // A translucent colour left on the shared paint dims every shader after it - the
        // trap that hid the amber GLOBAL block twice. The LED art is built into a bitmap,
        // so it has to start from full alpha or the whole board reads dark.
        fill.alpha = 255
        stroke.alpha = 255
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

    /**
     * The metal of one button: knurled collar, hex plate, amber ring and brushed dome.
     * It only changes with the on/off state, so [buildSwitchArt] renders it twice per
     * geometry and every frame after that is a bitmap blit.
     */
    private fun drawSwitch(c: Canvas, cx: Float, cy: Float, r: Float, on: Boolean) {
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
    }

    /** Metal for both states, and the amber halo, rendered once per geometry. */
    private fun buildSwitchArt() {
        val first = slots.firstOrNull() ?: return
        val r = first.bodyRect.width() / 2f
        if (r <= 2f) return
        if (abs(r - artR) < 0.5f && switchOn != null && ledOn != null) return
        artR = r
        artPad = r * 0.20f
        val centre = r + artPad
        val size = (centre * 2f).toInt().coerceAtLeast(8)
        switchOn = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawSwitch(Canvas(it), centre, centre, r, true)
        }
        switchOff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawSwitch(Canvas(it), centre, centre, r, false)
        }
        glowHalf = r * 1.35f
        val glowSize = (glowHalf * 2f).toInt().coerceAtLeast(8)
        glowArt = Bitmap.createBitmap(glowSize, glowSize, Bitmap.Config.ARGB_8888).also { bmp ->
            val gc = Canvas(bmp)
            fill.shader = RadialGradient(
                glowHalf, glowHalf, glowHalf,
                intArrayOf(Palette.withAlpha(0xFFFF8A1E.toInt(), 70), Palette.withAlpha(0xFFFF8A1E.toInt(), 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            gc.drawCircle(glowHalf, glowHalf, glowHalf, fill)
            fill.shader = null
        }
        buildLedArt(r)
        buildPowerHaloArt()
    }

    /** One LED, both states, rendered once: halo, lit core and its rim. */
    private fun buildLedArt(r: Float) {
        ledHalf = max(r * 0.72f, 9.5f) + 1.5f
        val size = (ledHalf * 2f).toInt().coerceAtLeast(8)
        ledOn?.recycle()
        ledOff?.recycle()
        ledOn = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawLedInto(Canvas(it), ledHalf, ledHalf, r, true)
        }
        ledOff = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawLedInto(Canvas(it), ledHalf, ledHalf, r, false)
        }
    }

    /** The POWER halo: a white annulus the live layer tints and pulses, never a new Path. */
    private fun buildPowerHaloArt() {
        val key = navs.firstOrNull { it.action == "power" } ?: return
        val radius = powerRadius(key.rect)
        if (radius <= 2f) return
        powerHaloRadius = radius
        powerHaloHalf = radius * 1.38f
        val size = (powerHaloHalf * 2f).toInt().coerceAtLeast(8)
        powerHalo?.recycle()
        powerHalo = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bmp ->
            val gc = Canvas(bmp)
            val centre = powerHaloHalf
            fill.alpha = 255
            fill.shader = RadialGradient(
                centre, centre, centre,
                intArrayOf(0x96FFFFFF.toInt(), 0x00FFFFFF),
                null,
                Shader.TileMode.CLAMP,
            )
            val ring = Path()
            ring.addCircle(centre, centre, centre, Path.Direction.CW)
            ring.addCircle(centre, centre, radius + 0.5f, Path.Direction.CW)
            ring.fillType = Path.FillType.EVEN_ODD
            gc.drawPath(ring, fill)
            fill.shader = null
        }
    }

    /**
     * Per-plate state that changes at runtime: the ON/BYPASS pill in the header, the
     * little pedal drawing beside the pots, and - for a bypassed pedal - the veil that
     * says its controls are waiting, instead of replacing the pots with text.
     */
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
        }
    }

    /** Two live ladders with their peaks, plus the numeric readouts and the peak chip. */
    private fun drawMeter(c: Canvas) {
        val preview = meterPreview
        val inLinear = preview?.getOrNull(0) ?: AudioEngine.inLevel
        val outLinear = preview?.getOrNull(1) ?: AudioEngine.outLevel
        val peakLinear = preview?.getOrNull(2) ?: AudioEngine.peakLevel
        val inLevel = AudioEngine.meterFraction(inLinear)
        val outLevel = AudioEngine.meterFraction(outLinear)
        inPeak = max(inLevel, inPeak * 0.94f)
        val peak = AudioEngine.meterFraction(peakLinear)
        drawLadder(c, inMeterRect, inLevel, inPeak, 28)
        drawLadder(c, meterRect, outLevel, peak, 28)
        drawText(
            c,
            "%.1f".format(AudioEngine.linearToDb(inLinear)),
            inMeterRect.right + 42f,
            inMeterRect.centerY() + 3f,
            8.5f,
            levelInk(inLevel),
            Paint.Align.RIGHT,
            mono = true,
        )
        drawText(
            c,
            "%.1f".format(AudioEngine.linearToDb(outLinear)),
            meterRect.right + 42f,
            meterRect.centerY() + 3f,
            8.5f,
            levelInk(outLevel),
            Paint.Align.RIGHT,
            mono = true,
        )
        drawText(c, "PEAK", brandRect.right - 76f, 138f, 7.5f, Palette.LABEL_DIM, Paint.Align.RIGHT, spacing = 0.10f)
        drawText(
            c,
            "%.1f dB".format(AudioEngine.linearToDb(peakLinear)),
            brandRect.right - 14f,
            138f,
            9f,
            levelInk(peak),
            Paint.Align.RIGHT,
            mono = true,
        )
    }

    /** One LED ladder: dark sockets, lit segments with a hot core and a falling peak tick. */
    private fun drawLadder(c: Canvas, r: RectF, level: Float, peak: Float, segments: Int) {
        val segW = r.width() / segments
        for (i in 0 until segments) {
            val x = r.left + i * segW
            val left = x + 0.8f
            val right = x + segW - 0.8f
            val lit = level * segments > i + 0.02f
            val t = i / (segments - 1f)
            val ink = when {
                t > 0.92f -> Palette.RED
                t > 0.74f -> Palette.AMBER
                else -> Palette.GREEN
            }
            rect.set(left, r.top + 2.4f, right, r.bottom - 2.4f)
            if (lit) {
                // bloom under the die, then a glassy core so the LED reads as lit
                fill.color = Palette.withAlpha(ink, 74)
                c.drawRoundRect(RectF(rect.left - 1.2f, rect.top - 1.2f, rect.right + 1.2f, rect.bottom + 1.2f), 2.8f, 2.8f, fill)
                fill.shader = LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    intArrayOf(0xFFF2FFF9.toInt(), ink, Palette.withAlpha(ink, 200)),
                    floatArrayOf(0f, 0.46f, 1f),
                    Shader.TileMode.CLAMP,
                )
                c.drawRoundRect(rect, 1.8f, 1.8f, fill)
                fill.shader = null
            } else {
                fill.color = 0xFF12202C.toInt()
                c.drawRoundRect(rect, 1.8f, 1.8f, fill)
                fill.color = 0x14FFFFFF
                c.drawRect(rect.left, rect.top, rect.right, rect.top + 0.9f, fill)
            }
        }
        if (peak > 0.001f) {
            val px = r.left + r.width() * peak.coerceIn(0f, 1f)
            fill.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 235)
            c.drawRect(px - 1.1f, r.top + 1f, px + 1.1f, r.bottom - 1f, fill)
        }
    }

    /** Green while it is safe, amber near the top, red at the clip point. */
    private fun levelInk(fraction: Float): Int = when {
        fraction > 0.92f -> Palette.RED
        fraction > 0.74f -> Palette.AMBER
        fraction > 0.01f -> Palette.GREEN
        else -> Palette.LABEL_DIM
    }

    /** Neon halo around the knob of every pedal that is on, like the reference board. */
    /** ON pedals glow: an accent halo under the switch and a lit border on the block. */
    /**
     * The live graph: a glass bar per band, a smooth curve over their tops and a cap that
     * falls behind each peak. The bars are tinted by their own level so a quiet band still
     * reads as a bar instead of vanishing into the floor.
     */
    private fun drawSpectrum(c: Canvas) {
        val plate = plateRect
        val r = spectrumRect
        val pulse = 0.55f + 0.45f * sin(livePulse)
        val lampX = plate.left + 114f
        val lampY = plate.top + 22f
        if (spectrumLive && AudioEngine.running) {
            fill.color = Palette.withAlpha(Palette.CYAN, (70 + 110 * pulse).toInt().coerceIn(0, 255))
            c.drawCircle(lampX, lampY, 8f, fill)
            fill.color = Palette.CYAN
            c.drawCircle(lampX, lampY, 3.2f, fill)
        } else {
            fill.color = 0xFF2A3A46.toInt()
            c.drawCircle(lampX, lampY, 3.2f, fill)
        }
        if (r.width() <= 8f || r.height() <= 8f) return

        val bands = AudioEngine.SPECTRUM_BANDS
        val preview = spectrumPreview
        val got = if (preview != null) {
            preview.copyInto(spectrumValues, 0, 0, min(preview.size, AudioEngine.SPECTRUM_VALUES))
            AudioEngine.SPECTRUM_VALUES
        } else {
            AudioEngine.readSpectrum(spectrumValues)
        }
        if (got < AudioEngine.SPECTRUM_VALUES) {
            // Nothing is running: let the last frame fall away instead of snapping to zero.
            for (i in 0 until AudioEngine.SPECTRUM_VALUES) spectrumValues[i] *= 0.92f
        }

        val left0 = r.left + SCALE_GUTTER
        val plotW = (r.right - 2f - left0).coerceAtLeast(8f)
        val slot = plotW / bands
        val barW = (slot - 2.6f).coerceAtLeast(1.6f)
        val saved = c.save()
        c.clipRect(left0, r.top + 2f, r.right - 2f, r.bottom - 2f)

        for (i in 0 until bands) {
            val v = spectrumValues[i].coerceIn(0f, 1f)
            if (v <= 0.004f) continue
            val h = r.height() * v
            val left = left0 + i * slot + (slot - barW) / 2f
            fill.color = levelColor(v)
            c.drawRoundRect(left, r.bottom - h, left + barW, r.bottom, 1.6f, 1.6f, fill)
            // a lit tip, the detail that makes the bar read as lit glass
            fill.color = Palette.withAlpha(0xFFFFFFFF.toInt(), (90 + 140 * v).toInt().coerceIn(0, 255))
            c.drawRect(left, r.bottom - h, left + barW, r.bottom - h + 2.2f, fill)
        }

        // the curve: cubic segments through the band tops keep it soft, never spiky
        spectrumPath.reset()
        var prevX = left0 + slot / 2f
        var prevY = r.bottom - r.height() * spectrumValues[0].coerceIn(0f, 1f)
        spectrumPath.moveTo(left0, prevY)
        spectrumPath.lineTo(prevX, prevY)
        for (i in 1 until bands) {
            val x = left0 + (i + 0.5f) * slot
            val y = r.bottom - r.height() * spectrumValues[i].coerceIn(0f, 1f)
            val mid = (prevX + x) / 2f
            spectrumPath.cubicTo(mid, prevY, mid, y, x, y)
            prevX = x
            prevY = y
        }
        spectrumPath.lineTo(r.right - 2f, prevY)
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.color = Palette.withAlpha(Palette.CYAN, 48)
        stroke.strokeWidth = 7f
        c.drawPath(spectrumPath, stroke)
        stroke.color = Palette.withAlpha(0xFFCFF8FF.toInt(), 225)
        stroke.strokeWidth = 2.2f
        c.drawPath(spectrumPath, stroke)
        stroke.strokeCap = Paint.Cap.BUTT

        // peak caps
        for (i in 0 until bands) {
            val p = spectrumValues[bands + i].coerceIn(0f, 1f)
            if (p <= 0.01f) continue
            val y = r.bottom - r.height() * p
            val left = left0 + i * slot + (slot - barW) / 2f
            fill.color = Palette.withAlpha(0xFFFFFFFF.toInt(), 210)
            c.drawRect(left, y - 1.6f, left + barW, y, fill)
        }
        c.restoreToCount(saved)
    }

    /** Deep teal through cyan to a white-hot tip, so level reads as temperature. */
    private fun levelColor(v: Float): Int {
        val t = v.coerceIn(0f, 1f)
        return if (t > 0.82f) {
            mixColor(Palette.CYAN, 0xFFD9FEFF.toInt(), (t - 0.82f) / 0.18f)
        } else {
            mixColor(0xFF0B3D52.toInt(), Palette.CYAN, t / 0.82f)
        }
    }

    private fun mixColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * f).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt(),
        )
    }

    /** A fader: a lit column, a brushed cap and the number under it. */
    private fun drawFader(c: Canvas, fader: Fader) {
        val f = fader.rect
        if (f.height() <= 8f) return
        val cx = f.centerX()
        if (fader.shown < 0f) fader.shown = preset.value("global", fader.param)
        val value = fader.shown.coerceIn(fader.min, fader.max)
        val span = (fader.max - fader.min).coerceAtLeast(0.001f)
        val capY = f.bottom - f.height() * ((value - fader.min) / span)

        if (capY < f.bottom - 1f) {
            rect.set(f.left + 3f, capY, f.right - 3f, f.bottom - 1f)
            fill.shader = LinearGradient(
                0f, capY, 0f, f.bottom,
                intArrayOf(Palette.withAlpha(Palette.CYAN, 200), Palette.withAlpha(Palette.CYAN, 26)),
                null,
                Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(rect, 5f, 5f, fill)
            fill.shader = null
        }

        if (fader.drag) {
            stroke.color = Palette.withAlpha(Palette.CYAN, 90)
            stroke.strokeWidth = 7f
            rect.set(cx - 23f, capY - 13f, cx + 23f, capY + 13f)
            c.drawRoundRect(rect, 8f, 8f, stroke)
        }
        rect.set(cx - 21f, capY - 11f, cx + 21f, capY + 11f)
        fill.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(0xFFF0F5FA.toInt(), 0xFFA8B4C0.toInt(), 0xFF4C5762.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(rect, 6f, 6f, fill)
        fill.shader = null
        stroke.color = 0xFF0A0B0D.toInt()
        stroke.strokeWidth = 1.4f
        c.drawRoundRect(rect, 6f, 6f, stroke)
        stroke.color = 0xFF39424B.toInt()
        stroke.strokeWidth = 1.2f
        c.drawLine(rect.left + 6f, capY, rect.right - 6f, capY, stroke)

        drawText(c, fader.text(value), cx, f.bottom + 40f, 12f, Palette.CYAN, Paint.Align.CENTER, mono = true)
    }

    private fun drawDeckGlow(c: Canvas) {
        val art = glowArt ?: return
        slots.forEach { slot ->
            if (!preset.isOn(slot.module.id)) return@forEach
            val b = slot.bodyRect
            if (b.width() <= 2f || abs(b.width() / 2f - artR) >= 0.5f) return@forEach
            dstRect.set(b.centerX() - glowHalf, b.centerY() - glowHalf, b.centerX() + glowHalf, b.centerY() + glowHalf)
            c.drawBitmap(art, null, dstRect, null)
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
        val x = (event.x - offX) / scale
        val y = (event.y - offY) / scale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val fader = faders.firstOrNull { it.hit.contains(x, y) }
                if (fader != null) {
                    fader.drag = true
                    setFaderAt(fader, y)
                    return true
                }
                // A key always wins over a pot. The gate chevron sits in the rail beside
                // the last pot of the top row, and the corner of its hit box falls inside
                // that pot's finger radius: without this rule the chip could never open
                // the console.
                val onKey = navs.any { it.rect.contains(x, y) }
                val knob = if (onKey) {
                    null
                } else {
                    knobs.firstOrNull { hit ->
                        if (!preset.isOn(Modules.ALL[hit.moduleIndex].id)) return@firstOrNull false
                        val reach = if (hit.hitR > 0f) hit.hitR else hit.r + 24f
                        hypot(x - hit.cx, y - hit.cy) <= reach
                    }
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
                faders.firstOrNull { it.drag }?.let { fader ->
                    setFaderAt(fader, y)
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
                faders.firstOrNull { it.drag }?.let { fader ->
                    fader.drag = false
                    setFaderAt(fader, y)
                    listener?.onFaderCommit()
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
                        nav.action == "deckPrev" -> stepPedal(-1)
                        nav.action == "deckNext" -> stepPedal(1)
                        nav.action == "deckStep" ->
                            stepPedal(if (x < nav.rect.centerX()) -1 else 1)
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
                faders.forEach { it.drag = false }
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

    /** Maps a finger inside a fader's column to a value and reports it upwards. */
    private fun setFaderAt(fader: Fader, y: Float) {
        val f = fader.rect
        if (f.height() <= 1f) return
        val fraction = ((f.bottom - y) / f.height()).coerceIn(0f, 1f)
        val value = fader.min + (fader.max - fader.min) * fraction
        fader.shown = value
        val step = if (fader.max > 50f) 0.4f else 0.08f
        if (abs(value - preset.value("global", fader.param)) >= step) listener?.onFader(fader.param, value)
        invalidate()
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
        /** Corner cut of the display plate, its bezel and its glass. */
        internal const val LCD_CHAMFER = 26f
        /** Time one sweep of the POWER LED's colour wheel takes. */
        internal const val LED_CYCLE_MS = 2400L
        /** How far the round POWER switch stands past its row, top and bottom. */
        internal const val POWER_OVERHANG = 18f
        /** Corner cut of a key's plate: the display's chamfer, scaled down to a key. */
        internal const val KEY_CHAMFER = 10f
        /** Pedal name on the board: big enough to read from a step back. */
        internal const val DECK_NAME_TEXT = 23f
        val CTRL_LABELS = listOf("LEAD BOOST", "DLY FREEZE", "MOD SWELL", "AMP CH")
        /** Press length that turns a footswitch tap into "open the pedal mixer". */
        const val FOOT_HOLD_MS = 500L
        /** 30 fps while audio runs; 15 fps is enough for a pulsing LED. */
        private const val FRAME_MS = 33L
        private const val IDLE_FRAME_MS = 66L
        private const val REPEAT_DELAY_MS = 420L
        private const val REPEAT_MS = 70L
        private val NAV_ACTIONS = setOf(
            "menu", "power", "tuner", "deckStep",
            "presetPrev", "presetOff", "presetNext",
        )
    }
}
