package com.raizo.standingfromtheedge

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.content.Intent
import com.raizo.standingfromtheedge.ai.AiClient
import com.raizo.standingfromtheedge.ai.AiPreviewActivity
import com.raizo.standingfromtheedge.launcher.AppPickerActivity
import com.raizo.standingfromtheedge.overlay.CursorController
import com.raizo.standingfromtheedge.overlay.FeatureHooks
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.shizuku.ShizukuBridge

/** Application entry point: initializes settings, the notification channel and Shizuku hooks. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        SettingsStore.init(this)
        CursorController.attach(this)
        installFeatureHooks()
        createOverlayChannel()

        // Sui is an optional root backend for the Shizuku API. Initializing it is a
        // no-op when Sui is absent, and keeps the bridge generic across backends.
        runCatching { ShizukuBridge.initSui(this) }
    }

    private fun installFeatureHooks() {
        // Activity-backed pickers are required because overlay touches are
        // dispatched from the Application context, not from an Activity.
        FeatureHooks.appLauncher = { context ->
            runCatching {
                context.startActivity(
                    Intent(context, AppPickerActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        FeatureHooks.aiAction = { context, actionId ->
            if (!AiClient.isConfigured(SettingsStore.get())) {
                android.widget.Toast.makeText(
                    context, R.string.ai_config_missing, android.widget.Toast.LENGTH_LONG
                ).show()
            } else {
                runCatching { AiPreviewActivity.launchFromOverlay(context, actionId) }
            }
        }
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
