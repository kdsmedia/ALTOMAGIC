package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.altomedia.altomagic.ota.UpdateManager

/** OTA dialog: release notes, modular content packs and the update flow. */
class OtaSheet(
    context: Context,
    info: UpdateManager.UpdateInfo,
    manager: UpdateManager?,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    init {
        setContentView(buildOtaSheet(context, info, manager) { dismiss() })
    }
}

/**
 * Builds the sheet view. Kept separate from the dialog so render tests can draw it
 * without a window (a dialog decor cannot be laid out outside one).
 */
fun buildOtaSheet(
    ctx: Context,
    info: UpdateManager.UpdateInfo,
    manager: UpdateManager?,
    onClose: () -> Unit,
): View {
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

    val packButtons = mutableListOf<Button>()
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
            val get = UiKit.button(ctx, "GET")
            packButtons += get
            row.addView(get)
            column.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiKit.dp(ctx, 6f)
                },
            )
        }
    }

    val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = 0
        visibility = ProgressBar.GONE
    }
    column.addView(
        progress,
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 22f)).apply {
            topMargin = UiKit.dp(ctx, 14f)
        },
    )

    val status = UiKit.text(
        ctx,
        if (info.viaPlayCore) {
            "UPDATE PLAY STORE · FLEXIBLE"
        } else {
            "CHANNEL STABLE · ${info.downloadUrl ?: UpdateManager.DEFAULT_DOWNLOAD_URL}"
        },
        11f,
        UiKit.MUTED,
    ).apply { setPadding(0, UiKit.dp(ctx, 8f), 0, UiKit.dp(ctx, 12f)) }
    column.addView(status)

    val actions = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
    }
    actions.addView(UiKit.button(ctx, "NANTI").apply {
        setOnClickListener {
            manager?.dismiss(info.versionName)
            onClose()
        }
    })
    val primary = UiKit.button(
        ctx,
        if (info.viaPlayCore) "DOWNLOAD IN BACKGROUND" else "BUKA HALAMAN UNDUH",
        primary = true,
    ).apply {
        setOnClickListener { startDownload(ctx, info, manager, this, status, progress) }
    }
    actions.addView(
        primary,
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiKit.dp(ctx, 8f)
        },
    )
    column.addView(actions)
    packButtons.forEach { button ->
        button.setOnClickListener { startDownload(ctx, info, manager, primary, status, progress) }
    }

    return UiKit.sheet(ctx, "Update tersedia", column, widthFraction = 0.62f, wrapHeight = true) {
        manager?.dismiss(info.versionName)
        onClose()
    }
}

private fun startDownload(
    ctx: Context,
    info: UpdateManager.UpdateInfo,
    manager: UpdateManager?,
    primary: Button,
    status: TextView,
    progress: ProgressBar,
) {
    if (!info.viaPlayCore) {
        // Sideloaded install: the release page is the only way to install an APK
        // outside Play, so hand the user over instead of faking a download.
        val url = info.downloadUrl ?: UpdateManager.DEFAULT_DOWNLOAD_URL
        val opened = runCatching {
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        status.text = if (opened) "HALAMAN UNDUH DIBUKA · $url" else "TIDAK ADA BROWSER · $url"
        return
    }
    val handler = Handler(Looper.getMainLooper())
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
                    primary.text = "INSTALL NOW"
                    primary.setOnClickListener { }
                } else {
                    status.text = "UNDUHAN GAGAL · COBA LAGI"
                }
                primary.isEnabled = true
                primary.alpha = 1f
            }
        },
    )
}
