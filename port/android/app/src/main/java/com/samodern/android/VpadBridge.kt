package com.samodern.android

data class VpadGameSnapshot(
    val inCutscene: Boolean = false,
    val inMenu: Boolean = true,
    val inDialog: Boolean = false,
    val inVehicle: Boolean = false,
    val vehicleType: Int = VpadBridge.VEH_TYPE_NONE,
    val hasNitro: Boolean = false,
    val hasHydraulics: Boolean = false,
    val hasRockets: Boolean = false,
    val hasBomb: Boolean = false,
    val onParachute: Boolean = false,
    val onJetpack: Boolean = false,
    val isSwimming: Boolean = false,
    val isAiming: Boolean = false,
    val weaponId: Int = 0,
    val canEnterVehicle: Boolean = false,
    val gameState: Int = 0,
    val generation: Int = 0,
    val enterType: Int = VpadBridge.VEH_TYPE_CAR
)

object VpadBridge {
    // SDL_GameControllerAxis
    const val AXIS_LEFTX = 0
    const val AXIS_LEFTY = 1
    const val AXIS_RIGHTX = 2
    const val AXIS_RIGHTY = 3
    const val AXIS_TRIGGERLEFT = 4
    const val AXIS_TRIGGERRIGHT = 5

    // SDL_GameControllerButton (layout PS2-style via SDL GameController)
    const val BTN_A = 0              // Cross: Sprint / Gas / Select
    const val BTN_B = 1              // Circle: Attack / Fire / Back
    const val BTN_X = 2              // Square: Jump / Brake
    const val BTN_Y = 3              // Triangle: Enter/Exit vehicle
    const val BTN_BACK = 4           // Select: Camera toggle
    const val BTN_START = 6          // Start: Pause menu / Cutscene skip
    const val BTN_LEFTSTICK = 7      // L3: Horn / Crouch
    const val BTN_RIGHTSTICK = 8     // R3: Look behind / Hydraulics
    const val BTN_LEFTSHOULDER = 9   // L1: Fire / Nitro
    const val BTN_RIGHTSHOULDER = 10 // R1: Lock-on / Handbrake
    const val BTN_DPAD_UP = 11
    const val BTN_DPAD_DOWN = 12
    const val BTN_DPAD_LEFT = 13
    const val BTN_DPAD_RIGHT = 14

    // Mirrors VehicleModelInfo.h VehicleType (+ sentinel 100 for MODEL_RHINO)
    const val VEH_TYPE_NONE = -1
    const val VEH_TYPE_CAR = 0
    const val VEH_TYPE_MONSTERTRUCK = 1
    const val VEH_TYPE_QUADBIKE = 2
    const val VEH_TYPE_HELI = 3
    const val VEH_TYPE_PLANE = 4
    const val VEH_TYPE_BOAT = 5
    const val VEH_TYPE_TRAIN = 6
    const val VEH_TYPE_BIKE = 9
    const val VEH_TYPE_BMX = 10
    const val VEH_TYPE_TRAILER = 11
    const val VEH_TYPE_TANK = 100

    private const val SNAP_COUNT = 17
    private val snapBuf = IntArray(SNAP_COUNT)

    @Volatile
    private var ready = false

    fun markReady() {
        ready = true
        try {
            nativeInit()
        } catch (t: Throwable) {
            SaModernApp.log("VpadBridge.nativeInit failed: $t")
        }
    }

    // Kode semu: dikirim sebagai axis, bukan tombol
    const val CODE_L2 = 100
    const val CODE_R2 = 101
    const val CODE_STEER_LEFT = 102
    const val CODE_STEER_RIGHT = 103

    // Tap singkat ditahan minimal MIN_PRESS_MS agar sempat terbaca game
    private const val MIN_PRESS_MS = 100L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pressedAt = mutableMapOf<Int, Long>()
    private val pendingRelease = mutableMapOf<Int, Runnable>()

    fun setButton(button: Int, pressed: Boolean) {
        pendingRelease.remove(button)?.let { handler.removeCallbacks(it) }
        val now = android.os.SystemClock.uptimeMillis()
        if (pressed) {
            pressedAt[button] = now
            send(button, true)
            return
        }
        val wait = MIN_PRESS_MS - (now - (pressedAt[button] ?: 0L))
        if (wait <= 0) {
            send(button, false)
        } else {
            val r = Runnable { pendingRelease.remove(button); send(button, false) }
            pendingRelease[button] = r
            handler.postDelayed(r, wait)
        }
    }

    private fun send(button: Int, pressed: Boolean) {
        when (button) {
            CODE_L2 -> setAxis(AXIS_TRIGGERLEFT, if (pressed) 1f else 0f)
            CODE_R2 -> setAxis(AXIS_TRIGGERRIGHT, if (pressed) 1f else 0f)
            CODE_STEER_LEFT -> setAxis(AXIS_LEFTX, if (pressed) -1f else 0f)
            CODE_STEER_RIGHT -> setAxis(AXIS_LEFTX, if (pressed) 1f else 0f)
            else -> sendButton(button, pressed)
        }
    }

    private fun sendButton(button: Int, pressed: Boolean) {
        if (!ready) return
        try {
            nativeSetButton(button, pressed)
        } catch (_: Throwable) {
        }
    }

    fun setAxis(axis: Int, value: Float) {
        if (!ready) return
        try {
            nativeSetAxis(axis, value)
        } catch (_: Throwable) {
        }
    }

    fun resetAll() {
        if (!ready) return
        try {
            nativeResetAll()
        } catch (_: Throwable) {
        }
    }

    fun resetState() {
        if (!ready) return
        try {
            nativeResetState()
        } catch (_: Throwable) {
        }
    }

    fun pollSnapshot(): VpadGameSnapshot? {
        if (!ready) return null
        return try {
            if (!nativeGetSnapshot(snapBuf)) return null
            VpadGameSnapshot(
                inCutscene = snapBuf[0] != 0,
                inMenu = snapBuf[1] != 0,
                inDialog = snapBuf[2] != 0,
                inVehicle = snapBuf[3] != 0,
                vehicleType = snapBuf[4],
                hasNitro = snapBuf[5] != 0,
                hasHydraulics = snapBuf[6] != 0,
                hasRockets = snapBuf[7] != 0,
                hasBomb = snapBuf[8] != 0,
                onParachute = snapBuf[9] != 0,
                onJetpack = snapBuf[10] != 0,
                isSwimming = snapBuf[11] != 0,
                isAiming = snapBuf[12] != 0,
                weaponId = snapBuf[13],
                canEnterVehicle = snapBuf[14] != 0,
                gameState = snapBuf[15],
                generation = snapBuf[16],
                enterType = snapBuf[14] - 1
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun moveCamera(dx: Float, dy: Float) {
        if (!ready) return
        try {
            nativeAddMouseDelta(dx, dy)
        } catch (_: Throwable) {
        }
    }

    @JvmStatic external fun nativeAddMouseDelta(dx: Float, dy: Float)
    @JvmStatic external fun nativeInit()
    @JvmStatic external fun nativeSetButton(button: Int, pressed: Boolean)
    @JvmStatic external fun nativeSetAxis(axis: Int, value: Float)
    @JvmStatic external fun nativeResetAll()
    @JvmStatic external fun nativeGetSnapshot(out: IntArray): Boolean
    @JvmStatic external fun nativeResetState()
}
