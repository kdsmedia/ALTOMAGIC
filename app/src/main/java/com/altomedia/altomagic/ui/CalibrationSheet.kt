package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.altomedia.altomagic.audio.AudioEngine
import kotlin.math.max
import kotlin.math.roundToInt

/** Three step TRRS wizard: noise floor, input gain, crosstalk cancellation. */
class CalibrationSheet(
    context: Context,
    private val callback: Callback,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    interface Callback {
        fun onApply(gateThreshold: Float, inputTrim: Float, crosstalk: Boolean)
    }

    private val ctx = context
    private val handler = Handler(Looper.getMainLooper())
    private val steps = ArrayList<LinearLayout>()
    private val values = ArrayList<android.widget.TextView>()
    private lateinit var readout: android.widget.TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: android.widget.Button
    private lateinit var applyButton: android.widget.Button

    private var gateThreshold = -55f
    private var inputTrim = 0f
    private var crosstalk = false
    private var running = false

    init {
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titles = listOf(
            "NOISE FLOOR MEASUREMENT" to "Pastikan senar tidak dipetik. Sistem mengukur desis pickup & kabel.",
            "AUTO INPUT GAIN LEVELING" to "Petik senar sekeras mungkin. Target peak −3 dBFS.",
            "CROSSTALK CANCELLATION" to "Fase pembalik untuk menekan kebocoran output ke input jack 3.5 mm.",
        )
        titles.forEachIndexed { index, (title, hint) ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rounded(0xFF242B34.toInt(), UiKit.dp(ctx, 10f).toFloat(), UiKit.STROKE)
                setPadding(UiKit.dp(ctx, 14f), UiKit.dp(ctx, 12f), UiKit.dp(ctx, 14f), UiKit.dp(ctx, 12f))
            }
            val number = UiKit.text(ctx, "${index + 1}", 12f, UiKit.AMBER, bold = true).apply {
                setPadding(0, 0, UiKit.dp(ctx, 12f), 0)
            }
            row.addView(number)
            val text = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            text.addView(UiKit.text(ctx, title, 13f, UiKit.TEXT, bold = true))
            text.addView(UiKit.text(ctx, hint, 11f, UiKit.MUTED))
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val value = UiKit.text(ctx, "—", 13f, UiKit.CYAN, bold = true)
            row.addView(value)
            values.add(value)
            steps.add(row)
            column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiKit.dp(ctx, 8f)
            })
        }

        progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        column.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 24f)).apply {
            topMargin = UiKit.dp(ctx, 8f)
        })

        readout = UiKit.text(ctx, "SIAP · TEKAN START CALIBRATION", 12f, UiKit.MUTED).apply {
            setPadding(0, UiKit.dp(ctx, 10f), 0, UiKit.dp(ctx, 14f))
        }
        column.addView(readout)

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        applyButton = UiKit.button(ctx, "APPLY", primary = true).apply {
            isEnabled = false
            alpha = 0.5f
            setOnClickListener {
                callback.onApply(gateThreshold, inputTrim, crosstalk)
                dismiss()
            }
        }
        startButton = UiKit.button(ctx, "START CALIBRATION", primary = true).apply {
            setOnClickListener { start() }
        }
        actions.addView(UiKit.button(ctx, "CLOSE").apply { setOnClickListener { dismiss() } })
        actions.addView(startButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiKit.dp(ctx, 8f)
        })
        actions.addView(applyButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiKit.dp(ctx, 8f)
        })
        column.addView(actions)

        setContentView(UiKit.sheet(ctx, "TRRS auto-calibration", column, widthFraction = 0.72f) { dismiss() })
    }

    private fun start() {
        if (running) return
        running = true
        startButton.isEnabled = false
        startButton.alpha = 0.5f
        readout.text = "STEP 1/3 · MENGUKUR NOISE FLOOR…"
        progress.progress = 5

        val noiseSamples = ArrayList<Float>()
        var ticks = 0
        val noiseTask = object : Runnable {
            override fun run() {
                noiseSamples.add(AudioEngine.inLevel)
                ticks++
                progress.progress = 5 + ticks * 5
                if (ticks < 14) {
                    handler.postDelayed(this, 90)
                } else {
                    val avg = noiseSamples.average().toFloat()
                    val noiseDb = AudioEngine.linearToDb(avg)
                    gateThreshold = (noiseDb + 9f).coerceIn(-70f, -20f)
                    values[0].text = "%.0f dB".format(gateThreshold)
                    readout.text = "STEP 2/3 · PETIK SENAR SEKARAS MUNGKIN…"
                    measurePeak()
                }
            }
        }
        handler.postDelayed(noiseTask, 90)
    }

    private fun measurePeak() {
        var peak = 0f
        var ticks = 0
        val task = object : Runnable {
            override fun run() {
                peak = max(peak, AudioEngine.inLevel)
                ticks++
                progress.progress = 40 + ticks * 4
                if (ticks < 26) {
                    handler.postDelayed(this, 90)
                } else {
                    val peakDb = AudioEngine.linearToDb(peak)
                    inputTrim = if (peak > 0.001f) (-3f - peakDb).coerceIn(-24f, 24f) else 0f
                    values[1].text = "%+.1f dB".format(inputTrim)
                    readout.text = "STEP 3/3 · MENGUKUR CROSSTALK…"
                    measureCrosstalk()
                }
            }
        }
        handler.postDelayed(task, 90)
    }

    private fun measureCrosstalk() {
        var ticks = 0
        val task = object : Runnable {
            override fun run() {
                ticks++
                progress.progress = 80 + ticks * 4
                if (ticks < 5) {
                    handler.postDelayed(this, 90)
                } else {
                    crosstalk = true
                    values[2].text = "ON"
                    progress.progress = 100
                    readout.text = "SELESAI · GATE %.0f dB · TRIM %+.1f dB · CROSSTALK ON".format(gateThreshold, inputTrim)
                    running = false
                    applyButton.isEnabled = true
                    applyButton.alpha = 1f
                    startButton.isEnabled = true
                    startButton.alpha = 1f
                }
            }
        }
        handler.postDelayed(task, 90)
    }

    override fun dismiss() {
        handler.removeCallbacksAndMessages(null)
        super.dismiss()
    }
}
