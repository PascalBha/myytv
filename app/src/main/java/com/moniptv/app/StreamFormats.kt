package com.moniptv.app

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory

/**
 * Formats d'un flux et ordre des essais.
 *
 * Chaînes en direct Xtream (« …/id.ts ») : on essaie d'abord la version HLS (« …/id.m3u8 »),
 * qui démarre plus vite et plus sûrement avec le lecteur Android, puis le flux TS brut
 * (réglable dans Réglages › Format des chaînes en direct).
 */
@OptIn(UnstableApi::class)
object StreamFormats {

    fun attempts(url: String, live: Boolean): List<Pair<String, String?>> {
        val hlsFirst = !live || AppSettings.liveFormat == 0
        return buildList {
            when {
                url.endsWith(".ts") -> {
                    val hls = url.removeSuffix(".ts") + ".m3u8" to MimeTypes.APPLICATION_M3U8
                    val ts = url to null
                    if (live && hlsFirst) { add(hls); add(ts) } else { add(ts); add(hls) }
                }
                url.endsWith(".m3u8") -> {
                    add(url to MimeTypes.APPLICATION_M3U8)
                    add(url.removeSuffix(".m3u8") + ".ts" to null)
                }
                else -> {
                    add(url to null)
                    add(url to MimeTypes.APPLICATION_M3U8)   // lien sans extension : peut-être du HLS
                }
            }
        }
    }

    /**
     * Lecture des flux TS des fournisseurs IPTV : accepte les images clés mal signalées
     * (sinon écran noir avec chargement sans fin sur certaines chaînes).
     */
    fun mediaSourceFactory(context: Context, dataSource: DataSource.Factory): DefaultMediaSourceFactory {
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
            )
            .setConstantBitrateSeekingEnabled(true)
        return DefaultMediaSourceFactory(dataSource, extractors)
    }
}
