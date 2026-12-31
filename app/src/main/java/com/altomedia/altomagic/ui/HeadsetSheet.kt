package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.altomedia.altomagic.R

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

        private const val CYAN = 0xFF19C8FF.toInt()
        private const val ALERT = 0xFFFF3B45.toInt()
        private const val BLUE = 0xFF0A78E8.toInt()
        private const val GOLD = 0xFFFFA300.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()

        /** Laid out after the owner's reference picture, scaled down when the screen is short. */
        fun build(context: Context, onClose: () -> Unit): View {
            fun dp(v: Float) = UiKit.dp(context, v)
            fun box(color: Int, radius: Float, stroke: Int? = null) =
                UiKit.rounded(color, dp(radius).toFloat(), stroke, 2f)
            fun line(top: Float, color: Int = 0x662A7FE0) = View(context).apply {
                setBackgroundColor(color)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f))
                    .apply { topMargin = dp(top) }
            }
            fun badge(label: String, color: Int, ink: Int) =
                UiKit.text(context, label, 13f, ink, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = box(color, 12f)
                    layoutParams = LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(22f) }
                }
            fun row(vararg views: View, top: Float = 0f) = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(top), 0, 0)
                views.forEach { addView(it) }
            }

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ConsoleFrameDrawable()
                setPadding(dp(26f), dp(18f), dp(26f), dp(18f))
                isClickable = true
            }
            val logo = ImageView(context).apply {
                setImageResource(R.drawable.altomagic_logo)
                layoutParams = LinearLayout.LayoutParams(dp(48f), dp(48f)).apply { marginEnd = dp(16f) }
            }
            card.addView(row(logo, UiKit.text(context, TITLE, 24f, CYAN, bold = true)))
            card.addView(line(8f))

            val alert = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = box(0xFF2A1426.toInt(), 10f, ALERT)
                setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
                addView(UiKit.text(context, "JACK 3,5 mm BELUM TERISI", 17f, ALERT, bold = true))
                addView(
                    UiKit.text(
                        context,
                        "Unit ini mengeluarkan suara dan membaca gitar hanya lewat headset TRRS. " +
                            "Speaker dan mikrofon ponsel sengaja dimatikan supaya tidak terjadi umpan balik.",
                        12.5f, WHITE,
                    ),
                )
            }
            card.addView(alert, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })

            val tab = UiKit.text(context, "LANGKAH", 14f, WHITE, bold = true).apply {
                letterSpacing = 0.12f
                background = box(BLUE, 8f)
                setPadding(dp(14f), dp(4f), dp(34f), dp(4f))
            }
            card.addView(tab, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14f) })
            card.addView(line(0f, BLUE))
            listOf(
                "Colok headset TRRS ke jack 3,5 mm ponsel.",
                "Popup ini menutup sendiri begitu jack terdeteksi.",
                "Tekan POWER pada panel untuk menyalakan unit.",
            ).forEachIndexed { n, step ->
                card.addView(row(badge("${n + 1}", GOLD, 0xFF101010.toInt()), UiKit.text(context, step, 13.5f, WHITE), top = 6f))
                card.addView(line(6f))
            }
            card.addView(
                row(
                    badge("i", BLUE, WHITE).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12f) },
                    UiKit.text(
                        context,
                        "Tanpa headset aplikasi tetap terbuka dan seluruh panel terlihat; hanya POWER yang menunggu jack.",
                        11f, 0xFFD5E6FF.toInt(),
                    ),
                    top = 8f,
                ),
            )
            val close = UiKit.text(context, "TUTUP", 16f, 0xFF101010.toInt(), bold = true).apply {
                gravity = Gravity.CENTER
                background = box(GOLD, 10f, 0xFFFFD36B.toInt())
                isClickable = true
                setOnClickListener { onClose() }
            }
            card.addView(
                close,
                LinearLayout.LayoutParams(dp(120f), dp(42f)).apply {
                    gravity = Gravity.END
                    topMargin = dp(10f)
                },
            )

            val side = context.resources.displayMetrics.widthPixels / 10
            val holder = FrameLayout(context).apply {
                setPadding(side, dp(12f), side, dp(12f))
                addView(card)
            }
            return FitBox(context, holder).apply { setBackgroundColor(0xB3000000.toInt()) }
        }
    }
}
