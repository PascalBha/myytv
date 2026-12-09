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
        setContentView(R.layout.activity_home)
        installLivingBackground()

        refreshPseudo()
        favEmpty = findViewById(R.id.favEmpty)
        favCount = findViewById(R.id.favCount)
        search = findViewById(R.id.search)

        setupTile(R.id.tileLive, Kind.LIVE, R.drawable.tile_live, Photos.tileLive, R.string.live_sub)
        setupTile(R.id.tileMovies, Kind.MOVIE, R.drawable.tile_movies, Photos.tileMovies, R.string.movies_sub)
        setupTile(R.id.tileSeries, Kind.SERIES, R.drawable.tile_series, Photos.tileSeries, R.string.series_sub)

        findViewById<View>(R.id.accountChip).apply {
            focusZoom(1.04f)
            setOnClickListener { accountMenu() }
        }
        findViewById<View>(R.id.btnSettings).apply {
            focusZoom(1.1f)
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
        tile.setBackgroundResource(bg)
        tile.clipToOutline = true
        tile.findViewById<ImageView>(R.id.tileArt).load(photo) { crossfade(true) }
        tile.findViewById<ImageView>(R.id.tileIcon).setImageResource(kind.icon())
        tile.findViewById<TextView>(R.id.tileTitle).text = kind.label
        tile.findViewById<TextView>(R.id.tileSub).setText(sub)
        tile.focusZoom(1.05f)
        tile.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_KIND, kind.name))
        }
        // Coins arrondis sur les affiches
        listOf(R.id.p1, R.id.p2, R.id.p3).forEach { tile.findViewById<View>(it).clipToOutline = true }
    }

    /**
     * Affiche 3 images de l'abonnement en éventail sur chaque tuile :
     * logos de chaînes (Direct), affiches de films, affiches de séries. Change chaque jour.
     */
    private fun loadPreviews() {
        val slots = listOf(R.id.tileLive to Kind.LIVE, R.id.tileMovies to Kind.MOVIE, R.id.tileSeries to Kind.SERIES)
        lifecycleScope.launch {
            delay(400) // laisse l'accueil s'afficher d'abord
            val day = System.currentTimeMillis() / 86_400_000L
            for ((tileId, kind) in slots) {
                try {
                    val (_, list) = Repo.load(kind)
                    val withImg = list.filter { !it.logo.isNullOrBlank() }
                    val rnd = java.util.Random(day * 31 + kind.ordinal)
                    val picks = if (withImg.size <= 3) withImg
                    else generateSequence { withImg[rnd.nextInt(withImg.size)] }.take(60).distinctBy { it.logo }.take(3).toList()
                    val tile = findViewById<View>(tileId)
                    listOf(R.id.p1, R.id.p2, R.id.p3).forEachIndexed { i, pid ->
                        val iv = tile.findViewById<ImageView>(pid)
                        val e = picks.getOrNull(i) ?: return@forEachIndexed
                        if (kind == Kind.LIVE) {
                            iv.scaleType = ImageView.ScaleType.FIT_CENTER
                            val pad = (6 * resources.displayMetrics.density).toInt()
                            iv.setPadding(pad, pad, pad, pad)
                        }
                        iv.load(e.logo) {
                            crossfade(true)
                            listener(
                                onSuccess = { _, _ ->
                                    iv.alpha = 0f
                                    iv.visibility = View.VISIBLE
                                    iv.animate().alpha(1f).setDuration(300).start()
                                },
                                onError = { _, _ -> iv.visibility = View.INVISIBLE },
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // pas d'aperçu : la tuile garde simplement son illustration
                }
            }
        }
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
        if (::favAdapter.isInitialized) {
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
