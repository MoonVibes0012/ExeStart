#!/usr/bin/env bash
# ExeStart — build runtime untuk rev A: Box64 (bionic) + Hangover Wine (bionic, eksperimental).
#
# AUDIT rev A (lihat docs/HANGOVER_BUILD_AUDIT.md):
#  - Script asli merujuk repo yang TIDAK ADA (AndreRH/hangover-wine, AndreRH/hangover-wowbox64 → 404)
#    dan memakai branch floating `main`. Diperbaiki: superproject AndreRH/hangover (tag stabil)
#    + submodule wine (branch arm64ec) + box64 (tag v0.3.8), semua dipin commit SHA.
#  - Build bionic Wine bersifat EKSPERIMENTAL (upstream Wine mendukung host aarch64-linux-android;
#    branch arm64ec Hangover resminya menarget glibc). Kegagalan stage wine → exit non-zero →
#    workflow membangun APK no-wine (fallback desain rev A, exit 127 di Start).
#
# BUTUH: ~5 GB disk bebas, ≥ 4 GB RAM, NDK r27+ ($ANDROID_NDK_HOME/$_ROOT), mingw tidak dibutuhkan.
# Output: app/src/main/jniLibs/arm64-v8a/libbox64.so (+ libwine*.so jika stage wine sukses)
#         + assets support files → app/src/main/assets/wine/
# Cache:  ~/.cache/exestart-hangover/ (idempotent, stage .done marker)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${EXESTART_CACHE:-$HOME/.cache/exestart-hangover}"
JNILIBS="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/app/src/main/assets/wine"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:?set ANDROID_NDK_HOME or ANDROID_NDK_ROOT}}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"

# ---- pins (commit SHA / tag; JANGAN floating) ----
PIN_HANGOVER="${PIN_HANGOVER:-56e385b7ff490edd281b288f420677093563560b}"   # tag hangover-11.16
PIN_WINE="${PIN_WINE:-4ddf1ba125d126a583e064172e1c114a3f0e6de0}"           # AndreRH/wine branch arm64ec
PIN_BOX64="${PIN_BOX64:-81c56d7155cdd7a4c49173a2fe4d7bdd87698683}"         # ptitSeb/box64 tag v0.3.8
PIN_WOWBOX64="${PIN_WOWBOX64:-2f130fab1d6e1a4ee8a71dc60cfdfcc839ad192a}"   # AndreRH/box64 branch wow64
PIN_LLVM_MINGW="${PIN_LLVM_MINGW:-20261215}"                               # mstorsjo/llvm-mingw release

mkdir -p "$CACHE" "$JNILIBS" "$ASSETS"

retry() { # retry <n> <cmd...>
  local n=$1; shift
  for i in $(seq 1 "$n"); do
    if "$@"; then return 0; fi
    echo "[retry $i/$n] gagal: $*" >&2; sleep 15
  done
  return 1
}

clone_pin() { # clone_pin <url> <dir> <ref-sha-or-tag>
  local url=$1 dir=$2 ref=$3
  if [ -d "$dir/.git" ]; then
    ( cd "$dir" && git fetch --depth 1 origin "$ref" && git checkout --force FETCH_HEAD ) && return 0
  fi
  rm -rf "$dir"
  retry 3 git clone --depth 1 "$url" "$dir"
  ( cd "$dir" && git fetch --depth 1 origin "$ref" && git checkout --force FETCH_HEAD )
}

echo "[1/4] box64 (DynaRec x86_64→ARM64, bionic via NDK) — pin $PIN_BOX64"
if [ ! -f "$CACHE/box64/.done" ]; then
  clone_pin https://github.com/ptitSeb/box64.git "$CACHE/box64" "$PIN_BOX64"
  cmake -S "$CACHE/box64" -B "$CACHE/box64/build-android" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
    -DARM_DYNAREC=ON -DANDROID_ARM_MODE=arm \
    -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_C_FLAGS="-DTERMUX -Wl,-soname,libbox64.so"
  cmake --build "$CACHE/box64/build-android" -j"$(nproc)" --target box64
  cp "$CACHE/box64/build-android/box64" "$JNILIBS/libbox64.so"
  touch "$CACHE/box64/.done"
fi

echo "[2/4] hangover superproject + submodule wine (arm64ec) — pin $PIN_HANGOVER / wine $PIN_WINE"
if [ ! -f "$CACHE/hangover/.done" ]; then
  clone_pin https://github.com/AndreRH/hangover.git "$CACHE/hangover" "$PIN_HANGOVER"
  # ganti submodule pointer supaya pas dengan pin (tanpa full history)
  ( cd "$CACHE/hangover"
    git config submodule.wine.url https://github.com/AndreRH/wine.git
    rm -rf wine
    retry 3 git clone --depth 1 https://github.com/AndreRH/wine.git wine
    ( cd wine && git fetch --depth 1 origin "$PIN_WINE" && git checkout --force FETCH_HEAD )
  )
  touch "$CACHE/hangover/.done"
fi

echo "[3/4] wine bionic cross-build via NDK autoconf (EKSPERIMENTAL)"
if [ ! -f "$CACHE/wine-dist/.done" ]; then
  export PATH="$TOOLCHAIN/bin:$PATH"
  export CC=aarch64-linux-android26-clang CXX=aarch64-linux-android26-clang++
  export AR=llvm-ar RANLIB=llvm-ranlib LD=ld.lld STRIP=llvm-strip
  mkdir -p "$CACHE/wine-build"
  ( cd "$CACHE/wine-build"
    "$CACHE/hangover/wine/configure" \
      --prefix="$CACHE/wine-dist" \
      --host=aarch64-linux-android \
      --without-x --without-freetype --without-fontconfig \
      --without-cups --without-dbus --without-pulse \
      --without-gstreamer --without-oss --without-mingw \
      --disable-tests
    make -j"$(nproc)"
    make install
  )
  # launcher wine64 → libwine64.so agar diekstrak Android ke nativeLibraryDir
  if [ -f "$CACHE/wine-dist/bin/wine64" ]; then
    cp "$CACHE/wine-dist/bin/wine64" "$JNILIBS/libwine64.so"
  fi
  cp -r "$CACHE/wine-dist/lib"/* "$ASSETS/" 2>/dev/null || true
  touch "$CACHE/wine-dist/.done"
fi

echo "[4/4] verifikasi .so arm64"
bash "$ROOT/tools/check-arm-compat.sh" "$JNILIBS"
[ -f "$JNILIBS/libbox64.so" ] || { echo "FATAL: libbox64.so tidak ada"; exit 1; }
echo "OK — jniLibs:"; ls -lh "$JNILIBS"
