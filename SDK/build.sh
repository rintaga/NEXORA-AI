#!/bin/sh
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
WORK="$HERE/build"
NDK_BUILD=${NDK_BUILD:-ndk-build}

if ! command -v "$NDK_BUILD" >/dev/null 2>&1; then
    echo "ndk-build tidak ditemukan. Jalankan: NDK_BUILD=/path/ke/ndk/ndk-build sh build.sh"
    exit 1
fi

mkdir -p "$WORK"

"$NDK_BUILD" \
    NDK_PROJECT_PATH="$WORK" \
    APP_BUILD_SCRIPT="$HERE/Android.mk" \
    NDK_APPLICATION_MK="$HERE/Application.mk" \
    NDK_OUT="$WORK/obj" \
    NDK_LIBS_OUT="$WORK/libs" \
    "$@"

echo "Hasil: $WORK/libs/armeabi-v7a/libSAUnrealLayer.so"
