package com.raizo.standingfromtheedge.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.raizo.standingfromtheedge.App
import com.raizo.standingfromtheedge.R

/**
 * Computes live permission status for the Home checklist and supplies the
 * Android Settings intent that fixes each missing permission.
 */
class PermissionState(private val context: Context) {
    enum class Key { OVERLAY, ACCESSIBILITY, NOTIFICATIONS, BATTERY }

    data class Item(
        val key: Key,
        val title: String,
        val description: String,
        val granted: Boolean,
        val fixIntent: Intent?
    )

    fun overlayGranted(): Boolean = Settings.canDrawOverlays(context)

    fun accessibilityGranted(): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrDefault(null) ?: return false
        val expected = "${context.packageName}/${SERVICE_ACCESSIBILITY}"
        val short = "${context.packageName}/.accessibility.EdgeAccessibilityService"
        return enabled.split(':').any { it.equals(expected, true) || it.equals(short, true) }
    }

    fun notificationsGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun batteryExempt(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun items(): List<Item> {
        val pkg = context.packageName
        return listOf(
            Item(
                Key.OVERLAY,
                context.getString(R.string.perm_overlay),
                context.getString(R.string.perm_overlay_desc),
                overlayGranted(),
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))
            ),
            Item(
                Key.ACCESSIBILITY,
                context.getString(R.string.perm_accessibility),
                context.getString(R.string.perm_accessibility_desc),
                accessibilityGranted(),
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            ),
            Item(
                Key.NOTIFICATIONS,
                context.getString(R.string.perm_notifications),
                context.getString(R.string.perm_notifications_desc),
                notificationsGranted(),
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    putExtra(Settings.EXTRA_CHANNEL_ID, App.OVERLAY_CHANNEL_ID)
                }
            ),
            Item(
                Key.BATTERY,
                context.getString(R.string.perm_battery),
                context.getString(R.string.perm_battery_desc),
                batteryExempt(),
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
            )
        )
    }

    fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    companion object {
        const val SERVICE_ACCESSIBILITY = "com.raizo.standingfromtheedge.accessibility.EdgeAccessibilityService"
    }
}
