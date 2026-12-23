# ExeStart

[![Build APK](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml/badge.svg)](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml)
![platform](https://img.shields.io/badge/platform-Android%208.0%2B%20arm64-v8a-4ba3a3)
![minSdk](https://img.shields.io/badge/minSdk-26-blue)
![status](https://img.shields.io/badge/status-debug%200.2.0%20rev%20B-orange)
![native runtime](https://img.shields.io/badge/native-Box64%20packaged%20%C2%B7%20Wine%20experimental-purple)
![license](https://img.shields.io/badge/license-MIT%20%2B%20LGPL--2.1-8a93a4)

Run Windows PE executables on Android **without a virtual machine, proot container, chroot, or root access**. The application shell, PE diagnostics, and Android packaging are production-grade debug builds; the native Windows runtime (Box64 today; Wine/Hangover on the experimental track) is assembled in CI from pinned upstream sources.

## Current status

| Component | State | Notes |
|---|---|---|
| Android UI (`com.onisonge.exestart`) | Stable debug build | Kotlin DSL, `minSdk 26`, `targetSdk 35`, arm64-v8a |
| Rust JNI core (`libexestart_jni.so`) | Verified | PE validator, log parser, process control, gamepad state; `cargo test --all-targets` and `clippy -D warnings` clean in CI |
| Box64 runtime (`libbox64.so`) | Packaged in debug APK | Pinned `v0.3.8`, built against NDK r27c for bionic API 26 |
| Wine / Hangover bionic runtime | Loader staged; device smoke in progress | CI iter 12 builds `loader/wine` + `wineserver` as AArch64 ELF bionic Android 26 (`/system/bin/linker64`, NEEDED `libc.so`/`libdl.so`) and packages them with 24 Unix `.so` files including `ntdll.so`. On-device run now reaches the Wine loader; BH-33 stages the runtime into `filesDir/wine` using the `bin/`, `loader/`, `dlls/ntdll/`, and `lib/wine/<arch>/` layouts that Wine searches. A full `.exe` smoke run on hardware remains pending. Wine experiments stay non-fatal; `tier=loader` is the level that sets `WINE_OK=1`. |
| GitHub Actions | Green | Unit tests, native build, APK assembly; failures in Wine experiments never block the Box64 APK |

Debug artifacts are published per run as `exestart-debug-apk-no-wine` (stable Box64 path), `exestart-debug-apk-partial-wine` (Unix `.so` assets only, no loader), or `exestart-debug-apk-with-wine` only when a loader/wineserver binary is actually staged. Build logs, per-experiment Wine logs, the loader error inventory, and the essential-PE gap report are published as `hangover-build-log`.

### On-device Wine status (iter 12/BH-33)

The first hardware run reached the staged Wine loader but failed before `ntdll.so` loaded because APK `assets/` and `jniLibs/` are not a writable Wine prefix. BH-33 copies the runtime to `filesDir/wine` and creates the layouts searched by Wine:

- `bin/wine64`, `bin/wineserver`, and `loader/wine`
- `dlls/ntdll/ntdll.so`
- `lib/wine/aarch64-unix/` and `lib/wine/aarch64-windows/`
- fallback copies of Unix `.so` files beside the loader
- BH-35 adds `wine` aliases under `bin/`, `loader/`, root, `lib/wine/`, `aarch64-unix/`, and `dlls/ntdll/`; BH-38 patches the Wine loader diagnostic so an exec failure reports `errno` (e.g. `ENOENT`, `EACCES/noexec`, or `ENOEXEC`) instead of only the generic loader message.

The run log records the selected binary and the resolved `ntdll.so` path before `fork()`; a missing path must be fixed in `WinePrefixMgr.ensureRuntime()` rather than treated as a build failure. A successful smoke run still requires `wineserver` startup and a launched `.exe`; that checklist is in [`HANDOFF.md`](HANDOFF.md).

### Beta builds and Play Protect

The sideload track uses a debug/beta certificate, so Play Protect may show an "unknown developer" or unverified-app warning before the app exists on Play Store. Build-level hardening in this track:

- `versionCode 3`, `versionName 0.2.1-beta.1`; release/minified build configured with a `beta` signing profile that reads `EXESTART_KEYSTORE_BASE64` + password/alias from CI secrets and falls back to debug signing for local trial builds.
- Backup and device-transfer data are excluded; cleartext traffic is disabled; only the documented overlay, vibration, and FileProvider permissions are declared.
- R8 keeps JNI entry points, PE validator result models, trainer bridge, and native methods.

Warning-free installation on a device still requires a consistent release/upload key and a Play Store listing; a debug-signed APK can never become a recognized production app.

### Rust optimization pass

CPU-heavy or repeated native work already runs in `native/rust`: PE validation, Wine process spawn/process-group control, controller state, and offline trainer scans. The latest Kotlin hotspot was the settings-folder size walk (`walkTopDown().maxDepth(4)` over the Wine runtime). It now calls `ExeStartJni.directorySizeBytes(path, depth)`; the Rust implementation uses an iterative stack, skips symlinks, and falls back to the Kotlin walker only when the native library is unavailable. Wine asset staging was also tightened by removing redundant duplicated Unix `.so` destinations.

## User-facing features

- **PE import through the system picker** — Storage Access Framework; no broad storage permission required.
- **PE validation on import** — PE32 / PE32+ architecture detection, DLL/.NET and GUI heuristic warnings, rejection of unsupported formats with a clear error message.
- **Launch configuration** — per-file command-line arguments, prefix root, display mode, and runtime diagnostics.
- **Live run log** — stdout/stderr streaming from the native process with autoscroll, copy, and clear controls.
- **Graceful error handling** — toasts for recoverable failures, a modal for fatal failures, and explicit exit codes; the app does not crash when a runtime is missing.
- **Virtual controller overlay** — Xbox / PlayStation / Switch / generic layout, editable positions, presets, opacity, scale, and haptics; see [`docs/VIRTUAL_CONTROLLER.md`](docs/VIRTUAL_CONTROLLER.md).
- **Native process control** — start, active-process lookup, and stop (including `SIGKILL` fallback) exposed through the Rust JNI layer.

## Architecture

```
Kotlin UI (com.onisonge.exestart)
        │
        ▼
Rust JNI: libexestart_jni.so  ── PE validator · log parser · state machine · gamepad queue
        │
        ▼
Native launcher / runtime bridge
        ├── Active path: libbox64.so (x86_64 → ARM64 dynamic-recompilation)
        └── Experimental path: staged bionic Wine loader + `ntdll.so`/PE assets (on-device smoke in progress)
```

The application keeps the Android bionic libc rather than bundling a GNU/Linux distribution. Native binaries must be `aarch64` ELF objects; `tools/check-arm-compat.sh` verifies every packaged `.so`. Detailed rationale is documented in [`docs/DESIGN.md`](docs/DESIGN.md).

## Build with GitHub Actions (recommended)

1. Open **Actions → android → Run workflow**, or push to `main`.
2. The workflow runs three jobs:
   - **Unit tests (JVM + Rust + PE)** — Kotlin/Rust/PE compatibility tests and clippy.
   - **Hangover Wine (eksperimen) + Box64 (arm64-v8a)** — pinned Box64 build plus non-fatal Wine experiments; cached under `~/.cache/exestart-hangover`.
   - **APK debug** — downloads native artifacts, stages them under `app/src/main/`, runs Gradle `assembleDebug`, and verifies the APK.
3. Download the APK artifact from the completed run.

Upstream revisions are pinned in `tools/build-hangover.sh`: Box64, Hangover superproject, and the Wine branch are checked out at exact commits; floating branches are not used.

### Local build

Prerequisites: JDK 17, Android SDK with Build Tools 35, NDK `r27c` (`27.2.12479018`), Rust stable with the `aarch64-linux-android` target, and `cmake`/`ninja` for native builds.

```bash
# 1. Native Rust JNI + APK
./gradlew assembleDebug

# 2. Optional native runtime (Box64; Wine experiments require CI-scale resources)
tools/build-hangover.sh

# 3. Architecture sanity check
bash tools/check-arm-compat.sh app/src/main/jniLibs/arm64-v8a
```

Native binaries under `app/src/main/jniLibs/` are build outputs and are not committed to git; see [`FILE_SIZE_POLICY.md`](FILE_SIZE_POLICY.md).

### Validation commands

```bash
cd native/rust
cargo test --all-targets
cargo clippy --all-targets -- -D warnings

cd ../..
python3 tests/test_pe_compat.py
bash tools/check-arm-compat.sh app/src/main/jniLibs/arm64-v8a
```

## Repository layout

| Path | Purpose |
|---|---|
| `app/src/main/java/...` | Kotlin UI, activities, services, JNI bindings |
| `native/rust` | Rust `cdylib` core (`libexestart_jni.so`) |
| `app/src/main/jniLibs/arm64-v8a/` | Generated native libraries (gitignored outputs) |
| `app/src/main/assets/wine/` | Generated Wine runtime assets when the Wine experiment succeeds |
| `tools/build-hangover.sh` | Pinned Box64 build + Wine experiment driver |
| `tools/patches/` | Compatibility patches applied to upstream native sources |
| `compat/` | Android 8 / bionic compatibility shims compiled into Wine experiments |
| `tests/` | PE fixture checks and compatibility matrix data |
| `docs/` | Architecture, migration, audit, and compatibility documentation |

## Documentation

| Document | Contents |
|---|---|
| [docs/DESIGN.md](docs/DESIGN.md) | Architecture decisions and component contracts |
| [docs/WINE_ANDROID8_MIGRATION.md](docs/WINE_ANDROID8_MIGRATION.md) | Wine on Android 8 / bionic migration plan and iteration tracker |
| [docs/HANGOVER_BUILD_AUDIT.md](docs/HANGOVER_BUILD_AUDIT.md) | Native build script audit, pins, and risk register |
| [docs/ANDROID8_COMPAT.md](docs/ANDROID8_COMPAT.md) | Android 8 (API 26) compatibility audit |
| [docs/EXE_COMPAT_MATRIX.md](docs/EXE_COMPAT_MATRIX.md) | Executable compatibility observations |
| [docs/ARM_COMPAT_MATRIX.md](docs/ARM_COMPAT_MATRIX.md) | ARM64 native library compatibility matrix |
| [docs/VIRTUAL_CONTROLLER.md](docs/VIRTUAL_CONTROLLER.md) | Controller overlay mapping contract |
| [docs/RUST_MIGRATION_BENCH.md](docs/RUST_MIGRATION_BENCH.md) | Rust migration scope and benchmarks |
| [docs/UI_TOKENS.md](docs/UI_TOKENS.md) | Visual design tokens |
| [BUILD_GITHUB.md](BUILD_GITHUB.md) | Step-by-step GitHub Actions build guide |
| [TEST_REPORT.md](TEST_REPORT.md) | Test coverage summary |
| [HANDOFF.md](HANDOFF.md) | Phase status and device test checklist |
| [AGENTS_GUIDE.md](AGENTS_GUIDE.md) | Repository conventions for automated contributors |
| [BUG_HUNT_LOG.md](BUG_HUNT_LOG.md) | Numbered bug-hunt findings and fixes |
| [INCONSISTENCY_LOG.md](INCONSISTENCY_LOG.md) | Cross-document inconsistency register |
| [FILE_SIZE_POLICY.md](FILE_SIZE_POLICY.md) | Binary size and commit policy |
| [R8_RELEASE_POLICY.md](R8_RELEASE_POLICY.md) | R8/minification and release policy |
| [PRIVACY.md](PRIVACY.md) | On-device data handling and privacy statement |

## Scope and non-goals

**Supported by the current debug path:** small x86_64 console PE applications through Box64; the repository fixtures under `tests/fixtures/exe/` are the reference regression cases.

**Not promised by the current build:**

- ARM32 / x86 32-bit Windows applications without a complete WoW64 stack.
- .NET Framework, Direct3D-gaming-grade graphics, anti-cheat or DRM-protected titles, and kernel drivers.
- A click-through Wine desktop environment; ExeStart launches individual executables through a native bridge.

**Failure policy:** an unsupported PE format is rejected at import; a missing native runtime produces a visible no-wine status and a clear exit code instead of a silent crash.

## Privacy

ExeStart performs file inspection and process launching on-device. It does not upload executables, logs, or device identifiers to a backend; see [`PRIVACY.md`](PRIVACY.md). The optional run log remains local until the user chooses to share it.

## Licensing

- ExeStart application code: **MIT**.
- Rust native core and compatibility shims: **LGPL-2.1** where derived from the Wine ecosystem; see `native/rust/Cargo.toml`.
- Wine and Hangover: **LGPL-2.1**, dynamically linked and built from pinned upstream source; source references and build pins are recorded in `docs/HANGOVER_BUILD_AUDIT.md`.
- Box64: **MIT**.

Upstream license notices are retained with the corresponding sources and packaged assets.
