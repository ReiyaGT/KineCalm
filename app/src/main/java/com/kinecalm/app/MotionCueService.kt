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

    // Gravity estimation
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var gravityReady = false

    private var lastTimestamp = 0L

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
        } catch (_: Exception) {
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
        lastTimestamp = 0L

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

        val now = event.timestamp
        val dt = if (lastTimestamp == 0L) 0.016f else ((now - lastTimestamp) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastTimestamp = now

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> processAccelerometer(event, view, dt)
            Sensor.TYPE_GYROSCOPE -> processGyroscope(event, view, dt)
        }
    }

    private fun processAccelerometer(event: SensorEvent, view: CueOverlayView, dt: Float) {
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        // Low-pass gravity
        if (!gravityReady) {
            gx = ax; gy = ay; gz = az
            gravityReady = true
            return
        }
        gx = ALPHA * gx + (1f - ALPHA) * ax
        gy = ALPHA * gy + (1f - ALPHA) * ay
        gz = ALPHA * gz + (1f - ALPHA) * az

        val linear = V3(ax - gx, ay - gy, az - gz)
        val up = V3(gx, gy, gz).unit()

        // Orientasi layar
        val rotation = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (screenRight, screenUp) = when (rotation) {
            Surface.ROTATION_90  -> V3(0f, -1f, 0f) to V3(1f, 0f, 0f)
            Surface.ROTATION_180 -> V3(-1f, 0f, 0f) to V3(0f, -1f, 0f)
            Surface.ROTATION_270 -> V3(0f, 1f, 0f)  to V3(-1f, 0f, 0f)
            else                 -> V3(1f, 0f, 0f)  to V3(0f, 1f, 0f)
        }

        // Arah "maju" kendaraan (menembus layar ke depan)
        var forward = horizontal(V3(0f, 0f, -1f), up)
        if (forward.len() < 0.25f) {
            forward = horizontal(screenUp, up)
        }
        forward = forward.unit()

        val right = horizontal(screenRight, up).unit()

        // Komponen yang kita butuhkan
        val forwardAccel = linear dot forward          // + = gas
        val lateralAccel = linear dot right            // + = ke kanan

        // Deadzone
        val f = if (abs(forwardAccel) < 0.12f) 0f else forwardAccel
        val l = if (abs(lateralAccel) < 0.12f) 0f else lateralAccel

        // Kirim ke view
        // Spec: gas → dot ke bawah → kita kirim +forwardAccel sebagai "down"
        view.setMotion(
            horizontalFlow = -l,          // belok kanan (lateral +) → flow ke kiri
            verticalFlow = f,             // gas (+) → flow ke bawah
            dt = dt
        )
    }

    private fun processGyroscope(event: SensorEvent, view: CueOverlayView, dt: Float) {
        if (!gravityReady) return

        val wx = event.values[0]
        val wy = event.values[1]
        val wz = event.values[2]

        val up = V3(gx, gy, gz).unit()

        // Yaw rate di sekitar sumbu vertikal dunia
        // Tanda disesuaikan supaya:
        // belok kanan → flow ke kiri
        val yawRate = -(wx * up.x + wy * up.y + wz * up.z)   // rad/s

        // Gyro jauh lebih bagus untuk belokan konstan
        view.addYawFlow(yawRate, dt)
    }

    private fun horizontal(v: V3, up: V3) = v - up * (v dot up)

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

    companion object {
        private const val ALPHA = 0.92f
    }
}