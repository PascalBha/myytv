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
object AccountStore {
    private const val PREFS = "compte"

    fun load(ctx: Context): Account? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val type = p.getString("type", null) ?: return null
        return Account(
            type = type,
            server = p.getString("server", "") ?: "",
            user = p.getString("user", "") ?: "",
            pass = p.getString("pass", "") ?: "",
            m3uUrl = p.getString("m3u", "") ?: "",
        )
    }

    fun save(ctx: Context, a: Account) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("type", a.type)
            .putString("server", a.server)
            .putString("user", a.user)
            .putString("pass", a.pass)
            .putString("m3u", a.m3uUrl)
            .apply()
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
