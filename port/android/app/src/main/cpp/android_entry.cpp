#include <SDL.h>
#include <android/log.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

extern "C" int gtasa_android_main(int argc, char **argv);
extern "C" void vpad_init_virtual_controller();

static void redirect_stdio_to_file(const char *path) {
    if (!path || !*path)
        return;
    int fd = open(path, O_WRONLY | O_CREAT | O_APPEND, 0666);
    if (fd < 0)
        return;
    dup2(fd, STDOUT_FILENO);
    dup2(fd, STDERR_FILENO);
    close(fd);
    setvbuf(stdout, nullptr, _IONBF, 0);
    setvbuf(stderr, nullptr, _IONBF, 0);
}

extern "C" int SDL_main(int argc, char **argv) {
    const char *log_path = getenv("GTASA_ANDROID_LOG_FILE");
    redirect_stdio_to_file(log_path);
    fprintf(stderr, "\n[native] SDL_main started (argc=%d)\n", argc);
    __android_log_print(ANDROID_LOG_INFO, "sa_modern", "SDL_main started (argc=%d)", argc);

        // Sentuhan di menu harus jadi klik mouse. Saat in-game, overlay vpad sudah menelan sentuhan.
    SDL_SetHintWithPriority(SDL_HINT_TOUCH_MOUSE_EVENTS, "1", SDL_HINT_OVERRIDE);
    // Jangan daftarkan akselerometer sebagai joystick (penyebab menu bergerak saat HP dimiringkan).
    SDL_SetHintWithPriority(SDL_HINT_ACCELEROMETER_AS_JOYSTICK, "0", SDL_HINT_OVERRIDE);
    SDL_SetHint(SDL_HINT_MOUSE_TOUCH_EVENTS, "0");
    setenv("GTASA_PORT_RENDERER", "gles2", 0);

    // Pastikan subsystem joystick/gamecontroller aktif sebelum game loop
    SDL_InitSubSystem(SDL_INIT_JOYSTICK | SDL_INIT_GAMECONTROLLER);
    vpad_init_virtual_controller();

    int rc = gtasa_android_main(argc, argv);
    fprintf(stderr, "[native] gtasa_android_main exited with code %d\n", rc);
    return rc;
}
