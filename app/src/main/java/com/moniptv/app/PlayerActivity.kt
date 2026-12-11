package com.moniptv.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import android.view.KeyEvent
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.annotation.OptIn
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.MediaItem
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import android.graphics.Color
import java.util.Locale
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
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.common.ForwardingPlayer

/**
 * Lecteur plein écran.
 * En direct : flèches haut/bas (ou CH+/CH-) de la télécommande pour changer de chaîne.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INDEX = "index"
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var overlay: View
    private lateinit var overlayText: TextView
    private lateinit var overlayNum: TextView
    private lateinit var overlayStar: View
    private lateinit var overlayProg: TextView
    private lateinit var overlayBar: ProgressBar
    private lateinit var errorText: TextView
    private lateinit var stats: TextView
    private var bitrate = 0L

    private var index = 0
    /** Formats essayés l'un après l'autre si le flux ne démarre pas (URL, type forcé). */
    private var attempts: List<Pair<String, String?>> = emptyList()
    private var attempt = 0
    /** Reconnexions automatiques après une coupure (remis à zéro dès que l'image revient). */
    private var retries = 0
    private val maxRetries = 10
    /** L'image a déjà démarré pour ce programme (le 1er chargement d'un serveur IPTV peut être long). */
    private var started = false
    /** Position à reprendre après une coupure (films, séries). */
    private var resumeAt = 0L
    private val reconnect = Runnable { start() }
    /** Si l'image reste figée en chargement trop longtemps, on relance le flux. */
    /**
     * Chargement bloqué : si l'image n'a encore jamais démarré, on passe tout de suite à l'autre
     * format (HLS ↔ TS) au lieu de recharger le même ; sinon on reconnecte.
     */
    private val stallWatchdog: Runnable = Runnable {
        if (!started && attempt + 1 < attempts.size) {
            attempt++
            start()
            playerView.postDelayed(stallWatchdog, 10_000)
        } else if (!started) {
            // aucun format ne démarre : on passe tout de suite au lecteur VLC
            switchToVlc("le flux ne démarre pas")
        } else {
            recover("chargement bloqué")
        }
    }

    /** Le lecteur VLC a déjà été proposé pour ce programme (on ne boucle pas). */
    private var switchedToVlc = false

    /**
     * Problème détecté (format, son ou image non pris en charge, flux qui ne démarre pas) :
     * on rouvre le même programme dans le lecteur VLC, à la même position.
     */
    private fun switchToVlc(reason: String) {
        if (switchedToVlc || isFinishing) return
        switchedToVlc = true
        val e = Repo.playlist.getOrNull(index)
        val live = e?.kind == Kind.LIVE
        val pos = if (live) 0L else (player?.currentPosition?.takeIf { it > 0 } ?: resumeAt)
        playerView.removeCallbacks(stallWatchdog)
        playerView.removeCallbacks(reconnect)
        player?.stop()
        Toast.makeText(this, "Lecture difficile ($reason) : passage au lecteur VLC", Toast.LENGTH_SHORT).show()
        startActivity(
            Intent(this, VlcPlayerActivity::class.java)
                .putExtra(VlcPlayerActivity.EXTRA_INDEX, index)
                .putExtra(VlcPlayerActivity.EXTRA_POS, pos)
        )
        finish()
    }

    /** Erreurs de décodage ou de format : ExoPlayer ne saura pas faire, VLC oui. */
    private val vlcErrors = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
    )

    private val hideOverlay = Runnable { overlay.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Favorites.init(this)
        AppSettings.init(this)
        if (Repo.playlist.isEmpty()) {
            finish()
            return
        }
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.playerView)
        overlay = findViewById(R.id.overlay)
        overlayText = findViewById(R.id.overlayText)
        overlayNum = findViewById(R.id.overlayNum)
        overlayStar = findViewById(R.id.overlayStar)
        overlayProg = findViewById(R.id.overlayProg)
        overlayBar = findViewById(R.id.overlayBar)
        errorText = findViewById(R.id.errorText)
        stats = findViewById(R.id.stats)
        hideSystemBars()

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Net.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val dataSource = DefaultDataSource.Factory(this, http)

        // Mémoire tampon plus grande : absorbe les petites coupures du serveur ou du Wi-Fi
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,  // garder au moins 15 s d'avance
                40_000,  // jusqu'à 40 s d'avance
                1_500,   // démarrer dès 1,5 s chargée
                2_000,   // après une coupure, repartir dès 2 s chargées
            )
            .setTargetBufferBytes(64 * 1024 * 1024)  // plafond 64 Mo (raisonnable sur Fire Stick)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        // Décodage matériel, avec repli automatique sur un autre décodeur s'il échoue
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)

        player = ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(StreamFormats.mediaSourceFactory(this, dataSource))
            .build()
            .also { p ->
                playerView.player = withSeekStep(p)
                p.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = onError(error)
                    // son ou image dans un format que l'appareil ne sait pas lire (AC3, DTS, HEVC 10 bits…)
                    override fun onTracksChanged(tracks: Tracks) {
                        fun unreadable(type: Int): Boolean {
                            val groups = tracks.groups.filter { it.type == type }
                            return groups.isNotEmpty() && groups.none { g -> (0 until g.length).any { g.isTrackSupported(it) } }
                        }
                        when {
                            unreadable(C.TRACK_TYPE_AUDIO) -> switchToVlc("son non pris en charge")
                            unreadable(C.TRACK_TYPE_VIDEO) -> switchToVlc("image non prise en charge")
                        }
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        when (state) {
                            Player.STATE_READY -> {
                                errorText.visibility = View.GONE
                                retries = 0
                                started = true
                                playerView.removeCallbacks(stallWatchdog)
                            }
                            Player.STATE_BUFFERING -> {
                                playerView.removeCallbacks(stallWatchdog)
                                // 1er démarrage : on laisse le temps au serveur ; coupure en cours de lecture : 10 s
                                playerView.postDelayed(stallWatchdog, if (started) 10_000 else 12_000)
                            }
                            Player.STATE_ENDED -> {
                                // Un direct ne « finit » jamais : le serveur a coupé, on reconnecte
                                if (Repo.playlist.getOrNull(index)?.kind == Kind.LIVE) recover("flux interrompu")
                            }
                            else -> Unit
                        }
                    }
                })
            }
        playerView.keepScreenOn = true
        // pas du curseur de la barre de progression (flèches gauche / droite quand elle est sélectionnée)
        playerView.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.setKeyTimeIncrement(stepMs)
        // Heure (en haut à gauche) et débit (en haut à droite) : affichés avec la barre de lecture
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
            showTopInfo(vis == View.VISIBLE)
        })
        applySettings()
        // La roue crantée de la barre de lecture ouvre notre menu (langue audio, sous-titres, qualité)
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_settings)?.setOnClickListener { openPlayerMenu() }
        // Bouton Pause / Lecture à l'écran : on gère nous-mêmes pour qu'il réponde à coup sûr
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_play_pause)?.setOnClickListener {
            togglePlayPause()
            playerView.showController()
        }

        // Retour : 1er appui = masque la barre de lecture, appui suivant = quitte le lecteur
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (playerView.isControllerFullyVisible) playerView.hideController() else finish()
            }
        })

        index = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, Repo.playlist.size - 1)
        play(index)
    }

    /** Langues audio / sous-titres, taille des sous-titres, qualité maximale, affichage du débit. */
    private fun applySettings() {
        val p = player ?: return
        val b = p.trackSelectionParameters.buildUpon()
        if (AppSettings.audioLang.isNotEmpty()) b.setPreferredAudioLanguage(AppSettings.audioLang)
        when (val subs = AppSettings.subsLang) {
            "off" -> b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            else -> {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                b.setSelectUndeterminedTextLanguage(true)
                if (subs.isNotEmpty()) b.setPreferredTextLanguage(subs)
                else b.setPreferredTextLanguage(Locale.getDefault().language)
            }
        }
        when (AppSettings.maxQuality) {
            1080 -> b.setMaxVideoSize(1920, 1080)
            720 -> b.setMaxVideoSize(1280, 720)
            480 -> b.setMaxVideoSize(854, 480)
            else -> b.clearVideoSizeConstraints()
        }
        p.trackSelectionParameters = b.build()

        // Sous-titres lisibles : blanc avec ombre, taille réglable
        playerView.subtitleView?.apply {
            setStyle(CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, Color.BLACK, null))
            setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * AppSettings.subsScale[AppSettings.subsSize.coerceIn(0, 3)])
        }

        if (AppSettings.showStats) {
            p.addAnalyticsListener(object : AnalyticsListener {
                override fun onBandwidthEstimate(
                    eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long,
                ) {
                    bitrate = bitrateEstimate
                    updateStats()
                }
                override fun onVideoSizeChanged(eventTime: AnalyticsListener.EventTime, videoSize: VideoSize) = updateStats()
            })
            updateStats()
        }
    }

    // ------------------------------------------------------------------ roue crantée

    /** Menu de lecture : bouton Menu de la télécommande, ou roue crantée de la barre de lecture. */
    /** Pause si la vidéo tourne, sinon reprise (relance aussi un flux arrêté ou terminé). */
    private fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying || (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING)) p.pause() else resumePlayback()
    }

    private fun resumePlayback() {
        val p = player ?: return
        when (p.playbackState) {
            Player.STATE_IDLE -> p.prepare()
            Player.STATE_ENDED -> p.seekToDefaultPosition()
            else -> Unit
        }
        p.play()
    }

    /** Pas du curseur de la barre de progression (flèches gauche / droite). */
    private val stepMs = 10_000L

    /**
     * Saut qui grandit : 1er appui 10 s, 2e appui rapproché 20 s, 3e appui 30 s (puis 30 s à chaque appui).
     * On revient à 10 s après 2 s sans appuyer, ou si on change de sens.
     */
    private val seekSteps = longArrayOf(10_000L, 20_000L, 30_000L)
    private var seekStreak = 0
    private var seekDir = 0
    private var lastSeekAt = 0L

    private fun nextJump(dir: Int): Long {
        val now = android.os.SystemClock.uptimeMillis()
        seekStreak = if (dir == seekDir && now - lastSeekAt < 2_000L) (seekStreak + 1).coerceAtMost(seekSteps.size - 1) else 0
        seekDir = dir
        lastSeekAt = now
        return seekSteps[seekStreak]
    }

    /** Montant affiché sur les boutons : celui du prochain appui. */
    private fun upcomingJump(dir: Int): Long {
        val fresh = android.os.SystemClock.uptimeMillis() - lastSeekAt < 2_000L && dir == seekDir
        return if (fresh) seekSteps[(seekStreak + 1).coerceAtMost(seekSteps.size - 1)] else seekSteps[0]
    }

    /** Saut des boutons ⏮ / ⏭ : 5 minutes. */
    private val bigJumpMs = 5 * 60_000L

    /**
     * Le lecteur vu par la barre de lecture : avance / retour qui grandissent (10, 20, 30 s),
     * et boutons ⏮ / ⏭ qui reculent / avancent de 5 minutes (films, séries, replay).
     */
    private fun withSeekStep(p: ExoPlayer): Player = object : ForwardingPlayer(p) {
        private fun canBigJump() = isCurrentMediaItemSeekable && !isCurrentMediaItemLive

        override fun getAvailableCommands(): Player.Commands {
            val c = super.getAvailableCommands()
            if (!canBigJump()) return c
            return c.buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            if ((command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS) && canBigJump()) true
            else super.isCommandAvailable(command)

        override fun seekToNext() {
            if (!canBigJump()) return super.seekToNext()
            val d = duration
            val t = currentPosition + bigJumpMs
            seekTo(if (d != C.TIME_UNSET && d > 0) t.coerceAtMost((d - 1000L).coerceAtLeast(0L)) else t)
        }

        override fun seekToPrevious() {
            if (!canBigJump()) return super.seekToPrevious()
            seekTo((currentPosition - bigJumpMs).coerceAtLeast(0L))
        }

        override fun getSeekBackIncrement(): Long = upcomingJump(-1)
        override fun getSeekForwardIncrement(): Long = upcomingJump(1)
        override fun seekBack() = seekTo((currentPosition - nextJump(-1)).coerceAtLeast(0L))
        override fun seekForward() {
            val d = duration
            val t = currentPosition + nextJump(1)
            seekTo(if (d != C.TIME_UNSET && d > 0) t.coerceAtMost((d - 1000L).coerceAtLeast(0L)) else t)
        }
    }

    private fun openPlayerMenu() {
        val e = Repo.playlist.getOrNull(index)
        val canFav = e != null && !e.id.startsWith("replay-")
        val favLabel = if (e != null && Favorites.isFav(e)) "Retirer des favoris" else "Ajouter aux favoris"
        val items = mutableListOf("Langue audio", "Sous-titres", "Taille des sous-titres", "Qualité vidéo")
        if (canFav) items += favLabel
        AlertDialog.Builder(this)
            .setTitle("Options de lecture")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> chooseTrack(C.TRACK_TYPE_AUDIO)
                    1 -> chooseTrack(C.TRACK_TYPE_TEXT)
                    2 -> chooseSubsSize()
                    3 -> chooseTrack(C.TRACK_TYPE_VIDEO)
                    4 -> if (e != null) {
                        val now = Favorites.toggle(this, e)
                        toast(getString(if (now) R.string.fav_added else R.string.fav_removed))
                        showOverlay()
                    }
                }
            }
            .show()
    }

    private class TrackOption(val label: String, val group: Tracks.Group?, val index: Int, val language: String?)

    /** Liste les pistes réellement présentes dans la vidéo et applique celle choisie. */
    private fun chooseTrack(type: Int) {
        val p = player ?: return
        val options = mutableListOf<TrackOption>()
        if (type == C.TRACK_TYPE_TEXT) options += TrackOption("Désactivés", null, -1, null)
        if (type == C.TRACK_TYPE_VIDEO) options += TrackOption("Automatique", null, -1, null)
        var checked = 0
        for (g in p.currentTracks.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                if (g.isTrackSelected(i)) checked = options.size
                options += TrackOption(trackLabel(f, type, options.size), g, i, f.language)
            }
        }
        val title = when (type) {
            C.TRACK_TYPE_AUDIO -> "Langue audio"
            C.TRACK_TYPE_TEXT -> "Sous-titres"
            else -> "Qualité vidéo"
        }
        val realTracks = options.count { it.group != null }
        if (realTracks == 0 || (realTracks == 1 && type != C.TRACK_TYPE_TEXT)) {
            val msg = when (type) {
                C.TRACK_TYPE_AUDIO -> if (realTracks == 1) "Cette vidéo n'a qu'une seule langue audio : ${options.first { it.group != null }.label}"
                                      else "Aucune piste audio détectée"
                C.TRACK_TYPE_TEXT -> "Cette vidéo ne contient pas de sous-titres"
                else -> "Cette vidéo n'existe qu'en une seule qualité"
            }
            AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton(R.string.ok, null).show()
            return
        }
        if (type == C.TRACK_TYPE_TEXT && p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) checked = 0
        if (type == C.TRACK_TYPE_VIDEO && p.trackSelectionParameters.overrides.values.none { it.type == C.TRACK_TYPE_VIDEO }) checked = 0

        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(options.map { it.label }.toTypedArray(), checked) { d, which ->
                applyTrack(type, options[which])
                d.dismiss()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun applyTrack(type: Int, o: TrackOption) {
        val p = player ?: return
        val b = p.trackSelectionParameters.buildUpon()
        val g = o.group
        if (g == null) {
            if (type == C.TRACK_TYPE_TEXT) {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                AppSettings.subsLang = "off"
            }
            if (type == C.TRACK_TYPE_VIDEO) b.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            b.setTrackTypeDisabled(type, false)
            b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, o.index))
            // On retient la langue choisie pour les prochaines vidéos
            val lang = o.language
            if (!lang.isNullOrBlank() && lang != "und") {
                if (type == C.TRACK_TYPE_AUDIO) { b.setPreferredAudioLanguage(lang); AppSettings.audioLang = lang }
                if (type == C.TRACK_TYPE_TEXT) { b.setPreferredTextLanguage(lang); AppSettings.subsLang = lang }
            }
        }
        p.trackSelectionParameters = b.build()
        toast(when (type) {
            C.TRACK_TYPE_AUDIO -> "Audio : ${o.label}"
            C.TRACK_TYPE_TEXT -> "Sous-titres : ${o.label}"
            else -> "Qualité : ${o.label}"
        })
    }

    private fun chooseSubsSize() {
        AlertDialog.Builder(this)
            .setTitle("Taille des sous-titres")
            .setSingleChoiceItems(AppSettings.subsSizes.toTypedArray(), AppSettings.subsSize.coerceIn(0, 3)) { d, which ->
                AppSettings.subsSize = which
                playerView.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * AppSettings.subsScale[which])
                d.dismiss()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    /** « Français · 5.1 », « Anglais (forcés) », « 1080p · 6,2 Mb/s »… */
    private fun trackLabel(f: Format, type: Int, n: Int): String {
        if (type == C.TRACK_TYPE_VIDEO) {
            val h = if (f.height > 0) "${f.height}p" else "Piste ${n}"
            return if (f.bitrate > 0) "$h · ${String.format(Locale.FRANCE, "%.1f", f.bitrate / 1e6)} Mb/s" else h
        }
        val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }
            ?.let { Locale(it).getDisplayLanguage(Locale.FRANCE).replaceFirstChar { c -> c.titlecase(Locale.FRANCE) } }
        val parts = mutableListOf(f.label?.takeIf { it.isNotBlank() } ?: lang ?: "Piste $n")
        if (f.label != null && lang != null && !f.label!!.contains(lang, true)) parts += lang
        if (type == C.TRACK_TYPE_AUDIO) {
            when (f.channelCount) {
                1 -> parts += "mono"
                2 -> parts += "stéréo"
                6 -> parts += "5.1"
                8 -> parts += "7.1"
            }
        }
        if (type == C.TRACK_TYPE_TEXT && (f.selectionFlags and C.SELECTION_FLAG_FORCED) != 0) parts += "forcés"
        return parts.joinToString(" · ")
    }

    private val clockTick = object : Runnable {
        override fun run() {
            findViewById<TextView>(R.id.playerClock).text =
                java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(java.util.Date())
            playerView.postDelayed(this, 10_000)
        }
    }

    /** « Reste 1:06:48 · Fin à 01:05 » (films, séries, replay), mis à jour chaque seconde. */
    private val timeLeftTick = object : Runnable {
        override fun run() {
            val v = findViewById<TextView>(R.id.timeLeft)
            val p = player
            val d = p?.duration ?: C.TIME_UNSET
            if (p == null || d == C.TIME_UNSET || d <= 0 || p.isCurrentMediaItemLive) {
                v.visibility = View.GONE
            } else {
                val left = (d - p.currentPosition).coerceAtLeast(0L)
                val end = java.text.SimpleDateFormat("HH:mm", Locale.FRANCE)
                    .format(java.util.Date(System.currentTimeMillis() + (left / p.playbackParameters.speed).toLong()))
                v.text = "Durée ${hms(d)}   ·   Reste ${hms(left)}   ·   Fin à $end"
                v.visibility = View.VISIBLE
            }
            playerView.postDelayed(this, 1000)
        }
    }

    private fun hms(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.FRANCE, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.FRANCE, "%d:%02d", s / 60, s % 60)
    }

    /** Affiche ou masque l'heure et le débit en même temps que la barre de lecture (selon les Réglages). */
    private fun showTopInfo(visible: Boolean) {
        playerView.removeCallbacks(timeLeftTick)
        if (visible) timeLeftTick.run() else findViewById<TextView>(R.id.timeLeft).visibility = View.GONE
        val clock = findViewById<TextView>(R.id.playerClock)
        playerView.removeCallbacks(clockTick)
        if (visible && AppSettings.showClock) {
            clockTick.run()
            clock.visibility = View.VISIBLE
        } else {
            clock.visibility = View.GONE
        }
        // le débit ne concerne que les chaînes en direct ; l'heure s'affiche partout (direct, films, séries)
        val e = Repo.playlist.getOrNull(index)
        val isLive = e != null && e.kind == Kind.LIVE && !e.id.startsWith("replay-")
        findViewById<View>(R.id.statsBox).visibility =
            if (visible && AppSettings.showStats && isLive) View.VISIBLE else View.GONE
    }

    private fun updateStats() {
        val p = player ?: return
        val h = p.videoSize.height
        val res = if (h > 0) "${h}p" else "…"
        val mbps = if (bitrate > 0) String.format(Locale.FRANCE, "%.1f Mb/s", bitrate / 1e6) else "mesure…"
        stats.text = "Débit $mbps  ·  $res"
        findViewById<SignalBars>(R.id.signalBars)?.setBitrate(bitrate)
    }

    private fun play(i: Int) {
        val list = Repo.playlist
        if (list.isEmpty()) return
        index = ((i % list.size) + list.size) % list.size
        val e = list[index]
        val url = e.url ?: return
        WatchHistory.record(this, e)

        val isLive = e.kind == Kind.LIVE && !e.id.startsWith("replay-")
        attempts = StreamFormats.attempts(url, isLive) + e.altUrls.map { it to null }  // replay : autre forme d'adresse
        attempt = 0
        retries = 0
        started = false
        resumeAt = 0L
        switchedToVlc = false
        playerView.removeCallbacks(reconnect)
        playerView.removeCallbacks(stallWatchdog)
        errorText.visibility = View.GONE
        showOverlay()
        showTopInfo(playerView.isControllerFullyVisible)
        start()
        playerView.postDelayed(stallWatchdog, 12_000)
    }

    private fun start() {
        val (u, mime) = attempts[attempt]
        val builder = MediaItem.Builder().setUri(u)
            // En direct (HLS) : rester ~10 s derrière le direct pour avoir de la marge
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(10_000).build())
        if (mime != null) builder.setMimeType(mime)
        player?.run {
            if (resumeAt > 0) setMediaItem(builder.build(), resumeAt) else setMediaItem(builder.build())
            prepare()
            playWhenReady = true
        }
    }

    private fun onError(error: PlaybackException) {
        val p = player ?: return
        // Le direct a pris du retard : on revient au « présent »
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        if (error.errorCode in vlcErrors) {
            switchToVlc("format non pris en charge")
            return
        }
        val neverWorked = retries == 0 && p.currentPosition <= 0
        if (neverWorked && attempt + 1 < attempts.size) {
            // le flux n'a jamais démarré : on essaie l'autre format
            attempt++
            start()
            return
        }
        // Refus du serveur (souvent : nombre de connexions de l'abonnement atteint) :
        // réessayer tout de suite ne sert à rien, on laisse au serveur le temps de libérer la connexion
        val http = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (http != null && http in setOf(401, 403, 405, 429, 456, 458, 509)) {
            recover("le serveur refuse la connexion (code $http) : connexion de l'abonnement encore occupée", slow = true)
            return
        }
        // aucun format n'a jamais démarré : VLC tout de suite plutôt que des reconnexions
        if (neverWorked) {
            switchToVlc("le flux ne démarre pas")
            return
        }
        recover(error.errorCodeName)
    }

    /** Coupure : on reconnecte tout seul et vite (1 s, 2 s puis toutes les 3 s). */
    private fun recover(reason: String, slow: Boolean = false) {
        val p = player ?: return
        playerView.removeCallbacks(stallWatchdog)
        playerView.removeCallbacks(reconnect)
        if (retries >= maxRetries && !switchedToVlc) {
            switchToVlc(reason)
            return
        }
        if (retries >= maxRetries) {
            errorText.text = "Lecture impossible\n($reason)\nOK pour réessayer"
            errorText.visibility = View.VISIBLE
            return
        }
        retries++
        val live = Repo.playlist.getOrNull(index)?.kind == Kind.LIVE
        if (!live && p.currentPosition > 0) resumeAt = p.currentPosition
        val delay = if (slow) 8_000L else (1000L * retries).coerceAtMost(3_000L)
        errorText.text = if (slow) "Le serveur est occupé (connexion de l'abonnement encore ouverte)\nNouvel essai dans ${delay / 1000} s… ($retries/$maxRetries)"
        else "Reconnexion… ($retries/$maxRetries)"
        errorText.visibility = View.VISIBLE
        playerView.postDelayed(reconnect, delay)
    }

    private fun showOverlay() {
        val e = Repo.playlist.getOrNull(index) ?: return
        overlayNum.text = when {
            e.id.startsWith("replay-") -> "REPLAY  ·  ${e.categoryId}"
            e.kind == Kind.LIVE -> "CHAÎNE ${index + 1}  ·  Menu : options"
            else -> "${e.kind.label.uppercase()}  ·  Menu : options"
        }
        overlayText.text = e.name
        overlayStar.visibility = if (Favorites.isFav(e)) View.VISIBLE else View.GONE
        showProgram(e)
        if (e.kind == Kind.LIVE && Epg.cached(e.id) == null && Epg.available) {
            lifecycleScope.launch {
                Epg.load(e.id)
                if (Repo.playlist.getOrNull(index)?.id == e.id) showProgram(e)
            }
        }
        overlay.visibility = View.VISIBLE
        overlay.removeCallbacks(hideOverlay)
        overlay.postDelayed(hideOverlay, 3500)
    }

    /** « En ce moment » sous le nom de la chaîne. */
    private fun showProgram(e: Entry) {
        val cur = if (e.kind == Kind.LIVE) Epg.current(Epg.cached(e.id)) else null
        if (cur == null) {
            overlayProg.visibility = View.GONE
            overlayBar.visibility = View.GONE
            return
        }
        overlayProg.text = "${Epg.range(cur)}  ·  ${cur.title}"
        overlayProg.visibility = View.VISIBLE
        overlayBar.progress = Epg.progress(cur)
        overlayBar.visibility = View.VISIBLE
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val live = Repo.playlist.getOrNull(index)?.kind == Kind.LIVE
        // Après un échec définitif, OK relance la lecture
        if (event.action == KeyEvent.ACTION_DOWN && errorText.visibility == View.VISIBLE && retries >= maxRetries &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)
        ) {
            retries = 0
            attempt = 0
            errorText.visibility = View.GONE
            start()
            return true
        }
        // Bouton Menu (3 traits) de la télécommande : ouvre directement le menu de lecture
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) openPlayerMenu()
            return true
        }
        // Touche Lecture / Pause de la télécommande (et touches Lecture, Pause séparées)
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_SPACE -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> resumePlayback()
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> player?.pause()
                        else -> togglePlayPause()
                    }
                    playerView.showController()
                }
                return true
            }
        }
        // Touches ⏭ / ⏮ (piste suivante / précédente) : 5 minutes en avant / en arrière
        if (event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val vp = playerView.player
                if (vp != null && vp.isCurrentMediaItemSeekable && !vp.isCurrentMediaItemLive) {
                    if (event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) vp.seekToNext() else vp.seekToPrevious()
                }
                playerView.showController()
            }
            return true
        }
        // Touches avance / retour rapide de la télécommande : saut de 10, 20 ou 30 s, et la barre s'affiche
        if (event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val vp = playerView.player
                if (vp != null && vp.isCurrentMediaItemSeekable) {
                    if (event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) vp.seekForward() else vp.seekBack()
                }
                playerView.showController()
            }
            return true
        }
        if (live && event.action == KeyEvent.ACTION_DOWN && !playerView.isControllerFullyVisible) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { play(index - 1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { play(index + 1); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onResume() {
        super.onResume()
        if (player != null) hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        player?.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        if (::playerView.isInitialized) {
            playerView.removeCallbacks(clockTick)
            playerView.removeCallbacks(timeLeftTick)
            playerView.removeCallbacks(reconnect)
            playerView.removeCallbacks(stallWatchdog)
        }
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        if (::overlay.isInitialized) overlay.removeCallbacks(hideOverlay)
        if (::playerView.isInitialized) {
            playerView.removeCallbacks(reconnect)
            playerView.removeCallbacks(stallWatchdog)
        }
        player?.release()
        player = null
        super.onDestroy()
    }
}
