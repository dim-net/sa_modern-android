#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
DEPS_DIR="${SCRIPT_DIR}/thirdparty"

echo "=== 1. Inisialisasi submodul gtasamf ==="
git -C "${REPO_ROOT}" submodule update --init thirdparty/gtasamf

echo "=== 2. Clone dependensi native Android ==="
mkdir -p "${DEPS_DIR}"
[ -d "${DEPS_DIR}/SDL2" ]        || git clone --depth 1 --branch release-2.30.11 https://github.com/libsdl-org/SDL.git "${DEPS_DIR}/SDL2"
[ -d "${DEPS_DIR}/openal-soft" ] || git clone --depth 1 --branch 1.23.1 https://github.com/kcat/openal-soft.git "${DEPS_DIR}/openal-soft"
[ -d "${DEPS_DIR}/ogg" ]         || git clone --depth 1 --branch v1.3.5 https://github.com/xiph/ogg.git "${DEPS_DIR}/ogg"
[ -d "${DEPS_DIR}/vorbis" ]      || git clone --depth 1 --branch v1.3.7 https://github.com/xiph/vorbis.git "${DEPS_DIR}/vorbis"

echo "=== 3. Salin Java SDLActivity bawaan SDL2 ==="
JAVA_SDL_DIR="${SCRIPT_DIR}/app/src/main/java/org/libsdl/app"
mkdir -p "${JAVA_SDL_DIR}"
cp -r "${DEPS_DIR}/SDL2/android-project/app/src/main/java/org/libsdl/app/"* "${JAVA_SDL_DIR}/"

echo "=== Selesai! Lanjut jalankan: cd port/android && ./gradlew assembleDebug ==="
