# ExeStart

[![CI](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml/badge.svg)](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml)
![version](https://img.shields.io/badge/version-0.2.2--beta.3%20%C2%B7%20versionCode%206-4ba3a3)
![platform](https://img.shields.io/badge/platform-Android%208.0%2B%20arm64--v8a-blue)
![minSdk](https://img.shields.io/badge/minSdk-26%20%C2%B7%20targetSdk-35-green)
![runtime](https://img.shields.io/badge/native-Box64%20packaged%20%C2%B7%20Wine%20experimental-purple)
![quality](https://img.shields.io/badge/quality-PE%2012%2F12%20%C2%B7%20Rust%2051%20%C2%B7%20Kotlin%2040%20%C2%B7%20clippy%20clean-orange)
![license](https://img.shields.io/badge/license-MIT%20%2B%20LGPL--2.1-8a93a4)

**ExeStart runs Windows PE executables on Android without a virtual machine, proot container, chroot, or root access.** The app shell, PE diagnostics, native bridge, and packaging are production-grade debug builds; the Windows user-mode runtime (Box64 today; Wine/Hangover on the experimental track) is assembled in CI from pinned upstream sources.

- **No VM, no root, no filesystem image** — executables launch through a native process bridge with a private, erased-per-run working directory.
- **On-device, offline** — PE validation, log streaming, and the virtual controller run locally; nothing is uploaded to a backend.
- **Fail loud, fail safe** — unsupported formats are rejected at import; a missing or invalid native runtime aborts before `fork()` with a clear exit code instead of a silent crash.

---

## Table of contents

1. [Current status](#current-status)
2. [Features](#features)
3. [Architecture](#architecture)
4. [Build with GitHub Actions](#build-with-github-actions-recommended)
5. [Local build](#local-build)
6. [Runtime and storage safety](#runtime-and-storage-safety)
7. [Compatibility scope and non-goals](#compatibility-scope-and-non-goals)
8. [Repository layout](#repository-layout)
9. [Documentation index](#documentation-index)
10. [Testing and quality gates](#testing-and-quality-gates)
11. [Privacy](#privacy)
12. [Roadmap and device checklist](#roadmap-and-device-checklist)
13. [License](#license)

---

## Current status

| Component | State | Notes |
|---|---|---|
| Android UI (`com.onisonge.exestart`) | Stable debug build | Kotlin DSL, `minSdk 26`, `targetSdk 35`, `arm64-v8a` |
| Rust JNI core (`libexestart_jni.so`) | Verified in CI | PE validator, log parser, process control, gamepad queue, memory trainer; `cargo test --all-targets` + `clippy -D warnings` enforced |
| Box64 runtime (`libbox64.so`) | Packaged in debug APK | Pinned `v0.3.8` (`81c56d7…`), built against NDK `27.2.12479018` for bionic API 26; primary path for PE x86_64 |
| Wine / Hangover bionic runtime | Experimental · loader staged | Pinned Wine arm64ec `4ddf1ba…` / Hangover `56e385b…`; CI builds `loader/wine` + `wineserver` as AArch64 bionic ELF and packages Unix `.so` assets incl. `ntdll.so`; a full on-device `.exe` smoke run is still pending. Wine experiments are non-fatal and never block the Box64 APK |
| GitHub Actions | Auto push trigger (BH-107) + manual dispatch | Unit tests, native build, APK assembly; pipeline runs on every push to `main`, and **Run workflow** remains available in the Actions tab |

**Latest hardening cycles** (see [`BUG_HUNT_LOG.md`](BUG_HUNT_LOG.md) and [`docs/optimization_cycles.md`](docs/optimization_cycles.md)):

- **Storage containment (BH-60…BH-63, BH-66, BH-68, BH-71, BH-98…BH-101, BH-105, BH-108)** — private per-run working directory, DynaCache disabled, prefixed environment lockdown, 1 GB preflight, 512 MB post-staging guard, `RLIMIT_CORE=0`, stale-tree wipe, volatile pruning, a lightweight guard that measures only volatile directories, and the optional DEV absolute storage quota (OFF / 1–4 GiB) in Settings → DEVELOPER for surge-testing.
- **Runtime correctness (BH-65, BH-69, BH-70, BH-73…BH-75, BH-102…BH-104)** — environment lockdown against host `LD_*`/DBus/Wayland leakage, ELF-validity preflight, visible `chdir`/`errno` diagnostics, `err+warn` Wine diagnostics, explicit `WINEARCH=win64`, path-safe file removal, JSON-valid cheat tables, and race-safe active-PID cleanup.
- **Efficiency Cycle 3–4 (BH-67, BH-68, BH-95, BH-105)** — static anti-cheat needle table, idempotent binary staging, one `pressedIds()` allocation per overlay frame, and exclusion of the static ~350 MB Wine tree from the per-second disk walk.

Debug artifacts are published per run as `exestart-debug-apk-with-wine` (loader/wineserver staged), `exestart-debug-apk-partial-wine` (Unix `.so` assets present but no loader), or `exestart-debug-apk-no-wine` (Box64 path only). Build logs, per-experiment Wine logs, and the loader error inventory are published as the `hangover-build-log` artifact; native libraries as `hangover-native-libs`.

---

## Features

- **PE import via system picker** — Storage Access Framework; no broad storage permission required.
- **PE validation on import** — PE32 / PE32+ machine detection (x86, x86_64, ARM64EC), DLL/.NET and GUI heuristic warnings, anti-cheat signature scan on the first bytes, and rejection of unsupported formats with a clear message.
- **Launch configuration** — per-file command-line arguments, private working directory, display-mode controls, and runtime diagnostics.
- **Live run log** — stdout/stderr streaming from the native process with autoscroll, copy, and clear; Wine `err:`/`warn:` lines are routed into the in-app log.
- **Native process control** — start, active-PID lookup, Stop with `SIGTERM` → grace period → `SIGKILL` fallback, and automatic cleanup of volatile traces/core/work/prefix data.
- **Virtual controller overlay** — Xbox / PlayStation / Switch / generic layouts, draggable knob, editable positions, presets, opacity, scale, and haptics; see [`docs/VIRTUAL_CONTROLLER.md`](docs/VIRTUAL_CONTROLLER.md).
- **Game trainer (offline, single-player)** — exact/narrow scans and frozen values for the child process owned by ExeStart; no root, no third-party process access.

---

## Architecture

```
Kotlin UI (com.onisonge.exestart)
        │
        ▼
Rust JNI core: libexestart_jni.so
  ├── pe_validator     : PE header / machine / subsystem / anti-cheat heuristics
  ├── log_parser       : process output → structured lines
  ├── jni_export       : fork/exec, process group, environment lockdown, diagnostics
  ├── gamepad_state    : event queue consumed by the controller bridge
  └── mem_trainer       : offline value scans and freeze list
        │
        ▼
Native launcher / runtime bridge
  ├── Active path: libbox64.so  (x86_64 → ARM64 dynamic recompilation)
  └── Experimental: staged bionic Wine loader + ntdll.so / PE assets
```

The app keeps the Android bionic libc rather than bundling a GNU/Linux distribution. Every packaged native binary must be an `aarch64` ELF; `tools/check-arm-compat.sh` audits `.so` files for machine class, `LOAD` alignment, and `NEEDED` entries. Design rationale and component contracts live in [`docs/DESIGN.md`](docs/DESIGN.md).

---

## Build with GitHub Actions (recommended)

> The workflow triggers **automatically on every push to `main`** (BH-107, replacing the BH-64 manual-only policy); **Run workflow** in the Actions tab still allows a manual run.

1. Open **Actions → android → Run workflow**, select branch `main`, and run it.
2. Three jobs execute:
   - **unit-test** — JVM unit tests, Rust tests (`cargo test --all-targets`), `clippy -D warnings`, and the PE compatibility script.
   - **build-hangover** — pinned Box64 cross-build plus non-fatal Wine/Hangover experiments; cached under `~/.cache/exestart-hangover`.
   - **build-apk** — downloads native artifacts, stages them, runs `assembleDebug`, and verifies the APK with `aapt`/`apksigner`.
3. Download the APK artifact from the completed run and sideload it on an arm64 Android 8.0+ device.

Upstream revisions are pinned by exact commit in `tools/build-hangover.sh`; floating branches are never used. Detailed step-by-step screenshots-free instructions are in [`BUILD_GITHUB.md`](BUILD_GITHUB.md).

## Local build

Prerequisites: JDK 17, Android SDK with Build Tools 35 and Platform `android-35`, NDK `27.2.12479018`, Rust stable with the `aarch64-linux-android` target, and `cmake`/`ninja` for native builds.

```bash
# 1. Rust JNI unit tests + lint (no device required)
cd native/rust
cargo test --all-targets
cargo clippy --all-targets -- -D warnings
cd ../..

# 2. PE compatibility fixtures
python3 tests/test_pe_compat.py

# 3. APK
./gradlew assembleDebug

# 4. Optional native runtime (Box64; Wine experiments need CI-scale resources)
tools/build-hangover.sh

# 5. Architecture sanity check on packaged .so files
bash tools/check-arm-compat.sh app/src/main/jniLibs/arm64-v8a

# 6. Compact Linux host CLI (no Android SDK/NDK required)
bash tools/build-linux-native.sh
```

The Linux CLI is a host-side validation/log/launch helper, not a full desktop port. See [`docs/LINUX_NATIVE.md`](docs/LINUX_NATIVE.md) for scope and usage.

Native binaries under `app/src/main/jniLibs/` and Wine assets under `app/src/main/assets/wine/` are build outputs, not committed to git; see [`FILE_SIZE_POLICY.md`](FILE_SIZE_POLICY.md).

---

## Runtime and storage safety

The runtime path was hardened against unbounded disk growth and environment leakage (cycles BH-60…BH-75):

- **Private per-run CWD** — each launch uses an isolated `filesDir/work/<exe>` directory; previous artifacts are erased before the run.
- **Environment lockdown** — emulator/Wine variables (`BOX64*`, `BOX86*`, `BOX32*`, `WINE*`), inherited `LD_*`, DBus/Wayland display sockets, and external temp locations are discarded; `HOME`, `TMPDIR`, and `XDG_*` are forced inside the private prefix/workdir.
- **Trace/DynCache disabled** — `BOX64_DYNACACHE=0`, `LIMIT=32`, dump/trace off; prefixes are recreated clean on every run.
- **Core dumps disabled (BH-98)** — the forked child sets `RLIMIT_CORE=0` before `execve`; repeated Wine/Box64 crashes cannot write multi-GB `core.*` files between the 1-second disk polls.
- **Storage guard (BH-99, BH-100, BH-105)** — preflight refuses to fork below 1 GB free; a second check after Wine asset staging aborts below 512 MB; the runtime guard measures only volatile trees (`work`, `prefix`, `cacheDir`, top-level `core*`/`*.log`/`*.trace`/`*.dmp`) at depth 12, counts symlink-to-file sizes (BH-99), and clears volatile data on trip or on Stop.
- **Race-safe process stop (BH-104)** — `stopActive` clears the active-PID slot only when it still holds the process being stopped; a concurrent relaunch cannot lose its PID.
- **Volatile artifact pruning (BH-100)** — `core.*`, `*.log`, `*.trace`, `*.dmp`, and `.box64` remnants are removed before re-staging and on Stop; a stale version marker wipes the entire staging tree (BH-101) instead of only two subfolders.
- **Idempotent staging** — large binaries are copied only when missing or changed; stale asset trees are pruned before a version-driven re-extraction.

Privacy and data-handling details are in [`PRIVACY.md`](PRIVACY.md).

---

## Compatibility scope and non-goals

**Supported by the current debug path:** small x86_64 console PE applications through Box64; the fixtures under `tests/fixtures/exe/` are the regression cases. The Wine arm64/Hangover track remains experimental and non-fatal.

**Not promised by the current build:**

- ARM32 / x86 32-bit Windows applications without a complete WoW64 stack.
- .NET Framework applications, Direct3D gaming-grade graphics, anti-cheat or DRM-protected titles, and kernel drivers.
- A click-through Wine desktop environment; ExeStart launches individual executables through a native bridge.

**Failure policy:** an unsupported PE format is rejected at import; a missing or invalid native runtime produces a visible no-runtime status and exit code before any process is forked.

The optional Linux CLI uses system Wine for PE files and direct execution for native ELF files. Box64 is not a PE loader; it only supports compatible Linux ELF emulation. The nonkernel live-runtime smoke test verifies a disposable Linux AArch64 guest, but it does not provide Android/Bionic or Windows PE compatibility.

---

## Repository layout

| Path | Purpose |
|---|---|
| `app/src/main/java/com/onisonge/exestart/` | Kotlin UI, activities, controller, cheat trainer bridge, JNI bindings |
| `native/rust/` | Rust `cdylib` core (`libexestart_jni.so`): parser, FFI, state, trainer |
| `app/src/main/jniLibs/arm64-v8a/` | Generated native libraries (gitignored build outputs) |
| `app/src/main/assets/wine/` | Generated Wine runtime assets when the Wine experiment succeeds |
| `tools/build-hangover.sh` | Pinned Box64 build + Wine/Hangover experiment driver |
| `tools/patches/` | Compatibility patches applied to upstream native sources |
| `tools/check-arm-compat.sh` | ELF architecture / alignment / NEEDED audit |
| `compat/` | Android 8 / bionic compatibility shims compiled into Wine experiments |
| `tests/` | PE fixtures and compatibility matrix data |
| `docs/` | Architecture, build audit, migration, optimization, and compatibility documentation |

---

## Documentation index

| Document | Contents |
|---|---|
| [docs/DESIGN.md](docs/DESIGN.md) | Architecture decisions and component contracts |
| [docs/WINE_ANDROID8_MIGRATION.md](docs/WINE_ANDROID8_MIGRATION.md) | Wine on Android 8 / bionic migration plan and iteration tracker |
| [docs/HANGOVER_BUILD_AUDIT.md](docs/HANGOVER_BUILD_AUDIT.md) | Native build script audit, upstream pins, and risk register |
| [docs/ANDROID8_COMPAT.md](docs/ANDROID8_COMPAT.md) | Android 8 (API 26) compatibility audit |
| [docs/EXE_COMPAT_MATRIX.md](docs/EXE_COMPAT_MATRIX.md) | Executable compatibility observations |
| [docs/HELLO_EXE_SMOKE.md](docs/HELLO_EXE_SMOKE.md) | `hello.exe` fixture smoke results and device-run checklist |
| [docs/ARM_COMPAT_MATRIX.md](docs/ARM_COMPAT_MATRIX.md) | ARM64 native library compatibility matrix |
| [docs/VIRTUAL_CONTROLLER.md](docs/VIRTUAL_CONTROLLER.md) | Controller overlay mapping contract |
| [docs/RUST_MIGRATION_BENCH.md](docs/RUST_MIGRATION_BENCH.md) | Rust migration scope and benchmarks |
| [docs/optimization_cycles.md](docs/optimization_cycles.md) | Compat / speed / efficiency decision cycles |
| [docs/UI_TOKENS.md](docs/UI_TOKENS.md) | Visual design tokens |
| [BUILD_GITHUB.md](BUILD_GITHUB.md) | Step-by-step GitHub Actions build guide |
| [TEST_REPORT.md](TEST_REPORT.md) | Test coverage summary |
| [HANDOFF.md](HANDOFF.md) | Phase status, device test checklist, and session log |
| [AGENTS_GUIDE.md](AGENTS_GUIDE.md) | Repository conventions for automated contributors |
| [BUG_HUNT_LOG.md](BUG_HUNT_LOG.md) | Numbered bug-hunt findings (BH-01…) and fixes |
| [INCONSISTENCY_LOG.md](INCONSISTENCY_LOG.md) | Cross-document inconsistency register |
| [FILE_SIZE_POLICY.md](FILE_SIZE_POLICY.md) | Binary size and commit policy |
| [R8_RELEASE_POLICY.md](R8_RELEASE_POLICY.md) | R8/minification and release policy |
| [PRIVACY.md](PRIVACY.md) | On-device data handling and privacy statement |

---

## Testing and quality gates

- `python3 tests/test_pe_compat.py` — 12 PE fixture cases (DOS stub, bad magic, truncated headers, machine detection, anti-cheat scan); must remain green.
- `cargo test --all-targets` — Rust parser, state machine, gamepad queue, and trainer tests.
- `cargo clippy --all-targets -- -D warnings` — strict warnings as errors in CI.
- `./gradlew :app:testDebugUnitTest` — pure-JVM controller layout, mapping, touch-router, PE-fallback, and cheat-table JSON tests (40 cases); no device or NDK required.
- `bash tools/check-arm-compat.sh <dir>` — every shipped `.so` must be AArch64 ELF with safe `LOAD` alignment and expected `NEEDED` entries.
- CI `build-apk` verifies the assembled APK with `aapt` and `apksigner`; native experiments that fail do not mark the Box64 APK red.

---

## Privacy

ExeStart performs file inspection and process launching on-device. It does not upload executables, logs, or device identifiers to a backend; the optional run log stays local until the user chooses to share it. See [`PRIVACY.md`](PRIVACY.md).

---

## Roadmap and device checklist

The immediate on-device work (recorded in [`HANDOFF.md`](HANDOFF.md)):

1. On an arm64 Android device, launch `tests/fixtures/exe/hello.exe` through the Box64 path and capture the exit code and stdout (`Hello from Win32!` expected); the PE fixture already passes a host-Wine smoke run recorded in [`docs/HELLO_EXE_SMOKE.md`](docs/HELLO_EXE_SMOKE.md), but that result does not validate the Android AArch64 runtime.
2. Verify the staged Wine `ntdll.so` resolution on hardware; record the next missing module if the loader starts.
3. Confirm the 1 GB preflight and disk-guard breakdown (`work` / `prefix` / `cache` / `files`) on a low-storage device.
4. Move the Wine tier from `loader` toward an actual `.exe` smoke run; keep Wine experiments non-fatal until hardware evidence exists.

---

## License

- ExeStart application code: **MIT**.
- Rust native core and compatibility shims: **LGPL-2.1** where derived from the Wine ecosystem; see `native/rust/Cargo.toml`.
- Wine and Hangover: **LGPL-2.1**, dynamically linked and built from pinned upstream source; source references and build pins are recorded in [`docs/HANGOVER_BUILD_AUDIT.md`](docs/HANGOVER_BUILD_AUDIT.md).
- Box64: **MIT**.

Upstream license notices are retained with the corresponding sources and packaged assets.
