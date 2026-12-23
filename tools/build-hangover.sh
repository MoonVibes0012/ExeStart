#!/usr/bin/env bash
# ExeStart — build runtime rev B: Box64 (bionic, NDK) + Wine bionic (eksperimen berlapis).
#
# AUDIT + iterasi CI: lihat docs/HANGOVER_BUILD_AUDIT.md, docs/WINE_ANDROID8_MIGRATION.md,
# BUG_HUNT_LOG.md, INCONSISTENCY_LOG.md.
#  - Script asli merujuk repo 404 (AndreRH/hangover-wine, hangover-wowbox64) & floating branch → ditulis ulang.
#  - Box64 bionic API 26 butuh: opsi CMake ANDROID/TERMUX + patch posix_spawn (API 28).
#  - rev B: wine dipecah jadi eksperimen non-fatal (api28 / api26-shim / no-wine-tools);
#    SEMUA kegagalan wine TIDAK mematikan job (fallback APK no-wine tetap jalan).
#    Status tiap eksperimen: $CACHE/wine-status/<nama>.status + .log
#
# BUTUH: ~5 GB disk, ≥4 GB RAM, NDK r27+ ($ANDROID_NDK_HOME / $ANDROID_NDK_ROOT), cmake, ninja.
# Output: app/src/main/jniLibs/arm64-v8a/libbox64.so (+ libwine64.so jika eksperimen wine sukses)
#         + support files → app/src/main/assets/wine/
# Cache:  ~/.cache/exestart-hangover/ (idempotent, marker .done per stage)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${EXESTART_CACHE:-$HOME/.cache/exestart-hangover}"
JNILIBS="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/app/src/main/assets/wine"
WINE_STATUS_ROOT="$CACHE/wine-status"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:?set ANDROID_NDK_HOME or ANDROID_NDK_ROOT}}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"

# ---- pins (commit SHA / tag; JANGAN floating) ----
PIN_HANGOVER="${PIN_HANGOVER:-56e385b7ff490edd281b288f420677093563560b}"   # AndreRH/hangover tag hangover-11.16
PIN_WINE="${PIN_WINE:-4ddf1ba125d126a583e064172e1c114a3f0e6de0}"           # AndreRH/wine branch arm64ec
PIN_BOX64="${PIN_BOX64:-81c56d7155cdd7a4c49173a2fe4d7bdd87698683}"         # ptitSeb/box64 tag v0.3.8

mkdir -p "$CACHE" "$JNILIBS" "$ASSETS" "$WINE_STATUS_ROOT"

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
    ( cd "$dir" && git fetch --depth 1 origin "$ref" && git checkout --force FETCH_HEAD && git reset --hard FETCH_HEAD ) && return 0
  fi
  rm -rf "$dir"
  retry 3 git clone --depth 1 "$url" "$dir"
  ( cd "$dir" && git fetch --depth 1 origin "$ref" && git checkout --force FETCH_HEAD && git reset --hard FETCH_HEAD )
}

echo "[1/4] box64 (DynaRec x86_64→ARM64, bionic API 26 via NDK) — pin $PIN_BOX64"
if [ ! -f "$CACHE/box64/.done" ]; then
  clone_pin https://github.com/ptitSeb/box64.git "$CACHE/box64" "$PIN_BOX64"
  # Patch bionic API 26: posix_spawn/spawnp hanya ada di libc API 28+ → stub ENOSYS (rev A).
  # (Box64 upstream punya stub serupa #ifndef TERMUX untuk pthread sched/protocol — TERMUX=ON mengaktifkannya.)
  git -C "$CACHE/box64" apply "$ROOT/tools/patches/box64-android26-posix_spawn.patch"
  # bionic sudah punya semget/semctl/semop sejak API 26 — libandroid-sysv-semaphore (Termux) tidak perlu.
  sed -i 's/android-sysv-semaphore//' "$CACHE/box64/CMakeLists.txt"
  cmake -S "$CACHE/box64" -B "$CACHE/box64/build-android" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
    -DARM64=ON -DARM_DYNAREC=ON -DANDROID=ON -DTERMUX=ON \
    -DANDROID_ARM_MODE=arm \
    -DCMAKE_BUILD_TYPE=RelWithDebInfo \
    -DCMAKE_C_FLAGS="-fPIC -Wl,-soname,libbox64.so -Wl,-z,max-page-size=16384"
  cmake --build "$CACHE/box64/build-android" -j"$(nproc)" --target box64
  "$TOOLCHAIN/bin/llvm-strip" --strip-unneeded \
    -o "$JNILIBS/libbox64.so" "$CACHE/box64/build-android/box64"
  touch "$CACHE/box64/.done"
fi

# Rehydrasi jniLibs dari build tree cache (cache hanya menyimpan $CACHE dir — BH-16)
if [ -f "$CACHE/box64/.done" ] && [ ! -f "$JNILIBS/libbox64.so" ]; then
  if [ -f "$CACHE/box64/build-android/box64" ]; then
    "$TOOLCHAIN/bin/llvm-strip" --strip-unneeded -o "$JNILIBS/libbox64.so" "$CACHE/box64/build-android/box64"
    echo "  libbox64.so direhidrasi dari cache build tree"
  else
    rm -f "$CACHE/box64/.done"
    echo "  build tree box64 tidak ada di cache → marker dihapus, rebuild di run berikut"
  fi
fi

echo "[1b/4] box64 BOX32=ON (PE32/box86 jalur — EKSPERIMENTAL, stage terpisah; gagal ≠ fatal)"
if [ ! -f "$CACHE/box64-box32/.done" ] && [ -f "$CACHE/box64/.done" ]; then
  if cmake -S "$CACHE/box64" -B "$CACHE/box64/build-android-box32" -G Ninja \
      -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
      -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
      -DARM64=ON -DARM_DYNAREC=ON -DANDROID=ON -DTERMUX=ON \
      -DBOX32=ON \
      -DCMAKE_BUILD_TYPE=RelWithDebInfo \
      -DCMAKE_C_FLAGS="-Wl,-soname,libbox64-32.so -Wl,-z,max-page-size=16384" \
      > "$CACHE/wine-status/box64-box32-configure.log" 2>&1 \
    && cmake --build "$CACHE/box64/build-android-box32" -j"$(nproc)" --target box64 \
      >> "$CACHE/wine-status/box64-box32-configure.log" 2>&1; then
    "$TOOLCHAIN/bin/llvm-strip" --strip-unneeded \
      -o "$JNILIBS/libbox64-32.so" "$CACHE/box64/build-android-box32/box64" \
      2>> "$CACHE/wine-status/box64-box32-configure.log" \
      && touch "$CACHE/box64-box32/.done" \
      || echo "  box64 BOX32: build OK tapi strip gagal — dilewati (tidak fatal)"
  else
    echo "  box64 BOX32=ON gagal (rev B v0.3.8 mungkin belum siap bionic) — log: $CACHE/wine-status/box64-box32-configure.log"
  fi
fi

if [ -f "$CACHE/box64-box32/.done" ] && [ ! -f "$JNILIBS/libbox64-32.so" ]; then
  if [ -f "$CACHE/box64/build-android-box32/box64" ]; then
    "$TOOLCHAIN/bin/llvm-strip" --strip-unneeded -o "$JNILIBS/libbox64-32.so" "$CACHE/box64/build-android-box32/box64"
  else
    rm -f "$CACHE/box64-box32/.done"
  fi
fi

echo "[2/4] hangover superproject + submodule wine (arm64ec) — pin $PIN_HANGOVER / wine $PIN_WINE"
if [ ! -f "$CACHE/hangover/.done" ]; then
  clone_pin https://github.com/AndreRH/hangover.git "$CACHE/hangover" "$PIN_HANGOVER"
  ( cd "$CACHE/hangover"
    git config submodule.wine.url https://github.com/AndreRH/wine.git
    rm -rf wine
    retry 3 git clone --depth 1 https://github.com/AndreRH/wine.git wine
    ( cd wine && git fetch --depth 1 origin "$PIN_WINE" && git checkout --force FETCH_HEAD )
  )
  touch "$CACHE/hangover/.done"
fi

# BH-38: tunjukkan errno saat posix_spawn/execv loader gagal di perangkat.
# Tanpa ini Android hanya melaporkan "could not exec the wine loader"; kita
# tidak bisa membedakan ENOENT (alias salah), EACCES (noexec/SELinux), atau
# ENOENT/ELF format dari log satu baris.
WINE_LOADER_C="$CACHE/hangover/wine/dlls/ntdll/unix/loader.c"
if [ -f "$WINE_LOADER_C" ]; then
  sed -i 's|fatal_error( "could not exec the wine loader\\n" );|fatal_error( "could not exec the wine loader: errno=%d (%s)\\n", errno, strerror(errno) );|g' \
    "$WINE_LOADER_C" || true
fi

echo "[3/4] wine bionic rev B — eksperimen berlapis non-fatal (lihat docs/WINE_ANDROID8_MIGRATION.md)"
WINE_STATUS="$WINE_STATUS_ROOT"
mkdir -p "$WINE_STATUS" "$CACHE/wine-tools" "$CACHE/wine-build" "$CACHE/wine-dist" "$CACHE/wine-shim"

# Iter 10: bukti toolchain untuk blocker PE-link (clang tanpa target Windows/aarch64).
# Non-fatal; masuk artifact hangover-build-log untuk perencanaan llvm-mingw berikutnya.
{
  echo "== NDK clang version =="
  "$TOOLCHAIN/bin/clang" --version 2>&1 | head -3 || true
  echo "== targets mengandung aarch64/windows/mingw =="
  "$TOOLCHAIN/bin/clang" --print-targets 2>&1 | grep -Ei "aarch64|windows|mingw" || echo "(tidak ada target aarch64/windows pada NDK clang)"
  echo "== llvm-mingw =="
  if [ -n "${EXESTART_LLVM_MINGW:-}" ] && [ -x "$EXESTART_LLVM_MINGW/bin/x86_64-w64-mingw32-gcc" ]; then
    echo "EXESTART_LLVM_MINGW: $EXESTART_LLVM_MINGW"
  else
    echo "llvm-mingw tidak diset (EXESTART_LLVM_MINGW) — jalur PE cross tersedia bila diisi"
  fi
} > "$WINE_STATUS/toolchain-targets.txt" 2>&1 || true

# ---- Bootstrap opsional llvm-mingw (iter 11): PE cross-linker aarch64-w64-mingw32 ----
# Non-fatal dan opt-in (EXESTART_LLVM_MINGW_URL); jalur default tanpa URL tidak berubah.
if [ -n "${EXESTART_LLVM_MINGW_URL:-}" ]; then
  LM_DIR="$CACHE/llvm-mingw"
  if [ ! -x "$LM_DIR/bin/aarch64-w64-mingw32-clang" ] && [ ! -x "$LM_DIR/bin/x86_64-w64-mingw32-gcc" ]; then
    echo "  [iter11] bootstrap llvm-mingw dari EXESTART_LLVM_MINGW_URL ..."
    mkdir -p "$LM_DIR"
    if curl -fL --retry 3 --connect-timeout 20 -o "$CACHE/llvm-mingw.tar.xz" "$EXESTART_LLVM_MINGW_URL" \
       && tar -xJf "$CACHE/llvm-mingw.tar.xz" -C "$LM_DIR" --strip-components=1; then
      echo "llvm-mingw ter-ekstrak ke $LM_DIR"
    else
      echo "  [iter11] bootstrap llvm-mingw gagal — dilanjut tanpa (non-fatal)"
    fi
  fi
  if [ -d "$LM_DIR/bin" ]; then
    export PATH="$LM_DIR/bin:$PATH"
    echo "llvm-mingw PATH aktif: $LM_DIR" >> "$WINE_STATUS/toolchain-targets.txt"
    ls "$LM_DIR/bin" | grep -E "aarch64-w64-mingw32|x86_64-w64-mingw32" | sort | head -16 \
      >> "$WINE_STATUS/toolchain-targets.txt" 2>/dev/null || true
  fi
fi

exp_status() { # exp_status <nama> <ok|fail> <durasi-det>
  printf '{"exp":"%s","result":"%s","seconds":%s,"end":"%s"}\n' \
    "$1" "$2" "$3" "$(date -u +%FT%TZ)" >> "$WINE_STATUS/summary.jsonl"
}

run_exp() { # run_exp <nama> <cmd...>  → 0 jika sukses; log ke <nama>.log
  local name=$1; shift
  local t0 t1
  t0=$(date +%s)
  echo "  >>> EXP $name: $*"
  if "$@" > "$WINE_STATUS/$name.log" 2>&1; then
    t1=$(date +%s); exp_status "$name" ok $((t1 - t0))
    echo "  >>> EXP $name: OK ($((t1 - t0))s)"
    return 0
  fi
  t1=$(date +%s); exp_status "$name" fail $((t1 - t0))
  echo "  >>> EXP $name: GAGAL ($((t1 - t0))s) — log: $WINE_STATUS/$name.log (tail:)"
  tail -5 "$WINE_STATUS/$name.log" || true
  return 1
}

# ---- 3a. wine-tools host (dibutuhkan semua cross-build; cache terpisah) ----
# Marker juga mensyaratkan nls/locale.nls: wrc/wmc host memuat file ini saat
# mengkompilasi .res (mis. dlls/aero.msstyles/aero.res) — tanpa itu cross build
# mati instan dengan "Error: unable to load locale.nls".
if [ ! -f "$CACHE/wine-tools/.done" ] || [ ! -f "$CACHE/wine-tools/nls/locale.nls" ]; then
  if run_exp "wine-tools-host" bash -c '
      cd "$0" && unset CC CXX AR RANLIB LD STRIP
      "$1/hangover/wine/configure" --prefix="$0" \
        --enable-archs=x86_64 \
        --without-x --without-freetype --without-fontconfig \
        --without-cups --without-dbus --without-pulse \
        --without-gstreamer --without-oss --without-mingw \
        --disable-tests && make -j"$(nproc)" __tooldeps__ && \
        mkdir -p "$0/nls" && cp "$1/hangover/wine/nls/locale.nls" "$1/hangover/wine/nls/c_"*.nls "$0/nls/" 2>/dev/null || true' \
      "$CACHE/wine-tools" "$CACHE"; then
    touch "$CACHE/wine-tools/.done"
  else
    echo "  wine-tools host gagal — coba fallback llvm-mingw bila tersedia (EXESTART_LLVM_MINGW)"
    if [ -n "${EXESTART_LLVM_MINGW:-}" ] && [ -d "$EXESTART_LLVM_MINGW/bin" ]; then
      # PE cross tools butuh i686/x86_64-w64-mingw32 — llvm-mingw menyediakannya
      if run_exp "wine-tools-host-mingw" bash -c '
          cd "$0" && export PATH="$1/bin:$PATH" && unset CC CXX AR RANLIB LD STRIP
          export CC=x86_64-w64-mingw32-gcc
          "$2/hangover/wine/configure" --prefix="$0" \
            --enable-archs=x86_64 --with-mingw \
            --without-x --without-freetype --without-fontconfig \
            --without-cups --without-dbus --without-pulse \
            --without-gstreamer --without-oss \
            --disable-tests && make -j"$(nproc)" __tooldeps__ && \
            mkdir -p "$0/nls" && cp "$2/hangover/wine/nls/locale.nls" "$2/hangover/wine/nls/c_"*.nls "$0/nls/" 2>/dev/null || true' \
          "$CACHE/wine-tools" "$EXESTART_LLVM_MINGW" "$CACHE"; then
        touch "$CACHE/wine-tools/.done"
      fi
    fi
  fi
fi

# ---- 3b. EXP no-wine-tools: bukti konfigurasi tanpa wine-tools tidak valid (dokumentasi) ----
if [ ! -f "$CACHE/wine-tools/.done" ]; then
  echo "  wine-tools tidak tersedia → EXP no-wine-tools (dokumentasi flag tidak valid)"
  run_exp "wine-no-wine-tools-flag" bash -c '
      cd "$0/wine-build" && unset CC CXX AR RANLIB LD STRIP
      export CC=aarch64-linux-android28-clang
      "$0/hangover/wine/configure" --prefix="$0/wine-dist" \
        --host=aarch64-linux-android \
        --without-wine-tools \
        --enable-archs=aarch64 --disable-tests' \
    "$CACHE" "$TOOLCHAIN" "$ROOT" || true
  # hasil diharapkan: configure error "winebuild is required" → tercatat di log
fi

# Android/Hangover configure memakai exec_prefix=${prefix}/arm64-v8a
# (configure.ac aarch64) → loader & DLL berada di wine-dist/arm64-v8a/...
DIST_ARM="$CACHE/wine-dist/arm64-v8a"

wine_dist_ready() { # parsial: ada file runtime nyata (bukan sekadar direktori kosong/arsip statis tanpa file)
  [ -n "$(find "$CACHE/wine-dist" \( -name 'ntdll.so' -o -name 'ntdll.a' \) -print -quit 2>/dev/null)" ] \
    || [ -n "$(find "$DIST_ARM/lib/wine" -name '*.so' -print -quit 2>/dev/null)" ]
}

# BH-29/30: biner host-tools / PE (MZ) tidak boleh dihitung sebagai loader Android.
# Wajib ELF magic 0x7FELF + Machine AArch64 + executable (bukan PE 'MZ' aarch64).
is_aarch64_elf() {
  local f="$1" magic
  [ -f "$f" ] && [ -x "$f" ] || return 1
  magic=$(od -An -tx1 -N4 "$f" 2>/dev/null | tr -d ' \n')
  [ "$magic" = "7f454c46" ] || return 1
  if command -v llvm-readelf >/dev/null 2>&1; then
    llvm-readelf -h "$f" 2>/dev/null | grep -q "Machine:.*AArch64" && return 0
  elif command -v readelf >/dev/null 2>&1; then
    readelf -h "$f" 2>/dev/null | grep -q "Machine:.*AArch64" && return 0
  else
    file -b "$f" 2>/dev/null | grep -qi "ELF.*aarch64" && return 0
  fi
  return 1
}

# Iter 10: klasifikasi jujur — `loader` = ELF AArch64 loader/wineserver;
# `partial` = pustaka Unix parsial tanpa loader; `none` = tidak ada runtime.
wine_tier() {
  local f loader_ok entry_ok
  for f in "$DIST_ARM/bin/wine64" "$DIST_ARM/bin/wine" \
           "$CACHE/wine-dist/bin/wine64" "$CACHE/wine-dist/bin/wine" \
           "$CACHE/wine-build/loader/wine" "$CACHE/wine-build/loader/wine64"; do
    if is_aarch64_elf "$f"; then loader_ok=1; break; fi
  done
  # BH-43: ntdll.so harus mengekspor __wine_main; ELF loader saja tanpa entry
  # Unix ini hanya keluar diam (dlsym gagal) — tier loader tidak sah.
  entry_ok=0
  for f in "$CACHE/wine-build/dlls/ntdll/ntdll.so" \
           "$DIST_ARM/lib/wine/aarch64-unix/ntdll.so" \
           "$CACHE/wine-dist/lib/wine/aarch64-unix/ntdll.so"; do
    if [ -f "$f" ] && command -v readelf >/dev/null 2>&1; then
      if readelf -sW "$f" 2>/dev/null | grep -q "FUNC.*__wine_main"; then entry_ok=1; break; fi
    fi
  done
  if [ "$loader_ok" = 1 ] && [ "$entry_ok" = 1 ]; then echo loader; return 0; fi
  if wine_dist_ready; then echo partial; else echo none; fi
}

install_wine_dist() { # salin runtime Wine ke jniLibs/assets; arsip statis .a dan header tidak dikemas ke APK
  # BH-43: cp -L melewati symlink — salinan APK tidak boleh menunjuk target build-tree.
  if is_aarch64_elf "$DIST_ARM/bin/wine64"; then
    cp -L -f "$DIST_ARM/bin/wine64" "$JNILIBS/libwine64.so"
  elif is_aarch64_elf "$DIST_ARM/bin/wine"; then
    cp -L -f "$DIST_ARM/bin/wine" "$JNILIBS/libwine64.so"
  elif is_aarch64_elf "$CACHE/wine-dist/bin/wine64"; then
    cp -L -f "$CACHE/wine-dist/bin/wine64" "$JNILIBS/libwine64.so"
  elif is_aarch64_elf "$CACHE/wine-dist/bin/wine"; then
    cp -L -f "$CACHE/wine-dist/bin/wine" "$JNILIBS/libwine64.so"
  fi
  local _src
  for _src in "$DIST_ARM/lib/wine" "$CACHE/wine-dist/lib/wine"; do
    [ -d "$_src" ] || continue
    mkdir -p "$ASSETS/aarch64-unix"
    find "$_src/aarch64-unix" -type f -name '*.so' -exec cp -L -f {} "$ASSETS/aarch64-unix/" \; 2>/dev/null || true
    mkdir -p "$ASSETS/aarch64-windows"
    find "$_src/aarch64-windows" -type f \( -name '*.dll' -o -name '*.exe' \) -exec cp -L -f {} "$ASSETS/aarch64-windows/" \; 2>/dev/null || true
  done
  # Fallback: hanya salin ELF AArch64 (BH-29) — host-tools/wineserver script dibuang.
  if [ ! -f "$JNILIBS/libwine64.so" ] && is_aarch64_elf "$CACHE/wine-build/loader/wine"; then
    cp -L -f "$CACHE/wine-build/loader/wine" "$JNILIBS/libwine64.so"
  fi
  if is_aarch64_elf "$CACHE/wine-build/server/wineserver"; then
    cp -L -f "$CACHE/wine-build/server/wineserver" "$JNILIBS/libwineserver.so"
  fi
  # BH-43: ntdll.so yang dikemas harus mengekspor __wine_main; bila dist hanya
  # menghasilkan stub, ambil dari build-tree (loader memanggil dlsym ini).
  if [ -f "$CACHE/wine-build/dlls/ntdll/ntdll.so" ] && [ -f "$ASSETS/aarch64-unix/ntdll.so" ] \
     && command -v readelf >/dev/null 2>&1; then
    if ! readelf -sW "$ASSETS/aarch64-unix/ntdll.so" 2>/dev/null | grep -q "FUNC.*__wine_main"; then
      cp -L -f "$CACHE/wine-build/dlls/ntdll/ntdll.so" "$ASSETS/aarch64-unix/ntdll.so"
      echo "  BH-43: ntdll.so dist diganti build-tree (__wine_main dipulihkan)"
    fi
  fi
  # PE runtime binaries ter-link di build tree (bukan arsip statis .a); relatif path
  # dipertahankan. Hanya paketkan ketika tier=loader — pada tier parsial, 693 file
  # PE intermediate hanya membengkakkan APK tanpa loader (diinventarisasi di wine-pe-gap.txt).
  # BH-43: salin juga FLAT basename ke root aarch64-windows — Wine mencari nama DLL
  # tanpa path bersarang; pohon relatif tetap dipertahankan untuk audit.
  if [ "$(wine_tier)" = loader ] && [ -d "$CACHE/wine-build" ]; then
    ( cd "$CACHE/wine-build" && find . -type f \( -name '*.dll' -o -name '*.exe' \) | while IFS= read -r f; do
        mkdir -p "$ASSETS/aarch64-windows/$(dirname "$f")"
        cp -L -f "$f" "$ASSETS/aarch64-windows/$f"
        base="$(basename "$f")"
        [ -e "$ASSETS/aarch64-windows/$base" ] || cp -L -f "$f" "$ASSETS/aarch64-windows/$base"
      done ) 2>/dev/null || true
  fi
  mkdir -p "$ASSETS"
  echo "$(wine_tier)" > "$ASSETS/TIER.txt"
}

WINE_OK=0
TARGET_API="${EXESTART_TARGET_API:-26}"

# BH-31: .done peningkatan false-positive era lama tidak boleh mematikan rebuild.
# Hanya simpan .done bila tier loader benar-benar ada; sisanya dibersihkan.
if [ -f "$CACHE/wine-dist/.done" ] && [ "$(wine_tier)" != loader ]; then
  rm -f "$CACHE/wine-dist/.done"
  echo "  BH-31: stale wine-dist/.done dihapus (tier=$(wine_tier), bukan loader)"
fi

# ---- 3c. EXP API 26 + shim Android 8 (prioritas utama saat TARGET_API=26) ----
if [ "$TARGET_API" = "26" ] && [ -f "$CACHE/wine-tools/.done" ]; then
  # Selalu rebuild objek shim saat source berubah (cache lama tanpa fungsi baru).
  if "$TOOLCHAIN/bin/clang" --target=aarch64-linux-android26 -fPIC -O2 -D__ANDROID_API__=26 -DEXESTART_SHIM_HEAP_ABI=1 -c \
      "$ROOT/compat/posix_spawnp_shim.c" \
      -I"$ROOT/compat" -o "$CACHE/posix_spawn_shim.o" \
      > "$WINE_STATUS/shim-compile.log" 2>&1 \
    && "$TOOLCHAIN/bin/clang" --target=aarch64-linux-android26 -fPIC -O2 -D__ANDROID_API__=26 -c \
      "$ROOT/compat/android8_compat_shim.c" \
      -I"$ROOT/compat" -o "$CACHE/android8_compat_shim.o" \
      >> "$WINE_STATUS/shim-compile.log" 2>&1; then
    touch "$CACHE/wine-shim/.done"
  else
    echo "  shim gagal dikompilasi (lihat $WINE_STATUS/shim-compile.log)"
  fi
  if [ -f "$CACHE/wine-shim/.done" ] && [ -f "$CACHE/posix_spawn_shim.o" ] && [ -f "$CACHE/android8_compat_shim.o" ]; then
    if run_exp "wine-api26-shim" bash -c '
        cd "$0/.." && rm -rf "$0/wine-build" && mkdir -p "$0/wine-build" && cd "$0/wine-build"
        export PATH="$1/bin:$PATH"
        export CC=aarch64-linux-android26-clang CXX=aarch64-linux-android26-clang++
        export AR=llvm-ar RANLIB=llvm-ranlib LD=ld.lld STRIP=llvm-strip
        export PKG_CONFIG_PATH=""
        export enable_wineandroid_drv=no
        export CFLAGS="${CFLAGS:-} -fPIC -O2 -D__ANDROID_API__=26 -DEXESTART_SHIM_HEAP_ABI=1 -include $2/compat/posix_spawn_shim.h -include $2/compat/android8_compat_shim.h"
        export LDFLAGS="${LDFLAGS:-} $0/posix_spawn_shim.o $0/android8_compat_shim.o -Wl,-z,max-page-size=16384"
        export LDEXECFLAGS="${LDEXECFLAGS:-} $0/posix_spawn_shim.o $0/android8_compat_shim.o -Wl,-z,max-page-size=16384"
        export ac_cv_func_posix_spawn=yes
        export ac_cv_func_posix_spawnp=yes
        export ac_cv_func_getrandom=yes
        export ac_cv_func_memfd_create=yes
        "$0/hangover/wine/configure" \
          --prefix="$0/wine-dist" \
          --host=aarch64-linux-android \
          --with-wine-tools="$0/wine-tools" \
          --enable-archs=aarch64 \
          --without-ffmpeg \
          --without-x --without-freetype --without-fontconfig \
          --without-cups --without-dbus --without-pulse \
          --without-gstreamer --without-oss --without-mingw \
          --disable-tests && \
        mkdir -p libs/ffmpeg libs/jxr dlls/wineandroid.drv && \
        ( make -k -j"$(nproc)" || true; \
          make -k install > "$0/wine-status/wine-install-api26.log" 2>&1 || true; \
          find "$0/wine-dist" -type f | sort > "$0/wine-status/wine-dist-files-api26.txt" 2>/dev/null || true; \
          grep -E "error:|undefined symbol|cannot find" "$0/wine-status/wine-api26-shim.log" \
            | sed -E "s/^[^:]+:[0-9]+:[0-9]+: //" | sort | uniq -c | sort -rn | head -40 \
            > "$0/wine-status/wine-api26-errors.txt" 2>/dev/null || true )' \
      "$CACHE" "$TOOLCHAIN" "$ROOT"; then
      : # status eksperimen dicatat; keberhasilan ditentukan oleh isi dist di bawah
    fi
  tier="$(wine_tier)"
  if [ "$tier" = loader ]; then
    install_wine_dist; WINE_OK=1; touch "$CACHE/wine-dist/.done"
    echo "  wine-api26-shim: loader Wine terdeteksi (tier=loader) → WINE_OK=1"
  elif [ "$tier" = partial ]; then
    install_wine_dist
    echo "  wine-api26-shim: dist parsial (tier=partial) — pustaka Unix saja, loader belum ada"
  fi
  fi
fi

# ---- 3d. EXP API 28: pembanding jika API 26 shim gagal ----
if [ -f "$CACHE/wine-tools/.done" ] && [ "$WINE_OK" = 0 ] && [ "$(wine_tier)" != loader ]; then
  if run_exp "wine-api28" bash -c '
      cd "$0/.." && rm -rf "$0/wine-build" && mkdir -p "$0/wine-build" && cd "$0/wine-build"
      export PATH="$1/bin:$PATH"
      export CC=aarch64-linux-android28-clang CXX=aarch64-linux-android28-clang++
      export AR=llvm-ar RANLIB=llvm-ranlib LD=ld.lld STRIP=llvm-strip
      export PKG_CONFIG_PATH=""
      export enable_wineandroid_drv=no
      export CFLAGS="${CFLAGS:-} -fPIC -O2 -D__ANDROID_API__=28"
      "$0/hangover/wine/configure" \
        --prefix="$0/wine-dist" \
        --host=aarch64-linux-android \
        --with-wine-tools="$0/wine-tools" \
        --enable-archs=aarch64 \
        --without-ffmpeg \
        --without-x --without-freetype --without-fontconfig \
        --without-cups --without-dbus --without-pulse \
        --without-gstreamer --without-oss --without-mingw \
        --disable-tests && \
      mkdir -p libs/ffmpeg libs/jxr dlls/wineandroid.drv && \
      ( make -k -j"$(nproc)" || true; \
        make -k install > "$0/wine-status/wine-install-api28.log" 2>&1 || true; \
        find "$0/wine-dist" -type f | sort > "$0/wine-status/wine-dist-files-api28.txt" 2>/dev/null || true )' \
    "$CACHE" "$TOOLCHAIN" "$ROOT"; then
    :
  fi
  tier="$(wine_tier)"
  if [ "$tier" = loader ]; then
    install_wine_dist; WINE_OK=1; touch "$CACHE/wine-dist/.done"
    echo "  wine-api28: loader Wine terdeteksi (tier=loader) → WINE_OK=1"
  elif [ "$tier" = partial ]; then
    install_wine_dist
    echo "  wine-api28: dist parsial (tier=partial) — loader belum ada"
  fi
fi

# ---- 3e. Iter 10: coba target loader/wineserver secara eksplisit + inventaris gap ----
# make -k berhenti/melewati target gagal; ini mencoba ulang loader & server dan
# merekam errornya. Non-fatal: kegagalan tidak menggagalkan box64/APK.
if [ -d "$CACHE/wine-build" ]; then
  ( cd "$CACHE/wine-build" && \
    make -j"$(nproc)" loader/wine server/wineserver ) \
    > "$WINE_STATUS/wine-loader.log" 2>&1 || true
  grep -E "error:|undefined reference|cannot find|No rule to make" \
    "$WINE_STATUS/wine-loader.log" 2>/dev/null \
    | sed -E "s/^[^:]+:[0-9]+:[0-9]+: //" | sort | uniq -c | sort -rn | head -40 \
    > "$WINE_STATUS/wine-loader-errors.txt" 2>/dev/null || true
fi

# BH-31: bukti format loader — ELF Type, interpreter, dan NEEDED libs.
# Membedakan bionic Android (NEEDED libc.so / /system/bin/linker64) dari
# PE/MZ atau ELF host lain yang lolos cek Machine saja.
{
  re="$(command -v llvm-readelf || command -v readelf || true)"
  for f in "$CACHE/wine-build/loader/wine" "$CACHE/wine-build/loader/wine64" \
           "$CACHE/wine-build/server/wineserver" \
           "$DIST_ARM/bin/wine" "$DIST_ARM/bin/wine64"; do
    [ -f "$f" ] || continue
    echo "== $f =="
    if [ -n "$re" ]; then
      "$re" -h "$f" 2>&1 | grep -E "Class:|Type:|Machine:" || true
      "$re" -l "$f" 2>&1 | grep -A1 INTERP | head -4 || true
      "$re" -d "$f" 2>&1 | grep NEEDED | head -15 || true
    elif command -v file >/dev/null 2>&1; then
      file -b "$f" 2>/dev/null || true
    fi
    echo
  done
} > "$WINE_STATUS/wine-loader-elf.txt" 2>&1 || true

# Inventaris komponen esensial (BH-29): loader/server diverifikasi ELF AArch64
# di path resmi (bukan basename apa pun di pohon build/tools); DLL/PE boleh basename.
{
  echo "== essential wine components (iter 10 gap report) =="
  for f in "$DIST_ARM/bin/wine64" "$DIST_ARM/bin/wine" \
           "$CACHE/wine-dist/bin/wine64" "$CACHE/wine-dist/bin/wine" \
           "$CACHE/wine-build/loader/wine" "$CACHE/wine-build/loader/wine64"; do
    if is_aarch64_elf "$f"; then echo "loader $(basename "$f") : $f"; fi
  done
  ws=""
  for f in "$CACHE/wine-build/server/wineserver" "$DIST_ARM/server/wineserver"; do
    if is_aarch64_elf "$f"; then ws="$f"; break; fi
  done
  echo "wineserver : ${ws:-MISSING (ELF AArch64)}"
  # BH-43: entry Unix __wine_main wajib di ntdll.so; tanpa ini loader diam.
  for nf in "$CACHE/wine-build/dlls/ntdll/ntdll.so" \
            "$DIST_ARM/lib/wine/aarch64-unix/ntdll.so" \
            "$CACHE/wine-dist/lib/wine/aarch64-unix/ntdll.so"; do
    [ -f "$nf" ] || continue
    if command -v readelf >/dev/null 2>&1 && readelf -sW "$nf" 2>/dev/null | grep -q "FUNC.*__wine_main"; then
      echo "ntdll __wine_main OK : $nf"
    else
      echo "ntdll __wine_main MISSING : $nf"
    fi
  done
  for bn in ntdll.so ntdll.dll kernel32.dll user32.dll gdi32.dll win32u.dll \
            wineboot.exe wineconsole.exe; do
    hit="$(find "$CACHE/wine-build" "$CACHE/wine-dist" -type f -name "$bn" 2>/dev/null | head -1)"
    echo "$bn : ${hit:-MISSING}"
  done
  echo "tier=$(wine_tier)"
} > "$WINE_STATUS/wine-pe-gap.txt" 2>&1 || true

tier="$(wine_tier)"
printf '{"exp":"wine-tier","result":"%s","end":"%s"}\n' "$tier" "$(date -u +%FT%TZ)" \
  >> "$WINE_STATUS/summary.jsonl"

echo "  wine-status ringkasan:"
cat "$WINE_STATUS/summary.jsonl" 2>/dev/null || true
echo "  wine tier: $tier"

# Diagnostik iterasi: isi wine-dist + jumlah .so di build tree (selalu direkam ke artifact).
{
  echo "== wine-dist tree (maxdepth 5) =="
  find "$CACHE/wine-dist" -maxdepth 5 2>/dev/null | sort
  echo "== counts =="
  echo "dist files: $(find "$CACHE/wine-dist" -type f 2>/dev/null | wc -l)"
  echo "build .so: $(find "$CACHE/wine-build" -name '*.so' 2>/dev/null | wc -l)"
  echo "build PE dll/exe: $(find "$CACHE/wine-build" \( -name '*.dll' -o -name '*.exe' \) 2>/dev/null | wc -l)"
  echo "wine tier: $(wine_tier)"
} > "$WINE_STATUS/wine-diagnostic-tree.txt" 2>&1 || true

if [ "$WINE_OK" = 0 ]; then
  echo "  Wine tier=$(wine_tier) → fallback APK no-wine (libbox64.so tetap dihasilkan)."
  echo "  Catat iterasi berikutnya di docs/WINE_ANDROID8_MIGRATION.md §progress tracker."
fi

# Rehydrasi hasil wine dari cache (bila ada) — BH-16; hanya tier loader yang
# menaikkan WINE_OK=1; tier parsial tetap dipaket sebagai aset diagnostik.
if [ "$WINE_OK" = 0 ] && [ -f "$CACHE/wine-dist/.done" ]; then
  case "$(wine_tier)" in
    loader) install_wine_dist; WINE_OK=1; echo "  loader Wine direhidrasi dari cache wine-dist" ;;
    partial) install_wine_dist; echo "  dist parsial direhidrasi (loader belum ada)" ;;
  esac
fi

echo "[4/4] verifikasi .so arm64"
bash "$ROOT/tools/check-arm-compat.sh" "$JNILIBS"
[ -f "$JNILIBS/libbox64.so" ] || { echo "FATAL: libbox64.so tidak ada"; exit 1; }
echo "OK — jniLibs:"; ls -lh "$JNILIBS"
