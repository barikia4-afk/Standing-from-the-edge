package com.raizo.standingfromtheedge.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import com.raizo.standingfromtheedge.BuildConfig
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.settings.Actions
import rikka.shizuku.Shizuku
import rikka.sui.Sui
import java.util.concurrent.Executors

/**
 * Reads the Shizuku/Sui state without locking to a particular manager version or
 * target application, binds the generic CoreUserService when granted, and
 * exposes real mouse/keyboard/shell operations from the shell-identity process.
 */
object ShizukuBridge {
    enum class Status { NOT_INSTALLED, NOT_RUNNING, DENIED, GRANTED, DISCONNECTED }

    private const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 7421
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var permissionResultListener: Shizuku.OnRequestPermissionResultListener? = null
    private var binderDeadListener: Shizuku.OnBinderDeadListener? = null
    private var binderReceivedListener: Shizuku.OnBinderReceivedListener? = null
    private val stateListeners = mutableListOf<(Status) -> Unit>()
    private var userService: ICoreService? = null
    private var serviceArgs: Shizuku.UserServiceArgs? = null
    private var serviceConnection: ServiceConnection? = null
    private var disconnectedAfterDeath = false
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
        if (!alive) {
            return when {
                !installed -> Status.NOT_INSTALLED
                disconnectedAfterDeath -> Status.DISCONNECTED
                else -> Status.NOT_RUNNING
            }
        }
        disconnectedAfterDeath = false
        val granted = runCatching { Shizuku.checkSelfPermission() }
            .getOrDefault(PackageManager.PERMISSION_DENIED) == PackageManager.PERMISSION_GRANTED
        return if (granted) Status.GRANTED else Status.DENIED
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
            permissionResultListener = Shizuku.OnRequestPermissionResultListener { code, _ ->
                if (code == REQUEST_CODE) emit(status(context))
            }
            runCatching { permissionResultListener?.let { Shizuku.addRequestPermissionResultListener(it) } }
        }
        if (binderDeadListener == null) {
            binderDeadListener = Shizuku.OnBinderDeadListener {
                userService = null
                disconnectedAfterDeath = true
                emit(Status.DISCONNECTED)
            }
            runCatching { binderDeadListener?.let { Shizuku.addBinderDeadListener(it) } }
        }
        if (binderReceivedListener == null) {
            binderReceivedListener = Shizuku.OnBinderReceivedListener {
                disconnectedAfterDeath = false
                emit(status(context))
            }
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

    fun isReady(): Boolean = userService != null && runCatching {
        userService?.asBinder()?.isBinderAlive == true
    }.getOrDefault(false)

    /** Binds the generic user service in Shizuku's privileged process. */
    fun startUserService(context: Context) {
        if (status(context) != Status.GRANTED) return
        if (isReady()) return
        mainHandler.post {
            if (isReady()) return@post
            val args = Shizuku.UserServiceArgs(
                ComponentName(context, CoreUserService::class.java)
            )
                .daemon(false)
                .processNameSuffix("privileged")
                .debuggable(BuildConfig.DEBUG)
                .version(1)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    userService = runCatching { ICoreService.Stub.asInterface(binder) }.getOrNull()
                    if (userService != null) {
                        disconnectedAfterDeath = false
                        emit(Status.GRANTED)
                    } else {
                        emit(Status.DISCONNECTED)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    userService = null
                    disconnectedAfterDeath = true
                    emit(Status.DISCONNECTED)
                }
            }
            serviceArgs = args
            serviceConnection = conn
            runCatching { Shizuku.bindUserService(args, conn) }
                .onFailure { emit(Status.DISCONNECTED) }
        }
    }

    fun stopUserService() {
        mainHandler.post {
            val args = serviceArgs
            val conn = serviceConnection
            if (args != null && conn != null) {
                runCatching { Shizuku.unbindUserService(args, conn, true) }
            }
            userService = null
            serviceArgs = null
            serviceConnection = null
        }
    }

    fun injectMouse(action: Int, x: Float, y: Float, buttons: Int): Boolean =
        callPrivileged { it.injectMouse(action, x, y, buttons) }

    fun clickAt(x: Float, y: Float): Boolean = callPrivileged { it.clickAt(x, y) }

    fun injectScroll(x: Float, y: Float, deltaY: Float): Boolean =
        callPrivileged { it.injectScroll(x, y, deltaY) }

    fun injectKey(keyCode: Int): Boolean = callPrivileged { it.injectKey(keyCode) }

    fun runShell(command: String): Boolean = callPrivileged { it.runShell(command) }

    fun takeScreenshot(): Boolean = callPrivileged { it.takeScreenshot() }

    /** Generic system action fallback when Accessibility cannot act on a screen. */
    fun performSystemAction(actionId: String): Boolean {
        if (!isReady()) return false
        return when (actionId) {
            Actions.BACK -> injectKey(KeyEvent.KEYCODE_BACK)
            Actions.HOME -> injectKey(KeyEvent.KEYCODE_HOME)
            Actions.RECENTS -> injectKey(KeyEvent.KEYCODE_APP_SWITCH)
            Actions.LOCK -> injectKey(KeyEvent.KEYCODE_POWER)
            Actions.NOTIFICATIONS -> runShell("cmd statusbar expand-notifications")
            Actions.QUICK_SETTINGS -> runShell("cmd statusbar expand-settings")
            Actions.SCREENSHOT -> takeScreenshot()
            else -> false
        }
    }

    private inline fun callPrivileged(crossinline block: (ICoreService) -> Boolean): Boolean {
        val service = userService ?: return false
        return runCatching {
            var result = false
            val done = java.util.concurrent.CountDownLatch(1)
            executor.execute {
                result = runCatching { block(service) }.getOrDefault(false)
                done.countDown()
            }
            done.await(3, java.util.concurrent.TimeUnit.SECONDS)
            result
        }.getOrElse {
            userService = null
            disconnectedAfterDeath = true
            emit(Status.DISCONNECTED)
            false
        }
    }
}
