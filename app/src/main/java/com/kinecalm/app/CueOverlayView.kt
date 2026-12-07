package com.kinecalm.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Titik-titik di tepi layar yang bergeser berlawanan arah dengan percepatan kendaraan,
 * mirip Vehicle Motion Cues di iOS.
 */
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

    private var offsetX = 0f
    private var offsetY = 0f

    /**
     * @param ax percepatan "ke kanan layar" yang sudah dibalik arahnya (m/s²)
     * @param ay percepatan "ke depan" (m/s²); positif = titik turun
     */
    fun pushAccel(ax: Float, ay: Float) {
        val maxShift = MAX_SHIFT_DP * density
        val gain = GAIN_DP * density * sensitivity
        val tx = (ax * gain).coerceIn(-maxShift, maxShift)
        val ty = (ay * gain).coerceIn(-maxShift, maxShift)
        offsetX += (tx - offsetX) * SMOOTH
        offsetY += (ty - offsetY) * SMOOTH
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val r = dotRadiusDp * density
        val m = EDGE_DP * density

        for (i in 0 until COLS) {
            val y = m + (h - 2 * m) * i / (COLS - 1)
            dot(canvas, m + offsetX, y + offsetY, r)
            dot(canvas, w - m + offsetX, y + offsetY, r)
        }
        for (i in 1 until ROWS - 1) {
            val x = m + (w - 2 * m) * i / (ROWS - 1)
            dot(canvas, x + offsetX, m + offsetY, r)
            dot(canvas, x + offsetX, h - m + offsetY, r)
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
        const val MAX_SHIFT_DP = 24f
        const val GAIN_DP = 10f   // dp per m/s² pada sensitivitas 1.0
        const val SMOOTH = 0.18f
    }
}
