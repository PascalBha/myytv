package com.moniptv.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/**
 * Rangée « Favoris » de l'accueil : les premiers favoris, puis une carte « Tous les favoris (N) »
 * quand il y en a davantage.
 */
class FavAdapter(
    private val onClick: (Entry) -> Unit,
    private val onLongClick: (Entry) -> Unit,
    private val onSeeAll: () -> Unit,
) : RecyclerView.Adapter<FavAdapter.VH>() {

    private var items: List<Entry> = emptyList()
    private var total = 0

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Entry>, totalCount: Int = list.size) {
        items = list
        total = totalCount
        notifyDataSetChanged()
    }

    /** La carte « Gérer les favoris » est là dès qu'il existe au moins un favori. */
    private val hasSeeAll get() = total > 0

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logo: ImageView = v.findViewById(R.id.logo)
        val title: TextView = v.findViewById(R.id.title)
        val kind: TextView = v.findViewById(R.id.kind)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_fav_card, parent, false)
        v.focusZoom(1.07f)
        return VH(v)
    }

    override fun getItemCount() = items.size + if (hasSeeAll) 1 else 0

    override fun onBindViewHolder(h: VH, position: Int) {
        if (position >= items.size) {
            // Carte « Tous les favoris »
            h.title.text = "Gérer les favoris ($total)"
            h.logo.setImageResource(R.drawable.ic_star)
            h.logo.setColorFilter(androidx.core.content.ContextCompat.getColor(h.itemView.context, R.color.gold))
            h.kind.text = "TOUS"
            h.kind.setBackgroundResource(R.drawable.tag_bg)
            h.itemView.setOnClickListener { onSeeAll() }
            h.itemView.setOnLongClickListener { onSeeAll(); true }
            return
        }
        val e = items[position]
        h.logo.clearColorFilter()
        h.title.text = e.name
        h.logo.load(e.logo) {
            placeholder(e.kind.icon())
            error(e.kind.icon())
            crossfade(false)
        }
        h.kind.text = when (e.kind) {
            Kind.LIVE -> "DIRECT"
            Kind.MOVIE -> if (e.url?.contains("/series/") == true) "ÉPISODE" else "FILM"
            Kind.SERIES -> "SÉRIE"
        }
        h.kind.setBackgroundResource(R.drawable.tag_bg)
        h.itemView.setOnClickListener { onClick(e) }
        h.itemView.setOnLongClickListener { onLongClick(e); true }
    }
}

fun Kind.icon(): Int = when (this) {
    Kind.LIVE -> R.drawable.ic_live
    Kind.MOVIE -> R.drawable.ic_movie
    Kind.SERIES -> R.drawable.ic_series
}
