# KNOWLEDGE GRAPH — ExeStart

**Snapshot:** 29 Desember 2026 · `ExeStart@24aca79` (0.2.4-beta.1)
**Slice:** P2 · ExeStart — bagian ExeStart dari knowledge graph portofolio **Tinker · ExeStart · nonkernel-rs**, dipecah per repo pada 30 Desember 2026. ID global dipertahankan (`E-*`, `ED-E*`, `ADR-E-*`, `R-*`, `X-*`, `ADR-X-*`).
**Sumber:** clone utuh repo beserta riwayat git. Setiap node dan edge punya jangkar bukti berupa path file, ID commit, atau ID keputusan (`BH-xxx`, `INC-xx`).
**Repo saudara:** `Tinker` (P1) dan `nonkernel-rs` (P3) — masing-masing punya `KNOWLEDGE_GRAPH.md` sendiri dengan struktur dan ID yang sama.

> **Cara membaca dokumen ini.** Ini adalah knowledge graph dalam bentuk Markdown: **node** = proyek, komponen, atau keputusan arsitektur; **edge** = hubungan berlabel dan berarah (`from → to`) dengan tipe relasi dan tingkat bukti. Diagram Mermaid adalah tampilan visualnya; tabel edge adalah representasi presisi yang bisa dicari (`Ctrl+F`) dan diparsing.

---

## 0. Legenda

### 0.1 Prefix node

| Prefix | Entitas | Contoh |
|---|---|---|
| `P` | Proyek | `P1 Tinker`, `P2 ExeStart`, `P3 nonkernel-rs` |
| `T` | Komponen/internal Tinker | `T-05 Home` |
| `E` | Komponen/internal ExeStart | `E-04 WinePrefixMgr` |
| `N` | Komponen/internal nonkernel-rs | `N-03 host.rs` |
| `X` | Konsep/keputusan lintas proyek | `X-01 Rust core + shell tipis` |
| `R` | Edge lintas proyek | `R-01` |
| `ED-*` | Edge internal proyek | `ED-T03`, `ED-E05`, `ED-N02` |
| `ADR-*` | Architecture Decision Record | `ADR-T-01`, `ADR-E-01`, `ADR-N-01` |

### 0.2 Tipe edge

| Tipe | Arti | Arah |
|---|---|---|
| `uses` / `uses_tool` | Komponen/proyek memanggil atau memakai yang lain | berarah |
| `depends_on` | Butuh keberadaan/antarmuka pihak lain | berarah |
| `implements` | Kode mewujudkan kontrak/kebijakan | berarah |
| `produces` | Menghasilkan artifact/data | berarah |
| `audits_artifact` | Memeriksa artifact proyek lain | berarah |
| `fetches_ci_artifact` | Mengunduh artifact dari CI proyek lain | berarah |
| `shares_stack` | Sama-sama memakai teknologi/toolchain yang sama (bukan kode bersama) | dua arah |
| `shares_practice` | Sama-sama memakai konvensi/proses yang sama | dua arah |
| `conceptually_related` | Mirip secara konsep/produk | dua arah |
| `evaluated_rejected` | Sempat dinilai lalu ditolak/dibatasi | berarah |
| `documented_by` | Edge hanya didukung dokumen, belum kode/runtime | berarah |
| `planned_for` / `stub_for` | Direncanakan/distub, belum diimplementasi | berarah |
| `explicit_non_goal` | Sengaja tidak didukung | berarah |
| `no_code_link` | Tidak ada hubungan kode (dicatat sebagai batas) | — |

### 0.3 Tingkat bukti

| Label | Arti |
|---|---|
| `VERIFIED` | Terbaca langsung di kode, konfigurasi build, atau workflow repo. |
| `DOCUMENTED` | Tertulis di dokumen repo (README/ADR/HANDOFF/log); belum tentu teruji runtime. |
| `PLANNED` | Ada di roadmap/stub/komentar, belum ada implementasi. |
| `INFERRED` | Analisis dari penulis dokumen ini, bukan klaim eksplisit repo. |

---

## 1. Identitas

| Field | Nilai |
|---|---|
| **Repo** | `ExeStart` (public) · branch `main` · HEAD `24aca79` (merge PR #2 audit-fixes-2026-12-27) · 179 commit |
| **Tujuan** | Menjalankan **Windows PE executable di Android** tanpa virtual machine, proot, chroot, atau root. "No VM, no root, no filesystem image — fail loud, fail safe." |
| **Status aplikasi** | `com.onisonge.exestart` · **versionCode 8 / 0.2.4-beta.1** · minSdk 26 · target/compileSdk 35 · arm64-v8a · debug-signed / beta signing opsional via secrets |
| **Runtime** | **Box64** v0.3.8 pin `81c56d7` (packaged, path aktif); **Wine/Hangover bionic arm64ec** — Hangover `56e385b` (tag hangover-11.16), Wine `4ddf1ba` (tier `loader` ada, smoke `.exe` di HP belum tuntas); wowbox64 `2f130fa` dicatat TODO; shim kompat Android 8 / bionic |
| **Toolchain** | Kotlin 1.9.24 · AGP 8.5.2 · Gradle 8.10 · JDK 17 · NDK 27.2.12479018 · Rust stable (`aarch64-linux-android` target, linker `aarch64-linux-android26-clang`) |
| **Native core** | Crate `exestart_native` **0.2.2** (Cargo.toml) → `libexestart_jni.so` (cdylib + rlib) + host binary `exestart-cli` · `jni = "0.21"`, `libc = "0.2"` · license LGPL-2.1 |
| **Dependensi Android** | core-ktx 1.13.1, appcompat 1.7.0, recyclerview 1.3.2, lifecycle-runtime-ktx 2.8.4, material 1.12.0, JUnit 4.13.2 — **tanpa Compose** |
| **Test (snapshot kode)** | **77** `@Test` JVM (13 file), **62** `#[test]` Rust (unit + integrasi), **12** kasus `tests/test_pe_compat.py`; `cargo clippy --all-targets -- -D warnings`; `tools/check-arm-compat.sh`; verifikasi APK `aapt`/`apksigner` |
| **CI** | `.github/workflows/android.yml`: `unit-test` → `build-hangover` → `build-apk`; artifact APK 3 tier + `hangover-native-libs` + `hangover-build-log`; trigger push `main` + dispatch (BH-107) |
| **Dokumen** | `README.md` (17,6 KB), `HANDOFF.md` (39 KB), `BUG_HUNT_LOG.md` (46 KB, BH-01…BH-126), `INCONSISTENCY_LOG.md` (INC-01…08), `docs/` 18 file, `AGENTS_GUIDE.md` |
| **Lisensi** | App code MIT; Rust native core & compat shims LGPL-2.1; Wine/Hangover LGPL-2.1; Box64 MIT (dinyatakan README + Cargo.toml; tidak ada file LICENSE root di snapshot) |

## 2. Node graph (komponen)

| ID | Node | Peran | Path kunci |
|---|---|---|---|
| **E-01** | `MainActivity` | Satu Activity, UI programatik Views; panel Home, Config, Running/Log, Settings, Controller settings/test, Cheat mode, Dev overview/quota; orkestrator seluruh alur launch. | `app/.../MainActivity.kt` (1.441 LOC) |
| **E-02** | `ExeFilePicker` | Import via SAF (`ACTION_OPEN_DOCUMENT`), salin ke `filesDir/imported/`, batas 500 MB, validasi hanya baca **2 MiB** pertama (BH-106), `ImportResult` membawa `PeValidatorExt.ExtResult`. | `ExeFilePicker.kt` |
| **E-03** | `PeValidator` / `PeValidatorExt` | Kontrak rev A `validate(ByteArray): Result?` + rev B `validateExt()` (isDLL, hasCLR, hasAntiCheat, isConsole, isGUI, warnings); fallback Kotlin saat native absen. | `PeValidator.kt`, `PeValidatorExt.kt` |
| **E-04** | `WinePrefixMgr` | Prefix `filesDir/prefix`, workdir privat per-run, `ensureRuntime()` ekstrak aset Wine → `filesDir/wine` dengan marker `.synced` ber-versi, staging binary + alias loader, pemilihan binary valid ELF64 AArch64, prune/clean, opsi keep prefix. | `WinePrefixMgr.kt` (434 LOC) |
| **E-05** | `ExeStartJni` | Bridge JNI: `execWine`, `execBox64`, `wineDiagnose`, `directorySizeBytes`, `activePid`, `stopActive`, `stopPid`; `available` hasil `System.loadLibrary("exestart_jni")` try/catch. | `ExeStartJni.kt` |
| **E-06** | `LogCapture` | Reader thread stdout/stderr → history + `Flow`; ring buffer emit (rev C). | `LogCapture.kt` |
| **E-07** | `ArgParser` | Parser argumen command-line: quote tunggal/ganda, escape backslash (BH-123); dulu `MainActivity.splitArgs`. | `ArgParser.kt` |
| **E-08** | Virtual controller service & view | `VirtualControllerService` (overlay 2 window: knob + controls; `TYPE_APPLICATION_OVERLAY`), `VirtualControllerOverlayView`, `VirtualControllerKnobView`, `ControllerRenderer`; mode edit drag/pinch/SAVE/RESET/CANCEL; keyboard via hidden EditText + IME. | `controller/*` |
| **E-09** | Controller logic | `TouchRouter` (hit-test murni, multi-pointer, stick deadzone 2600, tap LS/RS), `VirtualControllerLayout` (fraksi layar, `ControlSpec`, mini JSON parser), `VirtualControllerMapping` (kontrak kode XInput/axis/keycode), `ControllerPrefs` + `PresetCatalog` (4 preset + override per preset). | `controller/*` |
| **E-10** | `GameControllerBridge` | JNI depan: `gamepadEvent`, `gamepadSnapshot`, `drainGamepadEvents` → antrian Rust 256 drop-oldest; kontrak ke XInput/DInput Wine masih rev C. | `controller/GameControllerBridge.kt` |
| **E-11** | Cheat mode / game trainer | `CheatModeScreen` + `GameTrainerBridge` → `mem_trainer.rs`: scan exact/narrow, matches, write, freeze set/tick, clear; hanya child process milik ExeStart, offline single-player. | `ui/CheatModeScreen.kt`, `cheat/GameTrainerBridge.kt` |
| **E-12** | `dev/` policies | `HardwareProfile`/Collector (tier LOW/BALANCED/HIGH), `LinuxCompatTuner` (env + `filesDir/dev-compat.env`), `LoopGuard` (anti-loop lapis 1), `RuntimeClassifier` (pindai 64 KiB, hint + advice), `StorageQuotaPolicy`/Prefs, `RuntimePrefs` (keep prefix), `RunResultPolicy` (fallback hanya 126/127). | `dev/*` |
| **E-13** | Layar pendukung | `ControllerSettingsScreen` (10 entri), `ControllerTestScreen` (pad mini + native drain), `DevOverviewScreen` (kartu developer read-only), `StorageQuotaScreen` (switch + chip 1–4 GB + hitung ulang). | `ui/*` |
| **E-14** | Crate `exestart_native` | Modul `pe_validator`, `log_parser`, `state`, `gamepad_state`, `mem_trainer`, `jni_export` (batas FFI: `#[no_mangle]`, `catch_unwind`, JNI backward-compat). | `native/rust/src/*` |
| **E-15** | `exestart-cli` | Binary host (Linux) dari crate yang sama: `doctor`, `validate`, `parse-log`, `run`; deteksi runtime `wine64`, `wine`, `box64`, `nonkernel-rs`; `--runtime native/wine/box64`; bukan port desktop penuh. | `native/rust/src/bin/exestart-cli.rs` |
| **E-16** | `compat/` shim | Shim Android 8/bionic untuk eksperimen Wine: `posix_spawnp_shim.c`, `android8_compat_shim.c`, header + host test; patch Box64 API 26. | `compat/*`, `tools/patches/*` |
| **E-17** | Tools build | `build-hangover.sh` (pin + cache di `~/.cache/exestart-hangover` + 3 eksperimen Wine non-fatal), `check-arm-compat.sh` (ELF/LOAD/NEEDED), `build-linux-native.sh`, `auto-commit-watcher.sh`, `live-runtime-smoke.sh`, `exe_game_profile.py`, bench PE. | `tools/*` |
| **E-18** | CI workflow | `unit-test` (Rust + clippy + Python PE + JVM), `build-hangover` (Box64 + Wine eksperimen non-fatal), `build-apk` (download native, assembleDebug, `aapt`/`apksigner`, upload artifact tier). | `.github/workflows/android.yml` |
| **E-19** | Dokumen & log | `README`, `HANDOFF`, `BUG_HUNT_LOG`, `INCONSISTENCY_LOG`, `docs/DESIGN`, `WINE_ANDROID8_MIGRATION`, `HANGOVER_BUILD_AUDIT`, `EXE_COMPAT_MATRIX`, `ARM_COMPAT_MATRIX`, `VIRTUAL_CONTROLLER`, `optimization_cycles`, `KVM_AUDIT`, `DEV_*`, dll. | root + `docs/*` |
| **E-20** | Tema & resource | Token gelap di `docs/UI_TOKENS.md` (surface #0a0c10, aksen teal #4ba3a3, radius ≤4dp, mono, touch ≥44dp); `Theme.ExeStart`, icon, backup rules, `file_paths`. | `docs/UI_TOKENS.md`, `res/*` |

## 3. Diagram arsitektur & alur runtime ExeStart

```mermaid
flowchart TB
    MA["E-01 MainActivity<br/>programmatic Views"]
    FP["E-02 ExeFilePicker<br/>SAF import"]
    PE["E-03 PeValidator / PeValidatorExt"]
    RPE["Rust pe_validator"]
    WPM["E-04 WinePrefixMgr<br/>prefix / workdir / staging"]
    JNI["E-05 ExeStartJni"]
    RN["E-14 exestart_native<br/>jni_export + modules"]
    CHILD["Child process<br/>fork + execve + process group"]
    LOG["E-06 LogCapture"]
    CTRL["E-08 VirtualControllerService<br/>Overlay + Knob + Renderer"]
    TR["E-09 TouchRouter / Layout / Mapping"]
    GCB["E-10 GameControllerBridge"]
    CHEAT["E-11 CheatMode + GameTrainerBridge"]
    DEV["E-12 dev policies<br/>HardwareProfile / CompatTuner / LoopGuard / RuntimeClassifier / StorageQuota / RunResultPolicy"]
    CLI["E-15 exestart-cli host"]
    CI["E-18 android.yml"]
    BUILD["E-17 build-hangover.sh + compat shims"]

    MA --> FP --> PE --> RPE
    MA --> WPM
    MA --> JNI --> RN
    RN --> CHILD
    CHILD --> LOG --> MA
    MA --> DEV
    DEV -->|"dev-compat.env"| RN
    MA --> CTRL
    CTRL --> TR
    CTRL --> GCB --> RN
    MA --> CHEAT --> RN
    CLI --> RN
    CI --> BUILD
    BUILD -->|"libbox64.so / Wine assets"| WPM
    CI -->|"assembleDebug + artifact tiers"| MA
```

**Alur `launch()` (MainActivity) — ringkas:**

1. `ensurePrefix()` → `cleanVolatileRuntime()` → pilih `wineBinary()` dan `box64Binary()` (hanya ELF64 AArch64 valid).
2. Siapkan `privateWorkDir(exe)` (bukan folder Downloads), `HardwareProfile.collect()`, `LinuxCompatTuner.environment()` → tulis `filesDir/dev-compat.env`, reset `LoopGuard`.
3. Preflight berlapis: runtime valid? (jika tidak → log + exit 127, tanpa `fork`) → `ExeStartJni.available`? → ruang kosong ≥1 GiB → quota dev (jika ON) → `RuntimeClassifier.scan(64 KiB)` → hint runtime + advice non-fatal.
4. `ensureRuntime()` ekstrak aset Wine + staging binary; cek ulang ≥512 MB; quota pasca-staging; cetak `stageReport`.
5. `runJob` di `Dispatchers.IO`: `ArgParser.split`, `ExeStartJni.execWine(...)`; bila gagal 126/127 dan PE x86/x86_64 → `RunResultPolicy` izinkan `execBox64` (BH-42/BH-121).
6. Timer 1 detik: PID aktif, guard pertumbuhan volatile >250 MB, quota absolut, latch anti-loop → `stopActiveProcess()` (SIGTERM → grace → SIGKILL, pid CAS BH-104).
7. `LogCapture` reader thread → `pushLog` → UI log + `LoopGuard.observe` → ring buffer; Stop/cleanup membersihkan artefak volatile.

## 4. Edge internal ExeStart

| ID | From → To | Tipe | Detail & bukti | Status |
|---|---|---|---|---|
| **ED-E01** | E-01 `MainActivity` → E-02 `ExeFilePicker` | `uses` | `pickExe()` via SAF; file disalin ke `filesDir/imported/`; daftar file lama dimuat `loadExisting()`. | VERIFIED |
| **ED-E02** | E-02 → E-03 `PeValidatorExt` → E-14 `pe_validator` | `validates` | `analyze()` membaca maks 2 MiB, `PeValidatorExt.validateExt(bytes)` → JNI `PeValidatorExt_validateExtNative`; `describeInvalid()` untuk pesan; fallback Kotlin. | VERIFIED |
| **ED-E03** | E-01 `MainActivity` → E-04 `WinePrefixMgr` | `orchestrates` | `ensurePrefix`, `cleanVolatileRuntime`, `privateWorkDir`, `wineBinary`, `box64Binary`, `ensureRuntime`, `stageReport`, `pruneTransientArtifacts`, `clearPrefix`. | VERIFIED |
| **ED-E04** | E-04 `WinePrefixMgr` → runtime terpaket | `stages` | Salin `assets/wine/**` → `filesDir/wine` (marker `.synced` = versionCode); salin loader/wineserver dari `nativeLibraryDir` ke `bin/`, `loader/`, `lib/wine/...`, alias; validasi magic ELF `7f454c46` + machine `0xB7`. | VERIFIED |
| **ED-E05** | E-01 `MainActivity` → E-12 `dev/*` | `applies` | Hardware profile tiap run; LinuxCompatTuner menulis env; LoopGuard dibuat per Run dan diberi tiap baris log; RuntimeClassifier memindai 64 KiB sebelum fork; StorageQuota dicek preflight/pasca-staging/timer. | VERIFIED |
| **ED-E06** | E-12 `LinuxCompatTuner` → E-14 `jni_export` | `feeds_env_overlay` | `filesDir/dev-compat.env` dicari native dengan menelusur ke atas sampai 8 direktori; parser `KEY=VALUE`; 18 key staging dilindungi; key tunable di-upsert (BH-119). | VERIFIED |
| **ED-E07** | E-01 → E-05 `ExeStartJni` | `calls` | `execWine`, `execBox64`, `wineDiagnose`, `directorySizeBytes`, `activePid`, `stopActive`, `stopPid`. | VERIFIED |
| **ED-E08** | E-05 → E-14 `jni_export` → modul Rust | `binds` | Export `Java_com_onisonge_exestart_*`: `PeValidator_validate`, `PeValidatorExt_validateExtNative`, `ExeStartJni_execWine`, `execBox64`, `wineDiagnose`, `directorySizeBytes`, `activePid`, `stopActive`, `stopPid`, `stateTransition`. | VERIFIED |
| **ED-E09** | E-14 `jni_export` → child process | `spawns` | `fork` + `execve` di process group sendiri; pipe fd stdout/stderr; env lockdown (buang `LD_*`, `WINE*`, `BOX64*`, DBus/Wayland); `RLIMIT_CORE=0`; error `execve` + errno dikirim ke pipe stderr sebelum `_exit(127)`. | VERIFIED |
| **ED-E10** | Child → E-06 `LogCapture` → E-01 | `streams` | Reader thread membaca pipe → `LogCapture.emit` → UI log + `uiLog` 200 baris terakhir; Wine `err:`/`warn:` ikut tampil (BH-73). | VERIFIED |
| **ED-E11** | E-01 `pushLog` → E-12 `LoopGuard` | `observes` | Setiap baris dinormalisasi (lowercase, angka → `<n>`, path, hex) lalu dihitung; ≥8 kemunculan dalam 40 baris → latch → timer menghentikan proses. | VERIFIED |
| **ED-E12** | E-01 `launch` → E-07 `ArgParser` | `parses` | `ArgParser.split(argLine)`; dulu `MainActivity.splitArgs` (BH-123). | VERIFIED |
| **ED-E13** | E-08 `VirtualControllerService` → Overlay/Knob/Renderer | `composes` | Dua window overlay: knob selalu tampil (CTRL/KB/EDIT/EXIT), controls bbox `FLAG_NOT_TOUCH_MODAL`; `ControllerRenderer` menggambar control, ripple, pressed; `VirtualControllerOverlayView` mode edit. | VERIFIED |
| **ED-E14** | E-09 `TouchRouter` → `GameControllerBridge` → `gamepad_state` | `emits_events` | `onDown/onMove/onUp` → sink `(type, code, value)` → JNI `gamepadEvent` → antrian Rust 256 drop-oldest; `drainGamepadEvents` belum dikonsumsi Wine (rev C). | VERIFIED |
| **ED-E15** | E-09 `ControllerPrefs` → `assets/controller_presets.json` | `persists_layout` | 4 preset (Xbox/PS/Switch/Generic) + override JSON per preset; parser JSON mini tanpa org.json di unit test. | VERIFIED |
| **ED-E16** | E-11 `CheatModeScreen` → `GameTrainerBridge` → `mem_trainer` → child | `attaches` | `trainerAttach` ke PID child milik ExeStart; scan exact/narrow, write, freeze tick; tanpa akses proses pihak ketiga/root. | VERIFIED |
| **ED-E17** | E-13 `StorageQuotaScreen` → E-12 `StorageQuotaPolicy/Prefs` → E-01 | `configures` | SharedPreferences `dev_storage_quota` key `quota_gib` (0=OFF, 1..4 GiB); policy murni Kotlin diuji; 3 titik penegakan di MainActivity. | VERIFIED |
| **ED-E18** | E-15 `exestart-cli` → E-14 library | `links` | Satu crate yang sama: `validate`, `parse-log`, `run`, `doctor`; deteksi `wine64`/`wine`/`box64`/`nonkernel-rs`; `--runtime native/wine/box64`. | VERIFIED |
| **ED-E19** | E-17 `build-hangover.sh` → runtime | `builds` | Pin commit (Hangover/Wine/Box64/wowbox64), cache di luar repo + marker `.done`, 3 eksperimen Wine non-fatal, tier `loader/partial/none`, artifact `jniLibs`/`assets/wine`. | VERIFIED |
| **ED-E20** | E-18 `android.yml` → 3 job | `orchestrates` | `unit-test` → `build-hangover` (non-fatal) → `build-apk`; mode artifact ditentukan isi (`TIER.txt`/keberadaan loader), bukan status job; artifact `*-with-wine`, `*-partial-wine`, `*-no-wine`. | VERIFIED |
| **ED-E21** | E-18 `unit-test` → gerbang kualitas | `gates` | `cargo test --all-targets`, `clippy -D warnings`, `test_pe_compat.py`, `:app:testDebugUnitTest`, `check-arm-compat.sh` (di job build). | VERIFIED |
| **ED-E22** | `app/proguard-rules.pro` → E-05/E-03 | `protects_ffi` | Keep `ExeStartJni`, native methods, `PeValidator$Result`, `PeValidatorExt$ExtResult`, `LogCapture`, package controller/cheat. | VERIFIED |
| **ED-E23** | E-19 dokumen → kode | `records_decisions` | `BUG_HUNT_LOG` (BH-01…126) memetakan bug → fix → status; `HANDOFF` sesi; `INCONSISTENCY_LOG` (INC-01…08) menutup kontradiksi dokumen. | DOCUMENTED |
| **ED-E24** | E-16 `compat/` shim → E-17 `build-hangover.sh` | `linked_into_wine` | `posix_spawnp_shim.c`/`android8_compat_shim.c` dikompilasi ke eksperimen Wine; patch `tools/patches/box64-android26-posix_spawn.patch`. | VERIFIED |

## 5. Matriks kompatibilitas (status jujur)

| Target | Status rev B/C (snapshot) | Bukti |
|---|---|---|
| Console PE32+ x86_64 (`hello.exe`) | Fondasi penuh (validator Rust + UI warning); eksekusi di perangkat masih menunggu smoke Box64/Wine | `docs/EXE_COMPAT_MATRIX.md`, `docs/HELLO_EXE_SMOKE.md`, `HANDOFF.md` |
| Console PE32 x86 (`hello32.exe`) | ⏳ eksperimen Box32/wowbox64; host wine64 32-bit tidak ada (exit 123) | `ARM_COMPAT_MATRIX.md`, `HELLO_EXE_SMOKE.md` |
| GUI Win32 tanpa .NET/DirectX | ⚠️ di-import + warning "GUI rev C"; butuh display | `EXE_COMPAT_MATRIX.md` |
| .NET/CLR, DLL, anti-cheat | Warning + **blok Start** (bukan program / butuh .NET / anti-cheat) | `PeValidatorExt.warnings`, `EXE_COMPAT_MATRIX.md` |
| ARM64 PE (0xAA64) | Warning arsitektur tidak didukung | sama |
| Direct3D/DRM/kernel driver/.NET Framework | Explicit non-goal | README §Compatibility scope, `EXE_COMPAT_MATRIX.md` |

## 6. Keputusan arsitektur ExeStart (`ADR-E`)

| ID | Keputusan | Konteks / alasan | Konsekuensi | Bukti |
|---|---|---|---|---|
| **ADR-E-01** | **Tanpa VM/proot/chroot/root**: jalankan PE lewat process bridge native + runtime userspace (Box64/Wine) di atas bionic Android. | Target HP arm64 Android 8+ tanpa privilege; "no root fs image". | Tidak ada Linux distro penuh; terbatas pada app console kecil, bukan anti-cheat/DRM/kernel driver. | `README.md`, `docs/DESIGN.md` |
| **ADR-E-02** | **Runtime track**: Box64 DynaRec (MIT, pin v0.3.8) sebagai path terpaket; **Hangover bionic Wine arm64ec** eksperimental (bukan wineandroid/prebuilt glibc/proot); fallback FEXCore dipertimbangkan. | Budget RAM 2–3 GB; tanpa rootfs; Wine bionic belum pernah end-to-end. | Box64 build API 26 terverifikasi; Wine baru tier `loader`, eksekusi `.exe` di HP belum tuntas; Wine non-fatal agar tidak memblokir APK. | `docs/DESIGN.md`, `docs/WINE_ANDROID8_MIGRATION.md`, `docs/HANGOVER_BUILD_AUDIT.md`, README |
| **ADR-E-03** | **Packaging runtime**: native lib di-rename `lib*.so` → `jniLibs/arm64-v8a` (auto-extract ke `nativeLibraryDir`); aset Wine di `assets/wine` diekstrak ke `filesDir/wine`; DLL/alias disalin ke beberapa path yang dicari loader. | Android hanya mengekstrak `lib*.so` ke `nativeLibraryDir`; `assets` tidak bisa `WINEDLLPATH`; loader Wine mencari `ntdll.so` relatif terhadap exe/argv0. | Boros storage (ratusan MB), staging wajib verifikasi + marker versi; banyak alias; perlu guard disk. | `WinePrefixMgr.kt`, BH-32…35, BH-43, BH-54 |
| **ADR-E-04** | **Prefix Rencana A**: prefix dibuat di HP saat run pertama (`filesDir/prefix`), runtime diinit on-device; prefix dibersihkan default tiap run; **opt-in `keep_wine_prefix`** (BH-125) untuk save game. | Tidak menambah aset besar, tak butuh Wine host; keamanan & storage. | First run lebih lambat (~10 s), prefix ephemeral; opsi keep menukar kebersihan dengan persistensi. | `docs/DESIGN.md`, `WinePrefixMgr.kt`, `RuntimePrefs.kt`, BH-125 |
| **ADR-E-05** | **UI Views programatik, bukan Compose; dark-only; token `docs/UI_TOKENS.md`; single Activity.** | Hemat RAM/build di perangkat 2 core/3 GB; kontrol penuh layout overlay. | Semua layar dibangun manual di `MainActivity.kt` (1.441 LOC); tak ada Compose runtime. | `docs/DESIGN.md`, `docs/optimization_cycles.md`, MainActivity header comment |
| **ADR-E-06** | **JNI core ditulis ulang dari C ke Rust cdylib (rev B)**; modul murni testable di host; C lama diarsipkan `native/legacy/`. | Safety (parser memory-safe, `catch_unwind` di FFI), testability, fondasi log/gamepad/mem_trainer yang hot-path. | Benchmark jujur: PE validator Rust **tidak lebih cepat** (fitur baru yang menambah kerja); keuntungan utama safety/testability. | `docs/RUST_MIGRATION_BENCH.md`, `native/legacy/README.md`, `lib.rs` |
| **ADR-E-07** | **Kontrak FFI**: nama export konvensi JNI, semua `extern "system"` pakai `catch_unwind`, keep rules R8 untuk kelas JNI/model; validator Kotlin fallback bila native tak ada. | Menghindari panic menyeberang FFI; R8 release tidak boleh menghapus/menyamarkan kontrak. | Daftar keep harus sinkron tiap method native baru; `available` false jalan degradasi terbatas. | `jni_export.rs`, `app/proguard-rules.pro`, `R8_RELEASE_POLICY.md`, `PeValidatorExt.kt` |
| **ADR-E-08** | **Model eksekusi fork + execve + pipe fd + process group**, bukan `ProcessBuilder`; `wineDiagnose`/errno passthrough; `stopActive` SIGTERM → grace → SIGKILL; active PID CAS. | Butuh kontrol fd stdout/stderr penuh, isolasi env, dan terminasi grup proses yang andal. | `execWine` blocking → hanya `Dispatchers.IO`; exit 127 = exec gagal; stop race ditangani (BH-104). | `jni_export.rs`, `ExeStartJni.kt`, `AGENTS_GUIDE.md`, BH-104 |
| **ADR-E-09** | **Validasi & fallback runtime**: preflight wajib ELF64 AArch64 (magic `7f454c46` + machine `0xB7`, little-endian); bila Wine tak ada tapi Box64 ada → lanjut; fallback ke Box64 **hanya** untuk exit 126/127 + PE x86/x86_64 (BH-121); jangan fallback untuk exit app nonzero. | File ada belum tentu bisa di-exec; PE x86_64 tidak bisa di Wine arm64ec; `rc != 0` bukan bukti spawn gagal. | Keputusan fallback murni di `RunResultPolicy` + unit test; Wine bisa memakai Box64 sebagai transpiler? (batas: Box64 bukan PE loader). | `RunResultPolicy.kt`, `MainActivity.kt`, `docs/LINUX_NATIVE.md`, BH-121 |
| **ADR-E-10** | **Storage containment berlapis**: workdir privat per-run, wipe volatile sebelum/sesudah, preflight 1 GiB, pasca-staging 512 MB, growth guard +250 MB (hanya pohon volatile), `RLIMIT_CORE=0`, prune artefak, **dev quota OFF/1–4 GiB**. | Insiden storage >5 GB / 90 detik (BH-59…63, 98…101); perangkat kecil. | Guard harus menghitung symlink, kedalaman 12, hanya folder volatile; core dump dicegah di child; quota dev terpisah. | `MainActivity.kt`, `WinePrefixMgr.kt`, `jni_export.rs`, `docs/DEV_STORAGE_QUOTA.md`, `optimization_cycles.md` |
| **ADR-E-11** | **Environment lockdown & determinisme**: sapu bersih env host (`WINE*`, `BOX64*`, `LD_*`, DBus/Wayland/DISPLAY), set `HOME/TMPDIR/XDG_*` ke app; `BOX64_DYNACACHE=0`, trace off, `WINEARCH=win64`; overlay `dev-compat.env` dengan daftar key staging dilindungi. | Kebocoran env host bisa memicu ELIBBAD/mount salah; env harus konsisten di bionic & perangkat kecil. | 18 key dilindungi dari overlay; key tunable (LOG/DYNAREC/WINEDEBUG/TZ/arena) boleh diubah; Rust menelusur file tanpa parameter JNI baru. | `jni_export.rs`, `LinuxCompatTuner.kt`, `docs/DEV_COMPAT_PERF.md`, BH-65/BH-119 |
| **ADR-E-12** | **Virtual controller = overlay service 2 window**: knob + controls bbox `NOT_TOUCH_MODAL`; koordinat fraksi layar, ukuran dp × scale, target ≥44 dp; preset JSON di assets; `TouchRouter` murni; antrian event Rust 256 drop-oldest. | Prioritas #1 rev B; perlu tetap mengirim sentuhan ke app di bawah; harus bisa diuji tanpa HP. | Layout editor & preset berjalan di JVM test; integrasi XInput/DInput Wine baru rev C; keyboard pakai IME sistem. | `docs/VIRTUAL_CONTROLLER.md`, `controller/*`, `gamepad_state.rs` |
| **ADR-E-13** | **Keyboard virtual = keyboard sistem via hidden `EditText`**; tiap keycode diteruskan `TYPE_KEY` ke native + tetap diketik ke EditText; keyboard QWERTY mini custom = opsional rev C. | "Simple dulu"; menghindari implementasi IME sendiri. | Bergantung pada IME perangkat; tidak ada jaminan layout; event tetap masuk antrian native. | `docs/VIRTUAL_CONTROLLER.md` §6 |
| **ADR-E-14** | **Game trainer offline**: hanya menempel ke child process milik ExeStart, tanpa root/akses proses lain; exact/narrow scan + freeze; tabel cheat JSON dengan escape penuh. | Single-player offline; etika/scoping; CWD tak boleh menyentuh Downloads. | Butuh PID internal + JNI; JSON valid untuk label kontrol (BH-103); tidak untuk game online/anti-cheat. | `mem_trainer.rs`, `GameTrainerBridge.kt`, README Features |
| **ADR-E-15** | **App menyesuaikan hardware + guard perilaku**: tier LOW/BALANCED/HIGH (utas 1/2/4, load scale 50/75/100%), anti-loop lapis 1 (pola log ×8/40 baris), runtime classifier + advice non-fatal. | Perangkat 2–4 GB; pengujian game biner asing sering loop tanpa output. | Tier dibaca ulang tiap Settings/Run; anti-loop hanya lapis 1 (lapis 2 belum); advice hanya di log. | `docs/DEV_COMPAT_PERF.md`, `HardwareProfile.kt`, `LoopGuard.kt`, `RuntimeClassifier.kt` |
| **ADR-E-16** | **Supply chain reproducible**: pin SHA upstream (Hangover 56e385b, Wine 4ddf1ba, Box64 81c56d7, wowbox64 2f130fa), NDK 27.2.12479018, API/`android-26`; cache `~/.cache/exestart-hangover` + marker + cache key berversi; tier artifact jujur dari isi; push trigger otomatis (BH-107). | CI harus deterministik, tidak menarik branch mengambang; Wine gagal tidak boleh memblokir. | APK punya 3 tier; label `with-wine` hanya jika loader ELF AArch64 benar-benar ada; cache invalid saat skrip berubah. | `tools/build-hangover.sh`, `.github/workflows/android.yml`, `docs/HANGOVER_BUILD_AUDIT.md` |
| **ADR-E-17** | **Quality gates + kebijakan rilis**: Rust tests/clippy, 12 PE Python, 77 JVM, `check-arm-compat.sh`, `aapt`/`apksigner`; R8 keep FFI; beta signing via `EXESTART_KEYSTORE_*` fallback debug; file ≤24 MB & binary tidak di-commit. | Banyak regresi Wine/PE hanya terlihat di build; artefak besar lambat. | Release minify + shrink resources; tanpa keystore CI → debug signing; `.so`/`.apk`/`jniLibs` di-ignore. | `app/build.gradle.kts`, `FILE_SIZE_POLICY.md`, `R8_RELEASE_POLICY.md`, workflow |
| **ADR-E-18** | **Linux native CLI `exestart-cli`** dari core Rust yang sama (`doctor`, `validate`, `parse-log`, `run`), plus `live-runtime-smoke.sh` opsional via nonkernel-rs. | Validasi/log/launch di host tanpa Android SDK/NDK; mencoba runtime Linux user. | Bukan port Android penuh; Box64 bukan PE loader untuk Linux; smoke nonkernel hanya membuktikan guest Linux, bukan APK/PE. | `docs/LINUX_NATIVE.md`, `native/rust/src/bin/exestart-cli.rs`, `tools/live-runtime-smoke.sh` |
| **ADR-E-19** | **Dokumen sebagai memori rekayasa**: `HANDOFF`, `BUG_HUNT_LOG` ber-ID, `INCONSISTENCY_LOG`, siklus optimasi, audit KVM; status ditulis jujur (tier, blocker, belum tuntas). | Banyak sesi agent & iterasi CI; perlu jejak keputusan/bug yang bisa dilacak. | Setiap fix punya ID BH; inkonsistensi dokumen ditutup di INC; README punya "batas jujur". | `HANDOFF.md`, `BUG_HUNT_LOG.md`, `INCONSISTENCY_LOG.md` |
| **ADR-E-20** | **Batas lisensi**: app MIT; native core & shim LGPL-2.1 (diturunkan dari ekosistem Wine); Wine/Hangover LGPL-2.1 dinamis dari sumber pinned; Box64 MIT. | Menghormati lisensi upstream saat mendistribusikan binary. | Native crate berlisensi LGPL-2.1; notice upstream harus dipertahankan bila mendistribusikan ulang. | `README.md` §License, `Cargo.toml` |

## 7. Batas & risiko terbuka ExeStart (snapshot)

| Hal | Status | Bukti |
|---|---|---|
| Smoke `hello.exe` lewat Box64/Wine di HP arm64 | **Belum tuntas** (checklist HANDOFF); host wine64 bukan bukti | `HANDOFF.md`, `docs/HELLO_EXE_SMOKE.md`, `docs/KVM_AUDIT.md` |
| Wine bionic tier `loader` | Loader `libwine64.so` 20 KB + `wineserver` 824 KB + `ntdll.so` ada di artifact; eksekusi `.exe` nyata belum | `docs/HANGOVER_BUILD_AUDIT.md`, §8 KVM_AUDIT |
| KVM/emulator | Tidak tersedia di sandbox; uji runtime = HP fisik | `docs/KVM_AUDIT.md` |
| `exestart_native` version | Cargo.toml 0.2.2 vs app 0.2.4-beta.1 (pernah dicatat BH-77) | `native/rust/Cargo.toml` |
| FILE root LICENSE | Tidak ada file `LICENSE` di root snapshot walau README menyebut MIT/LGPL | `git ls-files` |
| `libbox64.so` sebagai "primary path PE" | Box64 adalah penerjemah x86_64→ARM64, **bukan PE loader** (dokumen LINUX_NATIVE mengakui); fallback execBox64 untuk PE masih perlu bukti perangkat | `docs/LINUX_NATIVE.md`, `RunResultPolicy.kt` |
| Anti-loop lapis 2, kartu UI advice runtime | Follow-up terbuka | `HANDOFF.md` akhir sesi |
| Dokumentasi vs kode | Beberapa angka test/versi di README lebih lama dari kode (mis. "40 JVM" vs 77); INC sudah menutup 8 inkonsistensi | `README.md`, `INCONSISTENCY_LOG.md` |

---

## 8. Relasi lintas proyek & konsep bersama

**ExeStart ↔ nonkernel-rs adalah satu-satunya pasangan yang benar-benar terhubung di kode/dokumen operasional.** Arahnya timbal balik: ExeStart memakai nonkernel-rs sebagai *optional live-runtime smoke*; nonkernel-rs memakai artifact ExeStart sebagai target audit statis (`artifact-audit`, `github-artifact`, `compat-check`). Tinker adalah sibling Android ExeStart (stack sama, nol kode bersama).

### 8.1 Tiga proyek dalam satu meja

| | **P1 · Tinker** | **P2 · ExeStart** | **P3 · nonkernel-rs** |
|---|---|---|---|
| **Peran** | Aplikasi produktivitas Android personal: **Rustify** (analisis APK → blueprint Rust) + **FastLog** (viewer logcat) | Menjalankan **.exe Windows (PE)** di Android tanpa VM, proot, chroot, atau root | **Linux 7.x micro-VM** yang embeddable di Wasmtime untuk AI agent/MCP/CLI, tanpa Docker/KVM/Node |
| **Status snapshot** | **rev A — walking skeleton**; Rustify rev B, FastLog rev C, Rustify T2–T3 rev D | **0.2.4-beta.1 / versionCode 8**; Box64 terpaket, Wine/Hangover **eksperimental** | **0.15.0**; fork Linux-headless dari `unkernel-rs`; audit tools baru |
| **Metrik git** | 21 commit · 66 file · ~1.173 LOC Kotlin · 49 LOC Rust | 179 commit · 131 file · ~6.030 LOC Kotlin · 3.230 LOC Rust | 187 commit · 65 file · ~38.932 LOC Rust (+~3.498 LOC test) |
| **Stack UI** | Kotlin 2.0.21 · **Jetpack Compose** + Material3 · single activity | Kotlin 1.9.24 · **Android Views programatik** · dark-only | CLI + Rust library + Python SDK + MCP (stdio) + NDJSON `serve` |
| **Stack native** | Rust `tinker_native` (cdylib) via JNI · `jni` 0.21 · cargo-ndk | Rust `exestart_native` (cdylib) via JNI + binary host `exestart-cli` · `jni` 0.21 · `libc` | Rust 2024 · `wasmtime` 48.0.10 · Cranelift JIT · PyO3 0.29.3 |
| **Platform** | Android · minSdk 26 / target 35 · **arm64-v8a saja** | Android · minSdk 26 / target 35 · **arm64-v8a saja** · NDK 27.2.12479018 | Host Linux x86_64/ARM64 headless · guest aarch64 (Alpine/Debian/OCI) |
| **Build** | AGP 8.5.2 · Gradle 8.10 · JDK 17 · CI `android.yml` (3 job) | AGP 8.5.2 · Gradle 8.10 · JDK 17 · CI `android.yml` (3 job) | Cargo locked · CI `ci.yml` (fmt/clippy/test) · `scripts/verify-sandbox.sh` |
| **Lisensi** | MIT · font SIL OFL 1.1 | MIT (app) + LGPL-2.1 (native core/Wine-derived) · Box64 MIT | MIT OR Apache-2.0 (artifact upstream GPL-2.0 dibawa runtime, tidak di-commit) |
| **Dokumen kunci** | `README.md`, `AGENTS_GUIDE.md`, `THIRD_PARTY_NOTICES.md` | `HANDOFF.md`, `BUG_HUNT_LOG.md` (BH-01…BH-126), `INCONSISTENCY_LOG.md` (INC-01…08), `docs/*` | `README.md`, `CHANGELOG.md`, `AGENTS.md`, `ideas.md`, `examples/SANDBOX_NOTES.md` |

### 8.2 Edge lintas proyek yang menyentuh ExeStart

| ID | Edge | Tipe | Bukti utama | Status |
|---|---|---|---|---|
| **R-01** | ExeStart → nonkernel-rs | `uses_tool` (opsional) | `ExeStart/native/rust/src/bin/exestart-cli.rs` (`find_executable("nonkernel-rs")`, JSON `doctor` field `nonkernel_rs`); `ExeStart/tools/live-runtime-smoke.sh` (`fetch` + `exec`); `ExeStart/docs/LINUX_NATIVE.md` | VERIFIED |
| **R-02** | ExeStart → nonkernel-rs | `evaluated_rejected` | `ExeStart/docs/KVM_AUDIT.md` §12 (audit `unkernel-rs`), `ExeStart/BUG_HUNT_LOG.md` BH-118: guest Linux arm emulasi tidak punya bionic/Wine/PE → bukan jalur uji ExeStart | DOCUMENTED |
| **R-03** | nonkernel-rs → ExeStart | `audits_artifact` | `nonkernel-rs/src/main.rs` `audit_artifact()`: marker APK, native lib `libexestart_jni.so`, `libbox64.so`, Wine assets/tier; `README.md` CLI ref | VERIFIED |
| **R-04** | nonkernel-rs → ExeStart | `fetches_ci_artifact` | `github-artifact list/download` (`src/main.rs`), contoh perintah persis memakai artifact ExeStart; `examples/SANDBOX_NOTES.md` mencatat audit APK with-wine 2.306 entri | VERIFIED |
| **R-05** | nonkernel-rs → ExeStart | `classifies_and_blocks` | `compat-check` (`classify_artifact`): APK → `android-apk`, `runnable_in_guest=false`; alasan PE menyebut Box64 ExeStart adalah build Android | VERIFIED |
| **R-06** | ExeStart → nonkernel-rs | `produces_input_for` | Workflow ExeStart menghasilkan `exestart-debug-apk-with-wine` / `partial-wine` / `no-wine` di GitHub Actions; nonkernel-rs mengunduh & mengauditnya (`README.md`, `SANDBOX_NOTES.md`) | VERIFIED |
| **R-07** | Tinker ↔ ExeStart | `shares_stack` | Build file keduanya: Kotlin + Rust JNI cdylib, minSdk 26, target/compileSdk 35, `abiFilters arm64-v8a`, JDK 17, Gradle 8.10, AGP 8.5.2, cargo-ndk / NDK clang | VERIFIED |
| **R-08** | Tinker ↔ ExeStart | `conceptually_related` | `Tinker/README.md` (Rustify: analisis APK → blueprint Rust) vs `ExeStart/README.md` (validasi PE → eksekusi Windows); keduanya binary analysis on-device | INFERRED |
| **R-09** | Tinker ↔ ExeStart | `shares_practice` | `AGENTS_GUIDE.md` keduanya: commit kecil per unit, push realtime, token tidak masuk file, CI gate; HANDOFF/BUG_HUNT di ExeStart vs roadmap di Tinker | DOCUMENTED |
| **R-10** | Tinker ↔ ExeStart | `no_code_link` | Tidak ada impor/rujukan silang di seluruh source kedua repo | VERIFIED (absence) |
| **R-13** | Tinker ↔ ExeStart ↔ nonkernel-rs | `shared_constraint` | Sandbox tanpa KVM: `ExeStart/docs/KVM_AUDIT.md`, `nonkernel-rs/examples/SANDBOX_NOTES.md`; Tinker hanya bisa build JVM/CI tanpa HP; semua uji runtime = checklist user | DOCUMENTED |
| **R-14** | Tinker ↔ ExeStart ↔ nonkernel-rs | `same_owner_chronology` | Tanggal commit: ExeStart 20 Des → nonkernel-rs fork 25–27 Des → Tinker 29 Des 2026 | VERIFIED |
| **R-15** | ExeStart docs → nonkernel-rs | `predecessor_name_reference` | `KVM_AUDIT.md` §12 menyebut `unkernel-rs` (PyPI 0.15.0); nonkernel-rs lahir dari rename `unkernel-rs` → `nonkernel-rs` (commit `c2ec51b`) | VERIFIED |

### 8.3 Loop artifact ExeStart ↔ nonkernel-rs


```mermaid
flowchart LR
    ES["ExeStart repo<br/>android.yml"] --> CI["unit-test + build-hangover + build-apk"]
    CI --> ART["artifact GitHub Actions<br/>exestart-debug-apk-with-wine<br/>partial-wine / no-wine"]
    ART -->|"github-artifact list/download --audit"| NRS["nonkernel-rs CLI"]
    NRS --> AA["artifact-audit<br/>SHA-256 / CRC / marker / ELF / Wine tier"]
    NRS --> CC["compat-check<br/>APK tidak bisa jalan di guest"]
    ES -->|"exestart-cli doctor / live-runtime-smoke.sh"| NRS
    NRS -->|"fetch + exec --offline -- uname -a"| GUEST["Guest Linux aarch64<br/>Wasmtime"]
    AA --> REPORT["laporan JSON<br/>exit nonzero bila rusak"]
    CC --> REPORT
```

**Makna arsitektural loop ini:**

1. **Pembagian peran yang saling melengkapi.** ExeStart adalah *produsen artifact Android* (APK dengan JNI Rust, Box64, aset Wine). nonkernel-rs adalah *verifier host-side* yang tidak butuh Android SDK/unzip dan tidak bisa (sengaja) menjalankan APK. Daripada memaksa nonkernel-rs menjalankan APK, ia **mengaudit struktur** dan **menyatakan batas kompatibilitas secara eksplisit** (`compat-check` → `android-apk`, `runnable_in_guest=false`).
2. **Kesepakatan batas yang jujur.** `ExeStart/docs/KVM_AUDIT.md` §12 dan `BUG_HUNT_LOG` BH-118 menyimpulkan `unkernel-rs` (nama sebelum rename) bukan jalur QA ExeStart karena guest-nya Linux arm emulasi tanpa bionic/Wine/PE. nonkernel-rs membalas dengan command yang justru berguna untuk ExeStart: audit artifact statis + pengambilan artifact CI. Jadi hubungannya **bukan dependensi runtime**, melainkan **tooling & verifikasi**.
3. **Titik temu lain:** `exestart-cli doctor` mendeteksi `nonkernel-rs` sebagai runtime yang tersedia di host dan `tools/live-runtime-smoke.sh` dapat menjalankan `fetch` + `exec` untuk smoke guest Linux. Ini opsional; tidak memengaruhi APK.
4. **Tinker belum masuk loop.** Tinker berbagi stack Android/Rust dengan ExeStart, tetapi tidak ada kode/rujukan bersama. Peluang paling wajar (belum direncanakan, `INFERRED`): Tinker Rustify dapat memakai gagasan `artifact-audit`/`compat-check` untuk memvalidasi APK sebelum analisis dex — tetapi command itu saat ini ada di `main.rs` nonkernel-rs, belum diekspor sebagai crate library, jadi butuh refactor bila mau dipakai.

### 8.4 Konsep lintas proyek (X-node) yang menyentuh ExeStart

| ID | Konsep lintas proyek | Diwujudkan di | Edge |
|---|---|---|---|
| **X-01** | **Rust core + shell tipis**: logika berat/testable di Rust, UI/FFI jadi lapisan tipis. | Tinker `tinker_native`; ExeStart `exestart_native`; nonkernel-rs `lib nonkernel_rs` | `implements` di ketiganya |
| **X-02** | **Fail loud, fail safe**: preflight sebelum aksi mahal; tak ada kegagalan senyap. | ExeStart (preflight runtime/storage, exit 127), Tinker (placeholder jujur), nonkernel (`--require-sandbox`, audit exit nonzero) | `shares_practice` |
| **X-03** | **Offline-first / no backend / network opt-in**. | Tinker (tanpa backend), ExeStart (tanpa permission INTERNET), nonkernel (jaringan opt-in, air-gapped default) | `shares_practice` |
| **X-04** | **Minimal dependency**: hindari framework yang menambah ukuran/kompleksitas. | Tinker (tanpa Hilt/Navigation), ExeStart (tanpa Compose), nonkernel (MCP zero-dependency, pure Rust ZIP/diff, tanpa unzip/aapt) | `shares_practice` |
| **X-05** | **CI-first + artifact-driven**: binary tidak di-commit; CI yang membangun artifact; verifikasi host-side karena tak ada KVM/HP. | Tinker (APK artifact), ExeStart (3 tier APK + native libs), nonkernel (pinned artifact fetch + audit commands) | `shares_practice` |
| **X-06** | **Dokumen bukti ber-ID**: README status jujur, log bug/decision, inkonsistensi dilacak, batas ditulis. | ExeStart `BUG_HUNT_LOG`/`HANDOFF`/`INC`; nonkernel `CHANGELOG`/`SANDBOX_NOTES`/`ideas.md`; Tinker `AGENTS_GUIDE`/roadmap | `shares_practice` |
| **X-07** | **Android stack alignment** (Tinker & ExeStart): Kotlin + Rust JNI, minSdk 26, target 35, arm64-v8a, JDK 17, Gradle 8.10, AGP 8.5.2, NDK 27.2.12479018. | `Tinker/app/build.gradle.kts`, `ExeStart/app/build.gradle.kts`, `.github/workflows/android.yml` keduanya | `shares_stack` (R-07) |
| **X-08** | **Disiplin secret & commit**: token tidak masuk repo/pesan; commit kecil per unit; push realtime. | `Tinker/AGENTS_GUIDE.md`, `ExeStart/AGENTS_GUIDE.md`, `ExeStart/tools/auto-commit-watcher.sh` | `shares_practice` (R-09) |
| **X-09** | **Artifact loop Android ↔ Linux sandbox**: APK CI ExeStart menjadi objek audit nonkernel-rs; nonkernel-rs menjadi optional smoke runtime ExeStart. | lihat diagram §8.3 | `produces_input_for` / `uses_tool` |
| **X-10** | **Batasan sandbox bersama**: tanpa `/dev/kvm`, tanpa emulator Android arm64, tanpa HP fisik di sesi build; semua uji runtime ditunda ke checklist user. | `ExeStart/docs/KVM_AUDIT.md`, `nonkernel-rs/examples/SANDBOX_NOTES.md`, `Tinker/README.md` (build JVM only) | `shares_practice` (R-13) |

### 8.5 Keputusan lintas portofolio (`ADR-X`)

| ID | Keputusan | Bukti / wujud | Konsekuensi |
|---|---|---|---|
| **ADR-X-01** | Setiap proyek menaruh logika inti di **Rust** dengan batas tipis ke UI/FFI; UI tidak memuat logika biner. | Tinker JNI 1 export; ExeStart JNI + modul murni; nonkernel lib+bin+PyO3 | Satu bahasa untuk logika kritis; test host mudah; FFI jadi titik rawan yang dijaga (`catch_unwind`, JNI keep). |
| **ADR-X-02** | **Validasi sebelum eksekusi**: tolak format/runtime tidak valid di depan, dengan pesan eksplisit; jangan jatuh ke crash senyap. | ExeStart preflight ELF + PE warnings; nonkernel `compat-check` + `--require-sandbox`; Tinker placeholder eksplisit | Butuh tabel/policy yang dipelihara; menambah usaha di awal tetapi menghindari bug mahal. |
| **ADR-X-03** | **Tidak ada backend/telemetry**; jaringan hanya opt-in dan bisa dimatikan total. | Tinker README; ExeStart PRIVACY/manifest tanpa INTERNET; nonkernel `--net` opt-in | Fitur kolaboratif/sync tidak ada; aplikasi 100% lokal. |
| **ADR-X-04** | **CI adalah pabrik artifact**, source tidak menyimpan binary besar; pin dependency/versi; cache dengan marker. | Tinker CI 3 job; ExeStart FILE_SIZE_POLICY + build-hangover pins; nonkernel cache/SHA pins | Butuh GitHub Actions; build lokal harus mengikuti resep yang sama; artifact harus diunduh. |
| **ADR-X-05** | **Keterbatasan ditulis, bukan disembunyikan**; benchmark/klaim diuji apa adanya. | `RUST_MIGRATION_BENCH.md` (Rust tidak lebih cepat), `KVM_AUDIT`, `SANDBOX_NOTES`, README "Batas jujur" | Kepercayaan naik; tapi dokumen harus disinkronkan (ExeStart punya INC log untuk itu). |
| **ADR-X-06** | **Tooling lintas proyek lewat CLI**, bukan kode bersama: nonkernel-rs mengaudit artifact ExeStart; ExeStart mendeteksi nonkernel-rs. | R-01…R-06 | Tidak ada coupling build; kedua repo bisa rilis terpisah; integrasi hanya di level proses/artifact. |
| **ADR-X-07** | **Kesamaan stack Android**: minSdk 26, targetSdk 35, arm64-v8a, JDK 17, Gradle 8.10, AGP 8.5.2, NDK 27.2.12479018, Kotlin (2.0.21 vs 1.9.24). | build file & workflow | Pengalaman/replika toolchain sama; Tinker bisa meniru pola packaging ExeStart (native lib ke jniLibs) bila perlu. |
| **ADR-X-08** | **Urutan evolusi portofolio**: ExeStart (20 Des) → nonkernel-rs fork/rename/audit (25–27 Des) → Tinker (29 Des). | tanggal commit | Pengetahuan audit artifact/fork sandbox mendahului Tinker; Tinker lahir sebagai sibling Android baru, belum terhubung ke tooling audit. |

### 8.6 Peluang & risiko yang menyentuh ExeStart (bukan edge)

| Peluang / risiko | Detail | Status |
|---|---|---|
| ExeStart menjadikan nonkernel-rs audit sebagai gate rilis | Saat ini audit APK dilakukan manual/lewat docs; belum ada step CI yang memanggil `artifact-audit` | INFERRED (belum ada) |
| Satu bahasa desain/komponen UI untuk Tinker & ExeStart | Tinker Compose vs ExeStart Views; tidak ada kode bersama | Tidak ada |
| Ketergantungan versi | Tinker menarik versi Compose/Kotlin lebih baru dari ExeStart; risiko drift toolchain lintas repo | Catatan |
| Dokumentasi bergeser | ExeStart README masih menyebut angka test lama; Tinker README akan cepat basi kalau rev B/C dikerjakan | Catatan (INC ExeStart sudah ada) |
| Ketiadaan file LICENSE root ExeStart | README/Cargo menyatakan lisensi; belum ada file teks lisensi di root snapshot | Catatan |

---

## 9. Timeline ExeStart

| Tanggal (2026) | Peristiwa | Bukti |
|---|---|---|
| **20 Des** | ExeStart lahir (upload file awal, dummy placeholder). | git log ExeStart |
| **21 Des** | ExeStart rev A: minSdk 26, CI `android.yml`, perbaikan build Box64 API 26 (BH-01…13); docs DESIGN; audit Android 8. | git log, `HANDOFF.md` |
| **22 Des** | ExeStart rev B/C: virtual controller, Rust JNI core, cheat mode, mem_trainer, shim compat; BUILD_INFO rev C. | git log, `CHANGELOG-revC.md` |
| **23 Des** | Eksperimen Wine bionic iter 5–13; BH-21…54; device ntdll failure → staging layout; release beta 0.2.1. | git log, `HANDOFF.md` |
| **24 Des** | Bug hunt runtime Windows BH-59…106; Cycle 3–4; dev quota; KVM audit awal; host smoke hello.exe. | `docs/optimization_cycles.md`, `HANDOFF.md` |
| **25 Des** | nonkernel-rs fork aktif (commit `60f357e`, `a5ab4da` …); audit `unkernel-rs` (BH-118); ExeStart BH-107…120; `docs/KVM_AUDIT.md §12`. | git log nonkernel, HANDOFF |
| **27 Des** | nonkernel-rs: `compat-check`, `artifact-audit`, `github-artifact`, ELF classification; ExeStart: audit nonkernel-rs + artifact APK (BH-121…126), audit fixes merge. | git log kedua repo, `BUG_HUNT_LOG.md` |

---

## 10. Indeks bukti, konvensi ID & cara merawat graph

### 10.1 File bukti terpenting — ExeStart

| Proyek | Arsitektur | Keputusan / riwayat | Batas / risiko |
|---|---|---|---|
| **ExeStart** | `README.md` §Architecture, `docs/DESIGN.md`, `WinePrefixMgr.kt`, `jni_export.rs` | `docs/optimization_cycles.md` (Cycle 1–4), `HANDOFF.md`, `BUG_HUNT_LOG.md`, `INCONSISTENCY_LOG.md` | `docs/KVM_AUDIT.md`, `docs/HELLO_EXE_SMOKE.md`, `docs/EXE_COMPAT_MATRIX.md`, `docs/HANGOVER_BUILD_AUDIT.md` |

### 10.2 Konvensi ID

- `BH-xxx` — nomor bug hunt ExeStart (BH-01…BH-126) → dipakai di `BUG_HUNT_LOG.md` dan komentar kode.
- `INC-xx` — inkonsistensi dokumen ExeStart (INC-01…08) → `INCONSISTENCY_LOG.md`.
- `HB-xx` — temuan audit build Hangover rev A (`docs/HANGOVER_BUILD_AUDIT.md`).
- Commit scope Tinker `[scope]` → `AGENTS_GUIDE.md` (daftar scope).
- nonkernel-rs: commit konvensional `feat(...)`, `fix(...)`, `docs:`, `ci:`; versi semver di Cargo.toml/PyPI.

### 10.3 Cara memperbarui graph ini

1. **Ambil snapshot baru**: `git -C . log -1 --oneline`; perbarui blok metadata di atas dan tabel identitas (§1).
2. **Node baru**: tambahkan baris di tabel node (§2) dengan prefix `E`; pertahankan kolom bukti.
3. **Edge baru**: tambahkan `ED-E*` (internal) atau `R-*` (lintas) dengan tipe dari legenda; isi status `VERIFIED`/`DOCUMENTED`/`PLANNED`/`INFERRED`.
4. **ADR baru**: tambahkan baris `ADR-E-*` dengan konteks, keputusan, konsekuensi, bukti; jangan hapus ADR lama — tandai `superseded_by` di kolom keputusan.
5. **Jika ada kontradiksi dokumen**: catat di §7 (Batas & risiko terbuka) dan rujuk `INC-*` bila ada.
6. **Jaga Mermaid tetap sinkron** dengan tabel edge: diagram hanya ringkasan; tabel adalah sumber kebenaran.
7. **Sinkron dengan repo saudara**: edge `R-*`/`X-*`/`ADR-X-*` dan §8.3 disalin identik di ketiga repo; perbarui ketiganya bila berubah.

### 10.4 Keterbatasan dokumen ini

- Dibuat dari **snapshot 29 Des 2026**; tidak ada device Android/HP, tidak ada KVM — semua klaim runtime mengikuti dokumen repo, bukan hasil eksekusi baru.
- "Setiap keputusan arsitektur" dimaksudkan sebagai **keputusan yang terdokumentasi/terbaca di kode**; keputusan implisit kecil tidak diberi ID terpisah.
- Edge `INFERRED` (R-08, R-12, peluang §8.6) adalah analisis, bukan klaim repo; jangan dipakai sebagai dependensi nyata tanpa verifikasi.
- Path file ditulis relatif terhadap root repo ExeStart; ID `BH-*`/`INC-*` merujuk ke file log repo ini.
- Dokumen ini hanya memuat node/edge/ADR milik ExeStart; detail Tinker dan nonkernel-rs ada di repo masing-masing.

---

*Selesai — knowledge graph ExeStart.*
