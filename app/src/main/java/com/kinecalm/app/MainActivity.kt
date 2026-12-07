package com.kinecalm.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val sp = Prefs.sp(this)

        status = findViewById(R.id.status)

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }

        val sw = findViewById<Switch>(R.id.switchEnabled)
        sw.isChecked = sp.getBoolean(Prefs.KEY_ENABLED, true)
        sw.setOnCheckedChangeListener { _, checked ->
            sp.edit().putBoolean(Prefs.KEY_ENABLED, checked).apply()
        }

        bindSeek(R.id.seekSens, Prefs.KEY_SENS, Prefs.DEFAULT_SENS)
        bindSeek(R.id.seekSize, Prefs.KEY_SIZE, Prefs.DEFAULT_SIZE)
    }

    private fun bindSeek(id: Int, key: String, default: Int) {
        val sp = Prefs.sp(this)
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

    override fun onResume() {
        super.onResume()
        val am = getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        val active = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
        status.setText(if (active) R.string.status_on else R.string.status_off)
    }
}
