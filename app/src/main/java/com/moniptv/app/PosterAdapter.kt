package com.moniptv.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/** Grille de jaquettes (Films, Séries). */
class PosterAdapter(
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Int) -> Unit,
) : RecyclerView.Adapter<PosterAdapter.VH>() {

    private var items: List<Entry> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Entry>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val poster: ImageView = v.findViewById(R.id.poster)
        val placeholderTitle: TextView = v.findViewById(R.id.placeholderTitle)
        val rating: TextView = v.findViewById(R.id.rating)
        val star: ImageView = v.findViewById(R.id.star)
        val title: TextView = v.findViewById(R.id.title)
        val info: TextView = v.findViewById(R.id.info)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_poster, parent, false)
        // sélection : la jaquette grossit et passe devant ses voisines (ombre plus marquée)
        v.setOnFocusChangeListener { view, hasFocus ->
            val s = if (hasFocus) 1.1f else 1f
            view.animate().scaleX(s).scaleY(s).translationZ(if (hasFocus) 14f else 0f).setDuration(150).start()
            (view as android.view.ViewGroup).findViewById<TextView>(R.id.title).paint.isFakeBoldText = hasFocus
            view.findViewById<TextView>(R.id.title).invalidate()
        }
        return VH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        if (!h.itemView.hasFocus()) {
            // vue recyclée : on repart d'une jaquette normale
            h.itemView.scaleX = 1f; h.itemView.scaleY = 1f; h.itemView.translationZ = 0f
            h.title.paint.isFakeBoldText = false
        }
        h.title.text = e.name
        h.info.text = e.info
        h.info.visibility = if (e.info.isBlank()) View.INVISIBLE else View.VISIBLE  // même hauteur pour toutes les jaquettes
        h.placeholderTitle.text = e.name
        h.placeholderTitle.visibility = if (e.logo.isNullOrBlank()) View.VISIBLE else View.GONE
        h.poster.load(e.logo) {
            placeholder(R.drawable.poster_placeholder)
            error(R.drawable.poster_placeholder)
            crossfade(true)
            listener(onError = { _, _ -> h.placeholderTitle.visibility = View.VISIBLE })
        }
        val r = e.rating
        h.rating.visibility = if (r.isNullOrBlank()) View.GONE else View.VISIBLE
        h.rating.text = r.orEmpty()
        h.star.visibility = if (Favorites.isFav(e)) View.VISIBLE else View.GONE
        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        h.itemView.setOnLongClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onLongClick(p)
            true
        }
    }
}
