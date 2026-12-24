package com.raizo.standingfromtheedge.launcher

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.settings.SettingsStore

/** Activity launched from the App launcher slice so the app list works from an overlay. */
class AppPickerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apps = AppLauncher.installedApps(this)
        if (apps.isEmpty()) {
            Toast.makeText(this, R.string.no_apps_found, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val labels = apps.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.pick_app)
            .setItems(labels) { _, which ->
                val mode = SettingsStore.get().settings.launcherMode
                AppLauncher.launch(this, apps[which].packageName, mode)
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
