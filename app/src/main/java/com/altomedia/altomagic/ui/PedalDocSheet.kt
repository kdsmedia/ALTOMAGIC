package com.altomedia.altomagic.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.altomedia.altomagic.model.DocPedal
import com.altomedia.altomagic.model.PedalDoc

/**
 * The information page behind the SETING page's INFO key: the owner's MASTER ACTIVE PEDAL
 * MIXER document, every pedal and every potentiometer, readable and searchable.
 *
 * It is a reading page only - no callback reaches the engine, a preset or a parameter - so
 * opening it can never change the sound.
 */
class PedalDocSheet(private val context: Context) {

    /** One pedal card: its header, its pot rows, and whether it is open. */
    private class Card(val pedal: DocPedal, val header: View, val body: LinearLayout) {
        var open = false
        val potRows = ArrayList<Pair<View, String>>()
    }

    private val cards = ArrayList<Card>()
    private lateinit var list: LinearLayout
    private lateinit var emptyNote: TextView

    /** The whole page, built without a window so a test can render it. */
    fun build(onClose: () -> Unit): View {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(header())
        column.addView(stats())
        column.addView(searchRow())
        column.addView(bulkRow())
        list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        PedalDoc.pedals.forEach { pedal -> addCard(pedal) }
        emptyNote = UiKit.text(context, "TIDAK ADA PEDAL YANG COCOK", 14f, UiKit.MUTED, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(context, 18f), 0, UiKit.dp(context, 18f))
            visibility = View.GONE
        }
        list.addView(emptyNote)
        column.addView(list)
        column.addView(masterSpec())
        column.addView(endOfSpec())
        return UiKit.sheet(
            context,
            "\u2139 INFORMASI PEDAL & POTENSIO",
            UiKit.scroll(context, column),
            widthFraction = 0.92f,
            heightFraction = 0.94f,
        ) { onClose() }
    }

    /** The page as a dialog the caller shows, so a failed attach is recorded, not fatal. */
    fun dialog(onClose: () -> Unit): android.app.Dialog {
        val dialog = android.app.Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.setContentView(build(onClose))
        dialog.setCanceledOnTouchOutside(false)
        return dialog
    }

    // ---------------------------------------------------------------- header and stats

    private fun header(): View {
        val head = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, UiKit.dp(context, 10f))
        }
        head.addView(
            UiKit.text(context, "ALTOMAGIC", 34f, UiKit.TEXT, bold = true).apply {
                letterSpacing = 0.16f
                gravity = Gravity.CENTER
            },
        )
        head.addView(
            UiKit.text(context, PedalDoc.TITLE, 18f, UiKit.CYAN, bold = true).apply {
                letterSpacing = 0.10f
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(context, 2f), 0, 0)
            },
        )
        head.addView(
            UiKit.text(context, PedalDoc.SUBTITLE, 12f, UiKit.MUTED, bold = true).apply {
                letterSpacing = 0.14f
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(context, 4f), 0, 0)
            },
        )
        return head
    }

    private fun stats(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(context, 6f), 0, UiKit.dp(context, 10f))
        }
        row.addView(stat("TOTAL PEDAL", PedalDoc.TOTAL_PEDALS.toString()), weight())
        row.addView(stat("POTENSIO PER PEDAL", PedalDoc.POTS_PER_PEDAL.toString()), weight())
        row.addView(stat("TOTAL POTENSIO", PedalDoc.TOTAL_POTS.toString()), weight())
        return row
    }

    private fun weight(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = UiKit.dp(context, 8f)
        }

    private fun stat(label: String, value: String): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = glass(UiKit.CYAN, 0x14)
            setPadding(UiKit.dp(context, 10f), UiKit.dp(context, 10f), UiKit.dp(context, 10f), UiKit.dp(context, 10f))
        }
        card.addView(
            UiKit.text(context, value, 30f, UiKit.CYAN, bold = true).apply { gravity = Gravity.CENTER },
        )
        card.addView(
            UiKit.text(context, label, 10f, UiKit.MUTED, bold = true).apply {
                letterSpacing = 0.12f
                gravity = Gravity.CENTER
            },
        )
        return card
    }

    /** A glass plate: translucent fill, a lit hairline and a soft corner radius. */
    private fun glass(edge: Int, alpha: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = UiKit.dp(context, 14f).toFloat()
        setColor((alpha shl 24) or (edge and 0x00FFFFFF))
        setStroke(UiKit.dp(context, 1f), 0x55FFFFFF or (edge and 0x00FFFFFF))
    }

    // ---------------------------------------------------------------- search and bulk

    private lateinit var pedalQuery: EditText
    private lateinit var potQuery: EditText

    private fun searchRow(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiKit.dp(context, 8f))
        }
        pedalQuery = searchField("CARI PEDAL")
        potQuery = searchField("CARI POTENSIO")
        row.addView(pedalQuery, weight())
        row.addView(potQuery, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun searchField(hint: String): EditText = EditText(context).apply {
        this.hint = hint
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT
        textSize = 13f
        setTextColor(UiKit.TEXT)
        setHintTextColor(UiKit.MUTED)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(UiKit.dp(context, 12f), UiKit.dp(context, 10f), UiKit.dp(context, 12f), UiKit.dp(context, 10f))
        background = glass(UiKit.CYAN, 0x10)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = filter()
        })
    }

    private fun bulkRow(): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiKit.dp(context, 10f))
        }
        row.addView(
            UiKit.button(context, "OPEN ALL").apply {
                setOnClickListener { setAll(open = true) }
            },
            weight(),
        )
        row.addView(
            UiKit.button(context, "CLOSE ALL").apply {
                setOnClickListener { setAll(open = false) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        return row
    }

    private fun setAll(open: Boolean) {
        cards.forEach { card ->
            card.open = open
            card.body.visibility = if (open) View.VISIBLE else View.GONE
        }
        filter()
    }

    // ---------------------------------------------------------------- pedal cards

    private fun addCard(pedal: DocPedal) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(UiKit.CYAN, 0x0E)
            setPadding(UiKit.dp(context, 12f), UiKit.dp(context, 10f), UiKit.dp(context, 12f), UiKit.dp(context, 10f))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            UiKit.text(context, "%02d".format(pedal.number), 16f, UiKit.CYAN, bold = true).apply {
                setPadding(0, 0, UiKit.dp(context, 10f), 0)
            },
        )
        val names = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        names.addView(
            UiKit.text(context, "${pedal.name} \u00b7 ${pedal.category}", 17f, UiKit.TEXT, bold = true),
        )
        names.addView(
            UiKit.text(context, "${pedal.pots.size} POTENSIO", 11f, UiKit.MUTED, bold = true).apply {
                letterSpacing = 0.10f
            },
        )
        header.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(
            UiKit.text(context, "\u25bc", 16f, UiKit.CYAN, bold = true),
        )
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, UiKit.dp(context, 8f), 0, 0)
        }
        val entry = Card(pedal, header, body)
        pedal.pots.forEachIndexed { index, pot ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(context, 3f), 0, UiKit.dp(context, 3f))
            }
            row.addView(
                UiKit.text(context, "%2d.".format(index + 1), 13f, UiKit.MUTED, bold = true).apply {
                    setPadding(0, 0, UiKit.dp(context, 8f), 0)
                },
            )
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(UiKit.text(context, pot.name, 14f, UiKit.AMBER, bold = true))
            texts.addView(UiKit.text(context, pot.note, 13f, UiKit.MUTED))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(row)
            entry.potRows.add(row to "${pot.name} ${pot.note}".lowercase())
        }
        header.setOnClickListener {
            entry.open = !entry.open
            body.visibility = if (entry.open) View.VISIBLE else View.GONE
        }
        card.addView(header)
        card.addView(body)
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, UiKit.dp(context, 8f))
        }
        wrapper.addView(card)
        list.addView(wrapper)
        cards.add(entry)
    }

    // ---------------------------------------------------------------- filtering

    private fun filter() {
        val pedalNeedle = if (::pedalQuery.isInitialized) pedalQuery.text.toString().trim().lowercase() else ""
        val potNeedle = if (::potQuery.isInitialized) potQuery.text.toString().trim().lowercase() else ""
        var visible = 0
        cards.forEach { card ->
            val pedalHit = pedalNeedle.isEmpty() ||
                card.pedal.name.lowercase().contains(pedalNeedle) ||
                card.pedal.category.lowercase().contains(pedalNeedle) ||
                card.pedal.number.toString() == pedalNeedle
            var potsShown = 0
            card.potRows.forEach { (row, haystack) ->
                val hit = potNeedle.isEmpty() || haystack.contains(potNeedle)
                row.visibility = if (hit) View.VISIBLE else View.GONE
                if (hit) potsShown++
            }
            // A pot search opens the cards it found something in, so the player never has
            // to tap through twenty accordions after typing.
            if (potNeedle.isNotEmpty()) {
                card.body.visibility = if (potsShown > 0) View.VISIBLE else View.GONE
            } else {
                card.body.visibility = if (card.open) View.VISIBLE else View.GONE
            }
            val show = pedalHit && (potNeedle.isEmpty() || potsShown > 0)
            card.header.parent.let { parent ->
                (parent as? View)?.visibility = if (show) View.VISIBLE else View.GONE
            }
            if (show) visible++
        }
        emptyNote.visibility = if (visible == 0) View.VISIBLE else View.GONE
    }

    // ---------------------------------------------------------------- the closing sections

    private fun masterSpec(): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(UiKit.AMBER, 0x14)
            setPadding(UiKit.dp(context, 12f), UiKit.dp(context, 12f), UiKit.dp(context, 12f), UiKit.dp(context, 12f))
        }
        card.addView(
            UiKit.text(context, "MASTER SPECIFICATION", 17f, UiKit.AMBER, bold = true).apply {
                letterSpacing = 0.10f
            },
        )
        card.addView(rule())
        card.addView(specLine("TOTAL PEDAL", PedalDoc.TOTAL_PEDALS.toString()))
        card.addView(specLine("POTENSIO PER PEDAL", PedalDoc.POTS_PER_PEDAL.toString()))
        card.addView(specLine("TOTAL POTENSIO", PedalDoc.TOTAL_POTS.toString()))
        card.addView(
            UiKit.text(context, "KETENTUAN:", 13f, UiKit.TEXT, bold = true).apply {
                setPadding(0, UiKit.dp(context, 10f), 0, UiKit.dp(context, 4f))
            },
        )
        PedalDoc.ketentuan.forEach { line ->
            card.addView(
                UiKit.text(context, "\u2022  $line", 13f, UiKit.MUTED).apply {
                    setPadding(0, UiKit.dp(context, 2f), 0, 0)
                },
            )
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(context, 6f), 0, UiKit.dp(context, 8f))
            addView(card)
        }
    }

    private fun specLine(label: String, value: String): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(context, 2f), 0, 0)
        }
        row.addView(
            UiKit.text(context, "$label :", 13f, UiKit.MUTED, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(UiKit.text(context, value, 13f, UiKit.TEXT, bold = true))
        return row
    }

    private fun rule(): View = View(context).apply {
        setBackgroundColor(0x33FFFFFF)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(context, 1f)).apply {
            topMargin = UiKit.dp(context, 6f)
            bottomMargin = UiKit.dp(context, 4f)
        }
    }

    private fun endOfSpec(): View = UiKit.text(context, "END OF SPEC", 12f, UiKit.MUTED, bold = true).apply {
        letterSpacing = 0.18f
        gravity = Gravity.CENTER
        setPadding(0, UiKit.dp(context, 10f), 0, UiKit.dp(context, 16f))
    }
}
