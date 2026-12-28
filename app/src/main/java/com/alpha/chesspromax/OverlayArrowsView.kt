package com.alpha.chesspromax

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

class OverlayArrowsView(c: Context) : View(c) {
    data class Arr(val f: Int, val t: Int, val col: Int, val rank: Int)
    private var list: List<Arr> = emptyList()
    private var rect: RectF? = null
    private var evalText = ""

    init {
        setWillNotDraw(false)
    }

    fun update(r: RectF?, a: List<Arr>, eval: String) {
        rect = r
        list = a
        evalText = eval
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val r = rect
        if (r != null) {
            val sq = r.width() / 8f
            val colors = intArrayOf(
                Color.argb(235, 40, 255, 120),
                Color.argb(220, 60, 150, 255),
                Color.argb(200, 255, 165, 0)
            )
            for (a in list) {
                val col = colors[min(a.rank, 2)]
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col
                    strokeWidth = sq * 0.12f
                    strokeCap = Paint.Cap.ROUND
                    style = Paint.Style.STROKE
                }
                val fx = r.left + (a.f % 8 + 0.5f) * sq
                val fy = r.top + (a.f / 8 + 0.5f) * sq
                val tx = r.left + (a.t % 8 + 0.5f) * sq
                val ty = r.top + (a.t / 8 + 0.5f) * sq
                val dx = tx - fx
                val dy = ty - fy
                val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val ux = dx / len
                val uy = dy / len
                val hl = sq * 0.34f
                val px = tx - ux * hl * 0.4f
                val py = ty - uy * hl * 0.4f
                cv.drawLine(fx, fy, px, py, p)
                val nx = -uy
                val ny = ux
                val path = Path().apply {
                    moveTo(tx, ty)
                    lineTo(px + nx * hl * 0.5f, py + ny * hl * 0.5f)
                    lineTo(px - nx * hl * 0.5f, py - ny * hl * 0.5f)
                    close()
                }
                cv.drawPath(path, Paint(p).apply { style = Paint.Style.FILL })
            }
            if (list.isNotEmpty()) {
                val a = list[0]
                val mx = r.left + ((a.f % 8 + a.t % 8) / 2f + 0.5f) * sq
                val my = r.top + ((a.f / 8 + a.t / 8) / 2f + 0.5f) * sq
                val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(124, 92, 255) }
                cv.drawRoundRect(mx - sq * 0.55f, my - sq * 0.18f, mx + sq * 0.55f, my + sq * 0.18f, sq * 0.2f, sq * 0.2f, pill)
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = sq * 0.22f
                    textAlign = Paint.Align.CENTER
                }
                cv.drawText("Best move", mx, my + tp.textSize * 0.35f, tp)
            }
        }
        if (evalText.isNotEmpty()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 28f
            }
            cv.drawText(evalText, 16f, 60f, tp)
        }
    }
}
