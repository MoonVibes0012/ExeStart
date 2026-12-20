# BUG_HUNT_LOG — ExeStart

Log bug hunt + perbaikan lintas fase. Format: `BH-xx · lokasi · masalah · fix · status`.

## Rev A import & CI session (2026-12-21)

| ID | Lokasi | Masalah | Fix | Status |
|---|---|---|---|---|
| BH-01 | `tools/build-hangover.sh` | Merujuk repo yang tidak ada: `AndreRH/hangover-wine` & `AndreRH/hangover-wowbox64` (HTTP 404) — build pasti gagal | Ditulis ulang: superproject `AndreRH/hangover` (tag hangover-11.16) + submodule `AndreRH/wine` (arm64ec) + `ptitSeb/box64` (v0.3.8) | ✅ fixed |
| BH-02 | `tools/build-hangover.sh` | Pin floating `main` (tidak reproducible) + `2>/dev/null \|\| true` menelan error clone | Pin commit SHA + `retry 3` dengan sleep 15 s | ✅ fixed |
| BH-03 | `tools/build-hangover.sh` | Wine configure tanpa environment NDK (CC/AR/RANLIB) dan tanpa `--without-*` untuk dep opsional | Export toolchain NDK r27 (`aarch64-linux-android26-clang`, llvm-ar/ranlib/strip) + semua dep opsional dimatikan | ✅ fixed |
| BH-04 | `tools/build-hangover.sh` | Cache di dalam repo (`tools/.cache/`), tidak idempotent lintas run CI | Cache ke `~/.cache/exestart-hangover/` + `.done` marker per stage | ✅ fixed |
| BH-05 | repo | Build cache `app/.cxx/` & `.gradle/` ter-commit (junk), `local.properties` ter-commit padahal di .gitignore | `git rm --cached`, `.cxx/` ditambah ke .gitignore | ✅ fixed |
| BH-06 | `app/build.gradle.kts` | `minSdk = 28` — tidak mendukung Android 8.0/8.1 (target user: Android 8+) | `minSdk = 26`, audit API surface bersih (lihat docs/ANDROID8_COMPAT.md) | ✅ fixed |
| BH-07 | README.md | Link `docs/demo/exestart-demo.gif` rusak (file hanya .mp4 + Code_Generated_Image.gif) | README ditulis ulang, embed GIF yang benar | ✅ fixed |
| BH-09 | `.github/workflows/android.yml` | `android-actions/setup-android@v3` gagal di runner (lisensi preview + package 'tools' not found → job unit-test fail) | Hapus action, pakai SDK preinstalled runner + `sdkmanager --licenses` | ✅ fixed |
| BH-08 | runtime wine bionic (eksperimental) | Build bionic dari branch arm64ec Hangover belum pernah terbukti end-to-end; resmi menarget glibc | Ditandai eksperimental di docs/HANGOVER_BUILD_AUDIT.md; fallback APK no-wine (exit 127 di Start) | ⚠️ monitored in CI |
| BH-10 | `tools/build-hangover.sh` (CI iter 1) | box64 gagal compile bionic: `pthread_attr_get/setinheritsched`, `pthread_mutexattr_get/setprotocol` tidak ada di API 26 (masuk API 28) | box64 upstream sudah punya stub `#ifndef TERMUX` untuk 4 fungsi itu → build dengan `-DTERMUX` | ✅ fix dikirim |
| BH-11 | `tools/build-hangover.sh` (CI iter 2, replikasi lokal) | 3 lapis: (a) wrapper `wrappediconv/termuxexec/androidsupport` hanya di-include dengan opsi CMake `TERMUX=ON`; (b) opsi `TERMUX=ON` menuntut `libandroid-sysv-semaphore` (package Termux, tidak ada di NDK); (c) `posix_spawn/spawnp` ada di libc bionic mulai API 28 → compile gagal di API 26 | (a) `-DANDROID=ON -DTERMUX=ON` sebagai opsi CMake (bukan C flag); (b) bionic sudah punya SysV sem sejak API 26 → `sed` hapus `android-sysv-semaphore` dari link line; (c) patch source `tools/patches/box64-android26-posix_spawn.patch` (stub ENOSYS di bawah API 28) — **diverifikasi build lokal sukses: box64 61 MB → strip 20 MB, AArch64, NEEDED libc/libm/libdl saja** | ✅ fixed & verified |
| BH-12 | `.github/workflows/android.yml` (CI iter 3) | Pipeline `bash ... \| tee` tanpa `pipefail` → kegagalan stage wine configure (`--with-wine-tools` wajib saat cross-compile) "tertelan", job dilaporkan success padahal wine tidak dibangun | `set -o pipefail` di step + build wine-tools native (`make __tooldeps__`) dulu, lalu cross-configure `--with-wine-tools=` | ✅ fixed |
| BH-13 | CI iter 3 (positif) | **box64 bionic API 26 BUILD SUCCESS di CI** — `libbox64.so` AArch64, "for Android 26", stripped, NEEDED libc/libm/libdl — ter-cache untuk run berikutnya | — | ✅ verified |
