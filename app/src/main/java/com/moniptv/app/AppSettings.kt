package com.moniptv.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

/** Réglages de l'appli, enregistrés sur l'appareil. */
object AppSettings {
    private const val PREFS = "reglages"
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private val p: SharedPreferences get() = prefs ?: error("AppSettings.init() non appelé")

    /** Pseudo affiché en haut de l'accueil ("" = nom du compte). */
    var displayName: String
        get() = p.getString("pseudo", "") ?: ""
        set(v) = p.edit().putString("pseudo", v.trim()).apply()

    /** Langue audio préférée ("" = langue d'origine du film). */
    var audioLang: String
        get() = p.getString("langue_audio", "") ?: ""
        set(v) = p.edit().putString("langue_audio", v).apply()

    /** Sous-titres : "off" = désactivés, "" = automatiques si disponibles, sinon code de langue. */
    var subsLang: String
        get() = p.getString("langue_sous_titres", "off") ?: "off"
        set(v) = p.edit().putString("langue_sous_titres", v).apply()

    /** Taille des sous-titres : 0 petite, 1 normale, 2 grande, 3 très grande. */
    var subsSize: Int
        get() = p.getInt("taille_sous_titres", 1)
        set(v) = p.edit().putInt("taille_sous_titres", v).apply()

    /** Qualité vidéo maximale : 0 = automatique, sinon hauteur en pixels (1080, 720, 480). */
    var maxQuality: Int
        get() = p.getInt("qualite_max", 0)
        set(v) = p.edit().putInt("qualite_max", v).apply()

    /** Afficher le débit et la résolution pendant la lecture. */
    var showStats: Boolean
        get() = p.getBoolean("afficher_debit", false)
        set(v) = p.edit().putBoolean("afficher_debit", v).apply()

    /** Nombre d'éléments vus à la dernière mise à jour (pour annoncer les nouveautés). */
    fun lastCount(kind: Kind) = p.getInt("nb_${kind.name}", -1)
    fun setLastCount(kind: Kind, n: Int) = p.edit().putInt("nb_${kind.name}", n).apply()

    /** Aperçu vidéo dans le guide Direct : 0 désactivé, 1 sans le son, 2 avec le son. */
    var previewMode: Int
        get() = p.getInt("apercu_direct", 2)
        set(v) = p.edit().putInt("apercu_direct", v).apply()

    val previewModes = listOf("Désactivé", "Image seule (sans le son)", "Image et son")

    val previewVolume: Float get() = if (previewMode == 2) 1f else 0f

    /** Avance / retour rapide : 10, 20 ou 30 secondes. */
    var seekStep: Int
        get() = p.getInt("saut_secondes", 10)
        set(v) = p.edit().putInt("saut_secondes", v).apply()

    /** Chaînes en direct : 0 = HLS (.m3u8) d'abord puis TS, 1 = TS (.ts) d'abord puis HLS. */
    var liveFormat: Int
        get() = p.getInt("format_direct", 0)
        set(v) = p.edit().putInt("format_direct", v).apply()

    /** Bandes-annonces sur la fiche : 0 = automatique (sans le son), 1 = seulement sur bouton, 2 = désactivées. */
    var trailerMode: Int
        get() = p.getInt("bande_annonce", 0)
        set(v) = p.edit().putInt("bande_annonce", v).apply()

    val trailerModes = listOf("Automatique (sans le son)", "Seulement avec le bouton", "Désactivées")

    /** Afficher l'heure en haut à gauche avec la barre de lecture. */
    /** Format de l'image : 0 automatique, 1 remplir (zoom), 2 étirer, 3 forcer 16:9, 4 forcer 4:3. */
    var aspectMode: Int
        get() = p.getInt("format_image", 0)
        set(v) = p.edit().putInt("format_image", v).apply()

    var showClock: Boolean
        get() = p.getBoolean("afficher_heure", true)
        set(v) = p.edit().putBoolean("afficher_heure", v).apply()

    /** Décalage horaire appliqué au guide TV, en heures (-12 à +12). */
    var epgOffsetHours: Int
        get() = p.getInt("decalage_guide", 0)
        set(v) = p.edit().putInt("decalage_guide", v).apply()

    val languages = listOf(
        "fr" to "Français", "en" to "Anglais", "es" to "Espagnol", "ar" to "Arabe", "de" to "Allemand",
        "it" to "Italien", "pt" to "Portugais", "tr" to "Turc", "nl" to "Néerlandais", "pl" to "Polonais",
        "ru" to "Russe", "hi" to "Hindi", "ja" to "Japonais", "ko" to "Coréen", "zh" to "Chinois",
    )

    fun languageName(code: String) = languages.firstOrNull { it.first == code }?.second
        ?: java.util.Locale(code).getDisplayLanguage(java.util.Locale.FRANCE)
            .replaceFirstChar { it.titlecase(java.util.Locale.FRANCE) }.ifBlank { code }

    val subsSizes = listOf("Petite", "Normale", "Grande", "Très grande")
    val subsScale = floatArrayOf(0.8f, 1.0f, 1.3f, 1.6f)

    /** Mesure le débit internet en téléchargeant un fichier de test (≈ 10 s max). Résultat en Mb/s. */
    suspend fun speedTest(onProgress: (Double) -> Unit = {}): Double = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=50000000").build()
        val start = System.nanoTime()
        var total = 0L
        var lastReport = start
        Net.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("serveur de test indisponible (HTTP ${r.code})")
            val src = r.body?.byteStream() ?: throw IOException("réponse vide")
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                total += n
                val now = System.nanoTime()
                if (now - lastReport > 500_000_000L) {
                    lastReport = now
                    val mbps = total * 8 / ((now - start) / 1e9) / 1e6
                    withContext(Dispatchers.Main) { onProgress(mbps) }
                }
                if (now - start > 10_000_000_000L) break
            }
        }
        val secs = (System.nanoTime() - start) / 1e9
        total * 8 / secs / 1e6
    }

    fun speedVerdict(mbps: Double) = when {
        mbps < 5 -> "Faible : qualité standard seulement, coupures possibles"
        mbps < 15 -> "Correct : HD (720p) confortable"
        mbps < 30 -> "Bon : Full HD (1080p) sans souci"
        else -> "Excellent : 4K possible"
    }
}
