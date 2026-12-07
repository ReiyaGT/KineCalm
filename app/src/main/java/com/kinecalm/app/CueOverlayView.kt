
package com.kinecalm.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Motion cue dots yang mengalir di sepanjang empat sisi layar.
 *
 * Percepatan horizontal mengatur aliran atas/bawah.
 * Percepatan vertikal mengatur aliran kiri/kanan.
 */
class CueOverlayView(context: Context) : View(context) {

    var sensitivity = 1f

    var dotRadiusDp = 5f
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 255, 255)
    }

    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 0, 0, 0)
    }

    private var targetVelocityX = 0f
    private var targetVelocityY = 0f

    private var velocityX = 0f
    private var velocityY = 0f

    private var offsetTop = 0f
    private var offsetBottom = 0f
    private var offsetLeft = 0f
    private var offsetRight = 0f

    private var lastFrameTime = 0L

    /**
     * x dan y adalah percepatan semu yang sudah diproses sensor.
     * Satuan input m/s².
     */
    fun pushMotion(x: Float, y: Float) {
        val factor = sensitivity.coerceIn(0.5f, 2f)

        targetVelocityX = (x * SPEED_PER_ACCEL * factor * density)
            .coerceIn(-MAX_SPEED * density, MAX_SPEED * density)

        targetVelocityY = (y * SPEED_PER_ACCEL * factor * density)
            .coerceIn(-MAX_SPEED * density, MAX_SPEED * density)

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = System.nanoTime()
        val dt = if (lastFrameTime == 0L) {
            0f
        } else {
            ((now - lastFrameTime) / 1_000_000_000f)
                .coerceIn(0f, 0.05f)
        }
        lastFrameTime = now

        // Transisi kecepatan yang halus.
        val blend = 1f - kotlin.math.exp(-VELOCITY_SMOOTH * dt)

        velocityX += (targetVelocityX - velocityX) * blend
        velocityY += (targetVelocityY - velocityY) * blend

        val margin = EDGE_DP * density
        val radius = dotRadiusDp * density

        val horizontalLength = max(1f, w - 2f * margin)
        val verticalLength = max(1f, h - 2f * margin)

        // Gerakkan dot secara kontinu di sepanjang sisi layar.
        offsetTop = wrap(offsetTop + velocityX * dt, horizontalLength)
        offsetBottom = wrap(offsetBottom + velocityX * dt, horizontalLength)

        offsetLeft = wrap(offsetLeft + velocityY * dt, verticalLength)
        offsetRight = wrap(offsetRight + velocityY * dt, verticalLength)

        drawHorizontalDots(
            canvas, margin, h, horizontalLength,
            offsetTop, radius, top = true
        )

        drawHorizontalDots(
            canvas, margin, h, horizontalLength,
            offsetBottom, radius, top = false
        )

        drawVerticalDots(
            canvas, margin, w, verticalLength,
            offsetLeft, radius, left = true
        )

        drawVerticalDots(
            canvas, margin, w, verticalLength,
            offsetRight, radius, left = false
        )

        // Terus render selama dot masih bergerak atau sedang melambat.
        if (
            abs(velocityX) > STOP_THRESHOLD ||
            abs(velocityY) > STOP_THRESHOLD ||
            abs(targetVelocityX) > STOP_THRESHOLD ||
            abs(targetVelocityY) > STOP_THRESHOLD
        ) {
            postInvalidateOnAnimation()
        } else {
            lastFrameTime = 0L
        }
    }

    private fun drawHorizontalDots(
        canvas: Canvas,
        margin: Float,
        height: Float,
        length: Float,
        offset: Float,
        radius: Float,
        top: Boolean
    ) {
        val y = if (top) margin else height - margin
        val spacing = length / HORIZONTAL_DOTS

        for (i in 0 until HORIZONTAL_DOTS) {
            val base = i * spacing
            val x = margin + wrap(base + offset, length)
            drawDot(canvas, x, y, radius)
        }
    }

    private fun drawVerticalDots(
        canvas: Canvas,
        margin: Float,
        width: Float,
        length: Float,
        offset: Float,
        radius: Float,
        left: Boolean
    ) {
        val x = if (left) margin else width - margin
        val spacing = length / VERTICAL_DOTS

        for (i in 0 until VERTICAL_DOTS) {
            val base = i * spacing
            val y = margin + wrap(base + offset, length)
            drawDot(canvas, x, y, radius)
        }
    }

    private fun drawDot(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float
    ) {
        canvas.drawCircle(x, y, radius + 1.5f * density, outline)
        canvas.drawCircle(x, y, radius, fill)
    }

    private fun wrap(value: Float, length: Float): Float {
        if (length <= 0f) return 0f
        return ((value % length) + length) % length
    }

    private companion object {
        const val EDGE_DP = 28f
        const val HORIZONTAL_DOTS = 9
        const val VERTICAL_DOTS = 7

        // Kecepatan aliran per 1 m/s².
        const val SPEED_PER_ACCEL = 55f
        const val MAX_SPEED = 160f

        const val VELOCITY_SMOOTH = 10f
        const val STOP_THRESHOLD = 1.5f
    }
}
