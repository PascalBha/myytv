package com.moniptv.app

import android.content.Intent
import android.content.pm.PackageManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import coil.load
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Accueil : recherche + compte en haut, Direct / Films / Séries au centre, Favoris en bas. */
class HomeActivity : AppCompatActivity() {


    private lateinit var favAdapter: FavAdapter
    private lateinit var favEmpty: TextView
    private lateinit var favCount: TextView
    private lateinit var search: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureAccount()) return
        // À chaque lancement de l'appli : listes et guide TV redemandés au serveur (nouveautés)
        if (savedInstanceState == null) {
            Repo.invalidate()
            Epg.clear()
        }
        setContentView(R.layout.activity_home)
        installLivingBackground()

        refreshPseudo()
        favEmpty = findViewById(R.id.favEmpty)
        favCount = findViewById(R.id.favCount)
        search = findViewById(R.id.search)

        setupTile(R.id.tileLive, Kind.LIVE, R.drawable.tile_live, Photos.tileLive, R.string.live_sub)
        setupTile(R.id.tileMovies, Kind.MOVIE, R.drawable.tile_movies, Photos.tileMovies, R.string.movies_sub)
        setupTile(R.id.tileSeries, Kind.SERIES, R.drawable.tile_series, Photos.tileSeries, R.string.series_sub)
        // TTV : bande Favoris (Direct / Films / Séries à l'intérieur)
        findViewById<View>(R.id.tileFav).apply {
            focusZoom(1.02f)
            setOnClickListener {
                startActivity(Intent(this@HomeActivity, MainActivity::class.java).putExtra(MainActivity.EXTRA_FAVORITES, true))
            }
        }

        findViewById<View>(R.id.accountChip).apply {
            focusZoom(1.04f)
            setOnClickListener { accountMenu() }
        }
        // Marche / arrêt : ferme complètement l'appli (rien ne reste en veille).
        // Le compte, les favoris, l'historique et les réglages restent enregistrés sur l'appareil.
        findViewById<View>(R.id.btnPower).apply {
            focusZoom(1.08f)
            setOnClickListener {
                finishAffinity()
                finishAndRemoveTask()
                // laisse le temps aux dernières sauvegardes de s'écrire, puis arrête le processus
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    android.os.Process.killProcess(android.os.Process.myPid())
                }, 400)
            }
        }
        findViewById<View>(R.id.btnSettings).apply {
            focusZoom(1.08f)
            setOnClickListener { startActivity(Intent(this@HomeActivity, SettingsActivity::class.java)) }
        }

        search.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                val q = search.text.toString().trim()
                if (q.isNotEmpty()) {
                    startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_QUERY, q))
                }
                true
            } else {
                false
            }
        }

        favAdapter = FavAdapter(
            onClick = { e -> openEntry(Favorites.all(), e) },
            onLongClick = { e -> homeFavoriteMenu(e) },
            onSeeAll = { openAllFavorites() },
        )
        findViewById<RecyclerView>(R.id.rvFavorites).apply {
            layoutManager = LinearLayoutManager(this@HomeActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = favAdapter
        }

        setupPinTip()
        findViewById<View>(R.id.tileLive).requestFocus()
        loadPreviews()
    }

    /** Carte d'astuce pour épingler l'appli sur l'accueil de la TV (une seule fois). */
    private fun setupPinTip() {
        val prefs = getSharedPreferences("reglages", MODE_PRIVATE)
        val isTv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            packageManager.hasSystemFeature("amazon.hardware.fire_tv")
        if (!isTv || prefs.getBoolean("astuce_epingler_vue", false)) return
        val tip = findViewById<View>(R.id.pinTip)
        tip.visibility = View.VISIBLE
        findViewById<View>(R.id.pinOk).apply {
            focusZoom(1.05f)
            setOnClickListener {
                prefs.edit().putBoolean("astuce_epingler_vue", true).apply()
                tip.visibility = View.GONE
                findViewById<View>(R.id.tileLive).requestFocus()
            }
        }
    }

    private fun setupTile(id: Int, kind: Kind, bg: Int, photo: String, sub: Int) {
        val tile = findViewById<View>(id)
        // TTV : carte unie (bleu, crème à la sélection), sans photo
        tile.findViewById<ImageView>(R.id.tileIcon).setImageResource(kind.icon())
        tile.findViewById<TextView>(R.id.tileTitle).text = kind.label
        tile.findViewById<TextView>(R.id.tileSub).setText(sub)
        tile.focusZoom(1.04f)
        tile.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_KIND, kind.name))
        }
        // Pas de jaquettes sur les tuiles : seulement la photo et le titre
        listOf(R.id.p1, R.id.p2, R.id.p3).forEach { tile.findViewById<View>(it).visibility = View.GONE }
    }

    /** Charge les listes en arrière-plan et annonce les nouveautés (chaînes, films, séries). */
    private fun loadPreviews() {
        val slots = listOf(R.id.tileLive to Kind.LIVE, R.id.tileMovies to Kind.MOVIE, R.id.tileSeries to Kind.SERIES)
        lifecycleScope.launch {
            delay(400) // laisse l'accueil s'afficher d'abord
            val news = mutableListOf<String>()
            for ((_, kind) in slots) {
                try {
                    val (_, list) = Repo.load(kind)
                    val before = AppSettings.lastCount(kind)
                    if (before >= 0 && list.size > before) news += newLabel(kind, list.size - before)
                    AppSettings.setLastCount(kind, list.size)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // serveur injoignable : on réessaiera à la prochaine ouverture
                }
            }
            if (news.isNotEmpty()) toast("Mis à jour : " + news.joinToString("  ·  "))
        }
    }

    private fun newLabel(kind: Kind, n: Int) = when (kind) {
        Kind.LIVE -> if (n > 1) "$n nouvelles chaînes" else "1 nouvelle chaîne"
        Kind.MOVIE -> if (n > 1) "$n nouveaux films" else "1 nouveau film"
        Kind.SERIES -> if (n > 1) "$n nouvelles séries" else "1 nouvelle série"
    }

    private val clockTick = object : Runnable {
        override fun run() {
            val now = Date()
            findViewById<TextView>(R.id.clock)?.text = SimpleDateFormat("HH:mm", Locale.FRANCE).format(now)
            findViewById<TextView>(R.id.date)?.text = SimpleDateFormat("EEE d MMM", Locale.FRANCE).format(now)
            findViewById<View>(R.id.clock)?.postDelayed(this, 15_000)
        }
    }

    override fun onResume() {
        super.onResume()
        // retour à l'accueil : les catégories adultes se reverrouillent
        Parental.unlocked = false
        if (::favAdapter.isInitialized) {
            // Appli restée ouverte en arrière-plan : on rafraîchit si les listes ont plus d'1 h
            if (Repo.isStale()) {
                Repo.invalidate()
                Epg.clear()
                loadPreviews()
            }
            refreshFavorites()
            refreshPseudo()
            findViewById<View>(R.id.clock)?.let { it.removeCallbacks(clockTick); clockTick.run() }
        }
    }

    override fun onPause() {
        findViewById<View>(R.id.clock)?.removeCallbacks(clockTick)
        super.onPause()
    }

    /** Maintenir OK sur un favori de l'accueil : le déplacer ou le retirer. */
    private fun homeFavoriteMenu(e: Entry) {
        val home = Favorites.homeEntries()
        val i = home.indexOf(e)
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (i > 0) actions += "Déplacer vers la gauche" to { Favorites.moveOnHome(this, e, -1) }
        if (i in 0 until home.size - 1) actions += "Déplacer vers la droite" to { Favorites.moveOnHome(this, e, +1) }
        actions += "Retirer de l'accueil (reste en favori)" to { Favorites.setOnHome(this, e, false); Unit }
        actions += "Retirer des favoris" to { Favorites.toggle(this, e); toast(getString(R.string.fav_removed)) }
        actions += "Gérer tous les favoris" to { openAllFavorites() }
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
                refreshFavorites()
            }
            .show()
    }

    private fun openAllFavorites() {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_FAVORITES, true))
    }

    private fun refreshPseudo() {
        findViewById<TextView>(R.id.accountName).text =
            AppSettings.displayName.ifBlank { Repo.account?.label.orEmpty() }
    }

    /** Menu du compte : pseudo, réglages, déconnexion. */
    private fun accountMenu() {
        val items = arrayOf(getString(R.string.edit_pseudo), getString(R.string.settings), getString(R.string.logout))
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> editPseudo { refreshPseudo() }
                    1 -> startActivity(Intent(this, SettingsActivity::class.java))
                    2 -> confirmLogout()
                }
            }
            .show()
    }

    private fun refreshFavorites() {
        val all = Favorites.all()
        // TTV : résumé dans la bande Favoris
        run {
            fun isSeries(e: Entry) = e.kind == Kind.SERIES || e.url?.contains("/series/") == true
            val live = all.count { it.kind == Kind.LIVE }
            val series = all.count { isSeries(it) }
            val movies = all.size - live - series
            findViewById<TextView>(R.id.favSummary).text = if (all.isEmpty()) "Aucun favori pour l'instant"
            else "$live chaîne(s)  ·  $movies film(s)  ·  $series série(s)"
        }
        val home = Favorites.homeEntries()
        favAdapter.submit(home, all.size)
        favEmpty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        favCount.text = if (all.isEmpty()) "" else "${home.size}/${Favorites.HOME_MAX} sur l'accueil · ${all.size} au total"
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.logout)
            .setMessage(R.string.logout_confirm)
            .setPositiveButton(R.string.yes) { _, _ -> logout() }
            .setNegativeButton(R.string.no, null)
            .show()
    }
}
