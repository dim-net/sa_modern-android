package com.samodern.android

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.system.Os
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import org.libsdl.app.SDLActivity
import java.io.File

class GameActivity : SDLActivity(), InputManager.InputDeviceListener {
    companion object {
        const val EXTRA_DATA_DIR = "data_dir"
    }

    private var dataDirArg: String? = null
    private var vpadOverlay: VirtualPadOverlay? = null
    private lateinit var inputManager: InputManager
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        dataDirArg = intent.getStringExtra(EXTRA_DATA_DIR)
        SaModernApp.log("GameActivity.onCreate() dataDir=$dataDirArg")
        try {
            val logPath = SaModernApp.logFile.absolutePath
            val userDir = File(getExternalFilesDir(null) ?: filesDir, "user").apply { mkdirs() }
            Os.setenv("GTASA_ANDROID_LOG_FILE", logPath, true)
            Os.setenv("GTASA_USER_DIR", userDir.absolutePath, true)
            Os.setenv("GTASA_PORT_RENDERER", "gles2", true)
            Os.setenv("GTASA_PORT_SELECT", "skip", true)
            Os.setenv("SDL_TOUCH_MOUSE_EVENTS", "1", true)
            Os.setenv("SDL_ACCELEROMETER_AS_JOYSTICK", "0", true)
        } catch (t: Throwable) {
            SaModernApp.log("Failed to set env: $t")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        super.onCreate(savedInstanceState)

        applyImmersiveFullscreen()

        // Pasang overlay virtual gamepad di atas SDL surface
        val overlay = VirtualPadOverlay(this)
        vpadOverlay = overlay
        mLayout?.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        inputManager = getSystemService(Context.INPUT_SERVICE) as InputManager
        inputManager.registerInputDeviceListener(this, mainHandler)
        updateVpadVisibility()

        // Aktifkan virtual controller bridge setelah libmain.so siap
        mainHandler.postDelayed({ VpadBridge.markReady() }, 400)
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        vpadOverlay?.layoutCfg = VpadLayoutStore.load(this)
        vpadOverlay?.clearAllTouches()
        VpadBridge.resetState()
        updateVpadVisibility()
    }

    override fun onPause() {
        vpadOverlay?.clearAllTouches()
        VpadBridge.resetState()
        super.onPause()
    }

    override fun onDestroy() {
        try {
            inputManager.unregisterInputDeviceListener(this)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    override fun onInputDeviceAdded(deviceId: Int) = updateVpadVisibility()
    override fun onInputDeviceRemoved(deviceId: Int) = updateVpadVisibility()
    override fun onInputDeviceChanged(deviceId: Int) = updateVpadVisibility()

    private fun hasPhysicalGamepad(): Boolean {
        for (id in InputDevice.getDeviceIds()) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.name.contains("Virtual", ignoreCase = true)) continue
            val src = dev.sources
            val isPad = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isPad) return true
        }
        return false
    }

    private fun updateVpadVisibility() {
        vpadOverlay?.visibility = if (hasPhysicalGamepad()) View.GONE else View.VISIBLE
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { ctl ->
                ctl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctl.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_ESCAPE)
            } else if (event.action == KeyEvent.ACTION_UP) {
                SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_ESCAPE)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun getArguments(): Array<String> {
        val dir = dataDirArg
        return if (!dir.isNullOrBlank()) arrayOf("--data", dir) else emptyArray()
    }

    override fun loadLibraries() {
        for (lib in libraries) {
            SaModernApp.log("Loading library: $lib")
            try {
                System.loadLibrary(lib)
                SaModernApp.log("Loaded library: $lib OK")
            } catch (t: Throwable) {
                SaModernApp.log("FAILED loading library $lib: $t")
                throw t
            }
        }
    }

    override fun getLibraries(): Array<String> = arrayOf(
        "c++_shared",
        "openal",
        "SDL2",
        "main"
    )
}
