package com.moniptv.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * Lecteur de secours avec le moteur VLC (libVLC), qui lit tous les formats (MKV, AC3, DTS, HEVC…).
 * Le lecteur habituel (ExoPlayer) l'ouvre tout seul quand il détecte un problème.
 * Flèches gauche / droite : 10 s (films, séries) · haut / bas : chaîne précédente / suivante (direct) ·
 * OK : pause · Retour : quitter.
 */
class VlcPlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INDEX = "index"
        const val EXTRA_POS = "pos"
    }

    private var libVlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private lateinit var video: VLCVideoLayout
    private lateinit var info: LinearLayout
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var time: TextView
    private lateinit var bar: ProgressBar
    private lateinit var message: TextView
    private var index = 0
    private var length = 0L

    private val hideInfo = Runnable { if (player?.isPlaying == true) info.visibility = View.GONE }
    private val tick = object : Runnable {
        override fun run() {
            updateTime()
            video.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettings.init(this)
        if (Repo.playlist.isEmpty()) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // écran construit dans le code : vidéo plein écran + bandeau d'informations en bas
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        video = VLCVideoLayout(this)
        root.addView(video, FrameLayout.LayoutParams(-1, -1))

        info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(18), dp(40), dp(24))
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x00000000))
        }
        val badge = TextView(this).apply {
            text = "LECTEUR VLC"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = 0.08f
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply { setColor(0xFFE8650A.toInt()); cornerRadius = dp(5).toFloat() }
        }
        info.addView(badge, LinearLayout.LayoutParams(-2, -2))
        title = TextView(this).apply { setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f); setPadding(0, dp(8), 0, 0) }
        sub = TextView(this).apply { setTextColor(0xFFC9CCD2.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        time = TextView(this).apply { setTextColor(0xFFE5E6E8.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) }
        info.addView(title); info.addView(sub)
        info.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(12) })
        info.addView(time, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        root.addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        message = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(16), dp(24), dp(16))
            background = GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = dp(14).toFloat() }
            visibility = View.GONE
        }
        root.addView(message, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setContentView(root)
        hideSystemBars()

        val vlc = LibVLC(this, arrayListOf("--network-caching=2000", "--http-reconnect", "--audio-time-stretch"))
        libVlc = vlc
        player = MediaPlayer(vlc).also { mp ->
            mp.attachViews(video, null, false, false)
            mp.setEventListener(object : MediaPlayer.EventListener {
                override fun onEvent(event: MediaPlayer.Event) {
                    runOnUiThread { onVlcEvent(event) }
                }
            })
        }
        index = intent.getIntExtra(EXTRA_INDEX, 0)
        play(index, intent.getLongExtra(EXTRA_POS, 0L))
    }

    private fun current(): Entry? = Repo.playlist.getOrNull(index)
    private fun isLive() = current()?.kind == Kind.LIVE

    private fun play(i: Int, posMs: Long = 0L) {
        val list = Repo.playlist
        if (list.isEmpty()) return
        index = ((i % list.size) + list.size) % list.size
        val e = list[index]
        val url = e.url ?: return
        val vlc = libVlc ?: return
        val mp = player ?: return
        length = 0L
        title.text = e.name
        sub.text = if (e.kind == Kind.LIVE) "Chaîne ${index + 1}" else e.info
        bar.visibility = if (e.kind == Kind.LIVE) View.GONE else View.VISIBLE
        time.text = ""
        showMessage("Chargement avec VLC…")
        showInfo()
        val media = Media(vlc, Uri.parse(url)).apply {
            addOption(":http-user-agent=${Net.USER_AGENT}")
            addOption(":network-caching=2000")
            if (posMs > 1000) addOption(":start-time=${posMs / 1000.0}")
            setHWDecoderEnabled(true, false)
        }
        mp.media = media
        media.release()
        mp.play()
        WatchHistory.record(this, e)
        video.removeCallbacks(tick)
        video.post(tick)
    }

    private fun onVlcEvent(event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Playing -> { message.visibility = View.GONE; showInfo() }
            MediaPlayer.Event.Buffering -> if (event.buffering < 100f && player?.isPlaying != true) showMessage("Chargement… ${event.buffering.toInt()} %") else message.visibility = View.GONE
            MediaPlayer.Event.LengthChanged -> length = event.lengthChanged
            MediaPlayer.Event.EncounteredError -> showMessage("Lecture impossible, même avec VLC.\nLe serveur ne répond pas ou le fichier n'existe plus.\nRetour pour quitter.")
            MediaPlayer.Event.EndReached -> {
                if (isLive()) play(index)   // un direct ne « finit » pas : le serveur a coupé, on reconnecte
                else finish()
            }
            else -> Unit
        }
    }

    private fun updateTime() {
        val mp = player ?: return
        if (isLive()) { time.text = if (mp.isPlaying) "En direct" else ""; return }
        val t = mp.time.coerceAtLeast(0L)
        val d = if (length > 0) length else mp.length
        if (d > 0) {
            bar.progress = ((t * 1000) / d).toInt()
            time.text = "${hms(t)} / ${hms(d)}   ·   reste ${hms(d - t)}"
        } else time.text = hms(t)
    }

    private fun hms(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun showMessage(t: String) { message.text = t; message.visibility = View.VISIBLE }

    private fun showInfo() {
        info.visibility = View.VISIBLE
        info.removeCallbacks(hideInfo)
        info.postDelayed(hideInfo, 4000)
    }

    private fun seekBy(ms: Long) {
        val mp = player ?: return
        if (isLive() || !mp.isSeekable) return
        val d = if (length > 0) length else mp.length
        var t = mp.time + ms
        if (t < 0) t = 0
        if (d > 0 && t > d - 2000) t = d - 2000
        mp.setTime(t)
        updateTime()
        showInfo()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val mp = player ?: return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                if (mp.isPlaying) mp.pause() else mp.play()
                showInfo(); return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { mp.play(); showInfo(); return true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { mp.pause(); showInfo(); return true }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(10_000); return true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (isLive()) play(index - 1) else seekBy(-300_000); return true }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { if (isLive()) play(index + 1) else seekBy(300_000); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { if (isLive()) play(index - 1) else showInfo(); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (isLive()) play(index + 1) else showInfo(); return true }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { showInfo(); return true }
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

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onStart() {
        super.onStart()
        player?.let { if (!it.isPlaying && it.media != null) it.play() }
    }

    override fun onDestroy() {
        if (::video.isInitialized) video.removeCallbacks(tick)
        if (::info.isInitialized) info.removeCallbacks(hideInfo)
        player?.let { it.stop(); it.detachViews(); it.release() }
        player = null
        libVlc?.release()
        libVlc = null
        super.onDestroy()
    }
}
