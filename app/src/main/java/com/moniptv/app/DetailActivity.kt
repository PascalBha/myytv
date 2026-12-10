package com.moniptv.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Fiche d'un film ou d'une série : grande affiche, infos, Lire, Favori, saisons et épisodes. */
class DetailActivity : AppCompatActivity() {

    private lateinit var entry: Entry
    private var details: Details? = null
    private var seasonIndex = 0

    private lateinit var favIcon: ImageView
    private lateinit var favText: TextView
    private lateinit var playText: TextView
    private lateinit var seasonAdapter: SeasonAdapter
    private lateinit var episodeAdapter: EpisodeAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureAccount()) return
        val e = Repo.detail
        if (e == null) {
            finish()
            return
        }
        entry = e
        setContentView(R.layout.activity_detail)

        favIcon = findViewById(R.id.favIcon)
        favText = findViewById(R.id.favText)
        playText = findViewById(R.id.playText)

        findViewById<View>(R.id.btnBack).apply {
            focusZoom(1.08f)
            setOnClickListener { finish() }
        }
        findViewById<View>(R.id.btnPlay).apply {
            focusZoom(1.05f)
            setOnClickListener { play() }
        }
        findViewById<View>(R.id.btnFav).apply {
            focusZoom(1.05f)
            setOnClickListener {
                val now = Favorites.toggle(this@DetailActivity, entry)
                toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
                refreshFav()
            }
        }

        seasonAdapter = SeasonAdapter { pos -> selectSeason(pos) }
        episodeAdapter = EpisodeAdapter(
            onClick = { pos -> playEpisode(pos) },
            onLongClick = { pos ->
                currentEpisodes().getOrNull(pos)?.let { ep ->
                    val now = Favorites.toggle(this, ep.entry)
                    toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
                    episodeAdapter.notifyItemChanged(pos)
                }
            },
        )
        findViewById<RecyclerView>(R.id.rvSeasons).apply {
            layoutManager = LinearLayoutManager(this@DetailActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = seasonAdapter
        }
        findViewById<RecyclerView>(R.id.rvEpisodes).apply {
            layoutManager = LinearLayoutManager(this@DetailActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = episodeAdapter
        }

        // Affichage immédiat avec ce qu'on a déjà, puis fiche complète depuis le serveur
        show(Details(title = entry.name, poster = entry.logo, backdrop = null, rating = entry.rating.orEmpty()))
        refreshFav()
        findViewById<View>(R.id.btnPlay).requestFocus()
        loadDetails()
    }

    override fun onResume() {
        super.onResume()
        if (::episodeAdapter.isInitialized) {
            refreshFav()
            episodeAdapter.notifyDataSetChanged()
        }
    }

    private fun loadDetails() {
        val acc = Repo.account ?: return
        if (!acc.isXtream) return  // playlist M3U : pas de fiche détaillée sur le serveur
        val progress = findViewById<ProgressBar>(R.id.progress)
        val status = findViewById<TextView>(R.id.status)
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            // serveur occupé : on réessaie tout seul (jusqu'à 3 fois) avant d'afficher une erreur
            var lastError: Exception? = null
            for (essai in 1..3) {
                try {
                    val api = XtreamApi(acc)
                    val d = if (entry.kind == Kind.SERIES) api.seriesInfo(entry) else api.vodInfo(entry)
                    details = d
                    status.visibility = View.GONE
                    show(d)
                    lastError = null
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    status.visibility = View.VISIBLE
                    status.text = "Chargement des infos… (essai $essai/3)"
                    kotlinx.coroutines.delay(1_500L * essai)
                }
            }
            progress.visibility = View.GONE
            lastError?.let { e ->
                status.visibility = View.VISIBLE
                status.text = "Infos indisponibles (serveur occupé) : ${e.message ?: e.javaClass.simpleName}." + if (entry.kind == Kind.SERIES) " Revenez sur la série dans un instant." else " Le bouton Lire fonctionne quand même."
            }
        }
    }

    private fun show(d: Details) {
        findViewById<TextView>(R.id.kindLabel).text =
            if (entry.kind == Kind.SERIES) "SÉRIE" else "FILM"
        findViewById<TextView>(R.id.title).text = d.title

        val poster = findViewById<ImageView>(R.id.poster)
        poster.clipToOutline = true
        poster.load(d.poster) {
            placeholder(R.drawable.poster_placeholder)
            error(R.drawable.poster_placeholder)
            crossfade(true)
        }
        // Fond : image large du film, sinon l'affiche en très basse résolution (effet flou)
        val backdrop = findViewById<ImageView>(R.id.backdrop)
        if (d.backdrop != null) {
            backdrop.load(d.backdrop) { crossfade(true) }
        } else {
            backdrop.load(d.poster) {
                size(40, 60)
                crossfade(true)
            }
        }

        val rating = findViewById<TextView>(R.id.ratingBadge)
        rating.visibility = if (d.rating.isBlank()) View.GONE else View.VISIBLE
        rating.text = d.rating

        val seasonsText = if (d.seasons.isNotEmpty()) "${d.seasons.size} saison${if (d.seasons.size > 1) "s" else ""}" else ""
        findViewById<TextView>(R.id.meta).text =
            listOf(d.year, d.duration, seasonsText).filter { it.isNotBlank() }.joinToString("  ·  ")

        findViewById<TextView>(R.id.genre).apply {
            visibility = if (d.genre.isBlank()) View.GONE else View.VISIBLE
            text = d.genre
        }
        findViewById<TextView>(R.id.plot).text = d.plot.ifBlank {
            if (details == null && Repo.account?.isXtream == true) "" else getString(R.string.no_plot)
        }
        val credits = buildList {
            if (d.director.isNotBlank()) add("Réalisation : ${d.director}")
            if (d.cast.isNotBlank()) add("Avec : ${d.cast}")
        }.joinToString("\n")
        findViewById<TextView>(R.id.credits).apply {
            visibility = if (credits.isBlank()) View.GONE else View.VISIBLE
            text = credits
        }

        val box = findViewById<View>(R.id.seriesBox)
        if (d.seasons.isNotEmpty()) {
            box.visibility = View.VISIBLE
            seasonAdapter.submit(d.seasons.map { "Saison ${it.number}" })
            selectSeason(0)
        } else {
            box.visibility = View.GONE
            updatePlayLabel()
        }
    }

    private fun currentEpisodes(): List<Episode> =
        details?.seasons?.getOrNull(seasonIndex)?.episodes.orEmpty()

    private fun selectSeason(pos: Int) {
        seasonIndex = pos
        seasonAdapter.selected = pos
        episodeAdapter.submit(currentEpisodes())
        updatePlayLabel()
    }

    private fun updatePlayLabel() {
        val eps = currentEpisodes()
        playText.text = if (entry.kind == Kind.SERIES && eps.isNotEmpty()) {
            val s = details?.seasons?.getOrNull(seasonIndex)?.number ?: "1"
            "Lire  S$s · E${eps.first().number.ifBlank { "1" }}"
        } else {
            getString(R.string.play)
        }
    }

    private fun play() {
        when {
            entry.kind == Kind.SERIES && currentEpisodes().isNotEmpty() -> playEpisode(0)
            entry.url != null -> {
                Repo.playlist = listOf(entry)
                startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, 0))
            }
            entry.kind == Kind.SERIES && details == null -> toast("Chargement des épisodes…")
            else -> toast("Aucun épisode disponible")
        }
    }

    private fun playEpisode(pos: Int) {
        val eps = currentEpisodes().map { it.entry }
        if (pos !in eps.indices) return
        Repo.playlist = eps
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, pos))
    }

    private fun refreshFav() {
        val fav = Favorites.isFav(entry)
        favIcon.setColorFilter(ContextCompat.getColor(this, if (fav) R.color.gold else R.color.text_dim))
        favText.text = getString(if (fav) R.string.in_fav else R.string.add_fav)
    }

    // ------------------------------------------------------------------ adaptateurs

    private class SeasonAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<SeasonAdapter.VH>() {
        private var items: List<String> = emptyList()
        var selected = 0
            @SuppressLint("NotifyDataSetChanged")
            set(v) { field = v; notifyDataSetChanged() }

        @SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<String>) { items = list; notifyDataSetChanged() }

        class VH(val chip: TextView) : RecyclerView.ViewHolder(chip)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_season_chip, parent, false) as TextView)

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            h.chip.text = items[position]
            h.chip.isSelected = position == selected
            h.chip.setTextColor(ContextCompat.getColor(h.chip.context, if (position == selected) R.color.on_accent else R.color.text))
            h.chip.setOnClickListener {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onClick(p)
            }
        }
    }

    private class EpisodeAdapter(
        private val onClick: (Int) -> Unit,
        private val onLongClick: (Int) -> Unit,
    ) : RecyclerView.Adapter<EpisodeAdapter.VH>() {
        private var items: List<Episode> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<Episode>) { items = list; notifyDataSetChanged() }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val thumb: ImageView = v.findViewById(R.id.thumb)
            val num: TextView = v.findViewById(R.id.epNum)
            val star: ImageView = v.findViewById(R.id.star)
            val title: TextView = v.findViewById(R.id.epTitle)
            val duration: TextView = v.findViewById(R.id.epDuration)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_episode_card, parent, false)
            v.focusZoom(1.06f)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val ep = items[position]
            h.thumb.clipToOutline = true
            h.thumb.load(ep.image) {
                placeholder(R.drawable.poster_placeholder)
                error(R.drawable.poster_placeholder)
                crossfade(true)
            }
            h.num.text = "Ép. ${ep.number.ifBlank { (position + 1).toString() }}"
            h.title.text = ep.title
            h.duration.text = ep.duration
            h.star.visibility = if (Favorites.isFav(ep.entry)) View.VISIBLE else View.GONE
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
}
