package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.altomedia.altomagic.ui.UiKit.AMBER
import com.altomedia.altomagic.ui.UiKit.CARD
import com.altomedia.altomagic.ui.UiKit.MUTED
import com.altomedia.altomagic.ui.UiKit.TEXT
import com.altomedia.altomagic.ui.Palette.RED

/**
 * Shown when POWER is pressed with an empty jack.
 *
 * The unit is silent and deaf by design without the TRRS headset, so the press has to
 * explain itself instead of doing nothing. The sheet closes by itself the moment the jack
 * is detected; the POWER key still does the switching on, because plugging a cable must
 * never start a stream on its own.
 */
class HeadsetSheet(context: Context) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    init {
        setContentView(build(context) { dismiss() })
        setCancelable(true)
        setCanceledOnTouchOutside(true)
    }

    companion object {
        const val TITLE = "HUBUNGKAN HEADSET"

        fun build(context: Context, onClose: () -> Unit): View {
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = UiKit.rounded(CARD, UiKit.dp(context, 10f).toFloat(), RED)
                setPadding(
                    UiKit.dp(context, 16f), UiKit.dp(context, 14f),
                    UiKit.dp(context, 16f), UiKit.dp(context, 14f),
                )
            }
            card.addView(
                UiKit.text(context, "JACK 3,5 mm BELUM TERISI", 14f, RED, bold = true)
                    .apply { letterSpacing = 0.08f },
            )
            card.addView(
                UiKit.text(
                    context,
                    "Unit ini mengeluarkan suara dan membaca gitar hanya lewat headset TRRS. " +
                        "Speaker dan mikrofon ponsel sengaja dimatikan supaya tidak terjadi umpan balik.",
                    12f,
                    TEXT,
                ).apply {
                    setLineSpacing(UiKit.dp(context, 3f).toFloat(), 1f)
                    setPadding(0, UiKit.dp(context, 8f), 0, 0)
                },
            )
            column.addView(card)

            val steps = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, UiKit.dp(context, 14f), 0, 0)
            }
            steps.addView(UiKit.label(context, "LANGKAH"))
            steps.addView(step(context, "1", "Colok headset TRRS ke jack 3,5 mm ponsel."))
            steps.addView(step(context, "2", "Popup ini menutup sendiri begitu jack terdeteksi."))
            steps.addView(step(context, "3", "Tekan POWER pada panel untuk menyalakan unit."))
            column.addView(steps)

            column.addView(
                UiKit.text(
                    context,
                    "Tanpa headset aplikasi tetap terbuka dan seluruh panel terlihat; " +
                        "hanya POWER yang menunggu jack.",
                    11f,
                    MUTED,
                ).apply { setPadding(0, UiKit.dp(context, 12f), 0, 0) },
            )

            val actions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, UiKit.dp(context, 16f), 0, 0)
            }
            actions.addView(
                UiKit.button(context, "TUTUP", primary = true).apply { setOnClickListener { onClose() } },
            )
            column.addView(actions)

            return UiKit.sheet(
                context,
                TITLE,
                UiKit.scroll(context, column),
                widthFraction = 0.72f,
                wrapHeight = true,
            ) { onClose() }
        }

        private fun step(context: Context, number: String, text: String): View =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(context, 6f), 0, 0)
                addView(
                    UiKit.text(context, number, 13f, AMBER, bold = true).apply {
                        width = UiKit.dp(context, 20f)
                    },
                )
                addView(
                    UiKit.text(context, text, 12f, TEXT).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    },
                )
            }
    }
}
