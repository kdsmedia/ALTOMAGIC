package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.altomedia.altomagic.model.Modules

/**
 * "EDIT" → the signal order of the mono lane.
 *
 * The chain walks the mono pedals in the order stored here, so this is not a display
 * preference: moving DRIVE in front of COMP changes what the drives see. The stereo
 * bus (vibrato, rotary, delay, tape, reverb) and the maximizer are printed below the
 * lane with a lock, because those stages hand a left/right pair to each other and to
 * the output, so their place is fixed.
 */
class ChainOrderSheet(
    context: Context,
    initial: List<String>,
    private val onMove: (List<String>) -> Unit,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    private val order: MutableList<String> = Modules.sanitizeChain(initial).toMutableList()
    private lateinit var lane: LinearLayout
    private lateinit var header: TextView

    init {
        setContentView(build(context))
    }

    private fun build(context: Context): View {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        header = UiKit.label(context, "")
        column.addView(header)

        lane = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(context, 4f), 0, UiKit.dp(context, 4f))
        }
        column.addView(
            UiKit.scroll(context, lane),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = UiKit.dp(context, 6f)
            },
        )

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        actions.addView(
            UiKit.button(context, "RESET").apply {
                setOnClickListener { reset() }
            },
        )
        actions.addView(
            UiKit.button(context, "SELESAI", primary = true).apply {
                setOnClickListener { dismiss() }
            },
        )
        column.addView(actions)

        render(context)
        return UiKit.sheet(context, "Urutan efek", column, widthFraction = 0.6f) { dismiss() }
    }

    private fun reset() {
        order.clear()
        order.addAll(Modules.DEFAULT_CHAIN)
        render(context)
        onMove(order.toList())
    }

    private fun move(moduleId: String, delta: Int) {
        val from = order.indexOf(moduleId)
        val to = from + delta
        // Only the mono lane moves: the stereo bus and the maximizer keep their place.
        if (from < 0 || to < 0 || to >= Modules.MONO_LANE.size) return
        val moved = order.toMutableList()
        moved.removeAt(from)
        moved.add(to, moduleId)
        order.clear()
        order.addAll(Modules.sanitizeChain(moved))
        render(context)
        onMove(order.toList())
    }

    private fun render(context: Context) {
        header.text = "LANE MONO · ${Modules.MONO_LANE.size} PEDAL · GESER DENGAN ▲ ▼"
        lane.removeAllViews()
        Modules.MONO_LANE.forEachIndexed { index, id -> lane.addView(row(context, index, id)) }
        lane.addView(
            UiKit.section(context, "TERKUNCI · STEREO BUS & OUTPUT").apply {
                setPadding(0, UiKit.dp(context, 12f), 0, UiKit.dp(context, 2f))
            },
        )
        (Modules.STEREO_BUS + Modules.TAIL_ID).forEach { id ->
            val module = Modules.byId(id)
            lane.addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiKit.dp(context, 7f), 0, UiKit.dp(context, 7f))
                    addView(
                        UiKit.text(context, "${order.indexOf(id) + 1}.", 13f, UiKit.MUTED, bold = true).apply {
                            width = UiKit.dp(context, 34f)
                        },
                    )
                    addView(UiKit.text(context, module.title.uppercase(), 14f, UiKit.MUTED, bold = true))
                    addView(
                        UiKit.text(context, " · ${module.code}", 12f, UiKit.MUTED).apply {
                            setPadding(0, UiKit.dp(context, 2f), 0, 0)
                        },
                    )
                    addView(
                        UiKit.text(context, "PIN", 10f, UiKit.MUTED, bold = true).apply {
                            letterSpacing = 0.14f
                            setPadding(UiKit.dp(context, 12f), 0, 0, 0)
                        },
                    )
                },
            )
        }
    }

    private fun row(context: Context, index: Int, id: String): LinearLayout {
        val module = Modules.byId(id)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiKit.dp(context, 7f), 0, UiKit.dp(context, 7f))
            addView(
                UiKit.text(context, "${index + 1}.", 13f, UiKit.MUTED, bold = true).apply {
                    width = UiKit.dp(context, 34f)
                },
            )
            addView(UiKit.text(context, module.title.uppercase(), 14f, UiKit.TEXT, bold = true))
            addView(
                UiKit.text(context, " · ${module.code}", 12f, UiKit.MUTED).apply {
                    setPadding(0, UiKit.dp(context, 2f), 0, 0)
                },
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    gravity = Gravity.END
                    addView(arrow(context, "▲", index > 0) { move(id, -1) })
                    addView(arrow(context, "▼", index < Modules.MONO_LANE.size - 1) { move(id, 1) })
                },
            )
        }
    }

    private fun arrow(context: Context, glyph: String, enabled: Boolean, onClick: () -> Unit): TextView =
        UiKit.text(context, glyph, 15f, if (enabled) UiKit.TEXT else UiKit.STROKE, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(UiKit.dp(context, 14f), UiKit.dp(context, 4f), UiKit.dp(context, 14f), UiKit.dp(context, 4f))
            setOnClickListener { if (enabled) onClick() }
        }
}
