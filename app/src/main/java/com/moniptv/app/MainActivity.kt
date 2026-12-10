package com.moniptv.app

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Une rubrique avec ses catégories à gauche :
 *  - Direct : guide TV (programme en cours) + panneau d'infos à droite
 *  - Films / Séries : grille de jaquettes
 *  - Recherche globale : liste mixte
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_QUERY = "query"
        /** Ouvre l'écran « Tous les favoris ». */
        const val EXTRA_FAVORITES = "favorites"
        /** Ouvre l'écran « Historique de visionnage ». */
        const val EXTRA_HISTORY = "history"
        private const val FAV_INDEX = 1
    }

    private enum class Mode { LIST, LIVE, GRID }

    private class Cat(val label: String, val adult: Boolean = false, val test: (Entry) -> Boolean)

    private lateinit var search: EditText
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var rvItems: RecyclerView
    private lateinit var catAdapter: RowAdapter
    private lateinit var rowAdapter: RowAdapter
    private lateinit var liveAdapter: LiveAdapter
    private lateinit var posterAdapter: PosterAdapter

    private var mode = Mode.LIST
    private var kinds: List<Kind> = listOf(Kind.LIVE)
    private var searchMode = false
    private var favoritesMode = false
    private var historyMode = false
    private var cats: List<Cat> = emptyList()
    private var all: List<Entry> = emptyList()
    private var shown: List<Entry> = emptyList()
    private var selected = 0
    private var loading = false
    private var focusedLive: Entry? = null
    /** Position de la catégorie « Replay » (Direct), -1 s'il n'y en a pas. */
    private var replayIndex = -1
    private val epgPending = HashSet<String>()
    /** Aperçu vidéo de la chaîne sélectionnée (Direct, grand écran). */
    private var preview: LivePreview? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureAccount()) return
        setContentView(R.layout.activity_main)
        installLivingBackground()

        val query = intent.getStringExtra(EXTRA_QUERY)
        favoritesMode = intent.getBooleanExtra(EXTRA_FAVORITES, false)
        historyMode = intent.getBooleanExtra(EXTRA_HISTORY, false)
        searchMode = query != null || favoritesMode || historyMode
        val kind = runCatching { Kind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "") }.getOrNull() ?: Kind.LIVE
        kinds = if (searchMode) Kind.values().toList() else listOf(kind)
        mode = when {
            favoritesMode -> Mode.LIVE        // TTV : Favoris = Direct / Films / Séries à gauche
            searchMode -> Mode.LIST
            kind == Kind.LIVE -> Mode.LIVE
            else -> Mode.GRID
        }

        findViewById<TextView>(R.id.headerTitle).text = when {
            favoritesMode -> getString(R.string.favorites)
            historyMode -> "Historique"
            searchMode -> getString(R.string.search_title)
            else -> kind.label
        }
        findViewById<View>(R.id.accentBar).setBackgroundResource(
            if (searchMode) R.drawable.accent_series else kind.accentRes()
        )
        findViewById<View>(R.id.btnBack).apply {
            focusZoom(1.08f)
            setOnClickListener { finish() }
        }

        search = findViewById(R.id.search)
        progress = findViewById(R.id.progress)
        status = findViewById(R.id.status)
        rvItems = findViewById(R.id.rvItems)

        // TTV : catégories en pastilles. Films / Séries : en ligne sous la recherche ;
        // Direct et Favoris (télé) : en colonne à gauche.
        val wide = resources.getBoolean(R.bool.wide)
        val catsLeft = wide && (mode == Mode.LIVE || favoritesMode)
        catAdapter = RowAdapter(showImages = false, chips = true, column = catsLeft) { pos -> selectCategory(pos) }
        findViewById<RecyclerView>(R.id.rvCategories).apply {
            if (catsLeft) {
                (parent as ViewGroup).removeView(this)
                val slot = this@MainActivity.findViewById<ViewGroup>(R.id.leftCatsSlot)
                slot.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                slot.visibility = View.VISIBLE
                this@MainActivity.findViewById<View>(R.id.topCatsSlot).visibility = View.GONE
                layoutManager = LinearLayoutManager(this@MainActivity)
            } else {
                layoutManager = LinearLayoutManager(this@MainActivity, LinearLayoutManager.HORIZONTAL, false)
            }
            adapter = catAdapter
        }

        val open: (Int) -> Unit = { pos ->
            shown.getOrNull(pos)?.let { e ->
                if (mode == Mode.LIVE && selected == replayIndex && e.catchupDays > 0) {
                    Repo.replayChannel = e
                    preview?.stop()
                    startActivity(android.content.Intent(this, ReplayActivity::class.java))
                } else {
                    // libérer la connexion de l'aperçu avant d'ouvrir le plein écran :
                    // beaucoup de serveurs n'acceptent qu'une connexion, on leur laisse le temps de la fermer
                    val hadPreview = preview?.isActive == true
                    preview?.stop()
                    val list = shown
                    if (hadPreview) rvItems.postDelayed({ openEntry(list, e) }, 700) else openEntry(list, e)
                }
            }
        }
        val fav: (Int) -> Unit = { pos -> toggleFavorite(pos) }
        rowAdapter = RowAdapter(onLongClick = fav, onClick = open)
        // TTV : Direct en petites vignettes horizontales (4 par ligne sur télé), liste sur téléphone
        liveAdapter = LiveAdapter(grid = wide, onClick = open, onLongClick = fav, onFocus = { pos -> showLivePanel(pos) },
            requestEpg = { e -> requestEpg(e) })
        posterAdapter = PosterAdapter(onClick = open, onLongClick = fav)

        setMode(mode)

        search.setText(query.orEmpty())
        search.doAfterTextChanged { applyFilter() }

        load()
    }

    override fun onResume() {
        super.onResume()
        // retour du plein écran : l'aperçu reprend sur la chaîne sélectionnée
        if (AppSettings.previewMode > 0 && mode == Mode.LIVE) preview?.resume()
        // Les favoris ont pu changer ailleurs (fiche, lecteur, accueil)
        if (::rowAdapter.isInitialized && historyMode) loadHistory()
        else if (::rowAdapter.isInitialized && favoritesMode) loadFavorites()
        else if (::rowAdapter.isInitialized && !loading && all.isNotEmpty()) applyFilter()
    }

    override fun onPause() {
        super.onPause()
        preview?.stop()
    }

    /** Écran « Historique » : ce qui a été regardé, le plus récent en premier. */
    private fun loadHistory() {
        val items = WatchHistory.all()
        all = items.map { it.entry }
        historyTimes = items.associate { it.entry to it.time }
        val g = WatchHistory.Group.values()
        cats = listOf(Cat("Tout (${all.size})") { true }) + g.map { grp ->
            Cat("${grp.label} (${WatchHistory.count(grp)})") { e: Entry -> WatchHistory.groupOf(e) == grp }
        }
        catAdapter.submit(cats.map { RowAdapter.Row(it.label, null) })
        selected = selected.coerceIn(0, cats.size - 1)
        catAdapter.selected = selected
        loading = false
        progress.visibility = View.GONE
        applyFilter()
        status.text = if (shown.isEmpty()) "Rien dans l'historique pour l'instant."
        else "${shown.size} élément(s)  ·  maintenir OK pour retirer ou effacer"
    }

    private var historyTimes: Map<Entry, Long> = emptyMap()

    private fun historyLabel(e: Entry): String? {
        val t = historyTimes[e] ?: return null
        val dayFmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.FRANCE)
        val sameDay = dayFmt.format(java.util.Date(t)) == dayFmt.format(java.util.Date())
        val fmt = if (sameDay) "'Aujourd''hui' HH:mm" else "dd/MM HH:mm"
        return java.text.SimpleDateFormat(fmt, java.util.Locale.FRANCE).format(java.util.Date(t))
    }

    /** Historique : maintenir OK pour retirer un élément ou effacer une partie. */
    private fun historyMenu(e: Entry) {
        val grp = WatchHistory.groupOf(e)
        val items = arrayOf(
            "Retirer « ${e.name} » de l'historique",
            "Effacer tout l'historique ${grp.label}",
            "Effacer tout l'historique",
            if (Favorites.isFav(e)) "Retirer des favoris" else "Ajouter aux favoris",
        )
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> { WatchHistory.remove(this, e); toast("Retiré de l'historique"); loadHistory() }
                    1 -> confirmClear(grp)
                    2 -> confirmClear(null)
                    3 -> {
                        val now = Favorites.toggle(this, e)
                        toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
                        loadHistory()
                    }
                }
            }
            .show()
    }

    private fun confirmClear(grp: WatchHistory.Group?) {
        AlertDialog.Builder(this)
            .setMessage(if (grp == null) "Effacer tout l'historique de visionnage ?" else "Effacer l'historique ${grp.label} ?")
            .setPositiveButton("Effacer") { _, _ ->
                WatchHistory.clear(this, grp)
                toast("Historique effacé")
                loadHistory()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    /** Écran « Tous les favoris » : rien à télécharger, tout est sur l'appareil. */
    private fun loadFavorites() {
        all = Favorites.all()
        fun isSeries(e: Entry) = e.kind == Kind.SERIES || e.url?.contains("/series/") == true
        // TTV : Direct / Films / Séries (pas de « Tout » : chaque type a son affichage)
        cats = listOf(
            Cat("Direct (${all.count { it.kind == Kind.LIVE }})") { e: Entry -> e.kind == Kind.LIVE },
            Cat("Films (${all.count { it.kind == Kind.MOVIE && !isSeries(it) }})") { e: Entry -> e.kind == Kind.MOVIE && !isSeries(e) },
            Cat("Séries (${all.count { isSeries(it) }})") { e: Entry -> isSeries(e) },
        )
        catAdapter.submit(cats.map { RowAdapter.Row(it.label, null) })
        selected = selected.coerceIn(0, cats.size - 1)
        catAdapter.selected = selected
        loading = false
        progress.visibility = View.GONE
        applyFilter()
        if (all.isEmpty()) status.text = getString(R.string.favorites_empty)
        else status.text = "${status.text}  ·  maintenir OK pour retirer un favori"
    }

    private fun load() {
        if (historyMode) {
            loadHistory()
            rvItems.post { rvItems.getChildAt(0)?.requestFocus() }
            return
        }
        if (favoritesMode) {
            loadFavorites()
            rvItems.post { rvItems.getChildAt(0)?.requestFocus() }
            return
        }
        loading = true
        progress.visibility = View.VISIBLE
        status.text = getString(R.string.loading)
        lifecycleScope.launch {
            try {
                val entries = mutableListOf<Entry>()
                val serverCats = mutableListOf<Cat>()
                for (k in kinds) {
                    val (c, list) = Repo.load(k)
                    entries += list
                    if (!searchMode) {
                        serverCats += c.map { cat ->
                            val adult = Parental.isAdultName(cat.name)
                            Cat(if (adult && Parental.enabled) "${cat.name}  (code)" else cat.name, adult) { e: Entry -> e.categoryId == cat.id }
                        }
                        val known = c.map { it.id }.toHashSet()
                        list.map { it.categoryId }.distinct().filter { it !in known }.forEach { id ->
                            val adult = Parental.isAdultName(id)
                            serverCats += Cat(if (id.isBlank()) "Autres" else if (adult && Parental.enabled) "$id  (code)" else id, adult) { e: Entry -> e.categoryId == id }
                        }
                    }
                }
                all = entries
                val head = mutableListOf(
                    Cat("Tout (${all.size})") { true },
                    Cat("★  Favoris") { e: Entry -> Favorites.isFav(e) },
                )
                if (searchMode) head += kinds.map { k -> Cat(k.label) { e: Entry -> e.kind == k } }
                replayIndex = -1
                if (mode == Mode.LIVE) {
                    // affichée seulement si l'abonnement propose le replay
                    val withReplay = all.count { it.catchupDays > 0 }
                    if (withReplay > 0) {
                        replayIndex = head.size
                        head += Cat("Replay ($withReplay)") { e: Entry -> e.catchupDays > 0 }
                    }
                }
                cats = head + serverCats
                catAdapter.submit(cats.map { RowAdapter.Row(it.label, null) })
                selected = 0
                catAdapter.selected = 0
                loading = false
                progress.visibility = View.GONE
                applyFilter()
                rvItems.post { rvItems.getChildAt(0)?.requestFocus() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // serveur injoignable : message clair et nouvel essai automatique dans 15 s
                status.text = "Le serveur IPTV ne répond pas (${e.message ?: e.javaClass.simpleName}). Nouvel essai dans 15 s…"
                rvItems.postDelayed({ if (!isFinishing && cats.isEmpty()) load() }, 15_000)
            } finally {
                loading = false
                progress.visibility = View.GONE
                if (Net.lastFromCache) toast("Serveur injoignable : dernière liste enregistrée affichée")
            }
        }
    }

    /** Affichage des éléments : liste, vignettes du Direct (+ aperçu à droite) ou jaquettes. */
    private fun setMode(m: Mode) {
        mode = m
        val wide = resources.getBoolean(R.bool.wide)
        val dp = resources.displayMetrics.density
        val panel = findViewById<View>(R.id.livePanel)
        when (m) {
            Mode.LIST -> {
                rvItems.setPadding(0, 0, 0, (8 * dp).toInt())
                rvItems.layoutManager = LinearLayoutManager(this)
                rvItems.adapter = rowAdapter
                panel.visibility = View.GONE
            }
            Mode.LIVE -> {
                val pad = (6 * dp).toInt()
                rvItems.setPadding(pad, pad, pad, pad)
                rvItems.layoutManager = if (wide) GridLayoutManager(this, 4) else LinearLayoutManager(this)
                rvItems.adapter = liveAdapter
                if (wide) {
                    panel.visibility = View.VISIBLE
                    val box = findViewById<View>(R.id.previewBox)
                    box.post { if (box.width > 0) box.layoutParams = box.layoutParams.apply { height = box.width * 9 / 16 } }
                    if (preview == null) preview = LivePreview(this, findViewById(R.id.previewView),
                        findViewById(R.id.panelLogo), findViewById(R.id.previewSpinner))
                }
            }
            Mode.GRID -> {
                preview?.stop()
                panel.visibility = View.GONE
                focusedLive = null
                // marge pour que la jaquette agrandie (sélection) ne soit pas coupée sur les bords
                val pad = (12 * dp).toInt()
                rvItems.setPadding(pad, pad, pad, pad)
                val grid = GridLayoutManager(this, 7)
                rvItems.layoutManager = grid
                rvItems.adapter = posterAdapter
                rvItems.post {
                    // TTV : jaquettes plus petites (≈ 110 dp, au moins 6 par ligne sur télé)
                    val cell = 110 * dp
                    grid.spanCount = (rvItems.width / cell).toInt().coerceIn(if (wide) 6 else 3, 9)
                }
            }
        }
    }

    private fun selectCategory(pos: Int) {
        if (pos !in cats.indices) return
        // Favoris : Direct → vignettes + aperçu, Films / Séries → jaquettes
        if (favoritesMode) {
            val want = if (pos == 0) Mode.LIVE else Mode.GRID
            if (want != mode) setMode(want)
        }
        if (cats[pos].adult && Parental.locked) {
            requireParentalPin { selectCategory(pos) }
            return
        }
        selected = pos
        catAdapter.selected = pos
        applyFilter()
        rvItems.scrollToPosition(0)
    }

    private fun applyFilter() {
        val q = search.text.toString().trim()
        val cat = cats.getOrNull(selected)
        // code parental : le contenu adulte n'apparaît que dans sa catégorie, une fois le code saisi
        val hideAdult = Parental.locked
        shown = all.filter { e ->
            (cat == null || cat.test(e)) && (q.isEmpty() || e.name.contains(q, ignoreCase = true)) &&
                !(hideAdult && Parental.isAdult(e))
        }
        when (mode) {
            Mode.LIST -> rowAdapter.submit(shown.map { row(it) })
            Mode.LIVE -> liveAdapter.submit(shown)
            Mode.GRID -> posterAdapter.submit(shown)
        }
        if (!loading) {
            status.text = when {
                shown.isNotEmpty() && selected == replayIndex -> "${shown.size} chaîne(s) avec replay — OK pour voir les émissions passées"
                shown.isNotEmpty() -> "${shown.size} élément(s)"
                historyMode -> "Rien dans l'historique ici."
                selected == FAV_INDEX || favoritesMode -> "Aucun favori ici pour l'instant."
                selected == replayIndex -> "Aucune chaîne avec replay."
                else -> getString(R.string.empty)
            }
        }
        if (mode == Mode.LIVE && focusedLive == null) shown.firstOrNull()?.let { showLivePanel(0) }
    }

    private fun row(e: Entry) = RowAdapter.Row(
        e.name, e.logo, Favorites.isFav(e),
        tag = when {
            historyMode -> historyLabel(e)
            else -> null
        },
    )

    /** Écran Favoris (TTV) : maintenir OK propose de retirer le favori. */
    private fun favoriteMenu(e: Entry) {
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(arrayOf("Retirer des favoris")) { _, _ ->
                Favorites.toggle(this, e)
                toast(getString(R.string.fav_removed))
                loadFavorites()
            }
            .show()
    }

    private fun toggleFavorite(pos: Int) {
        val e = shown.getOrNull(pos) ?: return
        if (historyMode) {
            historyMenu(e)
            return
        }
        if (favoritesMode) {
            favoriteMenu(e)
            return
        }
        val now = Favorites.toggle(this, e)
        toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
        if (favoritesMode && !now) {
            loadFavorites()
            return
        }
        if (selected == FAV_INDEX && !now) {
            applyFilter()
            return
        }
        when (mode) {
            Mode.LIST -> rowAdapter.update(pos, row(e))
            Mode.LIVE -> liveAdapter.notifyItemChanged(pos)
            Mode.GRID -> posterAdapter.notifyItemChanged(pos)
        }
    }

    // ------------------------------------------------------------------ Direct : guide TV

    private fun requestEpg(e: Entry) {
        if (!epgPending.add(e.id)) return
        lifecycleScope.launch {
            // on attend que le défilement se calme : si la chaîne n'est plus à l'écran,
            // on ne demande rien au serveur (sinon des centaines de requêtes en défilant vite)
            kotlinx.coroutines.delay(450)
            if (!isLiveOnScreen(e) && focusedLive?.id != e.id) {
                epgPending.remove(e.id)
                return@launch
            }
            Epg.load(e.id)
            epgPending.remove(e.id)
            val i = liveAdapter.indexOfId(e.id)
            if (i >= 0) liveAdapter.notifyItemChanged(i)
            if (focusedLive?.id == e.id) updatePanelEpg(e)
        }
    }

    private fun isLiveOnScreen(e: Entry): Boolean {
        val i = liveAdapter.indexOfId(e.id)
        if (i < 0) return false
        val lm = rvItems.layoutManager as? LinearLayoutManager ?: return true
        val first = lm.findFirstVisibleItemPosition()
        val last = lm.findLastVisibleItemPosition()
        return first == RecyclerView.NO_POSITION || i in first..last
    }

    private fun showLivePanel(pos: Int) {
        val e = shown.getOrNull(pos) ?: return
        focusedLive = e
        if (!resources.getBoolean(R.bool.wide)) return
        findViewById<ImageView>(R.id.panelLogo).load(e.logo) {
            placeholder(R.drawable.ic_live)
            error(R.drawable.ic_live)
            crossfade(true)
        }
        findViewById<TextView>(R.id.panelNum).text =
            if (e.catchupDays > 0) "CHAÎNE ${pos + 1}  ·  REPLAY ${e.catchupDays} J" else "CHAÎNE ${pos + 1}"
        findViewById<TextView>(R.id.panelName).text = e.name
        updatePanelEpg(e)
        if (Epg.cached(e.id) == null && Epg.available) requestEpg(e)
        if (AppSettings.previewMode > 0) preview?.focus(e) else preview?.stop()
    }

    private fun updatePanelEpg(e: Entry) {
        if (!resources.getBoolean(R.bool.wide)) return
        val list = Epg.cached(e.id)
        val cur = Epg.current(list)
        val next = Epg.next(list)
        val nowTitle = findViewById<TextView>(R.id.panelNowTitle)
        val nowTime = findViewById<TextView>(R.id.panelNowTime)
        val bar = findViewById<ProgressBar>(R.id.panelProgress)
        val nextView = findViewById<TextView>(R.id.panelNext)
        if (cur != null) {
            nowTitle.text = cur.title
            nowTime.text = Epg.range(cur)
            bar.visibility = View.VISIBLE
            bar.progress = Epg.progress(cur)
        } else {
            nowTitle.text = if (list == null && Epg.available) getString(R.string.loading) else getString(R.string.no_epg)
            nowTime.text = ""
            bar.visibility = View.GONE
        }
        nextView.text = next?.let { "${getString(R.string.up_next)} :  ${Epg.time(it.start)}  ${it.title}" }.orEmpty()
    }
}
