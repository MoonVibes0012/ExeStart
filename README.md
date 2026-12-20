# ExeStart

[![Build APK](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml/badge.svg)](https://github.com/MoonVibes0012/ExeStart/actions/workflows/android.yml)
![platform](https://img.shields.io/badge/platform-Android%208%2B%20%28arm64%29-4ba3a3)
![status](https://img.shields.io/badge/status-rev%20B--debug-4ba3a3)
![license](https://img.shields.io/badge/license-MIT%20%2B%20LGPL--2.1--2.1-8a93a4)

Run Windows `.exe` files on Android — **no VM, no proot container, no QEMU emulator, no root.**

## Status

**rev B (2026-12-21) — in progress.** Debug builds are produced by GitHub Actions (no laptop needed). The rev B APK ships the UI shell + **Rust JNI cdylib** + **virtual controller overlay**; the Wine runtime (Hangover bionic + Box64) is built separately by CI and bundled when its build succeeds — otherwise the APK falls back to no-wine mode and fails gracefully (toast `exit 127`) at Start.

## Features (rev B)

- **Home / file list** — import `.exe` via the system file picker (SAF, no storage permission)
- **PE validator** — architecture detection (PE32 / PE32+) at import; unsupported archs are rejected with `PE invalid · arch unsupported`
- **Config / Launch** — per-file arguments, default Wine prefix, display mode
- **Running / Log** — live stdout/stderr streaming from `fork/execve wine64` via pipes, autoscroll, copy/clear log
- **Error surfaces** — toast for recoverable failures, modal for fatal ones, both with exit codes
- **Virtual controller (rev B)** — on-screen Xbox/PS/Switch/Generic overlay, layout editor, presets, opacity/scale/haptics; mapping contract frozen for Wine XInput (rev C) — see `docs/VIRTUAL_CONTROLLER.md`
- **Rust JNI (rev B)** — PE validator (extended: DLL/.NET/anti-cheat/GUI detect + warnings), log parser, state machine, gamepad queue; see `docs/RUST_MIGRATION_BENCH.md`
- **Settings** — prefix root, runtime info (Wine 10.x bionic · Box64 0.3.8), appearance

## Architecture

ExeStart bundles Wine built natively against Android's bionic libc (the Hangover approach), paired with Box64 for x86_64 → ARM64 instruction translation. No Linux distro underneath, no chroot — the whole stack lives inside one APK process.

```
UI (Kotlin)  →  JNI (C)  →  fork/execve wine64  →  Box64 DynaRec  →  guest .exe
```

Details and design rationale: [docs/DESIGN.md](docs/DESIGN.md).

## Building

### Build via GitHub Actions (recommended — no laptop needed)

Go to **Actions → android → Run workflow**. The workflow runs unit tests, attempts the Hangover/Box64 native build (cached, pinned commits), then produces `app-debug.apk` — with the Wine runtime if the native build succeeded, without it otherwise. Artifacts: `exestart-debug-apk-with-wine` (~140 MB) or `exestart-debug-apk-no-wine` (~12 MB). Full guide: [BUILD_GITHUB.md](BUILD_GITHUB.md).

### Build locally

Requires JDK 17, Android SDK 35, NDK r27+:

```bash
./gradlew assembleDebug          # APK (JNI bridge builds via CMake)
tools/build-hangover.sh          # Wine + Box64 runtime (needs ~5 GB disk, ≥4 GB RAM)
```

Native `.so` files land in `app/src/main/jniLibs/` (gitignored — see [FILE_SIZE_POLICY.md](FILE_SIZE_POLICY.md)); Android auto-extracts binaries named `lib*.so` to `nativeLibraryDir`, which is how the app locates `wine64` at launch.

## Demo

![ExeStart demo](docs/demo/Code_Generated_Image.gif)

▶ [Walkthrough video (MP4)](docs/demo/exestart-demo.mp4)

## Documentation

| Doc | Contents |
|---|---|
| [HANDOFF.md](HANDOFF.md) | Per-phase build status, device test checklist |
| [AGENTS_GUIDE.md](AGENTS_GUIDE.md) | Repo conventions for automated agents |
| [docs/DESIGN.md](docs/DESIGN.md) | Architecture decisions and reasoning |
| [docs/UI_TOKENS.md](docs/UI_TOKENS.md) | Design tokens (colors, type, layout) |
| [docs/ANDROID8_COMPAT.md](docs/ANDROID8_COMPAT.md) | Android 8 (API 26) compatibility audit |
| [docs/HANGOVER_BUILD_AUDIT.md](docs/HANGOVER_BUILD_AUDIT.md) | Native build script audit + pins |
| [BUG_HUNT_LOG.md](BUG_HUNT_LOG.md) | Bug hunt log (BH-xx entries) |
| [FILE_SIZE_POLICY.md](FILE_SIZE_POLICY.md) | Binary/file size policy |
| [R8_RELEASE_POLICY.md](R8_RELEASE_POLICY.md) | R8 / minification policy |
| [PRIVACY.md](PRIVACY.md) | Privacy: nothing leaves the device |

## What to expect (honest scope)

- **Works today:** small console x86_64 binaries. `tests/fixtures/exe/hello.exe` is the reference test case.
- **Out of scope for rev A:** 32-bit-only x86 without WoW64, .NET Framework, Direct3D games, anti-cheat/DRM, kernel drivers.
- **Failure is handled, not hidden:** unsupported archs are rejected at import; a missing runtime gives a toast with the exit code, never a crash.
- **First CI run is slow:** the Hangover Wine build takes a while on the runner; the cache (`~/.cache/exestart-hangover`) makes later runs faster.

## License

ExeStart's own code is **MIT**. It links third-party runtimes with their own obligations: **Wine & Hangover — LGPL-2.1** (kept as dynamically linked `.so`), **Box64 — MIT**. Their notices ship in the APK under `assets/`.
