package com.moniptv.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/** Liste (logo + titre + étoile), utilisable au doigt comme à la télécommande. */
class RowAdapter(
    private val showImages: Boolean = true,
    /** TTV : catégories en pastilles horizontales. */
    private val chips: Boolean = false,
    /** TTV (Direct, Favoris) : pastilles empilées en colonne, sur toute la largeur. */
    private val column: Boolean = false,
    private val onLongClick: ((Int) -> Unit)? = null,
    private val onClick: (Int) -> Unit,
) : RecyclerView.Adapter<RowAdapter.VH>() {

    data class Row(val title: String, val image: String?, val fav: Boolean = false, val tag: String? = null)

    private var rows: List<Row> = emptyList()

    /** Ligne mise en évidence (catégorie choisie). */
    var selected: Int = -1
        set(value) {
            val old = field
            field = value
            if (old in rows.indices) notifyItemChanged(old)
            if (value in rows.indices) notifyItemChanged(value)
        }

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Row>) {
        rows = list
        notifyDataSetChanged()
    }

    fun update(position: Int, row: Row) {
        if (position !in rows.indices) return
        rows = rows.toMutableList().also { it[position] = row }
        notifyItemChanged(position)
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logoBox: View = v.findViewById(R.id.logoBox)
        val img: ImageView = v.findViewById(R.id.logo)
        val title: TextView = v.findViewById(R.id.title)
        val star: ImageView = v.findViewById(R.id.star)
        val tag: TextView = v.findViewById(R.id.rowTag)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(if (chips) R.layout.item_chip else R.layout.item_row, parent, false).also { v ->
            if (column) {
                val dp = parent.resources.displayMetrics.density
                v.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (34 * dp).toInt()).apply {
                    bottomMargin = (7 * dp).toInt()
                }
            }
        })

    override fun getItemCount() = rows.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val r = rows[position]
        h.title.text = r.title
        if (showImages) {
            h.logoBox.visibility = View.VISIBLE
            h.img.load(r.image) {
                placeholder(R.drawable.ic_live)
                error(R.drawable.ic_live)
                crossfade(false)
            }
        } else {
            h.logoBox.visibility = View.GONE
        }
        h.star.visibility = if (r.fav) View.VISIBLE else View.GONE
        h.tag.visibility = if (r.tag == null) View.GONE else View.VISIBLE
        h.tag.text = r.tag.orEmpty()
        h.itemView.isSelected = position == selected
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        if (onLongClick != null) {
            h.itemView.setOnLongClickListener {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onLongClick.invoke(p)
                true
            }
        } else {
            h.itemView.setOnLongClickListener(null)
        }
    }
}
