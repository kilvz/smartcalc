package com.smarcalc.not

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** Bar warna vertikal pelangi untuk memilih warna kuas. */
class RainbowBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onColorSelected: ((Int) -> Unit)? = null
    var fraction: Float = 0.15f
        private set

    private val colors = intArrayOf(
        Color.WHITE,
        Color.RED,
        Color.rgb(255, 140, 0),
        Color.YELLOW,
        Color.GREEN,
        Color.CYAN,
        Color.BLUE,
        Color.MAGENTA
    )
    private var gradient: LinearGradient? = null
    private val barPaint = Paint().apply { isAntiAlias = true }
    private val thumbPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.WHITE
    }

    private fun ensureGradient(w: Int, h: Int) {
        if (gradient == null && h > 0) {
            gradient = LinearGradient(0f, 0f, 0f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gradient = null
        ensureGradient(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        ensureGradient(width, height)
        val x1 = width * 0.3f
        val x2 = width * 0.7f
        barPaint.shader = gradient
        canvas.drawRoundRect(x1, 0f, x2, height.toFloat(), 12f, 12f, barPaint)
        // Lingkaran pemilih pada posisi terpilih
        val cy = fraction * height
        val r = width * 0.42f
        canvas.drawCircle(width / 2f, cy, r, thumbPaint)
    }

    private fun pick(y: Float) {
        if (height <= 0) return
        fraction = (y / height.toFloat()).coerceIn(0f, 1f)
        val hue = fraction * 300f
        val sat = when {
            fraction < 0.06f -> 0f // putih di atas
            else -> 1f
        }
        val light = if (fraction < 0.06f) 1f else 0.5f
        val c = if (fraction < 0.06f) Color.WHITE
        else Color.HSVToColor(floatArrayOf(hue, sat, light))
        onColorSelected?.invoke(c)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                pick(event.y)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
