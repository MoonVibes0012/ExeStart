# ExeStart Linux native CLI

`exestart-cli` is a compact host-side command-line tool for the non-Android
parts of ExeStart. It is built from the same Rust core used by the Android JNI
library.

## What it is

- Validate PE files and print architecture/subsystem/CLR/DLL heuristics.
- Parse Wine/Box64/ExeStart logs into structured records.
- Detect native runtimes (`wine64`, `wine`, `box64`, `nonkernel-rs`).
- Launch a native Linux ELF directly.
- Launch a Windows PE through system Wine with an isolated `WINEPREFIX`.

## What it is not

This is **not** a complete Linux desktop port of the Android app. The Kotlin UI,
Android storage, JNI lifecycle, Android package installation, and Android
Wine/Box64 packaging are not replaced by this CLI.

Box64 is also not a Windows PE loader. It can run compatible Linux x86_64 ELF
binaries on an AArch64 host; Windows PE execution still requires Wine or a
compatible Windows runtime.

## Build

```bash
tools/build-linux-native.sh
```

The output is:

```text
dist/exestart-linux-x86_64-unknown-linux-gnu.tar.gz
dist/exestart-linux-x86_64-unknown-linux-gnu.tar.gz.sha256
```

The script does not download Wine or Box64 and does not require Android SDK,
NDK, Gradle, Docker, KVM, or a guest image.

## Usage

```bash
bin/exestart-cli doctor --json
bin/exestart-cli validate game.exe --json
bin/exestart-cli parse-log wine.log --json
bin/exestart-cli run game.exe --prefix ./prefix -- --arg1 --arg2
```

By default, Wine environment variables such as `WINEARCH`, `WINESERVER`, and
`WINEDLLPATH` are cleared and `WINEPREFIX` is set to a local directory. Use
`--keep-wine-env` only when the inherited environment is intentionally
required.

A nonzero exit from the game is not treated as a Wine/Box64 spawn failure and
does not trigger an automatic fallback. Explicit runtime selection is available
with `--runtime native|wine|box64`.

## Live nonkernel runtime smoke

```bash
tools/live-runtime-smoke.sh
```

This fetches the compact pinned guest runtime if needed and runs `uname -a`
inside the disposable Linux AArch64 guest. It verifies the live runtime path,
but it does not run Android APKs or Windows PE files.
