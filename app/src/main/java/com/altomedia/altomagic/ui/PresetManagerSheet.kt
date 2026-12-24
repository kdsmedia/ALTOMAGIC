package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.altomedia.altomagic.model.Modules
import com.altomedia.altomagic.model.Preset
import com.altomedia.altomagic.model.PresetRepository
import kotlin.math.roundToInt

/** Bank browser with search, favourites and user presets. */
class PresetManagerSheet(
    context: Context,
    private val repo: PresetRepository,
    private val current: Preset,
    private val onLoad: (Preset) -> Unit,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    private val ctx = context
    private val items = ArrayList<Preset>()
    private val adapter = PresetAdapter(items) { preset -> load(preset) }
    private var query = ""
    private var tab = 0
    private val chips = ArrayList<TextView>()

    init {
        val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val search = EditText(ctx).apply {
            hint = "SEARCH PRESET / TAG…"
            setHintTextColor(0xFF66707A.toInt())
            setTextColor(UiKit.TEXT)
            textSize = 13f
            background = UiKit.rounded(0xFF11151A.toInt(), UiKit.dp(ctx, 8f).toFloat(), UiKit.STROKE)
            setPadding(UiKit.dp(ctx, 14f), UiKit.dp(ctx, 8f), UiKit.dp(ctx, 14f), UiKit.dp(ctx, 8f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString().orEmpty()
                    refresh()
                }

                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        column.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val tabs = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(ctx, 12f), 0, UiKit.dp(ctx, 10f))
        }
        val labels = listOf("ALL PRESETS", "FAVOURITES", "USER")
        labels.forEachIndexed { index, label ->
            val chip = UiKit.text(ctx, label, 12f, UiKit.MUTED, bold = true).apply {
                letterSpacing = 0.12f
                setPadding(UiKit.dp(ctx, 16f), UiKit.dp(ctx, 8f), UiKit.dp(ctx, 16f), UiKit.dp(ctx, 8f))
                setOnClickListener {
                    tab = index
                    refresh()
                }
            }
            chips.add(chip)
            tabs.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = UiKit.dp(ctx, 8f)
            })
        }
        column.addView(tabs)

        val recycler = RecyclerView(ctx).apply {
            layoutManager = GridLayoutManager(ctx, 3)
            adapter = this@PresetManagerSheet.adapter
            setPadding(0, 0, 0, UiKit.dp(ctx, 8f))
            clipToPadding = false
        }
        column.addView(recycler, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(UiKit.sheet(ctx, "Preset manager", column) { dismiss() })
        refresh()
    }

    private fun refresh() {
        items.clear()
        items.addAll(
            when (tab) {
                1 -> repo.favourites()
                2 -> repo.all().filter { repo.isUser(it.bank, it.slot) }
                else -> repo.search(query)
            },
        )
        adapter.notifyDataSetChanged()
        chips.forEachIndexed { index, chip ->
            chip.setTextColor(if (index == tab) UiKit.AMBER else UiKit.MUTED)
        }
    }

    private fun load(preset: Preset) {
        onLoad(preset)
        dismiss()
    }

    private inner class PresetAdapter(
        private val data: List<Preset>,
        private val onClick: (Preset) -> Unit,
    ) : RecyclerView.Adapter<PresetAdapter.Holder>() {

        inner class Holder(val view: LinearLayout) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f), UiKit.dp(ctx, 12f), UiKit.dp(ctx, 10f))
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { setMargins(UiKit.dp(ctx, 4f), UiKit.dp(ctx, 4f), UiKit.dp(ctx, 4f), UiKit.dp(ctx, 4f)) }
            }
            return Holder(card)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val preset = data[position]
            val card = holder.view
            card.removeAllViews()
            val active = preset.bank == current.bank && preset.slot == current.slot
            card.background = UiKit.rounded(
                0xFF12171C.toInt(),
                UiKit.dp(ctx, 10f).toFloat(),
                if (active) UiKit.AMBER else UiKit.STROKE,
                if (active) 2f else 1f,
            )

            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(
                UiKit.text(ctx, preset.slotLabel, 10f, UiKit.MUTED, bold = true).apply {
                    letterSpacing = 0.14f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            val favourite = repo.isFavourite(preset)
            header.addView(
                UiKit.text(ctx, if (favourite) "★" else "☆", 15f, if (favourite) UiKit.AMBER else 0xFF4A535C.toInt()).apply {
                    setOnClickListener {
                        repo.toggleFavourite(preset)
                        notifyItemChanged(position)
                    }
                },
            )
            card.addView(header)
            card.addView(
                UiKit.text(ctx, preset.name, 14f, UiKit.TEXT, bold = true).apply {
                    setPadding(0, UiKit.dp(ctx, 4f), 0, UiKit.dp(ctx, 2f))
                    maxLines = 1
                },
            )
            card.addView(UiKit.text(ctx, preset.genre.ifBlank { "—" }, 10f, UiKit.MUTED))

            val chain = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(ctx, 8f), 0, 0)
            }
            Modules.ALL.forEach { module ->
                val dot = View(ctx).apply {
                    background = UiKit.rounded(
                        if (preset.isOn(module.id)) module.accent else 0xFF232A31.toInt(),
                        3f,
                    )
                }
                chain.addView(dot, LinearLayout.LayoutParams(0, UiKit.dp(ctx, 4f), 1f).apply {
                    marginEnd = UiKit.dp(ctx, 2f)
                })
            }
            card.addView(chain)
            card.addView(
                UiKit.text(ctx, "${preset.tempo.roundToInt()} BPM", 9f, UiKit.MUTED).apply {
                    setPadding(0, UiKit.dp(ctx, 6f), 0, 0)
                },
            )

            card.setOnClickListener { onClick(preset) }
        }

        override fun getItemCount(): Int = data.size
    }
}
