package com.moniptv.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

/**
 * Aperçu vidéo de la chaîne sélectionnée dans le guide Direct.
 *
 * - Démarrage quasi immédiat (0,25 s après l'arrêt du curseur, juste assez pour ne pas
 *   ouvrir une connexion à chaque chaîne quand on fait défiler vite).
 * - Le même lecteur est réutilisé d'une chaîne à l'autre : pas de réinitialisation du décodeur.
 * - Le lecteur est complètement libéré avant d'ouvrir le plein écran ou de quitter l'écran :
 *   beaucoup d'abonnements n'autorisent qu'une seule connexion à la fois.
 */
@OptIn(UnstableApi::class)
class LivePreview(
    private val context: Context,
    private val view: PlayerView,
    /** Logo affiché tant que l'image n'est pas arrivée (ou si la chaîne ne répond pas). */
    private val cover: View,
    private val spinner: View,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var current: Entry? = null
    private var attempts: List<Pair<String, String?>> = emptyList()
    private var attempt = 0
    private var pending: Runnable? = null

    /** Le curseur est sur cette chaîne : lance l'aperçu après un court délai. */
    fun focus(e: Entry) {
        if (current?.id == e.id && player?.isPlaying == true) return
        pending?.let { handler.removeCallbacks(it) }
        // coupe tout de suite le flux précédent (une seule connexion à la fois), sans détruire le lecteur
        player?.stop()
        current = e
        showCover()
        val r = Runnable { if (current?.id == e.id) startPreview(e) }
        pending = r
        handler.postDelayed(r, 250)
    }

    /** Un flux d'aperçu est ouvert (ou sur le point de l'être). */
    val isActive: Boolean get() = player != null || pending != null

    /** Relance l'aperçu de la dernière chaîne (retour du plein écran). */
    fun resume() {
        val e = current ?: return
        current = null
        focus(e)
    }

    /** Libère tout de suite la connexion (avant le plein écran, en quittant l'écran). */
    fun stop() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        stopPlayer()
        showCover()
    }

    private fun showCover() {
        cover.visibility = View.VISIBLE
        spinner.visibility = View.GONE
    }

    private fun startPreview(e: Entry) {
        val url = e.url ?: return
        attempts = buildList {
            add(url to null)
            when {
                url.endsWith(".ts") -> add(url.removeSuffix(".ts") + ".m3u8" to MimeTypes.APPLICATION_M3U8)
                url.endsWith(".m3u8") -> add(url.removeSuffix(".m3u8") + ".ts" to null)
                else -> add(url to MimeTypes.APPLICATION_M3U8)
            }
        }
        attempt = 0
        spinner.visibility = View.VISIBLE
        player?.let { load(it); return }

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Net.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
        // Petit tampon : l'aperçu démarre vite et consomme peu de mémoire
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3_000, 10_000, 500, 1_000)  // l'image démarre dès 0,5 s reçue
            .build()
        val p = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
        // Aperçu en basse définition : moins de débit, démarrage plus rapide
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(1280, 720)
            .build()
        p.volume = AppSettings.previewVolume
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                cover.visibility = View.GONE
                spinner.visibility = View.GONE
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) spinner.visibility = View.GONE
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    p.seekToDefaultPosition(); p.prepare(); return
                }
                if (attempt + 1 < attempts.size) {
                    attempt++; load(p)
                } else {
                    // La chaîne ne répond pas : on laisse simplement le logo
                    p.stop(); showCover()
                }
            }
        })
        view.player = p
        player = p
        load(p)
    }

    private fun load(p: ExoPlayer) {
        val (u, mime) = attempts[attempt]
        val b = MediaItem.Builder().setUri(u)
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(5_000).build())
        if (mime != null) b.setMimeType(mime)
        p.volume = AppSettings.previewVolume
        p.setMediaItem(b.build())
        p.prepare()
        p.playWhenReady = true
    }

    private fun stopPlayer() {
        player?.let {
            view.player = null
            it.stop()
            it.release()
        }
        player = null
    }
}
