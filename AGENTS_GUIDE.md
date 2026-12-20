# AGENTS_GUIDE — ExeStart

## Peta kode
- `app/src/main/java/com/onisonge/exestart/`
  - `MainActivity.kt` — UI programatik (Views) 6 panel: Home, Config, Running/Log, Toast, Modal, Settings. Semua warna/font inline sesuai `docs/UI_TOKENS.md`.
  - `ExeStartJni.kt` — bridge native (`libexestart_jni.so`): `execWine()` (fork+execve+pipe fd) & `stopPid()`.
  - `PeValidator.kt` — `validate(ByteArray)` → `Result(valid, machine, subsystem, size)`; JNI membangun `Result` via `NewObject`.
  - `ExeFilePicker.kt` — SAF import + salin ke `filesDir/imported/`.
  - `WinePrefixMgr.kt` — prefix di `filesDir/prefix`, runtime Wine di `nativeLibraryDir` (auto-extract dari jniLibs) fallback `filesDir/wine/bin/wine64`.
  - `LogCapture.kt` — reader thread stdout/stderr → history + Flow.
- `native/src/exestart_jni.c` — PE parse + fork/exec/wait + kill.
- `tools/build-hangover.sh` — cross-compile hangover-wine + box64 → `app/src/main/jniLibs/arm64-v8a/` (gitignored).

## Jebakan
- `libwine64.so` ~100–120 MB — JANGAN commit (FILE_SIZE_POLICY). Nama `lib*.so` wajib agar Android mengekstrak ke `nativeLibraryDir`.
- JNI: ubah signature Kotlin ↔ C harus sinkron (`Java_com_onisonge_exestart_...`). `PeValidator.Result` di-keep di proguard.
- `execWine` blocking — panggil dari Dispatchers.IO saja.
- Machine 0x014C (x86 32-bit) butuh jalur WoW64/Box32 — rev A hanya x86_64.
