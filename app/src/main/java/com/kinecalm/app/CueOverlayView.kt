package com.kinecalm.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pola titik menyebar seperti KineStop: kisi miring ~4.4° dengan kolom selang-seling.
 * Posisi kisi bergeser tanpa batas (di-wrap per periode), jadi aliran titik tidak pernah "habis".
 * Radius titik membesar saat ada kejut.
 */
class CueOverlayView(context: Context) : View(context) {

    var dotRadiusDp = 4f
    var spacingScale = 1f

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 14, 140, 163) }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) }

    private var ox = 0f
    private var oy = 0f
    private var shock = 0f

    /**
     * @param dx,dy pergeseran dalam piksel layar (positif = kanan / bawah)
     * @param shock 0..1, tingkat kejut saat ini
     */
    fun update(dx: Float, dy: Float, shock: Float) {
        // layar -> ruang pola (kisi diputar sebesar TILT_RAD)
        val c = cos(TILT_RAD)
        val s = sin(TILT_RAD)
        val px = c * dx + s * dy
        val py = -s * dx + c * dy
        val sx = SX_DP * density * spacingScale
        val sy = SY_DP * density * spacingScale
        ox = wrap(ox + px, 2f * sx)
        oy = wrap(oy + py, sy)
        this.shock = shock
        invalidate()
    }

    private fun wrap(v: Float, period: Float): Float {
        val r = v % period
        return if (r < 0f) r + period else r
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val sx = SX_DP * density * spacingScale
        val sy = SY_DP * density * spacingScale
        val r = dotRadiusDp * density * (1f + (SHOCK_MAX_SCALE - 1f) * shock)
        val reach = hypot(w, h) / 2f + r * 2f

        val iMax = ceil(reach / sx).toInt() + 1
        val jMax = ceil(reach / sy).toInt() + 1

        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.rotate(TILT_DEG)

        for (i in -iMax..iMax) {
            val x = i * sx + ox
            val colShift = if ((i and 1) == 1) sy / 2f else 0f
            for (j in -jMax..jMax) {
                val y = j * sy + oy + colShift
                canvas.drawCircle(x, y, r + density, outline)
                canvas.drawCircle(x, y, r, fill)
            }
        }
        canvas.restore()
    }

    private companion object {
        const val SX_DP = 62f          // jarak antar kolom
        const val SY_DP = 275f         // jarak antar baris dalam satu kolom
        const val TILT_DEG = 4.4f
        val TILT_RAD = (TILT_DEG * PI / 180.0).toFloat()
        const val SHOCK_MAX_SCALE = 4f // radius maksimum = 4x radius dasar
    }
}
