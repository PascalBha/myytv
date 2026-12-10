package com.moniptv.app

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Écran Réglages : profil, lecture (langues, sous-titres, qualité), guide TV et heure, réseau. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private val refreshers = mutableListOf<() -> Unit>()
    private var speedRunning = false
    private var lastSpeed: String = "Appuyez sur OK pour lancer le test"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ensureAccount()) return
        setContentView(R.layout.activity_settings)
        installLivingBackground()
        list = findViewById(R.id.settingsList)
        findViewById<View>(R.id.btnBack).apply {
            focusZoom(1.08f)
            setOnClickListener { finish() }
        }
        build()
        // première rubrique (télé) ou premier réglage (téléphone)
        val cats = findViewById<LinearLayout>(R.id.settingsCats)
        if (cats.childCount > 0) cats.getChildAt(0).requestFocus()
        else findViewById<LinearLayout>(R.id.settingsList).getChildAt(1)?.requestFocus()
    }

    private fun build() {
        header("PROFIL")
        row("Pseudo affiché", "Le nom affiché en haut de l'accueil — OK pour le modifier",
            value = { AppSettings.displayName.ifBlank { Repo.account?.label.orEmpty() } }) { refresh ->
            editPseudo { refresh() }
        }

        header("LECTURE")
        row("Langue audio préférée", "Choisie automatiquement au lancement ; modifiable aussi pendant la lecture (bouton Menu)",
            value = { if (AppSettings.audioLang.isEmpty()) "Langue d'origine" else AppSettings.languageName(AppSettings.audioLang) }) { refresh ->
            val codes = listOf("") + AppSettings.languages.map { it.first }
            val labels = listOf("Langue d'origine") + AppSettings.languages.map { it.second }
            choose("Langue audio préférée", labels, codes.indexOf(AppSettings.audioLang)) { i ->
                AppSettings.audioLang = codes[i]; refresh()
            }
        }
        row("Sous-titres", "Choisis automatiquement au lancement ; modifiables aussi pendant la lecture (bouton Menu)",
            value = {
                when (val s = AppSettings.subsLang) {
                    "off" -> "Désactivés"
                    "" -> "Automatiques"
                    else -> AppSettings.languageName(s)
                }
            }) { refresh ->
            val codes = listOf("off", "") + AppSettings.languages.map { it.first }
            val labels = listOf("Désactivés", "Automatiques (si disponibles)") + AppSettings.languages.map { it.second }
            choose("Sous-titres", labels, codes.indexOf(AppSettings.subsLang).coerceAtLeast(0)) { i ->
                AppSettings.subsLang = codes[i]; refresh()
            }
        }
        row("Taille des sous-titres", null, value = { AppSettings.subsSizes[AppSettings.subsSize.coerceIn(0, 3)] }) { refresh ->
            choose("Taille des sous-titres", AppSettings.subsSizes, AppSettings.subsSize) { i ->
                AppSettings.subsSize = i; refresh()
            }
        }
        row("Qualité vidéo maximale", "Limiter la qualité aide si la connexion est faible",
            value = { qualityLabel(AppSettings.maxQuality) }) { refresh ->
            val values = listOf(0, 1080, 720, 480)
            choose("Qualité vidéo maximale", values.map { qualityLabel(it) }, values.indexOf(AppSettings.maxQuality).coerceAtLeast(0)) { i ->
                AppSettings.maxQuality = values[i]; refresh()
            }
        }
        row("Bandes-annonces", "Sur la fiche d'un film ou d'une série, si le serveur en fournit une",
            value = { AppSettings.trailerModes[AppSettings.trailerMode.coerceIn(0, 2)] }) { refresh ->
            choose("Bandes-annonces", AppSettings.trailerModes, AppSettings.trailerMode.coerceIn(0, 2)) { i ->
                AppSettings.trailerMode = i; refresh()
            }
        }
        row("Format des chaînes en direct", "Si des chaînes restent en écran noir, essayez l'autre format",
            value = { if (AppSettings.liveFormat == 0) "HLS d'abord (conseillé)" else "TS d'abord" }) { refresh ->
            val labels = listOf("HLS d'abord (conseillé)", "TS d'abord")
            choose("Format des chaînes en direct", labels, AppSettings.liveFormat.coerceIn(0, 1)) { i ->
                AppSettings.liveFormat = i; refresh()
            }
        }
        row("Afficher l'heure pendant la lecture", "Direct, films et séries : en haut à gauche, avec la barre de lecture",
            value = { if (AppSettings.showClock) "Oui" else "Non" }) { refresh ->
            AppSettings.showClock = !AppSettings.showClock; refresh()
        }
        row("Afficher le débit pendant la lecture", "Chaînes en direct : 5 barres, débit et résolution en haut à droite, avec la barre de lecture",
            value = { if (AppSettings.showStats) "Oui" else "Non" }) { refresh ->
            AppSettings.showStats = !AppSettings.showStats; refresh()
        }

        row("Aperçu des chaînes en direct", "Petite vidéo de la chaîne sélectionnée, à droite du guide",
            value = { AppSettings.previewModes[AppSettings.previewMode.coerceIn(0, 2)] }) { refresh ->
            choose("Aperçu des chaînes en direct", AppSettings.previewModes, AppSettings.previewMode.coerceIn(0, 2)) { i ->
                AppSettings.previewMode = i; refresh()
            }
        }

        header("CONTRÔLE PARENTAL")
        row("Protection des contenus adultes", "Activée : code demandé pour les catégories adultes. Désactivée : accès libre, sans code",
            value = { if (Parental.enabled) "Activée" else "Désactivée" }) { _ ->
            if (Parental.enabled) {
                // désactiver : le code actuel est demandé (sinon n'importe qui pourrait l'enlever)
                if (Parental.hasPin) {
                    askPin("Désactiver la protection", "Entrez votre code parental") { pin ->
                        if (Parental.check(pin)) {
                            Parental.enabled = false
                            toast("Protection désactivée : plus de code demandé")
                            refreshers.forEach { it() }
                        } else toast("Code incorrect")
                    }
                } else {
                    Parental.enabled = false
                    toast("Protection désactivée : plus de code demandé")
                    refreshers.forEach { it() }
                }
            } else {
                // activer : on crée le code s'il n'existe pas encore
                if (Parental.hasPin) {
                    Parental.enabled = true
                    toast("Protection activée : le code sera demandé")
                    refreshers.forEach { it() }
                } else {
                    createParentalPin {
                        Parental.enabled = true
                        refreshers.forEach { it() }
                    }
                }
            }
        }
        row("Code parental", "Code à 4 chiffres demandé pour ouvrir les catégories adultes (Direct, Films, Séries)",
            value = { if (Parental.hasPin) "Activé" else "Pas encore créé (demandé à la 1re ouverture)" }) { refresh ->
            if (!Parental.hasPin) {
                createParentalPin { refreshers.forEach { it() } }
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Code parental")
                    .setItems(arrayOf("Modifier le code", "Supprimer le code")) { _, which ->
                        if (which == 0) changeParentalPin { refreshers.forEach { it() } }
                        else removeParentalPin { refreshers.forEach { it() } }
                    }
                    .setNegativeButton(R.string.no, null)
                    .show()
            }
        }

        header("HISTORIQUE DE VISIONNAGE")
        row("Voir l'historique", "Chaînes, films et séries regardés — maintenir OK sur un élément pour le retirer",
            value = { historySummary() }) { _ ->
            startActivity(android.content.Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_HISTORY, true))
        }
        row("Effacer l'historique", "Direct, films, séries ou tout l'historique",
            value = { "" }) { refresh ->
            val groups = WatchHistory.Group.values()
            val labels = groups.map { "Historique ${it.label} (${WatchHistory.count(it)})" } +
                "Tout l'historique (${WatchHistory.count()})"
            AlertDialog.Builder(this)
                .setTitle("Effacer l'historique")
                .setItems(labels.toTypedArray()) { _, which ->
                    val grp = groups.getOrNull(which)
                    AlertDialog.Builder(this)
                        .setMessage(if (grp == null) "Effacer tout l'historique de visionnage ?" else "Effacer l'historique ${grp.label} ?")
                        .setPositiveButton("Effacer") { _, _ ->
                            WatchHistory.clear(this, grp)
                            toast("Historique effacé")
                            refreshers.forEach { it() }
                        }
                        .setNegativeButton(R.string.no, null)
                        .show()
                }
                .setNegativeButton(R.string.no, null)
                .show()
        }
        row("Enregistrer l'historique", "Désactivez pour ne plus garder de trace de ce qui est regardé",
            value = { if (WatchHistory.enabled) "Oui" else "Non" }) { refresh ->
            WatchHistory.enabled = !WatchHistory.enabled; refresh()
        }

        header("MISE À JOUR DES LISTES")
        row("Actualiser maintenant", "Les listes se mettent à jour à chaque lancement et au retour sur l'accueil après 1 h ; OK pour forcer",
            value = { refreshState }) { refresh -> refreshNow(refresh) }

        header("HEURE ET GUIDE TV")
        row("Heure et fuseau horaire", "OK pour ouvrir les réglages Date et heure du Fire TV",
            value = { SimpleDateFormat("EEEE d MMMM · HH:mm", Locale.FRANCE).format(Date()) }) { refresh ->
            openSystemSettings(android.provider.Settings.ACTION_DATE_SETTINGS)
            refresh()
        }
        row("Décalage du guide TV", "Si les programmes affichés sont en avance ou en retard",
            value = { offsetLabel(AppSettings.epgOffsetHours) }) { refresh ->
            val values = (-12..12).toList()
            choose("Décalage du guide TV", values.map { offsetLabel(it) }, values.indexOf(AppSettings.epgOffsetHours)) { i ->
                AppSettings.epgOffsetHours = values[i]; refresh()
            }
        }

        header("RÉSEAU")
        row("Connexion réseau", "OK pour ouvrir les réglages réseau du Fire TV", value = { connectionType() }) { refresh ->
            openSystemSettings(android.provider.Settings.ACTION_WIFI_SETTINGS)
            refresh()
        }
        row("Tester le débit de connexion", "Mesure la vitesse de votre connexion internet (environ 10 s)",
            value = { lastSpeed }) { refresh -> runSpeedTest(refresh) }

        header("COMPTE")
        row("Comptes", "Changer de compte, ajouter un deuxième compte ou en supprimer un",
            value = {
                val n = AccountStore.all(this).size
                (Repo.account?.label ?: "") + if (n > 1) "  ·  $n comptes" else ""
            }) { refresh -> accountsMenu(refresh) }
        row("Ajouter un compte", "Serveur, identifiant et mot de passe d'un autre abonnement (ou lien M3U)", value = { "" }) { _ ->
            startActivity(android.content.Intent(this, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_ADD, true))
        }
        row("Se déconnecter", "Supprime tous les comptes, les favoris et l'historique de cet appareil", value = { "" }) { _ ->
            AlertDialog.Builder(this)
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.yes) { _, _ -> logout() }
                .setNegativeButton(R.string.no, null)
                .show()
        }
    }

    // ------------------------------------------------------------------ construction des lignes

    /** TTV (télé) : une rubrique = une bulle à gauche + un bloc de réglages à droite. */
    private val sections = mutableListOf<Pair<String, LinearLayout>>()
    private val sectionDescs = mapOf(
        "PROFIL" to "Le nom affiché dans l'appli",
        "LECTURE" to "Son, sous-titres, qualité et affichage pendant la lecture",
        "CONTRÔLE PARENTAL" to "Code à 4 chiffres pour les catégories adultes",
        "HISTORIQUE DE VISIONNAGE" to "Ce que vous avez regardé",
        "MISE À JOUR DES LISTES" to "Chaînes, films et séries du serveur",
        "HEURE ET GUIDE TV" to "Heure de l'appareil et décalage du programme TV",
        "RÉSEAU" to "Connexion et test de débit",
        "COMPTE" to "Identifiants de cet appareil",
    )

    private fun showSection(i: Int) {
        sections.forEachIndexed { k, (_, v) -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        val (name, _) = sections[i]
        findViewById<TextView>(R.id.sectionTitle).apply { visibility = View.VISIBLE; text = pretty(name) }
        findViewById<TextView>(R.id.sectionDesc).apply {
            val d = sectionDescs[name]
            visibility = if (d == null) View.GONE else View.VISIBLE
            text = d.orEmpty()
        }
        val cats = findViewById<LinearLayout>(R.id.settingsCats)
        for (k in 0 until cats.childCount) cats.getChildAt(k).isSelected = k == i
    }

    private fun pretty(s: String) = s.lowercase(Locale.FRANCE).replaceFirstChar { it.titlecase(Locale.FRANCE) }

    private fun header(text: String) {
        if (!resources.getBoolean(R.bool.wide)) {
            // téléphone : liste simple avec titres
            val v = LayoutInflater.from(this).inflate(R.layout.item_setting_header, list, false) as TextView
            v.text = text
            findViewById<LinearLayout>(R.id.settingsList).addView(v)
            list = findViewById(R.id.settingsList)
            return
        }
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (sections.isEmpty()) View.VISIBLE else View.GONE
        }
        findViewById<LinearLayout>(R.id.settingsList).addView(section)
        list = section
        val index = sections.size
        sections += text to section
        val cats = findViewById<LinearLayout>(R.id.settingsCats)
        findViewById<View>(R.id.settingsCatsScroll).visibility = View.VISIBLE
        val bubble = LayoutInflater.from(this).inflate(R.layout.item_chip, cats, false)
        bubble.findViewById<TextView>(R.id.title).text = pretty(text)
        val dp = resources.displayMetrics.density
        bubble.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (38 * dp).toInt()).apply {
            bottomMargin = (9 * dp).toInt()
        }
        bubble.setOnFocusChangeListener { _, has -> if (has) showSection(index) }
        bubble.setOnClickListener { showSection(index); section.getChildAt(0)?.requestFocus() }
        cats.addView(bubble)
        if (index == 0) showSection(0)
    }

    private fun row(title: String, hint: String?, value: () -> String, onClick: (refresh: () -> Unit) -> Unit) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_setting, list, false)
        v.findViewById<TextView>(R.id.settingTitle).text = title
        v.findViewById<TextView>(R.id.settingHint).apply {
            visibility = if (hint == null) View.GONE else View.VISIBLE
            text = hint.orEmpty()
        }
        val valueView = v.findViewById<TextView>(R.id.settingValue)
        val refresh = { valueView.text = value().let { if (it.isBlank()) "›" else "$it  ›" } }
        refresh()
        refreshers += refresh
        v.setOnClickListener { onClick(refresh) }
        list.addView(v)
    }

    override fun onResume() {
        super.onResume()
        refreshers.forEach { it() }   // l'heure ou le réseau ont pu changer
    }

    /** Ouvre un écran de réglages du système ; à défaut, les réglages généraux. */
    private fun openSystemSettings(action: String) {
        val tries = listOf(action, android.provider.Settings.ACTION_WIRELESS_SETTINGS, android.provider.Settings.ACTION_SETTINGS)
        for (a in tries) {
            try {
                startActivity(android.content.Intent(a))
                return
            } catch (e: Exception) {
                // écran indisponible sur cet appareil : on essaie le suivant
            }
        }
        toast("Ouvrez les Paramètres du Fire TV depuis l'écran d'accueil")
    }

    private fun choose(title: String, labels: List<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { d, which ->
                onPick(which)
                d.dismiss()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun qualityLabel(q: Int) = when (q) {
        0 -> "Automatique (la meilleure possible)"
        else -> "${q}p maximum"
    }

    private fun offsetLabel(h: Int) = when {
        h == 0 -> "Aucun"
        h > 0 -> "+$h h"
        else -> "$h h"
    }

    private fun connectionType(): String {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        return if (Build.VERSION.SDK_INT >= 23) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Non connecté"
            val base = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Câble Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Données mobiles"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Connecté"
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && base != "VPN") "$base + VPN" else base
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.typeName ?: "Non connecté"
        }
    }

    private fun historySummary(): String {
        val n = WatchHistory.count()
        if (n == 0) return "Vide"
        return WatchHistory.Group.values().joinToString("  ·  ") { "${it.label} ${WatchHistory.count(it)}" }
    }

    private var refreshing = false
    private var refreshState: String = ""
        get() = field.ifBlank {
            val t = Repo.lastUpdate
            if (t == 0L) "" else "Dernière : " + SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t))
        }

    /**
     * Redemande au serveur les chaînes, films et séries, et annonce les nouveautés.
     * Affiche un pourcentage de 0 à 100 % : chaque liste compte pour un tiers, et le chiffre
     * avance doucement pendant le téléchargement d'une liste sans jamais dépasser sa part.
     */
    private fun refreshNow(refresh: () -> Unit) {
        if (refreshing) return
        refreshing = true
        Repo.invalidate()
        Epg.clear()
        val kinds = listOf(Kind.LIVE, Kind.MOVIE, Kind.SERIES)
        // poids de chaque liste (les films et séries sont bien plus longs à télécharger)
        val weights = listOf(20, 45, 35)
        var percent = 0.0
        var done = 0          // part terminée (en %)
        var current = 0       // part de la liste en cours (en %)
        var step = "chaînes"
        fun show() {
            refreshState = "Mise à jour… ${percent.toInt()} %  ($step)"
            refresh()
        }
        show()
        lifecycleScope.launch {
            // avance progressive : se rapproche de la fin de la liste en cours sans l'atteindre
            val ticker = launch {
                while (true) {
                    kotlinx.coroutines.delay(150)
                    val cap = done + current * 0.95
                    percent += (cap - percent) * 0.06
                    show()
                }
            }
            try {
                val parts = mutableListOf<String>()
                for ((i, k) in kinds.withIndex()) {
                    step = when (k) { Kind.LIVE -> "chaînes"; Kind.MOVIE -> "films"; Kind.SERIES -> "séries" }
                    current = weights[i]
                    val n = Repo.load(k).second.size
                    done += weights[i]
                    current = 0
                    percent = done.toDouble()
                    show()
                    val before = AppSettings.lastCount(k)
                    AppSettings.setLastCount(k, n)
                    val plus = if (before >= 0 && n > before) " (+${n - before})" else ""
                    parts += "$n $step$plus"
                }
                ticker.cancel()
                refreshState = "100 %  ·  À jour : " + parts.joinToString(" · ")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                refreshState = "Échec à ${percent.toInt()} % : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                ticker.cancel()
                refreshing = false
                refresh()
            }
        }
    }

    /** Liste des comptes : utiliser, supprimer, ou en ajouter un. */
    private fun accountsMenu(refresh: () -> Unit) {
        val accounts = AccountStore.all(this)
        val labels = accounts.map { a ->
            val name = if (a.isXtream) "${a.user}  —  ${a.server.removePrefix("http://").removePrefix("https://")}" else "Playlist M3U"
            name + if (AccountStore.isActive(this, a)) "   (actif)" else ""
        } + "+  Ajouter un compte"
        AlertDialog.Builder(this)
            .setTitle("Comptes")
            .setItems(labels.toTypedArray()) { _, which ->
                val a = accounts.getOrNull(which)
                if (a == null) {
                    startActivity(android.content.Intent(this, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_ADD, true))
                    return@setItems
                }
                val active = AccountStore.isActive(this, a)
                val opts = if (active) arrayOf("Supprimer ce compte") else arrayOf("Utiliser ce compte", "Supprimer ce compte")
                AlertDialog.Builder(this)
                    .setTitle(a.label)
                    .setItems(opts) { _, w ->
                        if (opts[w] == "Utiliser ce compte") {
                            toast("Compte « ${a.label} »")
                            switchAccount(a)
                        } else {
                            AlertDialog.Builder(this)
                                .setMessage("Supprimer le compte « ${a.label} » de cet appareil ?")
                                .setPositiveButton("Supprimer") { _, _ ->
                                    val next = AccountStore.remove(this, a)
                                    when {
                                        !active -> { toast("Compte supprimé"); refresh() }
                                        next != null -> { toast("Compte supprimé"); switchAccount(next) }
                                        else -> logout()
                                    }
                                }
                                .setNegativeButton(R.string.no, null)
                                .show()
                        }
                    }
                    .show()
            }
            .show()
    }

    private fun runSpeedTest(refresh: () -> Unit) {
        if (speedRunning) return
        speedRunning = true
        lastSpeed = "Test en cours…"
        refresh()
        lifecycleScope.launch {
            try {
                val mbps = AppSettings.speedTest { live ->
                    lastSpeed = "Test en cours… ${"%.1f".format(Locale.FRANCE, live)} Mb/s"
                    refresh()
                }
                lastSpeed = "${"%.1f".format(Locale.FRANCE, mbps)} Mb/s — ${AppSettings.speedVerdict(mbps)}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastSpeed = "Test impossible : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                speedRunning = false
                refresh()
            }
        }
    }
}
