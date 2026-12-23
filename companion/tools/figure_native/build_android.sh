#!/bin/sh
# Builds the figure drawer for the app, app/src/main/jniLibs/arm64-v8a/libfigure.so, and beside it libfiguredraw.so, the same drawing as
# a program for pictures made while the game runs (draw/figuredraw.cpp, FigureHelper.kt): this folder's C++, NDK clang for arm64,
# Android 10 / API 29 (the app's minSdk), release. Not in git, like libinteriors.so: a build without it shows the class emblem
# (FigureNative.available is false).
#   sh tools/figure_native/build_android.sh [<build dir>] [<output .so>]
# Needs the NDK (27.2.12479018) and the Visual Studio Build Tools' CMake + Ninja (or any CMake >= 3.16 and Ninja on PATH).
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
APP=$(cd "$HERE/../.." && pwd)/app
ROOT=$(cd "$HERE/../../.." && pwd)
BUILD=${1:-$ROOT/.bootstrap/figure-android}
OUT=${2:-$APP/src/main/jniLibs/arm64-v8a/libfigure.so}
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-}/Android/Sdk}}
NDK=${ANDROID_NDK:-$SDK/ndk/27.2.12479018}
VSCMAKE="C:/Program Files (x86)/Microsoft Visual Studio/2022/BuildTools/Common7/IDE/CommonExtensions/Microsoft/CMake"
CMAKE=${CMAKE:-$(command -v cmake || echo "$VSCMAKE/CMake/bin/cmake.exe")}
NINJA=${NINJA:-$(command -v ninja || echo "$VSCMAKE/Ninja/ninja.exe")}
"$CMAKE" -S "$HERE" -B "$BUILD" -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 \
    -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release
"$CMAKE" --build "$BUILD" --target figure figuredraw
mkdir -p "$(dirname "$OUT")"
"$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded -o "$OUT" "$BUILD/libfigure.so"
DRAW=$(dirname "$OUT")/libfiguredraw.so
"$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" --strip-unneeded -o "$DRAW" "$BUILD/libfiguredraw.so"
ls -la "$OUT" "$DRAW"
