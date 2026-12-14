package com.kinecalm.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.view.WindowManager

/** Mesin utama: overlay "Tampil di atas aplikasi lain" (SYSTEM_ALERT_WINDOW) + foreground service. */
class OverlayService : Service() {

    private var controller: CueController? = null
    private var registered = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        reconcile()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        )
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefListener)
        registered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.of(this).edit().putBoolean(Prefs.KEY_ENABLED, false).apply()
            shutdown()
            return START_NOT_STICKY
        }
        goForeground()
        reconcile()
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val action = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notification),
            getString(R.string.notif_stop),
            stop
        ).build()
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(open)
            .addAction(action)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun reconcile() {
        if (!Prefs.wantOverlay(this)) {
            shutdown()
            return
        }
        val c = controller ?: CueController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            .also { controller = it }
        if (!c.start()) {
            val sp = Prefs.of(this)
            if (!Prefs.overlayFailed(sp)) {
                // Mode otomatis: listener Aksesibilitas akan mengambil alih
                sp.edit().putBoolean(Prefs.KEY_OVERLAY_FAILED, true).apply()
            }
            shutdown()
        }
    }

    private fun shutdown() {
        controller?.stop()
        controller = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (registered) {
            Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefListener)
            registered = false
        }
        controller?.stop()
        controller = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.kinecalm.app.START"
        const val ACTION_STOP = "com.kinecalm.app.STOP"
        private const val CHANNEL = "cue_service"
        private const val NOTIF_ID = 1
    }
}
