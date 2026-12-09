package com.moniptv.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Indicateur de débit façon « barres de réseau » : 5 barres de plus en plus hautes,
 * qui montent et descendent en douceur avec le débit mesuré pendant la lecture.
 */
class SignalBars @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    /** Niveau affiché (0 à 5, avec décimales pendant l'animation). */
    private var level = 0f
    private var anim: ValueAnimator? = null

    /** Met à jour le débit (bits par seconde) : les barres glissent vers le nouveau niveau. */
    fun setBitrate(bps: Long) {
        val mbps = bps / 1e6
        val target = when {
            bps <= 0 -> 0f
            mbps < 1.5 -> 1f
            mbps < 4 -> 2f
            mbps < 8 -> 3f
            mbps < 15 -> 4f
            else -> 5f
        }
        if (target == level) return
        anim?.cancel()
        anim = ValueAnimator.ofFloat(level, target).apply {
            duration = 450
            interpolator = DecelerateInterpolator()
            addUpdateListener { level = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val n = 5
        val gap = width * 0.08f
        val bw = (width - gap * (n - 1)) / n
        val r = bw * 0.3f
        // couleur selon le niveau : rouge (faible), orange (moyen), vert (bon)
        val on = when {
            level < 2.5f -> Color.rgb(229, 72, 77)
            level < 3.5f -> Color.rgb(242, 160, 60)
            else -> Color.rgb(70, 200, 110)
        }
        for (i in 0 until n) {
            val h = height * (0.28f + 0.72f * (i + 1) / n)
            val x = i * (bw + gap)
            rect.set(x, height - h, x + bw, height.toFloat())
            // fond de la barre
            paint.color = 0x40FFFFFF
            canvas.drawRoundRect(rect, r, r, paint)
            // partie allumée (une barre peut être à moitié allumée pendant l'animation)
            val fill = (level - i).coerceIn(0f, 1f)
            if (fill > 0f) {
                paint.color = on
                paint.alpha = (255 * (0.35f + 0.65f * fill)).toInt()
                val top = height - h * fill
                rect.set(x, top, x + bw, height.toFloat())
                canvas.drawRoundRect(rect, r, r, paint)
            }
        }
    }
}
