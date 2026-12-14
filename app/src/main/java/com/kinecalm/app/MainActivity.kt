package com.kinecalm.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var btnToggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val sp = Prefs.of(this)

        status = findViewById(R.id.status)
        btnToggle = findViewById(R.id.btnToggle)

        btnToggle.setOnClickListener {
            val turnOn = !Prefs.enabled(sp)
            if (turnOn) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
                sp.edit()
                    .putBoolean(Prefs.KEY_ENABLED, true)
                    .putBoolean(Prefs.KEY_OVERLAY_FAILED, false)
                    .apply()
            } else {
                sp.edit().putBoolean(Prefs.KEY_ENABLED, false).apply()
            }
            reconcile()
            refresh()
        }

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }

        val rg = findViewById<RadioGroup>(R.id.radioMode)
        rg.check(
            when (Prefs.mode(sp)) {
                Prefs.MODE_OVERLAY -> R.id.modeOverlay
                Prefs.MODE_A11Y -> R.id.modeA11y
                else -> R.id.modeAuto
            }
        )
        rg.setOnCheckedChangeListener { _, id ->
            val m = when (id) {
                R.id.modeOverlay -> Prefs.MODE_OVERLAY
                R.id.modeA11y -> Prefs.MODE_A11Y
                else -> Prefs.MODE_AUTO
            }
            sp.edit()
                .putInt(Prefs.KEY_MODE, m)
                .putBoolean(Prefs.KEY_OVERLAY_FAILED, false)
                .apply()
            reconcile()
            refresh()
        }

        bindSeek(R.id.seekSens, Prefs.KEY_SENS, Prefs.DEFAULT_SENS)
        bindSeek(R.id.seekShock, Prefs.KEY_SHOCK, Prefs.DEFAULT_SHOCK)
        bindSeek(R.id.seekSize, Prefs.KEY_SIZE, Prefs.DEFAULT_SIZE)
        bindSeek(R.id.seekDensity, Prefs.KEY_DENSITY, Prefs.DEFAULT_DENSITY)
    }

    private fun bindSeek(id: Int, key: String, default: Int) {
        val sp = Prefs.of(this)
        val seek = findViewById<SeekBar>(id)
        seek.progress = sp.getInt(key, default)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) sp.edit().putInt(key, progress).apply()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    /** Hitung ulang kondisi semua service dan jalankan OverlayService bila perlu. */
    private fun reconcile() {
        Prefs.poke(this)
        if (Prefs.wantOverlay(this)) {
            startForegroundService(
                Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        reconcile()
        refresh()
    }

    private fun a11yActive(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    private fun refresh() {
        val sp = Prefs.of(this)
        val enabled = Prefs.enabled(sp)
        val permitted = Settings.canDrawOverlays(this)
        val a11y = a11yActive()

        val engine = when {
            !enabled -> R.string.engine_idle
            Prefs.wantOverlay(this) -> R.string.engine_overlay
            Prefs.wantA11y(this) -> if (a11y) R.string.engine_a11y else R.string.engine_wait_a11y
            else -> R.string.engine_none
        }

        val lines = mutableListOf(
            getString(if (permitted) R.string.perm_ok else R.string.perm_no),
            getString(if (a11y) R.string.a11y_on else R.string.a11y_off),
            getString(engine)
        )
        if (Prefs.overlayFailed(sp)) lines.add(getString(R.string.engine_failed))
        status.text = lines.joinToString("\n")

        btnToggle.setText(if (enabled) R.string.btn_stop else R.string.btn_start)
    }
}
