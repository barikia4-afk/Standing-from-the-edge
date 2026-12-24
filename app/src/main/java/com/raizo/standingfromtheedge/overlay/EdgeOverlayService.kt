package com.raizo.standingfromtheedge.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.ServiceCompat
import com.raizo.standingfromtheedge.App
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.ui.MainActivity

/**
 * Foreground service that keeps the edge handles and pie menus alive.
 * Uses the Android 14+ specialUse foreground service type, with Stop and
 * Pause/Resume actions in its persistent notification.
 */
class EdgeOverlayService : Service() {
    private var isPaused = false

    override fun onCreate() {
        super.onCreate()
        OverlayController.attach(application)
        RuntimeContext.orientation = resources.configuration.orientation
        RuntimeContext.notifyChanged()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPaused = true
                OverlayController.pause()
                promoteToForeground()
                return START_STICKY
            }
            ACTION_RESUME -> {
                isPaused = false
                OverlayController.resume()
                promoteToForeground()
                return START_STICKY
            }
        }

        val settings = SettingsStore.get().settings
        val permitted = runCatching { Settings.canDrawOverlays(this) }.getOrDefault(false)
        if (!settings.masterEnabled || !permitted) {
            // Never keep an empty foreground service when the overlay cannot be shown.
            OverlayController.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        isPaused = false
        promoteToForeground()
        OverlayController.start()
        return START_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this, NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            // Android can deny foreground service start from the background.
            OverlayController.stop()
            stopSelf()
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, EdgeOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 3,
            Intent(this, EdgeOverlayService::class.java)
                .setAction(if (isPaused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, App.OVERLAY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_edge)
            .setContentTitle(
                getString(if (isPaused) R.string.overlay_paused_title else R.string.overlay_notification_title)
            )
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(openApp)
            .addAction(0, getString(if (isPaused) R.string.action_resume else R.string.action_pause), pauseIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        RuntimeContext.orientation = newConfig.orientation
        RuntimeContext.notifyChanged()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        OverlayController.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.raizo.standingfromtheedge.overlay.STOP"
        const val ACTION_PAUSE = "com.raizo.standingfromtheedge.overlay.PAUSE"
        const val ACTION_RESUME = "com.raizo.standingfromtheedge.overlay.RESUME"
        private const val NOTIFICATION_ID = 7301

        fun start(context: Context) {
            val intent = Intent(context, EdgeOverlayService::class.java)
            runCatching { context.startForegroundService(intent) }
        }
    }
}

/** Restores the overlay after boot where Android permits background starts. */
class BootCompletedReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val settings = SettingsStore.get()
        if (!settings.settings.masterEnabled) return
        if (!runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)) return
        runCatching { EdgeOverlayService.start(context) }.onFailure {
            notifyManualRestart(context)
        }
    }

    private fun notifyManualRestart(context: Context) {
        val open = PendingIntent.getActivity(
            context, 4, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = Notification.Builder(context, App.OVERLAY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_edge)
            .setContentTitle(context.getString(R.string.overlay_notification_title))
            .setContentText(context.getString(R.string.overlay_channel_desc))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .notify(7302, notification)
        }
    }
}
