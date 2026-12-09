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
            focusZoom(1.1f)
            setOnClickListener { finish() }
        }
        build()
        list.getChildAt(1)?.requestFocus()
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
        row("Afficher le débit pendant la lecture", "Débit de la connexion et résolution, en haut à droite",
            value = { if (AppSettings.showStats) "Oui" else "Non" }) { refresh ->
            AppSettings.showStats = !AppSettings.showStats; refresh()
        }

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
        row("Se déconnecter", "Supprime le compte et les favoris de cet appareil", value = { "" }) { _ ->
            AlertDialog.Builder(this)
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.yes) { _, _ -> logout() }
                .setNegativeButton(R.string.no, null)
                .show()
        }
    }

    // ------------------------------------------------------------------ construction des lignes

    private fun header(text: String) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_setting_header, list, false) as TextView
        v.text = text
        list.addView(v)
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
