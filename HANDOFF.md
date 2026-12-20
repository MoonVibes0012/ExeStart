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

## Wine (Hangover bionic) — DEFERRED, jujur
Wine stage gagal pada 3 iterasi wine-spesifik di CI (run 3/4/5):
1. `configure: error: you must use the --with-wine-tools option when cross-compiling` → fix: native tooldeps (`make __tooldeps__`) dulu.
2. `Cannot build a 32-bit program` → fix: `--enable-archs=x86_64`/`aarch64`.
3. `posix_spawnp undeclared` — wine tools dibangun campuran PE/bionic; `posix_spawn*` tidak ada di libc bionic < API 28.

Kesimpulan: porting wine arm64ec → bionic = proyek multi-hari (pola sama: packaging Termux butuh banyak patch). Sesuai kebijakan fallback rev A: **APK no-wine diproduksi; wine dilanjutkan manual nanti**. Skrip sudah benar strukturnya (tools native, pins, cache, retry) — lanjutan tinggal mengiterasi patch wine.

## Run CI terakhir (jujur)
- Run 5 (50661915378): unit-test ✅ · build-hangover ❌ (wine) · build-apk ✅ (no-wine fallback) — commit `1a3f84c`.
- Nama artifact `-with-wine` hanya muncul bila hangover job hijau; sampai wine selesai, artifact aktual = no-wine (±12 MB) + `hangover-native-libs` (libbox64.so).

## Langkah user berikutnya
1. Download artifact `exestart-debug-apk-no-wine` dari run terbaru → sideload di HP arm64 Android 8+.
2. Import `tests/fixtures/exe/hello.exe` → Run → Start → toast `Wine gagal start · exit 127` (expected tanpa runtime; bukan crash).
3. Lanjut wine: iterasi `tools/build-hangover.sh` di CI (lihat docs/HANGOVER_BUILD_AUDIT.md §"Yang belum tuntas").
4. **Revoke GitHub token yang pernah dibagikan di chat segera.**

