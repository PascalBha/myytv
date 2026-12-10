package com.moniptv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object Net {
    /** Certains serveurs IPTV refusent les requêtes sans User-Agent « classique ». */
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 MonIPTV/1.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** Dossier où sont gardées les dernières réponses du serveur (listes, fiches). */
    private var cacheDir: File? = null

    /** Vrai si la dernière réponse vient de la copie enregistrée (serveur injoignable). */
    @Volatile var lastFromCache = false

    fun init(ctx: Context) {
        if (cacheDir == null) cacheDir = File(ctx.applicationContext.filesDir, "reponses").apply { mkdirs() }
    }

    private fun cacheFile(url: String): File? {
        val dir = cacheDir ?: return null
        val h = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, h)
    }

    /**
     * Télécharge une page en texte (sur un thread réseau).
     * Serveur lent ou injoignable : 3 essais (2 s puis 4 s d'attente), puis, s'il existe,
     * on renvoie la dernière réponse enregistrée pour que l'appli reste utilisable.
     */
    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder().url(url).build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Adresse invalide : $url")
        }
        var last: IOException? = null
        for (essai in 0 until 3) {
            if (essai > 0) kotlinx.coroutines.delay(2_000L * essai)
            try {
                val body = client.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) throw HttpError(r.code)
                    r.body?.string() ?: ""
                }
                lastFromCache = false
                // copie de secours (uniquement les réponses de l'API, pas les grosses playlists M3U)
                if (url.contains("player_api.php") && body.length > 2) {
                    runCatching { cacheFile(url)?.writeText(body) }
                }
                return@withContext body
            } catch (e: HttpError) {
                last = IOException("le serveur a répondu HTTP ${e.code}")
                if (e.code in 400..499 && e.code != 429) break   // refus net : inutile d'insister
            } catch (e: IOException) {
                last = e
            }
        }
        val saved = cacheFile(url)?.takeIf { it.exists() }
        if (saved != null) {
            lastFromCache = true
            return@withContext saved.readText()
        }
        throw last ?: IOException("serveur injoignable")
    }

    private class HttpError(val code: Int) : IOException("HTTP $code")

    /** Ajoute http:// si l'utilisateur l'a oublié. */
    fun normalizeUrl(s: String, trimSlash: Boolean = true): String {
        var t = s.trim()
        if (trimSlash) t = t.trimEnd('/')
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "http://$t"
    }
}
