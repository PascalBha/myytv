package com.moniptv.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Favoris enregistrés sur l'appareil (chaînes, films, séries, épisodes). */
object Favorites {
    private const val PREFS = "favoris"
    private const val KEY = "liste"
    private const val HOME_KEY = "accueil"
    /** Nombre maximum de favoris affichés sur l'accueil. */
    const val HOME_MAX = 5

    private var list: MutableList<Entry>? = null
    private val keys = HashSet<String>()
    /** Favoris choisis pour l'accueil, dans l'ordre d'affichage (clés). */
    private val homeKeys = mutableListOf<String>()
    private var prefs: android.content.SharedPreferences? = null

    /** Clé stable : l'URL du flux (ou l'identifiant pour une série). */
    private fun key(e: Entry) = "${e.kind}|${e.url ?: e.id}"

    fun init(ctx: Context) {
        if (list != null) return
        val l = mutableListOf<Entry>()
        try {
            val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                l += Entry(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    logo = o.optString("logo").ifBlank { null },
                    categoryId = o.optString("cat"),
                    kind = Kind.valueOf(o.optString("kind", "LIVE")),
                    url = o.optString("url").ifBlank { null },
                )
            }
        } catch (e: Exception) {
            // favoris illisibles : on repart d'une liste vide
        }
        list = l
        keys.clear()
        l.forEach { keys += key(it) }
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        homeKeys.clear()
        val rawHome = prefs?.getString(HOME_KEY, null)
        if (rawHome == null) {
            // Première fois : les 5 premiers favoris vont sur l'accueil
            homeKeys += l.take(HOME_MAX).map { key(it) }
        } else {
            try {
                val arr = JSONArray(rawHome)
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it in keys }?.let { homeKeys += it }
            } catch (e: Exception) {
                // liste illisible : accueil vide
            }
        }
    }

    // ------------------------------------------------------------------ favoris de l'accueil

    /** Les favoris à afficher sur l'accueil, dans l'ordre choisi. */
    fun homeEntries(): List<Entry> {
        val byKey = list.orEmpty().associateBy { key(it) }
        return homeKeys.mapNotNull { byKey[it] }
    }

    fun isOnHome(e: Entry) = key(e) in homeKeys

    /** Ajoute ou retire de l'accueil. Renvoie false si l'accueil est déjà plein. */
    fun setOnHome(ctx: Context, e: Entry, on: Boolean): Boolean {
        init(ctx)
        val k = key(e)
        if (on) {
            if (k in homeKeys) return true
            if (homeKeys.size >= HOME_MAX) return false
            if (k !in keys) toggle(ctx, e)
            if (k !in homeKeys) homeKeys += k
        } else {
            homeKeys.remove(k)
        }
        saveHome()
        return true
    }

    /** Déplace un favori de l'accueil vers la gauche (-1) ou la droite (+1). */
    fun moveOnHome(ctx: Context, e: Entry, delta: Int) {
        init(ctx)
        val i = homeKeys.indexOf(key(e))
        val j = i + delta
        if (i < 0 || j !in homeKeys.indices) return
        homeKeys[i] = homeKeys[j].also { homeKeys[j] = homeKeys[i] }
        saveHome()
    }

    private fun saveHome() {
        prefs?.edit()?.putString(HOME_KEY, JSONArray(homeKeys).toString())?.apply()
    }

    fun all(): List<Entry> = list.orEmpty().toList()

    fun isFav(e: Entry) = key(e) in keys

    /** Ajoute ou retire. Renvoie true si l'élément est maintenant en favori. */
    fun toggle(ctx: Context, e: Entry): Boolean {
        init(ctx)
        val l = list ?: return false
        val k = key(e)
        val now = if (k in keys) {
            l.removeAll { key(it) == k }
            keys.remove(k)
            homeKeys.remove(k)
            false
        } else {
            l.add(0, e)
            keys.add(k)
            // tant qu'il reste de la place, un nouveau favori apparaît aussi sur l'accueil
            if (homeKeys.size < HOME_MAX) homeKeys += k
            true
        }
        save(ctx)
        saveHome()
        return now
    }

    fun clear(ctx: Context) {
        list = mutableListOf()
        keys.clear()
        homeKeys.clear()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun save(ctx: Context) {
        val arr = JSONArray()
        list.orEmpty().forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("logo", it.logo ?: "")
                    .put("cat", it.categoryId)
                    .put("kind", it.kind.name)
                    .put("url", it.url ?: "")
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
