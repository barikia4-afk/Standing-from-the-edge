package com.raizo.standingfromtheedge.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.provider.Settings
import android.widget.Toast
import com.raizo.standingfromtheedge.R

/** Resolves launchable apps and opens them in normal, split or freeform mode. */
object AppLauncher {
    data class AppEntry(val packageName: String, val label: String)

    /** Uses the queries launcher intent declared in the manifest. */
    fun installedApps(context: Context): List<AppEntry> {
        val resolve = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        return resolve
            .map { info ->
                val label = runCatching { info.loadLabel(context.packageManager)?.toString() }
                    .getOrNull() ?: info.activityInfo.packageName
                AppEntry(info.activityInfo.packageName, label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    /** Launches one app with the selected windowing mode and an honest fallback. */
    fun launch(context: Context, packageName: String, mode: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: run {
            Toast.makeText(context, "App could not be launched", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            when (mode) {
                "split" -> {
                    // LAUNCH_ADJACENT requests the adjacent split pane. On phones
                    // not currently in split screen Android falls back to normal.
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
                    context.startActivity(intent)
                }
                "freeform" -> {
                    if (!freeformSupported(context)) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        Toast.makeText(context, R.string.toast_freeform_unavailable, Toast.LENGTH_LONG).show()
                        return
                    }
                    val dm = context.resources.displayMetrics
                    val bounds = Rect(
                        (dm.widthPixels * 0.08f).toInt(),
                        (dm.heightPixels * 0.08f).toInt(),
                        (dm.widthPixels * 0.92f).toInt(),
                        (dm.heightPixels * 0.78f).toInt()
                    )
                    val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent, options.toBundle())
                }
                else -> {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            }
        } catch (_: Exception) {
            Toast.makeText(context, "App could not be launched", Toast.LENGTH_SHORT).show()
        }
    }

    private fun freeformSupported(context: Context): Boolean {
        val feature = runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        }.getOrDefault(false)
        val developerOption = runCatching {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        }.getOrDefault(false)
        return feature || developerOption
    }
}
