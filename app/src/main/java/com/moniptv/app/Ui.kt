package com.moniptv.app

import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast

/** Léger zoom quand la télécommande se pose sur un élément. */
fun View.focusZoom(scale: Float = 1.05f) {
    setOnFocusChangeListener { v, hasFocus ->
        val s = if (hasFocus) scale else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(140).start()
        if (hasFocus) v.elevation = 8f else v.elevation = 0f
    }
}

fun Activity.toast(msg: String) = Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()

/** Couleur de la barre d'accent selon la rubrique. */
fun Kind?.accentRes(): Int = when (this) {
    Kind.LIVE -> R.drawable.accent_live
    Kind.MOVIE -> R.drawable.accent_movie
    else -> R.drawable.accent_series
}

/** Ouvre un élément : fiche pour un film ou une série, lecture directe pour une chaîne ou un épisode. */
fun Activity.openEntry(list: List<Entry>, entry: Entry) {
    // contenu adulte : code parental demandé (depuis les favoris, l'historique ou la recherche)
    if (Parental.isAdult(entry) && Parental.locked) {
        requireParentalPin { openEntry(list, entry) }
        return
    }
    val isEpisode = entry.url?.contains("/series/") == true && entry.kind != Kind.SERIES
    if (entry.kind == Kind.SERIES || (entry.kind == Kind.MOVIE && !isEpisode)) {
        Repo.detail = entry
        startActivity(Intent(this, DetailActivity::class.java))
        return
    }
    val playable = list.filter { it.url != null && it.kind == entry.kind }
        .filter { it == entry || !Parental.locked || !Parental.isAdult(it) }
    Repo.playlist = playable
    startActivity(
        Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_INDEX, playable.indexOf(entry).coerceAtLeast(0))
    )
}

/** Retourne à l'écran de connexion en effaçant le compte et les favoris. */
fun Activity.logout() {
    AccountStore.clear(this)
    Favorites.clear(this)
    WatchHistory.clear(this)
    Repo.clear()
    startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    finish()
}

/** Passe sur un autre compte enregistré : listes, guide et accès adultes repartent de zéro. */
fun Activity.switchAccount(a: Account) {
    AccountStore.setActive(this, a)
    Repo.clear()
    Repo.account = a
    Parental.unlocked = false
    startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    finish()
}

/** Recharge le compte enregistré si Android a fermé l'appli. Renvoie false s'il n'y en a pas. */
fun Activity.ensureAccount(): Boolean {
    Favorites.init(this)
    AppSettings.init(this)
    WatchHistory.init(this)
    Parental.init(this)
    Net.init(this)
    if (Repo.account != null) return true
    val saved = AccountStore.load(this)
    if (saved == null) {
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
        return false
    }
    Repo.account = saved
    return true
}

/** Ajoute le fond animé (tableaux en mouvement) derrière l'écran. */
fun Activity.installLivingBackground() {
    val content = findViewById<ViewGroup>(android.R.id.content)
    if (content.getChildAt(0) is LivingBackground) return
    content.addView(
        LivingBackground(this), 0,
        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
}

/** Fenêtre pour modifier le pseudo affiché en haut de l'accueil. */
fun Activity.editPseudo(onDone: () -> Unit) {
    AppSettings.init(this)
    val input = android.widget.EditText(this).apply {
        setText(AppSettings.displayName.ifBlank { Repo.account?.label.orEmpty() })
        setSelection(text.length)
        hint = getString(R.string.pseudo_hint)
        isSingleLine = true
        setTextColor(androidx.core.content.ContextCompat.getColor(this@editPseudo, R.color.text))
    }
    val pad = (20 * resources.displayMetrics.density).toInt()
    val box = android.widget.FrameLayout(this).apply {
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    androidx.appcompat.app.AlertDialog.Builder(this)
        .setTitle(R.string.edit_pseudo)
        .setView(box)
        .setPositiveButton(R.string.ok) { _, _ ->
            AppSettings.displayName = input.text.toString()
            onDone()
        }
        .setNegativeButton(R.string.no, null)
        .show()
}
