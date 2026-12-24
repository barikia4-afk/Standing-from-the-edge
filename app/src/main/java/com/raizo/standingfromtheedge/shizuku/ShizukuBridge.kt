package com.raizo.standingfromtheedge.shizuku

import android.content.Context
import android.content.pm.PackageManager
import com.raizo.standingfromtheedge.R
import rikka.shizuku.Shizuku
import rikka.sui.Sui

/**
 * Reads the Shizuku/Sui state without locking to a particular manager version or
 * target application. Four distinct states are reported to the permission screen.
 */
object ShizukuBridge {
    enum class Status { NOT_INSTALLED, NOT_RUNNING, DENIED, GRANTED, DISCONNECTED }

    private const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 7421

    private var permissionResultListener: Shizuku.OnRequestPermissionResultListener? = null
    private var binderDeadListener: Shizuku.OnBinderDeadListener? = null
    private var binderReceivedListener: Shizuku.OnBinderReceivedListener? = null
    private val stateListeners = mutableListOf<(Status) -> Unit>()
    @Volatile
    private var lastStatus: Status = Status.NOT_INSTALLED

    /** Initializes optional Sui support (no-op when Sui is not installed). */
    fun initSui(context: Context) {
        runCatching { Sui.init(context.packageName) }
    }

    fun status(context: Context): Status {
        val installed = runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_MANAGER_PACKAGE, 0)
        }.isSuccess
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        return when {
            !alive && !installed -> Status.NOT_INSTALLED
            !alive -> Status.NOT_RUNNING
            runCatching { Shizuku.checkSelfPermission() }.getOrDefault(PackageManager.PERMISSION_DENIED) !=
                PackageManager.PERMISSION_GRANTED -> Status.DENIED
            else -> Status.GRANTED
        }
    }

    fun statusText(context: Context, status: Status = status(context)): String = when (status) {
        Status.NOT_INSTALLED -> context.getString(R.string.shizuku_not_installed)
        Status.NOT_RUNNING -> context.getString(R.string.shizuku_not_running)
        Status.DENIED -> context.getString(R.string.shizuku_denied)
        Status.GRANTED -> context.getString(R.string.shizuku_granted)
        Status.DISCONNECTED -> context.getString(R.string.shizuku_disconnected)
    }

    fun requestPermission() {
        if (runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            runCatching { Shizuku.requestPermission(REQUEST_CODE) }
        }
    }

    /** Starts observing binder and permission changes; safe to call multiple times. */
    fun startWatching(context: Context) {
        lastStatus = status(context)
        if (permissionResultListener == null) {
            permissionResultListener = Shizuku.OnRequestPermissionResultListener { code, result ->
                if (code == REQUEST_CODE) emit(status(context))
            }
            runCatching { permissionResultListener?.let { Shizuku.addRequestPermissionResultListener(it) } }
        }
        if (binderDeadListener == null) {
            binderDeadListener = Shizuku.OnBinderDeadListener { emit(Status.DISCONNECTED) }
            runCatching { binderDeadListener?.let { Shizuku.addBinderDeadListener(it) } }
        }
        if (binderReceivedListener == null) {
            binderReceivedListener = Shizuku.OnBinderReceivedListener { emit(status(context)) }
            runCatching { binderReceivedListener?.let { Shizuku.addBinderReceivedListenerSticky(it) } }
        }
    }

    fun addStateListener(listener: (Status) -> Unit) {
        stateListeners.add(listener)
        listener(lastStatus)
    }

    fun removeStateListener(listener: (Status) -> Unit) {
        stateListeners.remove(listener)
    }

    fun emit(status: Status) {
        lastStatus = status
        stateListeners.toList().forEach { runCatching { it(status) } }
    }
}
