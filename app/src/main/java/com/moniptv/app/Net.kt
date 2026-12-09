package com.moniptv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Net {
    /** Certains serveurs IPTV refusent les requêtes sans User-Agent « classique ». */
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 MonIPTV/1.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    /** Télécharge une page en texte (sur un thread réseau). */
    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder().url(url).build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Adresse invalide : $url")
        }
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("le serveur a répondu HTTP ${r.code}")
            r.body?.string() ?: ""
        }
    }

    /** Ajoute http:// si l'utilisateur l'a oublié. */
    fun normalizeUrl(s: String, trimSlash: Boolean = true): String {
        var t = s.trim()
        if (trimSlash) t = t.trimEnd('/')
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "http://$t"
    }
}
