# BUILD_GITHUB — build APK tanpa laptop

Semua build rev A dijalankan GitHub Actions (repo ini punya workflow `.github/workflows/android.yml`).

## Cara build

1. Buka **https://github.com/MoonVibes0012/ExeStart/actions** → tab **Workflows** → **android**.
2. Push ke `main` → pipeline jalan **otomatis** (BH-107; sebelumnya BH-64 manual-only). Bila ingin manual: **Actions → android → Run workflow** → branch `main` → **Run workflow**.
3. Tunggu 3 job selesai:
   - **unit-test** — JVM unit test (±5 menit)
   - **build-hangover** — cross-compile Box64 + Hangover Wine bionic via NDK (run pertama lama; cached untuk run berikutnya; boleh gagal — lihat fallback)
   - **build-apk** — `assembleDebug` + verifikasi `apksigner`/`aapt` (±10 menit)
4. Scroll ke bawah halaman run → bagian **Artifacts** → download:
   - `exestart-debug-apk-no-wine` — APK shell + `libexestart_jni.so` (Rust) + `libbox64.so`; dipakai bila tier Wine `none`.
   - `exestart-debug-apk-partial-wine` — tier `partial`: aset `.so` Unix Wine (mis. `ntdll.so`) terkemas, **tanpa** loader `bin/wine`/`wineserver`; bukan bukti `.exe` jalan.
   - `exestart-debug-apk-with-wine` — tier `loader`: `libwine64.so`/`libwine.so`/`libwineserver.so` benar-benar ada; ini satu-satunya mode yang ditafsirkan siap-smoke-test.
   - `hangover-native-libs`, `hangover-build-log` (+ `wine-pe-gap.txt`, `wine-loader-errors.txt`, `toolchain-targets.txt`), `unit-test-results` — debugging dan staging native.
   - Nama mode ditentukan dari **isi** artifact native (tier di `assets/wine/TIER.txt` / keberadaan loader), bukan dari status job (eksperimen Wine bersifat non-fatal — INC-06/BH-23).

## Setelah download

1. Extract artifact ZIP → dapat `app-debug.apk`.
2. Sideload ke HP arm64 (Android 8+): izinkan "install unknown apps", buka APK.
3. Import `tests/fixtures/exe/hello.exe` → **Run** → **Start**.
4. Hasil yang diharapkan pada tahap eksperimen:
   - **no-wine / partial-wine**: toast `Wine gagal start · exit 127` (loader belum ada — bukan crash; Box64/UI tetap berfungsi). Pada `partial-wine`, aset ada tapi exec loader belum — tetap exit 127 hingga tier `loader` tercapai.
   - **with-wine (tier loader)**: smoke test `.exe` di perangkat tetap wajib sebelum dinyatakan berfungsi; jangan anggap exit 0 sebelum hasil perangkat tercatat.
5. **Virtual controller (rev B)**: Settings → Controller → Enable → overlay; test di `ui/ControllerTestScreen`; panduan `docs/VIRTUAL_CONTROLLER.md`.

## Catatan

- Build hanya **debug** (debug-signed) — release butuh keystore yang memang tidak ada di rev A.
- Tidak ada `.so`/`.apk` yang di-commit ke repo; semuanya lewat artifact CI.
- Kalau `build-hangover` gagal: cek artifact `hangover-build-log`, entri baru dicatat di `BUG_HUNT_LOG.md`.
