package com.kinecalm.app

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Mesin bersama: memasang overlay (tipe jendela ditentukan pemanggil) dan membaca sensor.
 * Dipakai oleh OverlayService (TYPE_APPLICATION_OVERLAY) dan MotionCueService
 * (TYPE_ACCESSIBILITY_OVERLAY).
 */
class CueController(private val ctx: Context, private val windowType: Int) : SensorEventListener {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val density = ctx.resources.displayMetrics.density

    private var view: CueOverlayView? = null
    private var running = false

    private var sens = 1f
    private var shockThreshold = 1.5f

    // gravitasi
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var lpReady = false
    private var haveGravity = false

    // giroskop (rad/s, koordinat perangkat)
    private var wx = 0f
    private var wy = 0f
    private var wz = 0f

    private var lastTs = 0L

    // aliran dari percepatan (integrator bocor)
    private var accVx = 0f
    private var accVy = 0f

    // deteksi kejut
    private var lpx = 0f
    private var lpy = 0f
    private var lpz = 0f
    private var shockInit = false
    private var shock = 0f

    /** @return false jika overlay gagal dipasang. */
    fun start(): Boolean {
        if (running) {
            applySettings()
            return true
        }
        if (!show()) return false
        resetState()
        registerSensors()
        applySettings()
        running = true
        return true
    }

    fun stop() {
        sm.unregisterListener(this)
        hide()
        running = false
    }

    fun applySettings() {
        val sp = Prefs.of(ctx)
        sens = Prefs.sensitivityFactor(sp)
        shockThreshold = Prefs.shockThreshold(sp)
        view?.apply {
            dotRadiusDp = Prefs.dotRadiusDp(sp)
            spacingScale = Prefs.spacingScale(sp)
            invalidate()
        }
    }

    private fun show(): Boolean {
        if (view != null) return true
        val v = CueOverlayView(ctx)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return try {
            wm.addView(v, lp)
            view = v
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun hide() {
        view?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        view = null
    }

    private fun resetState() {
        lpReady = false
        haveGravity = false
        lastTs = 0L
        accVx = 0f
        accVy = 0f
        shockInit = false
        shock = 0f
        wx = 0f; wy = 0f; wz = 0f
    }

    private fun registerSensors() {
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
        sm.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                gx = event.values[0]; gy = event.values[1]; gz = event.values[2]
                haveGravity = true
            }
            Sensor.TYPE_GYROSCOPE -> {
                wx = event.values[0]; wy = event.values[1]; wz = event.values[2]
            }
            Sensor.TYPE_ACCELEROMETER -> step(event)
        }
    }

    private fun step(e: SensorEvent) {
        val v = view ?: return
        val dt = if (lastTs == 0L) 0.02f
        else ((e.timestamp - lastTs) / 1e9f).coerceIn(0.001f, 0.1f)
        lastTs = e.timestamp

        val x = e.values[0]
        val y = e.values[1]
        val z = e.values[2]

        // Gravitasi: pakai sensor TYPE_GRAVITY jika ada, kalau tidak low-pass akselerometer
        if (!haveGravity) {
            if (!lpReady) {
                gx = x; gy = y; gz = z
                lpReady = true
            } else {
                val a = exp(-dt / GRAV_TAU)
                gx = a * gx + (1 - a) * x
                gy = a * gy + (1 - a) * y
                gz = a * gz + (1 - a) * z
            }
        }
        val lin = V3(x - gx, y - gy, z - gz)
        val up = V3(gx, gy, gz).unit()

        // Sumbu layar dalam koordinat perangkat sesuai rotasi layar
        val rotation = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val screenRight: V3
        val screenUp: V3
        when (rotation) {
            Surface.ROTATION_90 -> { screenRight = V3(0f, -1f, 0f); screenUp = V3(1f, 0f, 0f) }
            Surface.ROTATION_180 -> { screenRight = V3(-1f, 0f, 0f); screenUp = V3(0f, -1f, 0f) }
            Surface.ROTATION_270 -> { screenRight = V3(0f, 1f, 0f); screenUp = V3(-1f, 0f, 0f) }
            else -> { screenRight = V3(1f, 0f, 0f); screenUp = V3(0f, 1f, 0f) }
        }

        // Asumsi: pengguna menghadap searah kendaraan, "depan" = menembus layar (-z)
        // diproyeksikan ke bidang horizontal. HP rebah -> pakai atas layar.
        var forward = horizontal(V3(0f, 0f, -1f), up)
        if (forward.len() < 0.3f) forward = horizontal(screenUp, up)
        forward = forward.unit()
        val right = horizontal(screenRight, up).unit()

        // --- Aliran mulus (tanpa batas) ---
        // 1) rotasi: yaw (putar kanan -> titik ke kiri), pitch (hidung naik -> titik turun)
        val w = V3(wx, wy, wz)
        val yaw = dead(w dot up, GYRO_DEAD)
        val pitch = dead(w dot right, GYRO_DEAD)

        // 2) percepatan: integrator bocor, percepatan berkelanjutan -> aliran berkelanjutan
        val af = dead(lin dot forward, ACC_DEAD)
        val ar = dead(lin dot right, ACC_DEAD)
        val decay = exp(-dt / FLOW_TAU)
        accVx = accVx * decay - ar * dt
        accVy = accVy * decay + af * dt

        val k = sens * density
        val vx = (ROT_GAIN_DP * yaw + ACC_GAIN_DP * accVx) * k     // px/s
        val vy = (PITCH_GAIN_DP * pitch + ACC_GAIN_DP * accVy) * k // px/s

        // --- Kejut: komponen frekuensi tinggi dari percepatan linear 3D ---
        if (!shockInit) {
            lpx = lin.x; lpy = lin.y; lpz = lin.z
            shockInit = true
        }
        val a = exp(-dt / SHOCK_TAU)
        lpx = a * lpx + (1 - a) * lin.x
        lpy = a * lpy + (1 - a) * lin.y
        lpz = a * lpz + (1 - a) * lin.z
        val hx = lin.x - lpx
        val hy = lin.y - lpy
        val hz = lin.z - lpz
        val mag = sqrt(hx * hx + hy * hy + hz * hz)
        val target = ((mag - shockThreshold) / SHOCK_RANGE).coerceIn(0f, 1f)
        // naik seketika, turun perlahan setelah kejut hilang
        shock = max(target, shock * exp(-dt / SHOCK_RELEASE))

        v.update(vx * dt, vy * dt, shock)
    }

    private fun dead(v: Float, t: Float) = if (abs(v) < t) 0f else v

    private fun horizontal(v: V3, up: V3): V3 = v - up * (v dot up)

    private data class V3(val x: Float, val y: Float, val z: Float) {
        operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
        operator fun times(k: Float) = V3(x * k, y * k, z * k)
        infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
        fun len() = sqrt(this dot this)
        fun unit(): V3 {
            val l = len()
            return if (l < 1e-6f) this else this * (1f / l)
        }
    }

    private companion object {
        const val GRAV_TAU = 1.0f      // detik, low-pass gravitasi (jika tanpa sensor gravitasi)
        const val FLOW_TAU = 1.5f      // detik, kebocoran integrator percepatan
        const val SHOCK_TAU = 0.3f     // detik, low-pass pemisah gerak mulus vs kejut
        const val SHOCK_RELEASE = 0.7f // detik, waktu titik mengecil setelah kejut
        const val SHOCK_RANGE = 3f     // m/s² di atas ambang untuk ukuran maksimum

        const val ROT_GAIN_DP = 500f   // dp/s per rad/s (yaw)
        const val PITCH_GAIN_DP = 300f // dp/s per rad/s (pitch)
        const val ACC_GAIN_DP = 40f    // dp/s per m/s (kecepatan "kue" dari percepatan)

        const val GYRO_DEAD = 0.02f    // rad/s
        const val ACC_DEAD = 0.15f     // m/s²
    }
}
