#include <SDL.h>
#include <android/log.h>
#include <jni.h>
#include <math.h>
#include <mutex>

#include "vpad_state_probe.h"

namespace {
std::mutex g_vpad_mutex;
int g_vpad_index = -1;
SDL_Joystick *g_vpad_joy = nullptr;
SDL_GameController *g_vpad_gc = nullptr;

inline Sint16 float_to_axis(float v) {
    if (v > 1.0f) v = 1.0f;
    if (v < -1.0f) v = -1.0f;
    return static_cast<Sint16>(v * 32767.0f);
}

inline Sint16 trigger_to_axis(float v) {
    if (v > 1.0f) v = 1.0f;
    if (v < 0.0f) v = 0.0f;
    // trigger virtual memakai rentang penuh: lepas = -32768, tekan = 32767
    return static_cast<Sint16>(v * 65535.0f - 32768.0f);
}

void ensure_virtual_controller_locked() {
    if (g_vpad_joy && g_vpad_gc)
        return;

    if (!SDL_WasInit(SDL_INIT_GAMECONTROLLER)) {
        if (SDL_InitSubSystem(SDL_INIT_JOYSTICK | SDL_INIT_GAMECONTROLLER) != 0) {
            __android_log_print(ANDROID_LOG_ERROR, "sa_modern",
                "vpad: SDL_InitSubSystem failed: %s", SDL_GetError());
            return;
        }
    }

    // 6 axis: LX, LY, RX, RY, LT, RT; 15 button standar Xbox/PS2; 0 hat (dpad via button)
    SDL_VirtualJoystickDesc desc;
    SDL_zero(desc);
    desc.version = SDL_VIRTUAL_JOYSTICK_DESC_VERSION;
    desc.type = SDL_JOYSTICK_TYPE_GAMECONTROLLER;
    desc.naxes = SDL_CONTROLLER_AXIS_MAX;
    desc.nbuttons = SDL_CONTROLLER_BUTTON_MAX;
    desc.nhats = 0;
    desc.vendor_id = 0x054C;   // Virtual PS2/DualShock-style layout
    desc.product_id = 0x0CE6;
    desc.name = "SA Modern Virtual Pad";

    g_vpad_index = SDL_JoystickAttachVirtualEx(&desc);
    if (g_vpad_index < 0) {
        __android_log_print(ANDROID_LOG_ERROR, "sa_modern",
            "vpad: SDL_JoystickAttachVirtualEx failed: %s", SDL_GetError());
        return;
    }

    // Mapping standar agar SDL_IsGameController() mengenali virtual pad
    g_vpad_joy = SDL_JoystickOpen(g_vpad_index);
    g_vpad_gc = SDL_GameControllerOpen(g_vpad_index);
    if (g_vpad_joy) {
        SDL_JoystickSetVirtualAxis(g_vpad_joy, SDL_CONTROLLER_AXIS_TRIGGERLEFT, -32768);
        SDL_JoystickSetVirtualAxis(g_vpad_joy, SDL_CONTROLLER_AXIS_TRIGGERRIGHT, -32768);
    }
    if (!g_vpad_joy || !g_vpad_gc) {
        __android_log_print(ANDROID_LOG_WARN, "sa_modern",
            "vpad: opened joy=%p gc=%p err=%s", g_vpad_joy, g_vpad_gc, SDL_GetError());
    } else {
        __android_log_print(ANDROID_LOG_INFO, "sa_modern",
            "vpad: virtual controller attached at index %d", g_vpad_index);
    }
}
} // namespace

extern "C" void vpad_init_virtual_controller() {
    std::lock_guard<std::mutex> lock(g_vpad_mutex);
    ensure_virtual_controller_locked();
}

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeInit(JNIEnv *, jclass) {
    vpad_init_virtual_controller();
}

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeSetButton(JNIEnv *, jclass, jint button, jboolean pressed) {
    std::lock_guard<std::mutex> lock(g_vpad_mutex);
    ensure_virtual_controller_locked();
    if (!g_vpad_joy) return;
    SDL_JoystickSetVirtualButton(g_vpad_joy, static_cast<int>(button), pressed ? SDL_PRESSED : SDL_RELEASED);
}

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeSetAxis(JNIEnv *, jclass, jint axis, jfloat value) {
    std::lock_guard<std::mutex> lock(g_vpad_mutex);
    ensure_virtual_controller_locked();
    if (!g_vpad_joy) return;
    if (axis == SDL_CONTROLLER_AXIS_TRIGGERLEFT || axis == SDL_CONTROLLER_AXIS_TRIGGERRIGHT) {
        SDL_JoystickSetVirtualAxis(g_vpad_joy, static_cast<int>(axis), trigger_to_axis(value));
    } else {
        SDL_JoystickSetVirtualAxis(g_vpad_joy, static_cast<int>(axis), float_to_axis(value));
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeResetAll(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_vpad_mutex);
    if (!g_vpad_joy) return;
    for (int a = 0; a < SDL_CONTROLLER_AXIS_MAX; ++a)
        SDL_JoystickSetVirtualAxis(g_vpad_joy, a,
            (a == SDL_CONTROLLER_AXIS_TRIGGERLEFT || a == SDL_CONTROLLER_AXIS_TRIGGERRIGHT) ? -32768 : 0);
    for (int b = 0; b < SDL_CONTROLLER_BUTTON_MAX; ++b)
        SDL_JoystickSetVirtualButton(g_vpad_joy, b, SDL_RELEASED);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_samodern_android_VpadBridge_nativeGetSnapshot(JNIEnv *env, jclass, jintArray outArr) {
    if (!outArr) return JNI_FALSE;
    if (env->GetArrayLength(outArr) < VPAD_SNAP_COUNT) return JNI_FALSE;
    int32_t snap[VPAD_SNAP_COUNT];
    if (!vpad_copy_snapshot(snap)) return JNI_FALSE;
    env->SetIntArrayRegion(outArr, 0, VPAD_SNAP_COUNT, reinterpret_cast<const jint *>(snap));
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeResetState(JNIEnv *, jclass) {
    vpad_reset_snapshot();
}

// geser kamera: delta mouse dikumpulkan di sini, diambil game tiap frame
static std::mutex g_cam_mutex;
static float g_cam_dx = 0.0f;
static float g_cam_dy = 0.0f;

extern "C" JNIEXPORT void JNICALL
Java_com_samodern_android_VpadBridge_nativeAddMouseDelta(JNIEnv *, jclass, jfloat dx, jfloat dy) {
    std::lock_guard<std::mutex> lock(g_cam_mutex);
    g_cam_dx += dx;
    g_cam_dy += dy;
}

extern "C" void vpad_take_mouse_delta(int *dx, int *dy) {
    std::lock_guard<std::mutex> lock(g_cam_mutex);
    *dx = static_cast<int>(g_cam_dx);
    *dy = static_cast<int>(g_cam_dy);
    g_cam_dx -= *dx; // sisa pecahan disimpan
    g_cam_dy -= *dy;
}
