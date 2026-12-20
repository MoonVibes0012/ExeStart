# HANDOFF — ExeStart rev A (2026-12-20)

## §0 Kondisi mesin build
2 core · 3 GB RAM · 9,7 GB disk. Toolchain: JDK 17.0.21, Android SDK (platform-35, build-tools 35.0.0, NDK r27c, CMake 3.22.1), Gradle 8.9, mingw-w64 10-win32.

## Status per fase
- FASE 0 ✅ Toolchain terpasang.
- FASE 1 ✅ Scaffold repo lengkap (lihat AGENTS_GUIDE.md).
- FASE 2 ⚠️ **Tidak dieksekusi di sandbox** — keputusan engineering: cross-compile Hangover Wine butuh ≥15 GB disk + ≥8 GB RAM + berjam-jam; mesin hanya 3 GB/9,7 GB. `tools/build-hangover.sh` (wine bionic + box64) siap pakai untuk mesin yang memenuhi syarat. Konsekuensi: APK rev A berisi `libexestart_jni.so` + UI + JNI lengkap, **tanpa** `libwine64.so`/`libbox64.so` — Start akan gagal dengan exit 127 sampai runtime Wine diisi (desain sudah mengantisipasi: toast error, bukan crash).
- FASE 3 ✅ JNI bridge (C), Kotlin shell, UI 6 panel.
- FASE 4 ✅ `assembleDebug` BUILD SUCCESSFUL — app-debug.apk 12 MB, `lib/arm64-v8a/libexestart_jni.so` ELF AArch64 terverifikasi. Unit test `testDebugUnitTest` lulus. Fixture `hello.exe` (PE32+) & `hello32.exe` (PE32) terverifikasi via `file`.
- FASE 5 Bug hunt: JNI C diaudit saat penulisan (duplikat deklarasi & header signal sudah diperbaiki; pipe fd via ParcelFileDescriptor; kill via SIGTERM). Tidak ada emulator/perangkat → pengujian runtime Wine hanya bisa di perangkat user (checklist di bawah).
- FASE 6 ✅ Packaging changed-files + release-files.

## Checklist uji user di HP (arm64, Android 9+)
1. Install app-debug.apk (sideload, debug-signed).
2. Buka → Home kosong → + Import .exe → pilih `hello.exe` → masuk list "488 KB · x86_64 · PE32+".
3. Run → Start → tanpa libwine64.so: toast "Wine gagal start · exit 127" (ekspektasi rev A tanpa runtime).
4. Setelah `tools/build-hangover.sh` dijalankan di mesin besar dan hasilnya disalin ke `jniLibs/arm64-v8a/`, build ulang APK → Start → log streaming "Hello from Win32!" → exit 0.
5. `adb logcat | grep -Ei "exestart|wine|box64"`.

## Batas jujur
- Tidak ada runtime Wine di APK ini (lihat FASE 2). Semua jalur error sudah ditangani UI (toast, bukan crash).
- Tidak ada pengujian perangkat nyata (sandbox tanpa emulator) — hanya static + unit test.
- Tidak ada keystore release (rev A = debug, sideload only).
