# AGENTS_GUIDE — ExeStart

## Peta kode (rev B)
- `app/src/main/java/com/onisonge/exestart/`
  - `MainActivity.kt` — UI programatik (Views): Home, Config, Running/Log, Toast, Modal, Settings + Controller settings/test entry. Semua warna/font inline sesuai `docs/UI_TOKENS.md`.
  - `ExeStartJni.kt` — bridge native (`libexestart_jni.so` — **Rust cdylib sejak rev B**): `execWine()` (fork+execve+pipe fd) & `stopPid()`.
  - `PeValidator.kt` — `validate(ByteArray)` → `Result(valid, machine, subsystem, size)`; kontrak rev A tetap.
  - `PeValidatorExt.kt` — **rev B**: `validateExt(ByteArray)` → `ExtResult` (isDLL/hasCLR/hasAntiCheat/isConsole/isGUI) + `warnings` untuk UI.
  - `ExeFilePicker.kt` — SAF import + salin ke `filesDir/imported/` (limit 500 MB, validasi header ≤64 MB).
  - `WinePrefixMgr.kt` — prefix di `filesDir/prefix`, runtime Wine di `nativeLibraryDir` fallback `filesDir/wine/bin/wine64`.
  - `LogCapture.kt` — reader thread stdout/stderr → history + Flow.
  - `controller/` — **rev B virtual controller**:
    - `VirtualControllerMapping.kt` (XInput/DInput keycode kontrak), `VirtualControllerLayout.kt` (data class + JSON parser mini), `TouchRouter.kt`, `ControllerPrefs.kt` (+`PresetCatalog`), `GameControllerBridge.kt` (JNI front), `ControllerRenderer.kt`, `VirtualControllerOverlayView.kt`, `VirtualControllerKnobView.kt`, `VirtualControllerService.kt` (SYSTEM_ALERT_WINDOW overlay).
  - `ui/ControllerSettingsScreen.kt`, `ui/ControllerTestScreen.kt` — UI section + test mode.
  - `dev/` (BH-108/BH-114…117): `StorageQuotaPolicy`+`StorageQuotaPrefs` (OFF/1..4 GiB); `HardwareProfile(.kt)` tier LOW/BALANCED/HIGH; `LinuxCompatTuner` peta env + `filesDir/dev-compat.env`; `LoopGuard` anti-loop lapis 1; `RuntimeClassifier` (.NET/Java/Python/VB/Delphi/MSVC/Native). UI: `ui/StorageQuotaScreen.kt`, `ui/DevOverviewScreen.kt` (kartu read-only di Settings, dalam ScrollView).
- `native/rust/` — **crate Rust rev B** (menggantikan C JNI):
  - `src/{lib,pe_validator,log_parser,state,gamepad_state,jni_export}.rs`; test integrasi `tests/`; bench `examples/pe_bench.rs` (hasil: `docs/RUST_MIGRATION_BENCH.md`).
  - Build: `cargo build --release --target aarch64-linux-android` (linker di `.cargo/config.toml` = `aarch64-linux-android26-clang`, butuh NDK bin di PATH) → copy `libexestart_jni.so` ke `app/src/main/jniLibs/arm64-v8a/`. Di CI otomatis (workflow android.yml).
- `native/legacy/` — C JNI lama (arsip; tidak di-build sejak rev B).
- `compat/` — shim posix_spawn bionic <28 (`posix_spawnp_shim.c`) + host test.
- `tools/build-hangover.sh` — box64 + eksperimen wine non-fatal rev B → `jniLibs/arm64-v8a/` (gitignored).
- `tools/auto-commit-watcher.sh` (BH-109) — polling debounced commit+push `main`; menolak commit bila pola token ter-stage; remote wajib URL polos (kredensial via credential helper, bukan repo).
- `assets/controller_presets.json` — preset layout xbox/ps/switch/generic.
- `docs/` — WINE_ANDROID8_MIGRATION, VIRTUAL_CONTROLLER, ARM_COMPAT_MATRIX, EXE_COMPAT_MATRIX, RUST_MIGRATION_BENCH, dll.

## Jebakan
- `libwine64.so` ~100–120 MB — JANGAN commit (FILE_SIZE_POLICY). Nama `lib*.so` wajib agar Android mengekstrak ke `nativeLibraryDir`.
- JNI: signature Kotlin ↔ Rust (`Java_com_onisonge_exestart_...` di `jni_export.rs`) harus sinkron. `PeValidator.Result`/`ExtResult` di-keep di proguard. `catch_unwind` wajib di setiap `extern "system"` fn.
- `execWine` blocking — panggil dari Dispatchers.IO saja.
- Machine 0x014C (x86 32-bit) butuh jalur WoW64/Box32 — rev B masih x86_64 (BOX32 eksperimen di CI).
- Rust build butuh NDK `llvm` bin di PATH — kalau `linker not found`, export PATH dulu.
- Overlay controller butuh `SYSTEM_ALERT_WINDOW` — minta izin via Settings intent (bukan runtime grant biasa); `TYPE_APPLICATION_OVERLAY` aman di API 26.
- Angka/glyph asing di akhir file yang baru ditulis ("ec"/"over"/"x") — cek `git diff` sebelum commit (sudah 6× kejadian).
- Token PAT: jangan pernah ditulis ke `.git/config`, `local.properties`, `.env`, atau berkas terlacak; pakai credential helper di luar repo dan cabut token yang pernah muncul di chat (BH-107/BH-109).
- KVM tidak tersedia di sandbox (container tanpa `vmx/svm` + `/dev/kvm`); lihat `docs/KVM_AUDIT.md` — uji runtime dilakukan di HP fisik arm64, bukan emulator KVM.

## Dokumen pendamping

- `KNOWLEDGE_GRAPH.md` — peta komponen, edge, ADR, dan batas (snapshot 29 Des 2026).
- `RENCANA.md` — protokol eksekusi: Definition of Ready/Done, matriks tes, error handling, register bug.
- `HEMAT_TOKEN.md` — aturan output agent yang hemat token tanpa mengorbankan kualitas.
- `DESAIN_UI.md` — token, hierarki, state, dan checklist tampilan layar.
