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
            card.orientation = LinearLayout.HORIZONTAL
            val active = preset.bank == current.bank && preset.slot == current.slot
            card.background = UiKit.rounded(
                0xFF242B34.toInt(),
                UiKit.dp(ctx, 10f).toFloat(),
                if (active) UiKit.AMBER else UiKit.STROKE,
                if (active) 2f else 1f,
            )

            card.addView(
                View(ctx).apply {
                    background = UiKit.rounded(accentFor(preset), UiKit.dp(ctx, 3f).toFloat())
                },
                LinearLayout.LayoutParams(UiKit.dp(ctx, 4f), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    marginEnd = UiKit.dp(ctx, 12f)
                },
            )

            val body = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(
                UiKit.text(ctx, preset.name, 16f, UiKit.TEXT, bold = true).apply {
                    letterSpacing = 0.04f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            header.addView(
                UiKit.text(ctx, if (repo.isFavourite(preset)) "★" else "☆", 15f, if (repo.isFavourite(preset)) UiKit.AMBER else 0xFF4A535C.toInt())
                    .apply {
                        setPadding(UiKit.dp(ctx, 8f), 0, 0, 0)
                        setOnClickListener {
                            repo.toggleFavourite(preset)
                            notifyItemChanged(position)
                        }
                    },
            )
            body.addView(header)
            body.addView(
                UiKit.text(ctx, describe(preset), 11f, UiKit.MUTED).apply {
                    setPadding(0, UiKit.dp(ctx, 3f), 0, 0)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
            )

            val chain = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(ctx, 8f), 0, 0)
            }
            Modules.ALL.forEach { module ->
                val dot = View(ctx).apply {
                    background = UiKit.rounded(
                        if (preset.isOn(module.id)) module.accent else 0xFF2C343D.toInt(),
                        UiKit.dp(ctx, 4f).toFloat(),
                    )
                }
                chain.addView(dot, LinearLayout.LayoutParams(UiKit.dp(ctx, 8f), UiKit.dp(ctx, 8f)).apply {
                    marginEnd = UiKit.dp(ctx, 3f)
                })
            }
            body.addView(chain)
            card.addView(body)

            val chip = UiKit.text(ctx, preset.genre.ifBlank { "USER" }.uppercase(), 10f, UiKit.AMBER, bold = true)
                .apply {
                    letterSpacing = 0.10f
                    gravity = Gravity.CENTER
                    setPadding(UiKit.dp(ctx, 10f), UiKit.dp(ctx, 4f), UiKit.dp(ctx, 10f), UiKit.dp(ctx, 4f))
                    background = UiKit.rounded(0x1AFF7B00, UiKit.dp(ctx, 9f).toFloat(), 0x66FF7B00, 1f)
                }
            card.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = UiKit.dp(ctx, 10f) })

            card.setOnClickListener { onClick(preset) }
        }

        /** One line under the name: the genre's character, or the chain when it is custom. */
        private fun describe(preset: Preset): String {
            GENRE_LINES[preset.genre.uppercase()]?.let { return it }
            val active = Modules.ALL.filter { preset.isOn(it.id) && it.id != "global" && it.id != "gate" }
            if (active.isEmpty()) return "Bypass · tidak ada pedal aktif"
            return active.joinToString(" → ") { it.title.lowercase().replaceFirstChar { c -> c.uppercase() } }
        }

        private val GENRE_LINES = mapOf(
            "CLEAN" to "Bersih, transparan, sedikit chorus dan reverb ruangan.",
            "BLUES" to "Overdrive hangat ala tube amp, respons dinamis.",
            "ROCK" to "Distorsi British, chorus lebar, delay tape.",
            "METAL" to "Hi-gain rapat, mid scoped, gate agresif anti noise.",
            "FUZZ" to "Fuzz gempat, sustain panjang, sedikit delay.",
            "AMBIENT" to "Delay panjang dan reverb luas untuk tekstur atmosferik.",
            "FUNK" to "Auto-wah sensitif, kompresi rapat, ritmis.",
            "LEAD" to "Distorsi tebal dengan delay dan reverb untuk solo.",
            "ACOUSTIC" to "Untuk gitar akustik: kompresi lembut, tanpa cab sim.",
            "AKUSTIK" to "Untuk gitar akustik: kompresi lembut, tanpa cab sim.",
            "SURF" to "Tremolo klasik dan spring reverb yang basah.",
            "JAZZ" to "Clean hangat, kompresi ringan, reverb tipis.",
            "POP" to "Clean cerah dengan chorus halus dan delay pendek.",
        )

        private fun accentFor(preset: Preset): Int {
            val first = Modules.ALL.firstOrNull { preset.isOn(it.id) && it.id != "global" && it.id != "gate" }
            return first?.accent ?: 0xFF37C871.toInt()
        }

        override fun getItemCount(): Int = data.size
    }
}
