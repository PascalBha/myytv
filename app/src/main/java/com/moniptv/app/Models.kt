package com.moniptv.app

import android.content.Context

/** Les trois rubriques de l'application. */
enum class Kind { LIVE, MOVIE, SERIES }

val Kind.label: String
    get() = when (this) {
        Kind.LIVE -> "Direct"
        Kind.MOVIE -> "Films"
        Kind.SERIES -> "Séries"
    }

data class Category(val id: String, val name: String)

/**
 * Une chaîne, un film, une série ou un épisode.
 * [url] vaut null pour une série Xtream : il faut alors ouvrir la liste des épisodes.
 */
data class Entry(
    val id: String,
    val name: String,
    val logo: String?,
    val categoryId: String,
    val kind: Kind,
    val url: String?,
    /** Note sur 10 (films, séries), si le serveur la fournit. */
    val rating: String? = null,
    /** Chaînes : nombre de jours de replay proposés par le fournisseur (0 = pas de replay). */
    val catchupDays: Int = 0,
    /** Autres adresses à essayer si la première ne marche pas (replay). */
    val altUrls: List<String> = emptyList(),
    /** Films, séries : année et genre affichés sous la jaquette (« 2024 · Action »), si le serveur les donne. */
    val info: String = "",
)

/** Une émission du guide TV complet (passée ou à venir), utilisée pour le replay. */
data class Listing(
    val title: String,
    val description: String,
    val start: Long,
    val end: Long,
    /** Heure de début telle que le serveur l'écrit (« 2026-12-08 20:00:00 »), utile pour le replay. */
    val startServer: String,
    val hasArchive: Boolean,
)

/** Un programme du guide TV (heures en secondes depuis 1970). */
data class Program(val title: String, val start: Long, val end: Long)

data class Episode(
    val entry: Entry,
    val number: String,
    val title: String,
    val image: String?,
    val duration: String,
    val plot: String,
)

data class Season(val number: String, val episodes: List<Episode>)

/** Fiche détaillée d'un film ou d'une série. */
data class Details(
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val plot: String = "",
    val year: String = "",
    val duration: String = "",
    val genre: String = "",
    val rating: String = "",
    val director: String = "",
    val cast: String = "",
    val seasons: List<Season> = emptyList(),
    /** Bande-annonce : identifiant de la vidéo YouTube donné par le serveur (souvent absent). */
    val trailer: String? = null,
)

data class Account(
    val type: String,
    val server: String = "",
    val user: String = "",
    val pass: String = "",
    val m3uUrl: String = "",
) {
    val isXtream get() = type == TYPE_XTREAM

    /**
     * Un lien M3U de type « get.php?username=…&password=… » est en fait un compte Xtream :
     * on le convertit pour profiter du guide TV complet et du replay.
     */
    fun xtreamFromM3u(): Account? {
        if (isXtream) return null
        val uri = runCatching { java.net.URI(m3uUrl.trim()) }.getOrNull() ?: return null
        val q = uri.rawQuery ?: return null
        val params = q.split("&").mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null
            else it.substring(0, i).lowercase() to java.net.URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
        val u = params["username"].orEmpty(); val p = params["password"].orEmpty()
        if (u.isEmpty() || p.isEmpty() || uri.host.isNullOrEmpty()) return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return Account(type = TYPE_XTREAM, server = "${uri.scheme ?: "http"}://${uri.host}$port", user = u, pass = p)
    }

    /** Nom affiché dans la pastille du compte. */
    val label get() = if (isXtream) user else "Playlist M3U"

    companion object {
        const val TYPE_XTREAM = "xtream"
        const val TYPE_M3U = "m3u"
    }
}

/** Mémorise le compte dans le stockage privé de l'application. */
/**
 * Comptes enregistrés (TTV : plusieurs comptes possibles, un seul actif à la fois).
 * Le compte actif reste aussi aux anciennes clés, pour rester compatible.
 */
object AccountStore {
    private const val PREFS = "compte"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(a: Account) = if (a.isXtream) "x|${a.server.trimEnd('/')}|${a.user}" else "m|${a.m3uUrl}"

    private fun toJson(a: Account) = org.json.JSONObject().apply {
        put("type", a.type); put("server", a.server); put("user", a.user); put("pass", a.pass); put("m3u", a.m3uUrl)
    }

    private fun fromJson(o: org.json.JSONObject) = Account(
        type = o.optString("type", Account.TYPE_XTREAM),
        server = o.optString("server"), user = o.optString("user"),
        pass = o.optString("pass"), m3uUrl = o.optString("m3u"),
    )

    fun load(ctx: Context): Account? {
        val p = prefs(ctx)
        val type = p.getString("type", null) ?: return null
        return Account(
            type = type,
            server = p.getString("server", "") ?: "",
            user = p.getString("user", "") ?: "",
            pass = p.getString("pass", "") ?: "",
            m3uUrl = p.getString("m3u", "") ?: "",
        )
    }

    /** Tous les comptes enregistrés (le compte actif compris). */
    fun all(ctx: Context): List<Account> {
        val list = mutableListOf<Account>()
        runCatching {
            val arr = org.json.JSONArray(prefs(ctx).getString("liste", "[]"))
            for (i in 0 until arr.length()) list += fromJson(arr.getJSONObject(i))
        }
        load(ctx)?.let { act -> if (list.none { key(it) == key(act) }) list.add(0, act) }
        return list
    }

    private fun saveList(ctx: Context, list: List<Account>) {
        val arr = org.json.JSONArray(); list.forEach { arr.put(toJson(it)) }
        prefs(ctx).edit().putString("liste", arr.toString()).apply()
    }

    fun isActive(ctx: Context, a: Account) = load(ctx)?.let { key(it) == key(a) } == true

    /** Enregistre le compte (ajout ou mise à jour) et en fait le compte actif. */
    fun save(ctx: Context, a: Account) {
        val list = all(ctx).filterNot { key(it) == key(a) }.toMutableList().apply { add(a) }
        saveList(ctx, list)
        setActive(ctx, a)
    }

    fun setActive(ctx: Context, a: Account) {
        prefs(ctx).edit()
            .putString("type", a.type)
            .putString("server", a.server)
            .putString("user", a.user)
            .putString("pass", a.pass)
            .putString("m3u", a.m3uUrl)
            .apply()
    }

    /** Supprime un compte ; s'il était actif, le suivant devient actif. Renvoie le nouveau compte actif. */
    fun remove(ctx: Context, a: Account): Account? {
        val wasActive = isActive(ctx, a)
        val list = all(ctx).filterNot { key(it) == key(a) }
        saveList(ctx, list)
        if (!wasActive) return load(ctx)
        val next = list.firstOrNull()
        if (next != null) setActive(ctx, next) else {
            prefs(ctx).edit().remove("type").remove("server").remove("user").remove("pass").remove("m3u").apply()
        }
        return next
    }

    /** Déconnexion complète : tous les comptes sont effacés. */
    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
    }
}
