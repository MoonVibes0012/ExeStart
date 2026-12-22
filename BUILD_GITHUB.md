# BUILD_GITHUB — build APK tanpa laptop

Semua build rev A dijalankan GitHub Actions (repo ini punya workflow `.github/workflows/android.yml`).

## Cara build

1. Buka **https://github.com/MoonVibes0012/ExeStart/actions** → tab **Workflows** → **android**.
2. Klik **Run workflow** → branch `main` → **Run workflow**. (Atau cukup push ke `main` — workflow jalan otomatis.)
3. Tunggu 3 job selesai:
   - **unit-test** — JVM unit test (±5 menit)
   - **build-hangover** — cross-compile Box64 + Hangover Wine bionic via NDK (run pertama lama; cached untuk run berikutnya; boleh gagal — lihat fallback)
   - **build-apk** — `assembleDebug` + verifikasi `apksigner`/`aapt` (±10 menit)
4. Scroll ke bawah halaman run → bagian **Artifacts** → download:
   - `exestart-debug-apk-no-wine` — APK shell + `libexestart_jni.so` (Rust) + `libbox64.so`; dipakai bila tidak ada aset Wine yang valid.
   - `exestart-debug-apk-with-wine` — muncul bila artifact native berisi `assets/wine` (saat ini build Wine **parsial**: beberapa `.so` Unix/PE terkemas; loader/Wine server belum tentu siap jalankan `.exe`).
   - `hangover-native-libs`, `hangover-build-log` + `unit-test-results` — debugging dan staging native.
   - Nama mode ditentukan dari **isi** artifact native (`assets/wine` ada → with-wine), bukan dari status job (eksperimen Wine bersifat non-fatal — INC-06).

## Setelah download

1. Extract artifact ZIP → dapat `app-debug.apk`.
2. Sideload ke HP arm64 (Android 8+): izinkan "install unknown apps", buka APK.
3. Import `tests/fixtures/exe/hello.exe` → **Run** → **Start**.
4. Hasil yang diharapkan pada tahap eksperimen:
   - **no-wine**: toast `Wine gagal start · exit 127` (loader belum ada — bukan crash; Box64/UI tetap berfungsi).
   - **with-wine parsial**: aset Wine terkemas dan mode berubah, tetapi smoke test `.exe` di perangkat tetap wajib sebelum dinyatakan berfungsi; jangan anggap exit 0 sebelum hasil perangkat tercatat.
5. **Virtual controller (rev B)**: Settings → Controller → Enable → overlay; test di `ui/ControllerTestScreen`; panduan `docs/VIRTUAL_CONTROLLER.md`.

## Catatan

- Build hanya **debug** (debug-signed) — release butuh keystore yang memang tidak ada di rev A.
- Tidak ada `.so`/`.apk` yang di-commit ke repo; semuanya lewat artifact CI.
- Kalau `build-hangover` gagal: cek artifact `hangover-build-log`, entri baru dicatat di `BUG_HUNT_LOG.md`.
