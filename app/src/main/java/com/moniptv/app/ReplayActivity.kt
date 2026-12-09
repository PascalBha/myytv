package com.moniptv.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Replay d'une chaîne : les jours disponibles, puis les émissions passées (date, heure, titre).
 * OK sur une émission la relit depuis l'enregistrement du fournisseur.
 */
class ReplayActivity : AppCompatActivity() {

    private lateinit var channel: Entry
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var dayAdapter: DayAdapter
    private lateinit var programAdapter: ProgramAdapter

    /** Jours (clé « aaaaMMjj ») -> émissions passées de ce jour, de la plus récente à la plus ancienne. */
    private var days: List<Pair<String, List<Listing>>> = emptyList()
    private var dayIndex = 0
    private var shown: List<Listing> = emptyList()

    private val keyFmt = SimpleDateFormat("yyyyMMdd", Locale.FRANCE)
    private val dayFmt = SimpleDateFormat("EEE d MMM", Locale.FRANCE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureAccount()) return
        val ch = Repo.replayChannel
        val account = Repo.account
        if (ch == null || account == null) {
            finish()
            return
        }
        channel = ch
        setContentView(R.layout.activity_replay)
        installLivingBackground()

        findViewById<TextView>(R.id.headerTitle).text = "Replay · ${channel.name}"
        findViewById<View>(R.id.accentBar).setBackgroundResource(R.drawable.accent_live)
        findViewById<View>(R.id.btnBack).apply {
            focusZoom(1.08f)
            setOnClickListener { finish() }
        }
        status = findViewById(R.id.status)
        search = findViewById(R.id.search)
        search.hint = "Rechercher une émission…"
        search.doAfterTextChanged { filter() }

        dayAdapter = DayAdapter { pos -> selectDay(pos) }
        programAdapter = ProgramAdapter { pos -> shown.getOrNull(pos)?.let { play(it) } }
        findViewById<RecyclerView>(R.id.rvDays).apply {
            layoutManager = LinearLayoutManager(this@ReplayActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = dayAdapter
        }
        val rvPrograms = findViewById<RecyclerView>(R.id.rvPrograms)
        rvPrograms.layoutManager = LinearLayoutManager(this)
        rvPrograms.adapter = programAdapter

        val progress = findViewById<ProgressBar>(R.id.progress)
        progress.visibility = View.VISIBLE
        status.text = "Chargement du guide des ${channel.catchupDays} derniers jours…"
        lifecycleScope.launch {
            try {
                val listings = XtreamApi(account).fullEpg(channel.id)
                days = groupPastByDay(listings)
                if (days.isEmpty()) {
                    status.text = "Aucune émission en replay pour cette chaîne pour le moment. " +
                        "Le fournisseur n'enregistre peut-être pas cette chaîne, ou ne fournit pas son guide."
                } else {
                    dayAdapter.submit(days.map { dayLabel(it.first) })
                    selectDay(0)
                    rvPrograms.post { rvPrograms.getChildAt(0)?.requestFocus() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Replay indisponible : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    /** Garde les émissions terminées, enregistrées, dans la fenêtre de replay ; les range par jour. */
    private fun groupPastByDay(all: List<Listing>): List<Pair<String, List<Listing>>> {
        val shift = Epg.shift()
        val now = System.currentTimeMillis() / 1000
        val oldest = now - channel.catchupDays * 86_400L
        return all
            .filter { it.hasArchive && it.end + shift <= now && it.start + shift >= oldest }
            .groupBy { keyFmt.format(Date((it.start + shift) * 1000)) }
            .toSortedMap(compareByDescending<String> { it })
            .map { (k, v) -> k to v.sortedByDescending { it.start } }
    }

    private fun dayLabel(key: String): String {
        val cal = Calendar.getInstance()
        val today = keyFmt.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = keyFmt.format(cal.time)
        return when (key) {
            today -> "Aujourd'hui"
            yesterday -> "Hier"
            else -> keyFmt.parse(key)?.let { dayFmt.format(it) } ?: key
        }
    }

    private fun selectDay(pos: Int) {
        if (pos !in days.indices) return
        dayIndex = pos
        dayAdapter.selected = pos
        filter()
    }

    private fun filter() {
        val q = search.text.toString().trim()
        val list = days.getOrNull(dayIndex)?.second.orEmpty()
        shown = if (q.isEmpty()) list else list.filter { it.title.contains(q, true) || it.description.contains(q, true) }
        programAdapter.submit(shown)
        status.text = "${shown.size} émission(s) · ${days.getOrNull(dayIndex)?.let { dayLabel(it.first) }.orEmpty()} · " +
            "replay disponible ${channel.catchupDays} jour(s)"
    }

    private fun play(l: Listing) {
        val acc = Repo.account ?: return
        val urls = XtreamApi(acc).replayUrls(channel.id, l)
        val shift = Epg.shift()
        val whenText = "${dayFmt.format(Date((l.start + shift) * 1000))} · ${Epg.time(l.start)} – ${Epg.time(l.end)}"
        val entry = Entry(
            id = "replay-${channel.id}-${l.start}",
            name = "${channel.name} · ${l.title}",
            logo = channel.logo,
            categoryId = whenText,
            kind = Kind.MOVIE,
            url = urls.first(),
            altUrls = urls.drop(1),
        )
        Repo.playlist = listOf(entry)
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, 0))
    }

    // ------------------------------------------------------------------ adaptateurs

    private class DayAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<DayAdapter.VH>() {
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
            h.chip.setTextColor(androidx.core.content.ContextCompat.getColor(h.chip.context, if (position == selected) R.color.on_accent else R.color.text))
            h.chip.setOnClickListener {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onClick(p)
            }
        }
    }

    private class ProgramAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<ProgramAdapter.VH>() {
        private var items: List<Listing> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<Listing>) { items = list; notifyDataSetChanged() }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val start: TextView = v.findViewById(R.id.startTime)
            val end: TextView = v.findViewById(R.id.endTime)
            val title: TextView = v.findViewById(R.id.title)
            val desc: TextView = v.findViewById(R.id.desc)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_replay, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val l = items[position]
            h.start.text = Epg.time(l.start)
            h.end.text = "fin ${Epg.time(l.end)}"
            h.title.text = l.title
            h.desc.text = l.description
            h.desc.visibility = if (l.description.isBlank()) View.GONE else View.VISIBLE
            h.itemView.setOnClickListener {
                val p = h.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onClick(p)
            }
        }
    }
}
