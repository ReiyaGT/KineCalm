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
        color = Color.argb(230, 255, 255, 255)
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 0, 0, 0)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }

    // Posisi pola (boleh sangat besar → unlimited)
    private var posX = 0f
    private var posY = 0f

    // Kecepatan aliran saat ini
    private var velX = 0f
    private var velY = 0f

    // Target dari sensor
    private var targetVelX = 0f
    private var targetVelY = 0f

    /**
     * Dipanggil dari accelerometer
     * horizontalFlow : + = ingin flow ke kanan
     * verticalFlow   : + = ingin flow ke bawah
     */
    fun setMotion(horizontalFlow: Float, verticalFlow: Float, dt: Float) {
        // Gain
        val gainH = 38f * sensitivity
        val gainV = 28f * sensitivity

        targetVelX = horizontalFlow * gainH
        targetVelY = verticalFlow * gainV

        // Batasi vertical supaya tidak terlalu liar
        targetVelY = targetVelY.coerceIn(-90f, 90f)
    }

    /**
     * Dipanggil dari gyroscope (lebih penting untuk belokan)
     */
    fun addYawFlow(yawRate: Float, dt: Float) {
        // yawRate sudah disesuaikan tanda di service
        val gain = 95f * sensitivity
        targetVelX += yawRate * gain
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val dt = 0.016f // kira-kira 60fps

        // Smooth velocity menuju target
        velX += (targetVelX - velX) * 0.18f
        velY += (targetVelY - velY) * 0.18f

        // Decay alami saat tidak ada input
        if (abs(targetVelX) < 0.5f) velX *= 0.965f
        if (abs(targetVelY) < 0.5f) velY *= 0.965f

        // Integrasi posisi
        posX += velX * dt * density
        posY += velY * dt * density

        // Spring kembali ke netral (hanya vertical yang kuat, horizontal lemah)
        posY += (0f - posY) * 0.012f
        // horizontal hampir tidak di-spring supaya tetap "unlimited" saat belok lama

        val r = dotRadiusDp * density
        val margin = 26f * density

        val cols = 9
        val rows = 7
        val spacingY = (h - 2 * margin) / (cols - 1)
        val spacingX = (w - 2 * margin) / (rows - 1)

        // Wrap horizontal supaya infinite
        val ox = ((posX % spacingY) + spacingY) % spacingY
        val oy = posY   // vertical terbatas secara alami karena spring

        // === Sisi kiri & kanan ===
        for (i in -1..cols) {
            val y = margin + i * spacingY + ox
            if (y < -r * 3 || y > h + r * 3) continue
            drawDot(canvas, margin, y, r)
            drawDot(canvas, w - margin, y, r)
        }

        // === Sisi atas & bawah ===
        for (i in 1 until rows - 1) {
            val x = margin + i * spacingX + ox * 0.6f
            drawDot(canvas, x, margin + oy, r)
            drawDot(canvas, x, h - margin + oy, r)
        }
    }

    private fun drawDot(c: Canvas, x: Float, y: Float, r: Float) {
        c.drawCircle(x, y, r, fill)
        c.drawCircle(x, y, r, outline)
    }

    private fun abs(v: Float) = if (v < 0) -v else v
}