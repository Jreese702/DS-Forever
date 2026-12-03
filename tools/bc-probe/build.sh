#!/bin/bash
# libdsf_bc_probe.so, THE PHONE'S OWN VULKAN BC ANSWER (fix/duo-city-memory, test 1561). Its own small library because the APK takes a
# PREBUILT libvulkan_renderer.so (app/src/modern/jniLibs/arm64-v8a, unchanged since 8d66b1042) and the app module has no
# externalNativeBuild: a source added to app/src/main/cpp/CMakeLists.txt is never compiled (the 1561 release JNI gate: no
# Java_app_gamenative_ui_screen_wow_VulkanBcProbe_read in the renderer). One C file, dsf_bc_probe.c, dlopen()s the phone's
# libvulkan.so at run time, so the library links nothing but libc / libdl.
#
# Run from the repo root, in Git Bash (Windows NDK) or Linux / WSL:
#   NDK=/path/to/android-ndk-r27c bash tools/bc-probe/build.sh
# It writes app/src/modern/jniLibs/arm64-v8a/libdsf_bc_probe.so, checks the JNI export with llvm-nm -D and prints the sha256, which
# must match PINNED below (same NDK, same flags = the same bytes: no build id, file paths mapped away).
#
# NDK: r27c (27.2.12479018), clang for aarch64-linux-android29 (the modern flavour's minSdk 29), 16 KB pages like the renderer.
set -eo pipefail
NDK=${NDK:-$LOCALAPPDATA/Android/Sdk/ndk/27.2.12479018}
NDK_REV=27.2.12479018
PINNED=b6e13e90869e76b512bb314de6038e430fc93c9255c8255b1b52bd240e7197f0
API=29
S=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$S/../.." && pwd)
OUT=$ROOT/app/src/modern/jniLibs/arm64-v8a/libdsf_bc_probe.so
grep -q "Pkg.Revision = $NDK_REV" "$NDK/source.properties" || { echo "need NDK $NDK_REV at $NDK" >&2; exit 1; }
HOST=linux-x86_64; EXE=
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) HOST=windows-x86_64; EXE=.exe ;; esac
TC=$NDK/toolchains/llvm/prebuilt/$HOST/bin
cd "$S"
"$TC/clang$EXE" --target=aarch64-linux-android$API -shared -fPIC -O2 -Wall -Werror -fvisibility=hidden \
    -ffile-prefix-map="$S"=. -fdebug-prefix-map="$S"=. -g0 \
    -Wl,--build-id=none -Wl,-z,max-page-size=16384 -Wl,--gc-sections -Wl,-s \
    -o "$OUT" dsf_bc_probe.c -ldl
"$TC/llvm-nm$EXE" -D --defined-only "$OUT" | grep -q " T Java_app_gamenative_ui_screen_wow_VulkanBcProbe_read$" \
    || { echo "the JNI export is missing" >&2; exit 1; }
SUM=$(sha256sum "$OUT" | cut -d' ' -f1)
echo "libdsf_bc_probe.so sha256 $SUM (NDK $NDK_REV, API $API)"
"$TC/llvm-readelf$EXE" -d "$OUT" | grep NEEDED
[ "$SUM" = "$PINNED" ] || echo "NOTE: not the pinned $PINNED" >&2
