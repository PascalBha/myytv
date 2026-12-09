package com.moniptv.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Historique de visionnage (chaînes, films, séries), enregistré sur l'appareil. */
object WatchHistory {
    private const val PREFS = "historique"
    private const val KEY = "liste"
    private const val MAX = 300

    enum class Group(val label: String) { LIVE("Direct"), MOVIE("Films"), SERIES("Séries") }

    class Item(val entry: Entry, val time: Long)

    private var prefs: SharedPreferences? = null
    private val items = mutableListOf<Item>()

    private fun key(e: Entry) = "${e.kind}|${e.url ?: e.id}"

    fun groupOf(e: Entry): Group = when {
        e.kind == Kind.LIVE -> Group.LIVE
        e.kind == Kind.SERIES || e.url?.contains("/series/") == true -> Group.SERIES
        else -> Group.MOVIE
    }

    fun init(ctx: Context) {
        if (prefs != null) return
        prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        items.clear()
        try {
            val arr = JSONArray(prefs?.getString(KEY, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                items += Item(
                    Entry(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        logo = o.optString("logo").ifBlank { null },
                        categoryId = o.optString("cat"),
                        kind = Kind.valueOf(o.optString("kind", "LIVE")),
                        url = o.optString("url").ifBlank { null },
                    ),
                    o.optLong("t"),
                )
            }
        } catch (e: Exception) {
            // historique illisible : on repart de zéro
        }
    }

    /** Active ou met en pause l'enregistrement de l'historique. */
    var enabled: Boolean
        get() = prefs?.getBoolean("actif", true) ?: true
        set(v) { prefs?.edit()?.putBoolean("actif", v)?.apply() }

    /** Enregistre une lecture (la plus récente en premier, sans doublon). */
    fun record(ctx: Context, e: Entry) {
        init(ctx)
        if (!enabled || e.id.startsWith("replay-") || e.url == null) return
        val k = key(e)
        items.removeAll { key(it.entry) == k }
        items.add(0, Item(e, System.currentTimeMillis()))
        while (items.size > MAX) items.removeAt(items.size - 1)
        save()
    }

    fun all(): List<Item> = items.toList()

    fun count(group: Group? = null) = if (group == null) items.size else items.count { groupOf(it.entry) == group }

    fun remove(ctx: Context, e: Entry) {
        init(ctx)
        val k = key(e)
        items.removeAll { key(it.entry) == k }
        save()
    }

    /** Efface une partie (Direct, Films ou Séries) ou tout l'historique (group = null). */
    fun clear(ctx: Context, group: Group? = null) {
        init(ctx)
        if (group == null) items.clear() else items.removeAll { groupOf(it.entry) == group }
        save()
    }

    private fun save() {
        val arr = JSONArray()
        items.forEach { (it.entry to it.time).let { (e, t) ->
            arr.put(JSONObject().apply {
                put("id", e.id); put("name", e.name); put("logo", e.logo ?: "")
                put("cat", e.categoryId); put("kind", e.kind.name); put("url", e.url ?: ""); put("t", t)
            })
        } }
        prefs?.edit()?.putString(KEY, arr.toString())?.apply()
    }
}
