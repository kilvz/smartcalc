package com.smarcalc.not

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** Kanvas coretan di atas foto (mode pensil editor status). */
class DrawView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Stroke(val path: Path, val color: Int, val widthPx: Float)

    val strokes = mutableListOf<Stroke>()
    var brushColor: Int = Color.RED
    var brushSizePx: Float = 14f
    var interactive: Boolean = true

    private var currentPath: Path? = null
    private var lastX = 0f
    private var lastY = 0f

    private fun makePaint(color: Int, widthPx: Float): Paint = Paint().apply {
        this.color = color
        strokeWidth = widthPx
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val p = Path()
                p.moveTo(event.x, event.y)
                currentPath = p
                lastX = event.x; lastY = event.y
                strokes.add(Stroke(p, brushColor, brushSizePx))
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val p = currentPath ?: return true
                val midX = (lastX + event.x) / 2f
                val midY = (lastY + event.y) / 2f
                p.quadTo(lastX, lastY, midX, midY)
                lastX = event.x; lastY = event.y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentPath?.lineTo(event.x, event.y)
                currentPath = null
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (s in strokes) {
            canvas.drawPath(s.path, makePaint(s.color, s.widthPx))
        }
    }

    fun clearAll() {
        strokes.clear()
        currentPath = null
        invalidate()
    }

    fun hasStrokes(): Boolean = strokes.isNotEmpty()

    /** Gambar semua coretan ke kanvas bitmap tujuan (skala dari ukuran view ke bitmap). */
    fun applyTo(canvas: Canvas, targetW: Int, targetH: Int) {
        if (width <= 0 || height <= 0) return
        val sx = targetW.toFloat() / width.toFloat()
        val sy = targetH.toFloat() / height.toFloat()
        val matrix = Matrix().apply { setScale(sx, sy) }
        for (s in strokes) {
            val p = Path(s.path)
            p.transform(matrix)
            val w = s.widthPx * (sx + sy) / 2f
            canvas.drawPath(p, makePaint(s.color, w))
        }
    }
}
