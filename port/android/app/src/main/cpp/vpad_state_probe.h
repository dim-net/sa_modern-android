#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// Must stay in sync with VpadBridge.kt SNAPSHOT_* indices.
enum VpadSnapshotIndex {
    VPAD_SNAP_IN_CUTSCENE = 0,
    VPAD_SNAP_IN_MENU = 1,
    VPAD_SNAP_IN_DIALOG = 2,
    VPAD_SNAP_IN_VEHICLE = 3,
    VPAD_SNAP_VEHICLE_TYPE = 4,     // VehicleModelInfo.h VehicleType (-1 if none)
    VPAD_SNAP_HAS_NITRO = 5,
    VPAD_SNAP_HAS_HYDRAULICS = 6,
    VPAD_SNAP_HAS_ROCKETS = 7,
    VPAD_SNAP_HAS_BOMB = 8,
    VPAD_SNAP_ON_PARACHUTE = 9,
    VPAD_SNAP_ON_JETPACK = 10,
    VPAD_SNAP_IS_SWIMMING = 11,
    VPAD_SNAP_IS_AIMING = 12,
    VPAD_SNAP_WEAPON_ID = 13,       // WeaponInfo.h eWeaponType
    VPAD_SNAP_CAN_ENTER_VEHICLE = 14,
    VPAD_SNAP_GAME_STATE = 15,      // GameState.h gGameState
    VPAD_SNAP_GENERATION = 16,      // Incremented each update on game thread
    VPAD_SNAP_COUNT = 17
};

// Called strictly on the game thread (once per frame from osw_linux.cpp).
void vpad_update_snapshot_from_game_thread(void);

// Called from Android JNI / UI thread to read latest snapshot safely.
// Returns 1 if at least one game-thread snapshot has been recorded, 0 otherwise.
int vpad_copy_snapshot(int32_t out[VPAD_SNAP_COUNT]);

// Clears cached snapshot state (e.g. on pause/resume/restart).
void vpad_reset_snapshot(void);

#ifdef __cplusplus
}
#endif
