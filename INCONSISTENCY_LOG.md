# INCONSISTENCY_LOG — ExeStart

Log inkonsistensi lintas dokumen/kode (bukan bug runtime — itu BUG_HUNT_LOG).
Format: `INC-xx · lokasi · inkonsistensi · resolusi · status`.

| ID | Lokasi | Inkonsistensi | Resolusi | Status |
|---|---|---|---|---|
| INC-01 | docs/DESIGN.md vs app/build.gradle.kts | DESIGN menyebut "minSdk 28" padahal build sudah `minSdk = 26` sejak BH-06 | DESIGN ditandai historis rev A awal; referensi kebenaran = `app/build.gradle.kts` + docs/ANDROID8_COMPAT.md | ✅ documented rev A |
| INC-02 | HANDOFF.md "UI 6 panel" vs MainActivity.kt | HANDOFF klaim 6 panel, tapi panel SETTINGS tidak ada implementasinya (komentar `PANEL 6: SETTINGS (overflow)` hanya berisi onBackPressed) | Rev B: Settings panel diimplementasi (title-bar + ui/SettingsSections.kt) + section Controller | ✅ fixed rev B |
| INC-03 | PeValidatorTest.kt vs PeValidator.kt | Test hanya menguji `FakeResult` (duplikat logika), bukan kontrak JNI native — memberi rasa aman palsu | Rev B: validator pindah ke Rust dengan unit test host penuh (`native/rust` cargo test) + test JVM kontrak mapping tetap; FakeResult dihapus | ✅ fixed rev B |
| INC-04 | docs/optimization_cycles.md vs AGENTS_GUIDE | optimization_cycles menyebut "Prefix Rencana A (runtime init) · APK −5 MB" tapi tidak ada penjelasan Rencana B di mana pun | Ditambahkan catatan di docs/WINE_ANDROID8_MIGRATION.md §1 (APK rev B tetap no-wine; prefix strategy tidak berubah) | ✅ documented rev B |
| INC-05 | BUILD_GITHUB.md | Sebut artifact `exestart-debug-apk-with-wine` sebagai opsi utama, padahal sejak rev A selalu no-wine | BUILD_GITHUB.md direvisi rev B (nama artifact aktual + eksperimental wine-experimental bila ada) | ✅ fixed rev B |
| INC-06 | `.github/workflows/android.yml` vs skrip rev B | build-apk menentukan mode from `needs.build-hangover.result`, tapi rev B membuat eksperimen wine **non-fatal** → job hijau ≠ wine ada | Mode dideteksi dari isi artifact native (`assets/wine` ada → with-wine), unduhan artifact selalu (if-no-files-found: warn). Disempurnakan BH-23 (iter 10): `with-wine` hanya bila loader `.so` ada; aset `.so` parsial → `partial-wine`; `TIER.txt` di `assets/wine/` | ✅ fixed rev B, diperketat iter 10 |
| INC-07 | AGENTS_GUIDE.md vs repo | Guide masih menyebut `native/src/exestart_jni.c` sebagai JNI aktif, padahal rev B memakai Rust cdylib | Guide direvisi: `native/rust/` aktif, C ke `native/legacy/` (arsip) | ✅ fixed rev B |
| INC-08 | README.md, BUILD_GITHUB.md, panel ABOUT | README badge/status menyebut versi lama `0.2.0 rev B` dan instruksi "push ke main jalan otomatis"; BUILD_GITHUB sama; ABOUT hardcode `"0.2.0-revB"` — tidak sinkron dengan BH-64 (dispatch manual) dan `versionCode 6 / 0.2.2-beta.3` | README ditulis ulang profesional (badge terkini, TOC, status jujur, bagian storage safety); BUILD_GITHUB dikoreksi ke manual dispatch; ABOUT dibangun dari `BuildConfig` dinamis; crate native diselaraskan ke 0.2.2 (BH-76/BH-77) | ✅ fixed |
