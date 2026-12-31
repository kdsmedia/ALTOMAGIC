package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout

/** Read-only documentation page. It never touches presets or audio parameters. */
object PedalInfo {

    class Pedal(val title: String, val knobs: List<Pair<String, String>>)

    fun load(context: Context): Pair<List<Pedal>, String> {
        val text = context.assets.open("pedal_info.txt").bufferedReader().use { it.readText() }
        val pedals = text.substringBefore("@MASTER").split("# ").filter { it.isNotBlank() }.map { block ->
            val lines = block.trim().lines()
            Pedal(lines.first(), lines.drop(1).map { it.substringBefore('|') to it.substringAfter('|') })
        }
        return pedals to text.substringAfter("@MASTER").trim()
    }

    fun show(context: Context) {
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(build(context) { dialog.dismiss() })
        dialog.show()
    }

    private fun build(context: Context, onClose: () -> Unit): View {
        fun dp(v: Float) = UiKit.dp(context, v)
        // Translucent "glass" panel with a soft cyan edge.
        fun glass() = UiKit.rounded(0x99182A44.toInt(), dp(14f).toFloat(), 0x8834C8FF.toInt(), 2f)
        fun label(s: String, size: Float, color: Int = UiKit.TEXT, bold: Boolean = false) =
            UiKit.text(context, s, size, color, bold = bold)
        fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun card() = column().apply {
            background = glass()
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        }
        fun gap(top: Float = 10f) =
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
        fun row(views: List<View>) = LinearLayout(context).apply {
            views.forEachIndexed { i, v ->
                addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8f) })
            }
        }
        fun button(s: String, onClick: () -> Unit) = label(s, 13f, ConsoleSkin.CYAN, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(11f), dp(8f), dp(11f))
            background = glass()
            setOnClickListener { onClick() }
        }
        fun search(hintText: String) = EditText(context).apply {
            hint = hintText
            setSingleLine()
            textSize = 13f
            setTextColor(UiKit.TEXT)
            setHintTextColor(0xFF8FA8C4.toInt())
            background = glass()
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }

        val (pedals, master) = load(context)
        val page = column().apply { setPadding(dp(16f), dp(14f), dp(16f), dp(24f)) }
        page.addView(button("‹  KEMBALI", onClose))
        page.addView(label("ALTOMAGIC", 26f, ConsoleSkin.CYAN, true), gap())
        page.addView(label("MASTER ACTIVE PEDAL MIXER", 16f, bold = true))
        page.addView(label("COMPLETE PEDAL DOCUMENTATION", 12f, 0xFF8FA8C4.toInt()))
        page.addView(
            row(
                listOf("TOTAL PEDAL\n20", "POTENSIO PER PEDAL\n11", "TOTAL POTENSIO\n220").map {
                    card().apply { addView(label(it, 13f, bold = true).apply { gravity = Gravity.CENTER }) }
                },
            ),
            gap(),
        )
        val pedalQuery = search("SEARCH PEDAL")
        val knobQuery = search("SEARCH POTENSIO")
        page.addView(row(listOf(pedalQuery, knobQuery)), gap())

        val details = mutableListOf<View>()
        val cards = mutableListOf<View>()
        page.addView(
            row(
                listOf(
                    button("OPEN ALL") { details.forEach { it.visibility = View.VISIBLE } },
                    button("CLOSE ALL") { details.forEach { it.visibility = View.GONE } },
                ),
            ),
            gap(),
        )
        pedals.forEachIndexed { index, pedal ->
            val detail = column().apply { visibility = View.GONE }
            pedal.knobs.forEachIndexed { k, (name, about) ->
                detail.addView(label("${k + 1}. $name", 13f, ConsoleSkin.CYAN, true), gap(6f))
                detail.addView(label(about, 12f))
            }
            val box = card()
            box.addView(
                label("${index + 1}. ${pedal.title}\n${pedal.knobs.size} POTENSIO", 14f, bold = true).apply {
                    setOnClickListener {
                        detail.visibility = if (detail.visibility == View.GONE) View.VISIBLE else View.GONE
                    }
                },
            )
            box.addView(detail)
            details.add(detail)
            cards.add(box)
            page.addView(box, gap(8f))
        }
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val p = pedalQuery.text.toString().trim()
                val q = knobQuery.text.toString().trim()
                pedals.forEachIndexed { i, pedal ->
                    val hit = q.isEmpty() || pedal.knobs.any {
                        it.first.contains(q, true) || it.second.contains(q, true)
                    }
                    cards[i].visibility = if (hit && pedal.title.contains(p, true)) View.VISIBLE else View.GONE
                    if (q.isNotEmpty() && hit) details[i].visibility = View.VISIBLE
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        }
        pedalQuery.addTextChangedListener(watcher)
        knobQuery.addTextChangedListener(watcher)
        page.addView(card().apply { addView(label(master, 13f)) }, gap(14f))
        return UiKit.scroll(context, page).apply { setBackgroundColor(0xFF07101C.toInt()) }
    }
}
