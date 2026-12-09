package com.moniptv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Garde en mémoire le compte et les listes déjà téléchargées pendant que l'appli est ouverte. */
object Repo {
    var account: Account? = null

    private val categories = HashMap<Kind, List<Category>>()
    private val entries = HashMap<Kind, List<Entry>>()

    /** Liste en cours de lecture (pour zapper d'une chaîne à l'autre). */
    var playlist: List<Entry> = emptyList()

    /** Chaîne dont on affiche le replay. */
    var replayChannel: Entry? = null

    /** Film ou série affiché dans la fiche détaillée. */
    var detail: Entry? = null

    fun setM3u(all: List<Entry>) {
        for (k in Kind.values()) {
            val list = all.filter { it.kind == k }
            entries[k] = list
            categories[k] = list.map { it.categoryId }.distinct().map { Category(it, it) }
        }
    }

    suspend fun load(kind: Kind): Pair<List<Category>, List<Entry>> {
        val acc = account ?: throw IOException("aucun compte configuré")
        if (!entries.containsKey(kind)) {
            if (acc.isXtream) {
                val api = XtreamApi(acc)
                val cats = api.categories(kind)
                val list = api.entries(kind)
                categories[kind] = cats
                entries[kind] = list
            } else {
                val text = Net.get(Net.normalizeUrl(acc.m3uUrl, trimSlash = false))
                setM3u(withContext(Dispatchers.Default) { M3uParser.parse(text) })
            }
        }
        return categories[kind].orEmpty() to entries[kind].orEmpty()
    }

    /** Oublie les listes (pour les recharger depuis le serveur). */
    fun invalidate() {
        categories.clear()
        entries.clear()
    }

    fun clear() {
        invalidate()
        playlist = emptyList()
        detail = null
        account = null
        Epg.clear()
    }
}
