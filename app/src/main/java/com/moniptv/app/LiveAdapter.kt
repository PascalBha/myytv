package com.moniptv.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/**
 * Chaînes du Direct : numéro, logo, nom, programme en cours.
 * [grid] = vignettes (5 par ligne sur télé), sinon lignes façon guide TV.
 */
class LiveAdapter(
    private val grid: Boolean = false,
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Int) -> Unit,
    private val onFocus: (Int) -> Unit,
    /** Demande le programme d'une chaîne (chargé en arrière-plan). */
    private val requestEpg: (Entry) -> Unit,
) : RecyclerView.Adapter<LiveAdapter.VH>() {

    private var items: List<Entry> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Entry>) {
        items = list
        notifyDataSetChanged()
    }

    fun indexOfId(id: String) = items.indexOfFirst { it.id == id }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val num: TextView = v.findViewById(R.id.num)
        val logo: ImageView = v.findViewById(R.id.logo)
        val title: TextView = v.findViewById(R.id.title)
        val star: ImageView = v.findViewById(R.id.star)
        val replay: TextView = v.findViewById(R.id.replayBadge)
        val now: TextView = v.findViewById(R.id.now)
        val progress: ProgressBar = v.findViewById(R.id.progressNow)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(if (grid) R.layout.item_live_card else R.layout.item_live, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        h.num.text = (position + 1).toString()
        if (grid && !h.itemView.hasFocus()) {
            // vue recyclée : on repart d'une vignette normale
            h.itemView.scaleX = 1f; h.itemView.scaleY = 1f; h.itemView.translationZ = 0f
            h.title.paint.isFakeBoldText = false
        }
        h.title.text = e.name
        h.logo.load(e.logo) {
            placeholder(R.drawable.ic_live)
            error(R.drawable.ic_live)
            crossfade(false)
        }
        h.star.visibility = if (Favorites.isFav(e)) View.VISIBLE else View.GONE
        h.replay.visibility = if (e.catchupDays > 0) View.VISIBLE else View.GONE

        val programs = Epg.cached(e.id)
        val cur = Epg.current(programs)
        if (cur != null) {
            h.now.visibility = View.VISIBLE
            h.now.text = "${Epg.time(cur.start)}  ·  ${cur.title}"
            h.progress.visibility = View.VISIBLE
            h.progress.progress = Epg.progress(cur)
        } else if (grid) {
            // vignette : on garde la place pour que toutes les cartes aient la même hauteur
            h.now.visibility = View.VISIBLE
            h.now.text = " "
            h.progress.visibility = View.INVISIBLE
            if (programs == null && Epg.available) requestEpg(e)
        } else {
            h.now.visibility = View.GONE
            h.progress.visibility = View.GONE
            if (programs == null && Epg.available) requestEpg(e)
        }

        h.itemView.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onClick(p)
        }
        h.itemView.setOnLongClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onLongClick(p)
            true
        }
        h.itemView.setOnFocusChangeListener { v, hasFocus ->
            if (grid) {
                // vignette sélectionnée : grossit un peu et passe devant ses voisines
                val s = if (hasFocus) 1.07f else 1f
                v.animate().scaleX(s).scaleY(s).translationZ(if (hasFocus) 12f else 0f).setDuration(150).start()
                h.title.paint.isFakeBoldText = hasFocus
                h.title.invalidate()
            }
            val p = h.bindingAdapterPosition
            if (hasFocus && p != RecyclerView.NO_POSITION) onFocus(p)
        }
    }
}
