package com.moniptv.app

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import coil.load

/**
 * Fond « vivant » : des photos (nature, espace, animaux, villes) qui zooment et glissent
 * lentement, puis passent en fondu à la suivante. Un voile garde le texte lisible.
 * Si une photo ne se charge pas (pas d'internet), la précédente reste affichée.
 */
class LivingBackground(context: Context) : FrameLayout(context) {

    companion object {
        /** Partagé entre les écrans : on continue la série en changeant de page. */
        private var index = (Math.random() * Photos.backgrounds.size).toInt()
        private const val SCENE_MS = 24_000L
        private const val FADE_MS = 2_500L
    }

    private val a = ImageView(context)
    private val b = ImageView(context)
    private val scrim = View(context)
    private var front = a
    private var hasImage = false
    private val running = HashMap<ImageView, Animator>()
    private val nextScene = Runnable { advance() }

    init {
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        for (iv in listOf(a, b)) {
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.alpha = 0f
            addView(iv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        scrim.setBackgroundResource(R.drawable.living_scrim)
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        show(front)
        removeCallbacks(nextScene)
        postDelayed(nextScene, SCENE_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(nextScene)
        running.values.forEach { it.cancel() }
        running.clear()
        super.onDetachedFromWindow()
    }

    /** Pendant la vidéo, l'écran d'en dessous est caché : on arrête l'animation pour laisser
     *  toute la puissance du Fire Stick au lecteur. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) {
            running.values.forEach { if (it.isPaused) it.resume() }
            removeCallbacks(nextScene)
            postDelayed(nextScene, SCENE_MS)
        } else {
            removeCallbacks(nextScene)
            running.values.forEach { it.pause() }
        }
    }

    private fun advance() {
        index = (index + 1) % Photos.backgrounds.size
        show(if (front === a) b else a)
        postDelayed(nextScene, SCENE_MS)
    }

    /** Charge la photo courante dans [iv] ; le fondu démarre quand elle est prête. */
    private fun show(iv: ImageView) {
        val url = Photos.backgrounds[index]
        val sceneIndex = index
        iv.load(url) {
            crossfade(false)
            allowRgb565(true)
            listener(onSuccess = { _, _ ->
                val old = if (iv === a) b else a
                iv.bringToFront()
                scrim.bringToFront()
                startMotion(iv, sceneIndex)
                if (hasImage && old !== iv) old.animate().alpha(0f).setDuration(FADE_MS).start()
                front = iv
                hasImage = true
            })
        }
    }

    private fun startMotion(iv: ImageView, scene: Int) {
        running.remove(iv)?.cancel()
        iv.animate().cancel()
        val shift = resources.displayMetrics.widthPixels * 0.03f
        val dir = if (scene % 2 == 0) 1f else -1f
        val total = SCENE_MS + FADE_MS * 2
        val zoomIn = scene % 3 != 1
        // zoom mini 1,08 : 4 % de marge de chaque côté, plus que le glissement de 3 %
        val (s0, s1) = if (zoomIn) 1.08f to 1.2f else 1.2f to 1.08f
        val anims = listOf(
            ObjectAnimator.ofFloat(iv, View.SCALE_X, s0, s1).setDuration(total),
            ObjectAnimator.ofFloat(iv, View.SCALE_Y, s0, s1).setDuration(total),
            ObjectAnimator.ofFloat(iv, View.TRANSLATION_X, -shift * dir, shift * dir).setDuration(total),
            ObjectAnimator.ofFloat(iv, View.ALPHA, 0f, 1f).setDuration(if (hasImage) FADE_MS else 900),
        )
        anims.forEach { it.interpolator = LinearInterpolator() }
        val set = AnimatorSet().apply { playTogether(anims) }
        running[iv] = set
        set.start()
    }
}
