package com.raizo.standingfromtheedge.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.PermissionState
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemePalette
import com.raizo.standingfromtheedge.settings.ThemeResources
import com.raizo.standingfromtheedge.accessibility.EdgeAccessibilityService
import com.raizo.standingfromtheedge.overlay.EdgeOverlayService
import com.raizo.standingfromtheedge.overlay.FeatureHooks
import com.raizo.standingfromtheedge.overlay.HandleView
import com.raizo.standingfromtheedge.overlay.OverlayController
import com.raizo.standingfromtheedge.shizuku.ShizukuBridge

/**
 * Hosts the five configuration screens as XML views inside one Activity.
 * Each control reads and writes [SettingsStore] immediately so settings survive
 * rotation, process restart and reboot (within Android's own restrictions).
 */
class MainActivity : Activity() {
    private lateinit var store: SettingsStore
    private lateinit var permissions: PermissionState
    private val screens = mutableListOf<View>()
    private var currentTab = 0
    private var rendering = false
    private var sliceSide = SettingsStore.Side.LEFT
    private var sliceContext = SettingsStore.ContextKey.DEFAULT
    private var handleSide = SettingsStore.Side.LEFT
    private val tabButtons = mutableListOf<Button>()
    private val shizukuListener: (ShizukuBridge.Status) -> Unit = { status ->
        refreshShizuku()
        if (status == ShizukuBridge.Status.GRANTED) {
            ShizukuBridge.startUserService(applicationContext)
        } else {
            ShizukuBridge.stopUserService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val store = SettingsStore.get()
        this.store = store
        this.permissions = PermissionState(this)
        setTheme(themeFor(store.settings.themePreset))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        OverlayController.attach(application)
        ShizukuBridge.startWatching(applicationContext)
        installFeatureHooks()
        if (savedInstanceState != null) currentTab = savedInstanceState.getInt(KEY_TAB, 0)

        buildScreens()
        wireMasterAndTabs()
        wireHome()
        wireSlices()
        wireLook()
        wireHandle()
        wireSettings()
        // Register AFTER the screens exist: addStateListener calls the listener
        // immediately, and the listener writes into views inside screen_home.
        // Registering earlier crashed the app on every launch with a NullPointerException.
        ShizukuBridge.addStateListener(shizukuListener)
        refreshAll()
        switchTab(currentTab)

        // Ask for notification permission once on Android 13+ so the foreground
        // service can display its required notification.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !permissions.notificationsGranted()
        ) {
            runCatching {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQUEST_NOTIFICATIONS
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.emit(ShizukuBridge.status(this))
        syncOverlayService()
        refreshAll()
    }

    private fun syncOverlayService() {
        if (store.settings.masterEnabled && permissions.overlayGranted()) {
            EdgeOverlayService.start(this)
        } else {
            OverlayController.stop()
            runCatching { stopService(Intent(this, EdgeOverlayService::class.java)) }
        }
    }

    private fun installFeatureHooks() {
        FeatureHooks.systemAction = { context, actionId ->
            val byAccessibility = EdgeAccessibilityService.instance?.performAction(actionId) == true
            val done = byAccessibility || ShizukuBridge.performSystemAction(actionId)
            if (!done) {
                val message = if (ShizukuBridge.isReady() &&
                    (actionId == Actions.SCREENSHOT || actionId == Actions.LOCK)
                ) R.string.toast_restricted_screen else R.string.toast_no_accessibility
                Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        ShizukuBridge.removeStateListener(shizukuListener)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissionsArray: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissionsArray, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) refreshHome()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri = data.data ?: return
        try {
            when (requestCode) {
                REQUEST_BACKUP -> contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(store.exportBackup().toByteArray(Charsets.UTF_8))
                    toast("Settings backed up")
                }
                REQUEST_RESTORE -> contentResolver.openInputStream(uri)?.use { input ->
                    val text = input.bufferedReader().use { it.readText() }
                    val error = store.importBackup(text)
                    if (error == null) {
                        toast("Settings restored")
                        setTheme(themeFor(store.settings.themePreset))
                        recreate()
                    } else toast(error)
                }
            }
        } catch (e: Exception) {
            toast("File operation failed: ${e.message}")
        }
    }

    private fun buildScreens() {
        val container = findViewById<ViewGroup>(R.id.screenContainer)
        val layouts = intArrayOf(
            R.layout.screen_home, R.layout.screen_slices, R.layout.screen_look,
            R.layout.screen_handle, R.layout.screen_settings
        )
        for (id in layouts) {
            val view = layoutInflater.inflate(id, container, false)
            screens.add(view)
            container.addView(view)
        }
    }

    private fun wireMasterAndTabs() {
        val master = findViewById<Switch>(R.id.masterSwitch)
        master.setOnCheckedChangeListener { _, checked ->
            if (rendering) return@setOnCheckedChangeListener
            store.settings.masterEnabled = checked
            store.save()
            syncOverlayService()
        }

        tabButtons.clear()
        tabButtons.add(findViewById(R.id.tabHome))
        tabButtons.add(findViewById(R.id.tabSlices))
        tabButtons.add(findViewById(R.id.tabLook))
        tabButtons.add(findViewById(R.id.tabHandle))
        tabButtons.add(findViewById(R.id.tabSettings))
        tabButtons.forEachIndexed { index, button ->
            button.setOnClickListener { switchTab(index) }
        }
    }

    private fun switchTab(index: Int) {
        currentTab = index
        screens.forEachIndexed { i, view -> view.visibility = if (i == index) View.VISIBLE else View.GONE }
        tabButtons.forEachIndexed { i, button -> button.alpha = if (i == index) 1f else 0.55f }
        refreshAll()
    }

    private fun refreshAll() {
        rendering = true
        try {
            findViewById<Switch>(R.id.masterSwitch).isChecked = store.settings.masterEnabled
            refreshHome()
            refreshSlices()
            refreshLook()
            refreshHandle()
            refreshSettings()
        } finally {
            rendering = false
        }
    }

    // ----------------------------------------------------------------- Home

    private fun wireHome() {
        findViewById<Button>(R.id.shizukuGrant).setOnClickListener {
            ShizukuBridge.requestPermission()
            refreshShizuku()
        }
        findViewById<Button>(R.id.shizukuOpen).setOnClickListener {
            val launch = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (launch != null) startActivity(launch)
            else toast("Shizuku manager is not installed")
        }
        findViewById<Button>(R.id.openAppDetails).setOnClickListener {
            runCatching { startActivity(permissions.appDetailsIntent()) }
        }
        findViewById<Button>(R.id.openA11y).setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .onFailure { toast("Could not open Android settings") }
        }
        findViewById<Button>(R.id.testButton).setOnClickListener { runSelfTest() }
    }

    private fun refreshHome() {
        refreshShizuku()
        val a11yOn = permissions.accessibilityGranted()
        findViewById<TextView>(R.id.a11yState)?.apply {
            text = getString(if (a11yOn) R.string.a11y_on else R.string.a11y_off)
            setTextColor(themeColor(if (a11yOn) R.attr.raizoAccent else R.attr.raizoMuted))
        }
        val list = findViewById<LinearLayout>(R.id.permissionList)
        list.removeAllViews()
        for (item in permissions.items()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(this).apply {
                text = item.title
                textSize = 14f
                setTextColor(themeColor(R.attr.raizoText))
            })
            info.addView(TextView(this).apply {
                text = item.description
                textSize = 11.5f
                setTextColor(themeColor(R.attr.raizoMuted))
            })
            row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            if (item.granted) {
                row.addView(TextView(this).apply {
                    text = getString(R.string.perm_ok)
                    textSize = 12f
                    setTextColor(themeColor(R.attr.raizoAccent))
                })
            } else {
                row.addView(Button(this).apply {
                    text = getString(R.string.perm_fix)
                    textSize = 12f
                    isAllCaps = false
                    setTextColor(themeColor(R.attr.raizoSurface))
                    background = themeDrawable(R.attr.raizoButtonDrawable)
                    setOnClickListener {
                        if (item.fixIntent != null) {
                            runCatching { startActivity(item.fixIntent) }
                                .onFailure { toast("Could not open Android settings") }
                        }
                    }
                })
            }
            list.addView(row)
        }
    }

    private fun refreshShizuku() {
        val status = ShizukuBridge.status(this)
        // Null-safe: these views live in screen_home and may not exist yet if a
        // Shizuku callback arrives before the screens are built.
        findViewById<TextView>(R.id.shizukuStatus)?.text = ShizukuBridge.statusText(this, status)
        findViewById<Button>(R.id.shizukuGrant)?.isEnabled = status == ShizukuBridge.Status.DENIED
    }

    private fun runSelfTest() {
        val s = store.settings
        val lines = listOf(
            "Master switch: ${if (s.masterEnabled) "ON" else "OFF"}",
            "Overlay service: ${if (OverlayController.isRunning()) "running" else "stopped"}",
            "Overlay permission: ${if (permissions.overlayGranted()) "granted" else "missing"}",
            "Accessibility service: ${if (permissions.accessibilityGranted()) "connected" else "not enabled"}",
            "Notification permission: ${if (permissions.notificationsGranted()) "granted" else "missing"}",
            "Battery exception: ${if (permissions.batteryExempt()) "enabled" else "recommended"}",
            "Shizuku: ${ShizukuBridge.statusText(this)}",
            "Shizuku user service: ${if (ShizukuBridge.isReady()) "bound" else "not bound"}"
        )
        findViewById<TextView>(R.id.testResult).text =
            getString(R.string.self_test_prefix) + "\n" + lines.joinToString("\n")
    }

    // --------------------------------------------------------------- Slices

    private fun wireSlices() {
        findViewById<Button>(R.id.sideLeft).setOnClickListener {
            sliceSide = SettingsStore.Side.LEFT; refreshSlices()
        }
        findViewById<Button>(R.id.sideRight).setOnClickListener {
            sliceSide = SettingsStore.Side.RIGHT; refreshSlices()
        }
        findViewById<Button>(R.id.ctxDefault).setOnClickListener {
            sliceContext = SettingsStore.ContextKey.DEFAULT; refreshSlices()
        }
        findViewById<Button>(R.id.ctxLandscape).setOnClickListener {
            sliceContext = SettingsStore.ContextKey.LANDSCAPE; refreshSlices()
        }
        findViewById<Button>(R.id.ctxKeyboard).setOnClickListener {
            sliceContext = SettingsStore.ContextKey.KEYBOARD; refreshSlices()
        }
        findViewById<Button>(R.id.ctxApps).setOnClickListener {
            sliceContext = SettingsStore.ContextKey.APPS; refreshSlices()
        }
        findViewById<Button>(R.id.innerColorPick).setOnClickListener {
            showColorPicker(store.pieConfig(sliceSide, sliceContext).innerColor) { color ->
                store.pieConfig(sliceSide, sliceContext).innerColor = color
                store.save()
                refreshSlices()
            }
        }
        findViewById<Button>(R.id.addSlice).setOnClickListener { showAddSliceDialog() }
        findViewById<Button>(R.id.resetSlices).setOnClickListener {
            val pie = store.pieConfig(sliceSide, sliceContext)
            pie.slices = Actions.defaultSlices(sliceSide)
            pie.innerColor = SettingsStore.DEFAULT_INNER_COLOR
            store.save()
            refreshSlices()
        }
        findViewById<Button>(R.id.chooseContextApps).setOnClickListener { showContextAppsDialog() }
    }

    private fun refreshSlices() {
        val sideButtons = mapOf(
            SettingsStore.Side.LEFT to R.id.sideLeft,
            SettingsStore.Side.RIGHT to R.id.sideRight
        )
        val ctxButtons = mapOf(
            SettingsStore.ContextKey.DEFAULT to R.id.ctxDefault,
            SettingsStore.ContextKey.LANDSCAPE to R.id.ctxLandscape,
            SettingsStore.ContextKey.KEYBOARD to R.id.ctxKeyboard,
            SettingsStore.ContextKey.APPS to R.id.ctxApps
        )
        sideButtons.forEach { (k, id) -> findViewById<Button>(id).alpha = if (k == sliceSide) 1f else 0.55f }
        ctxButtons.forEach { (k, id) -> findViewById<Button>(id).alpha = if (k == sliceContext) 1f else 0.55f }

        val pie = store.pieConfig(sliceSide, sliceContext)
        findViewById<View>(R.id.innerColorSwatch).setBackgroundColor(pie.innerColor)
        val list = findViewById<LinearLayout>(R.id.sliceList)
        list.removeAllViews()

        pie.slices.forEachIndexed { index, id ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 4, 0, 4)
            }
            row.addView(TextView(this).apply {
                text = "${index + 1}. ${Actions.label(id)}"
                textSize = 13.5f
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(themeColor(R.attr.raizoText))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(smallArrow("^") {
                if (index > 0) {
                    java.util.Collections.swap(pie.slices, index, index - 1)
                    store.save(); refreshSlices()
                }
            })
            row.addView(smallArrow("v") {
                if (index < pie.slices.size - 1) {
                    java.util.Collections.swap(pie.slices, index, index + 1)
                    store.save(); refreshSlices()
                }
            })
            row.addView(smallArrow("x") {
                pie.slices.removeAt(index)
                store.save(); refreshSlices()
            })
            list.addView(row)
        }
        findViewById<Button>(R.id.chooseContextApps).alpha =
            if (sliceContext == SettingsStore.ContextKey.APPS) 1f else 0.55f
    }

    private fun smallArrow(symbol: String, click: () -> Unit): Button =
        Button(this).apply {
            text = symbol
            textSize = 10.5f
            isAllCaps = false
            minimumWidth = 30
            minimumHeight = 28
            setPadding(4, 0, 4, 0)
            setTextColor(themeColor(R.attr.raizoSurface))
            background = themeDrawable(R.attr.raizoButtonDrawable)
            setOnClickListener { click() }
        }

    private fun showAddSliceDialog() {
        val pie = store.pieConfig(sliceSide, sliceContext)
        if (pie.slices.size >= 8) {
            toast(getString(R.string.slices_max))
            return
        }
        val available = Actions.ALL.filter { it.id !in pie.slices }
        if (available.isEmpty()) return
        val labels = available.map { "${it.group}: ${it.label}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.slices_add)
            .setItems(labels) { _, which ->
                pie.slices.add(available[which].id)
                store.save()
                refreshSlices()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showContextAppsDialog() {
        val launchable = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        val sorted = launchable
            .map { it.activityInfo.packageName to (it.loadLabel(packageManager)?.toString() ?: it.activityInfo.packageName) }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        if (sorted.isEmpty()) {
            toast(getString(R.string.no_apps_found))
            return
        }
        val names = sorted.map { it.second }.toTypedArray()
        val selected = BooleanArray(sorted.size) { idx -> sorted[idx].first in store.settings.appContextPackages }
        AlertDialog.Builder(this)
            .setTitle(R.string.slices_choose_apps)
            .setMultiChoiceItems(names, selected) { _, which, checked -> selected[which] = checked }
            .setPositiveButton(R.string.save) { _, _ ->
                store.settings.appContextPackages = sorted.filterIndexed { i, _ -> selected[i] }
                    .map { it.first }.toMutableList()
                store.save()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ----------------------------------------------------------------- Look

    private fun wireLook() {
        val themes = findViewById<LinearLayout>(R.id.themeButtons)
        themes.removeAllViews()
        ThemePalette.PRESETS.chunked(3).forEach { rowItems ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowItems.forEach { preset ->
                row.addView(Button(this).apply {
                    text = preset.name
                    textSize = 11f
                    isAllCaps = false
                    setTextColor(themeColor(R.attr.raizoSurface))
                    background = themeDrawable(R.attr.raizoButtonDrawable)
                    alpha = if (preset.id == store.settings.themePreset) 1f else 0.55f
                    setOnClickListener {
                        store.settings.themePreset = preset.id
                        store.save()
                        setTheme(themeFor(preset.id))
                        recreate()
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            themes.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        bindSeek(R.id.pieSizeSeek, 95, 230) { value ->
            store.settings.pieSizeDp = value; store.save(); refreshLook()
        }
        for (side in listOf(SettingsStore.Side.LEFT, SettingsStore.Side.RIGHT)) {
            val pickId = if (side == SettingsStore.Side.LEFT) R.id.innerLeftPick else R.id.innerRightPick
            findViewById<Button>(pickId).setOnClickListener {
                val pie = store.pieConfig(side, SettingsStore.ContextKey.DEFAULT)
                showColorPicker(pie.innerColor) { color ->
                    pie.innerColor = color
                    store.save()
                    refreshLook()
                }
            }
        }
        bindSwitch(R.id.cursorTrail) { checked ->
            store.settings.cursor.trail = checked; store.save(); refreshLook()
        }

        val colors = findViewById<LinearLayout>(R.id.cursorColors)
        colors.removeAllViews()
        val swatches = intArrayOf(
            0xFF5D4033.toInt(), 0xFFB0402A.toInt(), 0xFF2F6E8F.toInt(),
            0xFF3E7A4F.toInt(), 0xFFD9A441.toInt(), 0xFFE8E4DC.toInt()
        )
        for (color in swatches) {
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(42, 42).apply {
                    setMargins(0, 0, 10, 0)
                }
                setBackgroundColor(color)
                setOnClickListener {
                    store.settings.cursor.color = color
                    store.save()
                    refreshLook()
                }
            }
            colors.addView(swatch)
        }
    }

    private fun refreshLook() {
        if (findViewById<LinearLayout>(R.id.themeButtons).childCount == 0) wireLook()
        val s = store.settings
        findViewById<SeekBar>(R.id.pieSizeSeek).progress = s.pieSizeDp - 95
        findViewById<TextView>(R.id.pieSizeValue).text = "${s.pieSizeDp} dp"
        findViewById<Switch>(R.id.cursorTrail).isChecked = s.cursor.trail
        val leftPie = store.pieConfig(SettingsStore.Side.LEFT, SettingsStore.ContextKey.DEFAULT)
        val rightPie = store.pieConfig(SettingsStore.Side.RIGHT, SettingsStore.ContextKey.DEFAULT)
        findViewById<View>(R.id.innerLeftSwatch).setBackgroundColor(leftPie.innerColor)
        findViewById<View>(R.id.innerRightSwatch).setBackgroundColor(rightPie.innerColor)
        findViewById<PiePreviewView>(R.id.lookPreview).render(
            ThemePalette.byId(s.themePreset), rightPie.innerColor, rightPie.slices,
            s.cursor.color, s.cursor.trail
        )
    }

    // --------------------------------------------------------------- Handle

    private fun wireHandle() {
        findViewById<Button>(R.id.handleLeft).setOnClickListener {
            handleSide = SettingsStore.Side.LEFT; refreshHandle()
        }
        findViewById<Button>(R.id.handleRight).setOnClickListener {
            handleSide = SettingsStore.Side.RIGHT; refreshHandle()
        }
        val grid = findViewById<LinearLayout>(R.id.handleStyleGrid)
        grid.removeAllViews()
        HandleArt.STYLES.chunked(4).forEach { rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            rowItems.forEach { style ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setPadding(2, 4, 2, 4)
                    tag = style
                    setOnClickListener {
                        store.handleConfig(handleSide).style = style
                        store.save()
                        refreshHandle()
                    }
                }
                cell.addView(object : View(this) {
                    override fun onDraw(canvas: Canvas) {
                        HandleArt.draw(
                            canvas, style,
                            RectF(0f, 0f, width.toFloat(), height.toFloat()),
                            themeColor(R.attr.raizoAccent), themeColor(R.attr.raizoBorder)
                        )
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(44, 56)
                })
                cell.addView(TextView(this).apply {
                    text = style.replaceFirstChar { it.uppercase() }
                    textSize = 10f
                    setTextColor(themeColor(R.attr.raizoText))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            grid.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        bindSwitch(R.id.syncSizes) { checked ->
            store.settings.syncHandleSizes = checked
            store.save()
        }
        bindSeek(R.id.lengthSeek, 35, 220) { store.handleConfig(handleSide).lengthDp = it; store.save() }
        bindSeek(R.id.thicknessSeek, 5, 28) { store.handleConfig(handleSide).thicknessDp = it; store.save() }
        bindSeek(R.id.verticalSeek, 8, 92) { store.handleConfig(handleSide).verticalPosPct = it; store.save() }
        bindSeek(R.id.visibilitySeek, 15, 100) { store.handleConfig(handleSide).visibilityPct = it; store.save() }
        bindSeek(R.id.insetSeek, 12, 120) { store.handleConfig(handleSide).edgeInsetDp = it; store.save() }
        bindSwitch(R.id.aboveKeyboard) { checked ->
            store.handleConfig(handleSide).stayAboveKeyboard = checked; store.save()
        }

        val colorModes = mapOf(
            R.id.colorTheme to "theme",
            R.id.colorAccent to "accent",
            R.id.colorContrast to "contrast",
            R.id.colorCustom to "custom"
        )
        colorModes.forEach { (id, mode) ->
            findViewById<Button>(id).setOnClickListener {
                store.handleConfig(handleSide).colorMode = mode
                store.save()
                refreshHandle()
            }
        }
        findViewById<Button>(R.id.colorPick).setOnClickListener { pickHandleColor() }

        findViewById<View>(R.id.barSideLeft).setOnClickListener {
            handleSide = SettingsStore.Side.LEFT; refreshHandle()
        }
        findViewById<View>(R.id.barSideRight).setOnClickListener {
            handleSide = SettingsStore.Side.RIGHT; refreshHandle()
        }
        findViewById<View>(R.id.barPrevStyle).setOnClickListener { cycleHandleStyle(-1) }
        findViewById<View>(R.id.barNextStyle).setOnClickListener { cycleHandleStyle(1) }
        findViewById<View>(R.id.barColor).setOnClickListener { pickHandleColor() }
    }

    /** Opens the color picker and stores the result as the custom color mode. */
    private fun pickHandleColor() {
        val cfg = store.handleConfig(handleSide)
        showColorPicker(cfg.customColor) { color ->
            cfg.customColor = color
            cfg.colorMode = "custom"
            store.save()
            refreshHandle()
        }
    }

    /** Steps through the eight styles in order for the floating bar arrows. */
    private fun cycleHandleStyle(step: Int) {
        val cfg = store.handleConfig(handleSide)
        val current = HandleArt.STYLES.indexOf(cfg.style).let { if (it < 0) 0 else it }
        cfg.style = HandleArt.STYLES[(current + step + HandleArt.STYLES.size) % HandleArt.STYLES.size]
        store.save()
        refreshHandle()
    }

    private fun refreshHandle() {
        findViewById<Button>(R.id.handleLeft).alpha = if (handleSide == SettingsStore.Side.LEFT) 1f else 0.55f
        findViewById<Button>(R.id.handleRight).alpha = if (handleSide == SettingsStore.Side.RIGHT) 1f else 0.55f
        val h = store.handleConfig(handleSide)
        findViewById<Switch>(R.id.syncSizes).isChecked = store.settings.syncHandleSizes
        findViewById<SeekBar>(R.id.lengthSeek).progress = h.lengthDp - 35
        findViewById<SeekBar>(R.id.thicknessSeek).progress = h.thicknessDp - 5
        findViewById<SeekBar>(R.id.verticalSeek).progress = h.verticalPosPct - 8
        findViewById<SeekBar>(R.id.visibilitySeek).progress = h.visibilityPct - 15
        findViewById<SeekBar>(R.id.insetSeek).progress = h.edgeInsetDp - 12
        findViewById<Switch>(R.id.aboveKeyboard).isChecked = h.stayAboveKeyboard

        // Color mode buttons show which mode is active.
        val colorModes = mapOf(
            R.id.colorTheme to "theme",
            R.id.colorAccent to "accent",
            R.id.colorContrast to "contrast",
            R.id.colorCustom to "custom"
        )
        colorModes.forEach { (id, mode) ->
            findViewById<Button>(id).alpha = if (h.colorMode == mode) 1f else 0.55f
        }
        val palette = ThemePalette.byId(store.settings.themePreset)
        findViewById<View>(R.id.colorSwatch)
            .setBackgroundColor(HandleView.resolveColors(h, palette).first)

        // Style grid cells highlight the selected shape.
        val grid = findViewById<LinearLayout>(R.id.handleStyleGrid)
        for (rowIndex in 0 until grid.childCount) {
            val row = grid.getChildAt(rowIndex) as? LinearLayout ?: continue
            for (cellIndex in 0 until row.childCount) {
                val cell = row.getChildAt(cellIndex) as? LinearLayout ?: continue
                cell.alpha = if (cell.tag == h.style) 1f else 0.55f
            }
        }

        // Floating bar side icons show which side is being edited.
        findViewById<View>(R.id.barSideLeft).alpha =
            if (handleSide == SettingsStore.Side.LEFT) 1f else 0.55f
        findViewById<View>(R.id.barSideRight).alpha =
            if (handleSide == SettingsStore.Side.RIGHT) 1f else 0.55f
    }

    // ------------------------------------------------------------- Settings

    private fun wireSettings() {
        bindSeek(R.id.timeoutSeek, 2, 20) { store.settings.menuTimeoutSeconds = it; store.save() }
        bindSwitch(R.id.hapticsSwitch) { store.settings.haptics = it; store.save() }
        bindSwitch(R.id.trackpadSwitch) { store.settings.cursor.trackpadEnabled = it; store.save() }
        bindSeek(R.id.cursorSpeedSeek, 3, 30) {
            store.settings.cursor.speed = it / 10f; store.save()
        }
        bindSwitch(R.id.invertX) { store.settings.cursor.invertX = it; store.save() }
        bindSwitch(R.id.invertY) { store.settings.cursor.invertY = it; store.save() }
        bindSeek(R.id.cursorHideSeek, 1, 30) { store.settings.cursor.autoHideSeconds = it; store.save() }
        bindSwitch(R.id.realMouse) { store.settings.cursor.realMouseInjection = it; store.save() }

        val modes = findViewById<LinearLayout>(R.id.launcherModes)
        modes.removeAllViews()
        val modeNames = listOf("normal", "split", "freeform")
        for (mode in modeNames) {
            modes.addView(Button(this).apply {
                text = mode.replaceFirstChar { it.uppercase() }
                textSize = 11.5f
                isAllCaps = false
                setTextColor(themeColor(R.attr.raizoSurface))
                background = themeDrawable(R.attr.raizoButtonDrawable)
                setOnClickListener {
                    store.settings.launcherMode = mode
                    store.save()
                    refreshSettings()
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, 4, 0)
            })
        }

        findViewById<Button>(R.id.saveAi).setOnClickListener {
            val url = findViewById<EditText>(R.id.aiUrl).text.toString().trim()
            val model = findViewById<EditText>(R.id.aiModel).text.toString().trim()
            val key = findViewById<EditText>(R.id.aiKey).text.toString().trim()
            store.settings.aiBaseUrl = url
            store.settings.aiModel = model
            if (key.isNotEmpty() || findViewById<EditText>(R.id.aiKey).tag == "cleared") {
                if (!store.setApiKey(key)) {
                    toast("Android Keystore could not encrypt the API key")
                    return@setOnClickListener
                }
            }
            store.save()
            toast("AI settings saved")
        }
        findViewById<EditText>(R.id.aiKey).apply {
            setOnClickListener {
                if (tag == "placeholder") {
                    setText("")
                    tag = "cleared"
                }
            }
        }

        findViewById<Button>(R.id.backupBtn).setOnClickListener {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "standing-from-the-edge-backup.json")
            }
            runCatching { startActivityForResult(intent, REQUEST_BACKUP) }
        }
        findViewById<Button>(R.id.restoreBtn).setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
            }
            runCatching { startActivityForResult(intent, REQUEST_RESTORE) }
        }
        findViewById<Button>(R.id.resetBtn).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.settings_reset_confirm)
                .setPositiveButton(R.string.ok) { _, _ ->
                    store.resetAll()
                    setTheme(themeFor(store.settings.themePreset))
                    recreate()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun refreshSettings() {
        val s = store.settings
        findViewById<SeekBar>(R.id.timeoutSeek).progress = s.menuTimeoutSeconds - 2
        findViewById<Switch>(R.id.hapticsSwitch).isChecked = s.haptics
        findViewById<Switch>(R.id.trackpadSwitch).isChecked = s.cursor.trackpadEnabled
        findViewById<SeekBar>(R.id.cursorSpeedSeek).progress = (s.cursor.speed * 10f).toInt() - 3
        findViewById<Switch>(R.id.invertX).isChecked = s.cursor.invertX
        findViewById<Switch>(R.id.invertY).isChecked = s.cursor.invertY
        findViewById<SeekBar>(R.id.cursorHideSeek).progress = s.cursor.autoHideSeconds - 1
        findViewById<Switch>(R.id.realMouse).isChecked = s.cursor.realMouseInjection

        val modes = findViewById<LinearLayout>(R.id.launcherModes)
        for (i in 0 until modes.childCount) {
            val btn = modes.getChildAt(i) as Button
            btn.alpha = if (btn.text.toString().lowercase() == s.launcherMode) 1f else 0.55f
        }
        findViewById<EditText>(R.id.aiUrl).setText(s.aiBaseUrl)
        findViewById<EditText>(R.id.aiModel).setText(s.aiModel)
        if (findViewById<EditText>(R.id.aiKey).text.isEmpty()) {
            // Show a non-empty placeholder only when a key exists, so the field
            // does not reveal the saved secret but indicates it is configured.
            if (store.getApiKey().isNotEmpty()) {
                findViewById<EditText>(R.id.aiKey).setText("saved-key-placeholder")
                findViewById<EditText>(R.id.aiKey).inputType =
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                findViewById<EditText>(R.id.aiKey).tag = "placeholder"
            }
        }
    }

    // -------------------------------------------------------------- Helpers

    private fun bindSeek(id: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
        findViewById<SeekBar>(id).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || rendering) return
                onChange((min + progress).coerceIn(min, max))
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    private fun bindSwitch(id: Int, onChange: (Boolean) -> Unit) {
        findViewById<Switch>(id).setOnCheckedChangeListener { _, checked ->
            if (!rendering) onChange(checked)
        }
    }

    private fun showColorPicker(initial: Int, onPick: (Int) -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 12, 20, 12)
        }
        val preview = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48)
            setBackgroundColor(initial)
        }
        panel.addView(preview)
        val seeks = mutableListOf<SeekBar>()
        val names = listOf("R", "G", "B")
        val initialParts = listOf(Color.red(initial), Color.green(initial), Color.blue(initial))
        for (i in 0..2) {
            panel.addView(TextView(this).apply { text = names[i]; textSize = 13f })
            val seek = SeekBar(this).apply {
                max = 255
                progress = initialParts[i]
            }
            seeks.add(seek)
            panel.addView(seek)
        }
        val update = {
            val color = Color.rgb(seeks[0].progress, seeks[1].progress, seeks[2].progress)
            preview.setBackgroundColor(color)
        }
        seeks.forEach { s ->
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = update()
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.color_picker_title)
            .setView(panel)
            .setPositiveButton(R.string.ok) { _, _ ->
                onPick(Color.rgb(seeks[0].progress, seeks[1].progress, seeks[2].progress))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun themeColor(attr: Int): Int {
        val arr = theme.obtainStyledAttributes(intArrayOf(attr))
        val color = arr.getColor(0, Color.WHITE)
        arr.recycle()
        return color
    }

    private fun themeDrawable(attr: Int): android.graphics.drawable.Drawable {
        val arr = theme.obtainStyledAttributes(intArrayOf(attr))
        val resId = arr.getResourceId(0, R.drawable.btn_primary)
        arr.recycle()
        return ContextCompat.getDrawable(this, resId)!!
    }

    private fun themeFor(id: String): Int = ThemeResources.forPreset(id)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val KEY_TAB = "tab"
        private const val REQUEST_NOTIFICATIONS = 4101
        private const val REQUEST_BACKUP = 4102
        private const val REQUEST_RESTORE = 4103
    }
}
