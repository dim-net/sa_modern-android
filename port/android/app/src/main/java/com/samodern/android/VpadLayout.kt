package com.samodern.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Situasi gameplay hasil resolveState() dengan prioritas:
 * cutscene > menu/pause > dialog misi > kendaraan > parasut/jetpack > berenang > membidik > pegang senjata > jalan kaki.
 */
enum class VpadContext(val label: String) {
    CUTSCENE("CUTSCENE"),
    MENU("MENU"),
    DIALOG("DIALOG"),
    VEHICLE_CAR("MOBIL"),
    VEHICLE_BIKE("MOTOR"),
    VEHICLE_BICYCLE("SEPEDA"),
    VEHICLE_BOAT("PERAHU"),
    VEHICLE_PLANE("PESAWAT"),
    VEHICLE_CHOPPER("HELIKOPTER"),
    VEHICLE_TRAIN("KERETA"),
    VEHICLE_TANK("TANK"),
    PARACHUTE("PARASUT"),
    JETPACK("JETPACK"),
    SWIM("BERENANG"),
    AIMING("BIDIK"),
    WEAPON("SENJATA"),
    UNARMED("JALAN")
}

/**
 * Definisi SLOT aksi (posisi, ukuran, input default; diatur oleh editor).
 * Ikon TIDAK disimpan permanen di file layout karena berubah sesuai situasi.
 */
data class VpadSlotConfig(
    val id: String,
    val label: String,
    val defaultIcon: String,
    val defaultSdlButton: Int,   // -1 bila analog stick
    var nx: Float,               // posisi X ternormalisasi 0..1
    var ny: Float,               // posisi Y ternormalisasi 0..1
    var scale: Float = 1.0f,
    val isAnalog: Boolean = false
)

/**
 * Hasil resolusi satu slot untuk situasi aktif. Dipakai bersama oleh onDraw() dan hitTest().
 */
data class ResolvedSlot(
    val slot: VpadSlotConfig,
    val icon: String,
    val label: String,
    val sdlButton: Int,
    val isAnalog: Boolean
)

data class ResolvedVpadState(
    val context: VpadContext,
    val slots: List<ResolvedSlot>,
    val snapshot: VpadGameSnapshot
)

data class VpadLayoutConfig(
    var alpha: Float = 0.78f,
    var debugOverlay: Boolean = false,
    val slots: MutableList<VpadSlotConfig> = mutableListOf()
) {
    fun slotById(id: String): VpadSlotConfig? = slots.firstOrNull { it.id == id }
}

/**
 * Pemetaan ID senjata asli (Weapons/WeaponInfo.h eWeaponType) ke ikon touch/wheel_*.png & ikon aksi.
 */
object VpadWeaponIcons {
    fun wheelIcon(weaponId: Int): String = when (weaponId) {
        0 -> "wheel_fist.png"
        1 -> "wheel_brassknuckle.png"
        2 -> "wheel_golfclub.png"
        3 -> "wheel_nightstick.png"
        4 -> "wheel_knife.png"
        5 -> "wheel_bat.png"
        6 -> "wheel_shovel.png"
        7 -> "wheel_poolcue.png"
        8 -> "wheel_katana.png"
        9 -> "wheel_chainsaw.png"
        10 -> "wheel_dildo1.png"
        11 -> "wheel_dildo2.png"
        12 -> "wheel_vibe1.png"
        13 -> "wheel_vibe2.png"
        14 -> "wheel_flowers.png"
        15 -> "wheel_cane.png"
        16 -> "wheel_grenade.png"
        17 -> "wheel_teargas.png"
        18 -> "wheel_molotov.png"
        22 -> "wheel_pistol.png"
        23 -> "wheel_silenced.png"
        24 -> "wheel_desert_eagle.png"
        25 -> "wheel_shotgun.png"
        26 -> "wheel_sawnoff.png"
        27 -> "wheel_spas12.png"
        28 -> "wheel_micro_uzi.png"
        29 -> "wheel_mp5.png"
        30 -> "wheel_ak47.png"
        31 -> "wheel_m4.png"
        32 -> "wheel_tec9.png"
        33 -> "wheel_country.png"
        34 -> "wheel_sniper.png"
        35 -> "wheel_rocket.png"
        36 -> "wheel_heatseek.png"
        37 -> "wheel_flamethrower.png"
        38 -> "wheel_minigun.png"
        39 -> "wheel_satchel.png"
        40 -> "wheel_detonator.png"
        41 -> "wheel_spraycan.png"
        42 -> "wheel_extinguisher.png"
        43 -> "wheel_camera.png"
        44 -> "wheel_nightvision.png"
        45 -> "wheel_infrared.png"
        46 -> "wheel_parachute.png"
        else -> "wheel_fist.png"
    }

    fun actionIcon(weaponId: Int): String = when (weaponId) {
        0 -> "punch.png"
        1 -> "brassknuckle.png"
        6 -> "shovel.png"
        16, 17, 18, 39 -> "hud_throw.png"
        37 -> "flamethrower.png"
        40 -> "hud_detonator.png"
        43 -> "hud_camera.png"
        44, 45 -> "goggles.png"
        46 -> "hud_parachute.png"
        else -> "shoot.png"
    }

    fun isMelee(weaponId: Int): Boolean = weaponId in 0..15
}

object VpadLayoutStore {
    // Migrasi ID layout lama (v1) -> SLOT ID baru (v2) agar tata letak user tidak hilang.
    private val LEGACY_ID_MAP = mapOf(
        "sprint" to "action_primary",
        "punch" to "action_secondary",
        "shoot" to "action_fire",
        "lock" to "action_aim",
        "jump" to "action_jump",
        "enter" to "action_enter",
        "v_left" to "veh_left",
        "v_right" to "veh_right",
        "v_gas" to "veh_gas",
        "v_brake" to "veh_brake",
        "v_hb" to "veh_hb",
        "v_horn" to "veh_horn",
        "v_nitro" to "veh_special1",
        "v_exit" to "action_enter",
        "m_up" to "menu_up",
        "m_down" to "menu_down",
        "m_left" to "menu_left",
        "m_right" to "menu_right",
        "m_ok" to "menu_ok",
        "m_back" to "menu_back",
        "m_tab" to "menu_tab",
        "v_cam" to "cam"
    )

    fun file(context: Context): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "user")
        dir.mkdirs()
        return File(dir, "vpad_layout.json")
    }

    fun defaultLayout(): VpadLayoutConfig {
        val list = mutableListOf(
            // === SLOT UMUM (jalan, senjata, parasut, renang, kendaraan) ===
            VpadSlotConfig("stick_l", "MOVE", "hud_analognub.png", -1, 0.14f, 0.72f, 1.35f, isAnalog = true),
            VpadSlotConfig("cam", "CAM", "cam-toggle.png", VpadBridge.BTN_BACK, 0.10f, 0.30f, 0.72f),
            VpadSlotConfig("action_primary", "RUN", "sprint.png", VpadBridge.BTN_A, 0.89f, 0.82f, 1.0f),
            VpadSlotConfig("action_secondary", "HIT", "punch.png", VpadBridge.BTN_B, 0.77f, 0.78f, 1.0f),
            VpadSlotConfig("action_fire", "FIRE", "shoot.png", VpadBridge.BTN_B, 0.88f, 0.62f, 0.95f),
            VpadSlotConfig("action_jump", "JMP", "sprint.png", VpadBridge.BTN_X, 0.77f, 0.58f, 0.90f),
            VpadSlotConfig("action_aim", "AIM", "hud_lockon.png", VpadBridge.BTN_RIGHTSHOULDER, 0.67f, 0.70f, 0.88f),
            VpadSlotConfig("action_enter", "CAR", "enterandexit.png", VpadBridge.BTN_Y, 0.88f, 0.42f, 0.92f),
            VpadSlotConfig("action_weapon", "WPN", "wheel_fist.png", VpadBridge.CODE_R2, 0.88f, 0.18f, 1.05f),

            // === SLOT KENDARAAN ===
            VpadSlotConfig("veh_left", "<", "hud_left.png", VpadBridge.CODE_STEER_LEFT, 0.08f, 0.76f, 1.15f),
            VpadSlotConfig("veh_right", ">", "hud_right.png", VpadBridge.CODE_STEER_RIGHT, 0.19f, 0.76f, 1.15f),
            VpadSlotConfig("veh_gas", "GAS", "accelerate.png", VpadBridge.BTN_A, 0.89f, 0.76f, 1.20f),
            VpadSlotConfig("veh_brake", "BRK", "brake.png", VpadBridge.BTN_X, 0.76f, 0.80f, 1.00f),
            VpadSlotConfig("veh_hb", "HB", "handbrake.png", VpadBridge.BTN_RIGHTSHOULDER, 0.88f, 0.54f, 0.90f),
            VpadSlotConfig("veh_horn", "HRN", "horn.png", VpadBridge.BTN_LEFTSTICK, 0.12f, 0.52f, 0.80f),
            VpadSlotConfig("veh_special1", "NOS", "hud_nitro.png", VpadBridge.BTN_LEFTSHOULDER, 0.76f, 0.56f, 0.85f),
            VpadSlotConfig("veh_special2", "HYD", "hydraulicCar.png", VpadBridge.BTN_RIGHTSTICK, 0.65f, 0.56f, 0.85f),
            VpadSlotConfig("veh_fire", "RKT", "hud_rockets.png", VpadBridge.BTN_B, 0.76f, 0.38f, 0.90f),
            VpadSlotConfig("veh_bomb", "BMB", "hud_bomb.png", VpadBridge.BTN_DPAD_DOWN, 0.65f, 0.38f, 0.85f),

            // === SLOT MENU ===
            VpadSlotConfig("menu_up", "UP", "menu_up.png", VpadBridge.BTN_DPAD_UP, 0.15f, 0.58f, 1.05f),
            VpadSlotConfig("menu_down", "DN", "menu_down.png", VpadBridge.BTN_DPAD_DOWN, 0.15f, 0.80f, 1.05f),
            VpadSlotConfig("menu_left", "<", "hud_left.png", VpadBridge.BTN_DPAD_LEFT, 0.08f, 0.69f, 0.95f),
            VpadSlotConfig("menu_right", ">", "hud_right.png", VpadBridge.BTN_DPAD_RIGHT, 0.22f, 0.69f, 0.95f),
            VpadSlotConfig("menu_ok", "OK", "Yes.png", VpadBridge.BTN_A, 0.86f, 0.74f, 1.15f),
            VpadSlotConfig("menu_back", "ESC", "No.png", VpadBridge.BTN_B, 0.73f, 0.74f, 1.00f),
            VpadSlotConfig("menu_tab", "TAB", "menu_forward.png", VpadBridge.BTN_START, 0.86f, 0.50f, 0.88f),

            // === SLOT CUTSCENE & DIALOG ===
            VpadSlotConfig("cutscene_skip", "SKIP", "No.png", VpadBridge.BTN_START, 0.89f, 0.84f, 1.05f),
            VpadSlotConfig("dialog_yes", "YES", "Yes.png", VpadBridge.BTN_DPAD_RIGHT, 0.74f, 0.78f, 1.10f),
            VpadSlotConfig("dialog_no", "NO", "No.png", VpadBridge.BTN_DPAD_LEFT, 0.60f, 0.78f, 1.10f)
        )
        return VpadLayoutConfig(alpha = 0.78f, debugOverlay = false, slots = list)
    }

    fun load(context: Context): VpadLayoutConfig {
        val f = file(context)
        if (!f.exists()) return defaultLayout()
        return try {
            val obj = JSONObject(f.readText())
            val alpha = obj.optDouble("alpha", 0.78).toFloat().coerceIn(0.2f, 1.0f)
            val debug = obj.optBoolean("debugOverlay", false)
            val arr = obj.optJSONArray("slots") ?: obj.optJSONArray("buttons") ?: JSONArray()
            val defaults = defaultLayout().slots.associateBy { it.id }
            val loadedById = mutableMapOf<String, VpadSlotConfig>()

            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                val rawId = b.getString("id")
                val id = if (defaults.containsKey(rawId)) rawId else (LEGACY_ID_MAP[rawId] ?: continue)
                if (loadedById.containsKey(id)) continue
                val def = defaults[id] ?: continue
                loadedById[id] = def.copy(
                    nx = b.optDouble("nx", def.nx.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    ny = b.optDouble("ny", def.ny.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    scale = b.optDouble("scale", def.scale.toDouble()).toFloat().coerceIn(0.5f, 2.0f)
                )
            }

            val result = defaults.values.map { def -> loadedById[def.id] ?: def.copy() }.toMutableList()
            VpadLayoutConfig(alpha = alpha, debugOverlay = debug, slots = result)
        } catch (t: Throwable) {
            SaModernApp.log("VpadLayoutStore.load failed, using default: $t")
            defaultLayout()
        }
    }

    fun save(context: Context, cfg: VpadLayoutConfig) {
        val arr = JSONArray()
        for (s in cfg.slots) {
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("nx", s.nx.toDouble())
                put("ny", s.ny.toDouble())
                put("scale", s.scale.toDouble())
            })
        }
        val obj = JSONObject().apply {
            put("version", 2)
            put("alpha", cfg.alpha.toDouble())
            put("debugOverlay", cfg.debugOverlay)
            put("slots", arr)
        }
        file(context).writeText(obj.toString(2))
    }

    fun reset(context: Context): VpadLayoutConfig {
        val def = defaultLayout()
        save(context, def)
        return def
    }
}
