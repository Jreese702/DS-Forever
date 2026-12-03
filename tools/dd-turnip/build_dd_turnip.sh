#!/bin/bash
# DD-TURNIP 1.1.0 REBUILT BY DS FOREVER (the owner, 2026-12-02: "Download + rebuild"): DroidDeck's DD-Turnip v1.1.0 source (Mesa
# 27.0.0-devel 15c6fd6181 + the DD-Turnip patch set, GPL-3.0) cross-compiled for Android arm64 with the DD-Turnip ANDROID patch series
# kept and ONE local change, our vk_icd export patch (tools/turnip-test/mkpatch.py; the same diff as the Mesa 26.3.1 test driver), so
# the library exports vk_icdGetInstanceProcAddr / vk_icdGetPhysicalDeviceProcAddr / vk_icdNegotiateLoaderICDInterfaceVersion next to
# HMI like our other drivers. Compiler and Meson options are our Mesa 26.3.1 recipe's (tools/turnip-test/build_mesa.sh: NDK r27c,
# API 29, --wrap-mode=nofallback) plus DroidDeck's own C flags their NDK-compat edits need.
#
# Run in WSL (Ubuntu) with an Android NDK r27c and meson / ninja / mako / git:
#   DD_SOURCE=/path/DD-Turnip-v1.1.0-source.tar.xz NDK=/root/ndk W=/root/dsf-1202 bash tools/dd-turnip/build_dd_turnip.sh
# then, on Windows:  python -I tools/dd-turnip/pack.py --built <W>/pack-input <out dir>
#
# The tarball is untrusted input: it is checked against its pinned sha256 (= GitHub's asset digest) and extracted fresh into $W/src.
# Nothing in it is run EXCEPT the DD-Turnip patch series for the android target, which this script applies itself in series.json's
# order (the same thing drivers/scripts/apply_patches.py does): its .patch files with `git apply`, its .py edit scripts with
# `python3 -E -s` (their own folder first on the path, for their mesa_edit helper) from a copy of the patches folder outside the
# Mesa tree. Those scripts were read before the first build (2026-12-02): each only rewrites named Mesa source files by exact-anchor text replacement (mesa_edit.replace), imports only sys / re / shutil /
# pathlib, and add_aimapper_gralloc.py copies aimapper/u_gralloc_aimapper.c into src/util/u_gralloc/. No network, no subprocess.
# DroidDeck's build_android.sh / fetch_mesa.sh / package_bundle.py are NOT run.
set -eo pipefail
: "${DD_SOURCE:?set DD_SOURCE to the verified DD-Turnip-v1.1.0-source.tar.xz}"
W=${W:-/root/dsf-1202}
NDK=${NDK:-/root/ndk}
S=$(cd "$(dirname "$0")" && pwd)
API=29
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
TOP=$W/src/DD-Turnip-v1.1.0-source
SRC=$W/mesa
PATCHES=$W/dd-patches
BUILD=$W/build
PREFIX=$W/install
LOG=$W/build.log
DIFF=0001-android-export-vk_icd-entrypoints.diff

echo "3738919052d479f603dabd79263ae06ae0a8a8af28f20976c44293d2751e7590  $DD_SOURCE" | sha256sum -c -
grep -q "Pkg.Revision = 27.2.12479018" "$NDK/source.properties"

# a fresh, pristine tree every run (the edit scripts are not idempotent for every anchor)
rm -rf "$W/src" "$SRC" "$PATCHES" "$W/pristine"
mkdir -p "$W/src"
tar -xJf "$DD_SOURCE" -C "$W/src"
grep -qx "27.0.0-devel" "$TOP/mesa/VERSION"
cp -a "$TOP/mesa" "$SRC"
cp -a "$TOP/drivers/patches" "$PATCHES"

# the DD-Turnip android series, in series.json's order (read with python's json; nothing from the tarball is imported for it)
python3 -I - "$PATCHES/series.json" > "$W/series-android.txt" <<'PY'
import json, sys
for e in json.load(open(sys.argv[1])):
    if "android" in e["targets"]:
        print(e["file"])
PY
: > "$W/patch.log"
while read -r f; do
  echo "== $f" | tee -a "$W/patch.log"
  case "$f" in
    *.py)    ( cd "$SRC" && python3 -E -s "$PATCHES/$f" ) >> "$W/patch.log" 2>&1 ;;
    *.patch) ( cd "$SRC" && git apply --whitespace=nowarn "$PATCHES/$f" ) >> "$W/patch.log" 2>&1 ;;
    *)       echo "unknown patch kind: $f"; exit 1 ;;
  esac
done < "$W/series-android.txt"

# ONE local change on top: our vk_icd export patch (exactly the Mesa 26.3.1 test driver's diff)
mkdir -p "$W/pristine/src/vulkan"
cp "$SRC/src/vulkan/vulkan-android.sym" "$SRC/src/vulkan/vulkan-icd-android-symbols.txt" "$W/pristine/src/vulkan/"
python3 -I "$S/../turnip-test/mkpatch.py" "$SRC"
( cd "$W"; for f in vulkan-android.sym vulkan-icd-android-symbols.txt; do
    diff -u --label "a/src/vulkan/$f" --label "b/src/vulkan/$f" "pristine/src/vulkan/$f" "mesa/src/vulkan/$f" || true
  done ) > "$W/$DIFF"
cmp "$W/$DIFF" "$S/../turnip-test/$DIFF"

cat > "$W/android-aarch64.ini" <<EOF
[binaries]
ar = '$TC/llvm-ar'
c = ['$TC/aarch64-linux-android$API-clang']
cpp = ['$TC/aarch64-linux-android$API-clang++', '-fno-exceptions', '-fno-unwind-tables', '-fno-asynchronous-unwind-tables', '--start-no-unused-arguments', '-static-libstdc++', '--end-no-unused-arguments']
c_ld = 'lld'
cpp_ld = 'lld'
strip = '$TC/llvm-strip'
pkg-config = ['env', 'PKG_CONFIG_LIBDIR=$W/nopc', '/usr/bin/pkg-config']

[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'armv8'
endian = 'little'
EOF
mkdir -p "$W/nopc"

rm -rf "$BUILD" "$PREFIX"
cd "$SRC"
# No network fetches during configure: drop any wrap downloads and forbid fallbacks.
rm -rf subprojects/packagecache
# DroidDeck's C flags (drivers/scripts/build_android.sh): their NDK-compat edits rely on them
flags="-D__ANDROID__ -Wno-error -Wno-deprecated-declarations -Wno-incompatible-pointer-types-discards-qualifiers -Wno-incompatible-pointer-types"
CFLAGS="$flags" CXXFLAGS="$flags" meson setup "$BUILD" \
  --wrap-mode=nofallback \
  --cross-file "$W/android-aarch64.ini" \
  --prefix "$PREFIX" \
  -Dbuildtype=release \
  -Db_lto=false \
  -Dstrip=true \
  -Dplatforms=android \
  -Dplatform-sdk-version=$API \
  -Dandroid-stub=true \
  -Dandroid-libbacktrace=disabled \
  -Dgallium-drivers= \
  -Dvulkan-drivers=freedreno \
  -Dvulkan-beta=true \
  -Dfreedreno-kmds=kgsl \
  -Dopengl=false \
  -Degl=disabled \
  -Dgles1=disabled \
  -Dgles2=disabled \
  -Dglx=disabled \
  -Dgbm=disabled \
  -Dllvm=disabled \
  -Dxmlconfig=disabled \
  -Dzstd=disabled \
  -Dvalgrind=disabled \
  -Dlibunwind=disabled \
  -Dbuild-tests=false \
  -Dvideo-codecs= \
  -Dwerror=false \
  > "$W/setup.log" 2>&1 || { tail -40 "$W/setup.log"; exit 1; }
tail -40 "$W/setup.log"
ninja -C "$BUILD" -j"$(nproc)" install > "$LOG" 2>&1 || { grep -nE "error:|FAILED" "$LOG" | head -30; exit 1; }
tail -3 "$LOG"

# the folder pack.py --built reads: the library, our diff, the series applied, the patch log
OUT=$W/pack-input
rm -rf "$OUT"; mkdir -p "$OUT"
cp "$PREFIX/lib/libvulkan_freedreno.so" "$W/$DIFF" "$W/series-android.txt" "$W/patch.log" "$OUT/"
sha256sum "$OUT/libvulkan_freedreno.so"
echo "pack input: $OUT"
