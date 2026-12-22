# ExeStart rev C — BUILD_INFO (2026-12-22)
- Commit: 2389296 "Fix layout JSON round-trip: always serialize shape for stick controls"
- Build: lokal (assembleDebug, debug-signed) + CI GitHub Actions (workflow android.yml)
- Toolchain: JDK 17.0.21 · Rust 1.100.1 (aarch64-linux-android) · NDK 27.2.12479018 · Android SDK platform-35 / build-tools 35.0.0 · Gradle 8.10 (wrapper)
- minSdk 26 (Android 8+) — aapt verified `sdkVersion:'26'` ✅ (tidak dinaikkan)
- APK: app-debug.apk ±6,0 MB · versionCode 2 · 0.2.0-revB · package com.onisonge.exestart
- Native libs: lib/arm64-v8a/libexestart_jni.so (446 KB, Rust cdylib, AArch64, 16 simbol JNI)
- Debug cert SHA-256: 0a1a21378c23683f4e1ec81966ae922b65fd21365d10e73b0159aaa5aadc0365
- Kelas Kotlin di dex (kunci): GameTrainerBridge (cheat), VirtualControllerService, VirtualControllerOverlayView, TouchRouter, ControllerRenderer, LogCapture, PeValidator/PeValidatorExt, CheatModeScreen, WinePrefixMgr, MainActivity
- Wine runtime (libwine64.so) & box64: tidak termasuk (eksperimen wine tetap deferred; APK no-wine — Start tanpa wine → exit 127, handled UI)
