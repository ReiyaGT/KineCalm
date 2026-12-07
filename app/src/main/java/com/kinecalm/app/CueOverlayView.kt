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
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 255, 255, 255)
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 0, 0, 0)
    }

    // Horizontal: unlimited (integrate)
    private var offsetX = 0f

    // Vertical: limited + spring
    private var offsetY = 0f
    private var targetY = 0f

    /** Dari gyroscope (yaw) - continuous / unlimited */
    fun pushHorizontal(yawRate: Float, dt: Float) {
        // yawRate dalam rad/s
        val gain = 180f * density * sensitivity   // sesuaikan angka ini
        offsetX += yawRate * gain * dt
        invalidate()
    }

    /** Dari accelerometer (maju-mundur) - terbatas */
    fun pushVertical(forwardAccel: Float) {
        val maxShift = MAX_SHIFT_DP * density
        val gain = GAIN_VERT * density * sensitivity

        targetY = (forwardAccel * gain).coerceIn(-maxShift, maxShift)

        // smooth ke target
        offsetY += (targetY - offsetY) * SMOOTH
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val r = dotRadiusDp * density
        val m = EDGE_DP * density

        val spacingY = (h - 2 * m) / (COLS - 1)
        val spacingX = (w - 2 * m) / (ROWS - 1)

        // Horizontal unlimited → wrap
        val ox = ((offsetX % spacingY) + spacingY) % spacingY

        // Vertical terbatas
        val oy = offsetY

        // Sisi kiri & kanan
        for (i in -1 until COLS + 1) {
            val y = m + i * spacingY + ox
            if (y < -r * 2 || y > h + r * 2) continue
            dot(canvas, m + oy * 0.15f, y, r)          // sedikit ikut vertical biar natural
            dot(canvas, w - m + oy * 0.15f, y, r)
        }

        // Sisi atas & bawah
        for (i in 1 until ROWS - 1) {
            val x = m + i * spacingX
            dot(canvas, x + ox * 0.3f, m + oy, r)
            dot(canvas, x + ox * 0.3f, h - m + oy, r)
        }
    }

    private fun dot(c: Canvas, x: Float, y: Float, r: Float) {
        c.drawCircle(x, y, r + 1.4f * density, outline)
        c.drawCircle(x, y, r, fill)
    }

    private companion object {
        const val COLS = 9
        const val ROWS = 7
        const val EDGE_DP = 26f
        const val MAX_SHIFT_DP = 22f
        const val GAIN_VERT = 9f
        const val SMOOTH = 0.18f
    }
}