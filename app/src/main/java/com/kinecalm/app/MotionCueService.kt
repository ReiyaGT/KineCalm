package com.kinecalm.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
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
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs
import kotlin.math.sqrt

class MotionCueService : AccessibilityService(), SensorEventListener {

    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val sm by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private val dm by lazy { getSystemService(DISPLAY_SERVICE) as DisplayManager }

    private var overlay: CueOverlayView? = null
    private var sensorsOn = false
    private var listenerRegistered = false

    // Gravity low-pass
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var gravityReady = false

    // Untuk gyro
    private var lastGyroTimestamp = 0L

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applyState()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(prefListener)
        listenerRegistered = true
        applyState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (listenerRegistered) {
            Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(prefListener)
            listenerRegistered = false
        }
        stopSensors()
        hideOverlay()
    }

    private fun applyState() {
        val sp = Prefs.sp(this)
        if (sp.getBoolean(Prefs.KEY_ENABLED, true)) {
            showOverlay()
            overlay?.apply {
                sensitivity = Prefs.sensitivityFactor(sp)
                dotRadiusDp = Prefs.dotRadiusDp(sp)
            }
            startSensors()
        } else {
            stopSensors()
            hideOverlay()
        }
    }

    private fun showOverlay() {
        if (overlay != null) return
        val view = CueOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        try {
            wm.addView(view, params)
            overlay = view
        } catch (e: Exception) {
            overlay = null
        }
    }

    private fun hideOverlay() {
        overlay?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        overlay = null
    }

    private fun startSensors() {
        if (sensorsOn) return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        gravityReady = false
        lastGyroTimestamp = 0L

        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
        gyro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sensorsOn = true
    }

    private fun stopSensors() {
        if (!sensorsOn) return
        sm.unregisterListener(this)
        sensorsOn = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(event: SensorEvent) {
        val view = overlay ?: return

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> handleAccelerometer(event, view)
            Sensor.TYPE_GYROSCOPE -> handleGyroscope(event, view)
        }
    }

    private fun handleAccelerometer(event: SensorEvent, view: CueOverlayView) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        // Low-pass gravity
        if (!gravityReady) {
            gx = x; gy = y; gz = z
            gravityReady = true
        } else {
            gx = ALPHA * gx + (1 - ALPHA) * x
            gy = ALPHA * gy + (1 - ALPHA) * y
            gz = ALPHA * gz + (1 - ALPHA) * z
        }

        val lin = V3(x - gx, y - gy, z - gz)
        val up = V3(gx, gy, gz).unit()

        // Screen orientation
        val rotation = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val screenRight: V3
        val screenUp: V3
        when (rotation) {
            Surface.ROTATION_90  -> { screenRight = V3(0f, -1f, 0f); screenUp = V3(1f, 0f, 0f) }
            Surface.ROTATION_180 -> { screenRight = V3(-1f, 0f, 0f); screenUp = V3(0f, -1f, 0f) }
            Surface.ROTATION_270 -> { screenRight = V3(0f, 1f, 0f);  screenUp = V3(-1f, 0f, 0f) }
            else                 -> { screenRight = V3(1f, 0f, 0f);  screenUp = V3(0f, 1f, 0f) }
        }

        // Forward (ke arah "depan" kendaraan, menembus layar)
        var forward = horizontal(V3(0f, 0f, -1f), up)
        if (forward.len() < 0.3f) forward = horizontal(screenUp, up)
        forward = forward.unit()

        val right = horizontal(screenRight, up).unit()

        // Hanya ambil komponen maju-mundur untuk sumbu Y (atas-bawah)
        var af = lin dot forward          // + = gas / maju
        if (abs(af) < DEAD_ZONE) af = 0f

        // Kirim ke view (Y saja, X dikontrol gyro)
        view.pushVertical(af)
    }

    private fun handleGyroscope(event: SensorEvent, view: CueOverlayView) {
        if (!gravityReady) return

        val dt = if (lastGyroTimestamp == 0L) 0f
                 else (event.timestamp - lastGyroTimestamp) * 1e-9f
        lastGyroTimestamp = event.timestamp
        if (dt <= 0f || dt > 0.1f) return          // skip frame aneh

        // Angular velocity di device frame
        val wx = event.values[0]
        val wy = event.values[1]
        val wz = event.values[2]

        val up = V3(gx, gy, gz).unit()

        // Yaw rate = komponen angular velocity di sekitar sumbu vertikal (gravity)
        // Ini yang paling penting untuk belok kiri-kanan
        val yawRate = wx * up.x + wy * up.y + wz * up.z   // rad/s

        // Tanda: belok kanan (yawRate positif di sebagian besar HP) → dot harus ke kiri
        // Jadi kita kirim -yawRate
        view.pushHorizontal(-yawRate, dt)
    }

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
        const val ALPHA = 0.98f
        const val DEAD_ZONE = 0.12f
    }
}