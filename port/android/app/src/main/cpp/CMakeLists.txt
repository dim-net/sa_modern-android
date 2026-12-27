cmake_minimum_required(VERSION 3.22.1)
project(sa_modern_android C CXX)

get_filename_component(ANDROID_PORT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../" ABSOLUTE)
get_filename_component(REPO_ROOT "${ANDROID_PORT_DIR}/../.." ABSOLUTE)
set(DEPS_DIR "${ANDROID_PORT_DIR}/thirdparty")

# 1. SDL2 (shared library: dimuat SDLActivity)
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST OFF CACHE BOOL "" FORCE)
set(SDL_VULKAN OFF CACHE BOOL "" FORCE)
add_subdirectory("${DEPS_DIR}/SDL2" "${CMAKE_BINARY_DIR}/SDL2")

# 2. OpenAL Soft (>= 1.21, butuh AL_SOFT_callback_buffer)
set(LIBTYPE "SHARED" CACHE STRING "" FORCE)
set(ALSOFT_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ALSOFT_TESTS OFF CACHE BOOL "" FORCE)
set(ALSOFT_UTILS OFF CACHE BOOL "" FORCE)
set(ALSOFT_INSTALL OFF CACHE BOOL "" FORCE)
set(ALSOFT_REQUIRE_OPENSL ON CACHE BOOL "" FORCE)
add_subdirectory("${DEPS_DIR}/openal-soft" "${CMAKE_BINARY_DIR}/openal-soft")

# 3. libogg & libvorbis (static)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(INSTALL_CMAKE_PACKAGE_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory("${DEPS_DIR}/ogg" "${CMAKE_BINARY_DIR}/ogg")
set(OGG_INCLUDE_DIR "${DEPS_DIR}/ogg/include" CACHE PATH "" FORCE)
set(OGG_LIBRARY ogg CACHE STRING "" FORCE)
add_subdirectory("${DEPS_DIR}/vorbis" "${CMAKE_BINARY_DIR}/vorbis")

# Sediakan header shim android_backtrace.h & sys/timeb.h
include_directories("${CMAKE_CURRENT_SOURCE_DIR}")

# 4. Port Linux -> target libmain.so
set(GTASA_PORT_RENDERER "gles2" CACHE STRING "" FORCE)
set(GTASA_PORT_VULKAN "off" CACHE STRING "" FORCE)
set(GTASA_PORT_MOVIES "null" CACHE STRING "" FORCE)
set(GTASA_PORT_USERTRACKS "null" CACHE STRING "" FORCE)
set(GTASA_PORT_AUDIO "openal" CACHE STRING "" FORCE)
set(GTASA_PORT_WINDOW "sdl2" CACHE STRING "" FORCE)

add_subdirectory("${REPO_ROOT}/port/linux" "${CMAKE_BINARY_DIR}/gtasa_linux")

# Probe state game untuk vpad dinamis (pakai flag -funsigned-char & precompiled.h seperti src/Game)
set_source_files_properties("${CMAKE_CURRENT_SOURCE_DIR}/vpad_state_probe.cpp" PROPERTIES
    COMPILE_OPTIONS "-funsigned-char;-include;${REPO_ROOT}/src/Game/precompiled.h"
)

# Tambahkan entry point SDL_main, virtual pad bridge, state probe, & library Android ke libmain.so
target_sources(main PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/android_entry.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/vpad_bridge.cpp"
    "${CMAKE_CURRENT_SOURCE_DIR}/vpad_state_probe.cpp"
)
target_include_directories(main PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}"
    "${REPO_ROOT}/src"
    "${REPO_ROOT}/src/Game"
    "${REPO_ROOT}/src/RenderWare"
)
target_link_libraries(main PRIVATE SDL2::SDL2 OpenAL vorbisfile ogg log android)
target_link_options(main PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections" "-Wl,--icf=safe")
