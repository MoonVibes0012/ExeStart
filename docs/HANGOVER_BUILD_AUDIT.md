# HANGOVER_BUILD_AUDIT — rev A (2026-12-21)

Auditor: automated agent · Target: `tools/build-hangover.sh` (ditulis di sandbox tanpa internet, belum pernah dites) · Scope: CI GitHub Actions ubuntu-latest (4 core, 16 GB RAM).

## Verdict
Script asli **tidak akan pernah bisa jalan** (bug fatal). Telah ditulis ulang. Hasil rev A yang realistis:
- **Stage box64 (bionic via NDK)** — **terverifikasi sukses build lokal** (patch posix_spawn + ANDROID/TERMUX CMake options; hasil 20 MB stripped, AArch64, NEEDED: libc/libm/libdl).
- **Stage wine bionic (arm64ec)** — **eksperimental**. Branch arm64ec Hangover resminya menarget Linux glibc; build bionic Android via NDK autoconf memakai dukungan `--host=aarch64-linux-android` upstream Wine, dengan banyak `--without-*`. Probabilitas sukses pertama kali rendah → workflow memakai fallback **no-wine APK** (desain rev A: exit 127 di Start, UI tetap utuh).

## Bugs ditemukan di script asli

| # | Bug | Fix |
|---|---|---|
| HB-01 | Repo `AndreRH/hangover-wine` **tidak ada (404)** — sumber wine yang benar: superproject `AndreRH/hangover` + submodule `AndreRH/wine` (branch `arm64ec`) | Superproject + submodule, pin SHA |
| HB-02 | Repo `AndreRH/hangover-wowbox64` **404** — wowbox64 dibangun dari `AndreRH/box64` branch `wow64` | Dihapus dari jalur kritis; dicatat sebagai TODO rev B (butuh llvm-mingw PE build) |
| HB-03 | `PIN_WINE=${PIN_WINE:-main}`, `PIN_BOX64=${PIN_BOX64:-main}` — floating branch, tidak reproducible | Pin commit SHA: hangover `56e385b` (tag hangover-11.16), wine `4ddf1ba`, box64 `81c56d7` (tag v0.3.8), wowbox64 `2f130fa` |
| HB-04 | `2>/dev/null \|\| true` menelan error clone → `cd` gagal kemudian | `retry 3` (sleep 15 s), fail hard |
| HB-05 | Wine configure tanpa environment NDK (CC/AR/RANLIB/PATH clang NDK) → configure pasti gagal | Export toolchain NDK r27: `aarch64-linux-android26-clang`, llvm-ar/ranlib/strip |
| HB-06 | Tanpa `--without-*` pada banyak dep opsional (dbus, cups, pulse, gstreamer…) → configure gagal di runner polos | Semua dep opsional dimatikan |
| HB-07 | Tidak idempotent lintas run (cache di `tools/.cache/` di dalam repo) | Cache pindah ke `~/.cache/exestart-hangover/` + `.done` marker per stage |
| HB-08 | Verifikasi hanya `file` | `tools/check-arm-compat.sh` (readelf class/machine/NEEDED) + wajib ada `libbox64.so` |
| HB-09 | `make -j` wine di runner tanpa cek memori | make -j$(nproc) dibiarkan (4 core/16 GB cukup untuk Wine) |

## Dependency apt (dipasang di workflow)
`mingw-w64 meson ninja-build autoconf automake libtool bison flex gettext pkg-config cmake ninja-build git zip unzip file` (mingw-w64 dipasang sebagai fallback/kepatuhan spec; jalur llvm-mingw untuk PE ditunda ke rev B).

## Pin environment CI
`ANDROID_NDK_VERSION=27.2.12479018 · ANDROID_PLATFORM=android-26 · BUILD_TOOLS=35.0.0 · GRADLE_VERSION=8.10 (wrapper) · JAVA_VERSION=17 · compileSdk/targetSdk=35`

## Yang belum tuntas (jujur, update iterasi CI)
- **Box64 bionic API 26: tuntas** dan terpakai di APK debug.
- **Wine bionic: loader ELF terbentuk (iter 12, run 51156644300 / `9713319`), belum smoke-test perangkat.** Iter 8–10 mengisi `wine-dist/arm64-v8a/lib/wine/aarch64-unix/` dengan 24 `.so` (termasuk `ntdll.so`). Iter 12 membangun `loader/wine` + `server/wineserver` sebagai ELF64 PIE AArch64 bionic Android 26 (`readelf`/`file`: PT_INTERP `/system/bin/linker64`, NEEDED `libc.so`/`libdl.so`, NDK r27c); keduanya dipaket `libwine64.so` (20 KB) dan `libwineserver.so` (805 KB). 693 file PE `.dll/.exe` ikut terpaket sebagai aset. Yang belum tuntas: eksekusi `.exe` nyata di Android, tata letak prefix `WINEDLLPATH`, ekstraksi `files/` (jniLibs tidak bisa langsung `execve`), dan validasi `ntdll.so` Unix vs jalur PE arm64ec. Bukti statis: `ci-logs/wine-status/wine-loader-elf.txt` + `wine-pe-gap.txt`.
- **Iter 13 (BH-33, run 51217601477 / `3a1bae8`): smoke HP pertama mencapai loader tetapi `dlopen failed: library "/arm64/ntdll.so" not found`.** Akar masalah: `assets/` dan `jniLibs/` bukan prefix `dlopen`; loader mencari `ntdll.so` di beberapa pola relatif. `WinePrefixMgr.ensureRuntime()` kini menyalin aset ke `filesDir/wine`, menempatkan `bin/wine64`, `bin/wineserver`, `loader/wine`, `dlls/ntdll/ntdll.so`, `lib/wine/aarch64-unix|windows/`, dan salinan `.so` di folder fallback; Rust mengisi `LD_LIBRARY_PATH`, `WINEDLLPATH`, dan kandidat `WINESERVER`. CI hijau; hasil HP berikutnya akan menentukan DLL/gap berikutnya.
- DLL emulator PE (`libarm64ecfex.dll`, `wowbox64.dll`) butuh llvm-mingw — dijadwalkan lanjutan; ini juga prasyarat linker PE di atas.
