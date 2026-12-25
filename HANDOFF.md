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

---

# Update CI session — 2026-12-21

## Yang dicapai
- **FASE 7 ✅ CI via GitHub Actions** — `.github/workflows/android.yml`: 3 job (unit-test · build-hangover · build-apk), debug-only, minSdk **26** (Android 8+).
- **Android 8 support** — minSdk 28→26, audit API bersih (docs/ANDROID8_COMPAT.md), `aapt dump badging` = `minSdkVersion:'26'` terverifikasi lokal & CI.
- **box64 bionic BUILD SUCCESS** — CI + replikasi lokal: `libbox64.so` AArch64 (NDK r27c, "for Android 26"), stripped ±20 MB, NEEDED `libc/libm/libdl` saja. Pin: box64 `81c56d7` (v0.3.8) + patch `tools/patches/box64-android26-posix_spawn.patch`.
- **APK debug terproduksi CI** — artifact `exestart-debug-apk-*` di setiap run; unit test hijau di semua run.
- Source ZIP user di-merge (37 file), junk `.cxx`/`.gradle`/`local.properties` dihapus dari repo, README ditulis ulang, docs baru: ANDROID8_COMPAT, HANGOVER_BUILD_AUDIT, BUILD_GITHUB, BUG_HUNT_LOG.

---

# Update CI session — 2026-12-23 (Wine iter 10/11 + bugfix BH-21…BH-27)

## Commit push realtime (semua di `main`, satu commit per perubahan)
- `81372fe` BH-21 PE COFF Characteristics dibaca di `pe+22` (sebelumnya `pe+18` → flag DLL tak pernah terdeteksi); parser Rust + fallback Kotlin + fixture Python/Rust diperbaiki.
- `7f9ca96` BH-22 `execWine` mengisi `WINESERVER`/`WINEDLLPATH` bila runtime Wine berdampingan dengan loader.
- `12f20eb` BH-23/24 model tier `loader`/`partial`/`none`: hanya `loader` yang menaikkan `WINE_OK=1`; retry `make loader/wine64|wine server/wineserver` non-fatal; `wine-pe-gap.txt` + `wine-loader-errors.txt`; workflow tidak lagi melabeli aset parsial sebagai `with-wine`.
- `5074af9` BH-25 `VirtualControllerService.start/stop` ber-try/catch (flag tidak macet saat startService ditolak).
- `2d0c1c9` BH-26 `check-arm-compat.sh` tahan direktori jniLibs kosong.
- `9ef4055` BH-27 kunci cache hangover `v2`→`v3` agar perubahan skrip Wine benar-benar rebuild.
- `c65a602` inventaris target NDK clang + ketersediaan llvm-mingw (`toolchain-targets.txt`).
- `ec50551` iter 11: bootstrap opt-in llvm-mingw lewat repository variable `EXESTART_LLVM_MINGW_URL` (default kosong → jalur lama tak berubah).

## Status Wine jujur saat ini
- Dist = **tier `partial`**: 24 `.so` Unix (termasuk `ntdll.so`) + 693 file PE intermediate di build tree; **loader `bin/wine64`/`server/wineserver` belum ter-link**.
- Blocker utama: NDK clang tak punya target PE `aarch64-windows`; error khas `clang: error` / `sys/cdefs.h not found` pada DLL PE. Iter 11 menyediakan jalur llvm-mingw bila variabel diisi.
- Job CI tetap hijau (wine non-fatal); APK no-wine/partial-wine tetap terbangun.

## Langkah berikutnya (agent/user)
1. Isi repo variable `EXESTART_LLVM_MINGW_URL` dengan rilis `llvm-mingw` mstorsjo (`.tar.xz` Ubuntu, sudah memuat `aarch64-w64-mingw32-*`); biarkan kosong untuk mempertahankan jalur sekarang.
2. Lihat artifact `hangover-build-log` run terbaru: `wine-pe-gap.txt`, `wine-loader-errors.txt`, `toolchain-targets.txt`.
3. Checklist perangkat (HP arm64 Android 8+) tetap berlaku di bawah; tanpa loader, Start → exit 127 adalah ekspektasi, bukan crash.
4. **Revoke GitHub token yang pernah dibagikan di chat segera** setelah pekerjaan selesai.

## Wine (Hangover bionic) — DEFERRED, jujur
Wine stage gagal pada 3 iterasi wine-spesifik di CI (run 3/4/5):
1. `configure: error: you must use the --with-wine-tools option when cross-compiling` → fix: native tooldeps (`make __tooldeps__`) dulu.
2. `Cannot build a 32-bit program` → fix: `--enable-archs=x86_64`/`aarch64`.
3. `posix_spawnp undeclared` — wine tools dibangun campuran PE/bionic; `posix_spawn*` tidak ada di libc bionic < API 28.

Kesimpulan: porting wine arm64ec → bionic = proyek multi-hari (pola sama: packaging Termux butuh banyak patch). Sesuai kebijakan fallback rev A: **APK no-wine diproduksi; wine dilanjutkan manual nanti**. Skrip sudah benar strukturnya (tools native, pins, cache, retry) — lanjutan tinggal mengiterasi patch wine.

## Run CI terakhir (jujur)
- Pola: unit-test ✅ · build-hangover ✅ (Wine eksperimen non-fatal) · build-apk ✅.
- Sejak 2026-12-23 (lihat section atas): APK hanya `with-wine` bila tier `loader`; aset parsial dilabeli `partial-wine` dan **bukan** bukti `.exe` bisa jalan (INC-06/BH-23 ditutup).

## Langkah user berikutnya
1. Download artifact `exestart-debug-apk-no-wine` dari run terbaru → sideload di HP arm64 Android 8+.
2. Import `tests/fixtures/exe/hello.exe` → Run → Start → toast `Wine gagal start · exit 127` (expected tanpa runtime; bukan crash).
3. Lanjut wine: iterasi `tools/build-hangover.sh` di CI (lihat docs/HANGOVER_BUILD_AUDIT.md §"Yang belum tuntas").
4. **Revoke GitHub token yang pernah dibagikan di chat segera.**


---

# HANDOFF rev B — 2026-12-21 (virtual controller + Rust + kompat)

## Status rev B
- **commit dasar rev A**: `f733588` · STEP 1 (WINE_ANDROID8_MIGRATION + shim): `a684c88` · rev B: lihat log commit berikutnya.
- **minSdk tetap 26** (Android 8) — aapt verified. Debug-only, versionCode 2 / 0.2.0-revB.
- **JNI C → Rust cdylib** (`native/rust`, `libexestart_jni.so` ~400 KB): kontrak lama dipertahankan + `PeValidatorExt.validateExt`. cargo test 45 (38 unit + 7 integrasi) · clippy `-D warnings` bersih · gradle testDebugUnitTest 32 lulus.
- **Virtual controller (prioritas #1 rev B)** — overlay service + layout JSON + preset (xbox/ps/switch/generic) + layout editor + settings/test screen + mapping XInput; detail `docs/VIRTUAL_CONTROLLER.md`. Runtime overlay = perlu uji manual di HP (sandbox tanpa emulator — lihat checklist).
- **Wine**: eksperimen non-fatal di CI (api28 → api26+shim → layout `arm64-v8a` → packaging parsial). Iter 7 (`7d6e27d`) menghasilkan dist Wine parsial dan artifact `exestart-debug-apk-with-wine`, tetapi loader/smoke test `.exe` belum terbukti; status live di `~/.cache/exestart-hangover/wine-status/summary.jsonl` per run & tabel §4 `docs/WINE_ANDROID8_MIGRATION.md`.
- **Compat matrix**: `docs/ARM_COMPAT_MATRIX.md` + `docs/EXE_COMPAT_MATRIX.md` (+ warning UI extended di Config).

## Checklist uji user rev B (HP Android 8+, arm64)
1. Install APK → izinkan "Display over other apps" → Settings → Controller → Enable.
2. Overlay muncul (opacity 60%) → tap A → ripple + border teal + vibrate (haptic on).
3. Drag stick kiri → Settings→Controller→Test Mode: axis bergerak, tombol menyala.
4. Long-press tombol → editor → geser → Save → restart app → posisi tersimpan.
5. Reset layout → kembali default. Import/export JSON layout (opsional).
6. Import hello.exe → warning extended muncul; Start → exit 127 (no-wine, expected).

## Batas jujur rev B
- Overlay/gamepad **belum teruji di perangkat nyata** — hanya unit test JVM + test screen. Screenshot = mockup (docs/img/).
- Wine belum terbukti menjalankan `.exe` (build parsial di CI; fallback no-wine tetap saat loader absen).
- `libbox64.so`, aset Wine parsial, dan (bila build tree memuatnya) `libwine64.so`/`libwineserver.so` hanya masuk APK bila stage CI sukses; artifact native libs di-merge sebelum `assembleDebug`.

---

# Sesi 2026-12-23: audit bug BH-21…BH-33 + iter 12/13 Wine di HP

## Ringkasan
- Semua pekerjaan dikomit realtime ke `main`; push per commit via token inline, token tidak disimpan di `.git/config` atau berkas terlacak.
- Pipeline hijau terakhir: run `51217601477` (`3a1bae8`) — `unit-test` ✅ · `build-hangover` ✅ · `build-apk` ✅.
- Bugfix kunci: BH-21 offset Characteristics PE; BH-22 `WINESERVER`/`WINEDLLPATH`; BH-23/24 label tier jujur; BH-25 guard `VirtualControllerService`; BH-26 `check-arm-compat` toleran kosong; BH-27 cache hangover v3; BH-28 cache `.deb` apt (saran pengguna); BH-29/30 gate ELF AArch64 (bukan PE MZ/host); BH-31 buang stale `.done` + dump ELF interpreter/NEEDED; BH-32/33 staging runtime ke `filesDir/wine`.

## Milestone Wine iter 12 (statis CI)
- `wine-api26-shim` menghasilkan `loader/wine` dan `server/wineserver` sebagai **ELF64 PIE AArch64 bionic Android 26** (`file`: interpreter `/system/bin/linker64`, NDK r27c; NEEDED `libc.so` + `libdl.so`).
- Dipaket ke APK: `libwine64.so` 20 KB, `libwineserver.so` 805 KB, 24 `.so` Unix (`ntdll.so` 580 KB, `win32u.so`, …), 693 berkas PE `.dll/.exe` build-tree. Artifact `exestart-debug-apk-with-wine` ±193 MB.

## Iter 13: uji perangkat pertama + BH-33
- Laporan HP: loader Wine mulai jalan, tetapi gagal `dlopen failed: library "/arm64/ntdll.so" not found` (exit 1). Akar masalah: APK `assets/` dan `jniLibs/` bukan prefix yang bisa dibaca `dlopen`; loader mencari `ntdll.so` di beberapa pola relatif (`bin/`, `loader/`, `dlls/ntdll/`, `lib/wine/<arch>/`).
- BH-33: `WinePrefixMgr.ensureRuntime()` menyalin aset ke `filesDir/wine`, menyalin native loader ke `bin/wine64` + `loader/wine`, wineserver ke `bin/wineserver`, menyalin `.so` Unix ke seluruh pola fallback, dan menyalin pohon PE ke `lib/wine/aarch64-windows`. Rust mengisi `LD_LIBRARY_PATH`, `WINEDLLPATH`, dan kandidat `WINESERVER` dari layout tersebut. Log UI mencetak binary aktif dan lokasi `ntdll.so` sebelum `fork()`.
- Status: **build hijau, menunggu uji ulang APK baru di HP**; keberhasilan ditentukan oleh pesan berhenti pada DLL berikutnya atau `wine: failed to start`.

## Checklist uji perangkat berikutnya (urut)
1. Sideload APK `with-wine` terbaru dari run hijau (HEAD `3a1bae8` atau lebih baru).
2. Biarkan UI mengekstrak runtime di tahap Start; periksa log baris `wine runtime`, `wine binary`, dan `ntdll.so`.
3. Jika `ntdll.so` ditemukan tetapi gagal load dependency, catat nama `.so` berikutnya dan tambahkan ke staging layout.
4. Jalankan `hello.exe`; harapan keluar dari fase loader awal. Kemungkinan gap berikutnya: `wineserver -p`, prefix `drive_c`, DLL PE arm64ec, atau argumen `wine64` vs `wine`.
5. Bandingkan dengan artifact `no-wine` (fallback box64) agar regresi UI/overlay terdeteksi.

## Catatan keamanan
- Token PAT yang ditempel di pesan awal sebaiknya **dicabut** (Settings → Developer settings → Tokens) setelah pekerjaan ini; tidak ada yang menulis ulang ke repo.

---

# Sesi 2026-12-23 (malam): exit 127 Wine — BH-40…BH-44

## Gejala lapangan
- Laporan HP (APK HEAD `4df0104`): `bin/wine64` exists+exec, `ntdll.so` ada, tetapi proses berhenti `exit 127` tanpa satu pun pesan Wine. Pada bridge Rust, 127 = child `_exit(127)` setelah `execve` gagal; tanpa errno penyebab pasti tak terbaca.
- Audit artifact CI: `libwine64.so` = ELF64 PIE AArch64 valid (INTERP `/system/bin/linker64`, NEEDED `libdl.so`/`libc.so`); `ntdll.so` mengekspor `__wine_main`; semua `.so` Unix hanya butuh bionic. Fixture `hello.exe` = PE32+ x86_64 — tidak dieksekusi Wine arm64ec/Hangover; Box64 ada tetapi belum pernah dipanggil di alur Run.

## Perbaikan (commit realtime ke `main`)
- BH-40 `576acd7`: child menulis `execve(...) gagal: errno=N (strerror)` ke pipe log sebelum `_exit(127)`; JNI `wineDiagnose(path)` (magic/machine/INTERP/NEEDED) dicetak sebelum fork; log mencetak PE machine/archName.
- BH-41 `f05f6ba`: pemilih binary validasi ELF AArch64 (magic + `0xB7`); stage alias `bin/libwineserver.so` + `bin/box64`; `stageReport` verifikasi magic tiap executable.
- BH-42 `fdec8d1`: `execBox64` env minimal tanpa WINE; fallback otomatis machine `0x8664`/`0x014C` saat Wine gagal; pipe stdout/stderr terpisah; rc akhir ikut Box64 bila sukses.
- BH-43 `73a3964`: build script `cp -L` (anti symlink dangling), DLL PE flat basename, gate tier `loader` wajib `__wine_main` di ntdll.so, perbaikan ntdll stub dari build-tree, cache hangover v3 → v4.
- BH-44 (docs + versionCode 3 → 4) agar marker `.synced` (BH-34) mengekstrak ulang layout baru di HP yang sudah terinstal.
- BH-45 `4541183`: unsafe wrapper `JString::from_raw` (E0133).
- BH-46 `6a9985a`: import `jstring` + kurung cast perbandingan di parser ELF.
- BH-47 `4910d37`: errno via `std::io::Error` (bionic `__errno` vs glibc `__errno_location`).
- BH-48 `5fe22f5`: clippy `-D warnings` (`too_many_arguments`, `match_result_ok`) — unit-test job hijau.
- BH-50 `659b7aa` (Kotlin): preflight hanya keluar bila Wine **dan** Box64 sama-sama tak ada; fallback Box64 bisa jalan di APK no-wine; `rc` mengikuti exit code Box64 (sebelumnya layar menampilkan exit Wine lama saat Box64 gagal).
- BH-51 `ed39ad9` (Kotlin): kandidat ELF valid diutamakan dari `nativeLibraryDir`; salinan `filesDir` bisa kena mount noexec (`EACCES`), magic valid tidak menjawab izin exec.
- BH-53 `17f5c64` (Kotlin): diagnose ntdll.so + box64; log isi `nativeLibraryDir`.
- BH-54 `f2bd7bd` (Rust): `execve` tetap dari `nativeLibraryDir`, tetapi `argv[0]` = alias staging `filesDir/wine/bin/wine64` agar `loader/main.c` menemukan `ntdll.so` via fallback `dirname(argv0)`.
- BH-55 `2ab9f8e` (Kotlin): `ensurePrefix()` membuat `prefix/tmp` untuk `TMPDIR` Box64.
- BH-56 `92ac885` (Rust): derive `PartialEq, Eq` pada `RunMode` (E0369); `cargo check/clippy/test` lokal hijau sebelum CI.

## Yang harus dibaca dari log HP berikutnya
1. Baris `execve(...) gagal: errno=N (...)` — `EACCES` = SELinux/noexec `filesDir` (langkah lanjut: exec loader dari `nativeLibraryDir`); `ENOENT` = dependency/interpreter hilang; `ENOEXEC` = format binary salah.
2. Bagian `needed: ... MISSING` dari `wineDiagnose` → tambahkan folder ke staging/`LD_LIBRARY_PATH`.
3. Bila Wine jalan tapi `hello.exe` x86_64 gagal, fallback Box64 harus mencetak output dan berakhir `exit 0`.
4. `stage WARN ... bukan ELF AArch64` menandakan salinan rusak/simetrik kosong.

## Catatan
- Push berikutnya membangun Wine dari cache v4 (rebuild penuh); cek `wine-pe-gap.txt` memuat `ntdll __wine_main OK`.
- Token PAT tetap harus dicabut setelah sesi ini; remote `origin` kembali ke URL tanpa token.

---

# Sesi 2026-12-23 lanjutan: laporan storage >5 GB dalam ±90 detik (BH-59…BH-61)

## Gejala dan fakti biner
- Fixture repo `tests/fixtures/exe/hello.exe` adalah PE32+ console x86-64 sebesar 498.722 byte; sumber `tests/fixtures/exe/hello.c` hanya:
  `printf("Hello from Win32!\n"); printf("argv[0]: %s\n", argv[0]); return 0;`
  Tidak ada payload arsip (`PK\x03\x04` = 0), tidak ada resource `.rsrc`, sehingga executable kecil ini sendiri bukan penulis 5 GB.
- Penulis yang mungkin saat runtime: workdir di folder sumber/Downloads, env trace Box64 yang diwarisi dari luar, artefak `cacheDir`/prefix/trace/core, dan tidak ada watchdog ukuran. Biner x86_64 ini seharusnya lewat fallback Box64, bukan Wine arm64/Hangover.

## Perbaikan realtime ke `main`
- BH-59 `c319373`: Rust `build_box64_env` memblok `BOX64_TRACE_FILE`, `BOX64_LOG`, `BOX64_DYNAREC_LOG`, `BOX86_TRACE_FILE`; `BOX64_NOBANNER=1`. Kotlin memakai workdir privat `filesDir/work/<nama-exe>`; membersihkan volatile sebelum run; disk guard menghentikan proses bila `filesDir` tumbuh >250 MB pasca-ekstraksi aset.
- BH-60 `f34d232`: cleanup volatile juga menyapu `prefix` HOME untuk `box64.trace`, `box64.log`, `wine/wineserver.log`, core dump, `dump.txt`, `.box64`.
- BH-61 `2104e11` + `fd913f5`: `privateWorkDir()` mengosongkan seluruh root `filesDir/work` sebelum setiap run; cleanup juga membersihkan `cacheDir`; disk guard menjumlah `filesDir` + `cacheDir` dan tetap stop pada >+250 MB.

## Status build
- Pipeline hijau terakhir: run `51337931040` (`fd913f5`) — Unit tests ✅ · Hangover Wine+Box64 ✅ · APK debug with-wine ✅.
- Artifact `exestart-debug-apk-with-wine` ID `17666226808` (374.153.641 byte zip); APK final lokal `ExeStart-debug-with-wine-0.2.2-beta.1-arm64-storagefix.apk` (383.277.027 byte, SHA256 `87b8099b40e90a597e315eade34ea844c6482e7a888d2892f5770525c388bc50`).
- Verifikasi APK: `libbox64.so` 20.087.928 B, `libwine64.so` 20.384 B, `libwineserver.so` 824.296 B, `libexestart_jni.so` 489.160 B, `assets/wine/aarch64-unix/ntdll.so` 580.232 B, 1.384 entri PE Wine; simbol JNI `execWine/execBox64/wineDiagnose/activePid/stopActive/directorySizeBytes` ada.

## Uji wajib di HP (sandbox VM tidak punya Android device)
1. Uninstall/pastikan install APK storagefix, bukan APK lama yang dihantar sebelum BH-59.
2. Jalankan `hello.exe` dan salin seluruh log; perhatikan `disk baseline`, `DISK GUARD`, fallback `box64 exit`, dan ukuran Storage di Settings → Apps → ExeStart sesaat sebelum/sesudah.
3. Bila masih tumbuh, ambil `du -sh filesDir cacheDir prefix work` atau peramban file ke `/data/data/com.onisonge.exestart/`; itu mengidentifikasi penulis sebenarnya (kemungkinan dynrec/cache, Wine prefix bootstrap, atau exe bukan fixture yang berisi installer/payload).
4. Cabut PAT setelah sesi; jangan pernah commit token ke `.git/config`/file terlacak.

---

# Sesi 2026-12-23 lanjutan 2: pencegahan storage meledak sebelum uji HP (BH-62/BH-63)

## Temuan pembatas
- Fixture `hello.exe` repo hanya `printf("Hello from Win32!\n")` + argv line; biner 498.722 byte PE32+ x86_64, tanpa payload ZIP/`.rsrc`. Penulis 5 GB bukan isi exe itu.
- Box64 memiliki DynaCache disk di `~/.cache/box64`; dokumentasi menyebut default limit dapat mencapai GB. Env trace/log dan `XDG_CACHE_HOME` yang diwarisi dari luar bisa mengarahkan cache/trace keluar prefix.
- UI lama mengirim `exe.parent` (sering Downloads) sebagai working directory; proses/emulator dapat menulis artefak di sana.

## Perbaikan yang dipush
- BH-62 `8344a08`:
  - Working directory dikunci ke `filesDir/work/<exe>`; field UI nonaktif dan tidak lagi memakai Downloads/sdcard.
  - Env Box64 membuang seluruh `BOX64_*`, `BOX86_*`, `WINE*`, `XDG_*`, PATH, LD_LIBRARY_PATH, TMPDIR/TEMP/TMP; lalu mengatur `HOME`, `TMPDIR`, `TEMP`, `TMP`, `XDG_CACHE_HOME`, `XDG_DATA_HOME` ke prefix privat.
  - `BOX64_DYNACACHE=0`, `BOX64_DYNACACHE_LIMIT=32`, `BOX64_DYNAREC_DUMP=0`, `BOX64_DUMP=0`, `BOX64_TRACE=0`, `BOX64_TRACE_INIT=0`.
  - Wine juga membuang BOX/XDG/TMP luar dan memaksa HOME/TMPDIR/TEMP/TMP/XDG ke prefix.
  - Preflight `StatFs` membatalkan fork bila ruang partisi app <1 GiB; disk guard menghitung `filesDir` + `cacheDir` kedalaman 12 dan mencetak breakdown `work/prefix/cache/files` saat trip.
  - `versionCode 5`, `versionName 0.2.2-beta.2`.
- BH-63 `b72e118`: setiap run menghapus dan membuat ulang `filesDir/prefix`; hanya aset besar `filesDir/wine` yang dipertahankan. Setelah proses selesai, work/temp/cache/trace/core dibersihkan lagi.

## Build final
- Pipeline hijau: run `51347992185` (`b72e118`) — Unit tests ✅ · Hangover Wine+Box64 ✅ · APK debug with-wine ✅.
- Artifact `exestart-debug-apk-with-wine` ID `17671146897` (374.166.678 byte zip); APK lokal `ExeStart-debug-with-wine-0.2.2-beta.2-arm64-storage-safe.apk` = 383.280.751 byte, SHA256 `cdf01a9390df2ebc91c611fbc580ce44ce5158b5bef15ad36ddee4d5640b2b8f`.
- Verifikasi APK: `libbox64.so` 20.087.928 B, `libwine64.so` 20.384 B, `libwineserver.so` 824.296 B, `libexestart_jni.so` 491.480 B, `ntdll.so` 580.232 B, 1.384 entri PE Wine; simbol JNI exec/active/stop/directorySize/diagnose ada.

## Uji aman di HP
1. Uninstall versi lama (atau minimal install ulang APK beta.2); pastikan free storage ≥1 GB sebelum Start.
2. Jalankan `hello.exe`; log awal harus memuat `free app storage`, `disk baseline`, dan breakdown baseline `wine/prefix/work/cache`.
3. Bila guard trip, kirim breakdown `work/prefix/cache/files` terbaru; itu menunjukkan folder penulis.
4. Untuk PE x86_64 harapkan jalur Box64; Wine arm64/Hangover tetap eksperimen dan belum terbukti end-to-end.

---

# Sesi 2026-12-24: bug hunt runtime Windows BH-64…BH-72 + optimasi Cycle 3 (tingkat 2)

## Komit realtime ke `main` (satu commit per perubahan, push tiap langkah)
- `BH-64` CI: trigger `push` dihapus; pipeline manual `workflow_dispatch` (kebijakan repo).
- `BH-65` env lockdown: Wine tidak lagi mewarisi `LD_LIBRARY_PATH` host; blok `LD_*`/`DBUS_*`/`WAYLAND_*`/`DISPLAY`/`BOX32*`/`HOME` di kedua runtime; Box64 PATH minimal tanpa `/data/local/tmp`.
- `BH-66` `privateWorkDir` membuat `tmp`/`cache`/`xdg-data` (HOME/TMPDIR fallback Box64 valid sejak start).
- `BH-67` tabel needle anti-cheat `const` statis — zero-alloc per `parse`; `tests/test_pe_compat.py` 12/12 PASS.
- `BH-68` staging idempoten (`copyIfChanged`: ukuran + magic ELF; box64 ±20 MB tidak disalin ulang tiap Start) + prune `aarch64-unix|windows` basi sebelum re-extract.
- `BH-69` preflight `hasValidRuntime()` wajib ELF64 AArch64 little-endian valid; `box64Binary()` → null bila tak ada kandidat valid.
- `BH-70` child mencatat errno `chdir`; `dup_fds` arahkan stderr→stdout bila fd stderr tak terpisah.
- `BH-71` Stop manual membersihkan volatile di IO segera setelah kill.
- `BH-72` `versionCode 5→6` / `0.2.2-beta.3` agar marker `.synced` memicu ekstraksi ulang.
- `BH-73` `WINEDEBUG=err+warn` (DLL hilang terlihat di log HP) + child reset `SIGPIPE=SIG_DFL` sebelum execve (Wine & Box64).
- `BH-74` `WINEARCH=win64` eksplisit di env Wine; `BH-75` pesan preflight "no valid runtime" akurat.
- `BH-76` panel ABOUT baca `BuildConfig` dinamis (tidak hardcode versi lama); `BH-77` crate native diselaraskan ke 0.2.2.
- README ditulis ulang profesional: badge versi terkini, TOC, status jujur, kebijakan build manual dispatch, bagian runtime/storage safety, quality gates, dan roadmap device checklist. `BUILD_GITHUB.md` dikoreksi dari "push otomatis" ke manual Run workflow (BH-64/INC-08).

## Optimasi Cycle 3 (docs/optimization_cycles.md)
Compat++ : env lockdown, preflight ELF, workdir temp, prune aset basi.
Efficiency++ : staging idempoten, cleanup saat Stop, tabel statis. Speed+ : hilang salinan besar per-run dan alloc per-parse.

## Status build & verifikasi
- Sandbox ini tanpa Rust toolchain/Android SDK — perubahan diverifikasi statis + `bash -n build-hangover.sh` + PE compat Python 12/12. CI `unit-test` (cargo test + clippy `-D warnings` + `testDebugUnitTest`) adalah gerbang kompilasi berikutnya; jalankan manual dari Actions (tidak ada trigger push otomatis sejak BH-64).
- Bug berikutnya yang menunggu log HP: jalur Box64 `hello.exe` (PE32+ x86_64) harus cetak `Hello from Win32!` lalu exit 0; Wine arm64/Hangover tetap eksperimen non-fatal.

## Catatan keamanan
- PAT yang ditempel di pesan awal sebaiknya dicabut (Settings → Developer settings → Tokens) setelah pekerjaan selesai; remote `origin` di repo tetap tanpa token, token hanya dipakai inline saat push dan tidak ada di berkas terlacak.

---

# Sesi 2026-12-24 lanjutan: toolchain lokal + BH-78…BH-96 (Kotlin gate hijau)

## Lingkungan verifikasi yang dibangun
- Rust `~/.cargo` stable minimal + `clippy` + `rustfmt` (host); cargo test/clippy dijalankan sebelum perubahan Kotlin.
- Temurin JDK 17 di `/home/user/tools/jdk-17.0.21.1+2` (Java 11 sistem tidak memenuhi AGP 8.5.2).
- Android SDK `/home/user/tools/android-sdk`: `platforms;android-35`, `build-tools;35.0.0`, licenses diterima; `local.properties` (gitignored) menunjuk ke SDK.
- Gradle 8.10 diunduh via curl ke `/home/user/tools/gradle-8.10` (wrapper gagal TLS karena CA gateway lokal; root CA proxy diimpor ke truststore JDK 17).
- `./gradlew :app:testDebugUnitTest` tidak butuh NDK/Rust target Android; `assembleDebug` masih butuh NDK 27.2.12479018 + `aarch64-linux-android` target dan belum dijalankan.

## Perubahan dikomit pada sesi ini
- BH-78: perbaiki compile error CI Rust (em-dash di dalam byte-string).
- BH-79: dua clippy `-D warnings` (manual_c_str_literals dengan allow sempit; explicit_auto_deref).
- BH-90: parser angka JSON ketat (`1-2`, `1.`, `1e+`, `-` ditolak); test regresi Kotlin.
- BH-91: `ControlSpec.hashCode()` sinkron dengan kontrak `equals` termasuk `axes.contentHashCode()`.
- BH-92: `buildFeatures.buildConfig=true` (blocker `Unresolved reference: BuildConfig` di `compileDebugKotlin`).
- BH-93: hapus `!!` redundan setelah smart-cast pada impor file.
- BH-94: bersihkan warning parser escape + parameter edit-up tak terpakai.
- BH-95: cache `pressedIds()` sekali per frame di overlay (Cycle 4).
- BH-96: `PackageInfoCompat.getLongVersionCode` menggantikan `versionCode` deprecated.
- BH-97: hapus `android:extractNativeLibs` duplikat dari manifest sumber; `packaging.jniLibs.useLegacyPackaging=true` di build.gradle.kts yang mengontrol (manifest final tetap benar).

## Hasil gate
- Rust: `cargo test --all-targets` 51/51 PASS; `clippy --all-targets -- -D warnings` bersih.
- PE: `tests/test_pe_compat.py` 12/12 PASS.
- Kotlin: `:app:testDebugUnitTest` 39/39 PASS (sebelum sesi 37; +2 regresi BH-90/BH-91), tanpa warning `compileDebugKotlin`.
- APK lokal: `:app:assembleDebug` BUILD SUCCESSFUL tanpa NDK; `app-debug.apk` 5.6 MB, aapt badging `versionCode 6 / versionName 0.2.2-beta.3 / minSdk 26 / targetSdk 35`, `assets/controller_presets.json` ada, `apksigner verify` lulus (debug keystore). NDK tidak diperlukan karena tidak ada blok `externalNativeBuild`; `.so` Rust native dibangun terpisah oleh CI build-apk.
- Rust cross: target `aarch64-linux-android` terpasang, `cargo check --target aarch64-linux-android --all-targets` bersih (std + kode crate terverifikasi untuk Android ABI; link `cargo build` butuh NDK clang, diserahkan ke CI).

## Pekerjaan lanjutan (belum dikerjakan)
1. (Opsional) Bangun `.so` Rust `aarch64-linux-android` secara lokal: `rustup target add aarch64-linux-android`, pasang NDK 27.2.12479018, lalu salin `target/aarch64-linux-android/release/libexestart_jni.so` ke `app/src/main/jniLibs/arm64-v8a/` sebelum pengemasan penuh; APK Kotlin/resource sudah terbukti hijau tanpa itu.
2. Audit sisanya (ringan): `ui/ControllerSettingsScreen.kt`, `ui/ControllerTestScreen.kt`, `compat/*.c` (arsip, tidak dibuild), `tools/check-arm-compat.sh`.
3. Uji HP: Box64 `hello.exe` stdout + exit 0; Wine arm64/Hangover smoke tetap eksperimen non-fatal; breakdown disk guard saat trip.
4. Catatan desain yang sengaja dipertahankan: export legacy `stateTransition`/`stopPid` untuk ABI; `LogCapture.attach(Process)` legacy tak dipakai; Wine experiments non-fatal.

---

# Sesi 2026-12-24 lanjutan 2: investigasi storage meledak (BH-98…BH-101)

## Tujuan
Pengguna melaporkan penyimpanan terisi ±6 GB dalam ±90 detik saat uji run. Audit statik seluruh jalur tulis (Rust child env/rlimit, Kotlin staging/cleanup, guard disk) menghasilkan empat fix berjenjang; data log perangkat masih diperlukan untuk proporsi final.

## Fix
- BH-98 `setrlimit(RLIMIT_CORE, {0,0})` di child sebelum `execve` — blokir core dump crash loop (dugaan penyebab terkuat: satu core file bisa > ambang poll 1 detik).
- BH-99 `directory_size_bytes` menghitung ukuran symlink→file; symlink direktori tetap dilewati.
- BH-100 guard 512 MB setelah `ensureRuntime()` (batal fork lebih awal) + `pruneTransientArtifacts()` (core/core.*, *.log, *.trace, *.dmp, .box64) sebelum staging dan saat Stop.
- BH-101 marker `.synced` basi → seluruh pohon `runtimeDir` dihapus sebelum salin ulang (bukan hanya dua subfolder).
- BH-102 Remove pada daftar file memakai index path-identity (bukan `idx` yang basi).
- BH-103 `CheatTable.toJson` meng-escape kontrol/kutip/backslash; +1 test JVM.
- BH-104 `stopActive` memakai CAS pada `ACTIVE_CHILD_PID`; Stop tidak menimpa pid spawn baru.
- BH-105 guard disk hanya menelusuri pohon volatile (`work`/`prefix`/`cacheDir`/core-log top-level); pohon statis `filesDir/wine` ±350 MB tidak di-walk tiap detik.
- BH-106 `ExeFilePicker` validasi hanya membaca 2 MiB pertama (dulu 64 MiB per file ke heap saat import/refresh).

## Gate
- `cargo test --all-targets` 51 PASS; `clippy -D warnings` bersih; `cargo check --target aarch64-linux-android` bersih.
- `python3 tests/test_pe_compat.py` 12/12 PASS.
- `:app:testDebugUnitTest` 40/40 PASS; `:app:compileDebugKotlin` bersih (tersisa hanya deprecation `onBackPressed` yang ditunda ke migrasi AppCompatActivity).
- `:app:assembleDebug` sebelumnya hijau (APK 5,6 MB, apksigner lulus).

## Smoke fixture hello.exe (host, bukan perangkat)
- `tests/fixtures/exe/hello.exe` (PE32+ x86-64) dieksekusi dengan `wine64` host 6.0.3:
  output `Hello from Win32!` + argv[0], exit 0. `hello32.exe` (PE32 i386) exit 123
  pada paket wine64 tanpa dukungan 32-bit (jalur Box32 eksperimental).
- Detail perintah/limitasi: `docs/HELLO_EXE_SMOKE.md`. Runtime Android (Box64/Wine
  AArch64) belum diuji karena sandbox tanpa `/dev/kvm` dan tanpa HP.

## Catatan lingkungan uji sesi ini
- Sandbox cloud x86_64 **tanpa `/dev/kvm`, tanpa flag vmx/svm, tanpa modul KVM** → tidak ada KVM yang bisa dijalankan di sini; tidak ada rekomendasi nama KVM yang valid tanpa dukungan virtualisasi CPU di host. Uji emulator/APK butuh HP atau mesin dengan VT-x/AMD-V aktif.
- Sisa di perangkat: ukur `filesDir/wine`, `filesDir/work/<exe>`, `cacheDir` pada trip guard; konfirmasi core dump sudah 0 byte setelah BH-98; jalankan `hello.exe` lewat Box64 dan catat stdout/exit.

## Pipeline final sesi ini (head `710d531`)
- Run `51599266555` (`workflow_dispatch`, `main`) — ketiga job success: unit-test · build-hangover · build-apk.
- Artifact final: `exestart-debug-apk-with-wine` ID `17774980910` (374.161.126 byte zip); APK `app-debug.apk` 366 MiB, SHA-256 `0f8f6165fa6bb2db2e686cee2faef4bfaba690f4dc3c321a16f42309eac02819`.
- Isi APK terverifikasi: `lib/arm64-v8a/libbox64.so` 20.087.928 B, `libexestart_jni.so` 491.960 B, `libwine64.so` (loader) 20.384 B, `libwineserver.so` 824.296 B, `assets/wine/TIER.txt=loader`, 1.409 entri aset Wine termasuk `aarch64-unix/ntdll.so` 580.232 B; `apksigner verify` lulus (debug cert), `aapt` `versionCode 6 · 0.2.2-beta.3 · minSdk 26 · targetSdk 35 · arm64-v8a`.
- Gate lokal terakhir: Rust 51 PASS + clippy `-D warnings` bersih + `cargo check --target aarch64-linux-android` bersih; PE Python 12/12; Kotlin JVM 40/40; `compileDebugKotlin` tanpa warning.
- Bug fix sesi ini: BH-90…BH-106 (BH-98…BH-101 storage; BH-104 race PID; BH-105 guard I/O; BH-106 validasi PE 2 MiB cap).
- KVM: host ini tetap tanpa `/dev/kvm`/VMX/SVM, jadi tidak ada nama KVM yang bisa dipasang/dijalankan. Saran bila ingin emulator Android di mesin terpisah: gunakan image Google API arm64/Intel x86_64 dengan **KVM** aktif (cek `/dev/kvm` + `egrep -c '(vmx|svm)' /proc/cpuinfo > 0`); di HP fisik tidak butuh KVM, cukup sideload APK ini.

---

# Sesi 2026-12-25: dev storage quota (BH-108) + push trigger auto (BH-107) + watcher (BH-109) + audit KVM (BH-110)

## Lingkungan verifikasi (sesi ini)
- JDK 17 Temurin `/home/user/tools/jdk17`; Android SDK `/home/user/tools/android-sdk` (platform-35, build-tools 35.0.0, NDK 27.2.12479018); Gradle 8.9 dari cache wrapper; Rust `~/.cargo/bin`.
- CA gateway TLS lokal diimpor ulang ke truststore JDK 17 agar resolusi plugin AGP dari `dl.google.com` tidak gagal handshake.
- `local.properties` (gitignored) menunjuk ke SDK; tidak ada token di `.git/config`/berkas terlacak.

## Perubahan utama
- **BH-107 push trigger auto**: workflow `.github/workflows/android.yml` kini `push: branches:[main]` + `workflow_dispatch`; README/BUILD_GITHUB diperbarui dari kebijakan manual BH-64.
- **BH-108 dev storage quota**:
  - `dev/StorageQuotaPolicy.kt` (murni Kotlin, unit-testable) + `dev/StorageQuotaPrefs.kt` (`dev_storage_quota`, key `quota_gib`).
  - `ui/StorageQuotaScreen.kt`: switch ON/OFF, chip OFF/1/2/3/4 GB, status terpakai/batas, tombol hitung ulang; ditumpuk di Settings (sudah `ScrollView` → bisa digulir; slot fitur dev lanjutan siap).
  - `MainActivity`: `appTotalBytes()` (filesDir+cacheDir via JNI); tekan quota di preflight, pasca-staging, dan poll guard 1 dtk; breakdown folder saat trip.
  - `versionCode 7 · 0.2.3-beta.1`; 6 test JVM baru → total 46/46 PASS.
- **BH-109 watcher**: `tools/auto-commit-watcher.sh` (polling debounced, commit+push `main`, tolak pola token ter-stage, remote URL wajib polos).
- **BH-110 KVM audit**: `docs/KVM_AUDIT.md` — container tanpa `vmx/svm`/`/dev/kvm`; `qemu-kvm` candidate none; build APK & uji HP tidak butuh KVM; emulator KVM butuh mesin nested-virt.

## Gate
- Rust: `cargo test --all-targets` 51 PASS; clippy `-D warnings` bersih (kode Rust tidak diubah).
- PE Python: 12/12 PASS.
- Kotlin: `:app:testDebugUnitTest` 46/46 PASS; `:app:assembleDebug` BUILD SUCCESSFUL; APK 5.6 MB, `apksigner verify` lulus.

## Langkah berikutnya (user)
1. Jalankan watcher bila ingin sinkronisasi lokal otomatis: `bash tools/auto-commit-watcher.sh` (butuh kredensial git di credential helper, bukan di repo).
2. Sideload APK terbaru di HP arm64 Android 8+: Settings → DEVELOPER · STORAGE QUOTA → pilih 1–4 GB atau OFF; uji exe dan amati log `STORAGE QUOTA` / breakdown.
3. Smoke Box64 `hello.exe` (stdout + exit 0) dan iterasi Wine loader tetap menunggu laporan HP.
4. **Keamanan**: PAT yang ditempel di chat awal harus dicabut di GitHub Settings → Developer settings → Personal access tokens setelah sesi; token tidak pernah ditulis ke file terlacak.

### Tambahan sesi: krunbox audit + smoke host + audit artifact with-wine (BH-111)
- **krunbox** (`teismar/krunbox`, Python+GTK4, Podman+crun-krun/libkrun microVM): wajib `/dev/kvm` + podman + passt; bukan emulator Android/PE. Di sini semua prasyarat inti gagal → tidak dipasang; detail `docs/KVM_AUDIT.md` §6.
- **Smoke host**: `wine64 6.0.3` (x86_64 Linux host, bukan bionic Android) menjalankan `tests/fixtures/exe/hello.exe` → `Hello from Win32!` rc=0; `hello32.exe` rc=123 (tanpa 32-bit). Regresi kontrak PE, bukan bukti perangkat.
- **Artifact with-wine** `17774980910` (run `51599266555`) diunduh & diaudit statis: `TIER.txt=loader`; `libbox64.so` 20.087.928 B, `libwine64.so` 20.384 B, `libwineserver.so` 824.296 B, `libexestart_jni.so` 491.960 B, `ntdll.so` 580.232 B, 1.409 entri aset Wine; semua ELF AArch64 bionic. Eksekusi tetap menunggu HP arm64 (x86_64 container tak punya linker bionic Android).
- CI push-trigger run `101` (`945a7c5`): job unit-test **success**; build-hangover non-fatal berjalan lanjut.

### Lanjutan sesi (BH-112/BH-113)
- **TakoVM 0.3.1** (PyPI): CLI terpasang, tapi `tako-vm setup` → `Error: Docker is not installed`; ini executor kode Python ber-Docker, bukan VM KVM/emulator PE. **OpenShell** (NVIDIA): installer v0.1.14 tidak menyediakan paket amd64, dan prasyarat Docker/Podman/host-virt tidak ada; sandbox agent, bukan emulator aplikasi. Detail `docs/KVM_AUDIT.md` §9–§11.
- Build native lokal: `cargo build --release --target aarch64-linux-android` sukses; `libexestart_jni.so` 491.976 B disalin ke `app/src/main/jniLibs/arm64-v8a/` (gitignored); APK debug lokal 5.9 MB memuat JNI .so. `libbox64.so`/`libwine64.so`/aset Wine tetap dari job `build-hangover` CI (artifact with-wine).
- Run `101` push-trigger: ketiga job **success**; watcher realtime tetap aktif (`tools/auto-commit-watcher.sh`).

### Sesi lanjutan (BH-114…BH-118)
- **BH-114 hardware universal**: `HardwareProfilePolicy.tier(cores,ram)` LOW/BALANCED/HIGH + utas/scale; `HardwareProfile.collect(activity)`; kartu `ui/DevOverviewScreen.kt`; log `hardware : …` tiap Run.
- **BH-115 compat Linux**: `LinuxCompatTuner.environment(...)` tier-aware (WINEPREFIX/TMPDIR/LD_LIBRARY_PATH/MALLOC_ARENA_MAX/BOX64_*/WINEDEBUG/WINEESYNC); `filesDir/dev-compat.env`; konsumsi native Rust jadi follow-up (kontrak file, bukan JNI signature baru).
- **BH-116 anti-loop lapis 1**: `LoopGuard` normalisasi + ≥8×/40 baris → latch; dipanggil di `pushLog`; timer menghentikan proses; reset tiap Run.
- **BH-117 runtime scanner**: `RuntimeClassifier.scan(64 KiB)` → .NET/Java/Python belum-native, VB6/Delphi/MSVC/Native didukung; hint non-fatal di pra-fork.
- Gate: Kotlin **69/69 PASS** (46 + 23 baru); `assembleDebug` sukses; versionCode 8 / `0.2.4-beta.1`.
- **BH-118 unkernel-rs**: PyPI 0.15.0 terpasang (`unkernel-mcp` stdio); CLI butuh `cargo install`; guest Linux arm emulasi Wasm tanpa bionic/Wine/PE — bukan jalur uji ExeStart; lihat `docs/KVM_AUDIT.md` §12.

### Sesi lanjutan (BH-119/BH-120)
- **BH-119 konsumsi native `dev-compat.env`**: `native/rust/src/jni_export.rs` menelusur `dev-compat.env` dari prefix/workdir ke filesDir; parser `KEY=VALUE` (abaikan komentar/blank/CRLF); 18 kunci staging dilindungi (`WINEPREFIX/HOME/TMPDIR/TEMP/TMP/LD_LIBRARY_PATH/WINEDLLPATH/WINESERVER/PATH/BOX64_DYNACACHE/BOX64_DUMP/BOX64_TRACE*/BOX64_DYNAREC_DUMP/WINEESYNC/WINEFSYNC/WINEDLLOVERRIDES`); overlay `upsert` menggantikan default tunable (`BOX64_LOG/DYNAREC`, `WINEDEBUG`, `MALLOC_ARENA_MAX`, `TZ`, `EXESTART_*`) di Wine dan Box64. 3 test Rust baru: parse+proteksi, upsert menggantikan key lama, walk-up menemukan file di filesDir.
- **BH-120 panduan runtime tak didukung**: `RuntimeClassifier.unsupportedAdvice(hits)`; pra-fork mencetak advice `.NET/Java/Python` ke log; 2 test Kotlin baru.
- Gate: Kotlin **71/71 PASS**; Rust lib **47/47 PASS**; clippy `-D warnings` bersih; APK debug 6.36 MB, `libexestart_jni.so` 498.648 B (`arm64-v8a`), versionCode 8 / `0.2.4-beta.1`.
- Follow-up tersisa: (a) anti-loop lapis 2 (pola respawn/exit dan CPU-spin); (b) smoke Box64/Wine `hello.exe` di HP arm64 Android 8+ (container x86_64 tidak punya linker bionic Android); (c) kartu/modal UI untuk advice runtime bila pengguna butuh peringatan selain log.
