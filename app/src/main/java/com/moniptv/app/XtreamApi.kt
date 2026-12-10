package com.moniptv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import android.util.Base64

/** Client de l'API « Xtream Codes » (player_api.php), utilisée par la plupart des fournisseurs IPTV. */
class XtreamApi(account: Account) {
    private val base = Net.normalizeUrl(account.server)
    private val user = account.user.trim()
    private val pass = account.pass.trim()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun api(action: String? = null, extra: String = ""): String {
        val u = "$base/player_api.php?username=${enc(user)}&password=${enc(pass)}"
        return if (action == null) u else "$u&action=$action$extra"
    }

    /** Vérifie les identifiants. Renvoie un petit texte d'information (statut, date d'expiration). */
    suspend fun login(): String {
        val text = Net.get(api())
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IOException("ce serveur ne répond pas comme un serveur Xtream Codes")
        }
        val info = json.optJSONObject("user_info")
            ?: throw IOException("réponse inattendue du serveur")
        if (info.optInt("auth", 0) != 1) throw IOException("identifiants refusés par le serveur")
        val status = info.str("status")
        if (status.isNotEmpty() && !status.equals("Active", true)) {
            throw IOException("compte « $status » chez le fournisseur")
        }
        val exp = info.str("exp_date").toLongOrNull()
        return if (exp != null && exp > 0) {
            "Connecté — abonnement valable jusqu'au " +
                DateFormat.getDateInstance(DateFormat.LONG).format(Date(exp * 1000))
        } else {
            "Connecté"
        }
    }

    suspend fun categories(kind: Kind): List<Category> {
        val action = when (kind) {
            Kind.LIVE -> "get_live_categories"
            Kind.MOVIE -> "get_vod_categories"
            Kind.SERIES -> "get_series_categories"
        }
        val arr = parseArray(Net.get(api(action)))
        return withContext(Dispatchers.Default) {
            objects(arr).map { Category(it.str("category_id"), it.str("category_name")) }
        }
    }

    suspend fun entries(kind: Kind): List<Entry> {
        val action = when (kind) {
            Kind.LIVE -> "get_live_streams"
            Kind.MOVIE -> "get_vod_streams"
            Kind.SERIES -> "get_series"
        }
        val arr = parseArray(Net.get(api(action)))
        return withContext(Dispatchers.Default) {
            objects(arr).map { o ->
                when (kind) {
                    Kind.LIVE -> {
                        val id = o.str("stream_id")
                        // replay : selon les serveurs, « 1 », 1, « true » ou seulement une durée en jours
                        val days = o.str("tv_archive_duration").trim().toDoubleOrNull()?.toInt() ?: 0
                        val archive = o.str("tv_archive").trim().lowercase() in setOf("1", "true", "yes") || days > 0
                        Entry(id, o.str("name"), o.str("stream_icon").ifBlank { null },
                            o.str("category_id"), kind, "$base/live/$user/$pass/$id.ts",
                            catchupDays = if (archive) days.coerceAtLeast(1) else 0)
                    }
                    Kind.MOVIE -> {
                        val id = o.str("stream_id")
                        val ext = o.str("container_extension").ifBlank { "mp4" }
                        Entry(id, o.str("name"), o.str("stream_icon").ifBlank { null },
                            o.str("category_id"), kind, "$base/movie/$user/$pass/$id.$ext",
                            rating = rating(o.str("rating")),
                            info = listInfo(o.str("year").ifBlank { o.str("release_date") }.ifBlank {
                                // année entre parenthèses dans le nom : « Titre (2023) »
                                Regex("""[(\[]((19|20)\d{2})[)\]]""").find(o.str("name"))?.groupValues?.get(1).orEmpty()
                            }, o.str("genre")))
                    }
                    Kind.SERIES -> Entry(o.str("series_id"), o.str("name"), o.str("cover").ifBlank { null },
                        o.str("category_id"), kind, null, rating = rating(o.str("rating")),
                        info = listInfo(o.str("releaseDate").ifBlank { o.str("release_date") }.ifBlank { o.str("year") }, o.str("genre")))
                }
            }
        }
    }

    /** Fiche complète d'un film : résumé, année, durée, genre, note, réalisateur, acteurs. */
    suspend fun vodInfo(e: Entry): Details {
        val json = obj(Net.get(api("get_vod_info", "&vod_id=${enc(e.id)}")))
        val info = json.optJSONObject("info") ?: JSONObject()
        val secs = info.str("duration_secs").toLongOrNull()
        return Details(
            title = info.str("name").ifBlank { e.name },
            poster = info.str("movie_image").ifBlank { info.str("cover_big") }.ifBlank { e.logo.orEmpty() }.ifBlank { null },
            backdrop = backdrop(info),
            plot = info.str("plot").ifBlank { info.str("description") },
            year = year(info.str("releasedate").ifBlank { info.str("release_date") }.ifBlank { info.str("year") }),
            duration = if (secs != null && secs > 0) formatSecs(secs) else formatClock(info.str("duration")),
            genre = info.str("genre"),
            rating = rating(info.str("rating")).orEmpty().ifBlank { e.rating.orEmpty() },
            director = info.str("director"),
            cast = info.str("cast").ifBlank { info.str("actors") },
            trailer = youtubeId(info.str("youtube_trailer").ifBlank { info.str("trailer") }),
        )
    }

    /** Fiche d'une série avec ses saisons et épisodes. */
    suspend fun seriesInfo(e: Entry): Details {
        val json = obj(Net.get(api("get_series_info", "&series_id=${enc(e.id)}")))
        val info = json.optJSONObject("info") ?: JSONObject()

        // Selon les serveurs, "episodes" est un objet {"1":[...]} ou un tableau [[...]]
        val raw = mutableListOf<Pair<String, JSONArray>>()
        when (val eps = json.opt("episodes")) {
            is JSONObject -> eps.keys().forEach { k -> eps.optJSONArray(k)?.let { raw.add(k to it) } }
            is JSONArray -> for (i in 0 until eps.length()) {
                eps.optJSONArray(i)?.let { raw.add((i + 1).toString() to it) }
            }
        }
        raw.sortBy { it.first.toIntOrNull() ?: 0 }

        val seasons = raw.map { (season, arr) ->
            Season(season, objects(arr).map { o ->
                val id = o.str("id")
                val ext = o.str("container_extension").ifBlank { "mp4" }
                val num = o.str("episode_num")
                val epInfo = o.optJSONObject("info") ?: JSONObject()
                val title = o.str("title").ifBlank { "Saison $season — Épisode $num" }
                val img = epInfo.str("movie_image").ifBlank { null }
                val secs = epInfo.str("duration_secs").toLongOrNull()
                Episode(
                    entry = Entry(id, title, img, season, Kind.MOVIE, "$base/series/$user/$pass/$id.$ext"),
                    number = num,
                    title = title,
                    image = img,
                    duration = if (secs != null && secs > 0) formatSecs(secs) else formatClock(epInfo.str("duration")),
                    plot = epInfo.str("plot"),
                )
            })
        }.filter { it.episodes.isNotEmpty() }

        val runTime = info.str("episode_run_time").toIntOrNull()
        return Details(
            title = info.str("name").ifBlank { e.name },
            poster = info.str("cover").ifBlank { e.logo.orEmpty() }.ifBlank { null },
            backdrop = backdrop(info),
            plot = info.str("plot"),
            year = year(info.str("releaseDate").ifBlank { info.str("release_date") }),
            duration = if (runTime != null && runTime > 0) "$runTime min / épisode" else "",
            genre = info.str("genre"),
            rating = rating(info.str("rating")).orEmpty().ifBlank { e.rating.orEmpty() },
            director = info.str("director"),
            cast = info.str("cast"),
            seasons = seasons,
            trailer = youtubeId(info.str("youtube_trailer").ifBlank { info.str("trailer") }),
        )
    }

    /** Liste à plat des épisodes (utilisée par l'ancien écran Épisodes). */
    suspend fun episodes(seriesId: String): List<Entry> =
        seriesInfo(Entry(seriesId, "", null, "", Kind.SERIES, null)).seasons.flatMap { s -> s.episodes.map { it.entry } }

    /** Programme en cours et suivants d'une chaîne (guide TV). */
    suspend fun shortEpg(streamId: String): List<Program> {
        val json = obj(Net.get(api("get_short_epg", "&stream_id=${enc(streamId)}&limit=4")))
        val arr = json.optJSONArray("epg_listings") ?: return emptyList()
        return objects(arr).mapNotNull { o ->
            val start = o.str("start_timestamp").toLongOrNull() ?: return@mapNotNull null
            val end = o.str("stop_timestamp").toLongOrNull() ?: o.str("end_timestamp").toLongOrNull()
                ?: return@mapNotNull null
            Program(decode(o.str("title")), start, end)
        }.sortedBy { it.start }
    }

    /** Guide complet d'une chaîne (émissions passées et à venir) — sert au replay. */
    suspend fun fullEpg(streamId: String): List<Listing> {
        val json = obj(Net.get(api("get_simple_data_table", "&stream_id=${enc(streamId)}")))
        val arr = json.optJSONArray("epg_listings") ?: return emptyList()
        return withContext(Dispatchers.Default) {
            objects(arr).mapNotNull { o ->
                val start = o.str("start_timestamp").toLongOrNull() ?: return@mapNotNull null
                val end = o.str("stop_timestamp").toLongOrNull() ?: o.str("end_timestamp").toLongOrNull()
                    ?: return@mapNotNull null
                Listing(
                    title = decode(o.str("title")).ifBlank { "Émission" },
                    description = decode(o.str("description")),
                    start = start,
                    end = end,
                    startServer = o.str("start"),
                    // champ absent = on suppose l'émission enregistrée
                    hasArchive = o.isNull("has_archive") || !o.has("has_archive") || o.str("has_archive") == "1",
                )
            }.sortedBy { it.start }
        }
    }

    /**
     * Adresses de lecture d'une émission passée. Les serveurs Xtream acceptent l'une ou l'autre forme :
     *  /timeshift/user/pass/durée_minutes/AAAA-MM-JJ:HH-MM/id.ts  ou  timeshift.php?…
     */
    fun replayUrls(streamId: String, l: Listing): List<String> {
        val minutes = ((l.end - l.start) / 60).coerceAtLeast(1)
        val startParam = serverStart(l)
        return listOf(
            "$base/timeshift/$user/$pass/$minutes/$startParam/$streamId.ts",
            "$base/streaming/timeshift.php?username=${enc(user)}&password=${enc(pass)}&stream=$streamId&start=$startParam&duration=$minutes",
        )
    }

    /** « 2026-12-08 20:00:00 » → « 2026-12-08:20-00 » (heure du serveur). */
    private fun serverStart(l: Listing): String {
        val m = Regex("""(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})""").find(l.startServer)
        if (m != null) return "${m.groupValues[1]}:${m.groupValues[2]}-${m.groupValues[3]}"
        return java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).format(Date(l.start * 1000))
    }

    private fun obj(text: String): JSONObject = try {
        JSONObject(text.trim())
    } catch (e: Exception) {
        throw IOException("réponse inattendue du serveur")
    }

    private fun backdrop(info: JSONObject): String? = when (val b = info.opt("backdrop_path")) {
        is JSONArray -> (0 until b.length()).map { b.optString(it) }.firstOrNull { it.isNotBlank() && it != "null" }
        is String -> b.takeIf { it.isNotBlank() && it != "null" }
        else -> null
    }

    /** Identifiant YouTube (11 caractères) à partir d'un identifiant seul ou d'une adresse YouTube. */
    private fun youtubeId(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(s)) return s
        return Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})").find(s)?.groupValues?.get(1)
    }

    /** « 2024 · Action » (premier genre seulement), ou ce qui est disponible. */
    private fun listInfo(dateOrName: String, genre: String): String {
        val y = year(dateOrName)
        val g = genre.split(',', '/', '|').firstOrNull()?.trim().orEmpty()
        return listOf(y, g).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun year(s: String): String = Regex("""(19|20)\d{2}""").find(s)?.value.orEmpty()

    private fun rating(s: String): String? {
        val d = s.replace(',', '.').toDoubleOrNull() ?: return null
        if (d <= 0) return null
        return String.format(Locale.US, "%.1f", if (d > 10) d / 10 else d)
    }

    private fun formatSecs(secs: Long): String {
        val h = secs / 3600
        val m = (secs % 3600) / 60
        return if (h > 0) "$h h ${"%02d".format(m)}" else "$m min"
    }

    private fun formatClock(s: String): String {
        val parts = s.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when {
            parts.size >= 2 -> formatSecs(parts[0] * 3600 + parts[1] * 60 + (parts.getOrNull(2) ?: 0))
            parts.size == 1 && parts[0] > 0 -> "${parts[0]} min"
            else -> ""
        }
    }

    /** Les titres du guide TV sont souvent encodés en base64. */
    private fun decode(s: String): String {
        if (!Regex("""^[A-Za-z0-9+/=\s]+$""").matches(s) || s.length % 4 != 0) return s
        return try {
            val out = String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8).trim()
            if (out.isBlank() || out.any { it == '\uFFFD' || (it.isISOControl() && it != '\n') }) s else out
        } catch (e: Exception) {
            s
        }
    }

    private fun parseArray(text: String): JSONArray {
        val t = text.trim()
        if (!t.startsWith("[")) return JSONArray()
        return try { JSONArray(t) } catch (e: Exception) { JSONArray() }
    }

    private fun objects(arr: JSONArray): List<JSONObject> =
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
}

/** optString renvoie "null" pour les valeurs JSON nulles : on renvoie "" à la place. */
fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
