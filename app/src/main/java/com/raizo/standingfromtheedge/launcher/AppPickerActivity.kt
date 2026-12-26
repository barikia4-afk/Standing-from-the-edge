package com.raizo.standingfromtheedge.launcher

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.settings.SettingsStore

/**
 * Activity launched from the App launcher slice so the app list works from an
 * overlay. Shows every launchable app with its icon and a live search field.
 */
class AppPickerActivity : Activity() {
    private var apps: List<AppLauncher.AppEntry> = emptyList()
    private var visible: List<AppLauncher.AppEntry> = emptyList()
    private lateinit var adapter: AppListAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apps = AppLauncher.installedApps(this)
        if (apps.isEmpty()) {
            Toast.makeText(this, R.string.no_apps_found, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        visible = apps

        val search = EditText(this).apply {
            hint = getString(R.string.pick_app_search)
            isSingleLine = true
            setPadding(24, 16, 24, 16)
        }
        val list = ListView(this)
        adapter = AppListAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val entry = visible[position]
            val mode = SettingsStore.get().settings.launcherMode
            AppLauncher.launch(this, entry.packageName, mode)
            finish()
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(list, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim()?.lowercase() ?: ""
                visible = if (query.isEmpty()) {
                    apps
                } else {
                    apps.filter { it.label.lowercase().contains(query) }
                }
                adapter.notifyDataSetChanged()
            }
        })
    }

    /** One row: app icon on the left, single-line label on the right. */
    private inner class AppListAdapter : BaseAdapter() {
        override fun getCount(): Int = visible.size
        override fun getItem(position: Int): Any = visible[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val entry = visible[position]
            val row = convertView as? LinearLayout ?: LinearLayout(this@AppPickerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 14, 24, 14)
                addView(ImageView(this@AppPickerActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(72, 72)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })
                addView(TextView(this@AppPickerActivity).apply {
                    textSize = 15f
                    setPadding(20, 0, 0, 0)
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            val icon = row.getChildAt(0) as ImageView
            val label = row.getChildAt(1) as TextView
            label.text = entry.label
            val appIcon = runCatching { packageManager.getApplicationIcon(entry.packageName) }
                .getOrNull() ?: getDrawable(android.R.drawable.sym_def_app_icon)
            icon.setImageDrawable(appIcon)
            return row
        }
    }
}
