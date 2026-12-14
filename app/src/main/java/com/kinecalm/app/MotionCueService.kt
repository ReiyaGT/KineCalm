package com.kinecalm.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Cadangan. Hanya menggambar jika Prefs.wantA11y() benar, yaitu saat mode Aksesibilitas dipilih,
 * atau mode otomatis dan Appear on top tidak diizinkan / gagal.
 */
class MotionCueService : AccessibilityService() {

    private var controller: CueController? = null
    private var registered = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        reconcile()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefListener)
        registered = true
        reconcile()
    }

    // Layanan ini sengaja tidak membaca event apa pun.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun reconcile() {
        if (Prefs.wantA11y(this)) {
            val c = controller ?: CueController(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                .also { controller = it }
            c.start()
        } else {
            controller?.stop()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (registered) {
            Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefListener)
            registered = false
        }
        controller?.stop()
        controller = null
    }
}
