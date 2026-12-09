package com.moniptv.app

/**
 * Photos de fond, libres de droits (licence Unsplash : utilisation gratuite, y compris dans une appli).
 * Elles sont téléchargées par l'appli puis gardées en cache sur l'appareil.
 * Crédits : voir LISEZMOI.md.
 */
object Photos {
    private fun unsplash(id: String, w: Int = 1920) =
        "https://images.unsplash.com/$id?w=$w&q=75&fm=jpg&fit=crop&auto=format"

    /** Voie lactée au-dessus d'un lac — Gantavya Bhatt */
    val MILKY_WAY = unsplash("photo-1783313207203-3d039ba6d2a5")
    /** Lac de montagne au lever du soleil — Anne Nicole */
    val MOUNTAIN_LAKE = unsplash("photo-1761845359334-9866fb7f23e1")
    /** Annapurna dans les nuages au coucher du soleil — mo jiaming */
    val ANNAPURNA = unsplash("photo-1685353257830-88af874c0a5f")
    /** Sommets dans la brume, Madère — Julien Riedel */
    val MADEIRA = unsplash("photo-1761995912979-c3646524391b")
    /** Tigre — Frida Lannerström */
    val TIGER = unsplash("photo-1500467525088-aafe28c0a95e")
    /** Panda géant dans un arbre — Travis Chen */
    val PANDA = unsplash("photo-1710985634171-63844794973f")
    /** La Terre vue depuis l'espace — NASA */
    val EARTH = unsplash("photo-1777277014872-3db2c03c2821")
    /** Vancouver et ses montagnes — Luke Lawreszuk */
    val CITY = unsplash("photo-1730661906876-18bfc6e95f2f")
    /** Désert d'Atacama — Marek Piwnicki */
    val DESERT = unsplash("photo-1769709331937-69ae1d7598c3")

    /** Fond animé : les photos défilent dans cet ordre. */
    val backgrounds = listOf(MILKY_WAY, MOUNTAIN_LAKE, TIGER, ANNAPURNA, EARTH, PANDA, MADEIRA, DESERT, CITY)

    /** Photos des tuiles de l'accueil (plus petites). */
    val tileLive = unsplash("photo-1730661906876-18bfc6e95f2f", 900)
    val tileMovies = unsplash("photo-1769709331937-69ae1d7598c3", 900)
    val tileSeries = unsplash("photo-1761995912979-c3646524391b", 900)
}
