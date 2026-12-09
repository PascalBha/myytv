package com.moniptv.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import java.security.MessageDigest

/**
 * Contrôle parental : un code à 4 chiffres protège les catégories adultes (Direct, Films, Séries).
 * Une fois le bon code saisi, les catégories adultes restent ouvertes jusqu'au retour à l'accueil.
 */
object Parental {
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("parental", Context.MODE_PRIVATE)
    }

    /** Identifiants des catégories adultes trouvées dans les listes du serveur. */
    val adultCategoryIds = HashSet<String>()

    /** Déverrouillé pour cette visite (reverrouillé au retour à l'accueil). */
    var unlocked = false

    private val adultWords = Regex(
        "adult|adulte|xxx|porn|\\+ ?18|18 ?\\+|for adults|erotic|érotique|erotique|playboy|brazzers|hustler|dorcel|redlight",
        RegexOption.IGNORE_CASE,
    )

    /** Le nom d'une catégorie désigne-t-il du contenu adulte ? */
    fun isAdultName(name: String?) = !name.isNullOrBlank() && adultWords.containsMatchIn(name)

    fun isAdult(e: Entry) = e.categoryId in adultCategoryIds || isAdultName(e.categoryId)

    val hasPin: Boolean get() = !prefs?.getString("code", null).isNullOrEmpty()

    /**
     * Les catégories adultes sont-elles verrouillées en ce moment ?
     * Toujours, tant que le code n'a pas été saisi (ou créé, la toute première fois).
     */
    val locked: Boolean get() = enabled && !unlocked

    /** Protection des contenus adultes activée (sinon : accès libre, aucun code demandé). */
    var enabled: Boolean
        get() = prefs?.getBoolean("actif", true) ?: true
        set(v) { prefs?.edit()?.putBoolean("actif", v)?.apply(); unlocked = false }

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("mytv-parental:$pin".toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun check(pin: String) = hasPin && prefs?.getString("code", null) == hash(pin)

    fun setPin(pin: String?) {
        prefs?.edit()?.apply {
            if (pin == null) remove("code") else putString("code", hash(pin))
        }?.apply()
        unlocked = false
    }
}

/** Fenêtre de saisie d'un code à 4 chiffres (clavier numérique, chiffres masqués). */
fun Activity.askPin(title: String, message: String? = null, onPin: (String) -> Unit) {
    val field = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(InputFilter.LengthFilter(4))
        gravity = Gravity.CENTER
        textSize = 28f
        letterSpacing = 0.5f
        hint = "••••"
    }
    val box = FrameLayout(this).apply {
        val pad = (24 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, 0)
        addView(field)
    }
    val dialog = AlertDialog.Builder(this)
        .setTitle(title)
        .apply { if (message != null) setMessage(message) }
        .setView(box)
        .setPositiveButton(R.string.ok) { _, _ ->
            val pin = field.text.toString()
            if (pin.length == 4 && pin.all { it.isDigit() }) onPin(pin)
            else toast("Le code doit faire 4 chiffres")
        }
        .setNegativeButton(R.string.no, null)
        .create()
    dialog.setOnShowListener {
        field.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }
    dialog.show()
}

/** Exécute [action] tout de suite, ou après le bon code parental si les catégories adultes sont verrouillées. */
fun Activity.requireParentalPin(action: () -> Unit) {
    if (!Parental.locked) { action(); return }
    if (!Parental.hasPin) {
        // Première fois : on crée le code, puis on ouvre directement
        createParentalPin(
            title = "Créez votre code parental",
            message = "Première ouverture d'une catégorie adulte : choisissez un code à 4 chiffres. Il sera demandé les fois suivantes.",
        ) {
            Parental.unlocked = true
            action()
        }
        return
    }
    askPin("Code parental", "Contenu adulte : entrez votre code à 4 chiffres") { pin ->
        if (Parental.check(pin)) {
            Parental.unlocked = true
            action()
        } else {
            toast("Code incorrect")
        }
    }
}

/** Création du code : saisie puis confirmation. */
fun Activity.createParentalPin(
    title: String = "Nouveau code parental",
    message: String = "Choisissez un code à 4 chiffres",
    onDone: () -> Unit,
) {
    askPin(title, message) { first ->
        askPin("Confirmez le code", "Entrez le même code une seconde fois") { second ->
            if (first == second) {
                Parental.setPin(first)
                toast("Code parental enregistré")
                onDone()
            } else {
                toast("Les deux codes ne sont pas identiques, recommencez")
            }
        }
    }
}

/** Modification : ancien code d'abord, puis nouveau code avec confirmation. */
fun Activity.changeParentalPin(onDone: () -> Unit) {
    askPin("Modifier le code", "Entrez d'abord l'ancien code") { old ->
        if (Parental.check(old)) createParentalPin(onDone = onDone) else toast("Ancien code incorrect")
    }
}

/** Suppression : demande l'ancien code. */
fun Activity.removeParentalPin(onDone: () -> Unit) {
    askPin("Supprimer le code", "Entrez le code actuel pour le supprimer") { old ->
        if (Parental.check(old)) {
            Parental.setPin(null)
            toast("Code supprimé : un nouveau code sera demandé à la prochaine ouverture")
            onDone()
        } else {
            toast("Code incorrect")
        }
    }
}
