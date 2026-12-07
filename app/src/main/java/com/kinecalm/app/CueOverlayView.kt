package com.kinecalm.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class CueOverlayView(context: Context) : View(context) {

    var sensitivity = 1f
    var dotRadiusDp = 5f
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 255, 255, 255) }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 0, 0, 0) }

    // Sekarang offset boleh sangat besar (unlimited)
    private var offsetX = 0f
    private var offsetY = 0f

    /**
     * ax, ay sudah dalam m/s² (sudah dibalik arahnya dari service)
     * Kita treat sebagai "kecepatan scroll"
     */
    fun pushAccel(ax: Float, ay: Float) {
        val gain = GAIN * density * sensitivity

        // Integrate → offset terus bertambah selama ada gerakan
        offsetX += ax * gain
        offsetY += ay * gain

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val r = dotRadiusDp * density
        val m = EDGE_DP * density

        // Jarak antar titik (penting untuk wrapping)
        val spacingY = (h - 2 * m) / (COLS - 1)
        val spacingX = (w - 2 * m) / (ROWS - 1)

        // Wrap offset supaya pola infinite
        val ox = offsetX % spacingY
        val oy = offsetY % spacingX

        // ===== Sisi kiri & kanan =====
        for (i in -1 until COLS + 1) {          // + ekstra biar seamless
            val y = m + i * spacingY + ox
            if (y < -r || y > h + r) continue
            dot(canvas, m, y, r)               // kiri
            dot(canvas, w - m, y, r)           // kanan
        }

        // ===== Sisi atas & bawah =====
        for (i in -1 until ROWS + 1) {
            val x = m + i * spacingX + oy
            if (x < -r || x > w + r) continue
            // skip sudut biar tidak dobel
            if (x > m + r && x < w - m - r) {
                dot(canvas, x, m, r)           // atas
                dot(canvas, x, h - m, r)       // bawah
            }
        }
    }

    private fun dot(c: Canvas, x: Float, y: Float, r: Float) {
        c.drawCircle(x, y, r + 1.5f * density, outline)
        c.drawCircle(x, y, r, fill)
    }

    private companion object {
        const val COLS = 9
        const val ROWS = 7
        const val EDGE_DP = 28f
        const val GAIN = 2.8f          // sesuaikan: semakin besar semakin sensitif
    }
}