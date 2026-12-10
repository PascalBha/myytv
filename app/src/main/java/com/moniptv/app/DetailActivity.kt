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

    override fun onPause() {
        super.onPause()
        // on quitte la fiche ou on lance la lecture : la bande-annonce s'arrête et libère la mémoire
        trailerHandler.removeCallbacksAndMessages(null)
        stopTrailer()
    }

    override fun onDestroy() {
        trailerHandler.removeCallbacksAndMessages(null)
        runCatching { findViewById<android.webkit.WebView>(R.id.trailerWeb)?.destroy() }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Bande-annonce (YouTube)

    private val trailerHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var trailerId: String? = null
    private var trailerPlaying = false

    private fun setupTrailer(id: String?) {
        trailerId = id
        val btn = findViewById<View>(R.id.btnTrailer)
        if (id == null || AppSettings.trailerMode == 2) {
            btn.visibility = View.GONE
            return
        }
        btn.visibility = View.VISIBLE
        btn.focusZoom(1.05f)
        // le bouton lance la bande-annonce en plein écran, avec le son
        btn.setOnClickListener { enterTrailerFullscreen() }
        scheduleAutoTrailer()
    }

    /** Mode automatique : la bande-annonce démarre sans le son 2 s après l'ouverture de la fiche. */
    private fun scheduleAutoTrailer() {
        if (trailerId == null || AppSettings.trailerMode != 0) return
        trailerHandler.removeCallbacksAndMessages(null)
        trailerHandler.postDelayed({ if (!isFinishing && !trailerPlaying) startTrailer(sound = false) }, 2_000)
    }

    private inner class TrailerBridge {
        @android.webkit.JavascriptInterface
        fun playing() = runOnUiThread {
            if (!trailerPlaying) return@runOnUiThread
            findViewById<View>(R.id.trailerWeb).visibility = View.VISIBLE
            findViewById<View>(R.id.backdrop).animate().alpha(0f).setDuration(600).start()
        }

        @android.webkit.JavascriptInterface
        fun failed() = runOnUiThread {
            stopTrailer()
            findViewById<View>(R.id.btnTrailer).visibility = View.GONE
            trailerId = null
        }
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun startTrailer(sound: Boolean) {
        val id = trailerId ?: return
        val web = findViewById<android.webkit.WebView>(R.id.trailerWeb)
        if (trailerPlaying) {
            if (sound) {
                web.evaluateJavascript("unmute()", null)
                setTrailerBadge(sound = true)
            }
            return
        }
        web.settings.javaScriptEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.setBackgroundColor(android.graphics.Color.BLACK)
        web.webChromeClient = android.webkit.WebChromeClient()
        web.removeJavascriptInterface("Android")
        web.addJavascriptInterface(TrailerBridge(), "Android")
        val html = """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}
#p{position:absolute;top:50%;left:50%;width:177.78vh;height:56.25vw;min-width:100%;min-height:100%;transform:translate(-50%,-50%);pointer-events:none}</style></head>
<body><div id="p"></div><script src="https://www.youtube.com/iframe_api"></script><script>
var player;
function onYouTubeIframeAPIReady(){player=new YT.Player('p',{videoId:'$id',
 playerVars:{autoplay:1,mute:${if (sound) 0 else 1},controls:0,rel:0,playsinline:1,iv_load_policy:3,loop:1,playlist:'$id',origin:'https://ttv.app'},
 events:{onReady:function(e){e.target.playVideo();},onError:function(e){Android.failed();},
 onStateChange:function(e){if(e.data==1)Android.playing();}}});}
function unmute(){if(player){player.unMute();player.setVolume(100);}}
function mute(){if(player){player.mute();}}
function toggle(){if(!player)return;if(player.getPlayerState()==1)player.pauseVideo();else player.playVideo();}
function seek(s){if(player){player.seekTo(Math.max(0,player.getCurrentTime()+s),true);}}
function full(on){var p=document.getElementById('p');if(on){p.style.width='100%';p.style.height='100%';p.style.minWidth='0';p.style.minHeight='0';}
 else{p.style.width='177.78vh';p.style.height='56.25vw';p.style.minWidth='100%';p.style.minHeight='100%';}}
</script></body></html>"""
        web.loadDataWithBaseURL("https://ttv.app/", html, "text/html", "utf-8", null)
        trailerPlaying = true
        setTrailerBadge(sound)
    }

    private fun setTrailerBadge(sound: Boolean) {
        findViewById<TextView>(R.id.trailerBadge).apply {
            visibility = View.VISIBLE
            text = if (sound) "Bande-annonce · son activé" else "Bande-annonce · son coupé"
        }
        findViewById<TextView>(R.id.trailerText).text = if (sound) "Bande-annonce" else "Bande-annonce avec le son"
    }

    private fun stopTrailer() {
        if (!trailerPlaying) return
        trailerPlaying = false
        findViewById<android.webkit.WebView>(R.id.trailerWeb)?.apply {
            loadUrl("about:blank")
            visibility = View.INVISIBLE
        }
        findViewById<View>(R.id.backdrop).animate().alpha(0.6f).setDuration(300).start()
        findViewById<View>(R.id.trailerBadge).visibility = View.GONE
        findViewById<TextView>(R.id.trailerText).text = "Bande-annonce avec le son"
        if (trailerFull) exitTrailerFullscreen(stop = false)
    }

    // ------------------------------------------------------------------ Bande-annonce en plein écran

    private var trailerFull = false
    private val trailerViews = listOf(R.id.scroll, R.id.scrimH, R.id.scrimV, R.id.backdrop, R.id.trailerBadge)

    private fun enterTrailerFullscreen() {
        startTrailer(sound = true)
        if (trailerFull) return
        trailerFull = true
        trailerViews.forEach { findViewById<View>(it).visibility = View.INVISIBLE }
        findViewById<android.webkit.WebView>(R.id.trailerWeb).apply {
            visibility = View.VISIBLE
            evaluateJavascript("full(true)", null)
        }
        findViewById<View>(R.id.trailerHint).apply {
            visibility = View.VISIBLE
            postDelayed({ visibility = View.GONE }, 5_000)
        }
    }

    /** Retour à la fiche ; la bande-annonce continue en fond sans le son (sauf [stop]). */
    private fun exitTrailerFullscreen(stop: Boolean) {
        if (!trailerFull) return
        trailerFull = false
        listOf(R.id.scroll, R.id.scrimH, R.id.scrimV).forEach { findViewById<View>(it).visibility = View.VISIBLE }
        findViewById<View>(R.id.backdrop).visibility = View.VISIBLE
        findViewById<View>(R.id.trailerHint).visibility = View.GONE
        if (!stop && trailerPlaying) {
            findViewById<android.webkit.WebView>(R.id.trailerWeb).evaluateJavascript("full(false);mute()", null)
            setTrailerBadge(sound = false)
        }
        findViewById<View>(R.id.btnTrailer).requestFocus()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (trailerFull && event.action == android.view.KeyEvent.ACTION_DOWN) {
            val web = findViewById<android.webkit.WebView>(R.id.trailerWeb)
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_ESCAPE -> {
                    exitTrailerFullscreen(stop = false); return true
                }
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_SPACE -> {
                    web.evaluateJavascript("toggle()", null); return true
                }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    web.evaluateJavascript("seek(-10)", null); return true
                }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    web.evaluateJavascript("seek(10)", null); return true
                }
            }
            findViewById<View>(R.id.trailerHint).visibility = View.VISIBLE
            return true
        }
        if (trailerFull && event.action == android.view.KeyEvent.ACTION_UP) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        // retour sur la fiche (après le film) : la bande-annonce automatique reprend
        scheduleAutoTrailer()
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
                    setupTrailer(d.trailer)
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
