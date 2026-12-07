
package com.kinecalm.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.graphics.PixelFormat
import android.os.Build
import kotlin.math.abs
import kotlin.math.sqrt

class MotionCueService : AccessibilityService(), SensorEventListener {

    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val sm by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private val dm by lazy { getSystemService(DISPLAY_SERVICE) as DisplayManager }

    private var overlay: CueOverlayView? = null
    private var sensorsOn = false
    private var listenerRegistered = false

    private val linearSensor by lazy {
        sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    }
    private val gravitySensor by lazy {
        sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
    }
    private val accelSensor by lazy {
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var gravityReady = false

    private var linearX = 0f
    private var linearY = 0f
    private var linearZ = 0f
    private var linearReady = false

    private var filteredForward = 0f
    private var filteredRight = 0f

    private val prefListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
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
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
    }

    private fun startSensors() {
        if (sensorsOn) return

        gravityReady = false
        linearReady = false
        filteredForward = 0f
        filteredRight = 0f

        var registered = false

        // Gunakan linear acceleration jika tersedia.
        linearSensor?.let {
            registered = sm.registerListener(
                this, it, SensorManager.SENSOR_DELAY_GAME
            ) || registered
        }

        // Gravitasi dipakai untuk menentukan bidang horizontal.
        gravitySensor?.let {
            registered = sm.registerListener(
                this, it, SensorManager.SENSOR_DELAY_GAME
            ) || registered
        }

        // Fallback untuk perangkat tanpa gravity sensor.
        if (gravitySensor == null || linearSensor == null) {
            accelSensor?.let {
                registered = sm.registerListener(
                    this, it, SensorManager.SENSOR_DELAY_GAME
                ) || registered
            }
        }

        sensorsOn = registered
    }

    private fun stopSensors() {
        if (!sensorsOn) return
        sm.unregisterListener(this)
        sensorsOn = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                gx = event.values[0]
                gy = event.values[1]
                gz = event.values[2]
                gravityReady = true
            }

            Sensor.TYPE_LINEAR_ACCELERATION -> {
                linearX = event.values[0]
                linearY = event.values[1]
                linearZ = event.values[2]
                linearReady = true
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]

                // Estimasi gravitasi jika sensor gravity tidak tersedia.
                if (gravitySensor == null) {
                    if (!gravityReady) {
                        gx = x
                        gy = y
                        gz = z
                        gravityReady = true
                    } else {
                        gx = GRAVITY_ALPHA * gx + (1f - GRAVITY_ALPHA) * x
                        gy = GRAVITY_ALPHA * gy + (1f - GRAVITY_ALPHA) * y
                        gz = GRAVITY_ALPHA * gz + (1f - GRAVITY_ALPHA) * z
                    }
                }

                // Fallback percepatan linear.
                if (linearSensor == null && gravityReady) {
                    linearX = x - gx
                    linearY = y - gy
                    linearZ = z - gz
                    linearReady = true
                }
            }
        }

        updateMotion()
    }

    private fun updateMotion() {
        val view = overlay ?: return
        if (!gravityReady || !linearReady) return

        val gravity = V3(gx, gy, gz)
        if (gravity.len() < 1f) return

        val up = gravity.unit()
        val linear = V3(linearX, linearY, linearZ)

        val rotation = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            ?: Surface.ROTATION_0

        val screenRight: V3
        val screenUp: V3

        when (rotation) {
            Surface.ROTATION_90 -> {
                screenRight = V3(0f, -1f, 0f)
                screenUp = V3(1f, 0f, 0f)
            }
            Surface.ROTATION_180 -> {
                screenRight = V3(-1f, 0f, 0f)
                screenUp = V3(0f, -1f, 0f)
            }
            Surface.ROTATION_270 -> {
                screenRight = V3(0f, 1f, 0f)
                screenUp = V3(-1f, 0f, 0f)
            }
            else -> {
                screenRight = V3(1f, 0f, 0f)
                screenUp = V3(0f, 1f, 0f)
            }
        }

        // Asumsi arah depan kendaraan mengikuti normal layar HP.
        var forward = horizontal(V3(0f, 0f, -1f), up)

        // Jika HP mendatar, gunakan sumbu atas layar sebagai referensi.
        if (forward.len() < 0.3f) {
            forward = horizontal(screenUp, up)
        }

        if (forward.len() < 0.3f) return
        forward = forward.unit()

        var right = horizontal(screenRight, up)
        if (right.len() < 0.3f) return
        right = right.unit()

        var forwardAccel = linear dot forward
        var rightAccel = linear dot right

        // Abaikan noise kecil.
        if (abs(forwardAccel) < DEAD_ZONE) forwardAccel = 0f
        if (abs(rightAccel) < DEAD_ZONE) rightAccel = 0f

        // Smoothing sensor agar perubahan arah tidak mendadak.
        filteredForward +=
            (forwardAccel - filteredForward) * SENSOR_SMOOTH
        filteredRight +=
            (rightAccel - filteredRight) * SENSOR_SMOOTH

        // Mapping gerakan semu berlawanan arah percepatan.
        // Maju -> dot ke bawah; kanan -> dot ke kiri.
        view.pushMotion(
            x = -filteredRight,
            y = filteredForward
        )
    }

    private fun horizontal(v: V3, up: V3): V3 =
        v - up * (v dot up)

    private data class V3(
        val x: Float,
        val y: Float,
        val z: Float
    ) {
        operator fun minus(o: V3) =
            V3(x - o.x, y - o.y, z - o.z)

        operator fun times(k: Float) =
            V3(x * k, y * k, z * k)

        infix fun dot(o: V3) =
            x * o.x + y * o.y + z * o.z

        fun len() = sqrt(this dot this)

        fun unit(): V3 {
            val length = len()
            return if (length < 1e-6f) this else this * (1f / length)
        }
    }

    private companion object {
        const val GRAVITY_ALPHA = 0.90f
        const val SENSOR_SMOOTH = 0.18f
        const val DEAD_ZONE = 0.12f
    }
}
