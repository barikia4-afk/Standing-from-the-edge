package com.raizo.standingfromtheedge.shizuku

import android.app.Service
import android.content.Intent
import android.hardware.input.InputManager
import android.os.IBinder
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.File

/**
 * Runs inside Shizuku's shell-identity process via Shizuku.bindUserService.
 * Shell UID is allowlisted for hidden APIs and holds INJECT_EVENTS, which
 * allows real mouse-source MotionEvent injection for Termux:X11 and VNC viewers.
 * This service is completely generic: it takes coordinates, key codes or shell
 * commands and never hardcodes a target application.
 */
class CoreUserService : Service() {
    private val binder = object : ICoreService.Stub() {
        override fun getPid(): Int = android.os.Process.myPid()

        override fun injectMouse(action: Int, x: Float, y: Float, buttons: Int): Boolean {
            return runCatching {
                val input = getSystemService(InputManager::class.java) ?: return false
                val now = SystemClock.uptimeMillis()
                val event = MotionEvent.obtain(now, now, action, x, y, 0).apply {
                    source = InputDevice.SOURCE_MOUSE
                }
                // setButtonState is a hidden MotionEvent setter; shell identity
                // is allowlisted so reflection succeeds in the UserService process.
                runCatching {
                    MotionEvent::class.java.getMethod("setButtonState", Int::class.javaPrimitiveType)
                        .invoke(event, buttons)
                }
                // InputManager.injectInputEvent is a hidden platform API. Calling it
                // by reflection is permitted only because this process runs with
                // shell identity through Shizuku; it would be blocked in the app process.
                val method = InputManager::class.java.getMethod(
                    "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType
                )
                val ok = method.invoke(input, event, 0) as Boolean
                event.recycle()
                ok
            }.getOrDefault(false)
        }

        override fun clickAt(x: Float, y: Float): Boolean {
            val press = injectMouse(MotionEvent.ACTION_BUTTON_PRESS, x, y, MotionEvent.BUTTON_PRIMARY)
            val release = injectMouse(MotionEvent.ACTION_BUTTON_RELEASE, x, y, 0)
            return press && release
        }

        override fun injectScroll(x: Float, y: Float, deltaY: Float): Boolean {
            return runCatching {
                val input = getSystemService(InputManager::class.java) ?: return false
                val now = SystemClock.uptimeMillis()
                val props = android.view.MotionEvent.PointerProperties().apply {
                    id = 0
                    // TOOL_TYPE_MOUSE is hidden in the public SDK but has value 3 on Android.
                    toolType = 3
                }
                val coords = android.view.MotionEvent.PointerCoords().apply {
                    setAxisValue(android.view.MotionEvent.AXIS_X, x)
                    setAxisValue(android.view.MotionEvent.AXIS_Y, y)
                    setAxisValue(android.view.MotionEvent.AXIS_VSCROLL, deltaY)
                }
                val event = MotionEvent.obtain(
                    now, now, MotionEvent.ACTION_SCROLL, 1,
                    arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0,
                    InputDevice.SOURCE_MOUSE, 0
                )
                val method = InputManager::class.java.getMethod(
                    "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType
                )
                val ok = method.invoke(input, event, 0) as Boolean
                event.recycle()
                ok
            }.getOrDefault(false)
        }

        override fun injectKey(keyCode: Int): Boolean {
            return runCatching {
                val input = getSystemService(InputManager::class.java) ?: return false
                val now = SystemClock.uptimeMillis()
                val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0).apply {
                    source = InputDevice.SOURCE_KEYBOARD
                }
                val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0).apply {
                    source = InputDevice.SOURCE_KEYBOARD
                }
                val method = InputManager::class.java.getMethod(
                    "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType
                )
                val a = method.invoke(input, down, 0) as Boolean
                val b = method.invoke(input, up, 0) as Boolean
                a && b
            }.getOrDefault(false)
        }

        override fun runShell(command: String): Boolean {
            return runCatching {
                val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
                // Drain both streams so a chatty command cannot block on a full pipe.
                process.inputStream.bufferedReader().use { it.readText() }
                process.errorStream.bufferedReader().use { it.readText() }
                process.waitFor() == 0
            }.getOrDefault(false)
        }

        override fun takeScreenshot(): Boolean = captureScreenshot()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    companion object {
        /** Saves a screenshot through the shell when Accessibility cannot capture secure content. */
        private fun captureScreenshot(): Boolean = runCatching {
            val dir = File("/sdcard/Pictures/StandingFromTheEdge")
            if (!dir.exists()) dir.mkdirs()
            val out = File(dir, "screenshot_${System.currentTimeMillis()}.png")
            val process = Runtime.getRuntime().exec(
                arrayOf("sh", "-c", "screencap -p '${out.absolutePath}'")
            )
            val ok = process.waitFor() == 0 && out.exists() && out.length() > 0
            if (ok) {
                runCatching {
                    Runtime.getRuntime().exec(
                        arrayOf(
                            "am", "broadcast", "-a",
                            "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                            "-d", "file://${out.absolutePath}"
                        )
                    ).waitFor()
                }
            }
            ok
        }.getOrDefault(false)
    }
}
