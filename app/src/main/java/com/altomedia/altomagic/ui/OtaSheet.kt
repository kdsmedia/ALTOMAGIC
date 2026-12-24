package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.altomedia.altomagic.ota.UpdateManager

/** OTA dialog: release notes, modular content packs and the download flow. */
class OtaSheet(
    context: Context,
    private val info: UpdateManager.UpdateInfo,
    private val manager: UpdateManager?,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    private val ctx = context
    private val handler = Handler(Looper.getMainLooper())
    private val progress: ProgressBar
    private val status: TextView
    private val primary: android.widget.Button

    init {
        val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        column.addView(
            UiKit.text(
                ctx,
                "v${manager?.installedVersion() ?: "1.0.0"}  →  v${info.versionName}",
                20f,
                UiKit.TEXT,
                bold = true,
            ),
        )
        val notes = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(ctx, 10f), 0, UiKit.dp(ctx, 12f))
        }
        info.notes.forEach { note ->
            notes.addView(
                UiKit.text(ctx, "•  $note", 12f, UiKit.MUTED).apply {
                    setPadding(0, UiKit.dp(ctx, 3f), 0, 0)
                },
            )
        }
        column.addView(notes)

        if (info.packs.isNotEmpty()) {
            column.addView(UiKit.label(ctx, "Modular content packs"))
            info.packs.forEach { pack ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiKit.rounded(0xFF12171C.toInt(), UiKit.dp(ctx, 8f).toFloat(), UiKit.STROKE)
                    setPadding(UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f), UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f))
                }
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(UiKit.text(ctx, pack.title, 12f, UiKit.TEXT, bold = true))
                texts.addView(UiKit.text(ctx, "${pack.size} · ${pack.type}", 10f, UiKit.MUTED))
                row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(UiKit.button(ctx, "GET").apply {
                    setOnClickListener {
                        status.text = "MENGUNDUH ${pack.title}…"
                        progress.visibility = ProgressBar.VISIBLE
                        download()
                    }
                })
                column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiKit.dp(ctx, 6f)
                })
            }
        }

        progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = ProgressBar.GONE
        }
        column.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 22f)).apply {
            topMargin = UiKit.dp(ctx, 14f)
        })

        status = UiKit.text(
            ctx,
            if (info.viaPlayCore) "UPDATE PLAY STORE · FLEXIBLE" else "MENUNGGU · FLEXIBLE UPDATE",
            11f,
            UiKit.MUTED,
        ).apply { setPadding(0, UiKit.dp(ctx, 8f), 0, UiKit.dp(ctx, 12f)) }
        column.addView(status)

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        actions.addView(UiKit.button(ctx, "LATER").apply { setOnClickListener { dismiss() } })
        primary = UiKit.button(ctx, "DOWNLOAD IN BACKGROUND", primary = true).apply {
            setOnClickListener { download() }
        }
        actions.addView(primary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiKit.dp(ctx, 8f)
        })
        column.addView(actions)

        setContentView(UiKit.sheet(ctx, "Update tersedia", column, widthFraction = 0.62f) { dismiss() })
    }

    private fun download() {
        progress.visibility = ProgressBar.VISIBLE
        status.text = "MENGUNDUH PAKET UPDATE…"
        primary.isEnabled = false
        primary.alpha = 0.5f
        manager?.startUpdate(
            onProgress = { fraction ->
                handler.post {
                    progress.progress = (fraction * 100).toInt()
                    status.text = "MENGUNDUH… ${(fraction * 100).toInt()}%"
                }
            },
            onComplete = { ok ->
                handler.post {
                    if (ok) {
                        progress.progress = 100
                        status.text = "TERUNDUH · RESTART UNTUK MEMASANG"
                        primary.isEnabled = true
                        primary.alpha = 1f
                        primary.text = "INSTALL NOW"
                        primary.setOnClickListener { dismiss() }
                    } else {
                        status.text = "UNDUHAN GAGAL · COBA LAGI"
                        primary.isEnabled = true
                        primary.alpha = 1f
                    }
                }
            },
        )
    }

    override fun dismiss() {
        handler.removeCallbacksAndMessages(null)
        super.dismiss()
    }
}
