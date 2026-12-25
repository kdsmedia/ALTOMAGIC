package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.altomedia.altomagic.model.ModuleDef
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset

/**
 * "PILIH PEDAL": the whole pedalboard as one list, each row carrying the printed model
 * code (CP-2, AW-1, SG-1, CB-0, OD-1, DS-3, FZ-4, AP-5, CB-1, EQ-3, OC-1, PS-2, CH-5,
 * FL-6, PH-7, TR-8, DL-4, TE-7, RV-7, SR-5). Tapping a row opens that pedal's console.
 */
class PedalPickerSheet(
    context: Context,
    preset: Preset,
    private val onPick: (String) -> Unit,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    init {
        setContentView(build(context, preset, onPick) { dismiss() })
    }

    companion object {
        /** Rows of the picker: the 20 pedals in chain order, global last. */
        fun pedals(): List<ModuleDef> = Modules.PEDALS + Modules.GLOBAL

        fun build(
            context: Context,
            preset: Preset,
            onPick: (String) -> Unit,
            onClose: () -> Unit,
        ): View {
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            column.addView(UiKit.label(context, "${pedals().size} PEDAL · KETUK UNTUK BUKA KONSOL"))

            val list = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, UiKit.dp(context, 4f), 0, UiKit.dp(context, 4f))
            }
            pedals().forEach { module -> list.addView(row(context, module, preset, onPick, onClose)) }
            column.addView(
                UiKit.scroll(context, list),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    topMargin = UiKit.dp(context, 6f)
                },
            )

            val actions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            actions.addView(UiKit.button(context, "TUTUP").apply { setOnClickListener { onClose() } })
            column.addView(actions)

            return UiKit.sheet(context, "Pilih pedal", column, widthFraction = 0.54f) { onClose() }
        }

        private fun row(
            context: Context,
            module: ModuleDef,
            preset: Preset,
            onPick: (String) -> Unit,
            onClose: () -> Unit,
        ): LinearLayout {
            val on = preset.isOn(module.id)
            return LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiKit.dp(context, 9f), 0, UiKit.dp(context, 9f))
                setOnClickListener {
                    onPick(module.id)
                    onClose()
                }
                addView(
                    View(context).apply {
                        background = UiKit.rounded(if (on) module.accent else UiKit.STROKE, UiKit.dp(context, 4f).toFloat())
                        layoutParams = LinearLayout.LayoutParams(UiKit.dp(context, 8f), UiKit.dp(context, 8f)).apply {
                            marginEnd = UiKit.dp(context, 12f)
                        }
                    },
                )
                addView(
                    UiKit.text(context, module.title.uppercase(), 14f, UiKit.TEXT, bold = true).apply {
                        letterSpacing = 0.05f
                    },
                )
                addView(
                    UiKit.text(context, " · ${module.code}", 13f, if (on) UiKit.TEXT else UiKit.MUTED, bold = true).apply {
                        letterSpacing = 0.08f
                        setPadding(0, UiKit.dp(context, 2f), 0, 0)
                    },
                )
            }
        }

    }
}
