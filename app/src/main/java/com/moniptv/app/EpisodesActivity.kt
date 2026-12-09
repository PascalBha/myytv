package com.moniptv.app

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Liste des épisodes d'une série Xtream. */
class EpisodesActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "seriesId"
        const val EXTRA_TITLE = "title"
    }

    private var episodes: List<Entry> = emptyList()
    private var shown: List<Entry> = emptyList()
    private lateinit var adapter: RowAdapter
    private lateinit var search: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val seriesId = intent.getStringExtra(EXTRA_ID)
        if (!ensureAccount()) return
        val account = Repo.account
        if (account == null || seriesId == null) {
            finish()
            return
        }

        setContentView(R.layout.activity_episodes)
        installLivingBackground()
        findViewById<TextView>(R.id.headerTitle).text = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        findViewById<View>(R.id.accentBar).setBackgroundResource(Kind.SERIES.accentRes())
        findViewById<View>(R.id.btnBack).apply {
            focusZoom(1.08f)
            setOnClickListener { finish() }
        }
        val progress = findViewById<ProgressBar>(R.id.progress)
        val status = findViewById<TextView>(R.id.status)
        val rv = findViewById<RecyclerView>(R.id.rvEpisodes)
        search = findViewById(R.id.search)

        adapter = RowAdapter(onLongClick = { pos -> toggleFavorite(pos) }) { pos ->
            shown.getOrNull(pos)?.let { openEntry(shown, it) }
        }
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
        search.doAfterTextChanged { filter() }

        progress.visibility = View.VISIBLE
        status.text = getString(R.string.loading)
        lifecycleScope.launch {
            try {
                episodes = XtreamApi(account).episodes(seriesId)
                filter()
                status.text = if (episodes.isEmpty()) getString(R.string.empty) else "${episodes.size} épisode(s)"
                rv.post { rv.getChildAt(0)?.requestFocus() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Erreur : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun toggleFavorite(pos: Int) {
        val e = shown.getOrNull(pos) ?: return
        val now = Favorites.toggle(this, e)
        toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
        adapter.update(pos, RowAdapter.Row(e.name, e.logo, now))
    }

    private fun filter() {
        val q = search.text.toString().trim()
        shown = if (q.isEmpty()) episodes else episodes.filter { it.name.contains(q, ignoreCase = true) }
        adapter.submit(shown.map { RowAdapter.Row(it.name, it.logo, Favorites.isFav(it)) })
    }
}
