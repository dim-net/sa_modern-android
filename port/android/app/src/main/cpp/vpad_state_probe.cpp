#include "vpad_state_probe.h"

#include <atomic>
#include <mutex>
#include <cstring>

// Real src/Game/ headers (compiled with -funsigned-char -include precompiled.h).
#include "Animation/CutsceneMgr.h"
#include "Control/conversations.h"
#include "win/GameState.h"
#include "Core/ModelIds.h"
#include "Core/ModelIndices.h"
#include "Core/Pools.h"
#include "Core/player.h"
#include "FrontEnd/Frontend.h"
#include "ModelInfo/VehicleModelInfo.h"
#include "Peds/Ped.h"
#include "Peds/PedIntelligence.h"
#include "Peds/PlayerPed.h"
#include "Vehicles/Vehicle.h"
#include "Weapons/Weapon.h"
#include "Weapons/WeaponInfo.h"
#include "win/osw.h"

namespace {
std::mutex g_snap_mutex;
int32_t g_snap[VPAD_SNAP_COUNT] = {0};
std::atomic<bool> g_has_snapshot{false};
std::atomic<int32_t> g_generation{0};

bool check_has_hydraulics(CVehicle *veh) {
    if (!veh) return false;
    int16 *upgrades = veh->GetVehicleUpgradeArray();
    if (!upgrades) return false;
    for (int i = 0; i < NUM_VEHICLE_UPGRADES; ++i) {
        if (upgrades[i] > 0 && static_cast<uint16_t>(upgrades[i]) == MI_HYDRAULICS) {
            return true;
        }
    }
    return false;
}

bool check_has_rockets(uint32_t modelId) {
    return modelId == MODEL_HYDRA ||
           modelId == MODEL_HUNTER ||
           modelId == MODEL_RHINO ||
           modelId == MODEL_RUSTLER;
}

// 0 = tidak ada, selain itu = tipe kendaraan terdekat + 1 (tank = 101)
int32_t nearby_vehicle_code(CPlayerPed *player) {
    if (!player || !CPools::ms_pVehiclePool) return 0;
    CVehiclePool &pool = CPools::GetVehiclePool();
    const CVector pPos = player->GetPosition();
    const int32 size = pool.GetSize();
    float best = 1.0e9f;
    int32_t code = 0;
    for (int32 i = 0; i < size; ++i) {
        if (pool.GetIsFree(i)) continue;
        CVehicle *veh = pool.GetSlot(i);
        if (!veh || !veh->CanBeDriven()) continue;
        const CVector vPos = veh->GetPosition();
        const float dx = vPos.x - pPos.x;
        const float dy = vPos.y - pPos.y;
        const float dz = vPos.z - pPos.z;
        if (dz > 2.5f || dz < -2.5f) continue;
        const int32_t type = static_cast<int32_t>(veh->GetVehicleType());
        // jarak dihitung dari pusat kendaraan, jadi radius ikut ukurannya
        float radius = 3.5f;
        if (type == 2 || type == 9 || type == 10) radius = 2.2f;      // quad, motor, sepeda
        else if (type == 3 || type == 5 || type == 6) radius = 5.0f;  // heli, perahu, kereta
        else if (type == 4) radius = 7.0f;                            // pesawat
        const float d2 = dx * dx + dy * dy + dz * dz;
        if (d2 <= radius * radius && d2 < best) {
            best = d2;
            code = (veh->GetModelIndex() == MODEL_RHINO ? 100 : type) + 1;
        }
    }
    return code;
}

bool check_dialog_active() {
    // CPedToPlayerConversations: active when not inactive
    if (CPedToPlayerConversations::m_State != CPedToPlayerConversations::P2PSTATE_INACTIVE) {
        return true;
    }
    return CConversations::IsConversationGoingOn();
}
} // namespace

extern "C" void vpad_update_snapshot_from_game_thread(void) {
    int32_t next[VPAD_SNAP_COUNT] = {0};
    next[VPAD_SNAP_VEHICLE_TYPE] = VEHICLE_TYPE_NONE;
    next[VPAD_SNAP_WEAPON_ID] = WEAPONTYPE_UNARMED;
    next[VPAD_SNAP_GAME_STATE] = static_cast<int32_t>(gGameState);

    const bool playing = (gGameState == GS_PLAYING_GAME);
    const bool inMenu = (!playing) || FrontEndMenuManager.m_bMenuActive;
    const bool inCutscene = playing && CCutsceneMgr::IsCutsceneRunning();

    next[VPAD_SNAP_IN_CUTSCENE] = inCutscene ? 1 : 0;
    next[VPAD_SNAP_IN_MENU] = inMenu ? 1 : 0;

    if (playing && !inMenu && !inCutscene) {
        next[VPAD_SNAP_IN_DIALOG] = check_dialog_active() ? 1 : 0;

        CPlayerPed *player = FindPlayerPed();
        if (player) {
            const int32 pedState = player->GetPedState();
            const bool deadOrWasted = (pedState == PED_DEAD || pedState == PED_DIE ||
                                       pedState == PED_DIE_BY_STEALTH || pedState == PED_ARRESTED);

            if (!deadOrWasted) {
                CWeapon *wpn = player->GetWeapon();
                const int32 wpnType = wpn ? static_cast<int32>(wpn->GetWeaponType()) : WEAPONTYPE_UNARMED;
                next[VPAD_SNAP_WEAPON_ID] = wpnType;

                if (player->m_nPedFlags.bInVehicle && player->m_pMyVehicle) {
                    CVehicle *veh = player->m_pMyVehicle;
                    const uint32_t modelId = veh->GetModelIndex();
                    next[VPAD_SNAP_IN_VEHICLE] = 1;
                    // Encode Rhino tank distinctly using a sentinel (-2) or handle in Kotlin via model check.
                    // We pass exact VehicleType; for MODEL_RHINO we map to a dedicated code 100.
                    next[VPAD_SNAP_VEHICLE_TYPE] = (modelId == MODEL_RHINO)
                        ? 100
                        : static_cast<int32_t>(veh->GetVehicleType());
                    next[VPAD_SNAP_HAS_NITRO] = (veh->m_nNitroBoosts > 0) ? 1 : 0;
                    next[VPAD_SNAP_HAS_HYDRAULICS] = check_has_hydraulics(veh) ? 1 : 0;
                    next[VPAD_SNAP_HAS_ROCKETS] = check_has_rockets(modelId) ? 1 : 0;
                    next[VPAD_SNAP_HAS_BOMB] = (veh->BombOnBoard != CARBOMB_NONE) ? 1 : 0;
                } else {
                    if (wpnType == WEAPONTYPE_PARACHUTE) {
                        next[VPAD_SNAP_ON_PARACHUTE] = 1;
                    }
                    CPedIntelligence *intel = player->GetPedIntelligence();
                    if (intel) {
                        if (intel->GetTaskJetPack() != nullptr) {
                            next[VPAD_SNAP_ON_JETPACK] = 1;
                        }
                        if (intel->GetTaskSwim() != nullptr) {
                            next[VPAD_SNAP_IS_SWIMMING] = 1;
                        }
                    }
                    next[VPAD_SNAP_IS_AIMING] = player->m_nPedFlags.bIsAimingGun ? 1 : 0;
                    next[VPAD_SNAP_CAN_ENTER_VEHICLE] = nearby_vehicle_code(player);
                }
            }
        }
    }

    const int32_t gen = ++g_generation;
    next[VPAD_SNAP_GENERATION] = gen;

    {
        std::lock_guard<std::mutex> lock(g_snap_mutex);
        std::memcpy(g_snap, next, sizeof(g_snap));
    }
    g_has_snapshot.store(true, std::memory_order_release);
}

extern "C" int vpad_copy_snapshot(int32_t out[VPAD_SNAP_COUNT]) {
    if (!out || !g_has_snapshot.load(std::memory_order_acquire)) {
        return 0;
    }
    std::lock_guard<std::mutex> lock(g_snap_mutex);
    std::memcpy(out, g_snap, sizeof(g_snap));
    return 1;
}

extern "C" void vpad_reset_snapshot(void) {
    std::lock_guard<std::mutex> lock(g_snap_mutex);
    std::memset(g_snap, 0, sizeof(g_snap));
    g_snap[VPAD_SNAP_VEHICLE_TYPE] = VEHICLE_TYPE_NONE;
    g_snap[VPAD_SNAP_IN_MENU] = 1;
    g_snap[VPAD_SNAP_WEAPON_ID] = WEAPONTYPE_UNARMED;
    g_has_snapshot.store(false, std::memory_order_release);
}
