package com.samodern.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

private const val CAM_SENS = 2.5f

class VirtualPadOverlay(
    context: Context,
    private val editorMode: Boolean = false
) : View(context) {

    var layoutCfg: VpadLayoutConfig = VpadLayoutStore.load(context)
    var editorShowAll: Boolean = editorMode
        set(value) {
            field = value
            invalidate()
        }
    var editorPreviewContext: VpadContext = VpadContext.UNARMED
        set(value) {
            field = value
            invalidate()
        }

    var onSelectionChanged: ((VpadSlotConfig?) -> Unit)? = null
    var selectedSlot: VpadSlotConfig? = null

    private val bitmaps = mutableMapOf<String, Bitmap?>()
    private val missingIconsLogged = mutableSetOf<String>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 20, 20, 20)
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 26f
    }
    private val debugBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 10, 12, 16)
        style = Paint.Style.FILL
    }
    private val debugTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#A7F3D0")
        textSize = 24f
    }
    private val selectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFCA28")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val rect = RectF()

    // Active touch tracking keyed by pointerId (stores exact sdlButton sent so we never stick!)
    private data class ActiveTouch(val slotId: String, val sdlButton: Int)
    private val pointerButtons = mutableMapOf<Int, ActiveTouch>()
    private var analogPointerId: Int = -1
    private var analogCenterX = 0f
    private var analogCenterY = 0f
    private var analogDx = 0f
    private var analogDy = 0f

    // Camera swipe state
    private var camPointerId: Int = -1
    private var camLastX = 0f
    private var camLastY = 0f
    private val handler = Handler(Looper.getMainLooper())
    private val zeroCamRunnable = Runnable {
        VpadBridge.setAxis(VpadBridge.AXIS_RIGHTX, 0f)
        VpadBridge.setAxis(VpadBridge.AXIS_RIGHTY, 0f)
    }

    // Editor drag state
    private var dragPointerId: Int = -1

    // Top mini-bar buttons (DBG toggle & Pause)
    private val dbgRect = RectF()
    private val backRect = RectF()
    private val pauseRect = RectF()

    // Anti-flicker hysteresis state for transient transitions
    private var stableContext: VpadContext = VpadContext.MENU
    private var pendingContext: VpadContext = VpadContext.MENU
    private var pendingFrames: Int = 0
    private val debounceFrames = 3
    private var stableWeaponId: Int = 0
    private var pendingWeaponId: Int = 0
    private var pendingWeaponFrames: Int = 0
    private var lastSnapshotGen: Int = -1

    // Single per-frame resolved state shared between onDraw() and hitTest()
    private var resolvedState: ResolvedVpadState = ResolvedVpadState(
        context = VpadContext.MENU,
        slots = emptyList(),
        snapshot = VpadGameSnapshot()
    )

    init {
        isFocusable = false
        isClickable = true
    }

    private fun getBitmap(name: String): Bitmap? {
        if (bitmaps.containsKey(name)) return bitmaps[name]
        return try {
            context.assets.open("touch/$name").use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                bitmaps[name] = bmp
                bmp
            }
        } catch (t: Throwable) {
            if (missingIconsLogged.add(name)) {
                SaModernApp.log("vpad icon missing: touch/$name ($t)")
            }
            bitmaps[name] = null
            null
        }
    }

    private fun baseRadius(): Float = min(width, height) * 0.068f
    private fun slotCenter(s: VpadSlotConfig): Pair<Float, Float> = Pair(s.nx * width, s.ny * height)
    private fun slotRadius(s: VpadSlotConfig): Float = baseRadius() * s.scale

    /**
     * Satu-satunya penentu tampilan & input. Dipanggil sekali per frame di awal onDraw().
     * Gambar dan hit-test memakai hasil yang sama persis.
     */
    private fun resolveState(): ResolvedVpadState {
        if (editorMode) {
            val previewSnap = previewSnapshotFor(editorPreviewContext)
            val list = if (editorShowAll) {
                layoutCfg.slots.map { s ->
                    ResolvedSlot(s, s.defaultIcon, s.label, s.defaultSdlButton, s.isAnalog)
                }
            } else {
                buildSlotsForContext(editorPreviewContext, previewSnap)
            }
            return ResolvedVpadState(editorPreviewContext, list, previewSnap)
        }

        val liveSnap = VpadBridge.pollSnapshot() ?: VpadGameSnapshot(inMenu = true)

        // Reset debounce immediately on generation rollback (restart/load)
        if (liveSnap.generation < lastSnapshotGen) {
            stableContext = computeRawContext(liveSnap)
            pendingContext = stableContext
            pendingFrames = 0
            stableWeaponId = liveSnap.weaponId
            pendingWeaponId = liveSnap.weaponId
            pendingWeaponFrames = 0
            clearAllTouches()
        }
        lastSnapshotGen = liveSnap.generation

        val rawCtx = computeRawContext(liveSnap)
        val immediate = (rawCtx == VpadContext.CUTSCENE || rawCtx == VpadContext.MENU || rawCtx == VpadContext.DIALOG)
        if (immediate || rawCtx == stableContext) {
            stableContext = rawCtx
            pendingContext = rawCtx
            pendingFrames = 0
        } else if (rawCtx == pendingContext) {
            pendingFrames++
            if (pendingFrames >= debounceFrames) {
                stableContext = rawCtx
                pendingFrames = 0
            }
        } else {
            pendingContext = rawCtx
            pendingFrames = 1
        }

        // Anti-flicker for weapon icon switches
        if (liveSnap.weaponId == stableWeaponId) {
            pendingWeaponId = liveSnap.weaponId
            pendingWeaponFrames = 0
        } else if (liveSnap.weaponId == pendingWeaponId) {
            pendingWeaponFrames++
            if (pendingWeaponFrames >= 2) {
                stableWeaponId = liveSnap.weaponId
                pendingWeaponFrames = 0
            }
        } else {
            pendingWeaponId = liveSnap.weaponId
            pendingWeaponFrames = 1
        }

        val effectiveSnap = liveSnap.copy(weaponId = stableWeaponId)
        val slots = buildSlotsForContext(stableContext, effectiveSnap)
        return ResolvedVpadState(stableContext, slots, effectiveSnap)
    }

    private fun computeRawContext(s: VpadGameSnapshot): VpadContext {
        if (s.inCutscene) return VpadContext.CUTSCENE
        if (s.inMenu) return VpadContext.MENU
        if (s.inDialog) return VpadContext.DIALOG
        if (s.inVehicle) {
            return when (s.vehicleType) {
                VpadBridge.VEH_TYPE_TANK -> VpadContext.VEHICLE_TANK
                VpadBridge.VEH_TYPE_BIKE, VpadBridge.VEH_TYPE_QUADBIKE -> VpadContext.VEHICLE_BIKE
                VpadBridge.VEH_TYPE_BMX -> VpadContext.VEHICLE_BICYCLE
                VpadBridge.VEH_TYPE_BOAT -> VpadContext.VEHICLE_BOAT
                VpadBridge.VEH_TYPE_PLANE -> VpadContext.VEHICLE_PLANE
                VpadBridge.VEH_TYPE_HELI -> VpadContext.VEHICLE_CHOPPER
                VpadBridge.VEH_TYPE_TRAIN -> VpadContext.VEHICLE_TRAIN
                else -> VpadContext.VEHICLE_CAR
            }
        }
        if (s.onParachute) return VpadContext.PARACHUTE
        if (s.onJetpack) return VpadContext.JETPACK
        if (s.isSwimming) return VpadContext.SWIM
        if (s.isAiming) return VpadContext.AIMING
        if (s.weaponId > 0) return VpadContext.WEAPON
        return VpadContext.UNARMED
    }

    private fun addResolved(
        out: MutableList<ResolvedSlot>,
        slotId: String,
        iconOverride: String? = null,
        labelOverride: String? = null,
        sdlOverride: Int? = null
    ) {
        val s = layoutCfg.slotById(slotId) ?: return
        out += ResolvedSlot(
            slot = s,
            icon = iconOverride ?: s.defaultIcon,
            label = labelOverride ?: s.label,
            sdlButton = sdlOverride ?: s.defaultSdlButton,
            isAnalog = s.isAnalog
        )
    }

    private fun enterIcon(type: Int): String = when (type) {
        VpadBridge.VEH_TYPE_BMX -> "hud_bicycle.png"
        VpadBridge.VEH_TYPE_BIKE, VpadBridge.VEH_TYPE_QUADBIKE -> "hud_bike.png"
        VpadBridge.VEH_TYPE_BOAT -> "hud_boat.png"
        VpadBridge.VEH_TYPE_PLANE -> "hud_plane.png"
        VpadBridge.VEH_TYPE_HELI -> "hud_chopper.png"
        VpadBridge.VEH_TYPE_TRAIN -> "hud_train.png"
        else -> "enterandexit.png"
    }

    private fun buildSlotsForContext(ctx: VpadContext, snap: VpadGameSnapshot): List<ResolvedSlot> {
        val out = mutableListOf<ResolvedSlot>()
        when (ctx) {
            VpadContext.CUTSCENE -> {
                addResolved(out, "cutscene_skip", "menu_forward.png", "SKIP", VpadBridge.BTN_A)
            }
            VpadContext.MENU -> {
                // Vpad hanya tampil di in-world, tidak di menu utama/pause.
            }
            VpadContext.DIALOG -> {
                addResolved(out, "dialog_yes", "Yes.png", "YES")
                addResolved(out, "dialog_no", "No.png", "NO")
            }
            VpadContext.UNARMED -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_primary", "sprint.png", "RUN")
                addResolved(out, "action_secondary", "punch.png", "HIT")
                addResolved(out, "action_jump", "menu_up.png", "JMP")
                if (snap.canEnterVehicle) {
                    addResolved(out, "action_enter", enterIcon(snap.enterType), "ENTER")
                }
            }
            VpadContext.WEAPON -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_primary", "sprint.png", "RUN")
                addResolved(out, "action_fire", VpadWeaponIcons.actionIcon(snap.weaponId), "FIRE")
                addResolved(out, "action_aim", "hud_lockon.png", "AIM")
                addResolved(out, "action_jump", "menu_up.png", "JMP")
                addResolved(out, "action_weapon", VpadWeaponIcons.wheelIcon(snap.weaponId), "WPN")
                if (snap.canEnterVehicle) {
                    addResolved(out, "action_enter", enterIcon(snap.enterType), "ENTER")
                }
            }
            VpadContext.AIMING -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_aim", "hud_lockon.png", "LOCK")
                addResolved(out, "action_fire", VpadWeaponIcons.actionIcon(snap.weaponId), "FIRE")
                val melee = VpadWeaponIcons.isMelee(snap.weaponId)
                addResolved(
                    out,
                    "action_secondary",
                    if (melee) "own_block.png" else "own_roll.png",
                    if (melee) "BLK" else "ROLL",
                    VpadBridge.BTN_X
                )
                addResolved(out, "action_weapon", VpadWeaponIcons.wheelIcon(snap.weaponId), "WPN")
            }
            VpadContext.SWIM -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_primary", "hud_swim.png", "SWIM")
                addResolved(out, "action_jump", "own_dive.png", "DIVE", VpadBridge.BTN_B)
                if (snap.canEnterVehicle) {
                    addResolved(out, "action_enter", enterIcon(snap.enterType), "ENTER")
                }
            }
            VpadContext.PARACHUTE -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_primary", "hud_parachute.png", "OPEN")
            }
            VpadContext.JETPACK -> {
                addResolved(out, "stick_l")
                addResolved(out, "cam")
                addResolved(out, "action_primary", "sprint.png", "UP")
                addResolved(out, "action_enter", "hud_drop_jetpack.png", "DROP")
                addResolved(out, "action_fire", VpadWeaponIcons.actionIcon(snap.weaponId), "FIRE")
            }
            VpadContext.VEHICLE_CAR,
            VpadContext.VEHICLE_BIKE,
            VpadContext.VEHICLE_BICYCLE,
            VpadContext.VEHICLE_BOAT,
            VpadContext.VEHICLE_PLANE,
            VpadContext.VEHICLE_CHOPPER,
            VpadContext.VEHICLE_TRAIN,
            VpadContext.VEHICLE_TANK -> {
                val (leftIcon, rightIcon) = if (ctx == VpadContext.VEHICLE_TANK) {
                    "hud_tank_left.png" to "hud_tank_right.png"
                } else {
                    "hud_left.png" to "hud_right.png"
                }
                val gasIcon = if (ctx == VpadContext.VEHICLE_BICYCLE) "sprint.png" else "accelerate.png"
                addResolved(out, "veh_left", leftIcon, "<")
                addResolved(out, "veh_right", rightIcon, ">")
                addResolved(out, "veh_gas", gasIcon, "GAS")
                if (ctx != VpadContext.VEHICLE_TRAIN) {
                    addResolved(out, "veh_brake", "brake.png", "BRK")
                }
                if (ctx == VpadContext.VEHICLE_CAR || ctx == VpadContext.VEHICLE_BIKE) {
                    addResolved(out, "veh_hb", "handbrake.png", "HB")
                }
                if (ctx == VpadContext.VEHICLE_CAR || ctx == VpadContext.VEHICLE_BIKE || ctx == VpadContext.VEHICLE_TRAIN) {
                    addResolved(out, "veh_horn", "horn.png", "HRN")
                }
                if (ctx == VpadContext.VEHICLE_BICYCLE) {
                    addResolved(out, "veh_special1", "menu_up.png", "HOP")
                }
                if (snap.hasNitro) addResolved(out, "veh_special1", "hud_nitro.png", "NOS")
                if (snap.hasHydraulics) addResolved(out, "veh_special2", "hydraulicCar.png", "HYD")
                if (snap.hasRockets) addResolved(out, "veh_fire", "hud_rockets.png", "FIRE")
                if (snap.hasBomb) addResolved(out, "veh_bomb", "hud_bomb.png", "BOMB")
                addResolved(out, "action_enter", "hud_exit.png", "EXIT")
                addResolved(out, "cam", "cam-toggle.png", "CAM")
            }
        }
        return out
    }

    private fun previewSnapshotFor(ctx: VpadContext): VpadGameSnapshot = when (ctx) {
        VpadContext.CUTSCENE -> VpadGameSnapshot(inCutscene = true, inMenu = false)
        VpadContext.MENU -> VpadGameSnapshot(inMenu = true)
        VpadContext.DIALOG -> VpadGameSnapshot(inMenu = false, inDialog = true)
        VpadContext.VEHICLE_CAR -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_CAR, hasNitro = true, hasHydraulics = true, hasBomb = true)
        VpadContext.VEHICLE_BIKE -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_BIKE)
        VpadContext.VEHICLE_BICYCLE -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_BMX)
        VpadContext.VEHICLE_BOAT -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_BOAT)
        VpadContext.VEHICLE_PLANE -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_PLANE, hasRockets = true)
        VpadContext.VEHICLE_CHOPPER -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_HELI, hasRockets = true)
        VpadContext.VEHICLE_TRAIN -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_TRAIN)
        VpadContext.VEHICLE_TANK -> VpadGameSnapshot(inMenu = false, inVehicle = true, vehicleType = VpadBridge.VEH_TYPE_TANK, hasRockets = true)
        VpadContext.PARACHUTE -> VpadGameSnapshot(inMenu = false, onParachute = true, weaponId = 46)
        VpadContext.JETPACK -> VpadGameSnapshot(inMenu = false, onJetpack = true, weaponId = 28)
        VpadContext.SWIM -> VpadGameSnapshot(inMenu = false, isSwimming = true, canEnterVehicle = true)
        VpadContext.AIMING -> VpadGameSnapshot(inMenu = false, isAiming = true, weaponId = 22)
        VpadContext.WEAPON -> VpadGameSnapshot(inMenu = false, weaponId = 30, canEnterVehicle = true)
        VpadContext.UNARMED -> VpadGameSnapshot(inMenu = false, weaponId = 0, canEnterVehicle = true)
    }

    /**
     * Cegah tombol macet: bila slot berubah input SDL atau hilang saat disentuh,
     * segera kirim release untuk input lama.
     */
    private fun reconcileActiveTouches(newState: ResolvedVpadState) {
        val bySlotId = newState.slots.associateBy { it.slot.id }
        val iter = pointerButtons.entries.iterator()
        while (iter.hasNext()) {
            val (_, touch) = iter.next()
            val cur = bySlotId[touch.slotId]
            if (cur == null || cur.isAnalog || cur.sdlButton != touch.sdlButton) {
                VpadBridge.setButton(touch.sdlButton, false)
                iter.remove()
            }
        }
        if (analogPointerId != -1 && newState.slots.none { it.isAnalog }) {
            analogPointerId = -1
            analogDx = 0f
            analogDy = 0f
            VpadBridge.setAxis(VpadBridge.AXIS_LEFTX, 0f)
            VpadBridge.setAxis(VpadBridge.AXIS_LEFTY, 0f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val state = resolveState()
        if (!editorMode) {
            reconcileActiveTouches(state)
        }
        resolvedState = state

        val globalAlpha = (layoutCfg.alpha * 255f).toInt().coerceIn(40, 255)
        paint.alpha = globalAlpha
        circlePaint.alpha = (globalAlpha * 0.42f).toInt()
        strokePaint.alpha = (globalAlpha * 0.8f).toInt()
        textPaint.alpha = globalAlpha

        // Mini-bar kanan atas hanya tampil di in-world (tidak di menu)
        if (!editorMode && state.context != VpadContext.MENU) {
            val top = height * 0.04f
            val h = height * 0.072f
            val pad = width * 0.015f
            pauseRect.set(width - pad - h * 1.4f, top, width - pad, top + h)
            dbgRect.set(pauseRect.left - pad * 0.7f - h * 1.8f, top, pauseRect.left - pad * 0.7f, top + h)

            canvas.drawRoundRect(dbgRect, 14f, 14f, circlePaint)
            canvas.drawRoundRect(dbgRect, 14f, 14f, strokePaint)
            textPaint.textSize = h * 0.36f
            canvas.drawText(if (layoutCfg.debugOverlay) "DBG*" else "DBG", dbgRect.centerX(), dbgRect.centerY() + textPaint.textSize * 0.35f, textPaint)

            canvas.drawRoundRect(pauseRect, 14f, 14f, circlePaint)
            canvas.drawRoundRect(pauseRect, 14f, 14f, strokePaint)
            canvas.drawText("||", pauseRect.centerX(), pauseRect.centerY() + textPaint.textSize * 0.35f, textPaint)
        }

        // Tombol BACK (ESC) untuk menu dan peta
        if (!editorMode && state.context == VpadContext.MENU) {
            val h = height * 0.11f
            backRect.set(width * 0.03f, height - h * 1.4f, width * 0.03f + h * 2.2f, height - h * 0.4f)
            canvas.drawRoundRect(backRect, 14f, 14f, circlePaint)
            canvas.drawRoundRect(backRect, 14f, 14f, strokePaint)
            textPaint.textSize = h * 0.36f
            canvas.drawText("BACK", backRect.centerX(), backRect.centerY() + textPaint.textSize * 0.35f, textPaint)
        }

        // Gambar semua slot hasil resolveState()
        for (rs in state.slots) {
            val s = rs.slot
            val (cx, cy) = slotCenter(s)
            val r = slotRadius(s)
            val isPressed = pointerButtons.values.any { it.slotId == s.id } || (rs.isAnalog && analogPointerId != -1)
            val isSelected = editorMode && selectedSlot?.id == s.id

            if (rs.isAnalog) {
                val ticks = getBitmap("hud_ticks.png")
                val nub = getBitmap("hud_analognub.png")
                rect.set(cx - r, cy - r, cx + r, cy + r)
                if (ticks != null) {
                    canvas.drawBitmap(ticks, null, rect, paint)
                } else {
                    canvas.drawCircle(cx, cy, r, circlePaint)
                    canvas.drawCircle(cx, cy, r, strokePaint)
                }
                val nr = r * 0.48f
                val nx = cx + analogDx * (r * 0.62f)
                val ny = cy + analogDy * (r * 0.62f)
                rect.set(nx - nr, ny - nr, nx + nr, ny + nr)
                if (nub != null) {
                    canvas.drawBitmap(nub, null, rect, paint)
                } else {
                    canvas.drawCircle(nx, ny, nr, strokePaint)
                }
            } else {
                val bmp = getBitmap(rs.icon)
                val drawR = if (isPressed) r * 0.92f else r
                val isWide = rs.icon.startsWith("wheel_")
                if (isWide) {
                    rect.set(cx - drawR * 1.45f, cy - drawR * 0.72f, cx + drawR * 1.45f, cy + drawR * 0.72f)
                } else {
                    rect.set(cx - drawR, cy - drawR, cx + drawR, cy + drawR)
                }
                if (bmp != null) {
                    paint.alpha = if (isPressed) 255 else globalAlpha
                    canvas.drawBitmap(bmp, null, rect, paint)
                    paint.alpha = globalAlpha
                } else {
                    // Fallback lingkaran berlabel saat ikon tidak ditemukan
                    canvas.drawCircle(cx, cy, drawR, circlePaint)
                    canvas.drawCircle(cx, cy, drawR, strokePaint)
                    textPaint.textSize = drawR * 0.42f
                    canvas.drawText(rs.label, cx, cy + textPaint.textSize * 0.35f, textPaint)
                }
            }

            if (isSelected) {
                canvas.drawCircle(cx, cy, r + 6f, selectPaint)
            }
        }

        // Overlay debug (bisa dimatikan)
        if (layoutCfg.debugOverlay && !editorMode) {
            drawDebugOverlay(canvas, state)
        }

        // Polling berkelanjutan saat bermain agar transisi ikon dinamis otomatis aktif
        if (!editorMode) {
            postInvalidateDelayed(33L)
        }
    }

    private fun drawDebugOverlay(canvas: Canvas, state: ResolvedVpadState) {
        val sn = state.snapshot
        val pressedStr = if (pointerButtons.isEmpty() && analogPointerId == -1) {
            "none"
        } else {
            val parts = mutableListOf<String>()
            if (analogPointerId != -1) parts += "stick_l"
            pointerButtons.values.forEach { parts += "${it.slotId}(${it.sdlButton})" }
            parts.joinToString(",")
        }
        val lines = listOf(
            "ctx=${state.context.label} gen=${sn.generation} gs=${sn.gameState}",
            "veh=${sn.vehicleType} N:${if (sn.hasNitro) 1 else 0} H:${if (sn.hasHydraulics) 1 else 0} R:${if (sn.hasRockets) 1 else 0} B:${if (sn.hasBomb) 1 else 0}",
            "wpn=${sn.weaponId} (${VpadWeaponIcons.wheelIcon(sn.weaponId)}) aim=${if (sn.isAiming) 1 else 0} enter=${if (sn.canEnterVehicle) 1 else 0}",
            "press=$pressedStr"
        )
        debugTextPaint.textSize = min(width, height) * 0.025f
        val lineH = debugTextPaint.textSize * 1.25f
        val pad = 12f
        val boxW = width * 0.46f
        val boxH = lineH * lines.size + pad * 2f
        val boxTop = height * 0.03f
        val boxLeft = width * 0.015f
        rect.set(boxLeft, boxTop, boxLeft + boxW, boxTop + boxH)
        canvas.drawRoundRect(rect, 10f, 10f, debugBgPaint)
        for (i in lines.indices) {
            canvas.drawText(lines[i], boxLeft + pad, boxTop + pad + lineH * (i + 0.8f), debugTextPaint)
        }
    }

    private fun hitTestSlot(x: Float, y: Float): ResolvedSlot? {
        for (rs in resolvedState.slots.reversed()) {
            val (cx, cy) = slotCenter(rs.slot)
            val r = slotRadius(rs.slot) * (if (rs.icon.startsWith("wheel_")) 1.35f else 1.15f)
            if (hypot(x - cx, y - cy) <= r) return rs
        }
        return null
    }

    fun clearAllTouches() {
        pointerButtons.values.forEach { VpadBridge.setButton(it.sdlButton, false) }
        pointerButtons.clear()
        analogPointerId = -1
        analogDx = 0f
        analogDy = 0f
        camPointerId = -1
        VpadBridge.resetAll()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)

        if (editorMode) {
            return handleEditorTouch(event, action, actionIndex, pointerId)
        }

        // Saat di menu, jangan konsumsi sentuhan agar sentuhan langsung diteruskan ke menu SDL
        if (action == MotionEvent.ACTION_DOWN && resolvedState.context == VpadContext.MENU) {
            if (backRect.contains(event.x, event.y)) {
                org.libsdl.app.SDLActivity.onNativeKeyDown(android.view.KeyEvent.KEYCODE_ESCAPE)
                handler.postDelayed({
                    org.libsdl.app.SDLActivity.onNativeKeyUp(android.view.KeyEvent.KEYCODE_ESCAPE)
                }, 120)
                return true
            }
            return false
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)

                if (dbgRect.contains(x, y)) {
                    layoutCfg.debugOverlay = !layoutCfg.debugOverlay
                    VpadLayoutStore.save(context, layoutCfg)
                    invalidate()
                    return true
                }
                if (pauseRect.contains(x, y)) {
                    VpadBridge.setButton(VpadBridge.BTN_START, true)
                    handler.postDelayed({ VpadBridge.setButton(VpadBridge.BTN_START, false) }, 90)
                    return true
                }

                val hit = hitTestSlot(x, y)
                if (hit != null) {
                    if (hit.isAnalog) {
                        analogPointerId = pointerId
                        val (cx, cy) = slotCenter(hit.slot)
                        analogCenterX = cx
                        analogCenterY = cy
                        updateAnalog(x, y, slotRadius(hit.slot))
                    } else {
                        pointerButtons[pointerId] = ActiveTouch(hit.slot.id, hit.sdlButton)
                        VpadBridge.setButton(hit.sdlButton, true)
                    }
                    invalidate()
                    return true
                }

                if (camPointerId == -1) {
                    camPointerId = pointerId
                    camLastX = x
                    camLastY = y
                    return true
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)
                    if (pid == analogPointerId) {
                        val stick = resolvedState.slots.firstOrNull { it.isAnalog }
                        if (stick != null) updateAnalog(x, y, slotRadius(stick.slot))
                    } else if (pid == camPointerId) {
                        // 1280 = sensitivitas acuan; naikkan/turunkan CAM_SENS bila perlu
                        val k = CAM_SENS * 1280f / width
                        VpadBridge.moveCamera((x - camLastX) * k, -(y - camLastY) * k)
                        camLastX = x
                        camLastY = y
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (pointerId == analogPointerId || action == MotionEvent.ACTION_CANCEL) {
                    analogPointerId = -1
                    analogDx = 0f
                    analogDy = 0f
                    VpadBridge.setAxis(VpadBridge.AXIS_LEFTX, 0f)
                    VpadBridge.setAxis(VpadBridge.AXIS_LEFTY, 0f)
                }
                if (pointerId == camPointerId || action == MotionEvent.ACTION_CANCEL) {
                    camPointerId = -1
                    VpadBridge.setAxis(VpadBridge.AXIS_RIGHTX, 0f)
                    VpadBridge.setAxis(VpadBridge.AXIS_RIGHTY, 0f)
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    pointerButtons.values.forEach { VpadBridge.setButton(it.sdlButton, false) }
                    pointerButtons.clear()
                } else {
                    pointerButtons.remove(pointerId)?.let { touch ->
                        VpadBridge.setButton(touch.sdlButton, false)
                    }
                }
                invalidate()
                return true
            }
        }
        return true
    }

    private fun updateAnalog(x: Float, y: Float, radius: Float) {
        val rawX = (x - analogCenterX) / (radius * 0.75f)
        val rawY = (y - analogCenterY) / (radius * 0.75f)
        val mag = hypot(rawX, rawY)
        val nx = if (mag > 1f) rawX / mag else rawX
        val ny = if (mag > 1f) rawY / mag else rawY
        analogDx = nx
        analogDy = ny
        VpadBridge.setAxis(VpadBridge.AXIS_LEFTX, nx)
        VpadBridge.setAxis(VpadBridge.AXIS_LEFTY, ny)
    }

    private fun handleEditorTouch(event: MotionEvent, action: Int, actionIndex: Int, pointerId: Int): Boolean {
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)
                val hit = hitTestSlot(x, y)?.slot
                selectedSlot = hit
                onSelectionChanged?.invoke(hit)
                if (hit != null) {
                    dragPointerId = pointerId
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val s = selectedSlot
                if (s != null && dragPointerId == pointerId && width > 0 && height > 0) {
                    s.nx = (event.getX(actionIndex) / width).coerceIn(0.04f, 0.96f)
                    s.ny = (event.getY(actionIndex) / height).coerceIn(0.08f, 0.94f)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragPointerId = -1
                return true
            }
        }
        return true
    }
}
