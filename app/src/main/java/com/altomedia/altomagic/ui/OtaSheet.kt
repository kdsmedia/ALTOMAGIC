package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.altomedia.altomagic.ota.ApkUpdater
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
    // The notes and packs scroll inside a capped body while the progress, status line
    // and the download buttons stay pinned: a long release note can never push the
    // UPDATE button below the bottom edge of a landscape phone.
    val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    body.addView(
        UiKit.text(
            ctx,
            info.title.ifBlank { "Pembaruan ALTOMAGIC" }.uppercase(),
            20f,
            UiKit.TEXT,
            bold = true,
        ),
    )
    body.addView(
        UiKit.text(
            ctx,
            "v${manager?.installedVersion() ?: "1.0.0"}  \u2192  v${info.versionName}",
            13f,
            UiKit.AMBER,
            bold = true,
        ).apply { setPadding(0, UiKit.dp(ctx, 4f), 0, 0) },
    )
    if (info.description.isNotBlank()) {
        body.addView(
            UiKit.text(ctx, info.description, 12f, UiKit.MUTED).apply {
                setPadding(0, UiKit.dp(ctx, 6f), 0, 0)
            },
        )
    }
    val notes = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, UiKit.dp(ctx, 10f), 0, UiKit.dp(ctx, 12f))
    }
    info.notes.forEach { note ->
        notes.addView(
            UiKit.text(ctx, "\u2022  $note", 12f, UiKit.MUTED).apply {
                setPadding(0, UiKit.dp(ctx, 3f), 0, 0)
            },
        )
    }
    body.addView(notes)

    val packButtons = mutableListOf<Button>()
    if (info.packs.isNotEmpty()) {
        body.addView(UiKit.label(ctx, "Modular content packs"))
        info.packs.forEach { pack ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.rounded(0xFF242B34.toInt(), UiKit.dp(ctx, 8f).toFloat(), UiKit.STROKE)
                setPadding(UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f), UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f))
            }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(UiKit.text(ctx, pack.title, 12f, UiKit.TEXT, bold = true))
            texts.addView(UiKit.text(ctx, "${pack.size} \u00b7 ${pack.type}", 10f, UiKit.MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val get = UiKit.button(ctx, "GET")
            packButtons += get
            get.tag = pack
            row.addView(get)
            body.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = UiKit.dp(ctx, 6f)
                },
            )
        }
    }

    val bodyCap = (ctx.resources.displayMetrics.heightPixels * 0.9f - UiKit.dp(ctx, 218f))
        .toInt()
        .coerceAtLeast(UiKit.dp(ctx, 96f))
    val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    column.addView(
        UiKit.scroll(ctx, body, bodyCap),
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
    )

    val footer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    column.addView(
        footer,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ),
    )

    val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = 0
        visibility = ProgressBar.GONE
    }
    footer.addView(
        progress,
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 22f)).apply {
            topMargin = UiKit.dp(ctx, 14f)
        },
    )

    val status = UiKit.text(
        ctx,
        if (info.viaPlayCore) {
            "UPDATE PLAY STORE \u00b7 FLEXIBLE"
        } else {
            "UNDUHAN LANGSUNG \u00b7 PAKET DIINSTAL DARI DALAM APLIKASI"
        },
        11f,
        UiKit.MUTED,
    ).apply { setPadding(0, UiKit.dp(ctx, 8f), 0, UiKit.dp(ctx, 12f)) }
    footer.addView(status)

    val actions = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
    }
    footer.addView(actions)
    actions.addView(UiKit.button(ctx, "NANTI").apply {
        setOnClickListener {
            manager?.dismiss(info.versionName)
            onClose()
        }
    })
    val primary = UiKit.button(ctx, "UNDUH & PASANG v${info.versionName}", primary = true).apply {
        textSize = 15f
        minHeight = UiKit.dp(ctx, 58f)
        setOnClickListener {
            startDownload(
                ctx,
                info,
                manager,
                this,
                status,
                progress,
                info.downloadUrl,
                "altomagic-${info.versionName}.apk",
                onClose = onClose,
            )
        }
    }
    actions.addView(
        primary,
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = UiKit.dp(ctx, 8f)
        },
    )
    packButtons.forEach { button ->
        val pack = button.tag as? UpdateManager.Pack
        button.setOnClickListener {
            startDownload(
                ctx,
                info,
                manager,
                button,
                status,
                progress,
                url = pack?.url?.takeIf { it.isNotBlank() } ?: info.downloadUrl,
                fileName = "${pack?.id ?: "altomagic"}-${info.versionName}.apk",
                packId = pack?.id,
            )
        }
    }

    return UiKit.sheet(ctx, "Update tersedia", column, widthFraction = 0.62f, wrapHeight = true) {
        manager?.dismiss(info.versionName)
        onClose()
    }
}

/** Last resort: hand the package URL to the browser when every mirror fails. */
internal fun openInBrowser(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun startDownload(
    ctx: Context,
    info: UpdateManager.UpdateInfo,
    manager: UpdateManager?,
    primary: Button,
    status: TextView,
    progress: ProgressBar,
    url: String?,
    fileName: String,
    packId: String? = null,
    onClose: () -> Unit = {},
) {
    val handler = Handler(Looper.getMainLooper())
    val idleLabel = primary.text?.toString().orEmpty()
    progress.visibility = ProgressBar.VISIBLE
    progress.progress = 0
    primary.isEnabled = false
    primary.alpha = 0.5f

    fun reset(label: String = "COBA LAGI") {
        handler.post {
            primary.isEnabled = true
            primary.alpha = 1f
            primary.text = label
        }
    }

    if (info.viaPlayCore && manager != null) {
        status.text = "MENGUNDUH PAKET UPDATE…"
        manager.startUpdate(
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
                    } else {
                        status.text = "UNDUHAN GAGAL · COBA LAGI"
                    }
                    primary.isEnabled = true
                    primary.alpha = 1f
                }
            },
        )
        return
    }

    val primaryUrl = url?.takeIf { it.isNotBlank() } ?: UpdateManager.DEFAULT_DOWNLOAD_URL
    val candidates = if (packId == null) {
        // The manifest's own package first, then every published mirror: one blocked
        // host must never leave the update undownloadable.
        (listOf(primaryUrl) + UpdateManager.APK_MIRRORS).distinct()
    } else {
        listOf(primaryUrl)
    }.map { ApkUpdater.withCacheBust(it, info.versionName) }
    if (candidates.none { it.startsWith("http") }) {
        status.text = "ALAMAT UNDUHAN TIDAK VALID · $primaryUrl"
        reset()
        return
    }

    status.text = "MENGUNDUH… 0%"
    primary.text = "MENGUNDUH…"
    ApkUpdater.downloadAny(
        ctx,
        candidates,
        fileName,
        expectedVersion = if (packId == null) info.versionName else null,
        expectedSha256 = if (packId == null) info.sha256 else "",
        onProgress = { fraction ->
            handler.post {
                if (fraction == null) {
                    status.text = "MENGUNDUH…"
                    primary.text = "MENGUNDUH…"
                } else {
                    val percent = (fraction * 100).toInt()
                    progress.progress = percent
                    status.text = "MENGUNDUH… $percent%"
                    primary.text = "MENGUNDUH $percent%"
                }
            }
        },
        onAttempt = { index, total, host ->
            handler.post {
                progress.progress = 0
                status.text = "MIRROR $index/$total · $host"
            }
        },
        onDone = { result, error ->
            handler.post {
                if (result == null) {
                    progress.visibility = ProgressBar.GONE
                    status.text = "UNDUHAN GAGAL · ${error ?: "COBA LAGI"}"
                    reset(if (idleLabel.isBlank()) "COBA LAGI" else idleLabel)
                    if (packId == null) {
                        // Never dead-end: the browser can always fetch the same package.
                        val open = UiKit.button(ctx, "BUKA DI BROWSER")
                        open.setOnClickListener { openInBrowser(ctx, candidates.first()) }
                        (primary.parent as? ViewGroup)?.let { parent ->
                            if (open.parent == null) parent.addView(open)
                        }
                    }
                    return@post
                }
                progress.progress = 100
                if (result.isPackage) {
                    val started = ApkUpdater.install(ctx, result.file)
                    status.text = if (started) {
                        if (info.sha256.isNotBlank()) {
                            "SHA-256 COCOK · SETUJUI INSTALASI DI LAYAR BERIKUT"
                        } else {
                            "PAKET SIAP · SETUJUI INSTALASI DI LAYAR BERIKUT"
                        }
                    } else {
                        "IZINKAN INSTALASI APLIKASI DARI SUMBER INI, LALU TEKAN PASANG"
                    }
                    primary.text = "PASANG SEKARANG"
                    primary.isEnabled = true
                    primary.alpha = 1f
                    primary.setOnClickListener {
                        if (ApkUpdater.install(ctx, result.file)) onClose()
                        else status.text = "IZINKAN INSTALASI APLIKASI DARI SUMBER INI, LALU TEKAN PASANG"
                    }
                    if (started) handler.postDelayed({ onClose() }, 900)
                } else if (packId != null) {
                    val saved = ApkUpdater.keepPack(ctx, result.file, packId)
                    status.text = "PAKET TERSIMPAN · ${saved.name}"
                    reset("SELESAI")
                } else {
                    result.file.delete()
                    progress.visibility = ProgressBar.GONE
                    status.text = "BERKAS UNDUHAN BUKAN APK · PERIKSA ALAMAT RILIS"
                    reset()
                }
            }
        },
    )
}
