package com.raizo.standingfromtheedge

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.raizo.standingfromtheedge.overlay.CursorController
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.shizuku.ShizukuBridge

/** Application entry point: initializes settings, the notification channel and Shizuku hooks. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        SettingsStore.init(this)
        CursorController.attach(this)
        createOverlayChannel()

        // Sui is an optional root backend for the Shizuku API. Initializing it is a
        // no-op when Sui is absent, and keeps the bridge generic across backends.
        runCatching { ShizukuBridge.initSui(this) }
    }

    private fun createOverlayChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            OVERLAY_CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.overlay_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val OVERLAY_CHANNEL_ID = "raizo_overlay_v1"

        @Volatile
        lateinit var instance: App
            private set
    }
}
