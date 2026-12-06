package com.smarcalc.not.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.random.Random

/** Waveform pesan suara gaya WhatsApp: batang-batang deterministik dari seed id pesan. */
class WaveformView @JvmOverloads constructor(
    ctx: Context, attrs: AttributeSet? = null
) : View(ctx, attrs) {

    var playedColor: Int = Color.parseColor("#FF00A884")
    var unplayedColor: Int = Color.parseColor("#FF8696A0")

    private var progress: Float = 0f
    private var heights: FloatArray = FloatArray(0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun setSeed(seed: Int) {
        val rnd = Random(seed)
        heights = FloatArray(BARS) { 0.35f + rnd.nextFloat() * 0.65f }
        invalidate()
    }

    fun setProgress(f: Float) {
        val v = f.coerceIn(0f, 1f)
        if (kotlin.math.abs(v - progress) > 0.001f) {
            progress = v
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (heights.isEmpty()) return
        val barW = dp(3f)
        val gap = dp(2.5f)
        val totalW = heights.size * barW + (heights.size - 1) * gap
        var x = (width - totalW) / 2f
        val midY = height / 2f
        paint.strokeWidth = barW
        for (i in heights.indices) {
            val bh = heights[i] * height * 0.9f
            val played = (x + barW / 2f) / width <= progress
            paint.color = if (played) playedColor else unplayedColor
            canvas.drawLine(x + barW / 2f, midY - bh / 2f, x + barW / 2f, midY + bh / 2f, paint)
            x += barW + gap
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private companion object {
        const val BARS = 26
    }
}
