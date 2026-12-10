package com.moniptv.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guide TV : programme en cours / à suivre, gardé 10 minutes en mémoire. */
object Epg {
    private const val TTL_MS = 10 * 60_000L
    private val cache = HashMap<String, Pair<Long, List<Program>>>()
    private val limiter = Semaphore(2)   // pas plus de 4 requêtes à la fois
    private val hours = SimpleDateFormat("HH:mm", Locale.FRANCE)

    val available: Boolean get() = Repo.account?.isXtream == true

    fun cached(id: String): List<Program>? =
        cache[id]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.second

    suspend fun load(id: String): List<Program> {
        cached(id)?.let { return it }
        val acc = Repo.account
        if (acc == null || !acc.isXtream) return emptyList()
        var failed = false
        val list = limiter.withPermit {
            cached(id) ?: try {
                XtreamApi(acc).shortEpg(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                emptyList()
            }
        }
        // échec (serveur occupé) : on ne le garde qu'1 minute au lieu de 10, pour réessayer ensuite
        cache[id] = (if (failed) System.currentTimeMillis() - TTL_MS + 60_000L else System.currentTimeMillis()) to list
        return list
    }

    /** Heure « corrigée » : on décale l'heure actuelle plutôt que chaque programme. */
    fun shift() = AppSettings.epgOffsetHours * 3600L
    private fun nowSec() = System.currentTimeMillis() / 1000 - shift()

    fun current(list: List<Program>?): Program? = list?.firstOrNull { nowSec() in it.start until it.end }

    fun next(list: List<Program>?): Program? {
        val t = nowSec()
        return list?.firstOrNull { it.start > t }
    }

    /** Avancement du programme, de 0 à 100. */
    fun progress(p: Program): Int {
        val len = (p.end - p.start).coerceAtLeast(1)
        return (((nowSec() - p.start) * 100) / len).toInt().coerceIn(0, 100)
    }

    fun time(sec: Long): String = hours.format(Date((sec + shift()) * 1000))

    fun range(p: Program) = "${time(p.start)} – ${time(p.end)}"

    fun clear() = cache.clear()
}
