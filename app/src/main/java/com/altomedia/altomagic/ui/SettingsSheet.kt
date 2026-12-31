package com.altomedia.altomagic.ui

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.altomedia.altomagic.BuildConfig
import com.altomedia.altomagic.audio.AudioEngine
import com.altomedia.altomagic.audio.AudioRoute
import com.altomedia.altomagic.audio.AudioSettings
import com.altomedia.altomagic.audio.LatencyReadout
import kotlin.math.roundToInt

/**
 * SETING · AUDIO · NOISE · KONEKSI. One page with every control the hardware needs:
 * connection status, routing/latency, gain staging with live meters, the noise rack
 * (gate master, hum notch, rumble, limiter), the wiring guide and app info.
 */
/** OFF / LIGHT / NORMAL / STRONG: the expander depth the player chooses. */
private val NOISE_MODES = listOf("OFF", "RINGAN", "NORMAL", "KUAT")

/** OFF / LOW / HIGH for the band under the guitar. */
private val WIND_MODES = listOf("OFF", "RENDAH", "TINGGI")

class SettingsSheet(
    context: Context,
    prefs: SharedPreferences,
    settings: AudioSettings,
    callback: Callback,
) : android.app.Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    interface Callback {
        fun onConnect()
        fun onRescanDevices()
        fun onHum(mode: AudioSettings.HumMode, depth: Float)
        fun onRumble(enabled: Boolean)
        fun onNoiseMode(mode: Int)
        fun onWindMode(mode: Int)
        fun onLimiter(enabled: Boolean)
        fun onRouting(
            input: AudioSettings.Route,
            output: AudioSettings.Route,
            sampleRate: Int,
            buffer: AudioSettings.Buffer,
        )
        fun onCrosstalk(enabled: Boolean)
        fun onBackgroundAudio(enabled: Boolean)
        fun onCalibration()
        /** The information page: the pedal and potentiometer document, read only. */
        fun onPedalDoc()
        fun onCheckUpdates()
        fun onExportPresets()
        fun onImportPresets()
        fun onClearPresets()

        /** The SAVE key is gone: saving a patch lives here now. */
        fun onSavePreset()

        /** The PEDAL key is gone: the jump list lives here now. */
        fun onPickPedal()
        fun onAbout()
        fun onPrivacy()
        fun onDisclaimer()
        fun onContact()
        fun onRate()
        fun onVersion()
    }

    init {
        setContentView(create(context, prefs, settings, callback) { dismiss() })
    }

    override fun show() {
        super.show()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    companion object {
        private val HUM_MODES = AudioSettings.HumMode.entries
        private val BUFFERS = AudioSettings.Buffer.entries

        private val GUIDE = listOf(
            "Gunakan headset 4-pole / 4 kontak (jack 3.5 mm TRRS: L, R, Mic, GND). Mikrofon menjadi input, earphone menjadi output.",
            "Colok headset ke jack headset HP lalu tekan HUBUNGKAN. Status harus hijau TERHUBUNG.",
            "Jangan mengisi daya saat bermain. Charger membuat ground loop → dengung. Filter 50 Hz membantu, tetapi mencabut charger adalah solusi terbaik.",
            "Nyalakan mode pesawat bila masih ada noise digital dari sinyal HP.",
            "Atur volume media HP 70–80%, lalu atur OUTPUT di aplikasi.",
            "Setel gate: putar THRESH sampai noise hilang saat gitar tidak dipetik, lalu naikkan sedikit agar sustain tidak terpotong.",
            "Listrik Indonesia 50 Hz. Pilih AUTO agar aplikasi mendeteksi 50/60 Hz sendiri.",
        )

        fun create(
            context: Context,
            prefs: SharedPreferences,
            settings: AudioSettings,
            callback: Callback,
            onClose: () -> Unit,
        ): View {
            val ctx = context
            // One long column needs about ten screens of scrolling on a landscape phone,
            // which reads as "the popup is too short". Above 560 dp of width the same
            // blocks are split over two columns, so the page is half as tall.
            val wide = ctx.resources.displayMetrics.widthPixels / ctx.resources.displayMetrics.density >= 560f
            val columns = if (wide) 2 else 1
            // One tab per topic, so each setting is a tap away instead of a long scroll.
            val tabNames = listOf("AUDIO", "NOISE", "KONTROL", "DATA", "INFO")
            val pages = tabNames.map {
                (0 until columns).map {
                    LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 0, 0, UiKit.dp(ctx, 8f))
                    }
                }
            }
            val counts = IntArray(tabNames.size)
            fun block(tab: Int, title: String, card: View) {
                val column = pages[tab][counts[tab] % columns]
                column.addView(UiKit.section(ctx, title))
                column.addView(card)
                counts[tab]++
            }

            block(0, "Koneksi audio", connectionCard(ctx, settings, callback))
            block(0, "Routing & latency", routingCard(ctx, settings, callback))
            block(0, "Level meter", meterCard(ctx))
            block(1, "Noise & hum control", noiseCard(ctx, prefs, settings, callback))
            block(4, "Panduan koneksi", guideCard(ctx))
            block(
                4, "Informasi pedal",
                UiKit.text(ctx, "ℹ️  INFORMASI PEDAL & POTENSIO", 13f, ConsoleSkin.CYAN, bold = true).apply {
                    gravity = android.view.Gravity.CENTER
                    setPadding(0, UiKit.dp(ctx, 12f), 0, UiKit.dp(ctx, 12f))
                    background = UiKit.rounded(UiKit.BG, UiKit.dp(ctx, 10f).toFloat(), ConsoleSkin.CYAN, 2f)
                    setOnClickListener { PedalInfo.show(ctx) }
                },
            )
            block(4, "Tentang aplikasi", aboutAppCard(ctx, callback))
            block(2, "Control", controlCard(ctx, prefs, callback))
            block(2, "Hardware & calibration", hardwareCard(ctx, callback, onClose))
            block(3, "Backup & presets", backupCard(ctx, callback, onClose))
            block(4, "About & legal", legalCard(ctx, callback, onClose))
            block(3, "System & OTA", systemCard(ctx, callback, onClose))

            val rows = pages.map { page ->
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    page.forEachIndexed { i, column ->
                        addView(
                            column,
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (i > 0) marginStart = UiKit.dp(ctx, 18f)
                            },
                        )
                    }
                }
            }
            val body = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                rows.forEach { addView(it) }
            }
            val scroll = UiKit.scroll(ctx, body).apply {
                isVerticalScrollBarEnabled = true
                isScrollbarFadingEnabled = false
            }
            val tabs = tabNames.map { name ->
                UiKit.text(ctx, name, 12f, UiKit.TEXT, bold = true).apply {
                    gravity = android.view.Gravity.CENTER
                    setPadding(0, UiKit.dp(ctx, 10f), 0, UiKit.dp(ctx, 10f))
                }
            }
            fun select(active: Int) {
                rows.forEachIndexed { i, row -> row.visibility = if (i == active) View.VISIBLE else View.GONE }
                tabs.forEachIndexed { i, tab ->
                    tab.background = UiKit.rounded(
                        if (i == active) 0xFF0A6FB8.toInt() else UiKit.BG,
                        UiKit.dp(ctx, 8f).toFloat(), ConsoleSkin.CYAN, 1.5f,
                    )
                }
                scroll.scrollTo(0, 0)
            }
            val bar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                tabs.forEachIndexed { i, tab ->
                    tab.setOnClickListener { select(i) }
                    addView(
                        tab,
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (i > 0) marginStart = UiKit.dp(ctx, 6f)
                        },
                    )
                }
            }
            val content = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(bar)
                addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            select(0)
            return UiKit.sheet(ctx, "Seting", content) { onClose() }
        }

        private fun connectionCard(ctx: Context, settings: AudioSettings, callback: Callback): View {
            val card = UiKit.card(ctx)
            val dot = View(ctx).apply {
                background = UiKit.rounded(0xFF6B7480.toInt(), UiKit.dp(ctx, 6f).toFloat())
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 12f), UiKit.dp(ctx, 12f)).apply {
                    marginEnd = UiKit.dp(ctx, 12f)
                }
            }
            val status = UiKit.text(ctx, "AUDIO TERPUTUS", 15f, UiKit.TEXT, bold = true)
            val hint = UiKit.text(ctx, "Tekan HUBUNGKAN untuk memulai", 11f, UiKit.MUTED)
            val button = UiKit.button(ctx, "HUBUNGKAN", primary = true).apply {
                setOnClickListener { callback.onConnect() }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = UiKit.dp(ctx, 10f) }
            }
            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(dot)
            head.addView(
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(status)
                    addView(hint)
                },
            )
            head.addView(button)
            card.addView(head)

            val inputValue = UiKit.text(ctx, "–", 12f, UiKit.TEXT, bold = true)
            val outputValue = UiKit.text(ctx, "–", 12f, UiKit.TEXT, bold = true)
            card.addView(deviceRow(ctx, "INPUT", inputValue))
            card.addView(deviceRow(ctx, "OUTPUT", outputValue))

            val engineLine = UiKit.text(ctx, "", 11f, UiKit.MUTED)
            card.addView(engineLine)
            val routeWarning = UiKit.text(ctx, "", 11f, UiKit.AMBER).apply {
                visibility = View.GONE
                setPadding(0, UiKit.dp(ctx, 6f), 0, 0)
            }
            card.addView(routeWarning)
            card.addView(
                UiKit.text(ctx, "CEK ULANG PERANGKAT ↻", 12f, UiKit.AMBER, bold = true).apply {
                    letterSpacing = 0.08f
                    setPadding(0, UiKit.dp(ctx, 10f), 0, 0)
                    setOnClickListener { callback.onRescanDevices() }
                },
            )

            val refresh = object : Runnable {
                override fun run() {
                    val live = AudioEngine.running
                    status.text = if (live) "AUDIO TERHUBUNG" else "AUDIO TERPUTUS"
                    hint.text = if (live) {
                        "Engine berjalan · ${AudioEngine.sampleRate / 1000f} kHz"
                    } else {
                        "Tekan HUBUNGKAN untuk memulai"
                    }
                    dot.background = UiKit.rounded(
                        if (live) 0xFF37C871.toInt() else 0xFFFF4B3E.toInt(),
                        UiKit.dp(ctx, 6f).toFloat(),
                    )
                    button.text = if (live) "PUTUSKAN" else "HUBUNGKAN"
                    inputValue.text = if (AudioEngine.hasInput) AudioEngine.inputName else "–"
                    outputValue.text = if (live) AudioEngine.outputName else "–"
                    engineLine.text = LatencyReadout.line(
                        AudioEngine.sampleRate,
                        settings.buffer.label,
                        AudioEngine.roundTripMs,
                        AudioEngine.xruns,
                    )
                    engineLine.setTextColor(
                        when (LatencyReadout.level(live, AudioEngine.roundTripMs)) {
                            LatencyReadout.Level.OFFLINE -> UiKit.MUTED
                            LatencyReadout.Level.HIGH -> UiKit.AMBER
                            LatencyReadout.Level.GOOD -> UiKit.CYAN
                        },
                    )
                    val warning = if (live) AudioEngine.outputWarning else null
                    routeWarning.text = warning.orEmpty()
                    routeWarning.visibility = if (warning == null) View.GONE else View.VISIBLE
                    // The dialog detaches this card when it closes; a loop that kept
                    // posting would hold the whole view tree and read the engine forever.
                    if (card.isAttachedToWindow) card.postDelayed(this, 400L)
                }
            }
            card.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeCallbacks(refresh)
                    v.post(refresh)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    v.removeCallbacks(refresh)
                }
            })
            card.post(refresh)
            return card
        }

        private fun policyValue(ctx: Context, text: String): TextView =
            UiKit.text(ctx, text, 12f, UiKit.TEXT, bold = true)

        private fun deviceRow(ctx: Context, name: String, value: TextView): View =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(ctx, 6f), 0, UiKit.dp(ctx, 2f))
                addView(
                    UiKit.text(ctx, name, 11f, UiKit.MUTED, bold = true).apply { letterSpacing = 0.14f },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(value)
            }

        private fun routingCard(ctx: Context, settings: AudioSettings, callback: Callback): View {
            val card = UiKit.card(ctx)
            // The route is a rule now, not a choice: the built-in speaker and microphone
            // are switched off so the room cannot be heard and nothing feeds back.
            card.addView(
                UiKit.text(ctx, "SUMBER INPUT & OUTPUT · TETAP", 11f, UiKit.MUTED, bold = true)
                    .apply { letterSpacing = 0.14f },
            )
            card.addView(deviceRow(ctx, "INPUT", policyValue(ctx, AudioRoute.POLICY_INPUT)))
            card.addView(deviceRow(ctx, "OUTPUT", policyValue(ctx, AudioRoute.POLICY_OUTPUT)))
            card.addView(
                UiKit.text(
                    ctx,
                    "Jack 3,5 mm 4-kontak (TRRS). Bila belum tercolok, mesin tidak menyala: " +
                        "speaker dan mikrofon ponsel sengaja dimatikan.",
                    11f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 6f), 0, 0) },
            )
            card.addView(spacer(ctx))
            card.addView(
                UiKit.segmented(
                    ctx,
                    "Sample rate",
                    listOf("44.1 kHz", "48 kHz"),
                    if (settings.sampleRate == 44100) 0 else 1,
                ) { index ->
                    callback.onRouting(
                        settings.inputRoute,
                        settings.outputRoute,
                        if (index == 0) 44100 else 48000,
                        settings.buffer,
                    )
                },
            )
            card.addView(spacer(ctx))
            card.addView(
                UiKit.segmented(
                    ctx,
                    "Buffer",
                    BUFFERS.map { it.label },
                    BUFFERS.indexOf(settings.buffer).coerceAtLeast(0),
                ) { index ->
                    callback.onRouting(settings.inputRoute, settings.outputRoute, settings.sampleRate, BUFFERS[index])
                },
            )
            return card
        }

        private fun meterCard(ctx: Context): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.text(
                    ctx,
                    "Input gain dan output volume diatur dari panel: dua fader vertikal di blok SPECTRUM.",
                    12f,
                ),
            )
            card.addView(
                LevelMeters(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = UiKit.dp(ctx, 12f) }
                },
            )
            return card
        }

        private fun noiseCard(
            ctx: Context,
            prefs: SharedPreferences,
            settings: AudioSettings,
            callback: Callback,
        ): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Noise gate master",
                    "Wajib aktif untuk menghilangkan noise",
                    true,
                ) {
                    // The gate is locked on: the switch snaps back and the rack keeps it.
                },
            )
            card.addView(divider(ctx))
            card.addView(
                UiKit.segmented(
                    ctx,
                    "Filter dengung (ground loop)",
                    HUM_MODES.map { it.label },
                    HUM_MODES.indexOf(settings.humMode).coerceAtLeast(0),
                ) { index -> callback.onHum(HUM_MODES[index], settings.notchDepth) },
            )
            card.addView(spacer(ctx))
            card.addView(
                UiKit.slider(
                    ctx,
                    "Kedalaman notch",
                    "${settings.notchDepth.roundToInt()} %",
                    0f,
                    100f,
                    settings.notchDepth,
                    hint = "Hum terdeteksi: %s".format(
                        if (settings.humEnabled()) "%.0f Hz".format(settings.resolvedHumHz()) else "–",
                    ),
                ) { callback.onHum(settings.humMode, it) },
            )
            card.addView(divider(ctx))
            card.addView(
                UiKit.segmented(
                    ctx,
                    "Redam desis (noise reduction)",
                    NOISE_MODES,
                    settings.noiseMode.coerceIn(0, NOISE_MODES.size - 1),
                ) { index -> callback.onNoiseMode(index) },
            )
            card.addView(
                UiKit.text(
                    ctx,
                    "Menahan desis preamp HP sampai 40 dB tanpa menyentuh nada. " +
                        "Lantai derau terbaca: %.0f dBFS".format(
                            AudioEngine.noiseFloorDb().takeIf { it < -1f } ?: 0f,
                        ),
                    10f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 6f), 0, 0) },
            )
            card.addView(spacer(ctx))
            card.addView(
                UiKit.segmented(
                    ctx,
                    "Filter angin & getaran body",
                    WIND_MODES,
                    settings.windMode.coerceIn(0, WIND_MODES.size - 1),
                ) { index -> callback.onWindMode(index) },
            )
            card.addView(divider(ctx))
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Rumble filter 70 Hz",
                    "Buang getaran body & angin mikrofon",
                    settings.rumbleFilter,
                ) { callback.onRumble(it) },
            )
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Output limiter",
                    "Cegah clipping digital di HP/ampli",
                    settings.outputLimiter,
                ) { callback.onLimiter(it) },
            )
            card.addView(
                UiKit.text(
                    ctx,
                    "Crosstalk canceller %s · haptic %s".format(
                        if (prefs.getBoolean("crosstalk", false)) "ON" else "OFF",
                        if (prefs.getBoolean("haptics", true)) "ON" else "OFF",
                    ),
                    10f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 8f), 0, 0) },
            )
            return card
        }

        private fun guideCard(ctx: Context): View {
            val card = UiKit.card(ctx)
            GUIDE.forEachIndexed { index, line ->
                card.addView(
                    UiKit.text(ctx, "${index + 1}. $line", 12f, UiKit.MUTED).apply {
                        setPadding(0, UiKit.dp(ctx, 4f), 0, UiKit.dp(ctx, 4f))
                    },
                )
            }
            return card
        }

        private fun aboutAppCard(ctx: Context, callback: Callback): View {
            val card = UiKit.card(ctx)
            val title = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            title.addView(UiKit.text(ctx, "ALTOMAGIC", 20f, UiKit.TEXT, bold = true).apply { letterSpacing = 0.12f })
            title.addView(
                UiKit.text(ctx, "v${BuildConfig.VERSION_NAME}", 13f, UiKit.AMBER, bold = true).apply {
                    setPadding(UiKit.dp(ctx, 10f), 0, 0, 0)
                },
            )
            card.addView(title)
            card.addView(UiKit.text(ctx, "com.altomedia.altomagic", 11f, UiKit.AMBER))
            card.addView(
                UiKit.text(
                    ctx,
                    "Engine DSP float 32-bit · 4× oversampling · gate + hum notch + rumble + limiter.\nDibuat untuk ALTOMEDIA.",
                    12f,
                    UiKit.MUTED,
                ).apply { setPadding(0, UiKit.dp(ctx, 8f), 0, UiKit.dp(ctx, 10f)) },
            )
            card.addView(
                UiKit.button(ctx, "\u2139 INFORMASI PEDAL & POTENSIO").apply {
                    setOnClickListener { callback.onPedalDoc() }
                },
            )
            card.addView(
                UiKit.button(ctx, "PILIH PEDAL").apply {
                    setOnClickListener { callback.onPickPedal() }
                },
            )
            card.addView(
                UiKit.button(ctx, "SIMPAN PRESET INI").apply {
                    setOnClickListener { callback.onSavePreset() }
                },
            )
            card.addView(
                UiKit.button(ctx, "HAPUS SEMUA PRESET SIMPANAN").apply {
                    setOnClickListener { callback.onClearPresets() }
                },
            )
            return card
        }

        private fun controlCard(ctx: Context, prefs: SharedPreferences, callback: Callback): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Haptic feedback",
                    "Getaran saat knob & footswitch",
                    prefs.getBoolean("haptics", true),
                ) { prefs.edit().putBoolean("haptics", it).apply() },
            )
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Background audio",
                    "Engine tetap hidup saat layar mati",
                    prefs.getBoolean("backgroundAudio", false),
                ) { callback.onBackgroundAudio(it) },
            )
            card.addView(
                UiKit.toggleRow(
                    ctx,
                    "Crosstalk cancellation",
                    "Fase pembalik output ke input jack 3.5 mm",
                    prefs.getBoolean("crosstalk", false),
                ) { callback.onCrosstalk(it) },
            )
            return card
        }

        private fun hardwareCard(ctx: Context, callback: Callback, onClose: () -> Unit): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.text(
                    ctx,
                    "Jack TRRS 3.5 mm · auto-mute saat jack lepas · low-latency Oboe (NDK).",
                    12f,
                    UiKit.MUTED,
                ).apply { setPadding(0, 0, 0, UiKit.dp(ctx, 10f)) },
            )
            card.addView(
                UiKit.button(ctx, "CALIBRATION WIZARD", primary = true).apply {
                    setOnClickListener {
                        onClose()
                        callback.onCalibration()
                    }
                },
            )
            return card
        }

        private fun backupCard(ctx: Context, callback: Callback, onClose: () -> Unit): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.text(ctx, "Ekspor / impor seluruh preset sebagai file .altopatch (JSON).", 12f, UiKit.MUTED)
                    .apply { setPadding(0, 0, 0, UiKit.dp(ctx, 10f)) },
            )
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                UiKit.button(ctx, "EXPORT .ALTOPATCH").apply {
                    setOnClickListener {
                        onClose()
                        callback.onExportPresets()
                    }
                },
            )
            row.addView(
                UiKit.button(ctx, "IMPORT").apply {
                    setOnClickListener {
                        onClose()
                        callback.onImportPresets()
                    }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = UiKit.dp(ctx, 8f) },
            )
            card.addView(row)
            return card
        }

        private fun legalCard(ctx: Context, callback: Callback, onClose: () -> Unit): View {
            val card = UiKit.card(ctx)
            card.addView(UiKit.row(ctx, "About ALTOMAGIC", "Multi-FX processor · ALTOMEDIA") {
                onClose()
                callback.onAbout()
            })
            card.addView(UiKit.row(ctx, "Privacy policy", "Pemrosesan audio & data di perangkat") {
                onClose()
                callback.onPrivacy()
            })
            card.addView(UiKit.row(ctx, "Disclaimer", "Risiko pendengaran & batasan tanggung jawab") {
                onClose()
                callback.onDisclaimer()
            })
            card.addView(UiKit.row(ctx, "Contact developer", "Kirim email tanpa menampilkan alamat") {
                onClose()
                callback.onContact()
            })
            card.addView(UiKit.row(ctx, "Rating Play Store", "Beri ulasan untuk ALTOMAGIC") {
                onClose()
                callback.onRate()
            })
            card.addView(
                UiKit.row(
                    ctx,
                    "Versi build aplikasi",
                    "Ketuk untuk menyalin informasi build",
                    value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                ) { callback.onVersion() },
            )
            return card
        }

        private fun systemCard(ctx: Context, callback: Callback, onClose: () -> Unit): View {
            val card = UiKit.card(ctx)
            card.addView(
                UiKit.text(ctx, "v${BuildConfig.VERSION_NAME} · com.altomedia.altomagic", 12f, UiKit.MUTED)
                    .apply { setPadding(0, 0, 0, UiKit.dp(ctx, 10f)) },
            )
            card.addView(
                UiKit.button(ctx, "CHECK FOR UPDATES").apply {
                    setOnClickListener {
                        onClose()
                        callback.onCheckUpdates()
                    }
                },
            )
            return card
        }

        private fun spacer(ctx: Context): View =
            View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, UiKit.dp(ctx, 12f)) }

        private fun divider(ctx: Context): View =
            View(ctx).apply {
                setBackgroundColor(0xFF39414B.toInt())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                    topMargin = UiKit.dp(ctx, 10f)
                    bottomMargin = UiKit.dp(ctx, 10f)
                }
            }
    }
}
