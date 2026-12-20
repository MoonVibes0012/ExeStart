#!/usr/bin/env bash
# ExeStart — cross-compile Hangover (Wine bionic) + Box64 untuk arm64-v8a.
# BUTUH: mesin ≥ 15 GB bebas, ≥ 8 GB RAM (sandbox 2core/3GB tidak cukup — lihat HANDOFF.md).
# Output: app/src/main/jniLibs/arm64-v8a/{libwine64.so,libbox64.so} + assets support files.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="$ROOT/tools/.cache"; JNILIBS="$ROOT/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$CACHE" "$JNILIBS"
PIN_WINE=${PIN_WINE:-main}          # pin commit untuk reproducible build
PIN_BOX64=${PIN_BOX64:-main}

echo "[1/4] hangover-wine (Wine ARM64 bionic-native)"
if [ ! -f "$CACHE/hangover-wine/.done" ]; then
  git -C "$CACHE" clone --depth 1 -b "$PIN_WINE" https://github.com/AndreRH/hangover-wine 2>/dev/null || true
  cd "$CACHE/hangover-wine"
  # Wine build bionic via NDK autoconf — lihat docs hangover:
  # ./configure --with-mingw x86_64-w64-mingw32 --host aarch64-linux-android ...
  # Detail lengkap: https://github.com/AndreRH/hangover (build instructions, section Android)
  mkdir -p build && cd build
  ../configure --prefix="$CACHE/wine-dist" \
    --host=aarch64-linux-android \
    --with-mingw=x86_64-w64-mingw32 \
    --without-x --without-freetype
  make -j"$(nproc)"
  make install
  cp "$CACHE/wine-dist/bin/wine64" "$JNILIBS/libwine64.so"   # rename → auto-extract Android
  touch "$CACHE/hangover-wine/.done"
fi

echo "[2/4] box64 (DynaRec x86_64→ARM64)"
if [ ! -f "$CACHE/box64/.done" ]; then
  git -C "$CACHE" clone --depth 1 -b "$PIN_BOX64" https://github.com/ptitSeb/box64 2>/dev/null || true
  cd "$CACHE/box64"
  mkdir -p build && cd build
  NDK="${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
  TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
  cmake .. -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 \
    -DCMAKE_BUILD_TYPE=RelWithDebInfo
  make -j"$(nproc)"
  cp box64 "$JNILIBS/libbox64.so"
  touch "$CACHE/box64/.done"
fi

echo "[3/4] WoW64 glue (hangover-wowbox64)"
git -C "$CACHE" clone --depth 1 https://github.com/AndreRH/hangover-wowbox64 2>/dev/null || true
# box64cpu.dll / fexcore.dll hasil build wowbox64 → assets/wine/

echo "[4/4] verifikasi"
file "$JNILIBS/libwine64.so" "$JNILIBS/libbox64.so"
ls -lh "$JNILIBS"
