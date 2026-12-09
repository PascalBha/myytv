package com.moniptv.app

/** Lit une playlist M3U / M3U8 « étendue » (#EXTINF avec tvg-logo, group-title…). */
object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    fun parse(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var name: String? = null
        var logo: String? = null
        var group = ""
        var n = 0

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attrRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    logo = attrs["tvg-logo"]?.ifBlank { null }
                    group = attrs["group-title"].orEmpty()
                    name = displayName(line)?.ifBlank { null } ?: attrs["tvg-name"]
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> group = line.substringAfter(":").trim()
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val kind = when {
                        line.contains("/movie/") -> Kind.MOVIE
                        line.contains("/series/") -> Kind.SERIES
                        else -> Kind.LIVE
                    }
                    out += Entry(
                        id = "m3u-${n++}",
                        name = name ?: line.substringAfterLast('/'),
                        logo = logo,
                        categoryId = group.ifBlank { "Sans catégorie" },
                        kind = kind,
                        url = line,
                    )
                    name = null; logo = null; group = ""
                }
            }
        }
        return out
    }

    /** Le nom est après la première virgule située hors des guillemets. */
    private fun displayName(line: String): String? {
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return line.substring(i + 1).trim()
        }
        return null
    }
}
