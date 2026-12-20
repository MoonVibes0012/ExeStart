# ExeStart

Runs Windows `.exe` files on Android — no VM, no proot container, no emulator, no root.

![ExeStart demo](docs/demo/exestart-demo.gif)

[▶ Walkthrough (MP4)](docs/demo/exestart-demo.mp4)

## How it works

ExeStart bundles Wine built natively against Android's bionic libc (the Hangover
build), paired with Box64 for x86_64 → ARM64 instruction translation. There is no
Linux distro underneath, no chroot, and no QEMU — the whole stack lives inside one
APK process.

```
UI (Kotlin)  →  JNI (C)  →  fork/execve wine64  →  Box64 DynaRec  →  guest .exe
```

When you tap Run, the app validates the PE header, prepares a Wine prefix in the
app's private storage, and forks `wine64` with stdout/stderr piped straight into the
log screen. Nothing runs as root and nothing leaves the device.

## What to expect

This is honest engineering, and rev A is early:

- **Works today:** small console x86_64 binaries (CLI tools, utilities). The
  bundled `tests/fixtures/exe/hello.exe` is the reference test case.
- **Doesn't work yet:** 32-bit x86 binaries (needs the WoW64/Box32 path), .NET
  Framework apps, Direct3D games, anything with anti-cheat or kernel drivers.
- **Failure is handled, not hidden.** Unsupported architectures are rejected at
  import with `PE invalid · arch unsupported`; if the runtime is missing or
  `wine64` fails to exec, you get a toast with the exit code instead of a crash.

## Building

Two separate concerns:

**1. The APK itself** — standard Android toolchain:

```
./gradlew assembleDebug
```

Requires JDK 17, SDK 35, NDK r27+. The JNI bridge (`native/src/exestart_jni.c`)
builds automatically through CMake.

**2. The Wine runtime** — cross-compiled separately, because a full Hangover
build wants 15+ GB of disk and 8 GB of RAM:

```
tools/build-hangover.sh
```

This clones hangover-wine and box64, cross-compiles both for `arm64-v8a`, and
drops `libwine64.so` / `libbox64.so` into `app/src/main/jniLibs/` (gitignored —
the shared objects are far too large to commit; see FILE_SIZE_POLICY.md). The
naming matters: Android only auto-extracts binaries named `lib*.so` into
`nativeLibraryDir`, which is how the app locates `wine64` at launch.

The Wine prefix is generated on-device at first run — no rootfs image ships with
the APK.

## Repo layout

| Path | What it is |
|---|---|
| `app/src/main/java/.../MainActivity.kt` | All six screens, built with plain Views |
| `.../ExeStartJni.kt` + `native/src/exestart_jni.c` | fork/exec bridge and PE parser |
| `.../WinePrefixMgr.kt` | Prefix lifecycle, runtime discovery |
| `tools/build-hangover.sh` | Wine + Box64 cross-compile pipeline |
| `docs/DESIGN.md` | Architecture decisions and their reasoning |
| `HANDOFF.md` | Per-phase build status, device test checklist |

## Status

rev A — debug builds only, `arm64-v8a`, Android 9+.

## License

ExeStart's own code is MIT. It links against third-party runtimes that carry
their own obligations — Wine and Hangover are LGPL-2.1 (kept as dynamically
linked `.so` files for that reason), Box64 is MIT. Their notices ship in the APK
under `assets/`.

> (Note: Contains AI-generated content from Doubao.)