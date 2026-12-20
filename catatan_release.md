# Catatan Release — ExeStart rev A

- app-debug.apk · 12 MB · debug-signed (sideload only, rev A)
- ABI: arm64-v8a · minSdk 28 · targetSdk 35
- Berisi: UI 6 panel + JNI bridge (libexestart_jni.so, AArch64 verified) + PE validator
- TIDAK berisi runtime Wine/Box64 (ukuran mesin build) — isi via tools/build-hangover.sh di mesin ≥15GB/8GB, build ulang
- Checklist uji: HANDOFF.md
