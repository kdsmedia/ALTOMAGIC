package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.altomedia.altomagic.BuildConfig
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.model.PresetRepository
import com.altomedia.altomagic.ota.UpdateManager
import kotlin.math.abs
import kotlin.math.roundToInt

/** System settings sheet. */
class SettingsSheet(
    context: Context,
    private val prefs: SharedPreferences,
    private val callback: Callback,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    interface Callback {
        fun onHum(enabled: Boolean, freq: Float)
        fun onCrosstalk(enabled: Boolean)
        fun onBackgroundAudio(enabled: Boolean)
        fun onCalibration()
        fun onCheckUpdates()
        fun onExportPresets()
        fun onImportPresets()
        fun onAbout()
        fun onPrivacy()
        fun onDisclaimer()
        fun onContact()
        fun onRate()
        fun onVersion()
    }

    init {
        val ctx = context
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, UiKit.dp(ctx, 8f))
        }

        val audio = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "Audio & latency"))
            addView(UiKit.toggleRow(ctx, "Ground hum notch", "Notch 50/60 Hz + harmonik", prefs.getBoolean("hum", true)) { on ->
                callback.onHum(on, prefs.getFloat("humFreq", 50f))
            })
            val freqRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(ctx, 4f), 0, UiKit.dp(ctx, 8f))
            }
            freqRow.addView(UiKit.text(ctx, "Frekuensi hum", 13f, UiKit.MUTED), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            listOf(50f, 60f).forEach { hz ->
                freqRow.addView(UiKit.button(ctx, "${hz.toInt()} Hz").apply {
                    setOnClickListener {
                        prefs.edit().putFloat("humFreq", hz).apply()
                        callback.onHum(prefs.getBoolean("hum", true), hz)
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = UiKit.dp(ctx, 8f)
                })
            }
            addView(freqRow)
            addView(UiKit.toggleRow(ctx, "Crosstalk cancellation", "Fase pembalik output ke input jack 3.5 mm", prefs.getBoolean("crosstalk", false)) {
                callback.onCrosstalk(it)
            })
            addView(
                UiKit.text(
                    ctx,
                    "ENGINE · %s · %.1f kHz · %d ms · XRUN %d".format(
                        if (AudioEngine.hasInput) "TRRS INPUT" else "DEMO",
                        AudioEngine.sampleRate / 1000f,
                        AudioEngine.latencyMs.roundToInt(),
                        AudioEngine.xruns,
                    ),
                    11f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 6f), 0, 0) },
            )
        }

        val hardware = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "Hardware & calibration"))
            addView(
                UiKit.text(
                    ctx,
                    "Jack TRRS 3.5 mm · auto-mute saat jack lepas · low-latency Oboe (NDK).",
                    12f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 6f), 0, UiKit.dp(ctx, 10f)) },
            )
            addView(UiKit.button(ctx, "CALIBRATION WIZARD", primary = true).apply {
                setOnClickListener {
                    dismiss()
                    callback.onCalibration()
                }
            })
        }

        val control = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "Control"))
            addView(UiKit.toggleRow(ctx, "Haptic feedback", "Getaran saat knob & footswitch", prefs.getBoolean("haptics", true)) {
                prefs.edit().putBoolean("haptics", it).apply()
            })
            addView(UiKit.toggleRow(ctx, "Background audio", "Engine tetap hidup saat layar mati", prefs.getBoolean("backgroundAudio", false)) {
                callback.onBackgroundAudio(it)
            })
        }

        val backup = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "Backup & presets"))
            addView(
                UiKit.text(ctx, "Ekspor / impor seluruh preset sebagai file .altopatch (JSON).", 12f, UiKit.MUTED)
                    .apply { setPadding(0, UiKit.dp(ctx, 6f), 0, UiKit.dp(ctx, 10f)) },
            )
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(UiKit.button(ctx, "EXPORT .ALTOPATCH").apply {
                setOnClickListener {
                    dismiss()
                    callback.onExportPresets()
                }
            })
            row.addView(UiKit.button(ctx, "IMPORT").apply {
                setOnClickListener {
                    dismiss()
                    callback.onImportPresets()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = UiKit.dp(ctx, 8f)
            })
            addView(row)
        }

        val about = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "About & legal"))
            addView(
                UiKit.row(ctx, "About ALTOMAGIC", "Multi-FX processor · ALTOMEDIA") {
                    dismiss()
                    callback.onAbout()
                },
            )
            addView(
                UiKit.row(ctx, "Privacy policy", "Pemrosesan audio & data di perangkat") {
                    dismiss()
                    callback.onPrivacy()
                },
            )
            addView(
                UiKit.row(ctx, "Disclaimer", "Risiko pendengaran & batasan tanggung jawab") {
                    dismiss()
                    callback.onDisclaimer()
                },
            )
            addView(
                UiKit.row(ctx, "Contact developer", "Kirim email tanpa menampilkan alamat") {
                    dismiss()
                    callback.onContact()
                },
            )
            addView(
                UiKit.row(ctx, "Rating Play Store", "Beri ulasan untuk ALTOMAGIC") {
                    dismiss()
                    callback.onRate()
                },
            )
            addView(
                UiKit.row(
                    ctx,
                    "Versi build aplikasi",
                    "Ketuk untuk menyalin informasi build",
                    value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                ) {
                    callback.onVersion()
                },
            )
        }

        val system = UiKit.card(ctx).apply {
            addView(UiKit.label(ctx, "System & OTA"))
            addView(
                UiKit.text(ctx, "v${BuildConfig.VERSION_NAME} · com.altomedia.altomagic", 12f, UiKit.MUTED)
                    .apply { setPadding(0, UiKit.dp(ctx, 6f), 0, UiKit.dp(ctx, 10f)) },
            )
            addView(UiKit.button(ctx, "CHECK FOR UPDATES").apply {
                setOnClickListener {
                    dismiss()
                    callback.onCheckUpdates()
                }
            })
        }

        for (card in listOf(audio, hardware, control, backup, about, system)) {
            column.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiKit.dp(ctx, 12f)
            })
        }

        setContentView(UiKit.sheet(ctx, "System settings", UiKit.scroll(ctx, column)) { dismiss() })
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
}
